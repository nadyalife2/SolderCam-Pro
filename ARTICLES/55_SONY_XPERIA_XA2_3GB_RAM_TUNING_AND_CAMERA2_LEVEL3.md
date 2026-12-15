# Sony Xperia XA2 на Android 17: тюнинг 3 ГБ RAM, провал GCam и настройка `Camera2 LEVEL_3`

Сразу три популярных порта Google Camera (`BSG 8.1`, `BSG 9.2` и `SGCAM 8.5`) на Sony Xperia XA2 под Android 17 оказались нерабочими для реальной съёмки, зато нативный сенсор Sony **`IMX300` (23 МП)** в LineageOS 24.0 отдаёт максимальный аппаратный уровень **`Camera2 LEVEL_3`** с поддержкой `RAW` и многокадрового шумодава.

Ниже — разбор ошибок `mm-camera` из `logcat`, настройка **Open Camera** под качество не хуже стока и не-root оптимизация под 3 ГБ оперативки с проверкой сохранности после перезагрузки.

---

## Почему три порта GCam не сработали на `H4113` под Android 17

В ветке `lineage-24.0` платформа `nile-common` использует 32-битный Qualcomm HAL3 (`QCamera2`, `android.hardware.camera.provider-service_32.lineage`). Это даёт полный `Camera2` доступ без root, но ломает старые и новые моды GCam:

1. **BSG `MGC_8.1.101_A9_GV2b_snap` и BSG `MGC_9.2.113_A11_V29_snap`:** на Android 17 (SDK 37) падают сразу при старте (`FATAL EXCEPTION: 00UiWorker`, `NullPointerException`).
2. **Shamim `SGCAM_8.5.300.XX.10_STABLE_V24`:** видоискатель запускается и позволяет включать `AWB` ([sony_xperia_los24_gcam.png](../screenshots/sony_xperia_los24_gcam.png)), но при нажатии спуска затвора кадр на диск не сохраняется (`ls /sdcard/DCIM/Camera/` — пусто).

В `logcat` видна точная причина отказа на уровне драйвера:
```text
E mm-camera: <IFACE ><ERROR> 975: iface_axi_stream_request_frame: cannot find stream, session_id = 3, stream_id = 5
W CAM_A : PHOTO > abs Δ(result sensor timestamp) = 105,09 ms > 70,00 ms
```
То есть мод запрашивает дополнительный поток `stream_id = 5`, которого нет в конфигурации `QCamera2` для сенсора `imx300`.

---

## Рабочая связка: `Open Camera` + `Camera2 LEVEL_3`

Штатная камера **Aperture** в LineageOS 24.0 снимает стабильно (контрольный кадр `2.6` МБ), но в слабом свете даёт заметный цветовой шум ([sony_xperia_los24_aperture_before_gcam.png](../screenshots/sony_xperia_los24_aperture_before_gcam.png)).

Проверка `dumpsys media.camera` показала реальные возможности сенсора `imx300` (`5520×4160`):
- `supportedHardwareLevel = 3` (**`LEVEL_3`** — максимум стандарта Camera2 API);
- `availableCapabilities`: `RAW`, `MANUAL_SENSOR`, `MANUAL_POST_PROCESSING`, `YUV_REPROCESSING`.

Поэтому я удалила падающие моды GCam, поставила актуальную **Open Camera (`v96`)** и скомпилировала её в нативный `speed`. Контрольный снимок `IMG_20261208_002020.jpg` весом **6.7 МБ** сохранился мгновенно.

![Живой видоискатель и превью снятого кадра в Open Camera](../screenshots/sony_xperia_los24_opencamera.png)

*(Кстати, на этом же аппарате проверила вопрос про родную камеру от других Xperia вроде `Photography Pro`: без системного фреймворка Sony `com.sony.device` / `vendor.semc.*` и 64-битных блобов эти APK на чистый LineageOS не встают.)*

### Три настройки внутри Open Camera для качества выше стока
1. **Настройки → Использовать Camera2 API → Вкл** (открывает `LEVEL_3`, ручную выдержку/ISO и `DNG RAW`).
2. **Три точки вверху → Режим фото:** выбирайте **NR** (многокадровое шумоподавление для комнаты и ночи) или **HDR** (для яркого контрового света).
3. **Настройки → Настройки фото → Качество изображения:** поднимите с `90%` до **`98%–100%`**.

---

## Не-root оптимизация 3 ГБ RAM и проверка после ребута

В стоковом Android 9 на этой же Xperia XA2 пустая система держала занятыми 2,0 ГБ из 2,9 ГБ RAM. На LineageOS 24.0 ядро `4.19.325` само поднимает **zRAM на 1.5 ГБ (`1535` МБ)**, но при 3 ГБ физической памяти фоновые мастера Google и анимации всё равно нужно поджать:

```bash
# Ускорение интерфейса
adb shell settings put global window_animation_scale 0.5
adb shell settings put global transition_animation_scale 0.5
adb shell settings put global animator_duration_scale 0.5

# Заморозка кэшированных приложений
adb shell settings put global cached_apps_freezer enabled

# Отключение фонового балласта (в Android 17 pm uninstall системных пакетов без root закрыт)
adb shell pm disable-user --user 0 com.google.android.apps.wellbeing

# Точечная AOT-компиляция в нативный ARM64-код для ключевых приложений
adb shell cmd package compile -m speed -f com.android.systemui
adb shell cmd package compile -m speed -f org.lineageos.aperture
adb shell cmd package compile -m speed -f net.sourceforge.opencamera
adb shell cmd package compile -m speed -f com.android.vending
adb shell cmd package compile -m speed-profile -f -a
```

Для `setupwizard`, `feedback`, `partnersetup`, `apps.restore` и `gearhead` выставила `RUN_ANY_IN_BACKGROUND ignore` и `standby-bucket restricted` — это не трогает `com.google.android.gms` и не ломает push-уведомления.

![Финальный рабочий стол Android 17 после оптимизации](../screenshots/sony_xperia_los24_final_clean.png)

**Проверка после перезагрузки (`adb reboot`, `sys.boot_completed = 1`):**
- `window` / `transition` / `animator_duration_scale` = `0.5`;
- `cached_apps_freezer` = `enabled`;
- `com.google.android.apps.wellbeing` = `disabled`;
- `RUN_ANY_IN_BACKGROUND: ignore` и zRAM `1535` МБ поднялись автоматически;
- `logcat -b crash` пустой по системным сервисам, батарея `Good` (`4343 мВ`, `3351` мА·ч).

---

## Что проверить у себя после настройки
- Если на тесном 32 ГБ накопителе запустить `cmd package compile -m speed -a` на все приложения подряд, ART-кэш раздуется на несколько гигабайт — используйте `speed` только для часто используемых пакетов, а для остальных оставляйте `speed-profile`.
- Всегда проверяйте сторонние порты камер реальным снимком в `/sdcard/DCIM/`, а не только запуском видоискателя: ошибка `stream_id = 5` на `QCamera2` проявляется именно в момент спуска затвора.
