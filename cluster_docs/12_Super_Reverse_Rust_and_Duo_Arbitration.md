# Арбитраж Super-Reverse: Rust, модели и архитектура Duo (Xiaomi Mi 10T + Redmi Note 4)

**Дата:** 2026-12-07  
**Участники спора:** `android-cli`, `re-binary` / `re-agent`, `apktool-agent`, `awesome-rea`, арбитр `super-reverse`.  
**Контекст:** Актуальная топология **Duo** (2 смартфона: Xiaomi Mi 10T `M2007J3SY` / `apollo` + Redmi Note 4 `mido`; OnePlus Nord N10 исключён).

---

## 1. Rust vs Zero-Dep Python (`omni_fast_router_v4_9.py`)

### Позиция ЗА Rust (`android-cli`)
- Единый бинарник `aarch64-linux-android` (~4–8 MiB с `lto + strip`, `rustls`, `rusqlite`) без зависимости от Termux `PREFIX` / `LD_LIBRARY_PATH` / `SSL_CERT_FILE`.
- Запуск за < 5–10 мс, zero-copy `serde_json`, `regex` без GIL, асинхронный HTTP-пул (`keep-alive` к `:8080`).
- Rust-движки инференса (`candle`, `mistral.rs`, `llama-cpp-rs`) проигрывают C++ `llama.cpp` на SD865 (нет ручных NEON-кернелов под `UD-Q3_K_XL` / LoRA).

### Позиция ПРОТИВ Rust (`re-binary` / `re-agent`)
- Живой [`omni_fast_router_v4_9.py`](../scripts/omni_fast_router_v4_9.py) (5261 строка, 100% stdlib) занимает **4.4 MiB RSS** (~0.1% от 4.26–4.88 GiB `llama-server`).
- Tier-0 regex отрабатывает за **0.016–0.031 мс**, FTS5 — внутри нативного C (`libsqlite3.so`). Ускорение роутера в ноль даёт **< 0.003%** общего прироста.
- Узкое место на SD865 — **Memory Wall LPDDR5** (`decode` ~3.49 tok/s, `prefill` ~5.84 tok/s).
- Сложности NDK-кросс-компиляции (`ring`/`openssl-sys`), проблема DNS у `musl` на Android (`netd` `/dev/socket/dnsproxyd` vs `/etc/resolv.conf`) и потеря скорости итерации.

### Вердикт по Rust
1. **Не переписывать** `omni_fast_router_v4_9.py` целиком на Rust.
2. **Не менять** нативный C++ `llama.cpp` на `candle`/`mistral.rs`.
3. **Точечное применение Rust:** вынести в отдельный компактный бинарник (`cargo-ndk` + `rustls` + `rusqlite`) только **внешний асинхронный веб-фетчер / RAG-индексатор** (без `cert.pem`) или лёгкий шлюз для **Redmi Note 4 (`mido`)** / sidecar `libomni_hub.so`.

---

## 2. Стек моделей и движков для Xiaomi Mi 10T (8 ГБ RAM)

- **Квантизация:** Оптимум — **`UD-Q3_K_XL` (~4.88 GiB)** с `-c 8192 -ctk q8_0 -ctv q8_0 -fa on`. `Q4_K_M` (~5.78 ГБ) при `-c 8192` упирается в LMKD/OOM; `IQ4_XS` (~5.36 ГБ) допустим только при `-c 4096`.
- **MTP vs Lookup Cache:** Mainline `llama.cpp` игнорирует MTP-головы Qwen3.5 (`blk.32.nextn.eh_proj.weight -- ignoring`) и падает на `--spec-type draft-mtp`. Используем **`-lcd "$HOME/lookup.cache"`** (`--lookup-cache-dynamic`) + `--cache-reuse 256` + закрытие `<think>\n</think>\n`.
- **`JustVugg/colibri` и `BigMoeOnEdge`:** Отклонены для 24/7 на Mi 10T. Adreno 650 на сток-драйвере ограничен **Vulkan 1.1.0** (нужен `1.2+`), а `mmap`-стриминг MoE с UFS 3.1 умирает на случайном чтении (< 1 tok/s).
- **`postmarketOS Linux` vs Android 15 (LibreMobileOS):** Остаёмся на **Android 15 + Magisk** ради отлаженного PMIC-байпаса (`battery_charging_enabled=0`) и стабильности Wi-Fi; тяжёлые MoE (`DeepSeek V4 Flash`) выносятся на десктоп (`NODE1_URL`).

---

## 3. Диагноз по Termux (`Permission denied` на `login`)
- Причина по `dmesg`: у симлинков `sh -> dash` и `libtermux-exec.so` слетели SELinux MCS-категории (`u:object_r:app_data_file:s0` без `:c212,c256,c512,c768`).
- Решение: `su -c "restorecon -FR /data/data/com.termux"`.
