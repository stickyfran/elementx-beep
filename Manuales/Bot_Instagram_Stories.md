# Manual del Daemon de Instagram Stories (`matrix-instagram-stories`)

Este manual describe el funcionamiento, arquitectura, integración con Matrix Synapse, puente de Instagram y el **sistema de sigilo anti-bot** implementado en el servicio `matrix-instagram-stories`.

> **Estado actual del servicio:** Detenido (`Exited (0)`). No debe iniciarse a menos que el usuario lo decida explícitamente.

---

## 1. Visión General del Servicio

El objetivo de este microservicio es capturar las historias de los contactos seguidos en Instagram y publicarlas como un canal de difusión (*broadcast*) en una sala dedicada de Matrix:
- Crea usuarios virtuales títeres (*ghosts*): `@instagram_<user_id>:francomusco.duckdns.org` con el nombre real, arroba y foto de perfil del contacto.
- Publica fotos y videos (limitados a 720p para optimizar ancho de banda y almacenamiento).
- Admite comandos en sala (como `-pause` o `-novid`).
- Aplica rotación automática y cuota máxima de disco (2 GB) purgando archivos antiguos.

---

## 2. Arquitectura de Integración

```
  [Instagram Web API / GraphQL]
               │
               ▼
[Proxy SOCKS5 Tailscale (172.18.0.1:5040)] ◄── IP Residencial (pb-tv: 190.173.75.203)
               │
               ▼
   [matrix-instagram-stories]
         │                 │
         │ (Lee cookies)   │ (Publica historias como Ghost)
         ▼                 ▼
  [Postgres (mautrix_meta)] [Matrix Synapse (synapse:8008)]
                                   │
                                   ▼
                       [Sala: Instagram Stories Broadcast]
```

### Origen de la Sesión:
El servicio no realiza login por su cuenta ni guarda contraseñas. Lee de forma transparente la sesión web activa desde la base de datos de PostgreSQL `mautrix_meta` (tabla `user_login`), reutilizando los tokens que ya utiliza el bridge de Instagram.

---

## 3. Arquitectura de Sigilo y Anti-Detección (Modo Humano)

Para evitar bloqueos o desafíos (*checkpoints*) por parte de los sistemas de seguridad de Meta (Akamai Bot Manager), se implementó un motor de sigilo con las siguientes reglas:

### A. Pulleo de a 1 Cuenta (`chunk_size = 1`)
- No solicita lotes masivos de 20 cuentas. Solicita las historias de **un solo usuario por vez**, reproduciendo la secuencia de un navegador web.

### B. Micro-pausas Gaussianas entre Cuentas
- Entre la consulta de un contacto y el siguiente, aplica un retardo estocástico con distribución normal de entre **5.0 y 14.0 segundos**, emulando el tiempo real de visualización de un humano.

### C. Pausa de "Warm-Up" Inicial
- Tras obtener el carrusel de historias (`stories_tray`), espera entre **2.5 y 5.5 segundos** antes de abrir la primera historia, simulando el renderizado de la pantalla y la elección visual del usuario.

### D. Descarga de CDN 100% Proxificada
- Tanto las imágenes y videos como los avatares se descargan a través de la función `download_cdn_media` conectada al proxy de Tailscale (`190.173.75.203`) con los headers exactos de Chrome 131 (`Sec-Fetch-Dest`, `Referer: https://www.instagram.com/`, etc.). **Nunca expone la IP del VPS al CDN de Instagram.**

### E. Modo Nocturno / Horario de Sueño (`QUIET_HOURS`)
- Entre las **01:00 AM y las 08:00 AM** (hora de Argentina), se pausan las comprobaciones automáticas simulando el horario de descanso natural del usuario.

### F. Disyuntor Automático (Circuit Breaker)
- Si Meta llega a devolver un error `HTTP 429` (Rate Limit) o un mensaje de `checkpoint_required`, el bot activa un tiempo de enfriamiento obligatorio de **2 horas** (`7200s`) y suspende las peticiones para proteger la cuenta.

### G. Límite de Historias por Usuario (`MAX_STORIES_PER_USER = 6`)
- Si un usuario subió una gran cantidad de historias acumuladas, el bot descarga únicamente las 6 más recientes de esa tanda para no generar ráfagas anómalas de tráfico.

---

