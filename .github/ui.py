#!/usr/bin/env python3
"""مساعد الشاشة لاختبارات «مِداد 3.0» على المحاكي (adb + uiautomator).

يُستورد من suite.py، ويعمل أيضاً من سطر الأوامر:
  ui.py has  "نص" [مهلة]        ينجح إذا ظهر النص (نص أو وصف أو تلميح) على الشاشة
  ui.py tap  "desc:وصف" [مهلة]  يلمس عنصراً بوصفه (أو text:نص، أو hint:تلميح، أو ~جزء، أو نص/وصف مطابق)
  ui.py text                     يطبع نص الخانة المركّز عليها
  ui.py dump [--windows]         يطبع شجرة الشاشة
كل المقارنات بعد توحيد NFC وحذف علامات الاتجاه (RTL)، وكل انتظار يعيد المحاولة حتى المهلة.
"""
import glob
import os
import re
import struct
import subprocess
import sys
import time
import unicodedata
import xml.etree.ElementTree as ET

ADB = os.environ.get("ADB", "adb")
PKG = "ly.emad.midad"
OUT = os.environ.get("MIDAD_OUT", ".")
_BIDI = dict.fromkeys(map(ord, "\u200e\u200f\u061c\u202a\u202b\u202c\u202d\u202e\u2066\u2067\u2068\u2069\u200b\ufeff"), None)
# hints of the app's fields (app/*.java): a field whose text equals one of these is empty (an empty EditText reports its hint)
HINTS = {"جرّب الكتابة هنا…",            # LiveDock: the dock's test field (desc «حقل التجربة»)
         "جرّب مِداد هنا…",              # MainActivity home: the field typed by the real keyboard (desc «حقل تجربة الكيبورد»)
         "الاسم",                        # MainActivity.askName (desc «الاسم»)
         "حرف أو نص",                    # KeyEditor «إضافة زر» sheet (desc «نص الزر الجديد»)
         "حرف جديد",                     # KeyEditor long-press list (desc «حرف جديد للقائمة»)
         "الحرف",                        # KeyEditor key text (desc «نص الزر»)
         "مثلاً ! ولا @ (فاضي = بدون)",  # KeyEditor corner symbol (desc «الرمز في الزاوية»)
         "الحروف (مثلاً الس)",           # PhrasesPage (desc «الحروف»)
         "الجملة اللي تطلع"}             # PhrasesPage (desc «الجملة»)
DOCK_FIELD = "desc:حقل التجربة"     # LiveDock's field (its head row sits on top of the dock)
DOCK_KB = "desc:كيبورد التجربة"     # LiveDock's keyboard view


# ------------------------------------------------------------------ adb plumbing
def run(args, timeout=40, binary=False):
    """Runs adb with args (list). Returns stdout (str, or bytes when binary). Never raises on timeout."""
    try:
        r = subprocess.run([ADB] + list(args), capture_output=True, timeout=timeout)
    except subprocess.TimeoutExpired:
        return b"" if binary else ""
    except OSError:
        return b"" if binary else ""
    return r.stdout if binary else (r.stdout + r.stderr).decode("utf-8", "replace")


def sh(cmd, timeout=40):
    """adb shell <cmd>: cmd is one string parsed by the device shell."""
    return run(["shell", cmd], timeout=timeout)


def tap_xy(x, y):
    sh("input tap %d %d" % (int(x), int(y)))


def swipe(x1, y1, x2, y2, ms=400):
    sh("input swipe %d %d %d %d %d" % (int(x1), int(y1), int(x2), int(y2), int(ms)), timeout=ms / 1000 + 20)


def hold(x, y, ms):
    """A finger held still at (x, y) for ms (one `input swipe`: exact timing)."""
    swipe(x, y, x, y, ms)


def key(*codes):
    sh("input keyevent " + " ".join(str(c) for c in codes))


