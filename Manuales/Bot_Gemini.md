# Manual del Bot de Gemini en Matrix (`matrix-gemini-bot`)

Este manual describe en profundidad la arquitectura, funcionamiento, red, sistema de cookies, comandos y capacidades del bot de inteligencia artificial `@gemini:francomusco.duckdns.org` desplegado en la infraestructura Matrix.

---

## 1. Visión General y Propósito

El bot de Gemini funciona como un asistente conversacional multicanal e inteligente dentro de Matrix / Element X:
- **Respuestas conversacionales:** Charla fluida con memoria de hilo.
- **Multimodalidad:** Análisis de imágenes y **transcripción precisa de notas de voz**.
- **Resúmenes de salas de chat:** Capacidad de resumir conversaciones de puentes (WhatsApp, Instagram, etc.).
- **Privacidad estricta:** Las consultas sobre chats ajenos o audios privados son efímeras (`temporary: true`), impidiendo que se almacenen en los registros de Google.
- **Enrutamiento residencial vía Tailscale:** Todo el tráfico saliente a Google se canaliza por el proxy residencial de Argentina (`pb-tv`), evitando el bloqueo de cookies por IP de datacenter.

---

## 2. Arquitectura de Red y Conectividad

```
[Usuario en Element X / Matrix]
              │
              ▼
   [Matrix Synapse (synapse:8008)]
              │
              ▼ (Eventos Matrix / Timeline)
   [matrix-gemini-bot (Puerto 3000)]
         │                  │
         │ (Descargas MXC)  │ (Tráfico a Google Gemini)
         ▼                  ▼
 [Synapse Media Store]  [Proxy SOCKS5 Tailscale (172.18.0.1:5040)]
                            │
                            ▼ (Exit Node: pb-tv - IP Residencial 190.173.75.203)
                    [Google Gemini Web / API]
```

### Características Técnicas de Red:
1. **Contenedor:** `matrix-gemini-bot` en red Docker `matrix-net` (IP interna `172.18.0.11`).
2. **Proxy:** `socks5://172.18.0.1:5040`. Gestionado por `tailscaled` en el host del VPS.
3. **Tráfico Interno Directo:** La comunicación con Synapse (`http://synapse:8008`) se hace de forma directa en la red interna de Docker sin sobrecargar el túnel de Tailscale.

---

## 3. Modos de Operación y Autenticación

El bot admite dos motores de ejecución con control manual estricto:

### A. Modo Cookies Web (Predeterminado - `web`)
- Utiliza la sesión activa de **Google Gemini Web** mediante cookies de sesión (`__Secure-1PSID` y `__Secure-1PSIDTS`).
- **Ventajas:** Aprovecha las capacidades del modelo avanzado de Gemini, beneficios de cuenta personal y mayor privacidad.
- **Regla de oro:** Si las cookies caducan, el bot **NO** cambia automáticamente a la API; notifica de inmediato al usuario para renovarlas.

### B. Modo API Studio (Manual - `api`)
- Utiliza Google AI Studio API (`generativelanguage.googleapis.com`).
- Se activa únicamente de forma explícita con el comando `!api` cuando el usuario así lo decide.

---

## 4. Transcripción de Notas de Voz y Multimedia

El bot procesa mensajes `m.image` y `m.audio`:
1. **Detección de formato:** Reconoce archivos `.ogg` (Opus), `.m4a`, `.mp3`, `.wav`.
2. **Parche de MIME Types:** Sube el archivo al servicio de almacenamiento de Google con el `Content-Type` correcto (`audio/ogg`, `audio/mp4`, etc.) en lugar de genérico binario.
3. **Instrucciones Inteligentes:**
   - Si se envía la nota de voz sola, transcribe palabra por palabra en español y, si el audio contiene una pregunta, responde a ella en la sección `💡 Respuesta / Comentario:`.
   - Si se envía con un comentario (ej: *"extraé los nombres y fechas"*), ejecuta la orden directamente sobre la transcripción.
