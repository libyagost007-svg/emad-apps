#!/usr/bin/env python3
"""مساعد اختبار الكيبورد «مِداد 2»: يقرأ ملفي الاختبار اللذين يكتبهما الكيبورد ويلمس المفاتيح والأدوات.

الكيبورد (kb/Keyboard.writeTest) يكتب في /sdcard/Android/data/ly.emad.midad/files/:
  keys.tsv   اسم<TAB>x<TAB>y لكل مفتاح ظاهر (مسافة، حذف، إدخال، تبديل اللغة، شفت، إيموجي، الرموز، الحروف…)
  state.tsv  panel / lang / theme / page / shift، وسطور sug كلمة x y، tool معرّف x y (و more، و keyboard للرجوع من اللوحة)،
             chip، grid معرّف x y (عند فتح «كل الأدوات»)، وأوضاع: one_handed split floating resize hide_bar ios_bar
             bottom_gap top_row quick_row incognito mute.
سطر الأوامر:
  kb.py keys م ر ح        kb.py hold ا [ms]      kb.py state      kb.py sug مرحبا      kb.py tool emoji
"""
import os
import sys
import time
import unicodedata

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ui  # noqa: E402

D = "/sdcard/Android/data/ly.emad.midad/files/"
MODES = ("one_handed", "split", "floating", "resize", "hide_bar", "ios_bar", "bottom_gap", "top_row", "quick_row", "incognito", "mute")


def nfc(s):
    return unicodedata.normalize("NFC", s or "")


_LOG_FLOOR = [0]


def _from_log(name):
    """The keyboard also logs each write as «MidadTest: keys|state <seq> <base64>»; used when the file can't be read."""
    import base64
    kind = name.split(".")[0]
    out = ui.run(["exec-out", "logcat -d -v raw -s MidadTest:I"], timeout=20, binary=True).decode("utf-8", "replace")
    best = None
    for line in out.splitlines():
        p = line.strip().split(" ")
        if len(p) >= 2 and p[0] == kind and p[1].isdigit() and int(p[1]) > _LOG_FLOOR[0]:
            best = p[2] if len(p) > 2 else ""
    if best is None:
        return ""
    try:
        return base64.b64decode(best).decode("utf-8", "replace")
    except Exception:
        return ""


def _log_seq():
    out = ui.run(["exec-out", "logcat -d -v raw -s MidadTest:I"], timeout=20, binary=True).decode("utf-8", "replace")
    seq = 0
    for line in out.splitlines():
        p = line.strip().split(" ")
        if len(p) >= 2 and p[1].isdigit():
            seq = max(seq, int(p[1]))
    return seq


def cat(name):
    t = ui.run(["exec-out", "cat " + D + name + " 2>/dev/null"], timeout=20, binary=True).decode("utf-8", "replace")
    return t if t.strip() else _from_log(name)


def mtime(name):
    o = ui.sh("stat -c %Y " + D + name + " 2>/dev/null").strip()
    return int(o) if o.isdigit() else 0


def device_now():
    o = ui.sh("date +%s").strip()
    return int(o) if o.isdigit() else 0


def reset():
    """Deletes both files so the next write proves the keyboard is alive now."""
    ui.sh("rm -f %skeys.tsv %sstate.tsv" % (D, D))
    _LOG_FLOOR[0] = _log_seq()


class State:
    def __init__(self, raw):
        self.raw = raw
        self.kv = {}
        self.sugs = []      # (word, x, y)
        self.tools = {}     # id -> (x, y)   (bar; 'more' = ⋯ grid button; 'keyboard' = back from a panel)
        self.grid = {}      # id -> (x, y)   (cells of «كل الأدوات»)
        self.chips = {}
        self.modes = {}
        for line in raw.splitlines():
            p = line.split("\t")
            if not p or not p[0]:
                continue
            k = p[0]
            try:
                if k == "sug" and len(p) >= 4:
                    self.sugs.append((nfc(p[1]), int(p[2]), int(p[3])))
                elif k in ("tool", "grid", "chip") and len(p) >= 4:
                    getattr(self, {"tool": "tools", "grid": "grid", "chip": "chips"}[k]).setdefault(p[1], (int(p[2]), int(p[3])))
                elif k in MODES and len(p) >= 2:
                    self.modes[k] = int(p[1]) if p[1].lstrip("-").isdigit() else p[1]
                elif len(p) >= 2:
                    self.kv.setdefault(k, nfc(p[1]))
            except ValueError:
                pass

    @property
    def ok(self):
        return "panel" in self.kv and "lang" in self.kv

    panel = property(lambda s: s.kv.get("panel"))
    lang = property(lambda s: s.kv.get("lang"))
    theme = property(lambda s: s.kv.get("theme"))
    page = property(lambda s: s.kv.get("page"))

    def sug(self, word):
        w = nfc(word)
        for s in self.sugs:
            if s[0] == w:
                return s
        return None

    def mode(self, m):
        return self.modes.get(m, 0)

    def __repr__(self):
        return "State(panel=%s lang=%s theme=%s page=%s sugs=%s tools=%s grid=%d modes=%s)" % (
            self.panel, self.lang, self.theme, self.page, [s[0] for s in self.sugs][:6], sorted(self.tools), len(self.grid),
            {k: v for k, v in self.modes.items() if v})


