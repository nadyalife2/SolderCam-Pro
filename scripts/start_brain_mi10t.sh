#!/data/data/com.termux/files/usr/bin/bash
export HOME="/data/data/com.termux/files/home"
export PREFIX="/data/data/com.termux/files/usr"
export PATH="$PREFIX/bin:$PATH"
export LD_LIBRARY_PATH="/data/data/com.termux/files/home/llama.cpp/build/bin:$PREFIX/lib"
export OMP_NUM_THREADS=4
export GGML_OPENMP=1

echo omni_brain > /sys/power/wake_lock 2>/dev/null
iw dev wlan0 set power_save off 2>/dev/null

# Fix possible CRLF on guard scripts before launch
sed -i 's/\r$//' "$HOME/battery_guard_24x7.sh" "$HOME/thermal_guard.sh" "$HOME/node_telemetry.sh" 2>/dev/null || true

# Daemons
pgrep sshd >/dev/null || $PREFIX/bin/sshd
pgrep -f battery_guard_24x7.sh >/dev/null || nohup sh "$HOME/battery_guard_24x7.sh" >/dev/null 2>&1 &
pgrep -f thermal_guard.sh >/dev/null || nohup sh "$HOME/thermal_guard.sh" >/dev/null 2>&1 &
pgrep -f node_telemetry.sh >/dev/null || nohup sh "$HOME/node_telemetry.sh" >/dev/null 2>&1 &

MODEL_FILE="$HOME/models/brain.gguf"
ADAPTER_FILE="$HOME/models/adapter.gguf"
LLAMA="$HOME/llama.cpp/build/bin/llama-server"

LORA_ARGS=""
if [ -f "$ADAPTER_FILE" ]; then
  LORA_ARGS="--lora $ADAPTER_FILE"
fi

pkill -f llama-server 2>/dev/null
sleep 1

nohup taskset -c 4,5,6,7 "$LLAMA" -m "$MODEL_FILE" $LORA_ARGS \
  -c 4096 -ctk q8_0 -ctv q8_0 -fa on -b 512 -ub 256 \
  -cram 512 --ctx-checkpoints 4 -lcd "$HOME/lookup.cache" \
  --reasoning-budget 0 --timeout 120 \
  -t 4 -tb 4 -np 1 --host 0.0.0.0 --port 8080 > "$HOME/brain.log" 2>&1 &

echo "OPTIMIZED Main Brain launched on port 8080 ($LORA_ARGS, -ub 256, -cram 512, --ctx-checkpoints 4, -lcd, --reasoning-budget 0)!"
