# Roadmap Maestro ElementX-Beep (v26.11.0 + Estabilidad + Mejoras Beeper)

> [!CAUTION]
> **REGLA INVIOLABLE DE COMPILACIÓN Y RENDIMIENTO:**
> - **PROHIBIDO** compilar o instalar variantes Debug (`assembleDebug`, `installDebug`, `io.element.android.x.debug`).
> - **SIEMPRE** compilar, probar en dispositivo e instalar únicamente la versión **Release** (`./gradlew assembleFdroidRelease` o `./tools/install-phone.sh --release`), paquete `io.element.android.x`, garantizando optimización R8 completa y máximo rendimiento a 120 FPS.

---

## EJE 1: Corrección Definitiva de Bugs y Crashes Detectados (Diagnóstico Forense ADB)

### 1.1 Crash en Background Push (`FetchPushForegroundService` en Android 14–17)
- **Diagnóstico Forense:**
  - Los 6 crasheos del 2 de noviembre (`20:03`, `20:08`, `20:09`, `21:38`, `21:39`) en `dumpsys activity exit-info` ocurrieron con `importance=400` (`IMPORTANCE_CACHED`) e `importance=125` (`IMPORTANCE_FOREGROUND_SERVICE`), espaciados por 53 segundos (reintento automático de `WorkManager`).
  - Cuando la pantalla está apagada (`!powerManager.isInteractive`), `DefaultFetchPushForegroundServiceManager` invoca `ContextCompat.startForegroundService(context, intent)`.
  - En Android 14–17 (One UI 8/9), si el proceso fue despertado por un broadcast de UnifiedPush (`ntfy`) sin exención temporal de energía (`PowerExemptionManager`), `ServiceCompat.startForeground()` lanza `ForegroundServiceStartNotAllowedException` dentro de `FetchPushForegroundService.onCreate()`.
  - El código actual captura la excepción (`isOnForeground = false`) y en `onStartCommand()` llama a `stopSelf()`. Sin embargo, en Android OS, haber llamado a `startForegroundService()` obliga por contrato a ejecutar `startForeground()` con éxito; llamar a `stopSelf()` sin haber entrado en foreground dispara igualmente un crash fatal en el hilo principal: `RemoteServiceException$ForegroundServiceDidNotStartInTimeException`.
- **Plan de Corrección:**
  - **Archivos:**
    - `libraries/push/impl/src/main/kotlin/io/element/android/libraries/push/impl/push/DefaultFetchPushForegroundServiceManager.kt`
    - `libraries/push/impl/src/main/kotlin/io/element/android/libraries/push/impl/push/FetchPushForegroundService.kt`
  - **Acción:**
    1. En Android 14+ (`UPSIDE_DOWN_CAKE`), verificar antes de llamar a `startForegroundService` si la app está en estado elegible para iniciar FGS o adquirir directamente un `PowerManager.PARTIAL_WAKE_LOCK` con timeout de 60 segundos desde `DefaultFetchPushForegroundServiceManager` cuando se ejecuta en background por `UnifiedPush`, evitando iniciar el `FetchPushForegroundService` cuando el sistema operativo lo rechazará.
    2. Sincronizar con las mejoras de upstream en `FetchPendingNotificationsWorker`.

### 1.2 Resolución del `ANR Type 3` (Timeout de 60.008 ms en Background Sync) y Pushes Cuadruplicados en `ntfy`
- **Diagnóstico Forense:**
  - El 6 de noviembre a las `23:15:15` (`pid=19923`), el sistema registró `AnrInfo(anrId=777, anrType=3, timeoutMillis=60008, isUserPerceptible=false)`.
  - Además, el `logcat` en vivo muestra que la app `ntfy` en el teléfono mantiene **2 suscripciones huérfanas** enviando broadcasts al paquete extinto `io.element.android.x.debug` (`upxwcSjMUriN6Q` con 18.280 mensajes y `upgmBQs5ybc09S` con 9.175 mensajes) además de la suscripción legítima de `io.element.android.x` (`upZDbe58JHt6kl`).
  - Cuando llegan ráfagas de mensajes de WhatsApp/Instagram, el `sync-on-push` en v26.09.3 suscribe todas las salas sin límite y no cancela el sync previo al encolarse uno nuevo, superando el límite de 60 segundos del servicio de fondo.
