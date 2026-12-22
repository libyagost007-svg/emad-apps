#!/usr/bin/env python3
"""مساعد الشاشة لاختبارات «مِداد 2» على المحاكي (uiautomator).

يُستورد من suite.py، ويعمل أيضاً من سطر الأوامر:
  ui.py has  "نص" [مهلة]        ينجح إذا ظهر النص (نص أو وصف) على الشاشة
  ui.py tap  "desc:وصف" [مهلة]  يلمس عنصراً بوصفه (أو text:نص، أو ~جزء، أو نص/وصف مطابق)
  ui.py text "خانة التجربة"      يطبع نص الخانة التي وصفها كذا
  ui.py dump [--windows]         يطبع شجرة الشاشة
كل المقارنات بعد توحيد NFC وحذف علامات الاتجاه (RTL)، وكل انتظار يعيد المحاولة حتى المهلة.
"""
import glob
import os
import re
import subprocess
import sys
import time
import unicodedata
import xml.etree.ElementTree as ET

ADB = os.environ.get("ADB", "adb")
PKG = "ly.emad.midad"
OUT = os.environ.get("MIDAD_OUT", ".")
_BIDI = dict.fromkeys(map(ord, "\u200e\u200f\u061c\u202a\u202b\u202c\u202d\u202e\u2066\u2067\u2068\u2069\u200b\ufeff"), None)
HINTS = {"اكتب هنا لتجرّب الكيبورد", "اكتب هنا للتجربة…"}


# ------------------------------------------------------------------ adb plumbing
def run(args, timeout=40, binary=False):
    """Runs adb with args (list). Returns stdout (str, or bytes when binary). Never raises on timeout."""
    try:
        r = subprocess.run([ADB] + list(args), capture_output=True, timeout=timeout)
    except subprocess.TimeoutExpired:
        return b"" if binary else ""
    return r.stdout if binary else (r.stdout + r.stderr).decode("utf-8", "replace")


def sh(cmd, timeout=40):
    """adb shell <cmd>: cmd is one string parsed by the device shell."""
    return run(["shell", cmd], timeout=timeout)


def tap_xy(x, y):
    sh("input tap %d %d" % (int(x), int(y)))


def swipe(x1, y1, x2, y2, ms=400):
    sh("input swipe %d %d %d %d %d" % (int(x1), int(y1), int(x2), int(y2), int(ms)), timeout=ms / 1000 + 20)


def key(*codes):
    sh("input keyevent " + " ".join(str(c) for c in codes))


def norm(s):
    if s is None:
        return ""
    return re.sub(r"[ \t]+", " ", unicodedata.normalize("NFC", str(s)).translate(_BIDI)).strip()


# ------------------------------------------------------------------ screen geometry
_size = None
_dens = None


def screen_size():
    global _size
    if _size is None:
        m = re.findall(r"(\d+)x(\d+)", sh("wm size"))
        _size = (int(m[-1][0]), int(m[-1][1])) if m else (1080, 2400)
    return _size


def density():
    """Pixels per dp."""
    global _dens
    if _dens is None:
        m = re.findall(r"(\d+)", sh("wm density"))
        _dens = (int(m[-1]) / 160.0) if m else 2.625
    return _dens


def dp(v):
    return v * density()


