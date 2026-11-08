# Roadmap y Arquitectura: Transformación de ElementX-Beep a Cliente de Comunicaciones y Contactos Unificado (People-Centric)

Este documento define la arquitectura integral, el contexto de integración y el plan de implementación por fases para transformar el fork **ElementX-Beep** (Android) desde un modelo de mensajería tradicional sala-céntrico hacia un **Centro de Comunicaciones y Contactos Unificado (Persona-céntrico)**.

---

## 1. Contexto, Diagnóstico y Visión de Producto

### 1.1 El Problema: El Paradigma Sala-céntrico de Matrix
Por diseño original, Element X y la especificación de Matrix modelan las interacciones basadas en salas (`RoomId`):
1. **Fragmentación Multicanal:** Si un contacto ("Juan Pérez") se comunica mediante WhatsApp e Instagram (vía puentes `mautrix`), y a su vez posee una cuenta Matrix nativa, Element X lo trata como tres salas independientes y no vinculadas.
2. **Duplicación en Búsqueda:** La búsqueda global arroja múltiples entradas idénticas ("Juan Pérez (WhatsApp)", "Juan Pérez (Instagram)", "Juan Pérez"), degradando la experiencia de usuario.
3. **Desconexión de la Libreta Nativa (CardDAV / Android):** La información enriquecida que ya reside en el dispositivo (sincronizada vía Radicale, Nextcloud, Google Contacts o DAVx5 con `ContactsContract`) permanece aislada de las conversaciones.
4. **Fragilidad de Acciones Rápidas:** Mecanismos delegados en companions estáticos generaron fallos de recursión infinita (`StackOverflowError` en `DefaultBeeperAppLauncher`).

### 1.2 La Visión Objetivo: Paradigma Persona-céntrico
La entidad fundamental de primer orden deja de ser la sala y pasa a ser la **Persona (`UnifiedContact`)**:
- **Identidad Física Unificada:** Centralizada a partir de la libreta nativa de Android (`ContactsContract`) sincronizada vía CardDAV/Radicale (nombre canónico, teléfonos, avatar, notas, direcciones y cumpleaños).
- **Transportes de Comunicación:** WhatsApp, Instagram, Telegram, Signal, Matrix nativo y llamadas telefónicas tradicionales se consideran *vías de transporte* asociadas a la persona.
- **Búsqueda Global Deduplicada:** Buscar a una persona devuelve una única entidad con los badges de los canales conectados.
- **Inteligencia Ambiental Contextual (Gemini):** Extracción y contraste en tiempo real de datos biográficos (estudios, ocupación, mudanzas, eventos de vida) persistidos en Matrix Account Data (`com.beeper.contact_dossiers`).

```
PARADIGMA ANTERIOR (Matrix Core):
Room [!abc:server] ──► Member [@whatsapp_...:server] ──► Mensajes aislados
Room [!def:server] ──► Member [@instagram_...:server] ──► Mensajes aislados

PARADIGMA OBJETIVO (ElementX-Beep):
UnifiedContact ("Juan Pérez")
  ├── Identidad Física: Libreta de Android (CardDAV/Radicale) -> [Teléfono, Cumpleaños, Avatar]
  ├── Canales / Transportes Matrix:
  │     ├── WhatsApp DM (!abc:server / @whatsapp_54911...:server)
  │     ├── Instagram DM (!def:server / @instagram_juan:server)
  │     └── Matrix Nativo (!ghi:server / @juan:servidor.org)
  ├── Ficha de Inteligencia (Gemini):
  │     └── [Estudios, Ocupación, Residencia/Mudanzas, Eventos clave]
  └── Acciones Nativas Directas:
        └── [Llamada GSM (ACTION_DIAL), Abrir CardDAV (QuickContact), WhatsApp, Instagram]
```

---

## 2. Mapa de Fases de Implementación (Milestones)

