import os, subprocess, sys, time
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ui
sh = ui.sh
w = sys.argv[2]
n = 1 if w.startswith("1-") else int(w)
def alive(tag):
    o = subprocess.run(["adb", "devices"], capture_output=True, text=True).stdout
    ok = "\tdevice" in o
    print("ALIVE" if ok else "DEAD", w, tag, flush=True)
    if not ok:
        os.system("tail -c 6000 emu.log; ls -la; pgrep -af qemu | head -3 | cut -c1-200")
        sys.exit(1)
ui.run(["install", "-r", "-g", sys.argv[1]], timeout=180)
sh("settings put global midad_test 1")
sh("settings put global heads_up_notifications_enabled 0")
if w == "1-noshine": sh("settings put global midad_noshine 1")
if w == "1-norings": sh("settings put global midad_norings 1")
if w == "1-none": sh("settings put global midad_noshine 1; settings put global midad_norings 1")
sh("ime enable ly.emad.midad/.MidadIME; ime set ly.emad.midad/.MidadIME")
sh("am start -W -n ly.emad.midad/.app.MainActivity --es page fx")
time.sleep(4)
sh("am start -W -n ly.emad.midad/.app.MainActivity --es page fx")
ui.wait("desc:تأثير 1: اللمعة", 20)
time.sleep(3)
x = ui.dump()
m = [k for k in ui.nodes(x) if k.desc.startswith("تأثير %d:" % n)]
print(m and m[0].desc)
for i in range(8):
    ui.tap_xy(*m[0].center); time.sleep(4); alive("tap %d" % i)
p = subprocess.Popen(["adb", "shell", "screenrecord --time-limit 12 /sdcard/a.mp4"])
time.sleep(3); alive("recording")
for i in range(3):
    ui.tap_xy(*m[0].center); time.sleep(3); alive("rec tap %d" % i)
p.wait(); alive("end")
