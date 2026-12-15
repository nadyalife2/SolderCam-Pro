# Оркестратор ручного тестирования Android-приложений (4 агента + Судья)

Изолированный рой для полного прогона Android APK без единой «дырки». Находится в отдельной папке, чтобы не засорять общий контекст Antigravity.

## Состав роя

1. **`manual-adb-tester`** (ADB + `CursorTouch/Android-MCP` / `mobile-next/mobile-mcp`)
   - Прямое управление устройством по ADB (`input tap/swipe`, `keyevent`, `uiautomator dump`, `screencap`).
   - Проверка каждого экрана, кнопки, шторки, системных диалогов и реальных файлов на диске (`DCIM/`, `MediaStore`).

2. **`manual-maestro-tester`** (`mobile-dev-inc/Maestro`, YAML E2E)
   - Декларативные YAML-сценарии пользовательских путей (холодный старт, переключение режимов, съёмка, возврат из галереи, перезапуск).
   - Проверка стабильности и воспроизводимости сценариев без правки кода.

3. **`manual-appium-tester`** (`appium/appium` + `appium/appium-mcp`, WebDriver / UiAutomator2)
   - Глубокая инспекция иерархии View/Compose, проверка accessibility/bounds, сложных жестов (pinch-to-zoom, свайпы, долгое нажатие) и граничных состояний.

4. **`manual-perf-crash-auditor`** (`dumpsys meminfo` + `gfxinfo` + `logcat -b crash`)
   - Параллельный аудит памяти, FPS/джиттера, утечек `Surface`/`Image`/`Bitmap`, гонок потоков и любых тихих исключений во время прогона.

5. **`manual-qa-judge`** (Оркестратор-Судья)
   - Объединяет выводы всех 4 агентов, сверяет факты (`logcat`, скриншоты, файлы), отсеивает домыслы и предлагает **лучшую идею/решение** по итогам прогона.

## Протокол запуска
1. Запусти параллельно `manual-adb-tester`, `manual-maestro-tester`, `manual-appium-tester` и `manual-perf-crash-auditor` через `invoke_subagent`.
2. Передай все 4 отчёта в `manual-qa-judge` для финального арбитража и выбора лучшего решения.
