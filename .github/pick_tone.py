#!/usr/bin/env python3
"""يختار نغمة من قائمة نغمات الجوال (Google SoundPicker أو قائمة أندرويد العادية) ويرجع لصفحة الخط."""
import re, subprocess, time

def dump():
    for _ in range(4):
        subprocess.run(["adb", "shell", "uiautomator", "dump", "/sdcard/p.xml"], capture_output=True)
        x = subprocess.run(["adb", "shell", "cat", "/sdcard/p.xml"], capture_output=True).stdout.decode("utf-8", "replace")
        if "<hierarchy" in x:
            return x
        time.sleep(1)
    return ""

def nodes(x):
    for m in re.finditer(r'<node [^>]*>', x):
        n = m.group(0)
        t = re.search(r' text="([^"]*)"', n)
        b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
        c = re.search(r' class="([^"]*)"', n)
        if b:
            yield (t.group(1) if t else ""), (c.group(1) if c else ""), tuple(int(v) for v in b.groups())

def tap(b):
    subprocess.run(["adb", "shell", "input", "tap", str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2)])

def list_drawn(w, h):
    """فيه كتابة (بكسل غامق على خلفية فاتحة أو العكس) في مكان أول نغمة؟"""
    raw = subprocess.run(["adb", "exec-out", "screencap"], capture_output=True).stdout
    sw, sh = int.from_bytes(raw[0:4], "little"), int.from_bytes(raw[4:8], "little")
    off = len(raw) - sw * sh * 4
    if sw <= 0 or off < 0:
        return False
    lum = [raw[off + 4 * (y * sw + x)] for y in range(int(sh * 0.56), int(sh * 0.68), 2) for x in range(int(sw * 0.12), int(sw * 0.7), 2)]
    return max(lum) - min(lum) > 60

SKIP = {"None", "Currently set", "My Sounds", "Pixel Sounds", "Default", "Default notification sound", "OK", "Cancel",
        "Add notification", "Add ringtone", "Sounds", ""}

x = dump()
chosen = None
if "Pixel Sounds" in x:
    for t, c, b in nodes(x):
        if t == "Pixel Sounds":
            tap(b); break
    time.sleep(3)
    x = dump()
    open("dump-tone-list.xml", "w", encoding="utf-8").write(x)
    subprocess.run("adb exec-out screencap -p > dump-tone-list.png", shell=True)
    for t, c, b in nodes(x):
        if (c.endswith("TextView") and t not in SKIP and not t.startswith("Select") and "Sounds" not in t
                and not re.match(r"^\d+ Sounds?$", t) and b[1] > 300):
            chosen = t; tap(b); break
    if chosen is None:
        # أندرويد 17: قائمة النغمات ما تبانش في شجرة الشاشة؛ نلمس أول نغمة بمكانها (تحت «Select a notification sound»)
        wh = subprocess.run(["adb", "shell", "wm", "size"], capture_output=True).stdout.decode()
        w, h = [int(v) for v in re.findall(r"(\d+)x(\d+)", wh)[-1]]
        for k in range(15):  # القائمة تتحمّل متأخرة لو المحاكي مزحوم: ما نلمسوش الفراغ
            if list_drawn(w, h):
                break
            print("tone list still empty, waiting"); time.sleep(2)
        subprocess.run(["adb", "shell", "input", "tap", str(int(w * 0.3)), str(int(h * 0.62))])
        chosen = "first tone (by position)"
    time.sleep(3)
    subprocess.run("adb exec-out screencap -p > dump-tone-picked.png", shell=True)
    for t, c, b in nodes(dump()):
        if t in ("SAVE", "Save", "حفظ"):
            tap(b); print("saved"); break
    time.sleep(3)
else:
    k = 0
    for t, c, b in nodes(x):
        if c.endswith("CheckedTextView"):
            k += 1
            if k == 3:
                chosen = t; tap(b); break
    time.sleep(1)
    for t, c, b in nodes(dump()):
        if t in ("OK", "حسناً", "موافق"):
            tap(b); break
    time.sleep(2)
print("chosen tone:", chosen)
for _ in range(5):
    x = dump()
    if "الرسائل الواردة على" in x:
        print("back on the line page"); break
    hit = False
    for t, c, b in nodes(x):
        if t in ("Allow", "سماح", "السماح"):
            tap(b); hit = True; break
    if not hit:
        subprocess.run(["adb", "shell", "input", "keyevent", "BACK"])
    time.sleep(2)
