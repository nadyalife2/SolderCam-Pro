# Разбор Samsung Galaxy A02 (SM-A022G): почему Android 17 не взлетит и что показала диагностика Download Mode

**Короткий вывод:** Подключённый по USB аппарат оказался **Samsung Galaxy A02 (`SM-A022G`, регион `a02cisxx`, серийник `RZ8R512X3AR`)** на MediaTek MT6739WW с прошивкой **`A022GDXS3BVB1`** (Android 11, загрузчик бинарника `S3/U3`). Кастомного рекавери на нём не оказалось — внутри стоит стоковый `user/release-keys` Samsung Recovery, а сам загрузчик заблокирован (`OEM LOCK: ON (L)`, `KG STATUS : PRENORMAL`). Залить сюда Android 17 технически невозможно из-за 32-битного userspace (`a64`) и старого ядра; реальный потолок после разблокировки — **Android 13 GSI (`a64_bvN`)** или экспериментальный **Android 14**.

---

## 1. Определение железа по USB PnP и Fastboot

Изначально `adb devices -l` отдавал `RZ8R512X3AR unauthorized` — телефон был загружен в систему с забытым графическим ключом, поэтому подтвердить RSA-ключ отладки USB на экране было нельзя.

Точную модель я вытащила через Windows PnP-дескрипторы:
- В режиме ADB-ожидания: `USB\VID_18D1&PID_D001\RZ8R512X3AR` (`SM-A022G`).
- При переходе в bootloader/fastboot: `USB\VID_18D1&PID_4EE0\RZ8R512X3AR` (Windows выдавала ошибку драйвера `SAMSUNG USB`, которую мы закрыли привязкой `Android Bootloader Interface` из `android_winusb.inf`).
- После `fastboot getvar all`: устройство ответило `serialno: RZ8R512X3AR` и `is-userspace: no` — урезанный bootloader fastboot без поддержки `fastboot reboot recovery`.
- При загрузке в систему без подтверждения ADB телефон поднялся как `MTP USB Device` (`USB\VID_04E8&PID_6860\RZ8R512X3AR`).

---

## 2. Вердикт реверс-инженеров по Android 17 на MT6739WW

Подключённый `re-orchestrator` разобрал платформу **MT6739WW** и отмёл Android 17 сразу по трём причинам:
1. **32-битный userspace (`a64` / `arm32_binder64`):** при 64-битных ядрах Cortex-A53 вендорные блобы Samsung (PowerVR GE8100, RIL, hwcomposer) собраны под 32 бита (`/vendor/lib` без `lib64`). Обычный `arm64` GSI не стартует, а поддержку `a64` в AOSP 15–17 свернули.
2. **Старое ядро (4.14 / 4.19):** без бэкпорта современных eBPF-механизмов (`BTF`, `ringbuf`, `fuse-bpf`) и полноценного `cgroup v2` свежие `bpfloader` и `netd` уводят аппарат в бутлуп.
3. **Лимиты `super` и ОЗУ:** 2–3 ГБ ОЗУ и тесный раздел `super` оставляют реальный коридор только для **Android 13 GSI (`a64_bvN` VNDKLite)** (оптимум) или **Android 14 (`a64_bvN`)** (на грани, если позволит размер `super`).

---

## 3. Что показали экраны Recovery и Download Mode

Когда удалось зайти в меню рекавери кнопками с подключённым USB-кабелем, выяснилось, что там стоит **стоковый Samsung Android Recovery**:
- `samsung/a02cisxx/a02`
- `11/RP1A.200720.012/A022GDXS3BVB1`
- `user/release-keys`

![Стоковый Android Recovery на SM-A022G](../screenshots/a022g_stock_recovery_a022gdxs3bvb1.jpg)

Сброс через `Wipe data/factory reset` в стоковом recovery не снял блокировку на мастере настройки — сработала штатная защита FRP (запрос прежнего графического ключа или привязанного Google-аккаунта).

Перевод в **Download Mode** (`Громкость Вверх + Громкость Вниз` + USB-кабель) сразу объяснил, почему прошивка кастома пока заблокирована на аппаратном уровне:

![Экран предупреждения перед Download Mode](../screenshots/a022g_download_warning.jpg)
![Статус загрузчика в Download Mode](../screenshots/a022g_download_mode_oem_locked.jpg)

Ключевые флаги на экране `ODIN MODE (HIGH SPEED)`:
- `PRODUCT NAME: SM-A022G`
- `CURRENT BINARY: Samsung Official`
- `OEM LOCK: ON (L)` — загрузчик заблокирован.
- `KG STATUS : PRENORMAL` — Knox Guard в состоянии `PRENORMAL` (блокирует прошивку неофициальных образов и скрывает переключатель разблокировки OEM до выхода в сеть).
- `MTK SECURE BOOT: ENABLE(0)` / `sec crtl status (1)`
- `RP SWREV: B3 NS3 K3 S3` — бинарник 3-й ревизии (откат ниже U3/S3 невозможен).
- `SECURE DOWNLOAD: ENABLE`

---

## 4. Скачивание официальной прошивки и прошивка через `samloader-rs`

Старый Python-клиент `samloader` сломался на обновлённом протоколе Samsung FUS (`NF_DownloadGenerateNonce.do`), а `samfw.com` был закрыт проверкой Cloudflare. Зато свежий **`topjohnwu/samloader-rs v2.2.0`** сработал с первой попытки:
- Вытащил актуальную сборку для `SM-A022G` (`SER`, бинарник 3): **`A022GDXS3BWH1 / A022GOXM3BWH1`** (~2.8 ГБ) и автоматически расшифровал `.enc4` в `.zip`.
- После установки официального **Samsung USB Driver v1.9.5.0** телефон в Download Mode поднялся как `SAMSUNG Mobile USB Modem` (`VID_04E8&PID_685D`, `Sales Code: SER`, eMMC `32 GB SAMSUNG QX63AB`, температура `37°C`).
- Снятая PIT-таблица ([a022g.pit](file:///D:/A022G_Odin/a022g.pit)) подтвердила точную разметку `MTK6739`: `super` — `7 946 240` блоков (~3.79 ГБ), `boot` / `recovery` — по 24 МБ, `vbmeta*` — по 64 КБ, `frp` — 1 МБ, `persistent` — 512 КБ.
- Прошивка всех четырёх пакетов (`BL + AP + CP + CSC`, `total_bytes: 0x10A2091BC`) через `samloader-rs flash` прошла за 3 минуты без единой ошибки и завершилась штатной командой `RebootDevice`.

---

## 5. Дальнейший порядок действий

Пока активны `OEM LOCK: ON (L)` и `KG STATUS : PRENORMAL`, Odin отклонит любые неподписанные образы (`TWRP`, `vbmeta`). Законный путь к прошивке Android 13/14 GSI после обновления стока до `A022GDXS3BWH1`:
1. Пройти мастер первоначальной настройки Android 11 через кнопку **«Использовать аккаунт Google вместо графического ключа»** на экране FRP.
2. Подключить Wi-Fi, активировать *Параметры разработчика*, дождаться смены статуса Knox Guard и включить **Разблокировку OEM**.
3. Через Download Mode разблокировать загрузчик (`OEM LOCK: OFF (U)`), затем прошить патченный `vbmeta` + кастомный recovery под бинарник `S3/U3` и уже из него накатить `a64_bvN` GSI.
