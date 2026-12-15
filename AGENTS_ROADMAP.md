# Маршрутная карта агентов, субагентов и оркестраторов Antigravity

Структура разделена по папкам и уровням изоляции, чтобы основной агент не подхватывал лишние узкие инструкции в общий контекст.

---

## 1. Изолированный QA-рой для Android APK (`.qa-swarm/`)
Хранится вне `.agents/skills/`, чтобы Antigravity не индексировал внутренние правила тестировщиков в основной диалог.
* Конфигурация: [`.qa-swarm/SKILL.md`](file:///d:/для%20one%20plus%20nord%20n10/.qa-swarm/SKILL.md)

| Агент | Роль | Подключённые скилы | Для чего нужен |
| :--- | :--- | :--- | :--- |
| **`qa-android-judge`** | Оркестратор-Судья | — (арбитр) | Собирает отчёты 3 тестировщиков, сверяет факты с кодом/`logcat`/скриншотами и выносит вердикт, чей подход лучше |
| **`qa-android-perf`** | Аудитор памяти и скорости | `karpathy-code-principles`, `rea-analysis-optimization`, `android-cli` | Ищет утечки (`Image`, `Surface`, `Bitmap`, `HandlerThread`), OOM-риски, `dumpsys meminfo`, оптимизирует циклы под zero-allocation |
| **`qa-android-ci`** | Инженер сборки и реверса | `reverse-engineer-anything`, `rea-ci-tests-audit`, `gsd-execution-protocol`, `android-cli` | Проверяет `assembleDebug`, манифест, HAL3/`.so`/APK, `MediaStore`, гоняет регрессию режимов и фиксит баги |
| **`qa-android-ui`** | UI/UX и lifecycle-тестировщик | `awesome-rea`, `android-cli`, `mobile-android-design`, `compose-multiplatform-patterns`, `ui-design-system`, **Apple HIG (Apple Camera UX)** | Проверяет экран через `adb` + `uiautomator` + `screencap`, touch targets, шторки, `onPause`/`onResume`, делает дизайн-аудит по Apple Camera UX, опирается на кейсы `awesome-rea` |
| **`qa-android-manual`** | Агент ручного тестирования (тапы/свайпы) | `android-cli`, `awesome-rea` | Имитирует все реальные нажатия пользователя (`input tap/swipe`, `uiautomator`), прогоняет все профили, Фото/Видео/Пано и проверяет файлы в `DCIM/` |

---

## 1.5. Оркестратор ручного тестирования Android (`ручное тестирование андроид приложений/`)
Изолированный рой из 4 агентов и Судьи на базе ADB/MCP, Maestro, Appium и Perf-аудита:
* Описание и протокол: [`ручное тестирование андроид приложений/README.md`](file:///d:/для%20one%20plus%20nord%20n10/ручное%20тестирование%20андроид%20приложений/README.md)

| Агент | Роль | Методология / Стек | Для чего нужен |
| :--- | :--- | :--- | :--- |
| **`manual-qa-judge`** | Оркестратор-Судья | — (арбитр) | Объединяет выводы всех 4 тестировщиков, сверяет факты и предлагает лучшее решение |
| **`manual-adb-tester`** | Ручной тестер по ADB | `CursorTouch/Android-MCP`, `mobile-next/mobile-mcp` | Прокликивает экраны через `uiautomator`, `input tap/swipe`, `screencap`, проверяет файлы |
| **`manual-maestro-tester`** | E2E-тестировщик | `mobile-dev-inc/Maestro` | Гоняет сквозные пользовательские сценарии, переходы и таймауты |
| **`manual-appium-tester`** | UI/Жест-инспектор | `appium/appium`, `appium-mcp` (UiAutomator2) | Проверяет дерево элементов, bounds, pinch-to-zoom, быстрые двойные нажатия |
| **`manual-perf-crash-auditor`** | Аудитор памяти и крашей | `dumpsys meminfo`, `gfxinfo`, `logcat -b crash` | Замеряет память, FPS, ищет утечки и гонки во время ручного прогона |

---

## 2. Реверс-инжиниринг рой (`C:\Users\MSI\.gemini\config\plugins\re-agent\`)
Глобальный плагинный рой для параллельного разбора APK, IPA, `.so`, Mach-O и системных ограничений ОС.
* Скилл-оркестратор: `re_swarm_judge` (`C:\Users\MSI\.gemini\config\plugins\re-agent\skills\re_swarm_judge\SKILL.md`)

| Агент | Роль | Для чего нужен |
| :--- | :--- | :--- |
| **`re-swarm-judge`** | Оркестратор `/re_swarm_judge` | Запускает параллельный залп 4 изолированных экспертов и передаёт их отчёты Судье |
| **`re-coordinator`** | Ведущий архитектор и Судья | Декомпозирует задачу, сверяет факты 4 экспертов, отсеивает галлюцинации, собирает итоговый отчёт |
| **`re-android`** | Эксперт Android | Байткод DEX/Smali, `AndroidManifest.xml`, Camera2/HAL, обфускация R8/ProGuard, JNI-мосты |
| **`re-binary`** | Эксперт железа и натива | ARM64/ARM32, декомпиляция `.so` (Ghidra/Rizin), крипто-константы, Frida-хуки |
| **`re-os-kernel`** | Эксперт ядра и ОС | Linux kernel, Bionic libc, Binder IPC, SELinux, Apple XNU, iOS Sandbox |
| **`re-ios`** | Эксперт Apple iOS | Структура IPA, Mach-O, Swift/Obj-C метаданные, референсы вычислительной фотографии |
| **`re-agent`** | Автономный RE-агент | Полный цикл реверса Android/iOS с ADB-скриншотами и отчётом в стиле Practico |

---

## 3. Встроенные системные субагенты Antigravity
Доступны глобально в любой сессии без привязки к конкретной папке:

| Агент | Роль | Для чего нужен |
| :--- | :--- | :--- |
| **`research`** | Read-only исследователь | Поиск по кодовой базе, чтение файлов и документации без загрязнения основного контекста |
| **`browser`** | Браузерный агент | Работа с живыми веб-страницами, клики, формы, скриншоты UI |
| **`image-generator`** | Генератор изображений | Создание и редактирование картинок по брифу |
| **`firestore-rules-author`** | Специалист Firestore Rules | Обязательный субагент для написания/правки `firestore.rules` |
| **`self`** | Клон текущего агента | Запуск подзадачи в отдельном контексте с теми же инструментами |

---

## 4. Профильные скилы проекта (`.agents/skills/`)
Разбиты по направлениям внутри рабочего пространства `d:\для one plus nord n10\.agents\skills\`:

* **Android, Камера и UI:** `gadget-camera-tuning`, `mobile-android-design`, `compose-multiplatform-patterns`, `ui-design-system`, `tailwind-patterns`, `artifacts-builder`
* **Железо, Edge AI и Минимализм:** `melvin-edge-ai`, `budget-tablet-unmasking-tuning`, `karpathy-code-principles`, `gsd-execution-protocol`
* **Реверс-инжиниринг (REA):** `awesome-rea`, `rea-analysis-optimization`, `rea-ci-tests-audit`, `rea-tool-design`, `rea-changelog-update`
* **Граф знаний:** `graphify` (индекс кода и архитектуры в `graphify-out/`)
* **Контент, SEO и Продукт:** `content-creator`, `copywriting`, `content-marketer`, `seo-geo-optimizer`, `schema-markup`, `programmatic-seo`, `product-manager`, `product-growth-cro`, `onboarding-cro`, `marketing-ideas`
