#!/usr/bin/env python3
"""
ADB Debug Dashboard for elementx-beep
Runs a local web server with WebSocket support for:
  - Real-time logcat streaming with filters
  - Screenshot on demand (auto-refreshing)
  - Remote tap/swipe/key events
  - ADB shell command console
  - Performance metrics
"""

import subprocess
import threading
import time
import base64
import json
import os
import re
import shlex
from io import BytesIO
from flask import Flask, render_template_string, jsonify, request, send_file
from flask_socketio import SocketIO, emit

app = Flask(__name__)
app.config['SECRET_KEY'] = 'beeper-debug-2025'
socketio = SocketIO(app, cors_allowed_origins="*", async_mode='threading')

# ──────────────────────────────────────────────────────────────
# State
# ──────────────────────────────────────────────────────────────
DEVICE_ID = None
logcat_proc = None
logcat_thread = None
logcat_running = False
log_buffer = []  # circular buffer of last 2000 lines
LOG_BUFFER_SIZE = 2000

BEEPER_FILTERS = [
    "BeeperBridge", "BeeperMerge", "BeeperSync", "BeeperLabel",
    "MergedContact", "MergedChannel", "refreshRoomData",
    "DefaultBeeperBridgeService", "DefaultBeeperMergeRepository",
    "RoomListDataSource", "RoomListPresenter", "TimelinePresenter",
    "FormattedJsonHttpLogger",
]


def adb(*args):
    cmd = ["adb"] + (["  -s", DEVICE_ID] if DEVICE_ID else []) + list(args)
    # flatten -s properly
    if DEVICE_ID:
        cmd = ["adb", "-s", DEVICE_ID] + list(args)
    else:
        cmd = ["adb"] + list(args)
    return subprocess.run(cmd, capture_output=True, text=True, timeout=10)


def adb_output(*args):
    return adb(*args).stdout.strip()


def get_device():
    """Get first connected device or return None."""
    r = subprocess.run(["adb", "devices"], capture_output=True, text=True)
    lines = r.stdout.strip().split("\n")[1:]
    for line in lines:
        parts = line.split("\t")
        if len(parts) >= 2 and parts[1].strip() == "device":
            return parts[0].strip()
    return None


# ──────────────────────────────────────────────────────────────
# Logcat streaming
# ──────────────────────────────────────────────────────────────

def colorize_line(line):
    """Assign color category based on log content."""
    line_lower = line.lower()
    if any(tag.lower() in line_lower for tag in ["beeperbridge", "beepermerge", "beepersync", "beeperlabel"]):
        return "beeper"
    if "error" in line_lower or " e " in line[:4]:
        return "error"
    if "warn" in line_lower or " w " in line[:4]:
        return "warn"
    if "refreshroomdata" in line_lower or "mergedchannel" in line_lower:
        return "merge"
    if "formattedJsonhttp" in line or "FormattedJson" in line:
        return "http"
    return "default"


def start_logcat(filter_tag=None):
    global logcat_proc, logcat_thread, logcat_running

    if logcat_running:
        stop_logcat()

    logcat_running = True

    def reader():
        global logcat_proc, logcat_running, log_buffer
        try:
            cmd = ["adb"]
            if DEVICE_ID:
                cmd += ["-s", DEVICE_ID]
            cmd += ["logcat", "-v", "time", "--pid", adb_output("shell", "pidof", "io.element.android.x.debug")]

            logcat_proc = subprocess.Popen(
                cmd,
                stdout=subprocess.PIPE,
                stderr=subprocess.STDOUT,
                text=True,
                bufsize=1,
            )

            for raw_line in logcat_proc.stdout:
                if not logcat_running:
                    break
                line = raw_line.rstrip()
                if not line:
                    continue

                entry = {
                    "text": line,
                    "color": colorize_line(line),
                    "ts": time.time(),
                }

                log_buffer.append(entry)
                if len(log_buffer) > LOG_BUFFER_SIZE:
                    log_buffer.pop(0)

                socketio.emit("log_line", entry)

        except Exception as e:
            socketio.emit("log_line", {"text": f"[DASHBOARD] logcat error: {e}", "color": "error", "ts": time.time()})
        finally:
            logcat_running = False

    logcat_thread = threading.Thread(target=reader, daemon=True)
    logcat_thread.start()


def stop_logcat():
    global logcat_proc, logcat_running
    logcat_running = False
    if logcat_proc:
        try:
            logcat_proc.terminate()
        except Exception:
            pass
        logcat_proc = None


