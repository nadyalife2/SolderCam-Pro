# Project Guidelines: Triad-Omni Edge AI Cluster (Xiaomi Mi 10T, OnePlus Nord N10 5G, Redmi Note 4)

## Domain Scope
- **Heterogeneous AI Cluster (Triad-Omni v4.7):**
  - **NODE-1 (Main Brain):** Xiaomi Mi 10T 5G (`apollo`, Snapdragon 865, 8GB LPDDR5) — `Qwen3.5-9B-MTP` + `Gemma 4 E4B` @ `:8080`.
  - **NODE-2 (Reflex & Embeddings):** OnePlus Nord N10 5G (`billie`, Snapdragon 690, 6GB LPDDR4X) — `LFM2.5-8B-A1B` @ `:8081` + `BGE-M3` @ `:8082` + TWRP + Battery Guard 24/7.
  - **NODE-3 (Master Hub & Telemetry Gateway):** Xiaomi Redmi Note 4 (`mido`, Snapdragon 625) @ `:8000`.
- **Android App Development:** `com.soldercam.pro` (Camera2 API, NTC thermistor & battery telemetry, Kotlin, Jetpack Compose).
- **Hardware & Firmware Engineering:** A/B partitioning, Magisk kernel patching, PMIC charging controls (`sysfs`), thermal guards.

## Mandatory Execution Rules
1. **Mandatory ADB Screenshots:** On every operational step/test/flash, save real device screenshot: `adb exec-out screencap -p > screenshots/<name>.png`.
2. **Strict Author Voice (`USER_VOICE_STYLE_GUIDE.md`):** All articles, reports, and responses MUST be in Practico voice: **female past tense** («прошила», «собрала», «раскопала», «протестировала»), punchy, zero fluff, maximum engineering precision.
3. **Graphify Knowledge Base Sync & Query Rules:** Keep `graphify` updated (`graphify update .`). Never read `graphify-out/GRAPH_REPORT.md` whole — query it via `graphify query "<question>"`, `explain`, or `path`.

## Explicit Restrictions
- Strictly prohibited: `science` skills (AlphaFold, PubMed, ChEMBL, etc.), `google-cloud-developer`, and non-technical skills (`palmistry-chirology`).
- All domain-specific specialized skills are isolated in `subagent_packs` and delegated to their respective orchestrators (`mobile-edge-orchestrator`, `dev-cloud-orchestrator`, `re-orchestrator`).
