#!/data/data/com.termux/files/usr/bin/python3
import http.server
import json
import os
import re
import subprocess
import threading
import time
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

def stop_llama():
    subprocess.run(["pkill", "-TERM", "llama-server"], stderr=subprocess.DEVNULL)
    deadline = time.time() + 3.0
    while time.time() < deadline:
        if not get_llama_cmdline():
            return
        time.sleep(0.25)
    subprocess.run(["pkill", "-9", "llama-server"], stderr=subprocess.DEVNULL)


class ThermalPowerGuard:
    POLICY4_DIR = "/sys/devices/system/cpu/cpufreq/policy4"
    POLICY7_DIR = "/sys/devices/system/cpu/cpufreq/policy7"
    INPUT_SUSPEND_PATH = "/sys/class/power_supply/battery/input_suspend"

    def __init__(self):
        self.thermal_tier = 0
        self.gold_freqs = self._read_avail_freqs(self.POLICY4_DIR)
        self.prime_freqs = self._read_avail_freqs(self.POLICY7_DIR)
        self.gold_max_khz = self.gold_freqs[-1] if self.gold_freqs else None
        self.prime_max_khz = self.prime_freqs[-1] if self.prime_freqs else None

    @staticmethod
    def _read_avail_freqs(policy_dir):
        raw = read_file(os.path.join(policy_dir, "scaling_available_frequencies"), "")
        freqs = []
        for tok in raw.split():
            try:
                freqs.append(int(tok))
            except ValueError:
                pass
        return sorted(set(freqs))

    @staticmethod
    def _write_sysfs(path, val):
        try:
            with open(path, "w") as f:
                f.write(str(val))
            return True
        except Exception:
            return False

    @staticmethod
    def _pick_freq(freqs, ratio):
        if not freqs:
            return None
        idx = int(round((len(freqs) - 1) * ratio))
        idx = max(0, min(len(freqs) - 1, idx))
        return freqs[idx]

    def step(self):
        cap = int(read_file("/sys/class/power_supply/battery/capacity", "0") or 0)
        btemp = int(read_file("/sys/class/power_supply/battery/temp", "0") or 0) / 10.0
        soct = int(read_file("/sys/class/thermal/thermal_zone1/temp", "0") or 0) / 1000.0
        susp = int(read_file(self.INPUT_SUSPEND_PATH, "0") or 0)

        # Hysteresis for input_suspend
        if cap >= 60 or btemp >= 38.0:
            if susp != 1:
                self._write_sysfs(self.INPUT_SUSPEND_PATH, 1)
        elif cap <= 45 and btemp <= 35.0:
            if susp != 0:
                self._write_sysfs(self.INPUT_SUSPEND_PATH, 0)

        # Stepped scaling_max_freq on policy4/policy7 (SoC thermal + battery emergency cap)
        if btemp >= 48.0 or soct >= 85.0:
            tier, ratio = 3, 0.35
        elif soct >= 78.0:
            tier, ratio = 2, 0.55
        elif soct >= 70.0:
            tier, ratio = 1, 0.80
        else:
            tier, ratio = 0, 1.00

        self.thermal_tier = tier
        if not self.gold_freqs:
            self.gold_freqs = self._read_avail_freqs(self.POLICY4_DIR)
        if not self.prime_freqs:
            self.prime_freqs = self._read_avail_freqs(self.POLICY7_DIR)

        g_khz = self._pick_freq(self.gold_freqs, ratio)
        p_khz = self._pick_freq(self.prime_freqs, ratio)
        if g_khz is not None:
            self.gold_max_khz = g_khz
            self._write_sysfs(os.path.join(self.POLICY4_DIR, "scaling_max_freq"), g_khz)
        if p_khz is not None:
            self.prime_max_khz = p_khz
            self._write_sysfs(os.path.join(self.POLICY7_DIR, "scaling_max_freq"), p_khz)


GUARD = ThermalPowerGuard()


def _guard_loop():
    while True:
        try:
            GUARD.step()
        except Exception:
            pass
        time.sleep(5)


def start_llama(model_name, budget):
    model_path = os.path.join(MODELS_DIR, os.path.basename(model_name))
    if not os.path.exists(model_path):
        return False, f"Model not found: {model_path}"
    STATE["model"] = os.path.basename(model_name)
    STATE["reasoning_budget"] = int(budget)
    stop_llama()
    env = os.environ.copy()
    env["LD_LIBRARY_PATH"] = LD_PATH
    cmd = [
        BIN, "-m", model_path,
        "--host", "0.0.0.0", "--port", "8080",
        "-c", "4096", "-t", "4", "-tb", "4", "-b", "512", "-ub", "512",
        "-np", "1", "--cache-reuse", "256", "--cache-ram", "512",
        "-ctk", "q8_0", "-ctv", "q8_0", "-fa", "on", "--jinja",
        "--reasoning-budget", str(STATE["reasoning_budget"]),
        "--path", WEBUI,
        "--log-file", LOG,
    ]
    if os.path.getsize(model_path) <= 3.5 * (1024 ** 3):
        cmd.append("--no-mmap")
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
                "thermal_tier": GUARD.thermal_tier,
                "gold_max_khz": GUARD.gold_max_khz,
                "prime_max_khz": GUARD.prime_max_khz,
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
            stop_llama()
            self._json(200, {"ok": True, "message": "Stopped"})
        else:
            self._json(404, {"error": "not found"})

if __name__ == "__main__":
    threading.Thread(target=_guard_loop, daemon=True).start()
    http.server.ThreadingHTTPServer(("0.0.0.0", PORT), Handler).serve_forever()