## 4. Configuración y Parámetros (`config.py`)

| Parámetro | Valor Predeterminado | Descripción |
| :--- | :--- | :--- |
| `CHECK_INTERVAL_SECONDS` | `2700` (45 min) | Intervalo base entre comprobaciones de carrusel. |
| `JITTER_SECONDS` | `900` (±15 min) | Variación aleatoria del intervalo (ciclos de 30 a 60 min). |
| `MIN_DELAY_PER_ACCOUNT` | `5.0` s | Retardo mínimo entre cuentas. |
| `MAX_DELAY_PER_ACCOUNT` | `14.0` s | Retardo máximo entre cuentas. |
| `MAX_ACCOUNTS_PER_CYCLE` | `8` | Máximo de cuentas procesadas por ciclo. |
| `MAX_STORIES_PER_USER` | `6` | Máximo de historias descargadas por contacto por ciclo. |
| `QUIET_HOURS_ENABLED` | `true` | Activa el modo de suspensión nocturna. |
| `QUIET_HOURS_START` | `1` (01:00 AM) | Inicio del descanso nocturno. |
| `QUIET_HOURS_END` | `8` (08:00 AM) | Fin del descanso nocturno. |
| `IG_PROXY` | `socks5h://172.18.0.1:5040` | Proxy SOCKS5 residencial vía Tailscale. |

---

## 5. Control y Comandos en Sala

El bot escucha comandos en la sala de difusión de Matrix:
- `-pause`: Pausa la recolección de historias indefinidamente.
- `-resume`: Reanuda la recolección de historias.
- `-novid`: Cambia a modo solo imágenes (las historias en video se publican como captura estática).
- `-vid`: Restablece la descarga de videos.
- `-status`: Muestra estadísticas de base de datos, historias procesadas y cuota de almacenamiento.
- `-clean`: Fuerza la purga de archivos multimedia antiguos.

---

## 6. Mantenimiento y Ubicación de Archivos

- **Directorio base:** `/opt/matrix/instagram-stories/`
  - `app/config.py`: Parámetros de intervalos, proxy y sigilo.
  - `app/instagram_client.py`: Cliente HTTP, autenticación y motor de pulleo sigiloso.
  - `app/matrix_client.py`: Publicación de puppets y subida a Synapse.
  - `app/main.py`: Bucle principal y control de horario nocturno.
  - `data/stories.db`: Base de datos SQLite de historias ya procesadas.

---

## 7. Extensiones de Sigilo Avanzado Implementadas

Se implementaron e integraron completamente en el código y en la imagen Docker dos motores de indetectabilidad de nivel militar:

### A. Simulación Real de TLS con `curl_cffi` (Paridad de Huella JA3 / JA4 y HTTP/2) — IMPLEMENTADO ✅
- **El problema superado:** La librería estándar `requests` de Python se apoya en `urllib3` y `OpenSSL`. A nivel de paquetes de red, el apretón de manos TLS (*TLS Handshake*) expone un identificador criptográfico (`JA3` / `JA4`) que delata que la conexión proviene de Python y no de un navegador real, a pesar de que los encabezados declaren ser Google Chrome.
- **La solución integrada:**
  - Se instaló y compiló `curl_cffi` (v0.16.3 para arquitectura `aarch64`) directamente en la imagen Docker de `matrix-instagram-stories`.
  - En `instagram_client.py`: la sesión ahora se inicializa con `curl_requests.Session(impersonate="chrome131", proxies=proxies)`.
  - `curl_cffi` utiliza los binarios de cURL compilados con BoringSSL (la librería criptográfica de Chromium), emulando bit a bit el orden de suites de cifrado, extensiones TLS, curvas elípticas y parámetros de compresión HTTP/2 de Chrome 131.
  - Los firewalls perimetrales de Meta (Akamai / Shape Security) perciben la conexión como un navegador Google Chrome genuino.
  - Cuenta con *fallback* automático a `requests` estándar en caso de que alguna librería de sistema falte.

