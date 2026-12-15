# Sony Xperia XA2 (H4113): бэкап 17 разделов, грабли `xboot` и прошивка на Android 17

Перевести шестилетнюю Sony Xperia XA2 (`H4113`, `pioneer`) со стокового Android 9 на актуальный **Android 17 (LineageOS 24.0)** с сохранением модема, IMEI и калибровок датчиков можно без риска окирпичить аппарат, если знать два жёстких ограничения загрузчика Sony: дамп закрытых разделов возможен только после разблокировки, а `fastboot boot` из оперативной памяти на этой платформе не работает.

Ниже — разбор того, что я проверила на реальном аппарате (`CQ3000BELF`), где прячутся ловушки Windows-драйверов и A/B-разметки, и как снять валидный бинарный дамп 17 разделов до записи новой системы.

---

## Стартовая диагностика и мотивация

На стол легла **Sony Xperia XA2 (`H4113`, Dual SIM)** на финальной стоковой сборке `50.2.A.3.77` (Android 9, SDK 28, патч безопасности `2020-08-01`, ядро `4.4.153-perf+`, Snapdragon 630, 3 ГБ RAM, 32 ГБ eMMC, разметка A/B, активный слот `_a`).

![Стартовый экран Sony Xperia XA2 H4113](../screenshots/sony_xperia_initial.png)

Стоковая система 2020 года на 3 ГБ оперативки уже задыхалась: в меню «Для разработчиков» она отъедала **2,0 ГБ из 2,9 ГБ RAM в простое**, а `free -m` в ADB показывал всего 92 МБ свободной памяти. Любое тяжёлое приложение сразу вышибало фоновые процессы.

---

## Почему нельзя снять дамп `TA` и EFS до разблокировки

При заблокированном загрузчике (`ro.boot.flash.locked=1`) и патче `2020-08-01` слить разделы через ADB невозможно:
- `uid=2000(shell)` и SELinux в `Enforcing` закрывают даже чтение `/proc/partitions`;
- известные temp-root эксплойты закрыты до августа 2020 года;
- публичных подписанных Sony firehose-программаторов для Qualcomm EDL (`SDM630`) нет.

**Видите ловушку?** При официальной разблокировке `fastboot oem unlock` стираются `userdata` и DRM-ключи в разделе `TA` (Widevine падает с L1 до L3, но сама камера на XA2 продолжает работать). Зато критические разделы **`modemst1`, `modemst2`, `fsg`, `fsc`, `persist`, `LTALabel`** загрузчик не трогает — их нужно вытянуть сразу после разблокировки до прошивки ROM.

До старта я слила `/sdcard` (15.1 МБ) в локальную папку и проверила статус разблокировки в сервисном меню `*#*#7378423#*#*` → `Service info` → `Configuration`: **`Bootloader unlock allowed: Yes`**.

![Проверка Bootloader unlock allowed: Yes](../screenshots/sony_xperia_h4113_bootloader_unlock_allowed.png)

---

## Разблокировка загрузчика и первые грабли на Windows

