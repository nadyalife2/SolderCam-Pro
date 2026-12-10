---
name: duo-omni-dsh-tuning
description: >-
  Engineering runbook for Duo-Omni (Xiaomi Mi 10T SD865 + Redmi Note 4 Gateway :8000)
  and DeepSeek Harness (DSH :3080) integration: Arm KleidiAI llama.cpp builds, Q4_K quant
  rules, Termux ADB execution, and OpenAI tools/tool_calls + SSE heartbeat patterns.
---

# Duo-Omni & DSH Integration Runbook

## 1. `llama.cpp` Termux ARM64 Build & Arm KleidiAI Rules (Mi 10T)
- **Disable UI assets on Termux builds:** Always pass `-DLLAMA_BUILD_UI=OFF -DLLAMA_USE_PREBUILT_UI=OFF -DLLAMA_BUILD_TESTS=OFF` alongside `-DGGML_CPU_KLEIDIAI=ON -DGGML_NATIVE=ON -DGGML_OPENMP=OFF` (otherwise `ninja` fails at `ui-assets.cmake:196` due to missing `bundle[hash].js`).
- **Runtime flags (`start_brain_mi10t_v2.sh`):** Keep `GGML_OPENMP=0`, pin big cores `taskset -c 4,5,6,7`, and pass `--jinja` for native `tool_calls`.
- **Quantization rule for KleidiAI:** Arm KleidiAI only accelerates **`Q4_0`, `Q4_K` (`Q4_K_M`/`Q4_K_S`), `Q8_0`, and `Q6_K`**. Avoid `IQ4_XS` / `q5_K` with `--spec-type draft-mtp` on SD865 (lacks KleidiAI kernels and drops to `~0.78 tok/s`, whereas `TwIL-8B.Q4_K_M` reaches `~10.0 tok/s` prefill and `~3.5–3.8 tok/s` decode).
- **Verify with telemetry:** Always check actual `prompt eval` / `eval time` in `brain.log` and `/slots` after model or engine changes.

## 2. Running Termux Binaries via `adb shell su`
- Invoke `/data/data/com.termux/files/usr/bin/python3` (or `llama-server`) directly with `LD_LIBRARY_PATH=/data/data/com.termux/files/usr/lib` inside the same `sh` command.
- **Never** wrap with `/data/data/com.termux/files/usr/bin/env`, because `env` itself links `libandroid-support.so` and fails before `LD_LIBRARY_PATH` applies.

## 3. DSH (`@deepseek-ai/dsh`) ↔ Local Gateway (`:8000`) Integration
- **Auth requirement:** In `C:\Users\MSI\.dsh\profiles\web\cordis.patch.yml`, local keyless providers still require `apiKeyEnv` (defined in `~/.dsh/.env`) and `headers: Authorization: Bearer ...` to avoid `PI_AI_ERROR: No API key for provider`.
- **OpenAI `/v1/chat/completions` compatibility (`omni_fast_router_v4_9.py`):**
  - Extract text from `messages[].content` arrays (`[{"type":"text","text":...}]`) instead of calling `str(content)`.
  - Filter trailing DSH synthetic `user` messages (`Time sampled while preparing turn ...`, `<system-reminder>...`) and fast-path `"Generate the session title..."` in Tier-0.
  - Send SSE `: heartbeat\n\n` every 5s during slow edge prefill so DSH does not time out.
  - Support compact OpenAI `tools` (top 8 prioritized tools, arg names only, ~60 tokens) → `delta.tool_calls` + multi-turn `role: "tool"` history.
  - Bypass DSH system prompt injection when `has_fast_web=True` so the model uses live fetched web data instead of refusing internet access.
