#!/data/data/com.termux/files/usr/bin/python3
import http.server
import json
import os
import re
import subprocess
import urllib.request
from urllib.error import URLError

PORT = 8088
HOME = "/data/data/com.termux/files/home"
MODELS_DIR = os.path.join(HOME, "models")
BIN = os.path.join(HOME, "llama.cpp/build/bin/llama-server")
LOG = os.path.join(HOME, "brain.log")
WEBUI = os.path.join(HOME, "webui")
LD_PATH = "/data/data/com.termux/files/usr/lib:" + os.path.join(HOME, "llama.cpp/build/bin")

STATE = {
    "model": "brain_prev.gguf",
    "reasoning_budget": 0,
}

def read_file(path, default=""):
    try:
        with open(path, "r") as f:
            return f.read().strip()
    except Exception:
        return default

def get_llama_cmdline():
    try:
        out = subprocess.check_output(["pgrep", "-af", "llama-server"], text=True).strip()
        return out
    except Exception:
        return ""

def get_llama_status():
    cmd = get_llama_cmdline()
    if not cmd:
        return "stopped", STATE["model"], STATE["reasoning_budget"]
    m_mod = re.search(r"-m\s+\S+/([^/\s]+\.gguf)", cmd)
    if m_mod:
        STATE["model"] = m_mod.group(1)
    m_rb = re.search(r"--reasoning-budget\s+(\d+)", cmd)
    if m_rb:
        STATE["reasoning_budget"] = int(m_rb.group(1))
    try:
        req = urllib.request.urlopen("http://127.0.0.1:8080/health", timeout=1.5)
        data = json.loads(req.read().decode("utf-8"))
        st = "online" if data.get("status") == "ok" else "loading"
        return st, STATE["model"], STATE["reasoning_budget"]
    except Exception:
        return "loading", STATE["model"], STATE["reasoning_budget"]

def get_models():
    items = []
    if not os.path.isdir(MODELS_DIR):
        return items
    for name in sorted(os.listdir(MODELS_DIR)):
        if not name.endswith(".gguf") or name in ("adapter.gguf", "brain.gguf"):
            continue
        p = os.path.join(MODELS_DIR, name)
        try:
            sz = os.path.getsize(p)
            items.append({"name": name, "size_gb": round(sz / (1024**3), 2)})
        except Exception:
            pass
    return items

def get_memory():
    res = {"ram_total": 0, "ram_used": 0, "ram_free": 0, "swap_total": 0, "swap_used": 0, "swap_free": 0}
    try:
        out = subprocess.check_output(["free", "-m"], text=True)
        for line in out.splitlines():
            parts = line.split()
            if parts and parts[0].startswith("Mem:"):
                res["ram_total"] = int(parts[1])
                res["ram_used"] = int(parts[2])
                res["ram_free"] = int(parts[3])
            elif parts and parts[0].startswith("Swap:"):
                res["swap_total"] = int(parts[1])
                res["swap_used"] = int(parts[2])
                res["swap_free"] = int(parts[3])
    except Exception:
        pass
    return res

def get_tok_s():
    try:
        out = subprocess.check_output(["tail", "-n", "80", LOG], text=True, errors="ignore")
        matches = re.findall(r"(\d+\.\d+)\s+tokens per second", out)
        if matches:
            return float(matches[-1])
        matches2 = re.findall(r"(\d+\.\d+)\s*tok/s", out)
        if matches2:
            return float(matches2[-1])
    except Exception:
        pass
    return None

