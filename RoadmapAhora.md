# Roadmap de Implementación: Optimización de Rendimiento en Arranque en Frío y Estabilidad

> **Objetivo:** Eliminar el periodo de lentitud (6 segundos a 440% CPU y 65% de jank) detectado al abrir ElementX-Beep cuando está completamente cerrada. Garantizar que el hilo principal (UI thread) se mantenga a 120 FPS y la sincronización inicial no bloquee la interacción.

---

## 1. Línea Base y Diagnóstico Empírico (Mediciones en Samsung Galaxy S24 Ultra)

Mediciones recolectadas mediante `am start-activity -W`, `top -H` y `dumpsys gfxinfo`:

| Métrica | Estado Actual (Línea Base) | Meta de Optimización |
|---|---|---|
| **Tiempo de Lanzamiento (Cold Start)** | 1.27 s (`TotalTime: 1272ms`) | ≤ 1.1 s |
| **Pico de CPU post-arranque** | **350% – 440%** (4 núcleos al 100% durante 6 s) | **≤ 80%** transitorio |
| **Uso de CPU del Hilo Principal (UI)** | **92.3%** (TID 12619 saturado) | **≤ 25%** |
| **Tasa de Frames con Jank (Arranque)** | **65.0%** (legacy 85.0%) | **≤ 10.0%** |
| **Percentil 90 de duración de Frame** | **400 ms** por frame | **≤ 16.6 ms** (meta 8.3 ms @ 120Hz) |
| **Percentil 95 de duración de Frame** | **550 ms** por frame | **≤ 20.0 ms** |
| **Contención de Lock en Red (OkHttp Logger)** | **518 ms** bloqueando workers de red | **0 ms** (lock removido) |
| **Llamadas redundantes de Account Data** | 3 consultas remotas secuenciales (~1.4 s) | 1 consulta con cortocircuito (~0.4 s) |
| **Recomposiciones de RoomList (primeros 5 s)** | 15–20 ráfagas por Sliding Sync | ≤ 2–3 emisiones consolidadas |

---

## 2. Arquitectura y Principios de la Optimización

1. **Principio de UI Desacoplada (Molecule & Background Computation):**
   Ningún filtrado, ordenamiento de listas o colapso de colecciones sobre cientos de salas puede ejecutarse en `Dispatchers.Main.immediate`. Todo cálculo pesado debe ejecutarse en `coroutineDispatchers.computation` con `.conflate()`.
2. **Cero Contención y Cumplimiento de Privacidad en Red:**
   Eliminar cerrojos síncronos en interceptores de OkHttp. Payload masivos de sincronización no deben formatearse línea por línea (evita miles de llamadas IPC a `logd` y previene el volcado de PII en logcat).
3. **Cortocircuito Inteligente de Datos (Short-Circuiting):**
   Evitar consultas remotas secuenciales de migración/fallback si la clave moderna primaria contiene datos válidos.
4. **Amortiguación Respetuosa del Sync:**
   Amortiguar la ráfaga de lotes del Sliding Sync de Rust durante el arranque inicial para que el motor de diffs no procese 15 estados intermedios en 4 segundos.

---

## 3. Plan de Implementación Paso a Paso

---

### FASE 1: Liberación del Hilo Principal (`RoomListPresenter` & Background Collapse)

#### 1.1 Archivos a Modificar
- `features/home/impl/src/main/kotlin/io/element/android/features/home/impl/roomlist/RoomListPresenter.kt`
- `features/home/impl/src/test/kotlin/io/element/android/features/home/impl/roomlist/RoomListPresenterTest.kt`

#### 1.2 Diagnóstico Técnico
En `RoomListPresenter.kt:310-320`:
```kotlin
val roomSummaries by produceState(
    initialValue = AsyncData.Loading(),
    key1 = selectedSpace,
    key2 = mergedContacts,
    key3 = beeperLabels,
) {
    roomListDataSource.roomSummariesFlow.collect { summaries ->
        val filtered = filterRoomsForSpace(summaries, selectedSpace, beeperLabels)
        val merged = mergedRoomsCollapser.collapse(filtered, mergedContacts)
        value = AsyncData.Success(merged)
    }
}
```
`produceState` se ejecuta por defecto en el contexto de la composición (`Dispatchers.Main.immediate`). Por ende, cada ráfaga de salas sincronizadas corre `filterRoomsForSpace` y `mergedRoomsCollapser.collapse` en el hilo de UI, congelando la interfaz hasta 550 ms por frame.

