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
    adb_shell("input keyevent 4")
    time.sleep(1.0)

if __name__ == "__main__":
    adb_shell("input keyevent 224")
    # Grab 29 Oct and 26 Oct
    grab_draw(1700, "draw_29oct.png")
    grab_draw(1920, "draw_26oct.png")
    
    # Tap "ПОКАЗАТЬ ЕЩЁ" at 2080
    print("Tapping ПОКАЗАТЬ ЕЩЁ...")
    adb_shell("input tap 540 2080")
    time.sleep(1.5)
    
    list_dest = os.path.abspath("screenshots/list_page3.png")
    screencap(list_dest)
    print(f"Saved list_page3.png, size: {os.path.getsize(list_dest)}")