4. **Caché Persistente en Servidor (`data/transcriptions.json`):**
   - Cada transcripción generada (ya sea solicitada por Element X Android vía `/chat` o enviada directo en el chat) se almacena indexada por su URI `mxc://`.
5. **Inyección Automática en Resúmenes y Consultas de Sala (`getRoomMessages`):**
   - Cuando se solicita un resumen (`!resumir` o desde Element X) o se hace una pregunta contextual sobre el chat, el bot recupera los eventos de Synapse.
   - En lugar de enviar un ciego `[Nota de voz enviada]`, el bot busca la transcripción en su caché e inyecta:  
     `[Nota de voz transcrita: "...texto exacto del audio..."]`
   - Si una nota de voz reciente no estaba en caché, el bot la transcribe al vuelo con la API antes de alimentar el prompt. De este modo, Gemini **siempre conoce y analiza el contenido de los audios** al resumir o responder.
6. **Limpieza:** Los archivos temporales generados en `/tmp` se borran inmediatamente tras el procesamiento.

---

## 5. Menú de Conversaciones, Sincronización Web y Rotación Semanal (`!chats` / `!pin`)

El bot incluye un sistema de administración de hilos sincronizado con tu cuenta de **Google Gemini Web** con política de retención y privacidad:
- **Chat Centralizado / Dedicado:** Todas las interacciones conversacionales estándar del bot en Matrix reutilizan el mismo hilo persistente semanal en lugar de generar decenas de chats efímeros aislados en la barra lateral de Google.
- **Rotación Automática Semanal (Política de 7 Días):**
  - Cada chat activo registra su timestamp de creación en `/opt/matrix/gemini-bot/data/conversations.json`.
  - Si el chat activo supera los **7 días** de antigüedad (o si ocurre un error de ventana de contexto/sesión):
    1. El bot invoca el RPC interno de Google `GzXR5e` (`batchexecute`) para **eliminar de forma remota el chat anterior** de tu cuenta de Google.
    2. Descarta la referencia local y abre un nuevo chat fresco semanal (`Gemini Matrix Chat [Semana DD/MM]`).
    3. Un cron en segundo plano verifica la expiración cada 6 horas.
  - Las conversaciones fijadas manualmente con `!pin` están protegidas y **no** se eliminan automáticamente.
- **Sincronización Automática con Gemini Web (RPC `MaZiqc`):** Cada vez que escribís `!chats`, el bot consulta el endpoint de Google (`BardChatUi/data/batchexecute`) a través de tu proxy residencial de Tailscale. Descarga automáticamente las conversaciones recientes creadas en tu navegador o aplicación oficial de Gemini y las integra en el menú de Matrix con la etiqueta `(Web)`.
- **Memoria de Hilos:** Podés cambiarte a cualquiera de tus conversaciones web o creadas en Matrix y seguir el diálogo exactamente en ese contexto.

| Comando | Función |
| :--- | :--- |
| `!chats` | Sincroniza con Google Web y muestra fijadas y las 10 más recientes. |
| `!chat <núm / P#>` | Cambia a esa conversación (ej: `!chat 2` o `!chat P1`). |
| `!pin` | Fija la conversación activa para protegerla de la rotación semanal. |
| `!pin <núm> [título]` | Fija una de las conversaciones recientes (ej: `!pin 3 Proyecto`). |
| `!unpin P1` o `!desfijar P1` | Desfija una conversación para que vuelva al flujo de rotación. |
| `!renombrar <título>` | Renombra el chat activo o indicado. |
| `!nuevo` | Fuerza la rotación inmediata y abre un nuevo hilo limpio desde cero. |
| `!chat info` | Muestra el estado del hilo activo (título, ID, antigüedad, mensajes, fijado). |

---

## 6. Comandos de Control y Diagnóstico

