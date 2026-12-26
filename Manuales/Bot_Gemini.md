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
3. **Tráfico Interno Directo:** La comunicación con el homeserver Matrix Tuwunel (`http://tuwunel:8008`) se hace de forma directa en la red interna de Docker sin sobrecargar el túnel de Tailscale. La función `searchRooms(query)` utiliza la API cliente estándar de Matrix (`/_matrix/client/v3/joined_rooms` + estado `m.room.name`) en lugar de la antigua API de administración de Synapse.

---

## 3. Modos de Operación y Autenticación

El bot admite dos motores de ejecución con control manual estricto:

### A. Modo Cookies Web (Predeterminado - `web`)
- Utiliza la sesión activa de **Google Gemini Web** mediante el conjunto completo de cookies de sesión almacenadas en `/opt/matrix/gemini-bot/data/config.json` (`__Secure-1PSID`, `__Secure-1PSIDTS`, `__Secure-1PSIDCC`, `SID`, `HSID`, `SSID`, `APISID`, `SAPISID`, `OSID`, `__Secure-OSID`, etc.). `initWebClient()` en `/opt/matrix/gemini-bot/index.js` reenvía todas las cookies no vacías al `GeminiClient`, ya que enviar únicamente las 3 `__Secure-1PSID*` provoca redirección a `ServiceLogin` y pérdida del `qKIAYe` (`Push ID`) necesario para subir archivos.
- **Ventajas:** Aprovecha las capacidades del modelo avanzado de Gemini, beneficios de cuenta personal y mayor privacidad.
- **Regla de oro:** Si las cookies caducan, el bot **NO** cambia automáticamente a la API; notifica de inmediato al usuario para renovarlas.

### B. Modo API Studio (Manual - `api`)
- Utiliza Google AI Studio API (`generativelanguage.googleapis.com`).
- Se activa únicamente de forma explícita con el comando `!api` cuando el usuario así lo decide.

---

## 4. Transcripción de Notas de Voz y Multimedia

El bot procesa mensajes `m.image` y `m.audio` garantizando máxima fidelidad y rendimiento:
1. **Detección de formato y Regla de Ingesta Web:**
   - Reconoce archivos `.ogg` (Opus), `.m4a`, `.mp3`, `.wav` inspeccionando magic bytes (`OggS`, `ID3`, `RIFF`, `ftyp`).
   - **Regla crítica de Gemini Web (`bard-storage`):** El backend de almacenamiento de Google Gemini Web (`content-push.googleapis.com/upload`) reconoce y decodifica nativamente los archivos de audio cuando se suben con extensión `.mp3`, `.m4a` o `.wav` (con MIME `audio/mpeg`, etc.). Si se suben con extensión `.ogg`, el backend web los categoriza erróneamente como documentos de texto plano y vuelca caracteres binarios en bruto. Por ello, el bot **siempre asigna extensión `.mp3`** (`/tmp/audio_http_*.mp3`) a los audios recibidos.
2. **Procesamiento 100% Nativo en Gemini Web (Sesión de Cookies):**
   - **Toda transcripción de notas de voz** (tanto las recibidas en salas Matrix como las solicitadas por Element X Android vía `POST /chat` o `POST /_api/gemini/chat`) se procesa obligatoria y exclusivamente a través de la sesión activa de **Google Gemini Web** (`askGeminiWeb`), garantizando privacidad, paridad con la cuenta de Google y cero consumo de cuotas de API.
3. **Ingeniería de Prompts Optimizada (Audios Cortos vs. Largos):**
   - **Audios Cortos (≤ 30s) — `PROMPT_SHORT_AUDIO`:**
     - Transcripción literal, exacta y palabra por palabra de todo lo dicho en el audio.
     - Cero introducciones, cero sugerencias, cero comentarios adicionales y sin marcas de tiempo.
     - No responde a preguntas del audio: se limita exclusivamente a transcribir fielmente lo que se escucha.
     - Retorna `summary: null`, presentando la transcripción limpia y directa en Element X.
   - **Audios Largos (> 30s o `task: "transcribe_summarize"`) — `PROMPT_LONG_AUDIO`:**
     - Estructura fija en dos secciones delimitadas:
       - `Transcripción:` Transcripción completa y palabra por palabra de todo lo dicho en el audio, sin marcas de tiempo.
       - `Resumen:` Síntesis concisa de pocas palabras con la idea central y puntos clave, sin marcas de tiempo.
     - El helper `parseAudioTranscriptionResponse()` separa automáticamente ambas partes para enviar `transcription` (literal) y `summary` (array de puntos clave) a Element X Android, permitiendo visualizarlos con el botón interactivo de desplegar la transcripción completa.
   - **Timeout Extendido (180s en Impit):**
     - Se aplica monkey-patching sobre `Impit.prototype.fetch` para elevar el timeout por defecto de 30s a 180s (3 minutos), evitando errores de `reqwest::Error { kind: Body, source: TimedOut }` durante la subida y procesamiento de audios largos.