- **Plan de Corrección:**
  - **Archivos:**
    - `libraries/push/impl/` y `libraries/matrix/impl/` (integración de commits upstream `33cbb99385`, `86f4076d80`, `d7d455f608`, `d701ae52b9`).
  - **Acción:**
    1. Limitar la suscripción de `sync-on-push` a las **20 salas más recientes** (`86f4076d80` + `d7d455f608`).
    2. Cancelar inmediatamente el sync de fondo activo apenas entra un nuevo push en la cola (`d701ae52b9`).
    3. Limpiar vía ADB / base de datos de `ntfy` o endpoint Matrix (`/_matrix/client/v3/pushers`) los pushers antiguos de `chat.fluffy.fluffychat.data_message` e `io.element.android.x.debug` para eliminar el tráfico triplicado/cuadruplicado.

### 1.3 Eliminación de `runBlocking` en Rutas Críticas de Inicio y Navegación
- **Diagnóstico Técnico:**
  1. `libraries/push/impl/src/main/kotlin/io/element/android/libraries/push/impl/notifications/channels/NotificationChannels.kt:180`: ejecuta `runBlocking { appPreferencesStore.getNotificationSoundChannelConfig() }` dentro del bloque `init` de `DefaultNotificationChannels`, bloqueando el hilo llamador con lectura/escritura en DataStore.
  2. `features/home/impl/src/main/kotlin/io/element/android/features/home/impl/HomeFlowNode.kt:292`: ejecuta `val room = runBlocking { matrixClient.getJoinedRoom(navTarget.roomId) } ?: error("Room ... not found")`, capaz de bloquear el hilo principal de navegación o lanzar `IllegalStateException` si la sala aún no está en caché.
- **Plan de Corrección:**
  - Mover la inicialización y migración de canales de sonido en `DefaultNotificationChannels` al `coroutineScope` inyectado (`@AppCoroutineScope`) con valores por defecto seguros en memoria hasta que emita el `Flow`.
  - Resolver `SelectNewOwnersWhenLeavingRoom` de forma asíncrona segura sin `error(...)` fatal.

### 1.4 Prevención de `OutOfMemoryError` (OOM) en Envío de Medios Efímeros ("View Once")
- **Diagnóstico Técnico:**
  - En `features/messages/impl/src/main/kotlin/io/element/android/features/messages/impl/attachments/preview/AttachmentsPreviewPresenter.kt:614`, la función `sendViewOnceMedia` ejecuta `mediaUploadInfo.file.readBytes()`, cargando el archivo multimedia entero en un `ByteArray` en el heap de Java. Para un video de 50–100 MB, esto provoca un `OutOfMemoryError` inmediato.
- **Plan de Corrección:**
  - Imponer validación de tamaño máximo seguro antes de leer bytes en memoria o delegar la subida por stream/archivo nativo del SDK, liberando referencias inmediatamente tras subir a `mxc://`.

---

## EJE 2: Mejoras y Correcciones a Nuestras Implementaciones (Beeper, WhatsApp, Instagram, Contactos y Voz)

### 2.1 Unificación de Contactos y Resolución de Puentes (`features/beeperbridge` & `features/home`)
1. **Soporte para Identificadores LID de WhatsApp (`@whatsapp_lid-...`):**
   - **Problema actual:** Versiones modernas de `mautrix-whatsapp` asignan MXIDs basados en LID (`@whatsapp_lid-123456:dominio`) en lugar del número de teléfono. Hoy `BeeperAppLauncher.extractWhatsAppPhone` devuelve `null` si el MXID contiene `"lid-"`, perdiendo el botón de llamar, el botón de abrir WhatsApp y la sugerencia de fusión por teléfono.
   - **Mejora:** En `RoomDetailsPresenter` y `MergeCandidateScorer`, cuando el MXID sea un LID, usar el `displayName` sanitizado de la sala para buscar coincidencias exactas en `BeeperContactResolver` (libreta de Android) o en `BeeperDossierRepository`. Si el contacto existe en la agenda de Android, recuperar su número E.164 desde la agenda y habilitar automáticamente **Llamar por línea**, **Abrir WhatsApp** y **Sugerencia de fusión**.
