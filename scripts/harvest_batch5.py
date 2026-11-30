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
    with open(dest_path, "wb") as f:
        subprocess.run([ADB, "-s", DEVICE, "exec-out", "screencap", "-p"], stdout=f)

def grab_draw(tap_y, filename):
    print(f"Tapping y={tap_y} -> {filename}...")
    adb_shell(f"input tap 540 {tap_y}")
    time.sleep(1.6)
    dest = os.path.join(SCREENSHOTS_DIR, filename)
    screencap(dest)
    print(f"Captured {filename}, size: {os.path.getsize(dest)}")
    # Use back arrow at (70, 200) or keyevent 4
    adb_shell("input tap 70 200")
    time.sleep(1.0)

if __name__ == "__main__":
    adb_shell("input keyevent 224")
    # Cards on current view (nord_n10_scroll_page3.png):
    targets = [
        (500, "draw_19oct.png"),
        (720, "draw_15oct.png"),
        (940, "draw_12oct.png"),
        (1160, "draw_08oct.png"),
        (1380, "draw_05oct.png"),
        (1600, "draw_01oct.png"),
        (1820, "draw_28sep.png"),
        (2040, "draw_24sep.png"),
    ]
    for y, fn in targets:
        grab_draw(y, fn)