4. **Caché Persistente en Servidor (`data/transcriptions.json`):**
   - Cada transcripción exitosa se almacena indexada por su URI `mxc://`.
   - Filtro de integridad: respuestas de error o negativas de reproducción nunca se persisten en caché.
5. **Inyección Automática en Resúmenes y Consultas de Sala (`getRoomMessages`):**
   - Cuando se solicita un resumen (`!resumir` o desde Element X) o se hace una pregunta contextual sobre el chat, el bot recupera los eventos de Synapse.
   - En lugar de enviar un ciego `[Nota de voz enviada]`, el bot busca la transcripción en su caché e inyecta:  
     `[Nota de voz transcrita: "...texto exacto del audio..."]`
   - Si una nota de voz reciente no estaba en caché, el bot la transcribe al vuelo con Gemini Web antes de alimentar el prompt. De este modo, Gemini **siempre conoce y analiza el contenido de los audios** al resumir o responder.
6. **Limpieza:** Los archivos temporales generados en `/tmp` se borran inmediatamente tras el procesamiento.

---

## 5. Arquitectura de Dos Chats Semanales en Google Web y Rotación Automática

Para evitar la dispersión de cientos de hilos aislados en la barra lateral de `gemini.google.com` y proteger la privacidad del usuario, el bot implementa una arquitectura de **dos hilos dedicados semanales**:

```
                       [Google Gemini Web Session]
                                    │
          ┌─────────────────────────┴─────────────────────────┐
          ▼                                                   ▼
[Transcripciones [Semana DD/MM - DD/MM]]     [Consultas de chats [Semana DD/MM - DD/MM]]
  - Todas las notas de voz recibidas           - Consultas contextuales de salas Matrix
  - Transcripciones de Element X Android       - Preguntas directas al bot y resúmenes
  - Auto-limpieza cada 7 días                  - Auto-limpieza cada 7 días
```

### Características Técnicas del Sistema Semanal:
1. **Separación de Contextos:**
   - **`transcriptionsChat`:** Dedicado exclusivamente a la ingesta y decodificación de audio. Lleva el título `Transcripciones [Semana DD/MM - DD/MM]`.
   - **`queriesChat`:** Dedicado a preguntas sobre salas, búsqueda de datos históricos y resúmenes. Lleva el título `Consultas de chats [Semana DD/MM - DD/MM]`.
2. **Rotación y Eliminación Remota Automática (Política de 7 Días):**
   - Cada chat almacena su `createdAt` en `/opt/matrix/gemini-bot/data/conversations.json`.
   - Al cumplirse los 7 días (o mediante rotación manual), el bot ejecuta el RPC de Google `GzXR5e` (`batchexecute`), **eliminando de forma remota y definitiva el chat en los servidores de Google Gemini Web**.
   - El cron interno verifica la antigüedad cada 6 horas.
3. **Autocuración Inteligente (Self-Healing por Eliminación Manual):**
   - Si el usuario borra manualmente cualquiera de los chats semanales desde la web de Gemini (`gemini.google.com`), el bot detecta el fallo de contexto o error 404, descarta el identificador muerto (`CID`), crea automáticamente un reemplazo limpio y entrega la respuesta sin que la petición del usuario falle.
4. **Comandos y Endpoints de Rotación:**
   - En Matrix: `!rotar` (rota ambos hilos), `!rotar transcripciones` o `!rotar consultas`.
   - Vía API HTTP: `POST /_api/gemini/conversations/rotate` con cuerpo `{ "type": "transcriptions" | "queries" | "all" }`.
   - Diagnóstico en Matrix: `!estado` muestra el título, CID, edad en días y cantidad de mensajes de ambos hilos semanales.