### B. Motor de Afinidad y Mejores Amigos (*Close Friends / Affinity Tray*) — IMPLEMENTADO ✅
- **Fundamento algorítmico:** Instagram ordena el carrusel de historias devuelto por GraphQL (`xdt_api__v1__feed__reels_tray`) de izquierda a derecha en función directa de la **afinidad algorítmica** (mejores amigos, interacciones frecuentes y mensajes directos).
- **Comportamiento humano emulado:** Un usuario real casi nunca recorre las 60-80 cuentas completas de su bandeja; mira las primeras 5 a 10 cuentas (sus amigos reales) y luego sale de la aplicación.
- **La solución integrada en `main.py` y `config.py`:**
  - Parámetro `AFFINITY_PRIORITY_LIMIT = 8` (configurable vía variable de entorno).
  - Parámetro `PRIORITIZE_CLOSE_FRIENDS = True`.
  - En cada ciclo, el daemon inspecciona las etiquetas `has_besties_media` y `is_bestie`.
  - Ordena las cuentas dando **prioridad absoluta a los Mejores Amigos (Close Friends)** y luego por el ranking natural del carrusel de afinidad.
  - Limita el escaneo a las primeras 8 cuentas con historias nuevas por ciclo.
  - **Ventaja de sigilo y recursos:** Reduce en más de un **80%** las peticiones al endpoint `reels_media`, eliminando patrones de scraping masivo y garantizando que las historias de personas cercanas se capturen de inmediato sin riesgo para la cuenta.

### C. Consistencia de Sesión Web y Cabeceras Dinámicas (`X-IG-WWW-Claim`, Client Hints) — IMPLEMENTADO ✅
- En cada respuesta HTTP, el servidor de Instagram emite o rota el header `x-ig-set-www-claim`. El bot captura este valor dinámicamente (`_sync_session_headers_and_claim`) y lo reenvía en el header `X-IG-WWW-Claim` de la siguiente petición, demostrando a Meta el rastreo de estado de una sesión web activa de Chrome.
- Las cabeceras `Sec-Ch-Ua`, `Sec-Ch-Ua-Mobile: ?0`, `Sec-Ch-Ua-Platform: "Windows"`, `X-ASBD-ID: 129477`, `X-IG-App-ID: 936619743392459` y `X-CSRFToken` se mantienen en sincronía exacta y consistente con la huella TLS de Chrome 131.

### D. Zero-Seen Markers (Modo Fantasma Absoluto) — IMPLEMENTADO ✅
- El cliente realiza exclusivamente peticiones de lectura a nivel de red (`reels_media`), y **nunca** emite el evento de reporte `POST /api/v1/stories/reel/seen`.
- **Beneficio:** Para los dueños de las cuentas tu usuario nunca aparece en el listado de visualizadores ("Visto por..."), eliminando por completo cualquier sospecha o reporte manual.

### E. Jitter Multiestado de Comportamiento Humano (`calculate_next_sleep_duration`) — IMPLEMENTADO ✅
- En vez de intervalos rígidos o un simple temporizador uniforme, el ciclo implementa una distribución probabilística de conducta humana:
  - **75% del tiempo:** Jitter gaussiano alrededor del intervalo base (30 a 60 min).
  - **15% del tiempo (pausas largas):** Simula que el usuario está trabajando u ocupado (+45 a +90 min adicionales).
  - **10% del tiempo (reapertura rápida):** Simula que el usuario abrió la app de nuevo al ratito (4 a 8 min).
- Elimina cualquier firma de periodicidad matemática detectable por análisis de series temporales.

### F. Precalentamiento Pasivo (*Passive Home Pre-Warm*) — IMPLEMENTADO ✅
- Una vez cada 3 horas, antes de consultar el carrusel de historias, el cliente realiza una visita pasiva a `https://www.instagram.com/` (`prewarm_session`) simulando la carga del home del navegador. Esto actualiza cookies de navegación perimetral y establece una secuencia de navegación lógica.

### G. Detección Temprana y Alertas Instantáneas a Matrix — IMPLEMENTADO ✅
- Función `check_suspicious_response`: Si Meta responde con `HTTP 429`, `checkpoint_required`, `checkpoint_url`, `/challenge/` o `feedback_required`:
  1. El cliente activa inmediatamente un disyuntor preventivo (2h para rate limits, 12h para desafíos/checkpoints).
  2. Cancela el procesamiento restante en seco para no comprometer la cuenta.
  3. Envía una notificación de alta prioridad con formato HTML a la sala de Matrix del usuario avisando del evento para que pueda abrir su navegador si es necesario.