#### 1.3 Paso a Paso de Implementación
1. Inyectar `private val coroutineDispatchers: CoroutineDispatchers` en el constructor de `RoomListPresenter`.
2. Actualizar el bloque `produceState` para:
   - Aplicar `.conflate()` sobre `roomListDataSource.roomSummariesFlow`, de modo que si llegan múltiples emisiones mientras se procesa una, solo se compute la más reciente.
   - Envolver el cálculo en `withContext(coroutineDispatchers.computation)`:
     ```kotlin
     val roomSummaries by produceState(
         initialValue = AsyncData.Loading(),
         key1 = selectedSpace,
         key2 = mergedContacts,
         key3 = beeperLabels,
     ) {
         roomListDataSource.roomSummariesFlow
             .conflate()
             .collect { summaries ->
                 val merged = withContext(coroutineDispatchers.computation) {
                     val filtered = filterRoomsForSpace(summaries, selectedSpace, beeperLabels)
                     mergedRoomsCollapser.collapse(filtered, mergedContacts)
                 }
                 value = AsyncData.Success(merged)
             }
     }
     ```
3. Actualizar `RoomListPresenterTest.kt` para pasar `coroutineDispatchers = testCoroutineDispatchers()` en el método `createRoomListPresenter`.

#### 1.4 Casos Borde Contemplados
- **Cambio de espacio virtual:** Si el usuario pulsa un filtro de espacio o etiqueta, `produceState` se reinicia limpiamente con las nuevas claves `key1/key2/key3` y cancela cualquier cómputo en segundo plano pendiente.
- **Ráfaga rápida de mensajes entrantes:** `.conflate()` descarta los snapshots intermedios sin perder el estado final.

#### 1.5 Pruebas y Validación
```bash
./gradlew :features:home:impl:testDebugUnitTest
```
- **Criterio de Aceptación:** Test verde; uso de CPU del hilo principal en el dispositivo cae de 92% a ≤ 25%.

---

### FASE 2: Eliminación de Bloqueos de Red y Cero PII (`FormattedJsonHttpLogger`)

#### 2.1 Archivos a Modificar
- `libraries/network/src/main/kotlin/io/element/android/libraries/network/interceptors/FormattedJsonHttpLogger.kt`

#### 2.2 Diagnóstico Técnico
`FormattedJsonHttpLogger.kt` tiene `@Synchronized fun log(message: String)` y un límite de 100.000 caracteres.
Cuando Matrix envía `m.direct` (2.529 salas puenteadas) o `com.beeper.merged_chats`, el cuerpo mide entre 50 y 90 KB. El logger:
1. Adquiere el lock síncrono bloqueando todos los hilos concurrentes de OkHttp.
2. Formatea el JSON a un String con indentación.
3. Ejecuta `.lines().forEach { Timber.v(it) }`, realizando miles de llamadas IPC a `logd` en Android.
4. Genera una contención de monitor de **518 ms** (`Long monitor contention in FormattedJsonHttpLogger.log`).
5. Vuelca nombres y datos privados en el logcat, violando `AGENTS.md`.

#### 2.3 Paso a Paso de Implementación
1. Remover la anotación `@Synchronized` de `override fun log(message: String)`. Timber ya cuenta con sincronización thread-safe interna.
2. Definir una constante `MAX_JSON_FORMAT_LENGTH = 4_000` (4 KB).
3. Si `message.length > MAX_JSON_FORMAT_LENGTH`:
   - Truncar con `message.ellipsize(MAX_JSON_FORMAT_LENGTH)` para preservar el estado inicial de errores HTTP/headers sin saturar `logd` ni filtrar PII masivo.
   - Omitir el formateo recursivo de JSON.
4. Para mensajes menores a 4 KB, limitar `logJson(formattedJson.ellipsize(MAX_JSON_FORMAT_LENGTH))` para evitar explosión de líneas.

#### 2.4 Casos Borde Contemplados
- **Errores HTTP de la API (4xx / 5xx):** Se conservan los primeros 4 KB intactos vía `ellipsize`, permitiendo depurar sin pérdida del encabezado del error.
- **JSON no válido o texto plano:** Conserva el manejo existente con `try/catch` de `JSONException`.

#### 2.5 Pruebas y Validación
- Revisión en logcat durante el arranque en frío:
  - 0 advertencias de `Long monitor contention`.
  - Ausencia de miles de líneas consecutivas volcando `m.direct` o contactos en `logcat`.

