# Guía y Reglas para el Mantenimiento de Manuales Técnicos (`Manuales/`)

Este documento define la directriz y el protocolo que **tanto cualquier Inteligencia Artificial como los desarrolladores humanos** deben seguir obligatoriamente para crear, consultar y mantener actualizada la documentación ubicada en el directorio `Manuales/`.

---

## 1. Principio Fundamental: Doble Utilidad (Humano + IA)

Los manuales de esta carpeta no son simple texto divulgativo ni volcados crudos de logs:
1. **Para el Humano:** Deben ser claros, concisos, bien estructurados visualmente con tablas, rutas absolutas y comandos ejecutables listos para copiar y pegar sin ambigüedad.
2. **Para la IA:** Deben ser técnicamente precisos, exhaustivos en contratos de API, variables de entorno, puertos, rutas de archivos del servidor, esquemas de bases de datos y topología de red, permitiendo que cualquier agente tome decisiones o resuelva incidencias sin "adivinar".

---

## 2. Regla de Actualización Obligatoria ("Docs-as-Code")

> [!IMPORTANT]
> **REGLA DE ORO:** Si modificas código, infraestructura, credenciales, puertos o endpoints de cualquier servicio documentado, **ES OBLIGATORIO** actualizar su correspondiente archivo en `Manuales/` en la misma tarea o pull request. Nunca des por terminado un cambio de arquitectura sin sincronizar su manual.

### Matriz de Impacto y Manuales Asociados:

| Componente Modificado | Manual a Actualizar | Qué debe reflejarse |
| :--- | :--- | :--- |
| **Bot de Gemini** (`/opt/matrix/gemini-bot/index.js`, prompt, cookies, endpoints) | `Manuales/Bot_Gemini.md` | Nuevos comandos, cambios en endpoints HTTP (`/chat`, `/summarize`), manejo de cookies o proxies. |
| **Daemon de Instagram Stories** (`/opt/matrix/instagram-stories/`) | `Manuales/Bot_Instagram_Stories.md` | Cambios en intervalos, delays gaussianos, lógica de sigilo, schemas de `stories.db` o comandos de sala. |
| **Servidor OCI, Red Docker o Tailscale** (`docker-compose.yml`, `tailscaled`, iptables) | `Manuales/Servidor_Oracle_y_Tailscale.md` | IPs de contenedores, puertos SOCKS5, credenciales de SSH, exit nodes o variables `NO_PROXY`. |
| **Matrix Synapse, Sliding Sync o Bridges** (`mautrix-whatsapp`, `mautrix-meta`, PostgreSQL) | `Manuales/Matrix_Synapse_y_Bridges.md` | Configuración de appservices, bases de datos de postgres, puertos de Sliding Sync o flujos de doble títere. |
| **Android Virtualizado (ReDroid) & Efímeros** (`/opt/matrix/redroid/`, Piko) | `Manuales/ReDroid_y_Capturador_Efimero.md` | Configuración de ReDroid, módulo binder, túnel ADB/scrcpy, persistencia y watcher de medios efímeros. |
| **Transcripción de Voz en Android** (`features/voicetranscription/`) | `GeminiNotas.md` | Contratos de red con el bot, componentes de Compound UI utilizados y manejo de cacheo local. |

---

## 3. Estructura Estándar de un Manual

Todo manual dentro de `Manuales/` debe mantener una anatomía homogénea:

1. **Título y Propósito (`# Nombre del Servicio`):** Una frase resumen de qué hace el componente y su contexto.
2. **Estado Operativo:** Si el servicio está activo (`Running`) o pausado/frenado (`Exited`), destacando advertencias de no encendido si corresponde.
3. **Diagrama de Arquitectura / Flujo:** Diagrama en bloque de texto o Mermaid que muestre el camino del dato (Cliente -> Synapse -> Bot -> Proxy -> Servicio externo).
4. **Topología de Red y Dependencias:** Rutas de red internas (`matrix-net`), puertos locales, variables de entorno (`.env` o compose) y dependencias de otros contenedores.
5. **Comportamiento / Lógica Central:** Cómo procesa la información (algoritmos, buffers, retardos, disyuntores, persistencia).
6. **Mapeo de Archivos en Servidor:** Tabla o lista de rutas absolutas de código, datos persistentes y configuración.
7. **Comandos de Operación y Diagnóstico:** Comandos exactos de `docker`, `curl`, `psql` o pruebas sintéticas para verificar la salud del servicio.

---

## 4. Instrucciones Específicas para Agentes de IA

Cuando un usuario te pida modificar o inspeccionar un servicio:

1. **Lectura Previa (Fase de Contexto):**
   - Antes de tocar archivos en el servidor o sugerir cambios de arquitectura, lee el manual correspondiente con `view_file` (ej: `Manuales/Servidor_Oracle_y_Tailscale.md`).
2. **No romper convenciones documentadas:**
   - Si el manual indica que el tráfico debe salir por `socks5://172.18.0.1:5040`, **no introduzcas llamadas directas sin proxy**.
   - Si el manual indica que un contenedor debe permanecer detenido (ej: `matrix-instagram-stories`), **no ejecutes comandos que lo inicien**.
3. **Actualización Proactiva (Fase de Cierre):**
   - Tras aplicar cambios en el código o despliegue, edita el manual correspondiente agregando la nueva funcionalidad, modificando parámetros que hayan cambiado y registrando la fecha/versión.
   - Informa al usuario en tu respuesta final qué manual fue actualizado y qué sección específica refleja el cambio.