- `!modo`: Menú de ajuste entre Cookies y API.
- `!web`: Fuerza el modo Cookies (por defecto).
- `!api`: Fuerza el modo API manual.
- `!cookie <1PSID> <1PSIDTS>`: Carga o renueva las cookies de sesión en caliente.
- `!estado`: Diagnóstico completo de conexiones, cookies, hilos guardados y proxy Tailscale.
- `!resumir <contacto o grupo>`: Busca en los puentes y genera un resumen efímero.
- `!ayuda`: Lista completa de comandos.

---

## 7. Mantenimiento y Ubicación de Archivos en Servidor

- **Código fuente:** `/opt/matrix/gemini-bot/index.js`
- **Datos persistentes:** `/opt/matrix/gemini-bot/data/`
  - `config.json`: Modo, cookies activas y estado de validación.
  - `conversations.json`: Historial de conversaciones guardadas y fijadas.
- **Comandos de servicio:**
  ```bash
  # Ver registros en vivo
  sudo docker logs -f --tail 50 matrix-gemini-bot

  # Reiniciar bot tras actualización
  sudo docker restart matrix-gemini-bot
  ```

---

## 8. Renderizado de Markdown y Texto Enriquecido (`marked`)

El bot incluye un compilador de Markdown a HTML estándar de Matrix (`org.matrix.custom.html`):
- **Motor:** Librería `marked` (GitHub Flavored Markdown habilitado con saltos de línea automáticos).
- **Compatibilidad con Element X:** Al compilar el Markdown directamente en el backend, los clientes móviles y de escritorio renderizan de forma nativa:
  - **Negritas y Cursivas:** `<strong>` y `<em>`.
  - **Bloques de Código:** `<pre><code>` con sintaxis resaltada y botón de copiado rápido en Compose.
  - **Listas:** Viñetas (`<ul><li>`) y listas numeradas (`<ol><li>`).
  - **Encabezados:** `<h1>` a `<h6>`.
  - **Fallback:** En caso de fallo o para clientes que solo lean texto plano, el campo `body` preserva el texto crudo original sin alterar.

---

## 9. Endpoints HTTP REST para Element X Android (`/_api/gemini/chat` y `/_api/gemini/summarize`)

El bot expone un servidor HTTP interno en el puerto 3000 (accesible vía Caddy / Synapse reverse proxy bajo `/_api/gemini/*` o directamente en `$baseUrl/*`) para dotar a Element X Android de capacidades de IA de baja latencia y privacidad garantizada:

### A. Endpoint de Transcripción y Chat Efímero (`POST /chat` o `POST /_api/gemini/chat`)
- **Propósito:** Transcripciones de notas de voz palabra por palabra (`features/voicetranscription`), respuestas conversacionales sobre salas de chat y consultas directas de asistentes (cliente nativo `gemini-desktop` / CLI).
- **Cabeceras:** `Content-Type: application/json`
- **Cuerpo (JSON) - Caso 1: Transcripción / Consulta de Sala de Chat:**
  ```json
  {
    "query": "Transcribe este audio palabra por palabra",
    "room_id": "!sala:servidor.org",
    "audio_mxc": "mxc://servidor.org/MediaID123",
    "temporary": true
  }
  ```
- **Cuerpo (JSON) - Caso 2: Consulta Directa de Asistente (ej: `gemini-desktop`):**
  ```json
  {
    "query": "lies of p como conseguir el final",
    "temporary": true,
    "mode": "auto",
    "history": [
      { "role": "user", "content": "..." },
      { "role": "assistant", "content": "..." }
    ]
  }
  ```