2. **`ContactsContentObserver` Reactivo en Tiempo Real:**
   - **Problema actual:** `DefaultBeeperContactResolver` mantiene una caché en memoria de los contactos de Android, pero si agregás o editás un número/nombre en la agenda del teléfono (o sincroniza DAVx5/Radicale en segundo plano), la app no se entera hasta reiniciarla.
   - **Mejora:** Registrar un `ContentObserver` sobre `ContactsContract.Contacts.CONTENT_URI` con `debounce(500.milliseconds)` en `Dispatchers.IO` que incremente automáticamente `contactsVersion` e invalide la caché cuando cambie la agenda del sistema.
3. **Preservación de Borrador al Cambiar de Canal en `MergedContactSwitcher`:**
   - **Problema actual:** Al estar escribiendo un mensaje en WhatsApp y tocar el chip de Instagram en `MergedContactSwitcher` (arriba del compositor) para cambiar de sala in-place, el texto en el compositor queda en la sala anterior.
   - **Mejora:** Pasar el borrador de texto actual en memoria (`draftText`) al cambiar entre salas hermanas de un mismo `MergedContact`, para que puedas seguir escribiendo sin perder ni una letra.

### 2.2 Llamadas, Lanzador Nativo (`BeeperAppLauncher`) y Ficha Dossier (`features/roomdetails`)
1. **Selector Multi-Número y Multi-Cuenta en Acciones Rápidas (`ContactDossierCard`):**
   - **Problema actual:** `DossierFastActions` ya recopila listas completas (`whatsAppPhones`, `instagramHandles`, `dialablePhones`) tanto de las salas fusionadas como de todos los números del contacto en la agenda Android, pero al pulsar **Llamar**, **WhatsApp** o **Instagram** en `ContactDossierCard`, ejecuta la acción directamente con `.first()`.
   - **Mejora:** Si el contacto tiene un único número/usuario, abrirlo en 1 toque como hasta ahora. Si tiene **2 o más números/cuentas** (ej. móvil personal + trabajo, o cuenta principal de IG + secundaria), desplegar un `DropdownMenu` limpio con los números formateados (`PhoneNormalizer.formatForDisplay`) o `@handles` para elegir cuál usar.
2. **Notificación Interactiva de Llamada Entrante de WhatsApp:**
   - **Problema actual:** En `DefaultNotifiableEventResolver.kt:234`, cuando llega un mensaje `"Incoming call. Use the WhatsApp app to answer"`, se llama a `BeeperAppLauncher.launchWhatsApp(..., wakeScreen = true)`. Sin embargo, en Android 14–17 las restricciones de `BAL` (*Background Activity Launch*) pueden bloquear `startActivity()` desde segundo plano si el teléfono está bloqueado.
   - **Mejora:** Además del intento de lanzamiento directo, construir la notificación con categoría `NotificationCompat.CATEGORY_CALL`, prioridad máxima y dos botones de acción (`NotificationCompat.Action`) que tienen exención garantizada de BAL al tocarlos:
     - **[Abrir WhatsApp]** (`PendingIntent` directo al deep link de WhatsApp).
     - **[Devolver llamada GSM]** (`PendingIntent` con `Intent.ACTION_DIAL` al número del remitente).
3. **Extracción y Fusión Automática de Hechos Biográficos con Gemini (`dossier_updates`):**
   - **Mejora:** En `DefaultBeeperAiSummaryService.kt`, cuando se solicita actualizar la ficha con IA desde `ContactDossierCard`, enviar el `ContactDossier` actual como contexto (`knownDossier`) al bot, parsear el bloque JSON de novedades (`education`, `occupation`, `location`, `birthday`, `keyEvents`), fusionarlo sin pisar datos manuales mediante `BeeperDossierRepository` y mostrar un `Snackbar` con opción **"Deshacer"**.

