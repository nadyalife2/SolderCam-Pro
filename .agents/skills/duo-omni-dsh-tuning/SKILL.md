
## Mi 10T (`apollo`, SD865) Thermal, CPU & Quantization Rules
- **Quantization for KleidiAI on SD865:** SD865 has `dotprod` but no `i8mm`. Prefer `Q4_K_M` / `Q4_0` (`brain_prev.gguf`: `7.05–7.92 tok/s` prefill, `2.60–2.75 tok/s` decode) over `IQ4_XS` (`Ornith-1.5-9B`: `2.63 tok/s` prefill, throttles to `1.39 tok/s` decode).
- **Thermal & Battery Bypass (`45.0 °C` limit):** At `45.0 °C` battery temp, `thermal-engine` throttles Prime/Gold cores. Use `start_brain_mi10t_v3.sh`:
  - `input_suspend=1` when `capacity >= 55%`
  - `taskset -ap f0 $PID` (pin to `CPU4–7`: 3 Gold + 1 Prime)
  - `echo -1000 > /proc/$PID/oom_score_adj` and `sysctl -w vm.swappiness=10`
  - `--reasoning-budget 0` (or `max_tokens >= 1024`) so thinking does not consume the entire `512`-token budget with empty `content`.
- **`bailingmoe3_loop`:** Upstream `llama.cpp` supports `bailingmoe3`, not `bailingmoe3_loop` (`WebBrain-LingLoop-8B-A1.3B` requires a custom fork/patch).

## Redmi Note 4 (`nikel`, Android 6/7) ADB/Termux Rule
- `adb shell run-as com.termux` and `su -c` reset `LD_LIBRARY_PATH` under `/system/bin/sh` (`libandroid-support.so not found` / `git: not found`). Run `pkg install` and `llama.cpp` builds directly inside the Termux app session on the device.

## Triad-Omni Full Hub UI (Mi 10T `:8088` + `:8080`)
- **Controller (`scripts/triad_hub_ctrl.py`):** Lightweight root Python HTTP server on `:8088` (`/api/status`, model switching, `input_suspend` battery bypass toggle, `llama-server` start/stop/restart, RAM/Swap/SoC/battery telemetry).
- **WebUI (`scripts/webui_index.html`):** Deployed to `/data/data/com.termux/files/home/webui/index.html` and served by `llama-server --path /data/data/com.termux/files/home/webui` inside `TriadOmni_Cluster_Hub.apk` (`ai.melvin.app`).
- **4 Tabs:** **Чат** (`:8080/v1/chat/completions`), **Картриджи** (switch active `.gguf`), **Питание** (`capacity`, `temp`, `soc_temp`, `input_suspend`), **Система** (`RAM/Swap`, `tok/s`, restart/stop).

## ThermalPowerGuard, Graceful Stop & Prompt Cache
- **`scripts/triad_hub_ctrl.py`:** Use `stop_llama()` (`pkill -TERM`, wait up to 3s, fallback `-9`). Background `ThermalPowerGuard` polls every 5s: `input_suspend=1` at `capacity >= 60%` or `temp >= 38.0°C`, `0` at `<=45%` and `<=35.0°C`, plus stepped `scaling_max_freq` on `policy4`/`policy7` from `scaling_available_frequencies`.
- **`omni_fast_router_v4_9.py`:** Keep `_SYSTEM_PROMPT_STATIC` byte-identical at the start of prompts; append dynamic RAG, web snippets, and grounding into `user_body` for `--cache-reuse 256 --cache-ram 512`. Log `[KV-CACHE] cache_n=<val>` from `timings.cache_n`.