- **Campos:**
  - `query` *(string, requerido)*: Prompt o consulta a realizar.
  - `room_id` *(string, opcional)*: Si se especifica, el bot inspecciona la sala de Matrix. Si se omite, opera como asistente general sin restringir la respuesta al historial de ninguna sala.
  - `audio_mxc` *(string, opcional)*: URI MXC del archivo de audio para que el bot lo descargue desde Synapse, detecte sus magic bytes (`OggS`, `ID3`, `ftyp`, `RIFF`) y lo envíe a Gemini.
  - `files` *(array de objetos, opcional)*: Archivos o imágenes adjuntas codificadas en base64 para análisis multimodal (`[{ name, mimeType, data }]`). Compatible tanto con Google Gemini Web como con Google AI Studio.
  - `temporary` *(boolean, opcional, por defecto `true`)*: Exige sesión efímera sin persistencia en el historial web de Google.
  - `mode` *(string, opcional)*: Forzar modo de resolución (`"auto"`, `"web"`, `"api"`). En `"auto"`, si las cookies caducan, recurre de inmediato a Google AI Studio (`gemini-3.5-flash-lite`).
  - `history` *(array, opcional)*: Historial de mensajes previos `[{ role, content }]` para mantener contexto multi-turno.
- **Respuesta:**
  ```json
  {
    "ok": true,
    "transcription": "Texto transcrito palabra por palabra del audio...",
    "reply": "Respuesta completa de Gemini...",
    "source": "web",
    "cookie_status": "valid"
  }
  ```

### B. Endpoint de Conversaciones y Sincronización Web (`GET /_api/gemini/conversations` y `POST /_api/gemini/conversations/sync`)
- **Propósito:** Permitir a clientes externos (como `gemini-desktop`) recuperar y sincronizar hilos de conversación directamente desde la cuenta de Google Gemini Web (mediante RPC `MaZiqc`), reconociendo qué chats están fijados (`isPinned: true`) idéntico a la web.
- **Respuesta (`GET /_api/gemini/conversations`):**
  ```json
  {
    "ok": true,
    "active_id": "c_1c43b21b3c3cf1de",
    "conversations": [
      {
        "id": "c_fff440ecd60f9c2f",
        "cid": "c_fff440ecd60f9c2f",
        "title": "Parche ALSA para ASUS Vivobook S 15",
        "isRemote": true,
        "isPinned": true,
        "createdAt": "2026-10-01T19:17:09.716Z"
      },
      {
        "id": "c_8976101af83b469b",
        "cid": "c_8976101af83b469b",
        "title": "Laxasia's Human Classification and Weaknesses",
        "isRemote": true,
        "isPinned": false,
        "createdAt": "2026-10-01T19:17:09.716Z"
      }
    ]
  }
  ```

### C. Endpoint de Control de Modo (`POST /_api/gemini/mode`)
- **Propósito:** Cambiar dinámicamente el modo de resolución del bot (`"auto"`, `"web"`, `"api"`).
- **Cuerpo (JSON):**
  ```json
  { "mode": "auto" }
  ```

### D. Endpoint de Resúmenes y Contraste de Ficha de Contacto (`POST /summarize` o `POST /_api/gemini/summarize`)
- **Propósito:** Generar resúmenes estructurados de conversaciones en puentes (WhatsApp, Instagram, etc.), contrastar datos biográficos conocidos con los mensajes recientes y extraer automáticamente novedades del perfil.
- **Cabeceras:** `Content-Type: application/json`
- **Cuerpo (JSON):**
  ```json
  {
    "room_id": "!sala:servidor.org",
    "limit": 50,
    "knownDossier": {
      "education": "Ingeniería en Sistemas (UBA)",
      "occupation": "Tech Lead en Empresa X",
      "location": "Palermo, Buenos Aires",
      "birthday": "15 de mayo",
      "keyEvents": ["Se mudó en 2024", "Adoptó un perro"]
    }
  }
  ```
- **Campos:**
  - `room_id` *(string, requerido)*: ID de la sala Matrix a resumir.
  - `limit` *(number, opcional, default: 50)*: Cantidad de mensajes recientes a recuperar de Synapse.
  - `knownDossier` *(object, opcional)*: Ficha actual conocida del sujeto de la conversación:
    - `education`: Estudios, carrera, cursos o universidad.
    - `occupation`: Trabajo actual, empresa o proyectos laborales.
    - `location`: Ciudad, barrio, país o mudanzas recientes.
    - `birthday`: Fecha de cumpleaños o aniversario.
    - `keyEvents`: Array de strings con eventos de vida relevantes previos.
