# Выжимаем максимум из камеры Tecno Pova 5 без root: своя Camera2 + OpenGL ES 3.1 вместо GCam

Когда на **Tecno Pova 5** (`TECNO_LH7n`, MediaTek Helio G99, Mali-G57 MC2) ставишь GCam, чуда не происходит. Картинка либо почти не отличается от стока, либо приложение валится. Я подключила телефон по ADB, сняла реальные лимиты через `dumpsys media.camera` и собрала собственную камеру **PovaCam** (`com.povacam.pro`) на Kotlin + Camera2 + OpenGL ES 3.1 — полностью без root-прав.

---

## 1. Почему GCam на Tecno Pova 5 не взлетает

Первый же дамп `dumpsys media.camera` показал корень проблемы:
* `supportedHardwareLevel`: **`FULL`** + `PER_FRAME_CONTROL`.
* `availableCapabilities`: `[BACKWARD_COMPATIBLE, MANUAL_SENSOR, MANUAL_POST_PROCESSING, READ_SENSOR_SETTINGS, BURST_CAPTURE]`.
* **`RAW_SENSOR` (DNG) в списке нет.**

Без `RAW_SENSOR` GCam на Helio G99 не может запустить настоящий HDR+ в Bayer-домене и работает как обычная YUV-камера. Зато у нас открыты `NOISE_REDUCTION_MODE_OFF (0)`, `EDGE_MODE_OFF (0)` и `TONEMAP_MODE_CONTRAST_CURVE (0)`. Это значит, что мы можем забирать чистый `YUV_420_888` (`4096×3072`) без стоковой «акварели» и перешарпа, а сведение и цвет делать сами.

![Подключение Tecno Pova 5 по ADB](file:///d:/для%20one%20plus%20nord%20n10/screenshots/tecno_pova5_connected.png)

---

## 2. Архитектура PovaCam: фото, видео 40 Мбит/с и GPU-шейдеры

Вместо тяжёлых фреймворков я собрала минималистичный нативный проект:
* **Фото (`BURST_CAPTURE`):** пачка из 3 кадров `YUV_420_888` с брэкетингом `EV-1.5 / EV0 / EV+1` (в `PRO`-режиме — вариация `SENSOR_EXPOSURE_TIME`), принудительным `NOISE_REDUCTION_MODE_OFF` и `EDGE_MODE_OFF`.
* **Цветовые профили на GPU (`CameraGlRenderer.kt`):** OpenGL ES 3.1 рендерит превью в реальном времени с filmic tone curve и профилями `LEICA_CLASSIC`, `HASSELBLAD_NATURAL`, `LEICA_MONOCHROM`, `CINE_TEAL_ORANGE`, `KODAK_PORTRA`, `VIVID`.
* **Видео:** `MediaRecorder` в `1920×1080` с битрейтом **40 Мбит/с** (3-секундный ролик весит 15.86 МБ) и живым таймером `● REC 00:00`.

![Запуск PovaCam на Tecno Pova 5](file:///d:/для%20one%20plus%20nord%20n10/screenshots/povacam_launch.png)

---

## 3. Грабли, которые мы поймали на реальном железе

1. **Краш на старте (`AppCompatActivity`):** системная тема в `AndroidManifest.xml` роняла `MainActivity` — заменила на `Theme.AppCompat.NoActionBar`.
2. **`OutOfMemoryError` при сведении 12.5 МП:** `FloatArray(w * h)` для 3 кадров `4096×3072` упирался в 512 МБ потолок кучи даже с `largeHeap="true"`. Переписала `BurstProcessor.kt` на построчные буферы (~64 КБ вместо 200 МБ).
3. **Чёрный экран после возврата из галереи:** при `glView.onPause()` OpenGL-контекст уничтожался, а `onResume()` пытался открыть камеру в мёртвый `SurfaceTexture`. Обнулила `previewSurfaceTexture` в `onPause()` и перенесла открытие камеры строго в `onSurfaceReady()`.
4. **Растянутая фронталка (`Camera 1`):** буфер `1920×1080` натягивался на экран `1080×2232` без учёта aspect ratio. Добавила `uScale` с `center-crop` в вершинный шейдер.

| До фикса фронталки | После фикса `uScale` |
| :---: | :---: |
| ![Фронталка до фикса](file:///d:/для%20one%20plus%20nord%20n10/screenshots/qa_front_before.png) | ![Фронталка после фикса](file:///d:/для%20one%20plus%20nord%20n10/screenshots/qa_front_after.png) |

---

## 4. Ускорение постобработки и финальный интерфейс

Постобработка 3×12.5 МП сначала занимала больше 3 секунд из-за однопоточного цикла, `exp()` на каждом пикселе и `Bitmap.createBitmap(Matrix rotate)`. Я заменила `exp()` на предвычисленную таблицу `WEIGHT_LUT = FloatArray(256)`, распараллелила строки по ядрам Helio G99 на `Dispatchers.Default`, убрала софтварный `Matrix`-поворот и вынесла запись в `MediaStore` на `Dispatchers.IO`.

Второстепенные настройки (`12МП`, `🌙 Ночь`, `⊞ Сетка`, `АВТО/ПРО`, `🎯 Контур`, `⏱ Таймер`, `🦓 Зебра`, `🏷 Рамка`) убрала в выдвижную шторку `☰ РЕЖИМЫ`, оставив экран чистым.

![Шторка режимов PovaCam](file:///d:/для%20one%20plus%20nord%20n10/screenshots/qa_ui_drawer.png)
