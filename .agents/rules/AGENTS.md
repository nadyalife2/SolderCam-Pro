# Проектные правила: Triad-Omni Edge AI Cluster

## 1. Специализация и топология
- **Triad-Omni v4.7 AI Cluster:**
  - **NODE-1 (Главный мозг):** Xiaomi Mi 10T 5G (`apollo`, SD865) — `Qwen3.5-9B-MTP` + `Gemma 4 E4B` @ `:8080`.
  - **NODE-2 (Рефлексы и векторная база):** OnePlus Nord N10 5G (`billie`, SD690) — `LFM2.5-8B-A1B` @ `:8081` + `BGE-M3` @ `:8082`.
  - **NODE-3 (Шлюз телеметрии):** Xiaomi Redmi Note 4 (`mido`, SD625) @ `:8000`.
- **Приложение & Железо:** `com.soldercam.pro` (Camera2 API, NTC-телеметрия), Magisk, TWRP, sysfs `charging_enabled` / `input_suspend`.

## 2. Обязательные железные правила
1. **ADB Скриншоты:** На каждом операционном шаге фиксировать экран: `adb exec-out screencap -p > screenshots/<name>.png`.
2. **Авторский голос Practico (`USER_VOICE_STYLE_GUIDE.md`):** Только **женский род прошедшего времени** («прошила», «собрала», «раскопала», «протестировала»), живой темп, инженерный разбор граблей, 0% воды.
3. **Навигация по коду и знаниям (`graphify`):** Обновлять граф знаний (`graphify update .`). Запрещено читать `GRAPH_REPORT.md` целиком — опрашивать через `graphify query`, `explain` или `path`.

## 3. Запреты и правила делегирования
- **Запрещенные темы:** плагин `science` (химия, биология), `google-cloud-developer`, `palmistry-chirology`.
- **Маршрутизация задач:** Основной агент держит минимальный контекст (`gsd-execution-protocol`, `karpathy-code-principles`, `graphify`). Профильные скиллы изолированы внутри `subagent_packs` и вызываются через соответствующих сабагентов-оркестраторов.
