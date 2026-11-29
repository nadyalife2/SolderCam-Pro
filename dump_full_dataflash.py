#!/usr/bin/env python3
"""
Скрипт автоматического снятия полного дампа Data Flash чипа Texas Instruments BQ27541-V200
Запускается на телефоне через root в Termux:
python dump_full_dataflash.py
"""

import os, fcntl, struct, time, json

I2C_BUS = 3
I2C_ADDR = 0x55
I2C_SLAVE_FORCE = 0x0706

OUT_BIN = "/data/local/tmp/bq27541_df_backup.bin"
OUT_JSON = "/data/local/tmp/bq27541_df_backup.json"

fd = os.open(f"/dev/i2c-{I2C_BUS}", os.O_RDWR)
fcntl.ioctl(fd, I2C_SLAVE_FORCE, I2C_ADDR)

def write_word(reg, val):
    os.write(fd, bytes([reg, val & 0xff, (val >> 8) & 0xff]))

def read_word(reg):
    os.write(fd, bytes([reg]))
    return struct.unpack('<H', os.read(fd, 2))[0]

def get_control_status():
    write_word(0x00, 0x0000)
    return read_word(0x00)

print("=== 1. ПРОВЕРКА И РАСПЕЧАТКА (UNSEAL) ===")
cs = get_control_status()
print(f"Начальный CONTROL_STATUS: 0x{cs:04x} [SS={(cs>>13)&1}, FAS={(cs>>14)&1}]")

if (cs >> 13) & 1 == 1:
    print("Отправка ключей Unseal (0x3672, 0x0414)...")
    write_word(0x00, 0x3672)
    time.sleep(0.02)
    write_word(0x00, 0x0414)
    time.sleep(0.05)
    cs = get_control_status()
    print(f"CONTROL_STATUS после Unseal: 0x{cs:04x} [SS={(cs>>13)&1}, FAS={(cs>>14)&1}]")

# Снятие дампа стандартных регистров 0x00..0x3F
std_regs = {}
print("\n=== 2. СНЯТИЕ ДАМПА СТАНДАРТНЫХ РЕГИСТРОВ (0x00..0x3F) ===")
for r in range(0, 0x40, 2):
    try:
        val = read_word(r)
        std_regs[f"0x{r:02x}"] = val
        print(f"Reg 0x{r:02x}: 0x{val:04x} ({val:6d})")
    except Exception as e:
        std_regs[f"0x{r:02x}"] = None

# Включение доступа к BlockData Memory
os.write(fd, bytes([0x61, 0x00]))
time.sleep(0.02)

# Известные подклассы Data Flash TI bq27541-V200
SUBCLASSES = [
    (0, "Safety"),
    (16, "Charge Control"),
    (32, "Charge"),
    (34, "Discharge"),
    (48, "Data"),
    (64, "Registers"),
    (67, "System Data"),
    (80, "SMBus Data"),
    (82, "State"),
    (104, "Thermal / NTC"),
    (105, "Calibration"),
    (106, "Current Calibration"),
    (107, "Voltage Calibration"),
    (108, "Temperature Calibration")
]

df_dump = {}
raw_binary = bytearray()

print("\n=== 3. СКАНИРОВАНИЕ И ДАМП DATA FLASH ===")
for sc_id, sc_name in SUBCLASSES:
    df_dump[sc_id] = {"name": sc_name, "blocks": []}
    for blk in range(2): # обычно до 2 блоков по 32 байта на подкласс
        try:
            os.write(fd, bytes([0x3e, sc_id]))
            time.sleep(0.01)
            os.write(fd, bytes([0x3f, blk]))
            time.sleep(0.02)
            os.write(fd, bytes([0x40]))
            blk_data = os.read(fd, 32)
            chk = os.read(fd, 1)[0] if len(blk_data) == 32 else 0
            hex_str = blk_data.hex()
            df_dump[sc_id]["blocks"].append({
                "block_num": blk,
                "hex": hex_str,
                "checksum": chk
            })
            raw_binary.extend(blk_data)
            print(f"Class {sc_id:3d} ({sc_name:<20}) Blk {blk}: {hex_str[:32]}... chk=0x{chk:02x}")
        except Exception as e:
            break

# Сохранение дампов
with open(OUT_BIN, "wb") as f:
    f.write(raw_binary)

full_backup = {
    "timestamp": time.strftime("%Y-%m-%d %H:%M:%S"),
    "device_type": "bq27541-V200 (0x0602)",
    "control_status": hex(cs),
    "standard_registers": std_regs,
    "data_flash": df_dump
}

with open(OUT_JSON, "w", encoding="utf-8") as f:
    json.dump(full_backup, f, indent=2, ensure_ascii=False)

print(f"\n============================================================")
print(f"✅ БЭКАП УСПЕШНО СОЗДАН:")
print(f"  Бинарный дамп: {OUT_BIN} ({len(raw_binary)} байт)")
print(f"  JSON с расшифровкой: {OUT_JSON}")
print(f"============================================================")

os.close(fd)