### 2.3 Transcripción de Notas de Voz (`features/voicetranscription` & `libraries/push`)
1. **Actualización en Vivo de la Notificación Push tras Transcribir en Background:**
   - **Problema actual:** En `DefaultNotifiableEventResolver.kt:218`, cuando `isAutoTranscribeVoiceNotesEnabled` está activo, se lanza `transcriptionService.transcribeAudio(...)` en una corrutina asíncrona (`resolverScope.launch`), pero la notificación ya se emitió con el texto genérico *"Nota de voz"* y nunca se refresca cuando termina Gemini.
   - **Mejora:** Al completarse `transcribeAudio(...)` exitosamente en `resolverScope`, actualizar el cuerpo de la notificación activa en el `NotificationDrawerManager` con `"🎙️ $transcribedText"` de forma silenciosa (`setOnlyAlertOnce(true)`), para que al mirar la pantalla de bloqueo ya leas el audio transcripto sin que vuelva a sonar el teléfono.
2. **Pulido de UI en `VoiceTranscriptionView`:**
   - Reemplazar `Toast.makeText` por feedback nativo de portapapeles de Android 13+ / `Snackbar`, usar strings localizados de `temporary.xml` en lugar de literales hardcodeados y añadir `@PreviewsDayNight`.

---

## EJE 3: Merge con Element X Upstream (`v26.09.3` → `v26.11.0`, 692 commits) y Mapa de Superposiciones

### 3.1 Aviso de Superposiciones Detectadas (Ellos vs. Nosotros)

Tras analizar los **692 commits** de `upstream/main` hasta la versión **`v26.11.0`**, existen **8 áreas donde los cambios oficiales de Element X se superponen directamente con nuestras implementaciones**:

