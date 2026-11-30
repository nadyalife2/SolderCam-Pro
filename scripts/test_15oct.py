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

def grab_15oct():
    adb_shell("input keyevent 224")
    # Tap Show More
    print("Expanding...")
    adb_shell("input tap 540 2080")
    time.sleep(1.2)
    # Swipe up
    print("Swiping up...")
    adb_shell("input swipe 540 1800 540 500 400")
    time.sleep(1.2)
    # Tap 15 oct at 720
    print("Tapping 15 oct at 720...")
    adb_shell("input tap 540 720")
    time.sleep(1.6)
    dest = os.path.join(SCREENSHOTS_DIR, "draw_15oct_real.png")
    screencap(dest)
    print(f"Captured draw_15oct_real.png, size: {os.path.getsize(dest)}")
    adb_shell("input keyevent 4")
    time.sleep(1.0)

if __name__ == "__main__":
    grab_15oct()
