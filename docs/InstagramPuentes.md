# Arquitectura de Puentes de Instagram para Matrix: Análisis, Opciones y Guía Anti-Detección

> **Documento Técnico de Referencia**  
> **Servidor:** Oracle Cloud Infrastructure (`147.15.10.254`)  
> **Homeserver:** Matrix Synapse (`francomusco.duckdns.org`)  
> **Cliente:** Element X Android con Fork Beeper (`elementx-beep`)  
> **Red Residencial / Exit Node:** Tailscale (`pb-tv` - Chromecast / Android TV en Buenos Aires)  

---

## 1. Diagnóstico del Incidente y Descubrimientos Clave

Tras conectar el puente de Instagram vía `mautrix-meta`, Meta emitió la advertencia:  
*"Sospechamos que hay comportamientos automatizados en tu cuenta... No compartas tu contraseña ni uses herramientas de terceros"*.

### La verdad sobre Tailscale y la IP residencial
Contrario a la primera suposición teórica, la auditoría profunda del servidor demostró que **Tailscale SÍ estaba correctamente configurado y funcionando**:
* El daemon `tailscaled` corre en modo userspace con servidor SOCKS5 en el puerto `5040`.
* El exit node asignado es `pb-tv` (`100.88.209.125`, Android TV en Buenos Aires).
* Las peticiones cursadas por el proxy `127.0.0.1:5040` salen efectivamente por la IP residencial de Telefónica Argentina (`190.173.75.203`).
* El contenedor Docker `matrix-mautrix-meta` tenía configurado `proxy: socks5://172.18.0.1:5040` y los logs confirmaron su uso activo para llamadas GraphQL.

### La Causa Raíz: La Fuga de Multimedia (Media IP Split)
Al auditar `/opt/matrix/mautrix-meta/config.yaml`, se descubrió una inconsistencia crítica:
```yaml
network:
    proxy: socks5://172.18.0.1:5040
    proxy_media: false   # <--- FUGA CRÍTICA
    proxy_other: true
```
* **Consecuencia:** Las peticiones de texto y GraphQL salían por el proxy en **Buenos Aires, Argentina** (`190.173.75.203`), pero **la descarga y carga de fotos, stickers, avatares y multimedia iban directas por la interfaz pública de Oracle en San Pablo, Brasil** (`147.15.10.254`).
* Para los algoritmos de seguridad de Meta, una misma sesión de usuario conectándose simultáneamente desde una IP residencial argentina y un datacenter de Oracle en Brasil representa una **firma indiscutible de bot, proxy mal configurado o scraping**, lo que provocó la invalidación del `sessionid` y la emisión del aviso.

---

## 2. Cómo Detecta Meta la Automatización (Web API vs. App Protocol)

Para entender cómo evitar bloqueos, es fundamental distinguir los dos canales de comunicación que existen hacia Instagram:

```
                    ┌────────────────────────────────────────────────────────┐
                    │                   SERVIDORES DE META                   │
                    └──────────────────────────┬─────────────────────────────┘
                                               │
               ┌───────────────────────────────┴───────────────────────────────┐
               ▼                                                               ▼
   CANAL 1: WEB API (GraphQL)                                    CANAL 2: MOBILE APP (MQTT / Thrift)
   • Usado por: mautrix-meta (instameow)                         • Usado por: App oficial Android / Beeper
   • Endpoint: www.instagram.com/api/graphql                     • Protocolo: MQTT persistente sobre TLS
   • Autenticación: Cookies (sessionid, mid)                     • Payload: Binario Thrift / Protobuf
   • Telemetría esperada:                                        • Telemetría esperada:
     - Scripts de JavaScript ejecutados                          - Identificadores de hardware Android
     - Movimiento del mouse y scrolls                            - device_id, android_id, waterfall_id
     - Huella de canvas, WebGL y audio                           - Firmas criptográficas de APK móvil
     - Carga de recursos estáticos y CDN                         - Conexión viva de socket en segundo plano
```