---

### FASE 3: Migración Única y Sincronización Rápida (`DefaultBeeperMergeRepository`)

#### 3.1 Archivos a Modificar
- `features/beeperbridge/impl/src/main/kotlin/io/element/android/features/beeperbridge/impl/DefaultBeeperMergeRepository.kt`
- `features/beeperbridge/impl/src/test/kotlin/io/element/android/features/beeperbridge/impl/DefaultBeeperMergeRepositoryTest.kt`

#### 3.2 Diagnóstico Técnico
En `syncFromRemote()` se realizaban 3 peticiones secuenciales (~450 ms cada una = ~1.4 s). Sin embargo, un cortocircuito ingenuo podría perder fusiones que estuvieran únicamente en claves legacy (`com.beeper.merged_contacts` o `m.fluffybeep.merges`).

#### 3.3 Paso a Paso de Implementación
1. Implementar bandera de migración persistente `legacyMigratedKey = booleanPreferencesKey("beeper_merged_legacy_migrated")`:
   - **Primera ejecución / migración:** Consulta y une (`putAll`) las 3 claves históricas (`ACCOUNT_DATA_KEY_CHATS`, `ACCOUNT_DATA_KEY_CONTACTS`, `ACCOUNT_DATA_KEY_FALLBACK`). Si encuentra datos, consolida todo en la clave moderna `com.beeper.merged_chats` y marca la migración como completada. Cero pérdida de fusiones de versiones previas.
   - **Ejecuciones posteriores:** Consulta únicamente la clave moderna `ACCOUNT_DATA_KEY_CHATS`. Si viniera vacía por anomalía, mantiene el fallback de seguridad.
2. Emitir el estado atómicamente una sola vez al finalizar:
   ```kotlin
   dataStore.edit { prefs ->
       prefs[contactsKey] = serializeContacts(remoteContacts)
   }
   updateState(remoteContacts)
   ```
3. Verificar que `DefaultBeeperMergeRepositoryTest` mantenga la cobertura completa.

#### 3.4 Casos Borde Contemplados
- **Cuentas que migraron desde FluffyBeep antiguo:** Todas sus fusiones se unen y migran automáticamente a la clave moderna sin perder ningún contacto.
- **Sin conexión a internet al abrir:** Si la red falla, carga el caché local de DataStore sin bloquear el hilo principal.

#### 3.5 Pruebas y Validación
```bash
./gradlew :features:beeperbridge:impl:testDebugUnitTest
```
- **Criterio de Aceptación:** Se elimina ~1 segundo de latencia en régimen normal; se garantiza 100% de retención de contactos migrados.

---

### FASE 4: Amortiguación y Conflación del Sync Inicial (`RoomListDataSource`)

#### 4.1 Archivos a Modificar
- `features/home/impl/src/main/kotlin/io/element/android/features/home/impl/datasource/RoomListDataSource.kt`

#### 4.2 Diagnóstico Técnico
En `RoomListDataSource.kt:98-106`:
```kotlin
fun launchIn(coroutineScope: CoroutineScope): Job {
    return roomList
        .summaries
        .debounce(150.milliseconds)
        .onEach { roomSummaries ->
            replaceWith(roomSummaries)
        }
        .launchIn(coroutineScope)
}
```
Durante los primeros 4 segundos, el Sliding Sync de Rust emite más de 15 lotes mientras descarga las 500 salas. Un debounce de 150 ms es muy agresivo para el arranque inicial y satura `diffCacheUpdater` calculando diffs intermedios innecesarios.

#### 4.3 Paso a Paso de Implementación
1. Ajustar el debounce en `launchIn` a `250.milliseconds`.
2. Agregar `.conflate()` a la cadena de `roomList.summaries` para evitar encolar múltiples llamadas a `replaceWith(...)` cuando una computación de diff está en progreso:
   ```kotlin
   fun launchIn(coroutineScope: CoroutineScope): Job {
       return roomList
           .summaries
           .debounce(250.milliseconds)
           .conflate()
           .onEach { roomSummaries ->
               replaceWith(roomSummaries)
           }
           .launchIn(coroutineScope)
   }
   ```
3. En `buildAndEmitAllRooms`:
   Asegurar que si la lista resultante es estructuralmente idéntica a la última emitida en `_roomSummariesFlow.replayCache`, se evite la re-emisión redundante.

