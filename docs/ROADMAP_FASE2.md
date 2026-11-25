# Roadmap Maestro Fase 2: Animaciones, Multimedia, Llamadas, Buscador Multi-Avatar y Personalización Experimental

> **ESTADO: IMPLEMENTADO Y VERIFICADO AL 100% EN RELEASE**
> **APK Generado:** `app/build/outputs/apk/fdroid/release/app-fdroid-arm64-v8a-release.apk`
> **Paquete Oficial Target:** `io.element.android.x` (F-Droid Release)
> **Tests Unitarios:** Pasados satisfactoriamente en `beeperbridge:impl`, `home:impl`, `roomdetails:impl` y `messages:impl`.
> **Regla de Oro de Configuración:** Todas las opciones activables/desactivables se registraron bajo `FeatureFlags` con `isInLabs = true` en **Ajustes → Funciones Experimentales (Labs)**.
> **Regla Inviolable de Compilación:** Compilación exclusiva `assembleFdroidRelease` sin debug.

---

## Arquitectura Central de Ajustes Experimentales (`FeatureFlags.kt`)

Se incorporarán los siguientes flags reactivos en [`FeatureFlags.kt`](file:///home/kes/Documentos/Programando/elementx-beep/libraries/featureflag/api/src/main/kotlin/io/element/android/libraries/featureflag/api/FeatureFlags.kt):

| Enum Flag | Key en DataStore | Título en Experimental (Labs) | Default |
| :--- | :--- | :--- | :---: |
| `QuickCameraGalleryButton` | `feature.quick_camera_gallery_button` | Botón rápido de Cámara + Galería junto al micrófono | `true` |
| `StartInUnreadFilter` | `feature.start_in_unread_filter` | Abrir aplicación filtrando "No leídos" | `false` |
| `SquircleAvatars` | `feature.squircle_avatars` | Diseño de avatares Squircle en toda la app | `false` |
| `StickerAndCameraAnimations` | `feature.sticker_camera_animations` | Animaciones enriquecidas al guardar stickers y capturar fotos | `true` |

---

## 1. Animaciones al Agregar Stickers ("Mis Stickers")

### Diagnóstico Actual
- Al tocar "Agregar a Mis stickers" en el menú contextual de un mensaje (`MessagesPresenter.handleAddStickerToPack`), solo se guarda en Account Data (`im.ponies.user_emotes`) y se muestra un Toast plano.
- En [`StickerPickerBottomSheet.kt`](file:///home/kes/Documentos/Programando/elementx-beep/features/messages/impl/src/main/kotlin/io/element/android/features/messages/impl/messagecomposer/StickerPickerBottomSheet.kt), la cuadrícula (`LazyVerticalGrid`) renderiza los ítems de forma estática sin `animateItem()`.

### Plan de Implementación
1. **Overlay de Animación "Flying / Pop Sticker" en `MessagesView.kt`:**
   - Agregar estado efímero `addedStickerAnimationUrl: MediaSource?` en `MessagesState`.
   - Al ejecutar `TimelineItemAction.AddToStickers`, activar una animación superpuesta de **650 ms** con `Animatable`:
     - **Fase 1 (0–250 ms):** Escala elástica (`spring(dampingRatio = Spring.DampingRatioMediumBouncy)`) desde `0.4f` a `1.25f` en el centro con destello de estrella/corazón (`CompoundIcons.FavouriteSolid`).
     - **Fase 2 (250–650 ms):** Traslación parabólica + reducción de escala (`1.25f -> 0.2f`) y `alpha` hacia el botón de Stickers (`CompoundIcons.Favourite`) en la barra del compositor, seguido de un pulso en el ícono de Stickers y vibración háptica (`HapticFeedbackType.LongPress`).
2. **Animación de Inserción en `StickerPickerBottomSheet.kt`:**
   - Añadir `Modifier.animateItem(fadeInSpec = tween(250), placementSpec = spring(stiffness = Spring.StiffnessMediumLow))` y animación de entrada escalada al abrir el selector.

---

## 2. Botón de Cámara + Galería a la Izquierda del Micrófono y Animaciones de Captura (Estilo WhatsApp)

### Diagnóstico Actual
- En [`TextComposer.kt`](file:///home/kes/Documentos/Programando/elementx-beep/libraries/textcomposer/impl/src/main/kotlin/io/element/android/libraries/textcomposer/TextComposer.kt#L569-L595), a la derecha de la caja de texto solo existe el botón final (`endButtonParams`: Micrófono cuando el texto está vacío, Enviar cuando hay texto).
- La cámara actual (`MediaPickerCameraLauncher`) abre la cámara de sistema simple sin carrusel de galería previo/posterior.

### Plan de Implementación
1. **Botón de Cámara Rápida en `TextComposer.kt`:**
   - Controlado por `FeatureFlags.QuickCameraGalleryButton` (activable en Ajustes → Experimental).
   - Ubicado exactamente **a la izquierda del botón de micrófono** (entre `textInput()` y `VoiceMessageRecorderButtonIcon`).
   - Se oculta suavemente con `AnimatedVisibility(enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut())` cuando el usuario empieza a escribir texto o mientras graba un audio, igual que en WhatsApp.
2. **Modal/Hoja de Cámara con Tira de Galería Integrada (`QuickCameraGalleryBottomSheet.kt`):**
   - Al pulsar el botón de cámara rápida:
     - Abre una interfaz de captura rápida con **animación de obturador (shutter flash + contracción circular de 180 ms)** al tomar la foto.
     - Incluye en la parte inferior una **cinta horizontal deslizable (`LazyRow`) con las fotos/videos recientes de la galería (`MediaStore.Images` / `PhotoPicker`)** y un botón para expandir la galería completa, permitiendo elegir entre sacar foto al instante o adjuntar de la galería en un solo paso.
   - Al capturar o elegir, navega con transición `SharedBounds / ZoomIn` a `AttachmentsPreviewView`.

---

## 3. Conversión Automática de Imágenes HEIC/HEIF para Instagram

### Diagnóstico Raíz Exacto
En [`AndroidMediaPreProcessor.kt`](file:///home/kes/Documentos/Programando/elementx-beep/libraries/mediaupload/impl/src/main/kotlin/io/element/android/libraries/mediaupload/impl/AndroidMediaPreProcessor.kt#L89-L93) y líneas 177–228:
1. Cuando el usuario adjunta una foto `.heic` / `.heif` (`image/heic` o `image/heif`) de la galería de Samsung:
   - Si la compresión está desactivada (`shouldBeCompressed == false`), `processImageWithoutCompression()` sube el binario `.heic` crudo con `mimetype = "image/heic"`.
   - Incluso cuando la compresión está activa (`shouldBeCompressed == true`), `imageCompressor.compressToTmpFile()` genera un archivo JPEG en disco, ¡pero la línea 194 (`compressionResult.toImageInfo(mimeType = mimeType)`) le estampa el MIME original `"image/heic"`!
2. El bridge de Instagram (`mautrix-meta` / API Graph de Instagram) rechaza archivos con `mimetype = "image/heic"` o binarios HEIF.

### Plan de Implementación
1. **Detección y Transcodificación Forzada en `AndroidMediaPreProcessor.kt`:**
   - Añadir helper `String.isHeicOrHeif(): Boolean` (`equals("image/heic", true) || equals("image/heif", true) || equals("image/heic-sequence", true)`).
   - Si `imageMimeType.isHeicOrHeif()` es `true`:
     - Forzar siempre el paso por `BitmapFactory.decodeStream` + rotación EXIF (`ExifInterface`) + recodificación a `Bitmap.CompressFormat.JPEG` (calidad 95 si `compressImages == false`, o calidad optimizada estándar si `compressImages == true`).
     - Sobrescribir el `outputMimeType = MimeTypes.Jpeg` (`"image/jpeg"`) tanto en `ImageInfo.mimetype` como en el `MediaUploadInfo.Image` y asegurar extensión `.jpg` en el archivo temporal.
2. **Validación:** Cualquier foto HEIC tomada con cámara Samsung o iOS se enviará a Instagram, WhatsApp y Matrix como `image/jpeg` estándar con orientación EXIF preservada.

---

## 4. Abrir la Aplicación en Filtro "No Leídos" (Activable en Experimental)

### Diagnóstico Actual
- En [`RoomListFiltersPresenter.kt`](file:///home/kes/Documentos/Programando/elementx-beep/features/home/impl/src/main/kotlin/io/element/android/features/home/impl/filters/RoomListFiltersPresenter.kt#L20-L41), `filterSelectionStrategy` arranca siempre vacío (`emptyList()`), mostrando todos los chats.

### Plan de Implementación
1. **Inyección de `FeatureFlagService` en `RoomListFiltersPresenter`:**
   - Agregar `var hasAppliedInitialUnreadFilter by rememberSaveable { mutableStateOf(false) }`.
   - En un `LaunchedEffect(Unit)`: si `!hasAppliedInitialUnreadFilter` y `featureFlagService.isFeatureEnabled(FeatureFlags.StartInUnreadFilter)` es `true`, ejecutar `filterSelectionStrategy.select(RoomListFilter.Unreads)` y marcar `hasAppliedInitialUnreadFilter = true`.
   - De este modo, al abrir la app en frío entra directo en **No leídos**, pero permite al usuario desmarcar el chip "No leídos" libremente durante la sesión sin que se vuelva a forzar hasta el próximo inicio.

---

## 5. Botón de Llamar en el Header del Contacto: Selector "Llamada de Línea vs. Llamada de WhatsApp"

### Diagnóstico Actual
- En [`MessagesView.kt`](file:///home/kes/Documentos/Programando/elementx-beep/features/messages/impl/src/main/kotlin/io/element/android/features/messages/impl/MessagesView.kt#L516-L535), `MessagesMenuActions` solo muestra `CallMenuItem` (llamada Matrix/Element Call), y para llamadas telefónicas o WhatsApp el usuario tiene que entrar al perfil (`RoomDetails`).

### Plan de Implementación
1. **Detección de Capacidad Telefónica / WhatsApp en `MessagesState`:**
   - En `MessagesPresenter.kt`, resolver para la sala actual (y sus salas hermanas fusionadas si las tiene) el número telefónico (`phoneNumber`) y si posee canal de WhatsApp (`hasWhatsAppChannel`).
2. **Acción Inteligente de Llamada en `MessagesViewTopBar` (`MessagesMenuActions`):**
   - Si el contacto tiene número telefónico o canal de WhatsApp:
     - Al pulsar el ícono de teléfono en el header de la conversación, mostrar un diálogo/hoja rápida (`CallMethodSelectorBottomSheet` / `AlertDialog` compacto):
       1. **📞 Llamar por línea telefónica** (`tel:`) — muestra el número formateado (y si el contacto tiene múltiples números en la agenda, permite elegir cuál).
       2. **🟢 Llamar por WhatsApp** — abre directamente la ficha/llamada de WhatsApp (`content://com.android.contacts/data/...` MIME de llamada VoIP de WhatsApp o chat directo).
       3. **🔗 Llamada de Element Matrix** (si la sala soporta llamada Matrix nativa).

---

## 6. Miniaturas de Todos los Avatares del Contacto en el Buscador Global

### Diagnóstico Actual
- En [`GlobalSearchView.kt`](file:///home/kes/Documentos/Programando/elementx-beep/features/home/impl/src/main/kotlin/io/element/android/features/home/impl/search/GlobalSearchView.kt#L605-L730), los resultados de contactos muestran un único `Avatar` (el de la agenda de Android) y los resultados de salas muestran un único `Avatar` (el de la sala primaria), ocultando los avatares de las demás redes (Instagram, WhatsApp, Telegram).

### Plan de Implementación
1. **Enriquecimiento de Avatares Múltiples en `RoomListSearchDataSource.kt` y `GlobalSearchPresenter.kt`:**
   - Para cada contacto o sala fusionada encontrada en la búsqueda, recolectar la lista de `AvatarData` distintos de todas sus salas vinculadas (`contact.roomIds`) + el `photoUri` de la agenda local de Android.
2. **Componente `MultiAvatarCluster` / Tira de Miniaturas en `GlobalSearchView.kt`:**
   - Cuando un resultado tiene múltiples avatares (ej. foto de agenda + foto de WhatsApp + foto de Instagram):
     - Mostrar el avatar principal acompañado de las **miniaturas superpuestas en abanico / fila compacta (20 dp cada una con borde del color de su red: verde WhatsApp, magenta Instagram, azul Telegram)** junto al nombre del contacto.
     - Así podés identificar visualmente todas las fotos de perfil que esa persona usa en cada red directamente mientras escribís en el buscador.

---

## 7. Corrección de Nombres `(WhatsApp)` / `(Instagram)` en el Selector Inferior de Contactos Fusionados

### Diagnóstico Raíz Exacto
En [`TimelinePresenter.kt`](file:///home/kes/Documentos/Programando/elementx-beep/features/messages/impl/src/main/kotlin/io/element/android/features/messages/impl/timeline/TimelinePresenter.kt#L241-L263):
```kotlin
val overrideName = roomData?.overrideDisplayName?.takeIf {
    it.isNotBlank() && !it.equals(contact.displayName, ignoreCase = true)
}
val pillLabel = if (overrideName != null) {
    DisplayNameSanitizer.sanitize(overrideName).ifEmpty { overrideName }
}
```
- **Por qué falla:**
  1. Cuando el bridge nombra una sala como `"Juan Pérez (WhatsApp)"` o literalmente `"(WhatsApp)"` / `"(Instagram)"`, `overrideDisplayName != contact.displayName` da `true`.
  2. Si el nombre de la sala era `"(WhatsApp)"`, `DisplayNameSanitizer.sanitize("(WhatsApp)")` devuelve `""` (vacío), y el `.ifEmpty { overrideName }` **restaura literalmente `"(WhatsApp)"`**.
  3. En [`MergedContactSwitcher.kt`](file:///home/kes/Documentos/Programando/elementx-beep/features/beeperbridge/api/src/main/kotlin/io/element/android/features/beeperbridge/api/components/MergedContactSwitcher.kt), la píldora muestra ese texto crudo `"(WhatsApp)"` en lugar del nombre real del contacto o el identificador limpio de la red.

### Plan de Implementación
1. **Saneamiento Antes de Comparar en `TimelinePresenter.kt`:**
   - Primero sanitizar `roomData?.overrideDisplayName` con `DisplayNameSanitizer.sanitize(...)` y eliminar cualquier sufijo/prefijo entre paréntesis de nombres de red (`(WhatsApp)`, `(Instagram)`, `(Telegram)`, `(Signal)`, etc.).
   - Si tras sanitizar queda vacío o es igual al `contact.displayName` (o es un ID numérico/MXID crudo), tratar `overrideName = null`.
   - En `MergedChannelItem`:
     - Poblar siempre `contactName` con el nombre real resuelto (Agenda Android > `contact.displayName` sanitizado > nombre de sala sanitizado).
     - Poblar `pillLabel` con el nombre limpio + identificador útil (ej. `"WhatsApp"` o `"Instagram (@usuario)"` o el alias específico si difiere genuinamente del nombre principal, nunca `"(WhatsApp)"` entre paréntesis).

---

## 8. Diseño de Avatares "Squircle" en Todos los Menús (Activable en Experimental)

### Diagnóstico Arquitectónico
- En [`AvatarShape.kt`](file:///home/kes/Documentos/Programando/elementx-beep/libraries/designsystem/src/main/kotlin/io/element/android/libraries/designsystem/components/avatar/AvatarShape.kt#L17-L33), **absolutamente todos los avatares del sistema de diseño** (`UserAvatar`, `RoomAvatar`, `SpaceAvatar`) obtienen su recorte (`Modifier.clip(...)`) llamando a las funciones `@Composable`:
  - `AvatarType.User.avatarShape()`
  - `AvatarType.Room.avatarShape()`
  - `AvatarType.Space.avatarShape(avatarSize)`
- Además, existen avatares custom puntuales en `MergedContactSwitcher.kt` y `GlobalSearchView.kt` que usan `CircleShape`.

### Plan de Implementación
1. **Geometría Matemática `SquircleShape` en `libraries/designsystem/.../avatar/SquircleShape.kt`:**
   - Implementar un `Shape` vectorial con curvas cúbicas de Bézier de curvatura continua (superelipse suave estilo iOS / Samsung One UI, con radio de suavizado del 28%).
2. ** Estado Reactivo Global en `AvatarShape.kt`:**
   - Conectar `AvatarShape.kt` a un estado en memoria sincronizado con `FeatureFlags.SquircleAvatars` (hidratado al inicio en `ElementXApplication` / `RootPresenter` y actualizado instantáneamente al cambiar el switch en Experimental).
   - Cuando `SquircleAvatars` está activo:
     - `AvatarType.User.avatarShape()` → `SquircleShape`
     - `AvatarType.Room.avatarShape()` → `SquircleShape`
     - `AvatarType.Space.avatarShape()` → `SquircleShape`
     - Avatares de `MergedContactSwitcher`, `GlobalSearchView` y `RoomSummaryRow` → usan `currentAvatarShape()`.

---

## 9. Editor Unificado 3-en-1: Contacto del Teléfono (Android/Sync) + Fusión Beeper + Matrix

### Diagnóstico Actual
- Actualmente existen piezas separadas:
  - `EditContactDossierDialog` en `RoomDetailsView.kt` solo edita el JSON local/AccountData de `ContactDossier`.
  - La agenda del teléfono (`ContactsContract`) solo se lee (`READ_CONTACTS`) o se abre en la app externa de Contactos del sistema.
  - El nombre de la fusión (`MergedContact.displayName`) y las salas que componen la fusión no se pueden editar ni agregar/quitar desde un único panel unificado dentro del perfil del contacto.

### Plan de Implementación
1. **Permiso `WRITE_CONTACTS` y Servicio `AndroidContactEditor` en `BeeperContactResolver`:**
   - Añadir soporte de escritura mediante `ContentProviderOperation` sobre `ContactsContract.Data`:
     - Actualizar `CommonDataKinds.StructuredName.DISPLAY_NAME` de un `contactId` existente.
     - Actualizar/agregar números en `CommonDataKinds.Phone.NUMBER`.
     - Crear el contacto nativo en la cuenta de sincronización del teléfono si aún no existía en la agenda.
2. **Diálogo/Hoja Unificada `UnifiedContactAndMergeEditorSheet` en `RoomDetailsView.kt`:**
   - Un único botón **"Editar Contacto y Fusión"** en la cabecera del perfil que permite modificar **al mismo tiempo**:
     1. **Nombre del Contacto:** Al guardar, actualiza en una sola transacción:
        - El contacto en la **Agenda del Teléfono / Sync** (`ContactsContract`).
        - El `displayName` del **`MergedContact`** en Matrix Account Data (`com.beeper.merged_chats`).
        - El `displayName` override en **`BeeperBridgeService`** y el **`ContactDossier`**.
        - El nombre de la sala en **Matrix** (si el usuario tiene permiso o como alias local inmediato) y dispara `beeperContactResolver.invalidateCache()` para refrescar toda la UI al instante.
     2. **Teléfonos (WhatsApp/Línea) y `@usuario` de Instagram:**
        - Campos editables para fijar el número de WhatsApp (`customWhatsAppPhone`), teléfonos en la agenda de Android y el `@handle` exacto de Instagram (`customInstagramHandle`).
     3. **Gestión de Salas Fusionadas (Canales del Contacto):**
        - Lista interactiva de las salas actualmente unidas (WhatsApp, Instagram, Telegram, Matrix) con botón para **desvincular (`Unmerge`)** cualquiera de ellas o **vincular (`Add Room to Merge`)** otra sala buscándola ahí mismo sin salir del perfil.

---

## 10. Enrutamiento Exacto de Botones hacia el WhatsApp o Instagram Correspondiente

### Diagnóstico Raíz Exacto en [`DefaultBeeperAppLauncher.kt`](file:///home/kes/Documentos/Programando/elementx-beep/features/beeperbridge/impl/src/main/kotlin/io/element/android/features/beeperbridge/impl/DefaultBeeperAppLauncher.kt) y [`RoomDetailsPresenter.kt`](file:///home/kes/Documentos/Programando/elementx-beep/features/roomdetails/impl/src/main/kotlin/io/element/android/features/roomdetails/impl/RoomDetailsPresenter.kt)
1. **Falso positivo de usuario de Instagram por `roomName` (Líneas 174–179 de `DefaultBeeperAppLauncher.kt`):**
   - `extractInstagramUserOrId` hacía:
     ```kotlin
     if (clean.matches(Regex("[a-zA-Z0-9._]{1,30}"))) return clean
     ```
     Si un chat de **WhatsApp** se llamaba `"Franco"` (una sola palabra sin espacios), ¡lo detectaba como si tuviera cuenta de Instagram `@Franco` y mostraba/abría un perfil de Instagram inexistente!
2. **Fallo con IDs numéricos de Instagram (`@instagram_178414...:beeper.local`):**
   - `INSTAGRAM_ID_REGEX` extrae el ID numérico del bot (`178414...`) y `openInstagram` lo manda a `https://ig.me/m/178414...`. La app de Instagram **falla al abrir `ig.me/m/` con un número** porque exige el `@username` alfanumérico (o abrir por perfil/handle real).
3. **Sufijos `(WhatsApp)` impidiendo resolver teléfonos en salas LID:**
   - En `extractWhatsAppPhone`, cuando la sala usa WhatsApp LID (`@whatsapp_lid-...`), buscaba en la agenda con `roomName` crudo (`"Juan Perez (WhatsApp)"`), fallando el match exacto contra `"Juan Perez"` en la agenda de Android.
4. **Salas hermanas en contactos fusionados:**
   - Si estás parado en la pestaña de Instagram de un contacto fusionado y tocás el botón de WhatsApp (o viceversa), `RoomDetailsPresenter` pasaba solo `room.roomId.value` (la sala actual) en vez de inspeccionar los miembros cargados de la sala hermana correspondiente (`whatsappRoomId` / `instagramRoomId`).

### Plan de Implementación
1. **Resolución Cruzada de Salas Hermanas en `RoomDetailsPresenter.kt` y `MessagesPresenter.kt`:**
   - Para contactos fusionados, consultar directamente la sala hermana de `BeeperNetwork.WHATSAPP` para obtener su teléfono/miembro real, y la sala hermana de `BeeperNetwork.INSTAGRAM` (más `customInstagramHandle` y `contactDossier`) para obtener su `@username` real.
2. **Corrección de `extractInstagramUserOrId` y `openInstagram`:**
   - Eliminar el falso positivo de `roomName` cuando la sala no es de red Instagram.
   - Priorizar siempre el `@username` alfanumérico (`customInstagramHandle` > handle en `ContactDossier` > handle extraído del displayName/topic de la sala de Instagram) por encima del ID numérico del bridge.
3. **Corrección de `extractWhatsAppPhone` y `openWhatsApp`:**
   - Sanitizar siempre `roomName` con `DisplayNameSanitizer.sanitize(roomName)` antes de consultar `BeeperContactResolver.resolveContactCached`.
   - Normalizar el número (incluyendo prefijo internacional si falta) para que `whatsapp://send?phone=...` abra siempre la conversación exacta de esa persona en WhatsApp.

---

## Orden de Ejecución Propuesto

```mermaid
flowchart TD
    F1["Fase 1: FeatureFlags en Ajustes > Experimental (Labs)"] --> F2["Fase 2: SquircleShape Global en AvatarShape.kt y vistas Beeper"]
    F2 --> F3["Fase 3: Fix (WhatsApp)/(Instagram) en Switcher + Abrir en No Leídos"]
    F3 --> F4["Fase 4: Conversión HEIC -> JPEG para Instagram en AndroidMediaPreProcessor"]
    F4 --> F5["Fase 5: Enrutamiento exacto a WhatsApp/Instagram + Selector Llamada en Header"]
    F5 --> F6["Fase 6: Editor Unificado 3-en-1 (Agenda Teléfono + Fusión + Matrix) + Multi-Avatar en Buscador"]
    F6 --> F7["Fase 7: Animación al agregar Stickers + Botón Cámara con Galería junto al Micrófono"]
    F7 --> F8["Fase 8: Compilación assembleFdroidRelease e Instalación en S24 Ultra"]
```
