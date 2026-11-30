#!/system/bin/sh
T_HOME="/data/data/com.termux/files/home"
T_PREFIX="/data/data/com.termux/files/usr"
export HOME="$T_HOME"
export PREFIX="$T_PREFIX"
export PATH="$T_PREFIX/bin:$PATH"
export LD_LIBRARY_PATH="$T_PREFIX/lib"
export PYTHONUNBUFFERED=1
export NODE_ID="node3"
export CLUSTER_MODE="duo"
export PORT="8000"
export SECONDARY_PORT="5000"

pkill -f omni_fast_router_v4_9.py || true
sleep 1
nohup "$T_PREFIX/bin/python3" "$T_HOME/omni_fast_router_v4_9.py" > "$T_HOME/router.log" 2>&1 &
sleep 2

ps | grep -E "python|omni"
