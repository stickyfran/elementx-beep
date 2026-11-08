# Guía de Implementación: Transcripción de Voz con Gemini en Element X Android

Este documento detalla la arquitectura, red, endpoints y especificaciones técnicas para implementar la transcripción y consulta de notas de voz en el fork **Element X Android** (`elementx-beep`).

---

## 1. Contexto y Arquitectura General

En el ecosistema Matrix / Element X del proyecto:
- El servidor cuenta con un microservicio bot de IA (`matrix-gemini-bot`) ejecutándose en Docker dentro de la red interna de Matrix (`http://172.18.0.11:3000`).
- **Enrutamiento de Red y Privacidad con Tailscale:**
  - El bot de Gemini **NO** sale directamente a internet desde la IP pública del servidor VPS de Oracle.
  - Al igual que el bridge de Instagram (`mautrix-meta`), todo el tráfico hacia Google (navegación web, login con cookies, subida de notas de voz, consultas a Gemini) se enruta a través de un **proxy SOCKS5 local (`socks5://172.18.0.1:5040`) gestionado por Tailscale**.
  - Este proxy utiliza un exit node residencial (`pb-tv` en Argentina, IP `190.173.75.203`), lo que garantiza que:
    1. Google y los servicios externos reconozcan la conexión como una sesión de usuario residencial normal y no de datacenter (evitando bloqueos de cookies o sospechas de bot).
    2. Las descargas de multimedia interna hacia Matrix Synapse (`http://synapse:8008`) se realizan de forma directa y local en la red interna de Docker (`matrix-net`) sin pasar por el proxy.
- **Vías de Comunicación del Bot:**
  1. **Interactiva en sala:** Al enviarle un mensaje o nota de voz directamente al bot `@gemini:francomusco.duckdns.org` (o invitándolo a una sala), descarga el audio por MXC (`mxc://...`), lo procesa con Gemini y responde con la transcripción y el análisis.
  2. **API HTTP Interna / Cliente Element X:** Expone un endpoint HTTP REST para que el cliente Android solicite resúmenes y transcripciones bajo demanda sin necesidad de que el bot esté en la sala.

---

## 2. Especificación de Endpoints del Bot

El bot expone los siguientes endpoints sobre `http://<ip-o-host-synapse>:3000` (o a través de Caddy en la URL pública del homeserver si se requiere acceso desde fuera):

### A. Transcripción y Consulta de Audio (`POST /_api/gemini/chat` o `POST /chat`)
**Propósito:** Transcribir una nota de voz o realizar una pregunta contextual sobre ella.

- **Headers:** `Content-Type: application/json`
- **Payload:**
```json
{
  "query": "Transcribe este audio palabra por palabra",
  "room_id": "!sala:servidor.org",
  "audio_mxc": "mxc://servidor.org/MediaID123",
  "temporary": true
}
```
- **Parámetro `temporary: true`:** Es fundamental. Garantiza que la consulta y el contenido del audio sean **efímeros**, es decir, que NO queden grabados en el historial de la cuenta de Google.
- **Respuesta (JSON):**
```json
{
  "ok": true,
  "transcription": "Texto transcrito palabra por palabra del audio...",
  "reply": "Respuesta o análisis opcional...",
  "source": "web",
  "cookie_status": "valid"
}
```

---

## 3. Implementación en Element X Android (Compose + Rust SDK)

Siguiendo las reglas de arquitectura del repositorio (`AGENTS.md` y `.agents/AGENTS.md`):
- Arquitectura en 3 módulos:
  - `features/voicetranscription/api` (Modelos y contratos)
  - `features/voicetranscription/impl` (Lógica, Presenter y UI)
  - `features/voicetranscription/test` (Unit tests)
- **UI:** Jetpack Compose + Compound Design System (`ElementTheme.colors`, `CompoundIcons`).

### Flujo de Usuario Propuesto:
1. En la línea de tiempo (`TimelineItem.Event.Audio` o reproductor de notas de voz):
   - Agregar una acción o botón sutil: **"Transcribir con Gemini"** (ícono `CompoundIcons.SpeechBubble` o `Mic`).
2. Al pulsar:
   - Se muestra un estado de carga localizado debajo del mensaje (`CircularProgressIndicator` pequeño de Compound).
   - Se obtiene el `mxcUrl` del evento `m.audio` (`content.url`).
   - Se envía la solicitud al backend del bot de Gemini.
3. Al recibir la transcripción:
   - Se renderiza una tarjeta expandible/colapsable con fondo sutil (`ElementTheme.colors.bgSubtlePrimary`):
     ```
     🎙️ Transcripción:
     "Buenas tardes, les recuerdo que el lunes no habrá clases..."
     ```
   - Botón para copiar el texto transcripto al portapapeles.

### Cacheo Local:
- La transcripción obtenida se almacena en memoria o base de datos local asociada al `event_id` para no volver a consultar a Gemini si el usuario vuelve a ver la nota de voz.

---

## 4. Requisitos Clave para la IA Ejecutora

Al implementar esta feature en Android:
1. **No tocar módulos fuera de `features/` salvo extensiones en `TimelineItem`:** Usar extensión sobre los componentes visuales existentes de audio en lugar de reescribir `VoiceMessageState`.
2. **Degradación Grácil:** Si el bot no está disponible o el servidor no tiene configurado el servicio, ocultar el botón de transcripción o mostrar un mensaje no invasivo (`Snackbar` informativo).
3. **Strings:** Toda nueva cadena de texto en inglés debe ir en `temporary.xml` bajo la convención `screen_room_voice_transcription_...`.
4. **Respeto a la Privacidad:** Enviar siempre `temporary: true` en las peticiones al bot para asegurar que las notas de voz privadas no se guarden en el historial de Gemini.