```
┌────────────────────────────────────────────────────────────────────────┐
│ FASE 1: Núcleo de Dominio Unificado & Reactividad SO (Ejes A y E)     │
│ - Modelo UnifiedContact & BeeperAppLauncher anti-recursión             │
│ - ContactsContentObserver reactivo (<16ms) & Permisos en runtime       │
└──────────────────────────────────┬─────────────────────────────────────┘
                                   │
┌──────────────────────────────────▼─────────────────────────────────────┐
│ FASE 2: People Profile Hub & Selector de Transporte (Eje C)           │
│ - Rediseño de RoomDetailsView hacia perfil de persona                  │
│ - Barra de acciones rápidas nativas & Ficha de Inteligencia            │
└──────────────────────────────────┬─────────────────────────────────────┘
                                   │
┌──────────────────────────────────▼─────────────────────────────────────┐
│ FASE 3: Búsqueda Global Deduplicada (Eje B)                           │
│ - Interceptor de búsqueda: 1 persona con badges en vez de N salas     │
└──────────────────────────────────┬─────────────────────────────────────┘
                                   │
┌──────────────────────────────────▼─────────────────────────────────────┐
│ FASE 4: Agregación en Bandeja Principal (Eje B)                       │
│ - Agrupación opcional en RoomListDataSource (Inbox unificado)          │
└──────────────────────────────────┬─────────────────────────────────────┘
                                   │
┌──────────────────────────────────▼─────────────────────────────────────┐
│ FASE 5: Inteligencia Continua con Gemini & Sincronización Nube (Eje D)│
│ - Feedback loop de novedades biográficas & Matrix Account Data         │
└────────────────────────────────────────────────────────────────────────┘
```

---

## FASE 1: Núcleo de Dominio Unificado y Reactividad del Sistema Operativo (Ejes A y E)

### 1.1 Objetivo Principal y Valor de Usuario
Crear el motor reactivo de dominio que ensamble en segundo plano la libreta del sistema con los puentes de Matrix. Eliminar el fallo crítico de recursión en lanzadores (`StackOverflowError`) y proveer una caché indexada en memoria con tiempos de acceso inferiores a 16 ms sin bloquear el hilo principal de Compose.

### 1.2 Módulos Afectados
- `features/beeperbridge/api`: Modelos `UnifiedContact`, `ContactChannel`, interfaz `UnifiedPeopleRepository`.
- `features/beeperbridge/impl`: `DefaultUnifiedPeopleRepository`, `ContactsContentObserver`, `DefaultBeeperAppLauncher` (corrección de recursión infinita).
- `features/beeperbridge/test`: Fakes y pruebas unitarias con corrutinas y Turbine.

### 1.3 Contratos Técnicos

#### Modelo de Dominio (`features/beeperbridge/api/src/main/kotlin/.../UnifiedContact.kt`)
```kotlin
package io.element.android.features.beeperbridge.api

import androidx.compose.runtime.Immutable
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.collections.immutable.ImmutableList

@Immutable
data class UnifiedContact(
    val id: String, // mergeId o contactId o primaryRoomId
    val displayName: String,
    val avatarUrl: String?,
    val systemContactId: Long?,
    val phones: ImmutableList<String>,
    val birthday: String?,
    val channels: ImmutableList<ContactChannel>,
    val dossier: ContactDossier?,
    val lastActiveTimestamp: Long?,
)

@Immutable
data class ContactChannel(
    val type: ChannelType,
    val roomId: RoomId?,
    val recipientId: String, // MXID o teléfono normalizado o handle
    val isDirect: Boolean,
    val lastMessageTimestamp: Long? = null,
) {
    enum class ChannelType {
        WHATSAPP,
        INSTAGRAM,
        TELEGRAM,
        SIGNAL,
        MATRIX,
        PHONE_CALL,
    }
}

interface UnifiedPeopleRepository {
    val contactsFlow: StateFlow<List<UnifiedContact>>
    fun getContactById(id: String): UnifiedContact?
    fun findContactForRoom(roomId: RoomId): UnifiedContact?
    fun findContactByPhoneOrName(phone: String?, name: String?): UnifiedContact?
    suspend fun forceRefresh()
}
```

