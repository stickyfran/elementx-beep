# Manual del Servidor Matrix (Tuwunel / ex-Synapse) y sus Puentes (Bridges)

Este manual documenta la arquitectura del servidor Matrix (**migrado el 2026-11-24 de Matrix Synapse + Sliding Sync Proxy a Tuwunel 2.0.0 en Rust**), los bridges de mensajería (WhatsApp e Instagram/Meta), el Sliding Sync nativo (MSC4186) para Element X y la base de datos PostgreSQL.

---

## 1. Visión General de la Pila Matrix

El servidor ejecuta un nodo liviano de Matrix en Rust con capacidad de sincronización moderna y puentes de doble títere (*double puppeting*):

- **Homeserver:** **Tuwunel 2.0.0** (`ghcr.io/matrix-construct/tuwunel:latest`, ARM64, Rust + RocksDB embebido).
  - Configuración: `/opt/matrix/tuwunel/tuwunel.toml` y datos persistentes en `/opt/matrix/tuwunel/data/`.
  - Expuesto internamente en `tuwunel:8008` (con alias `synapse` y publicado en `127.0.0.1:8008` para scripts del host).
  - **DNS Docker:** Configurado con `dns_search: ["."]` en `docker-compose.yml` e `ip_lookup_strategy = 1` (IPv4) en `tuwunel.toml` para resolver correctamente `mautrix-whatsapp` y `mautrix-meta` sin sufijo Oracle VCN.
  - **Nota operativa DNS:** Si los contenedores de bridges se recrean y cambian de IP interna en `matrix-net`, reiniciar `matrix-tuwunel` (`sudo docker compose restart tuwunel`) limpia su caché DNS en memoria.
- **Proxy Inverso & TLS:** Caddy (`matrix-caddy`) con HTTPS automático sobre los dominios DuckDNS (`reverse_proxy tuwunel:8008`).
- **Sliding Sync Nativo (MSC4186):** Integrado directamente en **Tuwunel** (`/_matrix/client/unstable/org.matrix.simplified_msc3575/sync`). El antiguo contenedor `matrix-sliding-sync` fue retirado (`profiles: ["legacy"]`).
- **Base de Datos PostgreSQL 16 Alpine (`matrix-postgres`):** Mantiene las bases activas de los bridges (`mautrix_wa`, `mautrix_meta`) y conserva en frío las bases legacy `synapse` y `syncv3` como respaldo.
- **Protocolo de Puentes:** Mautrix Appservices (`mautrix-whatsapp` y `mautrix-meta`), registrados dinámicamente en la sala `#admins:francomusco.duckdns.org` mediante `!admin appservices register`.
- **Notificaciones Push:** `ntfy` (`matrix-ntfy`) integrado con Caddy.
- **Respaldo Frío y Rollback a Synapse:** `/opt/matrix/synapse` (11 GB), las bases `synapse`/`syncv3` y el directorio `/opt/matrix/backups/pre-tuwunel-2026-11-24/` (incluyendo `pg_dump` de `mautrix_wa`/`mautrix_meta`, `account_data.json`, `old_portals.json` y configs previas) se conservan intactos para permitir rollback inmediato.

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
- **Encuestas y Stickers de Voz (`config.yaml`):**
  - `extev_polls: true` habilitado en `/opt/matrix/mautrix-whatsapp/config.yaml` para enviar/recibir encuestas de WhatsApp vía MSC3381.
  - Los stickers de voz de WhatsApp (`audioStickerMessage`) aún no están soportados en `mautrix-whatsapp v26.09`.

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
        disable_xma_backfill: true
        disable_xma_always: true
        thread_backfill:
            batch_count: -1 # Ilimitado
            batch_delay: 2s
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

## 4. Sliding Sync Nativo (MSC4186) y Scripts de Migración/Unificación

