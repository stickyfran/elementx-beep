import subprocess
import time
import re
import sys

PACKAGE = "io.element.android.x.debug"
DURATION = 60

print(f"[*] Iniciando monitoreo de rendimiento durante {DURATION} segundos...")
# Reset gfxinfo y logcat
subprocess.run(["adb", "shell", "dumpsys", "gfxinfo", PACKAGE, "reset"], stdout=subprocess.DEVNULL)
subprocess.run(["adb", "logcat", "-c"], stdout=subprocess.DEVNULL)

start_time = time.time()
samples = []

while time.time() - start_time < DURATION:
    time.sleep(5)
    elapsed = int(time.time() - start_time)
    
    # Obtener gfxinfo parcial
    res = subprocess.run(["adb", "shell", "dumpsys", "gfxinfo", PACKAGE], capture_output=True, text=True)
    out = res.stdout
    
    total_m = re.search(r"Total frames rendered:\s+(\d+)", out)
    janky_m = re.search(r"Janky frames:\s+(\d+)", out)
    p90_m = re.search(r"90th percentile:\s+(\d+ms)", out)
    p95_m = re.search(r"95th percentile:\s+(\d+ms)", out)
    p99_m = re.search(r"99th percentile:\s+(\d+ms)", out)
    
    total = int(total_m.group(1)) if total_m else 0
    janky = int(janky_m.group(1)) if janky_m else 0
    p90 = p90_m.group(1) if p90_m else "N/A"
    p95 = p95_m.group(1) if p95_m else "N/A"
    p99 = p99_m.group(1) if p99_m else "N/A"
    
    print(f"[{elapsed:02d}s] Frames: {total} | Janky: {janky} ({janky*100/max(1, total):.1f}%) | p90: {p90} | p95: {p95} | p99: {p99}")
    samples.append((elapsed, total, janky, p90, p95, p99))

print("\n[*] Fin de los 60s. Obteniendo métricas finales y analizando logcat...")

# Capturar reporte final de gfxinfo
res_final = subprocess.run(["adb", "shell", "dumpsys", "gfxinfo", PACKAGE], capture_output=True, text=True)
final_out = res_final.stdout

# Capturar logs relevantes (Choreographer, GC, recompositions, slow operations)
res_logs = subprocess.run(["adb", "logcat", "-d"], capture_output=True, text=True)
logs = res_logs.stdout

skipped_frames = re.findall(r"Choreographer.*Skipped (\d+) frames!.*", logs)
total_skipped_frames = sum(int(x) for x in skipped_frames)

gc_pauses = [line for line in logs.splitlines() if "Explicit concurrent copying GC" in line or "Background concurrent copying GC" in line or "GC freed" in line]
slow_logs = [line for line in logs.splitlines() if any(k in line for k in ["Choreographer", "Slow", "jank", "Dropping", "Skipped"])]

print("\n" + "="*50)
print("             REPORTE DE RENDIMIENTO (60s)")
print("="*50)

# Extraer percentiles y totales finales
for line in final_out.splitlines():
    if any(k in line for k in ["Total frames rendered", "Janky frames", "50th percentile", "90th percentile", "95th percentile", "99th percentile"]):
        print(" • " + line.strip())

# Extraer histograma de frames lentos
hist_m = re.search(r"HISTOGRAM:\s+(.*)", final_out)
if hist_m:
    hist = hist_m.group(1)
    spikes = []
    for pair in hist.split():
        if "=" in pair:
            ms, count = pair.split("=")
            try:
                ms_val = int(ms.replace("ms", ""))
                cnt_val = int(count)
                if cnt_val > 0 and ms_val >= 24: # Más de 24ms (drop para 60/90/120Hz)
                    spikes.append(f"{ms}: {cnt_val} frames")
            except:
                pass
    if spikes:
        print("\n[Spikes detectados (>24ms)]:")
        for s in spikes:
            print(f"   - {s}")

print(f"\n[Eventos Choreographer]: {len(skipped_frames)} instancias detectadas, total {total_skipped_frames} frames dropped por el sistema")
if skipped_frames:
    print("   Detalle de frames saltados:", skipped_frames[:10])

print(f"\n[Eventos de GC detectados]: {len(gc_pauses)}")

print("\n" + "="*50)