### El problema de emular la Web sin navegador
`mautrix-meta` utiliza la librería en Go `instameow`. Esta librería no ejecuta un navegador real (headless Chrome/Firefox): simplemente realiza peticiones HTTP POST desnudas a los endpoints GraphQL de la web.
Cuando un usuario real usa Instagram Web, su navegador ejecuta scripts de protección de Meta (Kasada, Imperva, biometría conductual). Un script que envía 500 llamadas de GraphQL al día exactamente al endpoint de mensajería sin ejecutar JavaScript ni interactuar con la interfaz es clasificado como bot, incluso con IP residencial.

---

## 3. Fotos y Videos Efímeros ("Ver una sola vez")

El usuario consultó si a través de estos puentes es posible capturar y conservar fotos y videos enviados con la opción de visualización única (*View-Once* / *Allow Replay*).

### La respuesta técnica: Sí, es 100% posible
En la aplicación oficial de Instagram para Android e iOS:
1. El servidor de Meta envía al teléfono la URL del contenido multimedia en los servidores CDN junto con el flag `view_mode: "view_once"`.
2. Es la **propia aplicación móvil oficial** la que restringe la experiencia:
   - Activa el flag de seguridad del sistema operativo (`FLAG_SECURE` en Android) para impedir capturas de pantalla.
   - Carga el archivo JPG/MP4 en la memoria RAM temporal.
   - En cuanto el usuario cierra la vista, borra el archivo local y envía una confirmación al servidor indicando que fue consumido.

### Cómo lo maneja el puente Matrix
En `mautrix-meta`, la configuración incluye explícitamente:
```yaml
network:
    # Should view-once messages be disabled entirely?
    disable_view_once: false
```
Al recibir el evento del mensaje a nivel de protocolo de red:
1. El puente extrae el enlace directo del archivo multimedia desde el payload.
2. Descarga el archivo completo de forma inadvertida y lo sube al almacén de medios de Matrix Synapse (`mxc://...`).
3. El mensaje se publica en el salón de chat de Element X como una imagen o video normal y permanente.
4. **Resultado:** El receptor puede ver la imagen tantas veces como quiera, reenviarla, guardarla o descargarla en su galería sin que el remitente reciba alertas de captura de pantalla ni sospeche que el contenido no fue destruido.

---

## 4. Catálogo Completo de Arquitecturas y Opciones

A continuación se detallan todas las alternativas técnicas disponibles para conectar Instagram a Matrix, analizadas en profundidad:

---

### Opción A: Mautrix-Meta en VPS con Proxy Residencial SOCKS5 Blindado
*La solución actualmente desplegada y optimizada en tu servidor Oracle.*

```
[ Oracle Cloud (Brasil) ]                                   [ Tu Casa (Buenos Aires) ]
  Container mautrix-meta                                      Chromecast / Android TV
  (proxy_media: true)   ─── SOCKS5 (Tailscale :5040) ───►      (Exit Node: pb-tv)
  (proxy_other: true)                                                  │
                                                                       ▼ Salida a Internet
                                                                 IP: 190.173.75.203
                                                                 (Telefónica Argentina)
                                                                       │
                                                                       ▼
                                                             Servidores Instagram
```

* **Cómo funciona:**
  - `mautrix-meta` corre en Docker dentro del servidor de Oracle.
  - Toda conexión saliente (texto, GraphQL, polling y **ahora también multimedia**) pasa obligatoriamente por el túnel Tailscale hacia el exit node de tu casa (`pb-tv`).
* **Mejoras aplicadas hoy:**
  - `proxy_media: true`: Se eliminó la fuga de IP del datacenter de Oracle.
  - `proxy_other: true`: Cualquier petición adicional de la librería se enruta por el proxy.
  - `disable_typing: true`: Se eliminan las conexiones superfluas de "escribiendo..." que duplican el tráfico a Meta.
* **Ventajas:**
  - No requiere hardware adicional encendido las 24 horas salvo el Chromecast que ya tienes.
  - No consume batería de tu teléfono personal.
  - Soporta persistencia de fotos de visualización única.
* **Desventajas / Riesgos:**
  - Sigue basándose en cookies web (`sessionid`). Si Meta endurece los desafíos de telemetría web (checkpoints), la sesión puede requerir re-autenticación periódica.
* **Complejidad:** Media. Ya está 100% configurado en tu servidor.