| # | Área / Archivos en Conflicto | Qué hizo Element X Oficial (`v26.11.0`) | Qué tenemos implementado Nosotros | Estrategia de Resolución en el Merge |
| :--- | :--- | :--- | :--- | :--- |
| **1** | **Búsqueda Global**<br>`GlobalSearchPresenter.kt`<br>`GlobalSearchView.kt`<br>`HomePresenter.kt` | Activaron el flag de búsqueda global por defecto (`#7890`), agregaron un worker de indexación en background (`#7860`), botones para borrar ítems del historial (`#7816`), mantienen resultados previos mientras se tipea (`c00f2c9d7a`), cartel de "límite de 3 meses" (`82ab3cec71`) y movieron los strings de búsqueda al módulo `home`. | Integramos `MergedRoomsCollapser` (1 persona = 1 fila), búsqueda por nombre de la agenda de Android (`BeeperContactResolver.searchContacts`) cruzando teléfonos E.164 con MXIDs, y `BeeperStackedNetworkBadges` en las filas de resultados. | **Conservar ambos:** Adoptar la nueva UI de historial, el worker de backfill y el cartel de 3 meses de ellos, e inyectar nuestro `MergedRoomsCollapser` + resolución de agenda Android + `BeeperStackedNetworkBadges` sobre el flujo de resultados de ellos. |
| **2** | **Barra Superior y Home**<br>`HomeView.kt`<br>`HomeTopBar.kt`<br>`RoomListPresenter.kt` | Eliminaron la librería `Haze` (`30e518d0a5`) porque ahora usan la barra flotante; agregaron contador total de no leídos (`totalUnreadCountFlow` como propiedad), emoji de estado junto al avatar y anuncio de swipe multi-cuenta. | Tenemos el botón de **Resumen IA / Chat IA (`Sparkles`)** en `HomeTopBar`, las pestañas/filtros de **Beeper Labels y Espacios Virtuales**, y el colapso de contactos en `coroutineDispatchers.computation`. | **Conservar ambos:** Quitar `Haze` como hicieron ellos, usar la nueva `HomeTopBar` con contador total de no leídos, y re-anclar nuestro ícono de IA + barra de etiquetas Beeper y `MergedRoomsCollapser`. |
| **3** | **Vista de Sala y Timeline**<br>`MessagesView.kt`<br>`TimelinePresenter.kt`<br>`TimelineView.kt` | Agregaron **selección múltiple de mensajes y reenvío múltiple** (`#7761`, `51c06b4bec`), eliminaron `TimelineProvider` (`8e2740fc1d`), dejaron de pasar la lista completa de miembros a la fábrica del timeline (`36f360cdaf`) e indexan ítems fuera del Main Thread (`c4054cdef6`). | En `MessagesView` tenemos `MergedContactSwitcher` arriba del compositor, cambio de sala in-place, botón **Manual Read (`MarkAsRead`)** y `AiChatBottomSheet`. En `TimelinePresenter` tenemos las acciones de transcripción de voz. | **Altamente beneficioso:** Las optimizaciones de timeline de ellos mejoran drásticamente la velocidad de apertura de chats. Adaptar constructores sin `TimelineProvider` y mantener intactos el `MergedContactSwitcher`, el botón Manual Read y el sheet de IA. |
| **4** | **Notas de Voz en Timeline**<br>`TimelineItemVoiceView.kt` | Mostraron el tiempo de posición de búsqueda (*seek position time*) mientras el usuario arrastra la barra de progreso del audio (`425ce5ef0c`). | Debajo de la fila del reproductor de audio renderizamos `VoiceTranscriptionView` (botón de transcribir con Gemini, resumen en viñetas y texto expandible). | **Conservar ambos:** Mantener la mejora visual del *seek time* de ellos en el reproductor superior y nuestro bloque `VoiceTranscriptionView` justo debajo dentro de la columna de `TimelineItemVoiceView`. |
| **5** | **Ajustes de Notificaciones**<br>`NotificationSettingsView.kt`<br>`NotificationSettingsPresenter.kt` | Rediseñaron por completo `NotificationSettingsView.kt` (369 líneas) según el nuevo diseño Figma de Compound (`bfd67862d8`), extrajeron sub-composables y movieron la carga de distribuidores push fuera del Main Thread (`865cca6764`). | Agregamos selectores de tono personalizado para mensajes y llamadas (`showMessageSoundDialog`) y el ajuste de **Cooldown de Notificaciones Grupales** (`groupNotificationCooldownMinutes`). | **Adaptar a nuevo diseño:** Adoptar la nueva estructura modular de `NotificationSettingsView` de ellos e insertar nuestros ítems de *Sonido personalizado* y *Cooldown de grupos* como secciones nativas de Compound dentro de la nueva vista. |
| **6** | **Motor Push y Notificaciones**<br>`DefaultNotifiableEventResolver.kt`<br>`NotificationCreator.kt` | Mejoraron `sync-on-push` (máx. 20 salas recientes + cancelación al entrar nuevo push), agregaron soporte para recibir notificaciones de múltiples sesiones en el mismo dispositivo (`#7977`) y limpiaron notificaciones leídas en otros dispositivos (`#7846`). | Agregamos `NotificationCooldownEngine`, canales por red/etiqueta (`NotificationChannels`), auto-transcripción de notas de voz en push y detección de llamada entrante de WhatsApp. | **Sinergia directa:** Las mejoras de `sync-on-push` de ellos resuelven nuestro ANR de fondo (Punto 1.2). Integrar nuestro `NotificationCooldownEngine`, canales por etiqueta, auto-transcripción y detector de llamadas dentro de las nuevas firmas multi-cuenta. |
| **7** | **Detalles de Sala (Perfil)**<br>`RoomDetailsPresenter.kt`<br>`RoomDetailsView.kt` | Agregaron el punto de extensión `RoomDetailsExtension` (`#7781`, luego limpiaron PTT experimental), eliminaron `TimelineProvider` y unificaron el uso de `ClipboardHelper` sin feedback duplicado en Android 13+. | Agregamos `ContactDossierCard`, `DossierFastActions` (Llamar, WhatsApp, Instagram, Contacto, Mapa), `MergeSuggestionCard`, gestión de salas fusionadas y botón de Resumen IA. | **Fusión limpia:** Los cambios de ellos en `RoomDetails` son pequeños (~30 líneas). Adaptar la firma sin `TimelineProvider` y conservar íntegras nuestras tarjetas de Dossier, Acciones Rápidas y Sugerencias de Fusión. |
| **8** | **Matrix Rust SDK `v26.11.05` y Metro `1.4.5`**<br>`JoinedRustRoom.kt`<br>`libs.versions.toml` | Actualizaron Rust SDK a `v26.11.05`, reemplazaron `Room.members()` por `Room.membersFetchingGlobalProfiles()` (`cba0d3d0b8`), cambiaron `roomInfoFlow` para usar `sdk.Room.roomInfoUpdates` (`9ab7a68759`), agregaron `UtdCause.MALFORMED` y fijaron Metro en `1.4.5` (`84b10dfe8e`). | `DefaultBeeperBridgeService` y `JoinedRustRoom` consultan miembros e información de sala del SDK. | Actualizar llamadas en `DefaultBeeperBridgeService` / `JoinedRustRoom` a la API `v26.11.05` y aprovechar el movimiento de wrappers del SDK a dispatchers de fondo (`c27f12b108`). |

