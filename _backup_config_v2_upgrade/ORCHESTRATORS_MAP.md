# Карта оркестраторов, скиллов, плагинов и MCP (Antigravity v2: «3 боевых + 2 в резерве»)

Оптимизированная архитектура: **основной агент** держит в памяти только **`graphify`** и **5 коротких карточек оркестраторов** из [subagent-orchestrators](file:///C:/Users/MSI/.gemini/config/plugins/subagent-orchestrators/plugin.json). Все тяжёлые плагины, скиллы и MCP изолированы в `C:\Users\MSI\.gemini\config\subagent_packs\` и не загружаются при старте.

---

## Правила маршрутизации для Main Agent
1. **Один шаг — один оркестратор:** не запускать параллельно два тяжёлых пака (например, `re-orchestrator` + `mobile-edge-orchestrator`), чтобы не ловить `429`/`503`.
2. **Разделение по задачам:**
   - Всё, что касается телефонов, ADB, `triad-omni`, локального `llama.cpp` и быстрой разборки APK → **`mobile-edge-orchestrator`**.
   - Весь код проекта, API, UI/дашборды, браузер и аудит кода через NVIDIA/Ollama → **`dev-cloud-orchestrator`**.
   - Глубокий реверс `.so`, прошивок, Frida, Ghidra → **`re-orchestrator`**.
3. **Защита от `503`:** при ошибке `503 UNAVAILABLE` или исчерпании квоты не перезапускать тяжёлый `re-orchestrator`, а переключаться на `dev-cloud-orchestrator` (через `nvidia-inference`) или локальные узлы `triad-omni`.

---

## Боевая тройка (на каждый день)

### 1. `mobile-edge-orchestrator` (Боевой №1 — Android и локальный ИИ)
- **Пак:** `C:\Users\MSI\.gemini\config\subagent_packs\mobile-edge-ai\`
- **MCP (`mcp_config.json`):** `u2mcp` (`uiautomator2-mcp-server`), `llm_mcp`
- **Плагины и скиллы:** `android-cli-plugin`, `triad-omni` (`melvin-edge-ai`, `budget-tablet-unmasking-tuning`, `gadget-camera-tuning`, `mobile-android-design`, `compose-multiplatform-patterns`), `android-edge-llm-optimizer`
- **Сабагент:** `apktool-agent` (быстрая разборка/патчинг/сборка APK)

### 2. `dev-cloud-orchestrator` (Боевой №2 — Код, API, UI и резервный ИИ)
- **Пак:** `C:\Users\MSI\.gemini\config\subagent_packs\dev-cloud\`
- **MCP (`mcp_config.json`):** `gemini-api-docs`, `nvidia-inference`, `find-skill`, `playwright`, `impeccable`
- **Облачные плагины:** `gemini-api`, `firebase`, `google-cloud-developer`, `google-developer-knowledge`, `gdrive`, `modern-web-guidance-plugin`
- **Скиллы UI и утилит:** `impeccable`, `annotated-illustration`, `artifacts-builder`, `tailwind-patterns`, `ui-design-system`, `nvidia-models`, `find-skill`

### 3. `re-orchestrator` (Боевой №3 — Облегчённый реверс)
- **Пак:** `C:\Users\MSI\.gemini\config\subagent_packs\reverse-engineering\`
- **MCP (`mcp_config.json`):** `rea` (базовый) + `ghidra` (включать только под нативные `.so`/бинарники, не под APK/JS)
- **Скиллы и агенты:** `re-agent` (единственный судья `re-swarm-judge`), `jadx`, `rizin`, `reverse-engineer-anything`, `awesome-rea`, `rea-analysis-optimization`, `rea-tool-design`, `xiaomi-token-extractor`

---

## Холодный резерв (вызываются только по профильному запросу)

### 4. `science-orchestrator` (Резерв №1 — Чистая наука)
- **Пак:** `C:\Users\MSI\.gemini\config\subagent_packs\science\`
- **MCP (`mcp_config.json`):** `structure_viewer_mcp`
- **Плагины:** `chemistry`, `genomics`, `structural-biology`, `scientific-literature`, `robotics`, `science-overview`

### 5. `growth-personal-orchestrator` (Резерв №2 — Тексты, SEO, маркетинг, личное)
- **Пак:** `C:\Users\MSI\.gemini\config\subagent_packs\growth-personal\`
- **MCP:** отсутствуют (чистые текстовые скиллы)
- **Скиллы:** `seo-geo-optimizer`, `schema-markup`, `programmatic-seo`, `copywriting`, `content-creator`, `content-marketer`, `marketing-ideas`, `onboarding-cro`, `product-growth-cro`, `product-manager`, `palmistry-chirology`
