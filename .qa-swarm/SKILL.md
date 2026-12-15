---
name: android-qa-swarm
description: "Оркестратор мульти-агентного тестирования Android APK: параллельный запуск 3 изолированных QA-тестировщиков (UI/UX + awesome-rea, Performance/Memory + karpathy-code-principles, CI/Regression + reverse-engineer-anything) + арбитраж Оркестратора-Судьи."
---

# `/android-qa-swarm` — Мульти-агентный QA-оркестратор для Android APK

Протокол полного прогона, аудита и починки Android-приложений (APK) без подключения внешних непрофильных скилов. Каждый агент работает строго в своей среде и со своими профильными скилами.

## Состав роя (3 тестировщика + 1 Оркестратор-Судья)

1. **`qa-android-perf` (Performance, Memory & Minimalist Code Auditor)**
   - **Среда и скилы:** `karpathy-code-principles`, `rea-analysis-optimization`, `android-cli`.
   - **Зона ответственности:** поиск утечек памяти (`dumpsys meminfo`), OOM-рисков, незакрытых `Image`/`Surface`/`Bitmap`, переписывание тяжёлых циклов в ультраминималистичный, быстрый код без лишних абстракций.

2. **`qa-android-ci` (CI, Build, Regression & APK Reverse Engineer)**
   - **Среда и скилы:** `reverse-engineer-anything`, `rea-ci-tests-audit`, `gsd-execution-protocol`, `android-cli`.
   - **Зона ответственности:** проверка сборки (`assembleDebug`), регрессионный прогон всех режимов, анализ APK/HAL/`.so` и точечный фикс найденных багов.

3. **`qa-android-ui` (UI/UX, Lifecycle & RE Knowledge Tester)**
   - **Среда и скилы:** `awesome-rea`, `android-cli`, `mobile-android-design`, `compose-multiplatform-patterns`, `ui-design-system`.
   - **Зона ответственности:** прогон всех экранов, кнопок, шторок, переключения камер, возврата из системных активностей (`onPause`/`onResume`) через `adb` + `uiautomator` + `screencap` с опорой на базу кейсов `awesome-rea`.

4. **`qa-android-judge` (QA-Orchestrator & Judge)**
   - **Роль:** принимает отчёты всех трёх тестировщиков, сверяет факты (`logcat`, `screenshots/`, код), отсеивает неподтверждённые заявления и выносит вердикт: насколько качественно отработал каждый агент и чей подход/фикс лучше.

## Порядок запуска
1. Запусти параллельно `qa-android-ui`, `qa-android-perf` и `qa-android-ci` через `invoke_subagent`.
2. Передай все 3 отчёта в `qa-android-judge` для финального арбитража и выбора лучшего решения.
3. После фиксов обнови граф знаний: `graphify update .`.
