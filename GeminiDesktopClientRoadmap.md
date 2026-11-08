# Contexto y Roadmap: Cliente de Escritorio Ultraligero para Gemini (CachyOS / KDE / Rust)

Este documento define la arquitectura, integración con el backend existente (`matrix-gemini-bot`) y la hoja de ruta de implementación para un cliente de escritorio nativo, de latencia ultra-baja y consumo mínimo de recursos, diseñado específicamente para **CachyOS (Arch Linux) con KDE Plasma 6 / Wayland**.

---

## 1. Visión y Filosofía de Diseño

### 1.1 El Problema con los Clientes Tradicionales
- La mayoría de las aplicaciones de IA de escritorio (Electron, wrappers de Chrome, Slack-like) consumen entre 400 MB y 1.2 GB de memoria RAM, tardan 2 a 4 segundos en abrir y no se integran de forma natural con el ecosistema de KDE/Wayland ni con atajos globales del sistema.
- Depender de la interfaz web oficial de Google (`gemini.google.com`) expone a cierres de sesión frecuentes, acumulación de decenas de chats efímeros en la barra lateral y falta de integración con el portapapeles y audio del sistema.

### 1.2 La Solución: Un Cliente Nativo en Rust
Un ejecutable binario único compilado con las optimizaciones de CachyOS (`-march=x86-64-v3/v4`, LTO, mold linker) que consume **menos de 25 MB de RAM**, arranca en **< 50 ms** y ofrece dos modos de uso:
1. **Modo HUD / Spotlight Overlay (`Super + Space` o `Super + G`):** Ventana flotante emergente tipo KRunner/Raycast para consultas instantáneas, preguntas sobre texto seleccionado y dictado por voz.
2. **Modo Ventana Completa (Workspace):** Interfaz para conversaciones profundas con renderizado de Markdown enriquecido, resaltado de sintaxis con temas de KDE, bloques de código copiables con un clic y gestión de hilos.

---

## 2. Arquitectura del Sistema y Comunicación con el Backend

El cliente no se conecta de forma directa y desprotegida a Google, sino que reutiliza como **servidor de enlace** el bot que ya opera en el VPS (`matrix-gemini-bot`):

```
┌────────────────────────────────────────────────────────────────────────┐
│                          Tu PC (CachyOS / KDE)                         │
│                                                                        │
│   [Atajo Global / PipeWire] ──► [Cliente Nativo en Rust (Slint/Iced)]  │
│                                           │                            │
└───────────────────────────────────────────┼────────────────────────────┘
                                            │
                          Túnel Seguro Tailscale / HTTPS Directo
                                            │
                                            ▼
┌────────────────────────────────────────────────────────────────────────┐
│                        Servidor VPS (Oracle Cloud)                     │
│                                                                        │
│   [Reverse Proxy / Caddy] ──► [matrix-gemini-bot (Puerto 3000)]        │
│                                     │                                  │
│                 ├── Rotación Semanal y Chats Fijos                     │
│                 ├── Cookies Web (__Secure-1PSID / TS) auto-rotadas     │
│                 ├── Prevención de Bloqueos / Anti-CAPTCHA (Jitter)     │
│                 └── Transcripción de Audio Multimodal                  │
│                                     │                                  │
│                                     ▼ (SOCKS5 Tailscale: 172.18.0.1)   │
│                     [Google Gemini Web / Studio API]                   │
└────────────────────────────────────────────────────────────────────────┘
```

### Ventajas de Usar `matrix-gemini-bot` como Backend:
- **Cero mantenimiento de cookies en la PC:** El servidor ya cuenta con persistencia y rotación automática de `__Secure-1PSID` y `__Secure-1PSIDTS`.
- **Evasión de bloqueos:** El tráfico saliente a Google sale por el nodo residencial de Tailscale (`pb-tv`), evitando baneos de IP.
- **Historial unificado:** Lo que consultás desde la PC comparte el hilo semanal o los chats fijados con Matrix y tu celular.
- **Protocolo de transporte:** REST / SSE (Server-Sent Events) o WebSockets en `/chat` y `/events` para streaming de respuestas palabra por palabra (token streaming).

---

## 3. Stack Tecnológico Recomendado para CachyOS / KDE

| Componente | Elección Tecnológica | Justificación |
| :--- | :--- | :--- |
| **Lenguaje** | **Rust** (Edición 2024 / MSRV 1.82+) | Rendimiento bare-metal, cero recolector de basura, seguridad en concurrencia. |
| **Framework UI** | **Slint (con backend Qt6/Wayland)** o **GPUI / Iced** | **Slint:** Utiliza los estilos nativos de KDE Breeze/Qt6 si está disponible, arranca en <30ms y usa ~15-20 MB de RAM. Soporta Wayland layer-shell. |
| **Integración Wayland** | `wayland-client` + `wlr-layer-shell` / `xdg-shell` | Permite ventanas overlay flotantes globales tipo HUD sin perder foco ni parpadear en Wayland/KWin. |
| **Atajos Globales** | Portal XDG Desktop (`org.freedesktop.portal.GlobalShortcuts`) | Estándar seguro y moderno de Wayland en KDE Plasma 6 para invocar la app desde cualquier lugar. |
| **Audio / Dictado** | `cpal` + `pipewire-rs` + codificador Opus | Graba directamente del micrófono por PipeWire y envía el buffer comprimido a transcribir al bot. |
| **Red y Streaming** | `reqwest` (rustls) + `tokio` (runtime asíncrono) | Conexiones seguras HTTP/2 o WebSockets con consumo nulo de CPU en reposo. |
| **Compilador / Opt.** | `rustc` con flags CachyOS (`-C target-cpu=native`, `lto=thin`, `codegen-units=1`) | Aprovecha instrucciones AVX2/AVX-512 de tu CPU. |

