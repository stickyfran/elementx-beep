#!/usr/bin/env python3
"""
High-Precision 120 FPS Transition Profiler for elementx-beep.
Captures nanosecond-level Android framestats from dumpsys gfxinfo during room entry transition.
Analyzes exact frame durations against 120Hz deadline (8.33ms) and 60Hz deadline (16.66ms),
and decomposes slow frames into UI Thread, Measure/Layout, Draw, RenderThread, and GPU phases.
"""

import subprocess
import time
import re
import sys
import xml.etree.ElementTree as ET

PACKAGE = "io.element.android.x.debug"
FRAME_DEADLINE_120FPS_MS = 8.33
FRAME_DEADLINE_60FPS_MS = 16.66

def adb_cmd(args):
    return subprocess.run(["adb"] + args, capture_output=True, text=True, errors="replace")

def get_pid():
    r = adb_cmd(["shell", "pidof", PACKAGE])
    return r.stdout.strip()

def dump_ui_elements():
    adb_cmd(["shell", "uiautomator", "dump", "/data/local/tmp/uidump.xml"])
    r = adb_cmd(["shell", "cat", "/data/local/tmp/uidump.xml"])
    xml_str = r.stdout
    if not xml_str or "<hierarchy" not in xml_str:
        return []
    root = ET.fromstring(xml_str)
    elements = []
    for node in root.iter("node"):
        text = node.attrib.get("text", "")
        desc = node.attrib.get("content-desc", "")
        res_id = node.attrib.get("resource-id", "")
        bounds = node.attrib.get("bounds", "")
        if text or desc:
            elements.append({
                "text": text,
                "desc": desc,
                "id": res_id.split("/")[-1] if "/" in res_id else res_id,
                "bounds": bounds
            })
    return elements

def parse_bounds(bounds_str):
    b = bounds_str.replace("][", ",").replace("[", "").replace("]", "").split(",")
    if len(b) == 4:
        return (int(b[0]) + int(b[2])) // 2, (int(b[1]) + int(b[3])) // 2
    return None, None

def ensure_home_screen():
    print("[*] Verificando pantalla actual...")
    adb_cmd(["shell", "am", "start", "-n", f"{PACKAGE}/io.element.android.x.MainActivity"])
    time.sleep(0.6)

    elements = dump_ui_elements()
    is_in_chat = any("Atrás" in el["desc"] or "Grabar mensaje" in el["desc"] or "Adjuntar archivo" in el["desc"] for el in elements)
    if is_in_chat:
        print("[*] Actualmente dentro de un chat. Presionando 'Atrás'...")
        for el in elements:
            if "Atrás" in el["desc"]:
                cx, cy = parse_bounds(el["bounds"])
                if cx is not None:
                    adb_cmd(["shell", "input", "tap", str(cx), str(cy)])
                    time.sleep(1.0)
                    break
        else:
            adb_cmd(["shell", "input", "keyevent", "KEYCODE_BACK"])
            time.sleep(1.0)
    
    # Verify we are on home screen
    elements = dump_ui_elements()
    return elements

def find_first_room(elements):
    # Rooms in home screen usually have display name and last message time or unread counts
    # Exclude system/top bar buttons
    exclude = {"Búsqueda", "Buscar", "Opciones", "Invitar", "Settings", "Ajustes", "Home", "Mensajes no leídos", "Favoritos", "Todos", "People", "Grupos", "Gemini"}
    candidate_rooms = []
    for el in elements:
        text = el["text"].strip()
        desc = el["desc"].strip()
        label = text or desc
        if not label or label in exclude or "call" in label.lower() or "llamada" in label.lower():
            continue
        cx, cy = parse_bounds(el["bounds"])
        # Room list items are in the main scrollable area (Y between 350 and 1500)
        if cx is not None and 350 <= cy <= 1500 and cx > 200:
            candidate_rooms.append((label, cx, cy, el["bounds"]))
    return candidate_rooms