def start_llama(model_name, budget):
    model_path = os.path.join(MODELS_DIR, os.path.basename(model_name))
    if not os.path.exists(model_path):
        return False, f"Model not found: {model_path}"
    STATE["model"] = os.path.basename(model_name)
    STATE["reasoning_budget"] = int(budget)
    subprocess.run(["pkill", "-9", "llama-server"], stderr=subprocess.DEVNULL)
    env = os.environ.copy()
    env["LD_LIBRARY_PATH"] = LD_PATH
    cmd = [
        BIN, "-m", model_path,
        "--host", "0.0.0.0", "--port", "8080",
        "-c", "4096", "-t", "4", "-tb", "4", "-b", "256", "-ub", "128",
        "-ctk", "q8_0", "-ctv", "q8_0", "-fa", "on", "--jinja",
        "--reasoning-budget", str(STATE["reasoning_budget"]),
        "--path", WEBUI,
        "--log-file", LOG,
    ]
    proc = subprocess.Popen(cmd, env=env, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, start_new_session=True)
    pid = proc.pid
    subprocess.run(["taskset", "-ap", "f0", str(pid)], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    try:
        with open(f"/proc/{pid}/oom_score_adj", "w") as f:
            f.write("-1000")
    except Exception:
        pass
    return True, f"Started PID={pid}"

class Handler(http.server.BaseHTTPRequestHandler):
    def log_message(self, fmt, *args):
        pass

    def _cors(self):
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Content-Type")

    def _json(self, code, obj):
        body = json.dumps(obj).encode("utf-8")
        self.send_response(code)
        self._cors()
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_OPTIONS(self):
        self.send_response(204)
        self._cors()
        self.end_headers()

    def do_GET(self):
        if self.path == "/api/status":
            st, mod, rb = get_llama_status()
            cap = int(read_file("/sys/class/power_supply/battery/capacity", "0") or 0)
            btemp = int(read_file("/sys/class/power_supply/battery/temp", "0") or 0) / 10.0
            susp = int(read_file("/sys/class/power_supply/battery/input_suspend", "0") or 0)
            soct = int(read_file("/sys/class/thermal/thermal_zone0/temp", "0") or 0) / 1000.0
            self._json(200, {
                "llama_status": st,
                "active_model": mod,
                "reasoning_budget": rb,
                "models": get_models(),
                "battery": {"capacity": cap, "temp": round(btemp, 1), "input_suspend": susp},
                "soc_temp": round(soct, 1),
                "memory": get_memory(),
                "tok_s": get_tok_s(),
            })
        elif self.path in ("/", "/index.html"):
            idx = os.path.join(WEBUI, "index.html")
            if os.path.exists(idx):
                with open(idx, "rb") as f:
                    data = f.read()
                self.send_response(200)
                self._cors()
                self.send_header("Content-Type", "text/html; charset=utf-8")
                self.send_header("Content-Length", str(len(data)))
                self.end_headers()
                self.wfile.write(data)
            else:
                self._json(404, {"error": "index.html not found"})
        else:
            self._json(404, {"error": "not found"})

    def do_POST(self):
        ln = int(self.headers.get("Content-Length", "0") or 0)
        raw = self.rfile.read(ln) if ln > 0 else b"{}"
        try:
            body = json.loads(raw.decode("utf-8"))
        except Exception:
            body = {}

        if self.path == "/api/bypass":
            val = "1" if int(body.get("enabled", 0)) else "0"
            try:
                with open("/sys/class/power_supply/battery/input_suspend", "w") as f:
                    f.write(val)
                self._json(200, {"ok": True, "input_suspend": int(val)})
            except Exception as e:
                self._json(500, {"ok": False, "error": str(e)})
        elif self.path in ("/api/llama/restart", "/api/llama/start"):
            mod = body.get("model") or STATE["model"]
            rb = body.get("reasoning_budget")
            if rb is None:
                rb = STATE["reasoning_budget"]
            ok, msg = start_llama(mod, rb)
            self._json(200 if ok else 400, {"ok": ok, "message": msg, "model": mod, "reasoning_budget": int(rb)})
        elif self.path == "/api/llama/stop":
            subprocess.run(["pkill", "-9", "llama-server"], stderr=subprocess.DEVNULL)
            self._json(200, {"ok": True, "message": "Stopped"})
        else:
            self._json(404, {"error": "not found"})

if __name__ == "__main__":
    http.server.ThreadingHTTPServer(("0.0.0.0", PORT), Handler).serve_forever()
