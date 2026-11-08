# Manual del Servidor Matrix Synapse y sus Puentes (Bridges)

Este manual documenta la arquitectura del servidor Matrix Synapse, los bridges de mensajería (WhatsApp e Instagram/Meta), el servicio de Sliding Sync para Element X y la base de datos PostgreSQL.

---

## 1. Visión General de la Pila Matrix

El servidor ejecuta un nodo completo de Matrix con capacidad de sincronización moderna y puentes de doble títere (*double puppeting*):

- **Homeserver:** Matrix Synapse (`matrixdotorg/synapse:latest`).
- **Proxy Inverso & TLS:** Caddy (`matrix-caddy`) con HTTPS automático sobre los dominios DuckDNS.
- **Sliding Sync (MSC3575):** Proxy de sincronización rápida optimizado para clientes móviles de próxima generación como **Element X**.
- **Base de Datos Central:** PostgreSQL 16 Alpine con esquemas separados para Synapse, Sliding Sync y Bridges.
- **Protocolo de Puentes:** Mautrix Appservices (`mautrix-whatsapp` y `mautrix-meta`).
- **Notificaciones Push:** `ntfy` (`matrix-ntfy`) integrado con Caddy y Synapse.

---

## 2. Diagrama de Servicios y Puertos

```
             [Internet / Clientes Element X / Web]
                               │
                               ▼ (Puertos 80, 443 TCP/UDP)
                       [Caddy Reverse Proxy]
                               │
          ┌────────────────────┼────────────────────┐
          ▼ (Puerto 8008)      ▼ (Puerto 8009)      ▼ (Puerto 80)
   [Matrix Synapse]     [Sliding Sync Proxy]     [ntfy Push]
          │                    │
          │                    │
          ├────────────────────┴────────────────────┐
          ▼                                         ▼
   [PostgreSQL 16]                          [Appservices Matrix]
   (Bases: synapse, syncv3,             ┌───────────┴───────────┐
    mautrix_whatsapp, mautrix_meta)     ▼                       ▼
                               [mautrix-whatsapp]       [mautrix-meta]
                                (WhatsApp Web)          (Instagram / FB)
                                                                │
                                                                ▼ (SOCKS5 5040)
                                                        [Tailscale Exit Node]
```

---

## 3. Configuración de Puentes (Bridges)

### A. Bridge de WhatsApp (`mautrix-whatsapp`)
- **Directorio:** `/opt/matrix/mautrix-whatsapp/`
- **Registro Appservice:** `/opt/matrix/appservices/whatsapp-registration.yaml`
- **Mapeo de Usuarios:** Títeres virtuales con prefijo `@whatsapp_<phone>:francomusco.duckdns.org`.
- **Base de Datos:** PostgreSQL base `mautrix_whatsapp`.
- **Conexión:** Emula una sesión de WhatsApp Web vinculada mediante código QR.
- **Gestión en Matrix:**
  - Sala de control: hablar directamente con `@whatsappbot:francomusco.duckdns.org`.
  - Comando `login` para vincular sesión o ver el estado de la conexión.