- **Lógica de Ejecución en Backend (`generateRoomSummary`):**
  1. El bot descarga el historial reciente de mensajes mediante la API de Synapse (`/messages`).
  2. Si hay notas de voz sin transcribir en el historial, las transcribe al vuelo o recupera el texto de su caché persistente (`data/transcriptions.json`).
  3. Si `knownDossier` está presente en la solicitud, inyecta un bloque explícito `[FICHA DE PERFIL CONOCIDA DEL CONTACTO]` en el prompt de Gemini.
  4. Obliga al modelo a incluir una sección dedicada:  
     `🔄 **Novedades y Contraste de Perfil:**`  
     destacando si los mensajes confirman, contradicen o añaden datos a lo conocido (ej: cambio de trabajo, mudanza o cumpleaños próximo).
  5. Instruye al modelo para que, si detecta datos nuevos o actualizados, emita al final de su respuesta un bloque JSON delimitado:
     ````json
     ```dossier_updates
     {
       "education": "Nueva carrera o null",
       "occupation": "Nuevo puesto o null",
       "location": "Nueva residencia o null",
       "birthday": "Fecha detectada o null",
       "newEvents": ["Evento relevante 1", "Evento relevante 2"]
     }
     ```
     ````
  6. El bot parsea dicho bloque, lo limpia del texto final que lee el usuario y lo devuelve estructurado en la clave `dossier_updates` del payload JSON.
- **Respuesta JSON:**
  ```json
  {
    "ok": true,
    "summary": "### 📌 Resumen de la Conversación...\n\n🔄 **Novedades y Contraste de Perfil:**\n- Menciona que empezó una maestría en IA...",
    "dossier_updates": {
      "education": "Maestría en Inteligencia Artificial",
      "occupation": null,
      "location": null,
      "birthday": null,
      "newEvents": ["Inició maestría en IA"]
    },
    "message_count": 34
  }
  ```
- **Integración con la App:** `DefaultBeeperAiSummaryService` en Android recibe `dossier_updates` y automáticamente actualiza `BeeperDossierRepository`, sincronizando la nueva ficha tanto localmente como en la nube (`com.beeper.contact_dossiers`).

---

## 10. Sistema de Prevención Anti-Bloqueos y Defensa contra CAPTCHAs

Para evitar que Google catalogue la interacción del bot como tráfico no humano o suspenda la sesión, el bot cuenta con una batería de salvaguardas activas:

### A. Detección Temprana de Desafíos y Pausa de Seguridad (`triggerSecurityPause`)
- **Heurística de Monitoreo:** El bot inspecciona todas las respuestas HTTP y streams de Google en busca de:
  - Error `1033` (`ACCOUNT_UNTRUSTED`): Google marca la sesión como sospechosa por actividad automatizada.
  - Desafíos Web (`/challenge/`, `checkpoint`, `ServiceLogin`): Google solicita verificación de identidad o resolución de CAPTCHA interactivo.
  - Error `1016` (`UNAUTHENTICATED`): Expiración natural de sesión.
- **Respuesta de Defensa Inmediata:** Si detecta un desafío o un error `1033`:
  1. Activa de inmediato una **Pausa de Seguridad** (`isSecurityPaused = true`), bloqueando en seco cualquier petición saliente a Google para evitar quemar la cuenta o acumular faltas de reputación.
  2. Publica una **Alerta Crítica en Matrix** detallando la causa técnica e indicando los pasos para que abras `gemini.google.com` en tu navegador desde tu red habitual y resuelvas el desafío de forma humana.
  3. La pausa de seguridad se disuelve automáticamente al recibir un nuevo par de cookies válidas mediante `!cookie`.