# ──────────────────────────────────────────────────────────────
# Screenshot
# ──────────────────────────────────────────────────────────────

def take_screenshot():
    """Returns base64-encoded PNG screenshot."""
    try:
        proc = subprocess.run(
            ["adb"] + (["-s", DEVICE_ID] if DEVICE_ID else []) + ["shell", "screencap", "-p"],
            capture_output=True,
            timeout=8,
        )
        if proc.returncode == 0 and proc.stdout:
            return base64.b64encode(proc.stdout).decode("utf-8")
    except Exception as e:
        print(f"Screenshot error: {e}")
    return None


# ──────────────────────────────────────────────────────────────
# Flask routes
# ──────────────────────────────────────────────────────────────

HTML = r"""<!DOCTYPE html>
<html lang="es">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>🐛 Beeper Debug Dashboard</title>
<script src="https://cdn.socket.io/4.7.5/socket.io.min.js"></script>
<style>
* { box-sizing: border-box; margin: 0; padding: 0; }
body { background: #0d1117; color: #c9d1d9; font-family: 'JetBrains Mono', 'Fira Code', monospace; font-size: 13px; }
header { background: #161b22; border-bottom: 1px solid #30363d; padding: 10px 16px; display: flex; align-items: center; gap: 12px; }
header h1 { font-size: 16px; color: #58a6ff; }
.badge { padding: 2px 8px; border-radius: 99px; font-size: 11px; font-weight: bold; }
.badge.ok { background: #1a7f37; color: #fff; }
.badge.err { background: #b91c1c; color: #fff; }

.layout { display: grid; grid-template-columns: 1fr 380px; height: calc(100vh - 48px); overflow: hidden; }

/* LOG PANEL */
.log-panel { display: flex; flex-direction: column; border-right: 1px solid #30363d; }
.toolbar { background: #161b22; padding: 8px 10px; display: flex; gap: 6px; flex-wrap: wrap; border-bottom: 1px solid #30363d; }
.toolbar input { flex: 1; min-width: 160px; background: #0d1117; border: 1px solid #30363d; color: #c9d1d9; padding: 4px 8px; border-radius: 6px; outline: none; }
.toolbar input:focus { border-color: #58a6ff; }
button { background: #21262d; border: 1px solid #30363d; color: #c9d1d9; padding: 4px 10px; border-radius: 6px; cursor: pointer; font-size: 12px; }
button:hover { background: #30363d; }
button.active { background: #1f6feb; border-color: #58a6ff; color: #fff; }
button.danger { border-color: #f85149; color: #f85149; }
button.danger:hover { background: #2c0b0e; }

#log { flex: 1; overflow-y: auto; padding: 6px 10px; font-size: 12px; line-height: 1.6; }
#log .line { padding: 1px 0; white-space: pre-wrap; word-break: break-all; }
.line.beeper { color: #79c0ff; }
.line.error { color: #f85149; }
.line.warn { color: #e3b341; }
.line.merge { color: #3fb950; }
.line.http { color: #a371f7; }
.line.default { color: #8b949e; }
.line .hl { background: rgba(255,220,0,0.25); border-radius: 2px; }

/* RIGHT PANEL */
.right-panel { display: flex; flex-direction: column; overflow: hidden; }

/* SCREEN section */
.screen-section { background: #161b22; border-bottom: 1px solid #30363d; padding: 8px; }
.screen-section h3 { font-size: 11px; color: #8b949e; margin-bottom: 6px; letter-spacing: 1px; text-transform: uppercase; }
.screen-wrap { position: relative; cursor: crosshair; border: 1px solid #30363d; border-radius: 6px; overflow: hidden; display: flex; justify-content: center; }
#screen-img { width: 100%; display: block; max-height: 280px; object-fit: contain; }
.screen-controls { display: flex; gap: 4px; margin-top: 6px; flex-wrap: wrap; }

/* CONTROLS section */
.controls-section { background: #0d1117; padding: 8px; border-bottom: 1px solid #30363d; flex-shrink: 0; }
.controls-section h3 { font-size: 11px; color: #8b949e; margin-bottom: 6px; letter-spacing: 1px; text-transform: uppercase; }
.dpad { display: grid; grid-template-columns: 1fr 1fr 1fr; gap: 2px; width: 100px; margin: 0 auto 8px; }
.dpad button { padding: 6px; font-size: 14px; }
.dpad .center { background: #21262d; }
.key-row { display: flex; gap: 4px; flex-wrap: wrap; }

/* CONSOLE section */
.console-section { flex: 1; display: flex; flex-direction: column; padding: 8px; overflow: hidden; }
.console-section h3 { font-size: 11px; color: #8b949e; margin-bottom: 6px; letter-spacing: 1px; text-transform: uppercase; }
#console-out { flex: 1; overflow-y: auto; background: #0d1117; border: 1px solid #30363d; border-radius: 6px; padding: 6px; font-size: 11px; color: #8b949e; margin-bottom: 6px; }
#console-out .cmd { color: #58a6ff; }
#console-out .res { color: #3fb950; }
#console-out .err { color: #f85149; }
.console-input { display: flex; gap: 4px; }
.console-input input { flex: 1; background: #0d1117; border: 1px solid #30363d; color: #c9d1d9; padding: 4px 8px; border-radius: 6px; outline: none; font-family: monospace; font-size: 12px; }
.console-input input:focus { border-color: #58a6ff; }

/* Quick filter chips */
.chips { display: flex; gap: 4px; flex-wrap: wrap; margin-bottom: 4px; }
.chip { background: #21262d; border: 1px solid #30363d; color: #8b949e; padding: 2px 8px; border-radius: 99px; cursor: pointer; font-size: 11px; }
.chip.on { background: #1f3a5f; border-color: #58a6ff; color: #79c0ff; }

/* Scroll to bottom indicator */
.scroll-lock { position: absolute; bottom: 8px; right: 14px; }
.scroll-lock button { font-size: 11px; opacity: 0.7; }
</style>
</head>
<body>
<header>
  <h1>🐛 Beeper Debug Dashboard</h1>
  <span id="device-badge" class="badge err">No device</span>
  <span id="app-badge" class="badge err">App offline</span>
  <span id="log-count" style="color:#8b949e;font-size:11px;margin-left:auto;">0 lines</span>
</header>

<div class="layout">
  <!-- LOG PANEL -->
  <div class="log-panel">
    <div class="toolbar">
      <input type="text" id="filter-input" placeholder="Filter logs… (regex ok)" oninput="applyFilter()">
      <button id="scroll-btn" class="active" onclick="toggleScroll()">⬇ Auto-scroll</button>
      <button onclick="clearLogs()" class="danger">🗑 Clear</button>
      <button onclick="startLogcat()" class="active" id="logcat-btn">▶ Logcat</button>
      <button onclick="stopLogcat()">⏹ Stop</button>
    </div>
    <div class="chips" style="padding:6px 10px 0;">
      <span class="chip on" data-filter="BeeperBridge" onclick="toggleChip(this)">BeeperBridge</span>
      <span class="chip on" data-filter="BeeperMerge" onclick="toggleChip(this)">BeeperMerge</span>
      <span class="chip" data-filter="refreshRoomData" onclick="toggleChip(this)">refreshRoom</span>
      <span class="chip" data-filter="FormattedJson" onclick="toggleChip(this)">HTTP</span>
      <span class="chip" data-filter="TimelinePresenter" onclick="toggleChip(this)">Timeline</span>
      <span class="chip" data-filter="RoomListDataSource" onclick="toggleChip(this)">RoomList</span>
      <span class="chip" data-filter=" E " onclick="toggleChip(this)">Errors only</span>
    </div>
    <div id="log" style="position:relative;">
      <div class="scroll-lock"><button onclick="toggleScroll()">📌</button></div>
    </div>
  </div>

  <!-- RIGHT PANEL -->
  <div class="right-panel">
    <div class="screen-section">
      <h3>📱 Device Screen</h3>
      <div class="screen-wrap" id="screen-wrap">
        <img id="screen-img" src="/screenshot" alt="screen">
      </div>
      <div class="screen-controls">
        <button onclick="refreshScreen()">🔄 Snap</button>
        <button id="auto-snap-btn" onclick="toggleAutoSnap()">⏱ Auto (off)</button>
        <button onclick="tapBack()">◀ Back</button>
        <button onclick="tapHome()">⌂ Home</button>
      </div>
    </div>

    <div class="controls-section">
      <h3>🕹 Remote Control</h3>
      <div class="dpad">
        <button></button>
        <button onclick="sendKey(19)">▲</button>
        <button></button>
        <button onclick="sendKey(21)">◀</button>
        <button class="center" onclick="sendKey(23)">⏎</button>
        <button onclick="sendKey(22)">▶</button>
        <button></button>
        <button onclick="sendKey(20)">▼</button>
        <button></button>
      </div>
      <div class="key-row">
        <button onclick="sendShell('adb shell am force-stop io.element.android.x.debug')">💀 Kill App</button>
        <button onclick="launchApp()">🚀 Launch</button>
        <button onclick="clearLogcat()">🧹 Clear logcat</button>
      </div>
    </div>

    <div class="console-section">
      <h3>💻 ADB Console</h3>
      <div id="console-out"></div>
      <div class="console-input">
        <input type="text" id="cmd-input" placeholder="shell command or adb …" 
               onkeydown="if(event.key==='Enter') sendCmd()">
        <button onclick="sendCmd()">▶</button>
      </div>
    </div>
  </div>
</div>

<script>
const socket = io();
let autoScroll = true;
let autoSnap = false;
let autoSnapTimer = null;
let logLines = [];
let filterText = "";
let activeChips = new Set(["BeeperBridge", "BeeperMerge"]);

// ── Socket events ──
socket.on('connect', () => {
  console.log('Connected to dashboard');
  socket.emit('get_status');
});

socket.on('status', data => {
  document.getElementById('device-badge').textContent = data.device || 'No device';
  document.getElementById('device-badge').className = 'badge ' + (data.device ? 'ok' : 'err');
  document.getElementById('app-badge').textContent = data.app_running ? 'App running' : 'App offline';
  document.getElementById('app-badge').className = 'badge ' + (data.app_running ? 'ok' : 'err');
});

socket.on('log_line', entry => {
  logLines.push(entry);
  if (logLines.length > 3000) logLines.shift();
  document.getElementById('log-count').textContent = logLines.length + ' lines';
  if (shouldShow(entry)) appendLine(entry);
});

socket.on('cmd_result', data => {
  const out = document.getElementById('console-out');
  const d = document.createElement('div');
  d.className = data.ok ? 'res' : 'err';
  d.textContent = data.output || (data.ok ? '(ok)' : '(error)');
  out.appendChild(d);
  out.scrollTop = out.scrollHeight;
});

// ── Log display ──
function shouldShow(entry) {
  const text = entry.text;
  // chip filter: show if any active chip matches
  if (activeChips.size > 0) {
    const chipMatch = [...activeChips].some(chip => text.includes(chip));
    if (!chipMatch) return false;
  }
  if (filterText) {
    try {
      const re = new RegExp(filterText, 'i');
      if (!re.test(text)) return false;
    } catch(e) {
      if (!text.toLowerCase().includes(filterText.toLowerCase())) return false;
    }
  }
  return true;
}

function appendLine(entry) {
  const logEl = document.getElementById('log');
  const div = document.createElement('div');
  div.className = 'line ' + (entry.color || 'default');
  
  let text = entry.text;
  if (filterText) {
    try {
      const re = new RegExp('(' + filterText + ')', 'gi');
      text = text.replace(re, '<span class="hl">$1</span>');
      div.innerHTML = text;
    } catch(e) {
      div.textContent = text;
    }
  } else {
    div.textContent = text;
  }
  
  // Insert before scroll-lock button
  const lock = logEl.querySelector('.scroll-lock');
  logEl.insertBefore(div, lock);
  
  if (autoScroll) logEl.scrollTop = logEl.scrollHeight;
}

function applyFilter() {
  filterText = document.getElementById('filter-input').value;
  redrawLog();
}

function redrawLog() {
  const logEl = document.getElementById('log');
  const lock = logEl.querySelector('.scroll-lock');
  // Remove all lines
  logEl.querySelectorAll('.line').forEach(el => el.remove());
  logLines.filter(shouldShow).slice(-500).forEach(appendLine);
}

function clearLogs() {
  logLines = [];
  redrawLog();
  document.getElementById('log-count').textContent = '0 lines';
}

function toggleScroll() {
  autoScroll = !autoScroll;
  const btn = document.getElementById('scroll-btn');
  btn.className = 'active' + (autoScroll ? ' active' : '');
  btn.textContent = (autoScroll ? '⬇' : '⏸') + ' Auto-scroll';
}

function toggleChip(el) {
  const f = el.dataset.filter;
  if (activeChips.has(f)) {
    activeChips.delete(f);
    el.classList.remove('on');
  } else {
    activeChips.add(f);
    el.classList.add('on');
  }
  redrawLog();
}

// ── Logcat control ──
function startLogcat() {
  socket.emit('start_logcat');
}
function stopLogcat() {
  socket.emit('stop_logcat');
}
function clearLogcat() {
  socket.emit('run_cmd', {cmd: 'logcat -c'});
  logLines = [];
  redrawLog();
}

// ── Screenshot ──
function refreshScreen() {
  const img = document.getElementById('screen-img');
  img.src = '/screenshot?' + Date.now();
}

function toggleAutoSnap() {
  autoSnap = !autoSnap;
  const btn = document.getElementById('auto-snap-btn');
  btn.textContent = '⏱ Auto (' + (autoSnap ? 'on' : 'off') + ')';
  btn.className = autoSnap ? 'active' : '';
  if (autoSnap) {
    autoSnapTimer = setInterval(refreshScreen, 2000);
  } else {
    clearInterval(autoSnapTimer);
  }
}

// Click on screen to tap
document.addEventListener('DOMContentLoaded', () => {
  const wrap = document.getElementById('screen-wrap');
  wrap.addEventListener('click', (e) => {
    const img = document.getElementById('screen-img');
    const rect = img.getBoundingClientRect();
    const relX = (e.clientX - rect.left) / rect.width;
    const relY = (e.clientY - rect.top) / rect.height;
    // Device resolution is 1080x2340 approx for S24 Ultra
    const devW = 1080, devH = 2340;
    const tapX = Math.round(relX * devW);
    const tapY = Math.round(relY * devH);
    socket.emit('run_cmd', {cmd: `input tap ${tapX} ${tapY}`});
    setTimeout(refreshScreen, 600);
  });
});

// ── Keys & control ──
function sendKey(code) {
  socket.emit('run_cmd', {cmd: `input keyevent ${code}`});
  setTimeout(refreshScreen, 500);
}
function tapBack() { sendKey(4); }
function tapHome() { sendKey(3); }
function launchApp() {
  socket.emit('run_cmd', {cmd: 'am start -n io.element.android.x.debug/io.element.android.x.MainActivity'});
  setTimeout(refreshScreen, 1000);
}
function sendShell(cmd) {
  socket.emit('run_cmd', {cmd: cmd.replace('adb shell ', '')});
}

// ── Console ──
function sendCmd() {
  const inp = document.getElementById('cmd-input');
  let cmd = inp.value.trim();
  if (!cmd) return;
  inp.value = '';

  const out = document.getElementById('console-out');
  const d = document.createElement('div');
  d.className = 'cmd';
  d.textContent = '$ ' + cmd;
  out.appendChild(d);
  out.scrollTop = out.scrollHeight;

  // Strip 'adb shell' prefix if user typed it
  cmd = cmd.replace(/^adb\s+shell\s+/, '');
  socket.emit('run_cmd', {cmd});
}

// ── Init ──
window.addEventListener('load', () => {
  refreshScreen();
  startLogcat();
  setInterval(() => socket.emit('get_status'), 5000);
});
</script>
</body>
</html>
"""


