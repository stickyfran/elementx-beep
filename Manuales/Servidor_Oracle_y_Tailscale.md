# Manual de Conexión del Servidor Oracle VPS y Tailscale

Este documento recopila la información de infraestructura, acceso SSH, topología de red de Docker y la configuración de **Tailscale** utilizada para la salida residencial y protección de servicios.

---

## 1. Datos de Conexión del Servidor

- **Proveedor:** Oracle Cloud Infrastructure (OCI).
- **Dirección IP Pública:** `147.15.10.254`
- **Dominio Principal (DuckDNS):** `francomusco.duckdns.org`
- **Dominio Notificaciones (ntfy):** `francomusco-ntfy.duckdns.org`
- **Usuario SSH:** `opc`
- **Autenticación SSH:** Clave privada SSH (`~/.ssh/id_rsa` o configurada en el cliente).
- **Comando de acceso rápido:**
  ```bash
  ssh -o StrictHostKeyChecking=no opc@147.15.10.254
  ```
- **Directorio raíz de servicios Matrix:** `/opt/matrix/`

---

## 2. Configuración y Topología de Tailscale

Tailscale se encuentra instalado a nivel de host en el VPS y actúa como un **puente de salida residencial (Exit Node)**.

### A. Estado de la Red Tailscale (`tailscale status`)
- **Instancia Servidor (VPS):**
  - IP Tailscale: `100.120.217.59` (`instance-20260917-0930`)
  - Sistema: Linux
- **Nodo de Salida Residencial (Exit Node):**
  - Nombre: `pb-tv`
  - IP Tailscale: `100.88.209.125`
  - IP Pública Residencial: `190.173.75.203` (Argentina)
  - Estado: Activo como Exit Node (`active; exit node; direct`)

### B. Servicios de Proxy Residencial de Tailscale en el VPS
El daemon de Tailscale se ejecuta en el host mediante `/etc/default/tailscaled`:
```bash
FLAGS="-tun=userspace-networking -socks5-server=0.0.0.0:5040 -outbound-http-proxy-listen=0.0.0.0:5041"
```
- **SOCKS5 Proxy (Puerto `5040`):** Accesible en `socks5://172.18.0.1:5040`. Utilizado por `matrix-mautrix-meta` y `matrix-gemini-bot`.
- **HTTP/HTTPS CONNECT Proxy (Puerto `5041`):** Accesible en `http://172.18.0.1:5041`. Utilizado a nivel de sistema operativo por **ReDroid (Android 12)** mediante `settings put global http_proxy 172.18.0.1:5041`.
- **Función:** Todo el tráfico que atraviese estos puertos saldrá a internet con la IP residencial de Argentina (`pb-tv`), evitando bloqueos o detecciones de IP de datacenter por parte de Meta o Google.

---

## 3. Red Docker (`matrix-net`)

Los servicios están conectados en la red tipo bridge llamada `matrix-net`:
- **Subred:** `172.18.0.0/16`
- **Gateway:** `172.18.0.1`
- **Mapeo de IPs y Contenedores habituales:**

| IP Interna | Contenedor | Función |
| :--- | :--- | :--- |
| `172.18.0.2` | `matrix-postgres` | Base de datos PostgreSQL 16 |
| `172.18.0.3` | `matrix-synapse` | Servidor Homeserver de Matrix |
| `172.18.0.4` | `matrix-sliding-sync` | Proxy de Sliding Sync para Element X |
| `172.18.0.5` | `matrix-mautrix-whatsapp` | Bridge de WhatsApp |
| `172.18.0.6` | `matrix-mautrix-meta` | Bridge de Instagram / Messenger |
| `172.18.0.7` | `matrix-caddy` | Reverse proxy web y certificados TLS |
| `172.18.0.8` | `matrix-ntfy` | Servidor de notificaciones push |
| `172.18.0.9` | `matrix-radicale` | Servidor CalDAV/CardDAV |
| `172.18.0.11` | `matrix-gemini-bot` | Bot de IA Gemini |
| *(Detenido)* | `matrix-instagram-stories` | Captura de historias de Instagram |

---

## 4. Reglas de Enrutamiento y "No Proxy"

Para asegurar máximo rendimiento y evitar saturación innecesaria del túnel Tailscale:

1. **Tráfico Externo que DEBE usar el Proxy:**
   - Consultas y subida de archivos a Google (`gemini-web-api` en el bot de Gemini).
   - Consultas GraphQL, llamadas de API y descargas de CDN de Instagram (`mautrix-meta` e `instagram-stories`).
2. **Tráfico Interno que NUNCA debe usar el Proxy (`NO_PROXY`):**
   - Conexiones a Matrix Synapse (`http://synapse:8008`).
   - Conexiones a PostgreSQL (`postgres:5432`).
   - Consultas locales entre contenedores (`matrix-net`).
   - Configuración en contenedores:
     ```yaml
     NO_PROXY: localhost,127.0.0.1,synapse,postgres,mautrix-meta,matrix-net
     ```

---

## 5. Comandos Útiles de Diagnóstico

```bash
# Verificar estado y exit node de Tailscale
tailscale status

# Verificar si el proxy SOCKS5 está escuchando en el puerto 5040
sudo ss -tulpn | grep 5040

# Probar la IP pública saliente a través del proxy SOCKS5
curl -x socks5h://localhost:5040 https://ifconfig.me/ip
# (Debe responder con la IP residencial: 190.173.75.203)

# Comprobar estado de todos los contenedores
sudo docker ps -a
```

---

## 6. Arquitectura de Almacenamiento y Particionamiento (LVM)

- **Disco Físico:** `/dev/sda` (46.6 GiB ~ 50 GB Boot Volume base de OCI).
- **Consolidación de Particiones (LVM):**
  - Anteriormente, Oracle Linux fragmentaba el almacenamiento en dos volúmenes: `ocivolume-root` (29.5 GB para `/`) y `ocivolume-oled` (15.0 GB reservados para diagnósticos de Oracle que sólo utilizaban ~380 MB).
  - El volumen `ocivolume-oled` fue desmantelado y sus datos reubicados en el directorio `/var/oled` del sistema raíz.
  - El 100% del espacio recuperado (+15.0 GB) fue asignado a `ocivolume-root` mediante `lvextend` y `xfs_growfs /`.
- **Estructura Actual:**
  - `sda3` (44.5 GB) → `ocivolume-root` montado en `/` (**45 GB totales**, con **~19 GB libres**).
- **Capacidad de Expansión OCI Always Free:**
  - En la consola web de Oracle Cloud ([cloud.oracle.com](https://cloud.oracle.com)), el Boot Volume se puede ampliar hasta **200 GB gratuitos**.
  - Tras ampliar el volumen en la consola web, el comando `sudo /usr/libexec/oci-growfs -y` expande la partición `/` en caliente sin necesidad de reinicios.