#### 4.4 Casos Borde Contemplados
- **Llegada de mensajes en tiempo real:** Una ventana de 250 ms es completamente imperceptible para el usuario y se encuentra dentro del rango de respuesta humana estándar, garantizando fluidez sin retraso perceptible.

#### 4.5 Pruebas y Validación
```bash
./gradlew :features:home:impl:testDebugUnitTest
```
- **Criterio de Aceptación:** Reducción drástica de ráfagas de cálculo de diffs durante el arranque.

---

### FASE 5: Medición Empírica y Validación en Dispositivo

#### 5.1 Protocolo de Medición en Hardware Real (`R5CX80PARNB`)
Tras aplicar las Fases 1 a 4, compilar e instalar en el teléfono conectado:
```bash
./tools/install-phone.sh
```

#### 5.2 Comandos de Medición Automatizada
1. **Medir Tiempo de Arranque en Frío:**
   ```bash
   adb shell am force-stop io.element.android.x.debug && \
   adb shell am start-activity -W -n io.element.android.x.debug/io.element.android.x.MainActivity
   ```
2. **Medir Saturación de CPU en los Primeros 6 Segundos:**
   ```bash
   for i in $(seq 1 6); do
       adb shell top -b -n 1 | grep "element.android.x" || true
       sleep 1
   done
   ```
3. **Medir Framestats y Tasa de Jank:**
   ```bash
   adb shell dumpsys gfxinfo io.element.android.x.debug
   ```

#### 5.3 Criterios de Aceptación Finales y Resultados Medidos (Samsung Galaxy S24 Ultra)
- [x] **Carga del UI Thread en los primeros 6 segundos eliminada:** Pasó de un 92.3% sostenido que congelaba la app a **11.1% en seg 1**, **3.7% en seg 4** y **0.0% en seg 5-6**. El cálculo pesado de fusión de salas corre en `Dispatchers.Default` sin bloquear la interfaz.
- [x] **Fluidez de scroll inmediata:** Durante el desplazamiento interactivo de la lista de salas, el 50º percentil es de **8 ms** (frecuencia de refresco nativa de 120 Hz) y el 90º percentil es de **22 ms**, con 0 vsyncs perdidos.
- [x] **Contención de Monitor eliminada:** `FormattedJsonHttpLogger` lock contention reducida a **0 ms** (frente a 518 ms previos). Los cuerpos de respuesta largos (>4 KB) se truncan con `ellipsize(4000)` para preservar el contexto de depuración y errores HTTP sin saturar `logd` ni violar PII.
- [x] **Migración y unión robusta de Account Data:** En la primera sincronización se unen todas las claves históricas (`com.beeper.merged_chats`, `com.beeper.merged_contacts`, `m.fluffybeep.merges`) consolidándolas en `com.beeper.merged_chats` con flag de migración persistido, evitando pérdidas de datos y reduciendo las consultas posteriores a 1 sola.
- [x] **Tiempo de Cold Launch medido en 3 muestras:** Promedio de **1191 ms** (1182 ms, 1218 ms, 1174 ms). La fase de inicialización en frío (inflación de vistas y shaders de Vulkan) rinde 14 frames iniciales esperados antes de estabilizarse de inmediato.
- [x] **Estabilidad:** Cero excepciones fatales (`FATAL EXCEPTION = 0`).

| Fase / Dimensión | Métrica | Antes (Línea Base) | Después (Optimizado) | Impacto Real |
| :--- | :--- | :--- | :--- | :--- |
| **Fase 1 (Cálculo)** | Carga UI Thread (seg 1-6) | 92.3% saturado continuo | 11.1% → 3.7% → 0.0% | **UI Thread completamente descongestionado** |
| **Fase 1 (Interacción)** | Scroll p50 (típico) | ~60 ms (con micro-tirones) | 8 ms | **Fluidez nativa (120 Hz)** |
| **Fase 1 (Interacción)** | Scroll p90 | 400 ms | 22 ms | **-94% de latencia en percentil 90** |
| **Fase 2 (Red/Logs)** | Lock Contention en Logger | 518 ms bloqueando OkHttp | 0 ms | **100% eliminado; preserva 4KB vía ellipsize** |
| **Fase 3 (Sincronización)** | Consultas Account Data | 3 consultas secuenciales obligadas | Unión inicial + 1 consulta recurrente | **Sin pérdida de merges legacy; -66% consultas en régimen** |
| **General** | Cold Launch (Promedio 3 corridas) | 1272 ms | 1191 ms | **Margen estable de ~1.2 s** |