def gesture_cmd(steps):
    """Shell script for a precise touch: steps = [("DOWN"|"MOVE"|"UP", x, y, pause_s_after), ...]."""
    parts = []
    for a, x, y, pause in steps:
        parts.append("input motionevent %s %d %d" % (a, int(x), int(y)))
        if pause and pause > 0:
            parts.append("sleep %.2f" % pause)
    return "; ".join(parts)


def gesture(steps, background=False):
    """Runs the touch; background=True returns the Popen (read state while the finger is down; then finish(p))."""
    cmd = gesture_cmd(steps)
    if background:
        return subprocess.Popen([ADB, "shell", cmd], stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    return sh(cmd, timeout=60 + sum(s[3] or 0 for s in steps))


def finish(proc, timeout=60):
    try:
        return proc.communicate(timeout=timeout)[0].decode("utf-8", "replace")
    except Exception:
        try:
            proc.kill()
        except Exception:
            pass
        return ""


def gesture_failed(out):
    """True when `input motionevent` is not understood by this image."""
    o = (out or "").lower()
    return "unknown command" in o or "usage:" in o or "error:" in o or "exception" in o


def drag(x1, y1, x2, y2, hold_s=0.15, steps=8, end_hold=0.35):
    """Down at (x1,y1), a short hold, moves in `steps` steps to (x2,y2), a hold there, up."""
    seq = [("DOWN", x1, y1, hold_s)]
    for i in range(1, steps + 1):
        f = i / float(steps)
        seq.append(("MOVE", x1 + (x2 - x1) * f, y1 + (y2 - y1) * f, 0.02))
    seq.append(("MOVE", x2, y2, end_hold))
    seq.append(("UP", x2, y2, 0))
    return gesture(seq)


def text_input(s):
    """Types ASCII s into the focused field with `input text` (spaces as %s). False for non-ASCII text."""
    if any(ord(c) > 126 for c in s):
        return False
    esc = ""
    for c in s:
        if c == " ":
            esc += "%s"
        elif c.isalnum() or c in "._-+,@:/=":
            esc += c
        else:
            esc += "\\" + c
    sh("input text " + esc)
    return True


def norm(s):
    if s is None:
        return ""
    return re.sub(r"[ \t]+", " ", unicodedata.normalize("NFC", str(s)).translate(_BIDI)).strip()


def nfc(s):
    return unicodedata.normalize("NFC", s or "").translate(_BIDI)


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
    __slots__ = ("raw", "text", "desc", "cls", "rid", "pkg", "x1", "y1", "x2", "y2", "focused", "checked", "selected", "hint",
                 "scrollable", "checkable", "clickable", "enabled", "index")

    def __init__(self, a, index=0):
        self.raw = nfc(a.get("text", "") or "")
        self.text = norm(self.raw)
        self.desc = norm(a.get("content-desc", ""))
        self.hint = norm(a.get("hint", ""))
        self.cls = a.get("class", "")
        self.rid = a.get("resource-id", "")
        self.pkg = a.get("package", "")
        self.focused = a.get("focused") == "true"
        self.checked = a.get("checked") == "true"
        self.selected = a.get("selected") == "true"
        self.scrollable = a.get("scrollable") == "true"
        self.checkable = a.get("checkable") == "true"
        self.clickable = a.get("clickable") == "true"
        self.enabled = a.get("enabled") != "false"
        self.index = index
        m = re.match(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", a.get("bounds", ""))
        self.x1, self.y1, self.x2, self.y2 = (int(v) for v in m.groups()) if m else (0, 0, 0, 0)

    @property
    def visible(self):
        return self.x2 > self.x1 and self.y2 > self.y1

    @property
    def center(self):
        return (self.x1 + self.x2) // 2, (self.y1 + self.y2) // 2

    @property
    def area(self):
        return max(0, self.x2 - self.x1) * max(0, self.y2 - self.y1)

    @property
    def is_edit(self):
        return "EditText" in self.cls

    @property
    def rect(self):
        return (self.x1, self.y1, self.x2, self.y2)

    def __repr__(self):
        return "Node(%r, desc=%r, hint=%r, %s, [%d,%d][%d,%d])" % (self.text[:30], self.desc[:30], self.hint[:20],
                                                                  self.cls.split(".")[-1], self.x1, self.y1, self.x2, self.y2)


ANR_SEEN = []


def dump(windows=False, tries=4):
    """uiautomator XML of the screen ('' when it keeps failing). windows=True asks for every window, the keyboard's too."""
    flag = "--windows " if windows else ""
    for i in range(tries):
        x = run(["exec-out", "uiautomator dump %s/sdcard/midad-u.xml >/dev/null 2>&1; cat /sdcard/midad-u.xml; rm -f /sdcard/midad-u.xml" % flag],
                timeout=30, binary=True).decode("utf-8", "replace")
        if "<hierarchy" in x:
            x = x[x.index("<"):]
            if _handle_system_dialogs(x):
                continue
            return x
        time.sleep(0.6 + 0.4 * i)
    return ""


def _handle_system_dialogs(x):
    """«isn't responding» dialogs: ours is recorded (the suite fails on it), any other is dismissed with Wait.
    True when a dialog was dismissed (dump again)."""
    if "responding" not in x and "لا يستجيب" not in x:
        return False
    found = False
    ours = False
    for n in nodes(x):
        if "isn't responding" in n.text or "isn’t responding" in n.text or "لا يستجيب" in n.text:
            found = True
            ours = "مِداد" in n.text or "مداد" in n.text or "Midad" in n.text or PKG in n.text
            break
    if not found:
        return False
    ANR_SEEN.append("ours" if ours else "other")
    for n in nodes(x):
        if n.text in ("Wait", "انتظار") and n.visible:
            tap_xy(*n.center)
            time.sleep(1)
            return True
    return False


def _unesc(v):
    return (v.replace("&quot;", '"').replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">")
            .replace("&#10;", "\n").replace("&#13;", "\r").replace("&amp;", "&"))


def nodes(x):
    out = []
    if not x:
        return out
    try:
        root = ET.fromstring(x.encode("utf-8"))
        for i, el in enumerate(root.iter("node")):
            out.append(Node(el.attrib, i))
    except ET.ParseError:
        for i, m in enumerate(re.finditer(r"<node ([^>]*)>", x)):
            a = dict((k, _unesc(v)) for k, v in re.findall(r'([\w-]+)="([^"]*)"', m.group(1)))
            out.append(Node(a, i))
    return out


def match(n, spec):
    """spec: desc:X (description equals), text:X (text equals), hint:X (hint equals), ~X (text, description or hint contains),
    X (text or description equals)."""
    if spec.startswith("desc:"):
        return n.desc == norm(spec[5:])
    if spec.startswith("text:"):
        return n.text == norm(spec[5:])
    if spec.startswith("hint:"):
        v = norm(spec[5:])
        return n.hint == v or (n.is_edit and n.text == v)
    if spec.startswith("~"):
        v = norm(spec[1:])
        return bool(v) and (v in n.text or v in n.desc or v in n.hint)
    v = norm(spec)
    return n.text == v or n.desc == v


def find(spec, x=None, windows=False, pkg=None):
    """Smallest visible on-screen node matching spec (the label itself rather than a big container)."""
    x = x if x is not None else dump(windows)
    best = None
    w, h = screen_size()
    for n in nodes(x):
        if not (match(n, spec) and n.visible):
            continue
        if pkg and n.pkg != pkg:
            continue
        cx, cy = n.center
        if not (0 <= cx < w and 0 <= cy < h):
            continue
        if best is None or n.area < best.area:
            best = n
    return best


def find_any(specs, x=None, windows=False):
    """First of specs found (in the order given) → (spec, node), else (None, None)."""
    x = x if x is not None else dump(windows)
    for s in specs:
        n = find(s, x)
        if n:
            return s, n
    return None, None


def find_all(spec, x):
    return [n for n in nodes(x) if match(n, spec) and n.visible]


def save_dump(tag, x=None):
    """Keeps the screen (dump-NN-tag.xml + .png) for review after a failure."""
    n = len(glob.glob(os.path.join(OUT, "dump-*.xml"))) + 1
    base = os.path.join(OUT, "dump-%02d-%s" % (n, re.sub(r"[^\w.-]+", "_", tag)[:40]))
    if x is None:
        x = dump(windows=True) or dump()
    try:
        with open(base + ".xml", "w", encoding="utf-8") as f:
            f.write("<!-- %s -->\n%s" % (tag.replace("--", "-"), x))
    except OSError:
        pass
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
        time.sleep(0.4)


def wait_any(specs, timeout=8.0, windows=False):
    """Polls until one of specs shows → (spec, node), else (None, None)."""
    end = time.time() + timeout
    while True:
        s, n = find_any(specs, None, windows)
        if n:
            return s, n
        if time.time() > end:
            return None, None
        time.sleep(0.4)


def wait_gone(spec, timeout=6.0, windows=False):
    end = time.time() + timeout
    while time.time() < end:
        if not find(spec, dump(windows)):
            return True
        time.sleep(0.4)
    return False


# ------------------------------------------------------------------ scrolling without touching keys
def dock_top(x):
    """Top y of the live dock (its field row, or its keyboard when the row is not found), or None when no dock shows."""
    ys = []
    for spec in (DOCK_FIELD, DOCK_KB):
        n = find(spec, x)
        if n:
            ys.append(n.y1 - (int(dp(10)) if spec == DOCK_FIELD else 0))
    return min(ys) if ys else None

SCROLL_DEPTH = [0]  # down-scrolls not yet undone (pages scroll back to the top only when needed)


def _scroller(x):
    """The biggest scrollable node of our app on screen (the settings page's list), or None."""
    best = None
    for n in nodes(x):
        if n.scrollable and n.visible and n.pkg == PKG and (best is None or n.area > best.area):
            best = n
    return best


def scroll(down=True, avoid=(), frac=0.42, x=None):
    """Scrolls the page's list without starting on a forbidden rectangle (avoid = [(x1,y1,x2,y2)], e.g. the editor canvas keys)
    or on the docked test keyboard. Returns False when there is no safe place to swipe."""
    x = x if x is not None else dump()
    sc = _scroller(x)
    w, h = screen_size()
    if sc is None:
        top, bot, left, right = int(h * 0.15), int(h * 0.80), 0, w
    else:
        top, bot, left, right = sc.y1, sc.y2, sc.x1, sc.x2
    rects = list(avoid)
    dt = dock_top(x)
    if dt is not None:
        rects.append((0, dt, w, h))
        bot = min(bot, dt)
    span = bot - top
    if span < dp(80):
        return False
    xs = [right - dp(12), (left + right) // 2, left + dp(12)]

    def free(px, py):
        return all(not (r[0] - 6 <= px <= r[2] + 6 and r[1] - 6 <= py <= r[3] + 6) for r in rects)

    fr = (0.85, 0.75, 0.65, 0.55, 0.45, 0.35) if down else (0.15, 0.25, 0.35, 0.45, 0.55, 0.65)
    for px in xs:
        for f in fr:
            py = top + span * f
            if not free(px, py):
                continue
            dist = span * frac
            ey = py - dist if down else py + dist
            ey = max(top + 4, min(bot - 4, ey))
            if abs(ey - py) < dp(40):
                continue
            swipe(px, py, px, ey, 450)
            time.sleep(0.5)
            SCROLL_DEPTH[0] = SCROLL_DEPTH[0] + 1 if down else max(0, SCROLL_DEPTH[0] - 1)
            return True
    return False


def tap(spec, timeout=8.0, scrolls=0, windows=False, save=True, avoid=()):
    """Taps the node matching spec, scrolling down up to `scrolls` times (then back up as many) to find it. Returns the node."""
    for i in range(2 * scrolls + 1):
        n = wait(spec, timeout if i == 0 else 1.2, windows, save=False)
        if n:
            tap_xy(*n.center)
            return n
        if i < scrolls:
            scroll(True, avoid)
        elif i < 2 * scrolls:
            scroll(False, avoid)
    if save:
        save_dump("tap-" + spec)
    return None


def tap_any(specs, timeout=6.0, scrolls=0, avoid=()):
    """Taps the first of specs that shows → the spec, or None."""
    for i in range(2 * scrolls + 1):
        s, n = wait_any(specs, timeout if i == 0 else 1.2)
        if n:
            tap_xy(*n.center)
            return s
        if i < scrolls:
            scroll(True, avoid)
        elif i < 2 * scrolls:
            scroll(False, avoid)
    return None


def scroll_top(avoid=(), times=4, force=False):
    """Back to the top of the page: only as far as this run scrolled down (or `times` when force)."""
    n = times if force else min(times, SCROLL_DEPTH[0] + (1 if SCROLL_DEPTH[0] else 0))
    for _ in range(n):
        if not scroll(False, avoid, frac=0.7):
            break
    SCROLL_DEPTH[0] = 0


# ------------------------------------------------------------------ fields
def focused_edit(x=None):
    """The focused EditText on screen (None when none is focused)."""
    x = x if x is not None else dump()
    best = None
    for n in nodes(x):
        if n.is_edit and n.visible and n.focused:
            best = n
    return best


def edit_text(n):
    """Text of an EditText node, '' when it only shows its hint."""
    if n is None:
        return None
    if norm(n.raw) in HINTS or (n.hint and n.text == n.hint):
        return ""
    return n.raw


def shot(path):
    png = run(["exec-out", "screencap", "-p"], timeout=30, binary=True)
    if png and png[:4] == b"\x89PNG":
        try:
            with open(path, "wb") as f:
                f.write(png)
        except OSError:
            return False
        return True
    return False


class Raw:
    """A raw screen capture (RGBA) for pixel checks."""

    def __init__(self, data):
        self.ok = False
        self.w = self.h = 0
        self.px = b""
        if not data or len(data) < 16:
            return
        w, h = struct.unpack("<II", data[:8])
        if w <= 0 or h <= 0 or w > 10000 or h > 10000:
            return
        head = len(data) - w * h * 4
        if head not in (12, 16):
            return
        self.w, self.h, self.px, self.ok = w, h, data[head:], True

    def rgb(self, x, y):
        x, y = int(x), int(y)
        if not self.ok or not (0 <= x < self.w and 0 <= y < self.h):
            return None
        i = (y * self.w + x) * 4
        return tuple(self.px[i:i + 3])

    def region(self, y1, y2):
        y1, y2 = max(0, int(y1)), min(self.h, int(y2))
        return self.px[y1 * self.w * 4:y2 * self.w * 4]


def raw_screen():
    return Raw(run(["exec-out", "screencap"], timeout=40, binary=True))


def focus():
    """Focused window, e.g. 'ly.emad.midad/ly.emad.midad.app.MainActivity'."""
    o = sh("dumpsys window | grep -E 'mCurrentFocus=' | head -1")
    m = re.search(r"mCurrentFocus=Window\{\S+ \S+ ([^}]+)\}", o)
    return m.group(1).strip() if m else o.strip()


def ime_shown():
    """True/False from the input method service (None when the dump says nothing we know)."""
    o = sh("dumpsys input_method")
    for k in ("mInputShown=", "mIsInputViewShown=", "isInputViewShown="):
        i = o.find(k)
        if i >= 0:
            return o[i + len(k):i + len(k) + 4] == "true"
    return None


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
        t = edit_text(focused_edit())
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