def run_transition_test():
    pid = get_pid()
    if not pid:
        print("[ERROR] La aplicación no está en ejecución.")
        return

    print(f"[*] App PID: {pid}")
    elements = ensure_home_screen()
    rooms = find_first_room(elements)

    if not rooms:
        print("[!] No se encontraron salas en la lista visible. Mostrando elementos:")
        for el in elements[:15]:
            print(f"   - {el['text'] or el['desc']} ({el['bounds']})")
        return

    target_room, rx, ry, bounds = rooms[0]
    print(f"[*] Sala objetivo para probar transición: '{target_room}' en ({rx}, {ry}) [bounds: {bounds}]")

    # Reset gfxinfo and clear logcat
    print("[*] Reseteando contadores gfxinfo y limpiando logcat...")
    adb_cmd(["shell", "dumpsys", "gfxinfo", PACKAGE, "reset"])
    adb_cmd(["shell", "logcat", "-c"])
    
    # Start async atrace to capture exact function calls and slice durations
    print("[*] Iniciando captura atrace en segundo plano...")
    adb_cmd(["shell", "atrace", "--async_start", "-b", "32768", "-a", PACKAGE, "view", "gfx", "am", "wm", "res"])
    time.sleep(0.3)

    # Tap the room to trigger transition
    t_start = time.time()
    print(f"[*] >>> ENTRANDO AL CHAT (tap en {rx}, {ry}) <<<")
    adb_cmd(["shell", "input", "tap", str(rx), str(ry)])

    # Wait for the transition to complete (animation is ~280ms, initial load ~300ms)
    time.sleep(1.5)
    t_end = time.time()

    # Capture dumpsys gfxinfo with framestats
    print("[*] Capturando framestats de GPU/RenderThread...")
    gfx_res = adb_cmd(["shell", "dumpsys", "gfxinfo", PACKAGE, "framestats"])
    log_res = adb_cmd(["shell", "logcat", "-d", "-v", "threadtime", "--pid", pid])

    # Stop atrace and retrieve trace data
    print("[*] Deteniendo atrace y recuperando trazas de métodos...")
    trace_res = adb_cmd(["shell", "atrace", "--async_stop"])

    parse_and_report(gfx_res.stdout, log_res.stdout, trace_res.stdout, target_room, pid)