| Comando | Función |
| :--- | :--- |
| `!chats` | Sincroniza con Google Web y muestra fijadas y las 10 más recientes. |
| `!chat <núm / P#>` | Cambia a esa conversación (ej: `!chat 2` o `!chat P1`). |
| `!pin` | Fija la conversación activa para protegerla de la rotación semanal. |
| `!pin <núm> [título]` | Fija una de las conversaciones recientes (ej: `!pin 3 Proyecto`). |
| `!unpin P1` o `!desfijar P1` | Desfija una conversación para que vuelva al flujo de rotación. |
| `!renombrar <título>` | Renombra el chat activo o indicado. |
| `!borrar [núm / P#]` | Elimina la conversación del bot, del servidor y permanentemente de Google Web (`GzXR5e`). |
| `!rotar` | Fuerza la rotación y eliminación remota de los chats semanales en Google Web. |
| `!nuevo` | Abre un nuevo hilo limpio desde cero. |
| `!chat info` | Muestra el estado del hilo activo (título, ID, antigüedad, mensajes, fijado). |

---

## 6. Comandos de Control y Diagnóstico

- `!modo`: Menú de ajuste entre Cookies y API.
- `!web`: Fuerza el modo Cookies (por defecto).
- `!api`: Fuerza el modo API manual.
- `!argon`: Alterna el modo frontier **Gemini 4 Argon** (Razonamiento profundo y planificación avanzada).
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
    "temporary": true,
    "task": "transcribe_summarize",
    "force": false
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
  - `query` *(string, opcional)*: Prompt o consulta a realizar.
  - `room_id` *(string, opcional)*: Si se especifica, el bot inspecciona la sala de Matrix.
  - `audio_mxc` *(string, opcional)*: URI MXC del archivo de audio para que el bot lo descargue desde Synapse, detecte sus magic bytes (`OggS`, `ID3`, `ftyp`, `RIFF`) y lo envíe a Gemini.
  - `task` *(string, opcional)*: `"transcribe"` (predeterminado) o `"transcribe_summarize"` (incluye viñetas de puntos clave).
  - `force` *(boolean, opcional, por defecto `false`)*: Si es `true`, fuerza la re-transcripción ignorando la caché persistente del servidor.
  - `thinking_mode` *(string, opcional)*: Nivel de esfuerzo o modo de razonamiento (`"low"`, `"mid"`, `"high"`). No inyecta texto artificial ni banners entre corchetes en el prompt web para proteger la integridad del historial y el contexto conversacional.
  - `deep_research` *(boolean, opcional)*: Activa investigación exhaustiva y profunda contrastando fuentes web.
  - `files` *(array de objetos, opcional)*: Archivos o imágenes adjuntas codificadas en base64 para análisis multimodal (`[{ name, mimeType, data }]`).
  - `mode` *(string, opcional)*: Forzar modo de resolución (`"auto"`, `"web"`, `"api"`). *Nota: Las notas de voz y consultas de audio se procesan obligatoriamente por Google Gemini Web (`askGeminiWeb`) subiendo el archivo como `.mp3` para su decodificación multimedia nativa.*
  - `history` *(array, opcional)*: Historial de mensajes previos `[{ role, content }]`.
