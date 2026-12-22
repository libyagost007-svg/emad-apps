#!/usr/bin/env python3
"""أداة صغيرة للاختبار: تقرأ شاشة المحاكي وتلمس عنصراً بنصه أو وصفه، أو تتحقق من وجود نص."""
import re, subprocess, sys, time

def _read_once():
    # أسرع: نقرأ الشاشة في نداء adb واحد (من غير ملف في الذاكرة ثم cat)
    r = subprocess.run(["adb", "exec-out", "uiautomator", "dump", "/dev/tty"], capture_output=True)
    x = r.stdout.decode("utf-8", "replace")
    if "<hierarchy" in x:
        return x[x.index("<?xml") if "<?xml" in x else x.index("<hierarchy"):x.rindex("</hierarchy>") + len("</hierarchy>")] if "</hierarchy>" in x else x
    # الطريقة القديمة كاحتياط
    subprocess.run(["adb", "shell", "uiautomator", "dump", "/sdcard/u.xml"], capture_output=True)
    r = subprocess.run(["adb", "shell", "cat", "/sdcard/u.xml"], capture_output=True)
    return r.stdout.decode("utf-8", "replace")

def dump():
    x = ""
    for _ in range(4):
        x = _read_once()
        if "<hierarchy" in x:
            # نافذة «تطبيق لا يستجيب» من نظام المحاكي (مش من تطبيقنا): نضغط «انتظار» ونكمل
            if "isn&apos;t responding" in x or "isn't responding" in x or "لا يستجيب" in x:
                m = re.search(r'text="(Wait|انتظار)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x)
                if m:
                    subprocess.run(["adb", "shell", "input", "tap", str((int(m[2]) + int(m[4])) // 2), str((int(m[3]) + int(m[5])) // 2)])
                    print("dismissed a system 'not responding' dialog")
                    time.sleep(2)
                    continue
            return x
        time.sleep(0.5)
    return x if "<hierarchy" in x else ""

def find(x, key):
    if key.startswith("class:"):  # class:android.widget.CheckedTextView#3 = ثالث عنصر من النوع هذا
        cls, _, nth = key[6:].partition("#")
        k = 0
        for m in re.finditer(r'<node [^>]*>', x):
            n = m.group(0)
            if 'class="' + cls + '"' not in n:
                continue
            k += 1
            if k == int(nth or 1):
                b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
                if b:
                    return (int(b[1]) + int(b[3])) // 2, (int(b[2]) + int(b[4])) // 2
        return None
    exact = key.startswith("=")  # =نص: النص نفسه بالضبط (مش أي نص يبدأ بيه)
    if exact:
        key = key[1:]
    attr, val = ("content-desc", key[5:]) if key.startswith("desc:") else ("text", key)
    for m in re.finditer(r'<node [^>]*>', x):
        n = m.group(0)
        a = re.search(attr + r'="([^"]*)"', n)
        if a and attr == "content-desc" and val.endswith("*") and a.group(1).startswith(val[:-1]):
            pass
        elif not a or not (a.group(1) == val or (not exact and attr == "text" and val in a.group(1) and key.startswith("~") is False and a.group(1).startswith(val))):
            continue
        if True:
            b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
            if b and int(b[3]) > int(b[1]) and int(b[4]) > int(b[2]):
                return (int(b[1]) + int(b[3])) // 2, (int(b[2]) + int(b[4])) // 2
    return None

def node(x, text):
    """أول عنصر نصه بالضبط text: (x, y, النص الخام للعنصر)."""
    for m in re.finditer(r'<node [^>]*>', x):
        n = m.group(0)
        a = re.search(r' text="([^"]*)"', n)
        if a and a.group(1) == text:
            b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
            if b and int(b[3]) > int(b[1]) and int(b[4]) > int(b[2]):
                return (int(b[1]) + int(b[3])) // 2, (int(b[2]) + int(b[4])) // 2, n
    return None

cmd, key = sys.argv[1], sys.argv[2]
if cmd == "before":  # before A B [ثواني]: A قبل B في القراءة العربية (نفس السطر: A يمين B، وإلا A فوق B)
    other = sys.argv[3]
    deadline = time.time() + (float(sys.argv[4]) if len(sys.argv) > 4 else 8)
    while True:
        x = dump()
        a, b = node(x, key), node(x, other)
        if a and b:
            ok = a[0] > b[0] if abs(a[1] - b[1]) < 30 else a[1] < b[1]
            if ok:
                print("before:", key, a[:2], other, b[:2]); sys.exit(0)
        if time.time() > deadline:
            import glob
            n = len(glob.glob("dump-*.xml")) + 1
            open(f"dump-{n:02d}.xml", "w", encoding="utf-8").write("<!-- before " + key + " | " + other + " -->\n" + x)
            print("not before:", key, a[:2] if a else None, other, b[:2] if b else None); sys.exit(1)
        time.sleep(0.3)
deadline = time.time() + (float(sys.argv[3]) if len(sys.argv) > 3 else 8)
while True:
    x = dump()
    if cmd == "sel":  # العنصر بالنص هذا مختار (selected)
        a = node(x, key)
        if a and 'selected="true"' in a[2]:
            print("selected"); sys.exit(0)
    elif cmd == "pos":  # يطبع مكان العنصر «x y» من غير ما يلمسه
        p = find(x, key)
        if p:
            print(p[0], p[1]); sys.exit(0)
    elif cmd == "hasnt":  # النص لازم يكون مش موجود في شاشة انقرت كاملة
        if "<hierarchy" in x:
            if key not in x:
                print("absent"); sys.exit(0)
            import glob
            n = len(glob.glob("dump-*.xml")) + 1
            open(f"dump-{n:02d}.xml", "w", encoding="utf-8").write("<!-- hasnt " + key + " -->\n" + x)
            print("present:", key); sys.exit(1)
    elif cmd == "has":
        if key in x:
            print("found"); sys.exit(0)
    else:
        p = find(x, key)
        if p:
            if cmd == "long":  # ضغط مطوّل
                subprocess.run(["adb", "shell", "input", "swipe", str(p[0]), str(p[1]), str(p[0]), str(p[1]), "1000"])
                print("long-pressed", key, p); sys.exit(0)
            subprocess.run(["adb", "shell", "input", "tap", str(p[0]), str(p[1])])
            print("tapped", key, p); sys.exit(0)
    if time.time() > deadline:
        import glob
        n = len(glob.glob("dump-*.xml")) + 1
        open(f"dump-{n:02d}.xml", "w", encoding="utf-8").write("<!-- " + cmd + " " + key + " -->\n" + x)
        subprocess.run(f"adb exec-out screencap -p > dump-{n:02d}.png", shell=True)
        print("not found:", key); sys.exit(1)
    time.sleep(0.3)