#### Observador de Libreta y Reactividad (`ContactsContentObserver`)
```
[ContentProvider: ContactsContract]
        │
        ▼ (onChange notification)
[ContactsContentObserver]
        │
        ▼ (debounce 300ms)
[DefaultUnifiedPeopleRepository]
        ├── 1. Consultar Android Contacts Provider (CardDAV/Radicale)
        ├── 2. Consultar BeeperMergeRepository (com.beeper.merged_contacts)
        ├── 3. Consultar BeeperBridgeService (mautrix-whatsapp / mautrix-meta)
        ├── 4. Consultar BeeperDossierRepository (com.beeper.contact_dossiers)
        ▼
[_contactsFlow.update { newIndex }] ──► Emitido síncronamente a la UI (<16ms)
```

#### Corrección del Lanzador de Intents (`DefaultBeeperAppLauncher.kt`)
Desacoplar de forma estricta el `Companion` del singleton para evitar la invocación circular mutua:
```kotlin
override fun dialPhoneNumber(phone: String): Boolean {
    val clean = phone.filter { it.isDigit() || it == '+' }
    if (clean.isBlank()) return false
    return try {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    } catch (e: Exception) {
        Timber.e(e, "Error al discar llamada nativa")
        false
    }
}
```

### 1.4 Plan de Migración y Compatibilidad
- Si el usuario no otorga el permiso `READ_CONTACTS`, el repositorio funciona exclusivamente con las salas y metadatos de Matrix, degradando con elegancia sin bloqueos.
- Salas grupales estándar sin vinculación a personas físicas se excluyen del índice unificado.

### 1.5 Testing y Verificación
- Pruebas en `DefaultUnifiedPeopleRepositoryTest`:
  - Fusión de sala de WhatsApp (`@whatsapp_...`) con contacto de Android con idéntico número de teléfono.
  - Actualización reactiva tras recibir evento en `ContactsContentObserver`.
- Verificación en dispositivo real: Despacho de llamada sin `StackOverflowError`.

---

## FASE 2: People Profile Hub y Selector de Transporte (Eje C)

### 2.1 Objetivo Principal y Valor de Usuario
Transformar la pantalla de detalles del chat (`RoomDetails`) en una **Ficha de Contacto Unificada** cuando la conversación sea 1:1 o provenga de un puente. Permitir cambiar entre transportes (enviar mensaje por WhatsApp, abrir Instagram o llamar por teléfono) desde un único punto centralizado.

### 2.2 Módulos Afectados
- `features/roomdetails/impl`: `RoomDetailsPresenter.kt`, `RoomDetailsView.kt`, `ContactDossierCard.kt`.
- `features/roomdetails/impl/components`: `UnifiedChannelSelectorBar.kt`, `UnifiedFactSection.kt`.
- `libraries/ui-strings`: Cadenas de internacionalización para transportes y acciones.

### 2.3 Contratos Técnicos

#### Estado y Eventos (`RoomDetailsState.kt` / `RoomDetailsEvent.kt`)
```kotlin
data class RoomDetailsState(
    // ... campos existentes ...
    val unifiedContact: UnifiedContact?,
    val activeChannel: ContactChannel.ChannelType,
    val availableChannels: ImmutableList<ContactChannel>,
    val isDossierEditable: Boolean,
    val eventSink: (RoomDetailsEvent) -> Unit,
)

sealed interface RoomDetailsEvent {
    // ... eventos existentes ...
    data class SwitchChannel(val channel: ContactChannel) : RoomDetailsEvent
    data class LaunchChannelIntent(val channel: ContactChannel) : RoomDetailsEvent
    data class DialPhone(val phoneNumber: String) : RoomDetailsEvent
    data object OpenNativeContactCard : RoomDetailsEvent
    data class SaveDossier(val dossier: ContactDossier) : RoomDetailsEvent
}
```

#### Diagrama de Componentes de UI
```
┌─────────────────────────────────────────────────────────────┐
│                      Juan Pérez                             │
│               [Avatar unificado CardDAV]                    │
├─────────────────────────────────────────────────────────────┤
│  [📞 Llamar]  [💬 WhatsApp]  [📸 Instagram]  [👤 Contacto]  │ ◄── Selector de Acciones
├─────────────────────────────────────────────────────────────┤
│  FICHA DE INTELIGENCIA (CardDAV + Gemini)                   │
│  🎓 Estudios: Lic. en Informática (UBA)                     │
│  💼 Trabajo: Desarrollador Android Senior                   │
│  📍 Ubicación: Belgrano, CABA                               │
│  🎂 Cumpleaños: 14 de Noviembre (Sincronizado de Libreta)   │
│  🗓️ Eventos: Mudanza en Junio 2024                          │
│                                                             │
│       [ ✏️ Editar Ficha ]      [ 🔄 Actualizar con IA ]     │
└─────────────────────────────────────────────────────────────┘
```

