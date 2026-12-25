#!/usr/bin/python3
"""Tells the desk panel which Claude Code sessions are open (name, project, state) how charged the Mac and its headphones are, and when it was last touched."""
import ctypes, hmac, http.server, json, os, pathlib, re, subprocess, threading, time

HERE = pathlib.Path(__file__).resolve().parent
TOKEN = (HERE / "token").read_text().strip()
SESSIONS = pathlib.Path.home() / ".claude" / "sessions"


def alive(pid):
    try:
        os.kill(pid, 0)
        return True
    except ProcessLookupError:
        return False
    except PermissionError:
        return True


def sessions():
    out = []
    for f in SESSIONS.glob("*.json"):
        try:
            d = json.loads(f.read_text())
            if d.get("kind") != "interactive" or not alive(int(d["pid"])):
                continue
            since = d.get("statusUpdatedAt") or d.get("updatedAt") or 0
            if d.get("status") == "busy":
                since = d.get("promptedAt") or since
            elif time.time() * 1000 - since > 6 * 3600e3:
                continue
            out.append({"id": d["sessionId"][:8], "name": d.get("name") or "Session", "project": os.path.basename(d.get("cwd", "")),
                        "busy": d.get("status") == "busy", "since": since})
        except (ValueError, KeyError, OSError):
            continue
    return sorted(out, key=lambda s: (not s["busy"], -s["since"]))[:6]


def pauses():
    """Items for the hourly minute, added by pauses.py."""
    try:
        return json.loads((HERE / "pauses.json").read_text())
    except (OSError, ValueError):
        return []


SCREEN = ctypes.CDLL("/System/Library/Frameworks/CoreGraphics.framework/CoreGraphics")


def idle():
    """Seconds since somebody touched this Mac. The system's count stands still while the Mac sleeps, and a sleeping Mac
    wakes for a few seconds many times a night with its screen dark: that is not somebody using it."""
    if SCREEN.CGDisplayIsAsleep(SCREEN.CGMainDisplayID()):
        return 86400
    found = re.search(r'"HIDIdleTime" = (\d+)', run("/usr/sbin/ioreg", "-c", "IOHIDSystem", "-d", "4"))
    return int(found[1]) // 1_000_000_000 if found else 86400


def keep(name, body):
    """Never replaces a day with a poorer one: a phone that was reset starts its day anew."""
    def worth(data):
        try:
            text = data.decode()
            return len(text) - text.count(".") if name.startswith("diary") else sum(json.loads(text)["parts"])
        except (ValueError, KeyError, TypeError):
            return -1
    folder = HERE / "stats"
    folder.mkdir(exist_ok=True)
    target, new = folder / name, worth(body)
    if new < 0:
        return 400
    if target.exists() and worth(target.read_bytes()) > new:
        return 409
    tmp = folder / (name + ".tmp")
    tmp.write_bytes(body)
    tmp.replace(target)
    return 200


levels = []
last_seen = {}


def run(*command):
    return subprocess.run(command, capture_output=True, text=True, timeout=30).stdout


def read_levels():
    """The Mac itself, then Bluetooth devices. macOS keeps the last known level of ones that are away: those count for a day."""
    out = []
    mac = re.search(r"(\d+)%; ([^;]+)", run("/usr/bin/pmset", "-g", "batt"))
    if mac:
        out.append({"name": "MacBook", "level": int(mac[1]), "charging": mac[2] in ("charging", "charged", "finishing charge"), "now": True})
    for bus in json.loads(run("/usr/sbin/system_profiler", "SPBluetoothDataType", "-json"))["SPBluetoothDataType"]:
        for key in ("device_connected", "device_not_connected"):
            for device in bus.get(key, []):
                for name, d in device.items():
                    part = {k[19:].lower(): int(v.rstrip("%")) for k, v in d.items() if k.startswith("device_batteryLevel")}
                    if not part:
                        continue
                    now = key == "device_connected"
                    if now or last_seen.get(name, (None,))[0] != part:
                        last_seen[name] = (part, time.time())
                    if time.time() - last_seen[name][1] > 86400:
                        continue
                    ears = [part[k] for k in ("left", "right", "main") if k in part] or list(part.values())
                    out.append({"name": name, "level": min(ears), "case": part.get("case"), "charging": False, "now": now})
    return out


def watch_levels():
    global levels
    while True:
        try:
            levels = read_levels()
        except (OSError, ValueError, KeyError, subprocess.SubprocessError):
            pass
        time.sleep(60)


class Handler(http.server.BaseHTTPRequestHandler):
    timeout = 10

    def do_GET(self):
        known = {"/sessions": sessions, "/devices": lambda: levels, "/pauses": pauses, "/active": lambda: [idle()]}
        ok = self.path in known and hmac.compare_digest(self.headers.get("X-Token", "").encode("utf-8", "replace"), TOKEN.encode())
        body = json.dumps(known[self.path](), ensure_ascii=False).encode() if ok else b""
        self.send_response(200 if ok else 404)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_PUT(self):
        """A day of statistics from the phone, kept here in case the phone is lost."""
        token = hmac.compare_digest(self.headers.get("X-Token", "").encode("utf-8", "replace"), TOKEN.encode())
        name = re.fullmatch(r"/stats/((diary|heat)-\d{4}-\d\d-\d\d\.(txt|json))", self.path)
        size = int(self.headers.get("Content-Length") or 0) if (self.headers.get("Content-Length") or "0").isdigit() else 0
        code = 404
        if token and name and 0 < size <= 300_000:
            code = keep(name[1], self.rfile.read(size))
        else:
            self.close_connection = True
        self.send_response(code)
        self.send_header("Content-Length", "0")
        self.end_headers()

    def log_message(self, *args):
        pass


if __name__ == "__main__":
    threading.Thread(target=watch_levels, daemon=True).start()
    http.server.ThreadingHTTPServer(("0.0.0.0", 8737), Handler).serve_forever()