- **Respuesta:**
  ```json
  {
    "ok": true,
    "transcription": "Texto transcrito palabra por palabra del audio...",
    "summary": ["Punto clave 1", "Punto clave 2"],
    "reply": "Respuesta completa...",
    "cached": false,
    "source": "web",
    "cookie_status": "valid"
  }
  ```
  En caso de error:
  ```json
  {
    "ok": false,
    "error": "Mensaje descriptivo del error...",
    "error_code": "AUDIO_UNAVAILABLE | RATE_LIMITED | UPSTREAM_ERROR"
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
- **Lógica de Ejecución en Backend (`generateRoomSummary` y `getRoomMessages`):**
  1. El bot descarga el historial reciente de mensajes mediante la API de Synapse (`/messages`) y consulta los miembros de la sala (`/rooms/{roomId}/members`).
  2. Mapea cada `sender` a su nombre real visible (`displayname`):
     - `ADMIN_USER_ID`: Se resuelve como `"Tú (Franco)"` para que la IA distinga claramente quién es el usuario y quiénes los contactos.
     - Usuarios de puentes (WhatsApp/Instagram): Se extrae el nombre humano y el handle (ej: `"Lucas Merino"`, `"Enzo (@enzo.laborda)"`) en lugar de MXIDs técnicos crudos (`whatsapp_lid-...` o `instagram_1784...`).
  3. Si hay notas de voz sin transcribir en el historial, las transcribe al vuelo o recupera el texto de su caché persistente (`data/transcriptions.json`).
  4. Si `knownDossier` está presente en la solicitud, inyecta un bloque explícito `[FICHA DE PERFIL CONOCIDA DEL CONTACTO]` en el prompt de Gemini.
  5. Obliga al modelo a incluir una sección dedicada:  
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

---

## 12. Rendimiento, Consumo de RAM y Factibilidad de Migración a Go

### Diagnóstico del Incidente de Memoria (3.67 GB a 47 MB):
- **Causa Raíz:** En `index.js`, la función `client.startCookieRotation()` de la biblioteca `gemini-web-api` era invocada sin argumentos (`undefined`). En Node.js/TypeScript, al recibir un valor no numérico, `setInterval(fn, undefined)` se ejecutaba cada **1 milisegundo** de forma continua.
- **Consecuencia:** El bot intentaba rotar cookies criptográficas contra Google, alocar buffers de red, instanciar sockets TLS con proxy y reescribir `config.json` cientos de veces por segundo, inflando el heap de V8 a más de 3.6 GB y provocando ciclos continuos de CPU y reinicios por OOMKilled.
- **Solución Aplicada:** Se fijó el intervalo a 300.000 ms (5 minutos) en `index.js`.
- **Métricas Actuales:** El consumo cayó de 3.67 GB a **~47 MB de RAM en reposo** con una utilización de CPU de **0.02%**.

### Comparativa: Node.js vs Migración a Go (`golang`):
| Aspecto | Node.js (Actual optimizado) | Go (`golang`) |
| :--- | :--- | :--- |
| **Consumo de Memoria** | ~47 MB a 80 MB en reposo. | ~15 MB a 25 MB. |
| **Soporte Google Gemini Web (Cookies)** | **Nativo y maduro:** `gemini-web-api` + `impit` resuelven la simulación de huella TLS de Chrome y los RPCs internos no documentados de Google (`batchexecute`, `MaZiqc`, `GzXR5e`). | **Inviable o costoso:** No existen librerías comunitarias de reverse-engineering para el protocolo `batchexecute` en Go; requeriría portar e implementar toda la capa criptográfica a mano. |
| **Soporte Google AI Studio (API Oficial)** | Nativo (`@google/genai`). | Nativo (`google.golang.org/genai`). |
| **Matrix Client & HTTP Server** | Nativo (`sync?timeout=...` + Express/http). | Nativo (`mautrix-go` + `net/http`). |
| **Veredicto Técnico** | Al estar consumiendo tan solo **~47 MB** con el bug resuelto, no se justifica una reescritura en Go porque se perdería el Modo Web (beneficios de Gemini Advanced sin costos de tokens). Go solo sería recomendable si en el futuro se prescinde al 100% de las cookies web y se opera únicamente con Google AI Studio API. |

---

## 13. Sincronización de Timeouts y Selección Dinámica de Modelos Web (Desktop / Android / Bot)

### A. Diagnóstico del Error de Creación de Chat en Clientes Directos
- **Síntoma:** Al crear un nuevo chat en Gemini Desktop o Gemini Android y enviar una pregunta, el mensaje quedaba colgado indefinidamente o arrojaba error de timeout sin llegar a asociar un `cid` ni mostrar respuesta.
- **Causas Raíz Identificadas:**
  1. **Disparidad de Timeouts en Cliente vs Servidor:**
     - En `gemini-desktop` el timeout estaba configurado en 45 segundos (`timeout_seconds: 45`).
     - En `gemini-android` el timeout de lectura era de 90 segundos.
     - En el servidor, la biblioteca nativa `impit` (Rust `reqwest`) tenía un socket timeout por defecto de 30s/45s. Cuando Google tardaba más de 30s en emitir los chunks de stream (especialmente al pasar por el nodo proxy Tailscale o con modelos thinking), `reqwest` abortaba con `reqwest::Error { kind: Decode, source: reqwest::Error { kind: Body, source: TimedOut } }`.
     - El bot reintentaba internamente, acumulando más de 75-90 segundos de espera total, superando los límites de los clientes antes de que la respuesta pudiera ser enviada.
  2. **Modelo Forzado a Thinking:**
     - Tanto la creación de chats aislados como la continuación estaban forzadas a `'gemini-3-flash-thinking'` sin importar la preferencia del usuario, aumentando significativamente la latencia inicial de generación (TTFT).

### B. Correcciones Implementadas
1. **Unificación de Timeouts a 180 Segundos (3 Minutos):**
   - **Servidor (`matrix-gemini-bot`):** Se parchó la clase `Impit` en su constructor y prototipo para forzar `timeout: 180000` (180s) en todas las instancias de red nativas.
   - **Gemini Desktop:** Se actualizó el valor predeterminado en `src/config.rs` y en `~/.config/gemini-desktop/config.json` a `timeout_seconds: 180`.
   - **Gemini Android:** Se elevaron `readTimeout`, `writeTimeout` y `callTimeout` a 180 segundos en `GeminiApiClient.kt`.
2. **Selección Dinámica de Modelo Web:**
   - Se reemplazó el modelo estático por:
     ```javascript
     const isThinking = rawThinkingMode === 'thinking' || rawThinkingMode.includes('thinking') || requestedModel.includes('thinking');
     const webModel = isThinking ? 'gemini-3-flash-thinking' : 'gemini-3-flash';
     ```
   - Por defecto, las consultas utilizan `'gemini-3-flash'`, respondiendo de forma ágil y liviana en 2 a 4 segundos, activando el modo thinking únicamente si el usuario lo solicita explícitamente.
3. **Resiliencia de Cola (`enqueueHumanQuery`):**
   - Se protegió la cadena de promesas con `.catch(() => {})` para evitar que un rechazo previo bloquee de forma permanente las consultas subsecuentes.

---

## 14. Resolución Definitiva: Desbloqueo de StreamGenerate (Headers JSPB) y Cola por Hilo en Desktop

### A. Diagnóstico de Causa Raíz
1. **Google StreamGenerate Header Stall:**
   - La librería `gemini-web-api` inyectaba por defecto en `buildModelHeader` los headers `x-goog-ext-525001261-jspb` con IDs de modelo hardcodeados (`fbb127bbb056c959`, `5bf011840784117a`).
   - El servidor de producción de Google Gemini Web (`boq_gemini-web-uiserver`) emitía el primer chunk de metadatos (CID/RID) y luego congelaba el streaming permanentemente hasta alcanzar timeout de socket.
   - **Solución:** Vaciar `modelHeader` (`{}`) tanto en el archivo fuente de la librería como en los objetos en memoria (`Models.*.modelHeader = {}`), permitiendo que Google rutee limpiamente a los modelos insignia en 2-4 segundos.

2. **Bloqueo Global de Cola en Gemini Desktop (`gemini-desktop`):**
   - El cliente de escritorio utilizaba un flag global booleano `is_loading` para decidir si encolar mensajes en `thread_message_queues`.
   - Cuando una consulta previa quedaba esperando respuesta, `is_loading` se mantenía en `true`. Al crear un chat nuevo o cambiar de pestaña, cualquier nueva pregunta era encolada inmediatamente sin enviarse jamás al servidor.
   - **Solución:** Se implementó `running_thread_ids: HashSet<String>` para aislar el estado de carga exclusivamente al hilo que está generando. Los chats nuevos o independientes pueden enviar mensajes de inmediato sin quedar atrapados en colas muertas.

3. **Corrección de Modelos en Google AI Studio (`askGeminiApi`):**
   - La lista `MODEL_CANDIDATES` contenía nombres inválidos en la API REST de AI Studio (`gemini-3.8-flash`, `gemini-3.5-flash`), provocando `Unexpected end of JSON input`.
   - Se actualizaron a los modelos oficiales: `models/gemini-2.5-flash`, `models/gemini-2.0-flash`, `models/gemini-1.5-flash`.

## Timeout de Impit (actualizado 2026-11-26)
- `/opt/matrix/gemini-bot/index.js` (líneas 41-66): el parche de `Impit` ahora fuerza timeout mínimo de **170000 ms** (antes 60000). Evita `Body, source: TimedOut` en respuestas largas (exámenes) a través del proxy residencial. Backup: `index.js.bak2`.

## Galería de subidas (2026-11-26)
- `POST /_api/gemini/chat` guarda cada imagen recibida en `/app/data/subidas/` (host: `/opt/matrix/gemini-bot/data/subidas/`) como `<timestamp>_<i>.<ext>` + `.txt` con el prompt.
- `GET https://francomusco.duckdns.org/_api/gemini/subidas` muestra la galería; `.../subidas/<archivo>` sirve la imagen. Backup previo: `index.js.bak3`.