### 2.4 Plan de Migración y Compatibilidad
- Las salas grupales (>3 personas) preservan los componentes estándar de Element X (roles, moderación, miembros, notificaciones).
- Si la libreta nativa no tiene foto de perfil, se utiliza el avatar de Matrix o WhatsApp/Instagram.

### 2.5 Testing y Verificación
- Previews de Compose (`@PreviewsDayNight`) para estados:
  - Contacto completamente unificado con 3 canales.
  - Contacto con libreta pero sin puentes vinculados.
  - Estado vacío con opciones de edición.

---

## FASE 3: Búsqueda Global Deduplicada (Eje B)

### 3.1 Objetivo Principal y Valor de Usuario
Evitar resultados repetidos en la búsqueda. Al ingresar el nombre de un contacto, el usuario obtiene **una sola tarjeta de contacto** con accesos directos a sus canales en lugar de entradas fragmentadas.

### 3.2 Módulos Afectados
- `features/home/impl`: `RoomListDataSource.kt`, `RoomListPresenter.kt`.
- `features/roomselect/impl` y `features/usersearch/impl`: Filtros de selección de salas y usuarios.

### 3.3 Contratos Técnicos

#### Flujo de Filtrado y Deduplicación
```
[Input Usuario: "Juan"]
         │
         ▼
[RoomListDataSource.filterRooms(query)]
         ├── 1. Búsqueda de salas en Matrix Rust SDK
         ▼
[UnifiedSearchInterceptor]
         ├── 2. Coincidencias en UnifiedPeopleRepository.contactsFlow
         ├── 3. Deduplicación: Fusiona salas que comparten UnifiedContact.id
         ▼
[Lista Final de Resultados]:
  - UnifiedPersonItem("Juan Pérez", canales: [WhatsApp, Instagram, Matrix])
  - StandardRoomItem("Grupo de la Familia")
```

#### Contrato de Salida
```kotlin
sealed interface SearchResultItem {
    data class UnifiedPerson(
        val contact: UnifiedContact,
        val matchingHighlight: String,
        val primaryChannel: ContactChannel,
        val availableChannels: ImmutableList<ContactChannel>,
    ) : SearchResultItem

    data class StandardRoom(
        val roomSummary: RoomSummary,
    ) : SearchResultItem
}
```

### 3.4 Plan de Migración y Compatibilidad
- Búsquedas por identificadores técnicos de Matrix (`!sala:dominio` o `#alias:dominio`) se procesan directamente sin deduplicación.

### 3.5 Testing y Verificación
- Pruebas unitarias en `UnifiedSearchInterceptorTest`: simular 3 salas del mismo contacto y confirmar la emisión de un único ítem de resultado.

---

## FASE 4: Agregación en Bandeja Principal (Eje B)

### 1. Objetivo Principal y Valor de Usuario
Ofrecer la opción de colapsar en la lista principal de conversaciones los múltiples hilos del mismo contacto en una **Conversación Unificada**, mostrando el último mensaje sin importar el transporte de procedencia.

### 2. Módulos Afectados
- `features/home/impl/datasource`: `RoomListDataSource.kt`, `RoomSummaryListProcessor.kt`.
- `features/home/impl/components`: `RoomSummaryRow.kt` (soporte para indicador visual multicanal).
- `libraries/preferences/impl`: Ajuste configurable en Beeper Bridge Settings.

### 3. Contratos Técnicos
```kotlin
class UnifiedRoomSummaryProcessor @Inject constructor(
    private val peopleRepository: UnifiedPeopleRepository,
    private val preferencesStore: AppPreferencesStore,
) {
    fun process(rawSummaries: List<RoomSummary>): List<RoomSummary> {
        if (!preferencesStore.isUnifiedInboxEnabled()) return rawSummaries

        val processed = mutableListOf<RoomSummary>()
        val seenContacts = mutableSetOf<String>()

        for (summary in rawSummaries) {
            val contact = peopleRepository.findContactForRoom(summary.roomId)
            if (contact != null) {
                if (seenContacts.add(contact.id)) {
                    processed.add(summary.toUnifiedSummary(contact))
                }
            } else {
                processed.add(summary)
            }
        }
        return processed
    }
}
```