def parse_and_report(gfx_out, log_out, trace_out, room_name, pid):
    lines = gfx_out.splitlines()
    in_framestats = False
    header = None
    frames = []

    for line in lines:
        line = line.strip()
        if line.startswith("---PROFILEDATA---"):
            in_framestats = True
            continue
        if in_framestats:
            if line.startswith("Flags,") or line.startswith("FLAGS,"):
                header = [h.strip() for h in line.split(",") if h.strip()]
                continue
            if not line or line.startswith("---"):
                in_framestats = False
                continue
            parts = line.split(",")
            if len(parts) >= 15:
                try:
                    vals = [int(p.strip()) for p in parts if p.strip()]
                    frames.append(vals)
                except ValueError:
                    pass

    print("\n" + "="*70)
    print(f"       REPORTE DE FLUIDEZ 120 FPS: ENTRADA A CHAT ('{room_name}')")
    print("="*70)

    if not frames or not header:
        print("[!] No se capturaron frames en framestats.")
        return

    # Map header column names to indices
    col_map = {name.lower(): idx for idx, name in enumerate(header)}
    intended_vsync_idx = col_map.get("intendedvsync", 2)
    handle_input_idx = col_map.get("handleinputstart", 5)
    animation_start_idx = col_map.get("animationstart", 6)
    perform_traversals_idx = col_map.get("performtraversalsstart", 7)
    draw_start_idx = col_map.get("drawstart", 8)
    frame_deadline_idx = col_map.get("framedeadline", 9)
    sync_queued_idx = col_map.get("syncqueued", 13)
    sync_start_idx = col_map.get("syncstart", 14)
    issue_draw_idx = col_map.get("issuedrawcommandsstart", 15)
    swap_buffers_idx = col_map.get("swapbuffers", 16)
    frame_completed_idx = col_map.get("framecompleted", 17)
    gpu_completed_idx = col_map.get("gpucompleted", 20)

    total_frames = len(frames)
    frames_over_120fps = []
    frames_over_60fps = []
    total_duration_sum = 0.0
    durations = []

    for idx, f in enumerate(frames):
        if len(f) <= max(frame_completed_idx, intended_vsync_idx):
            continue
        intended_vsync = f[intended_vsync_idx]
        handle_input = f[handle_input_idx] if handle_input_idx < len(f) else intended_vsync
        animation_start = f[animation_start_idx] if animation_start_idx < len(f) else intended_vsync
        perform_traversals = f[perform_traversals_idx] if perform_traversals_idx < len(f) else intended_vsync
        draw_start = f[draw_start_idx] if draw_start_idx < len(f) else intended_vsync
        sync_queued = f[sync_queued_idx] if sync_queued_idx < len(f) else intended_vsync
        sync_start = f[sync_start_idx] if sync_start_idx < len(f) else intended_vsync
        issue_draw = f[issue_draw_idx] if issue_draw_idx < len(f) else intended_vsync
        frame_completed = f[frame_completed_idx]

        total_ms = (frame_completed - intended_vsync) / 1_000_000.0
        durations.append(total_ms)
        total_duration_sum += total_ms

        ui_thread_ms = (sync_queued - intended_vsync) / 1_000_000.0
        input_ms = max(0.0, (animation_start - handle_input) / 1_000_000.0)
        anim_ms = max(0.0, (perform_traversals - animation_start) / 1_000_000.0)
        traversals_ms = max(0.0, (draw_start - perform_traversals) / 1_000_000.0)
        draw_ms = max(0.0, (sync_queued - draw_start) / 1_000_000.0)
        render_sync_ms = max(0.0, (issue_draw - sync_start) / 1_000_000.0)
        render_issue_ms = max(0.0, (frame_completed - issue_draw) / 1_000_000.0)

        detail = {
            "index": idx + 1,
            "total_ms": total_ms,
            "ui_thread_ms": ui_thread_ms,
            "input_ms": input_ms,
            "anim_ms": anim_ms,
            "traversals_ms": traversals_ms,
            "draw_ms": draw_ms,
            "render_sync_ms": render_sync_ms,
            "render_issue_ms": render_issue_ms,
        }

        if total_ms > FRAME_DEADLINE_120FPS_MS:
            frames_over_120fps.append(detail)
        if total_ms > FRAME_DEADLINE_60FPS_MS:
            frames_over_60fps.append(detail)

    durations.sort()
    avg_ms = total_duration_sum / max(1, total_frames)
    p50_ms = durations[int(len(durations) * 0.50)] if durations else 0
    p90_ms = durations[int(len(durations) * 0.90)] if durations else 0
    p95_ms = durations[int(len(durations) * 0.95)] if durations else 0
    p99_ms = durations[int(len(durations) * 0.99)] if durations else 0

    print(f" • Total frames renderizados en la ventana: {total_frames}")
    print(f" • Frames que violaron el target de 120 FPS (>8.33ms): {len(frames_over_120fps)} ({len(frames_over_120fps)*100/total_frames:.1f}%)")
    print(f" • Frames que violaron el target de 60 FPS (>16.66ms): {len(frames_over_60fps)} ({len(frames_over_60fps)*100/total_frames:.1f}%)")
    print(f" • Promedio: {avg_ms:.2f}ms | p50: {p50_ms:.2f}ms | p90: {p90_ms:.2f}ms | p95: {p95_ms:.2f}ms | p99: {p99_ms:.2f}ms")

    if frames_over_120fps:
        print("\n" + "-"*70)
        print(" [DETALLE DE FRAMES LENTOS (>8.33ms) - DESGLOSE POR FASE]")
        print("-"*70)
        print(f" {'Frame':<6} | {'Total':<8} | {'UI Thread':<10} | {'Traversals':<11} | {'Draw/Rec':<9} | {'RT Sync':<8} | {'RT Issue':<8}")
        print(f" {'#':<6} | {'(ms)':<8} | {'(ms)':<10} | {'(ms)':<11} | {'(ms)':<9} | {'(ms)':<8} | {'(ms)':<8}")
        print("-" * 70)
        for f in frames_over_120fps[:20]: # show worst 20
            print(f" #{f['index']:<5} | {f['total_ms']:<8.2f} | {f['ui_thread_ms']:<10.2f} | {f['traversals_ms']:<11.2f} | {f['draw_ms']:<9.2f} | {f['render_sync_ms']:<8.2f} | {f['render_issue_ms']:<8.2f}")

    # Analyze logs
    print("\n" + "="*70)
    print("                     ANÁLISIS DE LOGCAT EN LA ENTRADA")
    print("="*70)
    log_lines = log_out.splitlines()

    skipped = [l for l in log_lines if "Choreographer" in l and "Skipped" in l]
    if skipped:
        print(f" • [Choreographer Skipped Frames]: {len(skipped)} advertencias del sistema:")
        for s in skipped[:5]:
            print(f"    {s.strip()}")
    else:
        print(" • [Choreographer]: 0 frames skipped reportados por el sistema.")

    perf_logs = [l for l in log_lines if "PERF" in l or "TimelinePresenter" in l or "JoinedRoomFlowNode" in l]
    if perf_logs:
        print(f"\n • [Puntos de traza]:")
        for p in perf_logs[:10]:
            print(f"    {p.strip()}")

    # Analyze atrace method slices
    print("\n" + "="*70)
    print("           ANÁLISIS DE MÉTODOS Y SLICES (ATRACE / SYSTRACE)")
    print("="*70)
    
    # Parse trace slices for our pid
    thread_stacks = {} # tid -> list of (name, start_ts)
    completed_slices = [] # (tid, thread_name, name, duration_ms, start_ts)
    
    trace_re = re.compile(r'^\s*([^\s]+)-(\d+)\s+\(\s*(\d+)\)\s+.*?(\d+\.\d+):\s+tracing_mark_write:\s+([BE])(?:\|(\d+)(?:\|(.*))?)?')
    
    for t_line in trace_out.splitlines():
        m = trace_re.match(t_line)
        if not m:
            continue
        task_name, tid_str, tgid_str, ts_str, event_type, slice_pid, slice_name = m.groups()
        if tgid_str != str(pid) and slice_pid != str(pid) and str(pid) not in task_name:
            continue
            
        tid = int(tid_str)
        ts = float(ts_str)
        
        if tid not in thread_stacks:
            thread_stacks[tid] = []
            
        if event_type == 'B':
            name = slice_name if slice_name else "unnamed"
            thread_stacks[tid].append((name, ts))
        elif event_type == 'E':
            if thread_stacks[tid]:
                name, start_ts = thread_stacks[tid].pop()
                dur_ms = (ts - start_ts) * 1000.0
                if dur_ms >= 2.0: # Track slices >= 2ms
                    completed_slices.append((tid, task_name, name, dur_ms, start_ts))

    # Sort slices by duration descending
    completed_slices.sort(key=lambda x: x[3], reverse=True)
    
    main_slices = [s for s in completed_slices if str(pid) == str(s[0])]
    rt_slices = [s for s in completed_slices if "RenderThread" in s[1]]
    other_slices = [s for s in completed_slices if str(pid) != str(s[0]) and "RenderThread" not in s[1]]
    
    if main_slices:
        print(f" • [Main UI Thread ({pid})] Top llamadas más pesadas durante la transición:")
        seen = set()
        count = 0
        for tid, tname, name, dur, start in main_slices:
            # Deduplicate similar successive slices for display clarity
            key = (name[:40], round(dur, -1))
            if key in seen:
                continue
            seen.add(key)
            print(f"    - {dur:>6.2f} ms : {name}")
            count += 1
            if count >= 15:
                break
    else:
        print(f" • [Main UI Thread ({pid})]: No se registraron slices individuales > 2ms.")

    if rt_slices:
        print(f"\n • [RenderThread] Top slices más pesados:")
        count = 0
        for tid, tname, name, dur, start in rt_slices[:5]:
            print(f"    - {dur:>6.2f} ms : {name}")
            count += 1

    if other_slices:
        print(f"\n • [Background Threads] Operaciones destacadas:")
        for tid, tname, name, dur, start in other_slices[:5]:
            print(f"    - {tname} [{dur:>6.2f} ms] : {name}")

    print("="*70 + "\n")

if __name__ == "__main__":
    run_transition_test()