## Texto de respuesta en subidas (2026-11-26)
- Cada imagen en `data/subidas/` ahora tiene `<archivo>.reply.md` con el texto de respuesta del bot; la galería enlaza "ver texto". Backup: `index.js.bak4`.

## Reenvío de Bearer Token y Fix `ADMIN_TOKEN is not defined` (2026-12-25)
- **Síntoma:** Al hacer consultas contextuales sobre un chat desde ElementX-Beep (`POST /_api/gemini/chat` o `/_api/gemini/summarize`), Gemini respondía que no tenía acceso a los mensajes del chat. Los logs mostraban `[getRoomMessages] Error fetching chunk: ADMIN_TOKEN is not defined`.
- **Causa raíz:** `getRoomMessages()` y `searchRooms()` en `/opt/matrix/gemini-bot/index.js` referenciaban `ADMIN_TOKEN`, variable no declarada en el archivo (solo existían `ADMIN_USER_ID` y `BOT_TOKEN`).
- **Solución:**
  1. Se declaró `const ADMIN_TOKEN = process.env.ADMIN_TOKEN || process.env.FRANCO_TOKEN || BOT_TOKEN;`.
  2. Se añadió `extractBearerToken(req)` para extraer el token `Authorization: Bearer <token>` que ElementX-Beep ya envía en cada petición HTTP.
  3. Se actualizaron `searchRooms(query, authToken)`, `getRoomMessages(roomId, limit, sinceTs, authToken)`, `generateRoomSummary(params, authToken)` y `answerChatQuery(params, authToken)` para usar el Bearer token del usuario (con fallback a `ADMIN_TOKEN`).
  4. Backup previo guardado en `/opt/matrix/gemini-bot/index.js.bak.*`.