---

### Opción B: Android Físico On-Device como Pasarela (Cero Riesgo de Baneo)
*El estándar de oro para cuentas críticas o personales principales.*

```
[ Dispositivo Android en Casa ]                             [ Oracle Cloud ]
  (Teléfono secundario / TV Box)                              Synapse Matrix Server
  • App Oficial Instagram (Play Store)                        (francomusco.duckdns.org)
  • Play Integrity: VÁLIDO (Certificado)                                ▲
  • Conexión MQTT nativa legítima                                      │
  • App Pasarela (Notification / Accessibility Listener) ──────────────┘
```

* **Cómo funciona:**
  - Se utiliza un dispositivo Android físico real en tu hogar (puede ser tu propio teléfono Samsung, un celular secundario en desuso conectado al cargador, o un TV Box/Chromecast con soporte de accesibilidad).
  - La aplicación oficial de Instagram corre en primer plano o segundo plano con una sesión móvil 100% normal.
  - Una app auxiliar liviana (companion app o bridge local) intercepta las notificaciones y mensajes entrantes de Instagram y los reenvía vía API a tu servidor Synapse en Oracle.
  - Al responder desde Element X en tu celular, el servidor envía el texto a la app pasarela, que lo despacha usando la app oficial.
* **Ventajas:**
  - **Riesgo de ban: 0%.** Meta ve únicamente la app oficial de Android corriendo en hardware certificado con Google Play Services y Knox.
  - Jamás pide checkpoints de navegador ni cookies.
* **Desventajas:**
  - Requiere tener el dispositivo Android encendido y conectado al Wi-Fi de tu casa permanentemente.
  - No siempre puede capturar fotos de "ver una sola vez" si la app oficial restringe la captura a nivel de pantalla.
* **Complejidad:** Media-Alta (requiere configurar la app pasarela en el dispositivo).

---

### Opción C: Android Virtualizado en Contenedor en VPS (Redroid / Waydroid)
*Investigado y descartado técnicamente para tu servidor actual.*

