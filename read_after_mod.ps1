$adb = "C:\Users\MSI\AppData\Local\Android\Sdk\platform-tools\adb.exe"

Write-Host "Ожидание подключения устройства OnePlus Nord N10..."
$found = $false
for ($i = 0; $i -lt 30; $i++) {
    $devs = & $adb devices | Out-String
    if ($devs -match "50fb497c\s+device") {
        $found = $true
        Write-Host "Устройство обнаружено!" -ForegroundColor Green
        break
    }
    Start-Sleep -Seconds 1
}

if (-not $found) {
    Write-Host "Устройство пока не появилось в adb devices. Проверьте кабель и включение." -ForegroundColor Yellow
    exit 1
}

# Чтение состояния сразу после аппаратной модификации
$pyCheck = @'
import os, fcntl, struct, time

I2C_SLAVE_FORCE = 0x0706
fd = os.open("/dev/i2c-3", os.O_RDWR)
fcntl.ioctl(fd, I2C_SLAVE_FORCE, 0x55)

os.write(fd, bytes([0x06]))
t_raw = struct.unpack('<H', os.read(fd, 2))[0]
t = (t_raw / 10.0) - 273.15

os.write(fd, bytes([0x08]))
v = struct.unpack('<H', os.read(fd, 2))[0]

os.write(fd, bytes([0x14]))
c = struct.unpack('<h', os.read(fd, 2))[0]

os.write(fd, bytes([0x2c]))
soc = struct.unpack('<H', os.read(fd, 2))[0]

os.write(fd, bytes([0x0a]))
flags = struct.unpack('<H', os.read(fd, 2))[0]

print(f"=== РЕЗУЛЬТАТ ПЕРВОГО СТАРТА ПОСЛЕ МОДИФИКАЦИИ ===")
print(f"Температура (0x06): Raw=0x{t_raw:04x} ({t_raw}) -> {t:.2f} °C")
print(f"Напряжение  (0x08): {v} mV")
print(f"Ток         (0x14): {c} mA")
print(f"Заряд SOC   (0x2c): {soc} %")
print(f"Флаги Flags (0x0a): 0x{flags:04x}")

os.close(fd)
'@

Set-Content -Path "C:\Users\MSI\AppData\Local\Temp\check_first_boot.py" -Value $pyCheck -Encoding utf8
& $adb push "C:\Users\MSI\AppData\Local\Temp\check_first_boot.py" /data/local/tmp/check_first_boot.py
& $adb shell "su -c '/data/data/com.termux/files/usr/bin/python /data/local/tmp/check_first_boot.py'"