## Centro de Control IA & MCP y Agente Multi-Herramienta (2026-12-25)
- Se añadieron 3 endpoints autenticados por `Authorization: Bearer <token>` (validado vía `/_matrix/client/v3/account/whoami` en Tuwunel):
  - `GET /_api/gemini/control-status`: estado de sesión Google Gemini Web (`valid` / `expired` / `not_configured`), motivo (`last_error`), presencia de cookies y metadatos de conexión.
  - `POST /_api/gemini/cookies`: actualiza `__Secure-1PSID`, `__Secure-1PSIDTS` y `__Secure-1PSIDCC` (o `rawCookieHeader` capturado desde el WebView de ElementX-Beep), re-inicializa `initWebClient()` y persiste en `config.json`.
  - `POST /_api/gemini/agent`: bucle multi-paso (hasta 4 pasos) exclusivamente sobre **Gemini Web** con herramientas reales sobre Tuwunel/MSC4186 (`find_contact`, `list_rooms`, `get_unread_summary`, `get_room_messages`, `search_messages`, `send_message`, `mark_as_read`, `merge_rooms`, `update_contact_dossier`, `set_room_labels`). Respeta `allowWriteActions`.
  - `POST /_api/gemini/model-config`: persiste `web_model` (`auto` / `helium` / `neon`, default `helium`) y `thinking_level` (`low` / `medium` / `high`, default `low`) en `config.json`, también devueltos por `GET /_api/gemini/control-status`.

## Agente Personal Diario: CardDAV/CalDAV, Memoria, Briefing y Confirmaciones (2026-12-26)
- **Fachada REST CardDAV/CalDAV (`personal-dav-api.service`):** `/opt/matrix/scripts/personal_dav_api.py` en `172.18.0.1:8096` detrás de Caddy (`handle /_api/dav/*`), autenticada por Bearer token de Matrix contra Tuwunel. Opera sobre las colecciones reales de Radicale (`contacts/` con 638 vCards y `calendar/` para `VEVENT`/`VTODO`):
  - `GET /_api/dav/contacts?query=...` y `POST /_api/dav/contacts/note`
  - `GET /_api/dav/calendar?days_ahead=7`, `POST /_api/dav/calendar/event` y `POST /_api/dav/calendar/task`
- **Memoria personal:** `com.beeper.personal_memory` en Tuwunel `account_data` (`notes` + `aliases`).
- **Briefing diario:** `POST /_api/gemini/briefing` combina agenda, tareas, chats sin leer y memoria personal vía Gemini Web.
- **Tarjetas de confirmación:** `POST /_api/gemini/agent` soporta `confirmWriteActions: true` devolviendo `pendingAction`, y `POST /_api/gemini/agent/confirm` ejecuta la acción aprobada.
- **Voz en ElementX-Beep:** botón de micrófono (`RecognizerIntent.ACTION_RECOGNIZE_SPEECH`, `es-AR`) en `GlobalAiMcpBottomSheet.kt`.