* **En qué consiste:**
  - Correr un sistema Android completo (AOSP) dentro de un contenedor Docker en el VPS de Oracle mediante [Redroid](https://github.com/remote-android/redroid).
* **Diagnóstico en tu servidor Oracle (`147.15.10.254`):**
  1. **Incompatibilidad de Kernel:** El kernel de Oracle Linux UEK (`6.12.0 el9uek.aarch64`) tiene desactivado el módulo de comunicación de procesos de Android (`# CONFIG_ANDROID_BINDER_IPC is not set`). Sin `/dev/binder`, Android no puede iniciar.
  2. **Play Integrity / SafetyNet:** Un contenedor Android en la nube tiene bootloader falso y carece de claves criptográficas de hardware (TEE). La app moderna de Instagram verifica la integridad del dispositivo (`Play Integrity API`); al fallar, bloquea el inicio de sesión.
  3. **Límite de Hardware:** Tu VPS cuenta con 1 vCPU y ya aloja Synapse, PostgreSQL, Coturn, WhatsApp y Gemini. Un runtime de Android requiere al menos 2 vCPUs y 2-3 GB de RAM exclusivos.
* **Conclusión:** **No viable** en tu instancia actual de Oracle sin cambiar el kernel y correr alto riesgo de detección por Play Integrity.

---

### Opción D: Beeper Oficial y Device Enrollment Propietario (`bbctl`)
*Cómo resuelve este problema la empresa Beeper.*

* **Cómo funciona:**
  - Beeper contrató al creador de Mautrix (Tulir) y cuenta con un equipo dedicado de ingeniería inversa de protocolos móviles.
  - **Device Enrollment:** Crearon un software propietario que no usa la Web. Al iniciar sesión, simula a nivel de bytes el registro de un teléfono Google Pixel o Samsung Galaxy, generando identificadores de hardware persistentes (`android_id`, `device_id`, claves de firmado de Thrift).
  - Mantienen servidores con proxies residenciales rotativos o permiten usar el modo **Beeper On-Device** (donde la app de Beeper en tu Android maneja el puente localmente).
* **Cómo aprovecharlo:**
  - Se puede usar una cuenta de Beeper exclusivamente para mantener el puente de Instagram conectado a través de su infraestructura móvil.
  - Mediante la herramienta de línea de comandos `bbctl` (Beeper Bridge Manager) o enlazando el homeserver, Beeper sincroniza los mensajes con el cliente Matrix sin que tengas que lidiar con la ingeniería inversa del protocolo móvil.
* **Ventajas:**
  - Mantenimiento y actualización de firmas a cargo de Beeper.
  - Protocolo móvil nativo sin riesgo de flags de navegador.
* **Desventajas:**
  - Dependes de una cuenta de Beeper activa y de sus políticas de servicio.
* **Complejidad:** Baja-Media.

---

### Opción E: Librerías de Android Private API (`instagrapi`)
*Alternativa programática en Python.*

* **Cómo funciona:**
  - Librerías como `instagrapi` en Python implementan directamente los endpoints de la app móvil (`i.instagram.com/api/v1/`) en lugar de los endpoints web GraphQL.
  - Permiten definir un modelo de teléfono específico, IMEI, User-Agent de la versión exacta del APK de Android y enviar las firmas HMAC requeridas por Meta.
* **Ventajas:**
  - El tráfico se parece mucho más a un teléfono que el de un navegador.
* **Desventajas:**
  - Meta actualiza con frecuencia los desafíos de inicio de sesión (Bloks) y las firmas internas, lo que rompe las librerías hasta que la comunidad publica parches.
* **Complejidad:** Alta (requiere montar un bridge a medida en Python).

---

## 5. Tabla Comparativa de Soluciones

| Criterio | Opción A: Mautrix-Meta + Proxy Residencial | Opción B: Android Físico On-Device | Opción C: Redroid en VPS | Opción D: Beeper Bridge (`bbctl`) | Opción E: Android Private API |
|---|---|---|---|---|---|
| **Riesgo de Ban** | Bajo (con proxy unificado) | **Nulo (0%)** | Alto (Play Integrity) | Muy Bajo | Medio |
| **Protocolo** | Web GraphQL | Android Oficial | Android Emulado | Android MQTT/Thrift | Android Private REST |
| **Fotos "Ver 1 vez"** | **Sí (Guardado permanente)** | Parcial | No | Sí | Sí |
| **Estabilidad** | Alta | Muy Alta | Baja | Muy Alta | Media |
| **Carga en Servidor** | Mínima (~80 MB RAM) | Ninguna (corre en casa) | Crítica (>2 GB RAM) | Ninguna | Baja |
| **Viabilidad Hoy** | **Inmediata (Ya configurada)** | Requiere setup en Android | Incompatible con kernel | Requiere cuenta Beeper | Requiere desarrollo |

---

## 6. Procedimiento Seguro para Reactivar tu Cuenta

Dado que acabas de recibir el aviso de comportamiento automatizado, **es crítico no apresurarse a reconectar el bridge de inmediato**.

### Protocolo de 3 pasos:

1. **Período de enfriamiento (Cooldown de 24 a 48 horas):**
   - Deja el bridge en estado desconectado (`Logged out, please relogin to continue`).
   - Usa tu cuenta de Instagram con normalidad desde tu teléfono personal (mira historias, navega el feed, chatea).
   - Ve a `Configuración y privacidad → Estado de la cuenta` y confirma que no haya advertencias activas ni restricciones de envío de mensajes.

2. **Verificación del blindaje de red:**
   - La corrección `proxy_media: true` ya está aplicada en `/opt/matrix/mautrix-meta/config.yaml` y el contenedor fue reiniciado.
   - Todo el tráfico de Instagram saldrá unificado a través de tu Chromecast en Buenos Aires (`190.173.75.203`).

3. **Re-login limpio:**
   - Cuando vuelvas a iniciar sesión, abre Instagram en modo incógnito desde un navegador en la **misma red Wi-Fi de tu casa** (no desde otra red ni desde el servidor).
   - Copia el comando cURL según las instrucciones del bot de Matrix (`login instagram`).
   - Una vez autenticado, el puente operará con su IP residencial uniforme tanto para mensajes como para contenido multimedia.
