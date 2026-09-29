#!/usr/bin/env python3
"""
ADB Debug Agent Helper for elementx-beep.
Fast headless helper for Antigravity & developer:
- tail_logs(tag, n): dump filtered logs instant
- snapshot(): fast compact UI state + hierarchy text
- tap_view(text/id): click by text without coordinates guess
- metrics(): CPU, mem, dropped frames
"""

import subprocess
import sys
import json
import xml.etree.ElementTree as ET
import os

APP_ID = "io.element.android.x.debug"

def adb_cmd(args):
    return subprocess.run(["adb"] + args, capture_output=True, text=True)

def get_pid():
    r = adb_cmd(["shell", "pidof", APP_ID])
    return r.stdout.strip()

def tail_logs(filter_str=None, lines=50):
    pid = get_pid()
    if not pid:
        print("[ERROR] App not running")
        return
    # Use -d for instant dump of buffer
    cmd = ["logcat", "-d", "-v", "time", "--pid", pid]
    r = adb_cmd(cmd)
    out_lines = r.stdout.splitlines()
    if filter_str:
        out_lines = [l for l in out_lines if filter_str.lower() in l.lower()]
    print("\n".join(out_lines[-lines:]))

def dump_ui():
    """Dumps the current screen hierarchy as text (nodes, texts, bounds)."""
    adb_cmd(["shell", "uiautomator", "dump", "/data/local/tmp/uidump.xml"])
    r = adb_cmd(["shell", "cat", "/data/local/tmp/uidump.xml"])
    xml_str = r.stdout
    if not xml_str or "<hierarchy" not in xml_str:
        print("[ERROR] Failed to dump UI")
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

def tap_text(target_text):
    elements = dump_ui()
    for el in elements:
        if target_text.lower() in el["text"].lower() or target_text.lower() in el["desc"].lower():
            # parse bounds [x1,y1][x2,y2]
            b = el["bounds"].replace("][", ",").replace("[", "").replace("]", "").split(",")
            if len(b) == 4:
                cx = (int(b[0]) + int(b[2])) // 2
                cy = (int(b[1]) + int(b[3])) // 2
                print(f"[TAP] '{el['text'] or el['desc']}' at ({cx}, {cy})")
                adb_cmd(["shell", "input", "tap", str(cx), str(cy)])
                return True
    print(f"[NOT FOUND] Element with text '{target_text}'")
    return False

def show_screen_summary():
    elements = dump_ui()
    print("=== CURRENT VISIBLE UI ===")
    for el in elements:
        label = el['text'] or f"[{el['desc']}]"
        print(f" • {label} (bounds: {el['bounds']})")

def perf_metrics():
    pid = get_pid()
    if not pid:
        print("App offline")
        return
    print("=== PERFORMANCE METRICS ===")
    # Memory
    mem = adb_cmd(["shell", "dumpsys", "meminfo", APP_ID])
    for line in mem.stdout.splitlines():
        if "TOTAL PSS:" in line or "Native Heap" in line or "Dalvik Heap" in line:
            print(line.strip())
    # Gfxinfo (frametime / jank)
    gfx = adb_cmd(["shell", "dumpsys", "gfxinfo", APP_ID, "framestats"])
    janky = 0
    total = 0
    for line in gfx.stdout.splitlines():
        if "Janky frames:" in line or "Total frames rendered:" in line or "90th percentile:" in line or "95th percentile:" in line:
            print(line.strip())

if __name__ == "__main__":
    if len(sys.argv) < 2:
        print("Usage: adb_agent.py [logs <filter> <n> | ui | tap <text> | perf | pid]")
        sys.exit(0)
    cmd = sys.argv[1]
    if cmd == "logs":
        f = sys.argv[2] if len(sys.argv) > 2 else None
        n = int(sys.argv[3]) if len(sys.argv) > 3 else 50
        tail_logs(f, n)
    elif cmd == "ui":
        show_screen_summary()
    elif cmd == "tap":
        tap_text(sys.argv[2])
    elif cmd == "perf":
        perf_metrics()
    elif cmd == "pid":
        print("PID:", get_pid())