### B. Bridge de Instagram / Meta (`mautrix-meta`)
- **Directorio:** `/opt/matrix/mautrix-meta/`
- **Registro Appservice:** `/opt/matrix/appservices/meta-registration.yaml`
- **Mapeo de Usuarios:** Títeres virtuales con prefijo `@instagram_<igid>:francomusco.duckdns.org` o `@meta_...`.
- **Base de Datos:** PostgreSQL base `mautrix_meta`.
- **Conexión, Proxy y Optimización de Sincronización:**
  - En su archivo de configuración `/opt/matrix/mautrix-meta/config.yaml`:
    ```yaml
    network:
        proxy: socks5://172.18.0.1:5040
        proxy_media: true
        proxy_other: true
        min_full_reconnect_interval_seconds: 60
        force_refresh_interval_seconds: 21600 # Auto-reconexión cada 6h para evitar sockets muertos
        disable_xma_backfill: false
        thread_backfill:
            batch_count: -1 # Ilimitado (sin límite artificial de hilos a sincronizar)
            batch_delay: 1s
    bridge:
        portal_event_buffer: 4096 # Ampliado desde 64 para evitar bloqueos por cola llena
        unknown_error_auto_reconnect: 1m # Auto-reconexión inmediata ante caídas de socket
        unknown_error_max_auto_reconnects: 99999
    backfill:
        enabled: true
        max_initial_messages: 500
        max_catchup_messages: 2000
        threads:
            max_initial_messages: 500
    ```
  - Todo el tráfico de Instagram sale obligatoriamente por el Exit Node de Tailscale (`pb-tv` en `172.18.0.1:5040`), protegiendo la cuenta contra bloqueos por IP de hosting.
  - **Detección de Caídas Silenciosas de WebSocket:** Si Instagram desconecta el socket DGW (`gateway.instagram.com/ws/lightspeed`), `unknown_error_auto_reconnect` (1m) y `force_refresh_interval_seconds` (6h) garantizan reconexión automática sin requerir reinicio manual. Si la tabla `meta_reconnection_state` almacena un estado obsoleto, limpiarla con `TRUNCATE meta_reconnection_state;` permite un handshake limpio mediante las cookies persistidas en `user_login`.
- **Gestión en Matrix:**
  - Sala de control: hablar con `@instagrambot:francomusco.duckdns.org`.


---

## 4. Sliding Sync y Compatibilidad con Element X

Element X Android (`elementx-beep`) no utiliza el protocolo tradicional de sincronización (`/sync v2`), sino **Sliding Sync (v3)**:
- **Contenedor:** `matrix-sliding-sync`
- **Servidor interno:** `http://synapse:8008`
- **Puerto interno:** `8009` (expuesto y ruteado transparentemente por Caddy).
- **Base de datos:** `syncv3` en PostgreSQL.
- **Ventajas:** Carga instantánea de la lista de chats, suscripción selectiva a salas visibles en pantalla y bajo consumo de batería y datos móviles.

---

## 5. Base de Datos PostgreSQL (`matrix-postgres`)

- **Host interno Docker:** `postgres:5432`
- **Usuario:** `postgres`
- **Contraseña:** Configurada en `docker-compose.yml` (`a559deef6e91a188907d7a30607ad5a8`).
- **Bases de datos alojadas:**
  1. `synapse`: Tablas del homeserver (eventos, cuentas, salas, llaves de firmado).
  2. `syncv3`: Caché de estado del proxy Sliding Sync.
  3. `mautrix_whatsapp`: Estado de sesión y chats de WhatsApp.
  4. `mautrix_meta`: Estado de sesión, cookies y mensajes del bridge de Instagram.

---

## 6. Comandos Habituales de Administración

```bash
# Ver estado de los contenedores de la pila Matrix
sudo docker ps --format "table {{.Names}}\t{{.Status}}\t{{.Ports}}"

# Ver registros en tiempo real de Synapse
sudo docker logs -f --tail 30 matrix-synapse

# Ver registros del bridge de Instagram
sudo docker logs -f --tail 30 matrix-mautrix-meta

# Ver registros del bridge de WhatsApp
sudo docker logs -f --tail 30 matrix-mautrix-whatsapp

# Reiniciar toda la pila con docker-compose
cd /opt/matrix && sudo docker-compose restart
```

---

## 7. Mensajes de Visualización Única (View Once / Ephemeral Media)