@app.route("/")
def index():
    return HTML


@app.route("/screenshot")
def screenshot():
    data = take_screenshot()
    if data:
        img_bytes = base64.b64decode(data)
        return send_file(BytesIO(img_bytes), mimetype="image/png")
    return "", 404


@socketio.on("get_status")
def handle_status():
    device = get_device()
    pid = ""
    if device:
        pid = subprocess.run(
            ["adb", "-s", device, "shell", "pidof", "io.element.android.x.debug"],
            capture_output=True, text=True
        ).stdout.strip()
    emit("status", {"device": device, "app_running": bool(pid)})


@socketio.on("start_logcat")
def handle_start_logcat():
    global DEVICE_ID
    DEVICE_ID = get_device()
    start_logcat()


@socketio.on("stop_logcat")
def handle_stop_logcat():
    stop_logcat()


@socketio.on("run_cmd")
def handle_run_cmd(data):
    cmd = data.get("cmd", "").strip()
    if not cmd:
        return
    try:
        device = get_device()
        base = ["adb"] + (["-s", device] if device else []) + ["shell"]
        result = subprocess.run(
            base + shlex.split(cmd),
            capture_output=True, text=True, timeout=15
        )
        output = (result.stdout + result.stderr).strip()
        emit("cmd_result", {"ok": result.returncode == 0, "output": output or "(no output)"})
    except Exception as e:
        emit("cmd_result", {"ok": False, "output": str(e)})


# ──────────────────────────────────────────────────────────────
if __name__ == "__main__":
    import webbrowser
    port = 7777
    print(f"\n🐛 Beeper Debug Dashboard → http://localhost:{port}\n")
    webbrowser.open(f"http://localhost:{port}")
    socketio.run(app, host="0.0.0.0", port=port, debug=False, allow_unsafe_werkzeug=True)
