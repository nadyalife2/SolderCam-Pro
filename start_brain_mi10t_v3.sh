#!/data/data/com.termux/files/usr/bin/bash
set -e

MODEL="/data/data/com.termux/files/home/models/brain_prev.gguf"
BIN="/data/data/com.termux/files/home/llama.cpp/build/bin/llama-server"
LOG="/data/data/com.termux/files/home/brain.log"
export LD_LIBRARY_PATH="/data/data/com.termux/files/usr/lib:/data/data/com.termux/files/home/llama.cpp/build/bin"

# 1. Память: не вытеснять веса модели в ZRAM
sysctl -w vm.swappiness=10 >/dev/null 2>&1 || true

# 2. Байпас питания АКБ (коридор 45-60% для 24/7)
CAP=$(cat /sys/class/power_supply/battery/capacity 2>/dev/null || echo 50)
if [ "$CAP" -ge 55 ]; then
    echo 1 > /sys/class/power_supply/battery/input_suspend 2>/dev/null || true
else
    echo 0 > /sys/class/power_supply/battery/input_suspend 2>/dev/null || true
fi

# 3. Остановка старого процесса и очистка фонового кэша Android
pkill -9 llama-server 2>/dev/null || true
am kill-all >/dev/null 2>&1 || true
sync; echo 3 > /proc/sys/vm/drop_caches 2>/dev/null || true
sleep 2

# 4. Запуск llama-server с оптимизированными флагами под SD865 + KleidiAI (без свопа)
nohup "$BIN" -m "$MODEL" \
    --host 0.0.0.0 --port 8080 \
    --path /data/data/com.termux/files/home/webui \
    -c 2048 -t 4 -tb 4 -b 256 -ub 128 \
    -ctk q4_0 -ctv q4_0 -fa on --jinja \
    --reasoning-budget 0 \
    --log-file "$LOG" >/dev/null 2>&1 &

PID=$!
sleep 1

# 5. Привязка к Gold+Prime ядрам (CPU4-7) и защита от lmkd
taskset -ap f0 "$PID" >/dev/null 2>&1 || true
echo -1000 > "/proc/$PID/oom_score_adj" 2>/dev/null || true

echo "STARTED PID=$PID CAP=$CAP%"