---

### 3.2 Secuencia de Ejecución Paso a Paso

1. **Fase 0 — Respaldo Seguro del Árbol de Trabajo Actual:**
   - Crear commit/rama de respaldo con todos los cambios locales actuales (`backup-pre-26.11.0-merge`) para garantizar rollbacks instantáneos y cero pérdida de código.
2. **Fase 1 — Merge de `upstream/main` (`v26.11.0`) y Resolución de las 8 Superposiciones:**
   - Ejecutar `git merge upstream/main --no-commit`.
   - Resolver metódicamente los conflictos en los 8 bloques documentados en la tabla 3.1, actualizando las firmas del Rust SDK `v26.11.05` y regenerando/sincronizando los recursos de strings en `temporary.xml`.
3. **Fase 2 — Aplicación de las Correcciones de Bugs (Eje 1):**
   - Aplicar el fix de `FetchPushForegroundService` / WakeLock en Android 14–17 (1.1).
   - Verificar integración del límite de 20 salas y cancelación en `sync-on-push` + limpieza de suscripciones `ntfy` duplicadas (1.2).
   - Eliminar los dos `runBlocking` en `NotificationChannels.kt` y `HomeFlowNode.kt` (1.3).
   - Asegurar el manejo de memoria en `sendViewOnceMedia` (1.4).
4. **Fase 3 — Implementación de Mejoras Funcionales (Eje 2):**
   - Resolución de contactos WhatsApp con LID mediante cruce por nombre con la agenda Android (2.1.1).
   - `ContactsContentObserver` reactivo en `DefaultBeeperContactResolver` (2.1.2).
   - Preservación del borrador de texto al alternar canales en `MergedContactSwitcher` (2.1.3).
   - Menú desplegable multi-número / multi-handle en `ContactDossierCard` (2.2.1).
   - Notificación de llamada de WhatsApp con `CATEGORY_CALL` y botones de acción directa (2.2.2).
   - Actualización silenciosa de la notificación push al finalizar la auto-transcripción de voz en segundo plano (2.3.1).
5. **Fase 4 — Verificación Unitaria, Compilación Release e Instalación en el S24 Ultra:**
   - Ejecutar tests unitarios de los módulos afectados (`beeperbridge`, `voicetranscription`, `home`, `roomdetails`, `push`).
   - Compilar e instalar **exclusivamente en modo Release**:
     ```bash
     ./gradlew assembleFdroidRelease
     ./tools/install-phone.sh --release
     ```
   - Verificar en el dispositivo (`R5CX80PARNB`): arranque en frío, 0 excepciones en `logcat`, 120 FPS en scroll y funcionamiento de llamadas, WhatsApp, Instagram, unificación de contactos y transcripción de voz.