Element X Android (`elementx-beep`) utiliza **Simplified Sliding Sync (MSC4186)** servido de forma nativa por **Tuwunel**:
- **Contenedor:** `matrix-tuwunel` (`http://tuwunel:8008` y `127.0.0.1:8008`)
- **Well-Known (`/.well-known/matrix/client`):** `{"m.homeserver":{"base_url":"https://francomusco.duckdns.org"}}` (sin el antiguo `org.matrix.msc3575.proxy`).
- **Migración / Remapeo de Account Data (`/opt/matrix/scripts/migrate_account_data_to_tuwunel.py`):** Script idempotente que re-subió los 86 medios/stickers de `im.ponies.user_emotes` desde `/opt/matrix/synapse/media_store` a Tuwunel (cacheados en `mxc_map.json`) y remapea los `roomId` de `com.beeper.merged_contacts`, `com.beeper.merged_chats`, `m.fluffybeep.merges`, `com.beeper.contact_dossiers` y `com.beeper.labels`. Se puede re-ejecutar a medida que los bridges terminen de recrear salas antiguas.
- **Motor de Unificación CardDAV (`/opt/matrix/scripts/contact_merge_sync.py`):** Adaptado a Tuwunel; lee los portales activos desde `mautrix_wa` / `mautrix_meta` en PostgreSQL, escribe las vCards 4.0 en Radicale (`/opt/matrix/radicale/data/collections/franco/contacts`) y actualiza `account_data` vía API HTTP de Tuwunel usando `FRANCO_TOKEN` desde `/opt/matrix/credentials/tuwunel_secrets.env`.
- **Sincronización por batch de Instagram (`/opt/matrix/scripts/sync_all_instagram_chats.py`):** Actualizado a Tuwunel (`BOT_ROOM = !YvPkOZeveogA4EunbpeFzh7vwWrKs5Mzf9T5sDjZR0E`), con `--batch 20` y pausa aleatoria de `5s–15s` entre cada `start-chat`. Lee los `fbid` desde `/opt/matrix/backups/pre-tuwunel-2026-11-24/meta_portals.json` (prioriza los de `com.beeper.merged_contacts`) y es reanudable (omite los que ya existen en `portal`). **El bot `@instagrambot` exige el prefijo `!ig` fuera de su management room**: el comando correcto es `!ig start-chat <fbid>` (sin prefijo el bot ignora el mensaje). No envía mensajes a contactos. Se lanza con `sudo setsid nohup python3 /opt/matrix/scripts/sync_all_instagram_chats.py --batch 0 > /tmp/ig_batch.log 2>&1 &`. El cron de 10 min de `migrate_account_data_to_tuwunel.py` se removió tras finalizar la fase inicial para evitar reescrituras periódicas innecesarias de `account_data` (ejecutarlo manualmente o reactivarlo solo durante backfills activos). Además, `/etc/cron.d/matrix-sync-ig` (cron diario de las 04:30 UTC) fue deshabilitado y archivado en `/opt/matrix/scripts/matrix-sync-ig.cron.disabled` porque los backfills automáticos disparaban tormentas de notificaciones (`ntfy`/Tuwunel) y crecimiento abrupto de media. **Regla obligatoria:** toda petición directa a Instagram/Meta desde scripts del VPS debe salir siempre por el proxy residencial de Tailscale (`socks5h://127.0.0.1:5040` en host / `socks5h://172.18.0.1:5040` en Docker), nunca directo desde la IP del VPS. *(Nota: `i.instagram.com/api/v1/direct_v2/inbox/` devolvió `HTTP 400 Prompt has contribution`, por lo que `mautrix-meta` sigue siendo la vía principal para abrir hilos históricos).*
- **Higiene de logs y contenedores legacy:** Docker tiene rotación global configurada en `/etc/docker/daemon.json` (`json-file`, `max-size: "50m"`, `max-file: "3"`), y los contenedores obsoletos `matrix-synapse` y `matrix-sliding-sync` (perfil `legacy`) permanecen eliminados para evitar loops de reinicio y consumo de disco.
- **Limpieza instantánea de notificaciones al leer en otro medio (`matrix-read-push-sync.service`):** Servicio systemd en `/etc/systemd/system/matrix-read-push-sync.service` que ejecuta `/opt/matrix/scripts/read_push_sync.py`. Monitorea `bridge.log` de `mautrix-whatsapp` y `mautrix-meta` buscando `m.marked_unread` (`{"unread":false}`, `status_code=200`) para `@franco:francomusco.duckdns.org` y envía un push silencioso `$beeper_clear_room` por `ntfy` (`https://francomusco-ntfy.duckdns.org/upgTRovsSUYQPd`), que Element X intercepta en `DefaultPushHandler` para cancelar la notificación de esa sala sin despertar `FetchPendingNotificationsWorker`.
- **Sincronización de `@username` de Instagram y teléfonos LID de WhatsApp (`beeper-room-handles-sync.timer`):** Timer systemd (cada 30 min) + servicio `beeper-room-handles-sync.service` que ejecuta `/opt/matrix/scripts/sync_room_handles.py`. Lee `ghost.metadata->>'username'` de `mautrix_meta` (Instagram) y `whatsmeow_lid_map.pn` para contactos `lid-*` de `mautrix_wa` (WhatsApp) y publica el mapa `{roomId -> {instagram, whatsapp}}` en Tuwunel `account_data` bajo la clave `com.beeper.room_handles` (consumida por `DefaultBeeperBridgeService`, `MessagesPresenter` y `RoomDetailsPresenter` sin alterar los nombres visibles de las salas).
- **Streaming directo de Instagram Reels sin almacenamiento (`ig-reel-resolver.service`):** Servicio systemd que ejecuta `/opt/matrix/scripts/ig_reel_resolver.py` en `172.18.0.1:8095` detrás de Caddy (`handle /_api/ig/*`). Valida el Bearer token de Matrix contra Tuwunel (`/account/whoami`), lee cookies frescas de `mautrix_meta` en PostgreSQL y obtiene el HTML del Reel vía el proxy residencial obligatorio de Tailscale (`socks5h://127.0.0.1:5040`) para devolver la URL directa `fbcdn.net` MP4 + thumbnail + `@author` (caché en memoria de 20 min, 0 bytes en disco). En paralelo, `mautrix-meta` corre con `disable_xma_always: true` y `disable_xma_backfill: true` para no descargar Reels ni adjuntos XMA en Tuwunel. ElementX-Beep los reproduce directamente con `ExoPlayer` nativo (`InstagramReelInlinePlayer.kt`, sin WebViews).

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