### 4. Plan de Migración y Compatibilidad
- Función controlada por Feature Flag / Preferencia de usuario. Desactivada por defecto para preservar el flujo clásico si se prefiere.

### 5. Testing y Verificación
- Pruebas con Turbine verificando que nuevos eventos en una sala de WhatsApp reordenan correctamente la fila unificada en el timeline de inicio.

---

## FASE 5: Inteligencia Continua y Contraste con Gemini (Eje D)

### 1. Objetivo Principal y Valor de Usuario
Integrar la IA de forma no intrusiva: al generar resúmenes o procesar audios/mensajes, Gemini evalúa la información conocida del contacto frente al nuevo contenido, detecta hitos (cambio de trabajo, mudanza, eventos) y actualiza la ficha del contacto automáticamente o mediante confirmación.

### 2. Módulos Afectados
- `features/beeperbridge/impl`: `DefaultBeeperAiSummaryService.kt`, `DefaultBeeperDossierRepository.kt`.
- `/opt/matrix/gemini-bot` (VPS): `index.js` (parser `dossier_updates` y contraste de prompt).
- `Manuales/`: Mantenimiento de `Bot_Gemini.md`.

### 3. Contratos Técnicos y Sincronización Remota

#### Flujo de Retroalimentación de Inteligencia
```
[Element X solicita Resumen] ──► POST /_api/gemini/summarize (con knownDossier)
                                             │
                                             ▼
                               [matrix-gemini-bot en VPS]
                                             │
                                             ▼
                               [Respuesta con ```dossier_updates```]
                                             │
                                             ▼
                               [DefaultBeeperAiSummaryService en Android]
                                             │
                                             ├──► Notificación sutil en UI
                                             ├──► BeeperDossierRepository.mergeExtractedFacts()
                                             └──► Sincronización en Matrix Account Data
```

#### Esquema en Matrix Account Data (`com.beeper.contact_dossiers`)
```json
{
  "com.beeper.contact_dossiers": {
    "dossiers": {
      "contact_juan_perez": {
        "education": "Lic. en Sistemas (UBA)",
        "occupation": "Tech Lead",
        "location": "Córdoba Capital",
        "birthday": "1992-11-14",
        "keyEvents": [
          "Mudanza a Córdoba en Octubre 2026",
          "Ingreso como Tech Lead"
        ],
        "lastUpdated": 1790877000000
      }
    }
  }
}
```

### 4. Plan de Migración y Compatibilidad
- Almacenamiento local prioritario (offline-first) en Jetpack DataStore con sincronización oportunista hacia la cuenta de Matrix.
- Si no se detectan novedades en la conversación, la ficha preexistente no sufre alteraciones.

### 5. Testing y Verificación
- Pruebas unitarias de fusión (`mergeExtractedFacts`) asegurando preservación de campos no modificados y orden cronológico de eventos.

---

## 3. Matriz de Riesgos y Mitigación

| Riesgo Técnico | Impacto | Estrategia de Mitigación |
| :--- | :--- | :--- |
| **Consultas pesadas a `ContactsContract`** | Jank en Compose (>16 ms) | Indexación asíncrona en `Dispatchers.IO` activada por `ContactsContentObserver`; la UI lee un `StateFlow` en memoria síncrono. |
| **Inconsistencias tras reinicio de puentes** | Pérdida de vinculación de salas | Uso de prefijos canónicos estables (`@whatsapp_...`, `@instagram_...`) y normalización telefónica estándar E.164. |
| **Recursión de llamadas nativas** | `StackOverflowError` | Eliminación de companions circulares; uso directo de `context.startActivity()` con `Intent.ACTION_DIAL`. |
| **Multi-dispositivo sin servidor propio** | Desincronización de fichas | Persistencia del dossier en Matrix Account Data (`com.beeper.contact_dossiers`). |