# ------------------------------------------------------------------ dumps
class Node:
    __slots__ = ("raw", "text", "desc", "cls", "rid", "pkg", "x1", "y1", "x2", "y2", "focused", "checked", "selected", "hint")

    def __init__(self, a):
        self.raw = unicodedata.normalize("NFC", a.get("text", "") or "").translate(_BIDI)
        self.text = norm(self.raw)
        self.desc = norm(a.get("content-desc", ""))
        self.hint = norm(a.get("hint", ""))
        self.cls = a.get("class", "")
        self.rid = a.get("resource-id", "")
        self.pkg = a.get("package", "")
        self.focused = a.get("focused") == "true"
        self.checked = a.get("checked") == "true"
        self.selected = a.get("selected") == "true"
        m = re.match(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", a.get("bounds", ""))
        self.x1, self.y1, self.x2, self.y2 = (int(v) for v in m.groups()) if m else (0, 0, 0, 0)

    @property
    def visible(self):
        return self.x2 > self.x1 and self.y2 > self.y1

    @property
    def center(self):
        return (self.x1 + self.x2) // 2, (self.y1 + self.y2) // 2

    def __repr__(self):
        return "Node(%r, desc=%r, %s, [%d,%d][%d,%d])" % (self.text[:30], self.desc[:30], self.cls.split(".")[-1],
                                                          self.x1, self.y1, self.x2, self.y2)


ANR_SEEN = []


def dump(windows=False, tries=4):
    """uiautomator XML of the screen ('' when it keeps failing). windows=True asks for every window, the keyboard's too."""
    flag = "--windows " if windows else ""
    for i in range(tries):
        x = run(["exec-out", "uiautomator dump %s/sdcard/midad-u.xml >/dev/null 2>&1; cat /sdcard/midad-u.xml; rm -f /sdcard/midad-u.xml" % flag],
                timeout=30, binary=True).decode("utf-8", "replace")
        if "<hierarchy" in x:
            x = x[x.index("<"):]
            _handle_system_dialogs(x)
            return x
        time.sleep(0.6 + 0.4 * i)
    return ""


def _handle_system_dialogs(x):
    """«isn't responding» dialogs: ours is recorded (the suite fails on it), any other is dismissed with Wait."""
    if "isn't responding" not in x and "لا يستجيب" not in x:
        return
    ours = "مِداد" in x or "Midad" in x or PKG in x
    ANR_SEEN.append("ours" if ours else "other")
    for n in nodes(x):
        if n.text in ("Wait", "انتظار") and n.visible:
            tap_xy(*n.center)
            time.sleep(1)
            return


def _unesc(v):
    return (v.replace("&quot;", '"').replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">")
            .replace("&#10;", "\n").replace("&#13;", "\r").replace("&amp;", "&"))


def nodes(x):
    out = []
    if not x:
        return out
    try:
        root = ET.fromstring(x.encode("utf-8"))
        for el in root.iter("node"):
            out.append(Node(el.attrib))
    except ET.ParseError:
        for m in re.finditer(r"<node ([^>]*)>", x):
            a = dict((k, _unesc(v)) for k, v in re.findall(r'([\w-]+)="([^"]*)"', m.group(1)))
            out.append(Node(a))
    return out


def match(n, spec):
    """spec: desc:X (description equals), text:X (text equals), ~X (text or description contains), X (text or description equals)."""
    if spec.startswith("desc:"):
        return n.desc == norm(spec[5:])
    if spec.startswith("text:"):
        return n.text == norm(spec[5:])
    if spec.startswith("~"):
        v = norm(spec[1:])
        return bool(v) and (v in n.text or v in n.desc)
    v = norm(spec)
    return n.text == v or n.desc == v


def find(spec, x=None, windows=False):
    """Smallest visible node matching spec (the label itself rather than a big container)."""
    x = x if x is not None else dump(windows)
    best = None
    w, h = screen_size()
    for n in nodes(x):
        if not (match(n, spec) and n.visible):
            continue
        cx, cy = n.center
        if not (0 <= cx < w and 0 <= cy < h):
            continue
        if best is None or (n.x2 - n.x1) * (n.y2 - n.y1) < (best.x2 - best.x1) * (best.y2 - best.y1):
            best = n
    return best


def find_all(spec, x):
    return [n for n in nodes(x) if match(n, spec) and n.visible]


def save_dump(tag, x=None):
    """Keeps the screen (dump-NN-tag.xml + .png) for review after a failure."""
    n = len(glob.glob(os.path.join(OUT, "dump-*.xml"))) + 1
    base = os.path.join(OUT, "dump-%02d-%s" % (n, re.sub(r"[^\w.-]+", "_", tag)[:40]))
    if x is None:
        x = dump(windows=True) or dump()
    with open(base + ".xml", "w", encoding="utf-8") as f:
        f.write("<!-- %s -->\n%s" % (tag.replace("--", "-"), x))
    shot(base + ".png")
    return base


