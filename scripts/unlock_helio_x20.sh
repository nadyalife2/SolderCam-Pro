#!/system/bin/sh
# ==============================================================================
# DUO-OMNI v5.2: Helio X20 MT6797 (nikel) Performance Uncapping Protocol
# Removes CorePilot & PPM thermal/power throttling for DC-DC powered Node-2
# ==============================================================================

echo "[*] Disabling MediaTek Hotplug Strategy (HPS)..."
echo 0 > /proc/hps/enabled 2>/dev/null
echo 0 > /proc/hps/suspend_enabled 2>/dev/null

echo "[*] Uncapping MediaTek Processor Power Management (PPM)..."
# Policy 2: Power Throttling -> disable
echo 2 0 > /proc/ppm/policy_status 2>/dev/null
# Policy 3: Thermal Throttling -> disable
echo 3 0 > /proc/ppm/policy_status 2>/dev/null
# Policy 4: Dynamic Loading Power Throttling -> disable
echo 4 0 > /proc/ppm/policy_status 2>/dev/null
# Policy 6: Screen Off / LCM Off Core Parking -> disable (prevent deep sleep core parking!)
echo 6 0 > /proc/ppm/policy_status 2>/dev/null
# Policy 7: Performance Service -> enable
echo 7 1 > /proc/ppm/policy_status 2>/dev/null
# Policy 8: System Boost -> enable
echo 8 1 > /proc/ppm/policy_status 2>/dev/null

echo "[*] Forcing all 10 cores online (Little + Medium + Big A72)..."
for c in 0 1 2 3 4 5 6 7 8 9; do
    echo 1 > /sys/devices/system/cpu/cpu$c/online 2>/dev/null
done

echo "[*] Setting performance governor on CPU clusters..."
for c in 0 1 2 3 4 5 6 7 8 9; do
    if [ -f "/sys/devices/system/cpu/cpu$c/cpufreq/scaling_governor" ]; then
        echo performance > /sys/devices/system/cpu/cpu$c/cpufreq/scaling_governor 2>/dev/null
    fi
done

echo "[*] Current online CPUs:"
cat /sys/devices/system/cpu/online

echo "[*] Cluster 0 (Little) Cur/Max Freq:"
cat /sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq 2>/dev/null
cat /sys/devices/system/cpu/cpu0/cpufreq/scaling_max_freq 2>/dev/null

echo "[*] Cluster 1 (Medium) Cur/Max Freq:"
cat /sys/devices/system/cpu/cpu4/cpufreq/scaling_cur_freq 2>/dev/null
cat /sys/devices/system/cpu/cpu4/cpufreq/scaling_max_freq 2>/dev/null

echo "[*] Cluster 2 (Big A72) Cur/Max Freq:"
cat /sys/devices/system/cpu/cpu8/cpufreq/scaling_cur_freq 2>/dev/null
cat /sys/devices/system/cpu/cpu8/cpufreq/scaling_max_freq 2>/dev/null

echo "[*] PPM Policy Status:"
cat /proc/ppm/policy_status 2>/dev/null

echo "[*] Done. Helio X20 unlocked successfully."
