#!/usr/bin/python3
"""Tells the desk panel which Claude Code sessions are open: name, project and state, nothing else."""
import hmac, http.server, json, os, pathlib, time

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


class Handler(http.server.BaseHTTPRequestHandler):
    timeout = 10

    def do_GET(self):
        ok = self.path == "/sessions" and hmac.compare_digest(self.headers.get("X-Token", ""), TOKEN)
        body = json.dumps(sessions(), ensure_ascii=False).encode() if ok else b""
        self.send_response(200 if ok else 404)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *args):
        pass


if __name__ == "__main__":
    http.server.ThreadingHTTPServer(("0.0.0.0", 8737), Handler).serve_forever()