def wait(spec, timeout=8.0, windows=False, save=True):
    """Polls until a node matching spec shows; returns it (None after saving a dump)."""
    end = time.time() + timeout
    while True:
        x = dump(windows)
        n = find(spec, x)
        if n:
            return n
        if time.time() > end:
            if save:
                save_dump("wait-" + spec, x)
            return None
        time.sleep(0.5)


def wait_gone(spec, timeout=6.0, windows=False):
    end = time.time() + timeout
    while time.time() < end:
        if not find(spec, dump(windows)):
            return True
        time.sleep(0.5)
    return False


def has_any(specs, timeout=6.0, windows=False):
    """First spec seen within timeout, or None."""
    end = time.time() + timeout
    while True:
        x = dump(windows)
        for s in specs:
            if find(s, x):
                return s
        if time.time() > end:
            return None
        time.sleep(0.5)


def scroll_down(frac=0.40, ms=600):
    """Moves the content up (shows what is below)."""
    w, h = screen_size()
    swipe(w // 2, int(h * 0.68), w // 2, int(h * (0.68 - frac)), ms)


def scroll_up(frac=0.40, ms=600):
    w, h = screen_size()
    swipe(w // 2, int(h * 0.28), w // 2, int(h * (0.28 + frac)), ms)


def tap(spec, timeout=8.0, scrolls=0, windows=False, save=True):
    """Taps the node matching spec, scrolling down up to `scrolls` times to find it. Returns the node or None."""
    for i in range(scrolls + 1):
        n = wait(spec, timeout if i == 0 else 2.0, windows, save=False)
        if n:
            tap_xy(*n.center)
            return n
        if i < scrolls:
            scroll_down()
            time.sleep(0.5)
    if save:
        save_dump("tap-" + spec)
    return None


def field(desc="خانة التجربة", x=None):
    """The EditText with that description (None when it is not on screen)."""
    x = x if x is not None else dump()
    best = None
    for n in nodes(x):
        if n.desc == norm(desc) and n.visible:
            if best is None or n.cls.endswith("EditText"):
                best = n
    return best


def field_text(desc="خانة التجربة"):
    """Text of the test field, '' when empty (the hint does not count), None when the field is not on screen."""
    n = field(desc)
    if n is None:
        return None
    if n.text in HINTS or (n.hint and n.text == n.hint):
        return ""
    return n.raw


def focus():
    """Focused window, e.g. 'ly.emad.midad/ly.emad.midad.app.MainActivity'."""
    o = sh("dumpsys window | grep -E 'mCurrentFocus=' | head -1")
    m = re.search(r"mCurrentFocus=Window\{\S+ \S+ ([^}]+)\}", o)
    return m.group(1).strip() if m else o.strip()


def shot(path):
    png = run(["exec-out", "screencap", "-p"], timeout=30, binary=True)
    if png and png[:4] == b"\x89PNG":
        with open(path, "wb") as f:
            f.write(png)
        return True
    return False


# ------------------------------------------------------------------ CLI
def main(argv):
    if len(argv) < 2:
        print(__doc__)
        return 2
    cmd = argv[1]
    if cmd == "dump":
        print(dump("--windows" in argv))
        return 0
    if cmd == "text":
        t = field_text(argv[2] if len(argv) > 2 else "خانة التجربة")
        print("" if t is None else t)
        return 0 if t is not None else 1
    if len(argv) < 3:
        print(__doc__)
        return 2
    spec = argv[2]
    to = float(argv[3]) if len(argv) > 3 else 8
    if cmd == "has":
        n = wait(spec, to)
        print("found" if n else "not found: " + spec)
        return 0 if n else 1
    if cmd == "tap":
        n = tap(spec, to)
        print(("tapped %s %s" % (spec, n.center)) if n else "not found: " + spec)
        return 0 if n else 1
    print("unknown command", cmd)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv))
