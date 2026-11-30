import subprocess
import time
import os

ADB = os.path.expandvars(r"%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe")
DEVICE = "50fb497c"
SCREENSHOTS_DIR = os.path.abspath("screenshots/draws")
os.makedirs(SCREENSHOTS_DIR, exist_ok=True)

def adb_shell(cmd):
    return subprocess.run([ADB, "-s", DEVICE, "shell", cmd], capture_output=True, text=True)

def screencap(dest_path):
    # Use binary write
    with open(dest_path, "wb") as f:
        subprocess.run([ADB, "-s", DEVICE, "exec-out", "screencap", "-p"], stdout=f)

def grab_draw(tap_y, filename):
    print(f"Tapping y={tap_y} -> {filename}...")
    adb_shell(f"input tap 540 {tap_y}")
    time.sleep(1.6)
    dest = os.path.join(SCREENSHOTS_DIR, filename)
    screencap(dest)
    print(f"Captured {filename}, size: {os.path.getsize(dest)}")
    adb_shell("input keyevent 4")
    time.sleep(1.0)

if __name__ == "__main__":
    # Ensure awake
    adb_shell("input keyevent 224")
    # Tapping cards on current view:
    # Card 4 (16 ноя): 1230
    # Card 5 (13 ноя): 1450
    # Card 6 (9 ноя): 1670
    # Card 7 (5 ноя): 1890
    targets = [
        (1230, "draw_16nov.png"),
        (1450, "draw_13nov.png"),
        (1670, "draw_09nov.png"),
        (1890, "draw_05nov.png"),
    ]
    for y, fn in targets:
        grab_draw(y, fn)