### B. Encolado y Retardo Humano Estocástico (`enqueueHumanQuery`)
- **Serialización Estricta (`concurrency = 1`):** Las consultas se procesan estrictamente de a una, evitando ráfagas concurrentes que levantarían banderas rojas inmediatas en los sistemas de Google.
- **Jitter Humano:** Se impone un intervalo mínimo aleatorio de **1.5 a 3.0 segundos** entre consultas consecutivas, simulando la cadencia de lectura y tipografía de una persona real.

### C. Persistencia Automática de Cookies Rotadas (`rotateCookies`)
- Google renueva el timestamp criptográfico `__Secure-1PSIDTS` periódicamente mediante su endpoint de rotación.
- El bot intercepta este ciclo y guarda automáticamente las nuevas cookies (`__Secure-1PSIDTS`, `__Secure-1PSIDCC`) en el archivo persistente `/opt/matrix/gemini-bot/data/config.json`.
- **Beneficio:** Tu sesión se mantiene viva y actualizada en el tiempo sin necesidad de reingresar credenciales a mano, exactamente igual a como se comporta Google en tu navegador.

---

## 11. Unificación de Ficha de Contacto y Canales de Comunicación en Element X Android

La arquitectura de Element X Android integra una capa integral de inteligencia de contactos y acceso multicanal:

```
                      [Element X Android: RoomDetailsView]
                                      │
               ┌──────────────────────┴──────────────────────┐
               ▼                                             ▼
     [ContactDossierCard]                          [DossierFastActions]
  (Estudios, Trabajo, Ubicación,             (WhatsApp, Instagram, Llamada Nativa,
      Cumpleaños, Eventos)                        Contactos del Sistema / CardDAV)
               │                                             │
               ▼                                             ▼
  [BeeperDossierRepository]                        [BeeperContactResolver]
   ├── Local: DataStore Preferences                 ├── ContactsContract (CardDAV/DAVx5)
   └── Cloud: Matrix com.beeper.contact_dossiers    └── BeeperAppLauncher (Intents externos)
               │
               ▼
  [BeeperAiSummaryService] ◄───► [matrix-gemini-bot: /_api/gemini/summarize]
```

### Componentes Clave:
1. **Ficha de Inteligencia (`ContactDossier`):**
   - Modela datos de Estudios, Trabajo, Ubicación/Mudanzas, Cumpleaños y Eventos clave.
   - Persistida localmente mediante Jetpack DataStore (`beeper_contact_dossiers`) y sincronizada de forma remota en Matrix Account Data bajo la clave `com.beeper.contact_dossiers`.
   - Soporta salas unificadas mediante `BeeperMergeRepository`: si un contacto de WhatsApp y uno de Instagram están fusionados, comparten automáticamente el mismo dossier.
2. **Resolución de Contactos del Sistema (`BeeperContactResolver`):**
   - Consulta el Content Provider de Android (`ContactsContract`) para buscar contactos sincronizados vía CardDAV (Radicale / Nextcloud / DAVx5).
   - Realiza emparejamiento por sufijo telefónico (últimos 8-10 dígitos) y por nombre de usuario.
   - Extrae automáticamente cumpleaños registrados en la libreta nativa (`CommonDataKinds.Event.TYPE_BIRTHDAY`).
3. **Acciones Rápidas Unificadas (`DossierFastActions` & `BeeperAppLauncher`):**
   - **WhatsApp:** Abre el chat nativo mediante `https://wa.me/<phone>`.
   - **Instagram:** Abre el perfil de usuario en la app de Instagram mediante `instagram://user?username=<user>`.
   - **Llamada Telefónica Nativa:** Dispara `Intent.ACTION_DIAL` con `tel:<phone>`.
   - **Ficha del Sistema (CardDAV):** Abre directamente el contacto en la libreta de Android vía `ContactsContract.QuickContact.showQuickContact(...)`.
4. **Retroalimentación Continua con Gemini:**
   - Cada resumen solicitado inyecta la ficha conocida en el prompt del bot.
   - Las novedades detectadas por Gemini son devueltas en `dossier_updates` y fusionadas sin fricción en el dossier del contacto.