1. На портале [Sony Open Devices](https://opendevices.sony.net/aosp-on-xperia-open-devices/get-started/unlock-bootloader) по первому IMEI получила 16-значный код разблокировки.
   ![Портал разблокировки Sony Open Devices](../screenshots/sony_open_devices_unlock_portal.png)
2. Включила в «Для разработчиков» тумблер **«Заводская разблокировка» (OEM unlocking)**.
   ![Включённая заводская разблокировка на H4113](../screenshots/sony_xperia_oem_unlock_on.png)
3. После `adb reboot bootloader` телефон перешёл в режим синего светодиода, но `fastboot` намертво повис на `< waiting for any device >`.

Проверка через `Get-PnpDevice` показала причину: `USB\VID_0FCE&PID_0DDE\CQ3000BELF` висел в статусе `Error`. Стандартный Google USB Driver не знает Sony Fastboot PID `0DDE`. Привязала в Диспетчере устройств драйвер **`Android Bootloader Interface`** вручную — `fastboot devices` сразу увидел аппарат.

Команда `fastboot oem unlock 0x<KEY>` отработала за `1.358s` с `OKAY`, а после `fastboot reboot bootloader` флаг обновился: `unlocked: yes`, `current-slot: a`.

---

## Грабли с `fastboot boot` и полный дамп 17 разделов

Попытка загрузить TWRP 3.7.0 или `boot.img` в оперативную память через `fastboot boot` провалилась: загрузчик `xboot` на `H4113` игнорирует временную загрузку в RAM и сбрасывает аппарат обратно в `fastboot`.

Поэтому я пошла по официальной схеме:
1. Прошила **Lineage Recovery 24.0** напрямую в `boot_a` (`fastboot flash boot boot.img`). Стоковый `boot_b` при этом остался нетронутым.
2. Отключила кабель и вошла в рекавери зажатием **Громкость Вниз + Питание**.
3. Включила `Advanced → Enable ADB` — в Lineage Recovery поднялся полноценный `uid=0(root)`.

До любых манипуляций с системными разделами я сняла через `dd` в `/tmp` и вытянула на ПК **17 критических разделов** со 100% сверкой **SHA-256**:
- **Уникальные заводские:** `TA` (2 МБ), `persist` (32 МБ, проверена сигнатура ext4 `0xEF53`), `fsc` (1 КБ), `modemst1` / `modemst2` / `fsg` (по 2 МБ), `LTALabel` (16 МБ), `xflkeystore` / `xflkeystorebak` (по 64 КБ), `devinfo` (4 КБ).
- **Системные и загрузочные:** `boot_b` (64 МБ, проверен заголовок `ANDROID!`), `abl_a/b`, `xbl_a/b`, `modem_a`, `oem_a`.

*(В самом Lineage Recovery утилиты `screencap` нет — визуальную фиксацию продолжила сразу после первого старта системы.)*

---

## Прошивка LineageOS 24.0 (Android 17) и MindTheGapps 17.0.0

На устройстве с A/B-разметкой и тесным разделом `/system` (2.7 ГБ) порядок прошивки строгий:
1. Залила через `adb sideload` **`copy-partitions-20261011-signed.zip`** (`Total xfer: 1.00x`), чтобы синхронизировать слоты `_a` и `_b`.
2. Сделала `Factory Reset → Format data / factory reset` для снятия шифрования Android 9.
3. Прошила **`lineage-24.0-20261203-nightly-pioneer-signed.zip`** (`Total xfer: 1.00x`). На запрос рекавери перезагрузилась в recovery для переключения на свежий слот `_b`.
4. Допрошила минимальный **`MindTheGapps-17.0.0-arm64-20261127_104311.zip`** (`Total xfer: 1.00x`). Полноразмерные GApps в 2.7 ГБ не влезут, а этот пакет оставил **209 МБ** запаса в `/system`.

После перезагрузки получила чистый **Android 17 (SDK 37)** на портированном ядре **Linux 4.19.325** с патчем безопасности `2026-11-01` и zRAM на 1.5 ГБ.

![Версия Android 17 и LineageOS 24.0 на H4113](../screenshots/sony_xperia_los24_version.png)

---

## Практический чеклист перед прошивкой `H4113`
- Перед стартом убедитесь, что в `*#*#7378423#*#*` стоит `Bootloader unlock allowed: Yes`, а на Windows привязан `Android Bootloader Interface` к `VID_0FCE&PID_0DDE`.
- Не пропускайте `copy-partitions` перед прошивкой кастома — без синхронизации неактивного слота переключение A/B приведёт к отказу загрузки.
- Обязательно снимите дампы `persist`, `modemst1`, `modemst2`, `fsg` из рекавери до записи сторонних образов.