---

## 4. Fases del Roadmap de Desarrollo

### FASE 1: Motor de Conectividad y CLI de Alto Rendimiento (`gemini-core`)
- **Objetivo:** Crear una biblioteca Rust y herramienta de línea de comandos ultrarrápida (`gemini-cli`) que se comunique con el backend.
- **Entregables:**
  1. Cliente HTTP asíncrono en `tokio`/`reqwest` que consuma `POST /chat` del bot.
  2. Soporte para parámetros `query`, `room_id`, `temporary: true` y streaming de respuestas por fragmentos (SSE).
  3. Manejo de estados de sesión (`cookie_status`, pausas de seguridad).
  4. Comando de terminal: `gemini "explicá este código"` con salida Markdown renderizada en la consola (`bat` / `crossterm`).

---

### FASE 2: Captura de Audio de Baja Latencia y Portapapeles Nativo
- **Objetivo:** Dotar a la base de capacidades de audio y contexto del portapapeles de KDE.
- **Entregables:**
  1. Módulo de captura de micrófono mediante PipeWire (`cpal` / `hound` / codificación Opus en memoria).
  2. Integración con el portapapeles de Wayland mediante `wl-clipboard-rs`: poder presionar un atajo y enviar automáticamente el texto que tenés seleccionado como contexto ("Resumí esto", "Traducí", "Corregí este bug").
  3. Envío directo del audio al endpoint del bot para transcripción instantánea.

---

### FASE 3: Ventana Flotante HUD / Spotlight para KDE Plasma 6
- **Objetivo:** La interfaz principal de interacción rápida. Un overlay flotante que aparece instantáneamente al presionar un atajo.
- **Entregables:**
  1. Interfaz gráfica en **Slint** estilizada con paleta de colores de KDE (soporte automático para tema claro/oscuro de Plasma).
  2. Implementación de `wlr-layer-shell` para anclar la ventana flotante en el centro de la pantalla sobre cualquier aplicación activa.
  3. Registro del atajo global nativo en KWin (`Super + Space` o `Super + G`).
  4. Barra de búsqueda con auto-foco, animación fluida y tecla `Escape` para cerrar al instante.

---

### FASE 4: Modo Workspace Completo (Hilos, Markdown y Gestión de Chats)
- **Objetivo:** Una interfaz expandida para sesiones de trabajo largas, similar a la interfaz web de Gemini pero nativa y sin lag.
- **Entregables:**
  1. Renderizado nativo de Markdown con resaltado de sintaxis de código (`syntect`) y botón de copiar bloque.
  2. Barra lateral con lista de conversaciones obtenidas del bot (`!chats` / RPC `MaZiqc`), diferenciando chats activos, fijados (`!pin`) y semanales.
  3. Soporte para arrastrar y soltar imágenes o archivos para análisis multimodal.
  4. Indicador en la bandeja del sistema (System Tray / KStatusNotifierItem) con el estado de salud del bot y las cookies.

---

### FASE 5: Empaquetado Nativo para CachyOS / Arch Linux
- **Objetivo:** Integración perfecta con el gestor de paquetes de CachyOS (`pacman` / `paru`).
- **Entregables:**
  1. Archivo `PKGBUILD` optimizado para compilación nativa (`makepkg -march=native`).
  2. Archivo `.desktop` con iconos acordes al estándar XDG y soporte para categorías de aplicación.
  3. Servicio `systemd --user` opcional para precarga en segundo plano (arranque en 0 ms).

---

## 5. Diseño de Contratos de API (Cliente Rust ◄► matrix-gemini-bot)

### Endpoint de Consulta Rápida con Streaming:
```http
POST /_api/gemini/chat
Content-Type: application/json
Accept: text/event-stream

{
  "query": "Explica la diferencia entre Arc<Mutex<T>> y RwLock<T> en Rust",
  "stream": true,
  "temporary": true
}
```

### Respuesta en Streaming (Server-Sent Events):
```
event: token
data: {"chunk": "En Rust, la diferencia "}

event: token
data: {"chunk": "principal radica en "}

event: done
data: {"full_text": "...", "model": "gemini-web"}
```

---

## 6. Siguientes Pasos

1. **Definir ubicación del proyecto:** Si querés desarrollar el cliente dentro de este mismo repositorio (como un subdirectorio `desktop-client/` o `crates/gemini-desktop`) o como un repositorio independiente en tu entorno.
2. **Prototipo Fase 1:** Comenzar con la implementación de `gemini-core` en Rust y el script de prueba para validar la latencia contra el bot en el VPS.