def state(tries=3):
    """Current state.tsv (re-read when caught half-written)."""
    s = State("")
    for _ in range(tries):
        s = State(cat("state.tsv"))
        if s.ok:
            return s
        time.sleep(0.25)
    return s


def wait_state(pred, timeout=6.0, step=0.3):
    """Polls state.tsv until pred(state) is true; returns that state or None."""
    end = time.time() + timeout
    while True:
        s = state()
        try:
            if s.ok and pred(s):
                return s
        except Exception:
            pass
        if time.time() > end:
            return None
        time.sleep(step)


def keys():
    """[(name, x, y)] of the visible keys."""
    out = []
    for line in cat("keys.tsv").splitlines():
        p = line.split("\t")
        if len(p) == 3:
            try:
                out.append((nfc(p[0]), int(p[1]), int(p[2])))
            except ValueError:
                pass
    return out


def keymap():
    m = {}
    for n, x, y in keys():
        m.setdefault(n, (x, y))
    return m


def find_key(name, m=None):
    m = m if m is not None else keymap()
    n = nfc(name)
    if n in m:
        return m[n]
    for k in (n.lower(), n.upper()):
        if k in m:
            return m[k]
    low = {k.lower(): v for k, v in m.items()}
    return low.get(n.lower())


def wait_key(name, timeout=3.0):
    end = time.time() + timeout
    while True:
        p = find_key(name)
        if p:
            return p
        if time.time() > end:
            return None
        time.sleep(0.25)


def geometry(ks=None):
    """Key area from keys.tsv: dict(top, bottom, left, right, pitch, minx, maxx). None when there are no keys."""
    ks = ks if ks is not None else keys()
    if not ks:
        return None
    ys = sorted(set(y for _, _, y in ks))
    rows = []
    for y in ys:
        if not rows or y - rows[-1] > 6:
            rows.append(y)
    pitch = min([b - a for a, b in zip(rows, rows[1:])] or [int(ui.dp(54))])
    xs = [x for _, x, _ in ks]
    return dict(top=rows[0] - pitch / 2.0, bottom=rows[-1] + pitch / 2.0, pitch=pitch, minx=min(xs), maxx=max(xs), rows=len(rows))


def tap(x, y):
    ui.tap_xy(x, y)


def hold(x, y, ms=900):
    ui.sh("input swipe %d %d %d %d %d" % (x, y, x, y, ms), timeout=ms / 1000 + 20)


def press(name, pause=0.35):
    """Taps the key named name (re-reads keys.tsv: shift and pages change the labels). False when missing."""
    p = wait_key(name, 2.5)
    if not p:
        print("   missing key %r; have: %s" % (name, " ".join(k for k, _, _ in keys()[:70])))
        return False
    tap(*p)
    time.sleep(pause)
    return True


def type_keys(names, pause=0.35):
    for n in names:
        if not press(n, pause):
            return False
    return True


def pick_sug(word, timeout=4.0):
    s = wait_state(lambda st: st.sug(word), timeout)
    if not s:
        return False
    w, x, y = s.sug(word)
    tap(x, y)
    time.sleep(0.4)
    return True


def tool_xy(tid, s=None):
    s = s or state()
    return s.tools.get(tid) or s.grid.get(tid)


def kb_shown():
    """True/False from the input method service (None when the dump says nothing we know)."""
    o = ui.sh("dumpsys input_method")
    for k in ("mInputShown=", "mIsInputViewShown=", "isInputViewShown="):
        i = o.find(k)
        if i >= 0:
            return o[i + len(k):i + len(k) + 4] == "true"
    return None


def main(argv):
    if len(argv) < 2:
        print(__doc__)
        return 2
    cmd = argv[1]
    if cmd == "keys":
        ok = type_keys(argv[2:])
        print("typed", len(argv) - 2 if ok else "FAILED")
        return 0 if ok else 1
    if cmd == "hold":
        p = find_key(argv[2])
        if not p:
            print("missing key", argv[2])
            return 1
        hold(p[0], p[1], int(argv[3]) if len(argv) > 3 else 900)
        print("held", argv[2])
        return 0
    if cmd == "state":
        print(cat("state.tsv"))
        return 0
    if cmd == "sug":
        ok = pick_sug(argv[2])
        print(("picked " if ok else "no suggestion ") + argv[2])
        return 0 if ok else 1
    if cmd == "tool":
        p = tool_xy(argv[2])
        if not p:
            print("no tool", argv[2])
            return 1
        tap(*p)
        print("tool", argv[2])
        return 0
    print("unknown command", cmd)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv))
