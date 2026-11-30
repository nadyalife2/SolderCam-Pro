# Autostart Duo-Omni Master Router if not already running
if ! pgrep -f omni_fast_router_v4_9.py >/dev/null 2>&1; then
    echo "🚀 Starting Duo-Omni Router & Uncapping Helio X20..."
    if [ -f "$HOME/.termux/boot/start_router.sh" ]; then
        bash "$HOME/.termux/boot/start_router.sh"
    elif [ -f "$HOME/start_router.sh" ]; then
        bash "$HOME/start_router.sh"
    fi
fi