### A. Instagram Direct (`mautrix-meta`)
- **Mensajes Entrantes:** La API Web de Instagram no entrega medios efímeros estándar al bridge. Se utiliza un daemon de rescate (`scripts/ephemeral-daemon/daemon.py` basado en Playwright/Chromium) que intercepta los mensajes efímeros desde la sesión web antes de que expiren y los reenvía de forma segura al chat del usuario en Matrix.
- **Mensajes Salientes:** **No soportado a nivel de protocolo.** La API web de Meta (`IGDirectMediaSendMutation` / `upload.php`) no cuenta con soporte para crear medios efímeros (tipo Raven). Esa función está restringida en el backend de Meta exclusivamente a clientes nativos oficiales (iOS/Android) con cifrado client-side. Por seguridad del usuario y para evitar falsas expectativas de privacidad, **Element X bloquea el botón "Ver una sola vez" en salas de Instagram**, mostrando una advertencia informativa si el usuario lo pulsa.

### B. WhatsApp (`mautrix-whatsapp`)
- **Mensajes Salientes:** La versión actual del conversor Matrix (`mautrix-whatsapp/pkg/msgconv/from-matrix.go`) genera mensajes `waE2E.ImageMessage` estándar sin envoltorio `ViewOnceMessage`. Por tanto, Element X desactiva también el envío efímero hacia WhatsApp puenteado hasta que exista soporte específico en el bridge.

### C. Salas Nativas de Matrix
- En salas puras de Matrix, Element X sube el contenido multimedia (`uploadMedia`) y envía el evento canónico con los marcadores de visualización única:
  ```json
  {
    "msgtype": "m.image",
    "view_once": true,
    "org.matrix.msc.view_once": true,
    "com.beeper.view_once": true
  }
  ```

---

## 8. Mantenimiento Automático y Limpieza de Almacenamiento

Para prevenir saturación del volumen raíz del servidor (`/dev/mapper/ocivolume-root`, 30 GB) por acumulación de videos pesados de Reels, Stories y cachés, se encuentra operativo un sistema de limpieza periódica desatendida.

### A. Componentes del Sistema
1. **Garbage Collector Selectivo (`/opt/matrix/scripts/gc_reels.py`):**
   - **Reels de Instagram en chats:** Purga archivos de video `.mp4` con más de **14 días** de antigüedad mediante la API oficial de administración de Synapse (`DELETE /_synapse/admin/v1/media/{server}/{media_id}`).
   - **Historias de Instagram (`@instagram-stories`):** Purga archivos de historias (`upload_name LIKE 'story_%'`) con más de **7 días** de antigüedad.
   - **Integridad y Seguridad:** Solo se elimina el binario pesado en disco y sus miniaturas (`local_thumbnails`); los mensajes de chat y los enlaces a los reels originales se preservan intactos en Element X. **Nunca** toca notas de voz, fotos de cámara ni videos personales.
2. **Orquestador Maestro (`/opt/matrix/scripts/matrix-cleaner.sh`):**
   - Ejecuta `gc_reels.py` con las retenciones configuradas (14d reels / 7d stories).
   - Vacía cachés efímeras en ReDroid (`/data/local/tmp`, `/data/anr`, `/data/data/.../cache`).
   - Rota y trunca registros pesados de bridges (`mautrix-*/logs/`) mayores a 50 MB y elimina rotados de más de 7 días.
   - Purga miniaturas de Synapse no accedidas en más de 30 días.
   - Ejecuta `docker image prune -f` y `docker builder prune -f`.
   - Notifica el resultado del mantenimiento y espacio libre vía `ntfy` (`matrix-admin`).
3. **Temporizador Systemd:**
   - Servicio: `/etc/systemd/system/matrix-cleaner.service`
   - Timer: `/etc/systemd/system/matrix-cleaner.timer`
   - Frecuencia: Semanal, todos los **domingos a las 04:00 UTC**.

### B. Ejecución Manual y Diagnóstico
```bash
# Ejecutar mantenimiento manualmente de forma inmediata
sudo systemctl start matrix-cleaner.service

# Consultar log de la última ejecución
sudo tail -n 50 /var/log/matrix-cleaner.log

# Simular borrado de reels y stories sin tocar archivos
sudo python3 /opt/matrix/scripts/gc_reels.py --retention-days 14 --stories-retention-days 7 --dry-run
```

