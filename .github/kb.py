#!/usr/bin/env python3
"""مساعد اختبار الكيبورد «مِداد 3.0»: يقرأ ملفات الاختبار ويلمس المفاتيح.

الكيبورد (kb/TestOut) يكتب في /sdcard/Android/data/ly.emad.midad/files/ بعد كل تغيير ظاهر (~50 ms):
  keys.tsv   سطر لكل مفتاح ظاهر: name \t cx \t cy \t w \t h \t id \t bg \t fg \t textPx \t label  (إحداثيات الشاشة)
  state.tsv  سطور «مفتاح قيمة»: panel lang page shift numrow design lens cursor popup… preview sug… effect long_ms preview_ms
             popup_ms langs keys_area، وسطور اللوحات: clip… clip_img… clip_count… clip_menu… clip_act… emoji… menu…
  dock_keys.tsv / dock_state.tsv  نفس الشكل لكيبورد التجربة في صفحات الإعدادات.
  editor.tsv  محرر الأزرار (app/EditorCanvas.testLines): id \t page \t row \t index \t cx \t cy \t w \t h لكل زر،
              emptyrow \t page \t row \t - \t … لكل صف فاضي، و newrow \t page \t - \t - \t … لشريط «+ صف جديد»
              (الصفوف والترتيب من 0، والصفوف الفاضية محسوبة، زي EditOps/Design).
  editor_state.tsv  page / selected / dirty / keys / rows / drag / warn… (app/KeyEditor.writeOut)
كل كتابة تُسجَّل أيضاً في logcat «MidadTest <kind> <seq> <base64>» (أو أجزاء <seq>.<i>/<n>) لما الملف ما يتقراش.
سطر الأوامر:  kb.py keys | state | dock | editor | type ض ص | hold ا [ms]
"""
import base64
import os
import sys
import time
import unicodedata

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ui  # noqa: E402

D = "/sdcard/Android/data/ly.emad.midad/files/"


def nfc(s):
    return unicodedata.normalize("NFC", s or "")


# ================================================================== reading the files
_LOG_FLOOR = {}


def _from_log(kind):
    """Newest complete «MidadTest <kind> <seq> <base64>» write in logcat ('' when none newer than the last reset)."""
    out = ui.run(["exec-out", "logcat -d -v raw -s MidadTest:I"], timeout=20, binary=True).decode("utf-8", "replace")
    parts = {}
    whole = {}
    floor = _LOG_FLOOR.get(kind, 0)
    for line in out.splitlines():
        p = line.strip().split(" ")
        if len(p) < 2 or p[0] != kind:
            continue
        seq = p[1]
        data = p[2] if len(p) > 2 else ""
        if seq.isdigit():
            whole[int(seq)] = data
        elif "." in seq and "/" in seq:
            try:
                s, rest = seq.split(".", 1)
                i, n = rest.split("/", 1)
                parts.setdefault(int(s), {})[int(i)] = (int(n), data)
            except ValueError:
                pass
    best, best_seq = None, floor
    for s, d in whole.items():
        if s > best_seq:
            best, best_seq = d, s
    for s, d in parts.items():
        n = next(iter(d.values()))[0]
        if s > best_seq and len(d) == n:
            best, best_seq = "".join(d[i][1] for i in range(1, n + 1)), s
    if best is None:
        return ""
    try:
        return base64.b64decode(best).decode("utf-8", "replace")
    except Exception:
        return ""


def _log_seq(kind):
    out = ui.run(["exec-out", "logcat -d -v raw -s MidadTest:I"], timeout=20, binary=True).decode("utf-8", "replace")
    seq = 0
    for line in out.splitlines():
        p = line.strip().split(" ")
        if len(p) >= 2 and p[0] == kind:
            s = p[1].split(".")[0]
            if s.isdigit():
                seq = max(seq, int(s))
    return seq


def cat(name):
    t = ui.run(["exec-out", "cat " + D + name + " 2>/dev/null"], timeout=20, binary=True).decode("utf-8", "replace")
    if t.strip():
        return t
    if name.endswith(".tsv") and name.split(".")[0] in ("keys", "state", "dock_keys", "dock_state", "editor", "editor_state"):
        return _from_log(name.split(".")[0])
    return ""


def mtime(name):
    o = ui.sh("stat -c %Y " + D + name + " 2>/dev/null").strip()
    return int(o) if o.isdigit() else 0


def reset(dock=False):
    """Deletes the keyboard's files so the next write proves it is alive now."""
    pre = "dock_" if dock else ""
    ui.sh("rm -f %s%skeys.tsv %s%sstate.tsv" % (D, pre, D, pre))
    for k in ("keys", "state"):
        _LOG_FLOOR[pre + k] = _log_seq(pre + k)


def reset_editor():
    ui.sh("rm -f %seditor.tsv %seditor_state.tsv" % (D, D))
    for k in ("editor", "editor_state"):
        _LOG_FLOOR[k] = _log_seq(k)


# ================================================================== keys
class Key:
    __slots__ = ("name", "cx", "cy", "w", "h", "id", "bg", "fg", "tp", "label", "hint")

    def __init__(self, p):
        self.name = nfc(p[0])
        self.cx, self.cy, self.w, self.h = int(p[1]), int(p[2]), int(p[3]), int(p[4])
        self.id = p[5]
        self.bg = int(p[6]) & 0xFFFFFFFF
        self.fg = int(p[7]) & 0xFFFFFFFF
        self.tp = int(p[8])
        self.label = nfc(p[9]) if len(p) > 9 else ""
        # 3.1: the corner symbol drawn on the key ("" = none shown)
        self.hint = "" if len(p) <= 10 or p[10] == "-" else nfc(p[10])

    @property
    def xy(self):
        return self.cx, self.cy

    @property
    def top(self):
        return self.cy - self.h / 2.0

    def __repr__(self):
        return "Key(%r %s @%d,%d %dx%d bg=%08X fg=%08X tp=%d label=%r)" % (self.name, self.id, self.cx, self.cy, self.w, self.h,
                                                                          self.bg, self.fg, self.tp, self.label)


def parse_keys(text):
    out = []
    for line in (text or "").splitlines():
        p = line.split("\t")
        if len(p) < 9:
            continue
        try:
            out.append(Key(p))
        except (ValueError, IndexError):
            pass
    return out


# 3.1.3: on the key editor page the big editing keyboard and the docked test keyboard take turns («جرّب الكتابة»):
# suite.py sets these to bring the one a check needs onto the screen first
HOOKS = {"dock": None, "editor": None}
_IN_HOOK = [False]


def _hook(name):
    f = HOOKS.get(name)
    if f is None or _IN_HOOK[0]:
        return
    _IN_HOOK[0] = True
    try:
        f()
    finally:
        _IN_HOOK[0] = False


def keys(dock=False):
    if dock:
        _hook("dock")
    return parse_keys(cat(("dock_" if dock else "") + "keys.tsv"))


def rows(ks):
    """Keys grouped into rows by their centre y (top row first), each row left to right."""
    out = []
    for k in sorted(ks, key=lambda k: (k.cy, k.cx)):
        if out and abs(out[-1][0].cy - k.cy) <= max(6, k.h * 0.35):
            out[-1].append(k)
        else:
            out.append([k])
    return [sorted(r, key=lambda k: k.cx) for r in out]


def names(row):
    return [k.name for k in row]


def by_name(ks, name):
    n = nfc(name)
    for k in ks:
        if k.name == n:
            return k
    low = n.lower()
    for k in ks:
        if k.name.lower() == low:
            return k
    return None


def by_id(ks, kid):
    for k in ks:
        if k.id == kid:
            return k
    return None


def row_of(ks, k):
    """Index of k's row in rows(ks) (-1 when missing)."""
    for i, r in enumerate(rows(ks)):
        if any(x.id == k.id for x in r):
            return i
    return -1


# ================================================================== state
class State:
    def __init__(self, raw):
        self.raw = raw or ""
        self.lines = []
        for line in self.raw.splitlines():
            if not line.strip():
                continue
            if "\t" in line and " " not in line.split("\t")[0]:
                k, _, rest = line.partition("\t")
            else:
                k, _, rest = line.partition(" ")
            self.lines.append((k.strip(), nfc(rest.strip())))
        self.kv = {}
        for k, v in self.lines:
            self.kv.setdefault(k, v)

    @property
    def ok(self):
        return "panel" in self.kv and "page" in self.kv

    def get(self, k, d=None):
        return self.kv.get(k, d)

    def all(self, k):
        return [v for kk, v in self.lines if kk == k]

    def int(self, k, d=None):
        v = self.kv.get(k)
        try:
            return int(v.split()[0])
        except (AttributeError, ValueError, IndexError):
            return d

    panel = property(lambda s: s.kv.get("panel"))
    lang = property(lambda s: s.kv.get("lang"))
    page = property(lambda s: s.kv.get("page"))
    shift = property(lambda s: s.int("shift"))
    cursor = property(lambda s: s.int("cursor"))
    lens = property(lambda s: s.int("lens", 0))

    @property
    def popup(self):
        """Choices of the open long-press list in order, or None."""
        for k, v in self.lines:
            if k == "popup":
                return v.split(" ") if v else []
        return None

    @property
    def sugs(self):
        """[(text, x, y)] in order; the text may hold spaces (phrases): x and y are the last two fields."""
        out = []
        for v in self.all("sug"):
            p = v.rsplit(" ", 2)
            if len(p) == 3:
                try:
                    out.append((p[0], int(p[1]), int(p[2])))
                except ValueError:
                    pass
        return out

    def sug(self, word):
        w = nfc(word)
        for s in self.sugs:
            if s[0] == w:
                return s
        return None

    def xy(self, k):
        """(x, y) of a line «k x y»."""
        v = self.kv.get(k)
        if not v:
            return None
        p = v.split()
        try:
            return int(p[0]), int(p[1])
        except (ValueError, IndexError):
            return None

    def named_xy(self, k):
        """{name: (x, y)} of lines «k name x y» (menu, emoji_cat, clip_act)."""
        out = {}
        for v in self.all(k):
            p = v.rsplit(" ", 2)
            if len(p) == 3:
                try:
                    out.setdefault(p[0], (int(p[1]), int(p[2])))
                except ValueError:
                    pass
        return out

    @property
    def clips(self):
        """[dict(i, x, y, pinned, latest, text)] of the clipboard rows on screen, top to bottom."""
        out = []
        for v in self.all("clip"):
            p = v.split(" ", 5)
            if len(p) >= 5:
                try:
                    out.append(dict(i=int(p[0]), x=int(p[1]), y=int(p[2]), pinned=p[3] == "1", latest=p[4] == "1",
                                    text=p[5] if len(p) > 5 else ""))
                except ValueError:
                    pass
        return sorted(out, key=lambda c: c["y"])

    def clip(self, text):
        for c in self.clips:
            if c["text"] == nfc(text):
                return c
        return None

    @property
    def clip_count(self):
        """(latest, pinned, rest, images) or None."""
        v = self.kv.get("clip_count")
        try:
            a = [int(x) for x in v.split()]
            return tuple(a[:4]) if len(a) >= 4 else None
        except (AttributeError, ValueError):
            return None

    def indexed_xy(self, k):
        """{int index: (x, y)} of lines «k i x y» (clip_img, clip_handle, clip_menu)."""
        out = {}
        for v in self.all(k):
            p = v.split()
            if len(p) >= 3:
                try:
                    out[int(p[0])] = (int(p[1]), int(p[2]))
                except ValueError:
                    pass
        return out

    @property
    def emojis(self):
        out = []
        for v in self.all("emoji"):
            p = v.rsplit(" ", 2)
            if len(p) == 3:
                try:
                    out.append((p[0], int(p[1]), int(p[2])))
                except ValueError:
                    pass
        return out

    @property
    def keys_area(self):
        v = self.kv.get("keys_area")
        try:
            a = [int(x) for x in v.split()]
            return tuple(a[:4])
        except (AttributeError, ValueError):
            return None

    def __repr__(self):
        return "State(panel=%s lang=%s page=%s shift=%s cursor=%s lens=%s popup=%s sugs=%s)" % (
            self.panel, self.lang, self.page, self.shift, self.cursor, self.lens, self.popup, [s[0] for s in self.sugs][:7])


def state(dock=False, tries=3):
    """Current state (re-read when caught half-written)."""
    s = State("")
    for _ in range(tries):
        s = State(cat(("dock_" if dock else "") + "state.tsv"))
        if s.ok:
            return s
        time.sleep(0.2)
    return s


def wait_state(pred, timeout=6.0, step=0.25, dock=False):
    """Polls the state until pred(state) is true; returns that state or None."""
    end = time.time() + timeout
    while True:
        s = state(dock)
        try:
            if s.ok and pred(s):
                return s
        except Exception:
            pass
        if time.time() > end:
            return None
        time.sleep(step)


def wait_keys(pred, timeout=6.0, step=0.3, dock=False):
    """Polls keys.tsv until pred(list of Key) is true; returns the list or None."""
    end = time.time() + timeout
    while True:
        ks = keys(dock)
        try:
            if ks and pred(ks):
                return ks
        except Exception:
            pass
        if time.time() > end:
            return None
        time.sleep(step)


# ================================================================== the key editor's files
class EKey:
    __slots__ = ("id", "page", "row", "index", "cx", "cy", "w", "h")

    def __init__(self, p):
        self.id = p[0]
        self.page = p[1]
        self.row = int(p[2]) if p[2].lstrip("-").isdigit() else -1
        self.index = int(p[3]) if p[3].lstrip("-").isdigit() else -1
        self.cx, self.cy = int(float(p[4])), int(float(p[5]))
        self.w, self.h = int(float(p[6])), int(float(p[7]))

    @property
    def rect(self):
        return (self.cx - self.w / 2.0, self.cy - self.h / 2.0, self.cx + self.w / 2.0, self.cy + self.h / 2.0)

    def __repr__(self):
        return "EKey(%s %s r%d i%d @%d,%d %dx%d)" % (self.id, self.page, self.row, self.index, self.cx, self.cy, self.w, self.h)


class EditorView:
    """editor.tsv + editor_state.tsv. keys = the real keys; emptyrows = the dashed «صف فاضي» places (a row with no key yet);
    newrows = the «+ صف جديد» strip of the page shown."""

    def __init__(self, text, st):
        self.keys = []
        self.newrows = []
        self.emptyrows = []
        self.dots = set()
        for line in (text or "").splitlines():
            p = line.split("\t")
            if len(p) == 2 and p[0] == "dot":
                self.dots.add(p[1])
                continue
            if len(p) < 8:
                continue
            try:
                e = EKey(p)
            except (ValueError, IndexError):
                continue
            if p[0] == "newrow":
                self.newrows.append(e)
            elif p[0] == "emptyrow":
                self.emptyrows.append(e)
            else:
                self.keys.append(e)
        self.state = {}
        self.warns = []
        for line in (st or "").splitlines():
            if not line.strip():
                continue
            k, _, v = line.replace("\t", " ").partition(" ")
            k, v = k.strip(), v.strip()
            if k == "warn":
                self.warns.append(nfc(v))
            self.state.setdefault(k, v)

    page = property(lambda s: s.state.get("page"))
    selected = property(lambda s: s.state.get("selected"))
    dirty = property(lambda s: s.state.get("dirty"))
    drag = property(lambda s: s.state.get("drag"))

    def key(self, kid):
        for k in self.keys:
            if k.id == kid:
                return k
        return None

    def on(self, page):
        return [k for k in self.keys if k.page == page]

    def row(self, page, r):
        return sorted([k for k in self.keys if k.page == page and k.row == r], key=lambda k: k.index)

    def nrows(self, page):
        """Rows of page, empty rows included (state «rows» when it is about this page, else from the lines)."""
        if self.page == page:
            try:
                return int(self.state.get("rows"))
            except (TypeError, ValueError):
                pass
        rs = [k.row for k in self.keys + self.emptyrows if k.page == page]
        return (max(rs) + 1) if rs else 0

    def nkeys(self):
        try:
            return int(self.state.get("keys"))
        except (TypeError, ValueError):
            return None

    def newrow(self, page):
        for n in self.newrows:
            if n.page == page:
                return n
        return None

    def emptyrow(self, page, r=None):
        for n in self.emptyrows:
            if n.page == page and (r is None or n.row == r):
                return n
        return None

    def rects(self):
        return [k.rect for k in self.keys] + [n.rect for n in self.emptyrows] + [n.rect for n in self.newrows]

    @property
    def ok(self):
        return bool(self.keys)

    def sig(self):
        return sorted((k.id, k.page, k.row, k.index, k.w) for k in self.keys)


def editor():
    _hook("editor")
    return EditorView(cat("editor.tsv"), cat("editor_state.tsv"))


def wait_editor(pred, timeout=6.0, step=0.3):
    end = time.time() + timeout
    while True:
        e = editor()
        try:
            if e.ok and pred(e):
                return e
        except Exception:
            pass
        if time.time() > end:
            return None
        time.sleep(step)


# ================================================================== touching keys
def tap(x, y):
    ui.tap_xy(x, y)


def hold(x, y, ms=900):
    ui.hold(x, y, ms)


def press(name, pause=0.3, dock=False, ks=None):
    """Taps the key named name (re-reads keys.tsv unless ks is given). False when missing."""
    ks = ks if ks is not None else keys(dock)
    k = by_name(ks, name)
    if k is None:
        time.sleep(0.4)
        ks = keys(dock)
        k = by_name(ks, name)
    if k is None:
        print("   missing key %r; have: %s" % (name, " ".join(x.name for x in ks[:80])), flush=True)
        return False
    tap(k.cx, k.cy)
    time.sleep(pause)
    return True


def char_key(c):
    return "مسافة" if c == " " else c


def type_text(s, pause=0.22, dock=False):
    """Types s key by key on the page shown (letters, digits shown on the page, and spaces). The key map is read again after
    every space (shift, page and suggestions may move nothing, but a reload may). False when a key is missing."""
    ks = keys(dock)
    for c in s:
        n = char_key(c)
        k = by_name(ks, n)
        if k is None:
            ks = keys(dock)
            k = by_name(ks, n)
        # just after focus moves from a code box to a text field, keys.tsv can still hold the number pad for a moment
        # (Android 17 stress run, 3.1.12): give the page up to 2 s to change before calling the key missing
        t_end = time.time() + 2.0
        while k is None and time.time() < t_end:
            time.sleep(0.25)
            ks = keys(dock)
            k = by_name(ks, n)
        if k is None:
            print("   missing key %r for %r; have: %s" % (n, s, " ".join(x.name for x in ks[:80])), flush=True)
            return False
        tap(k.cx, k.cy)
        time.sleep(pause)
        if c == " ":
            ks = keys(dock)
    return True


def pick_sug(word, timeout=5.0, dock=False):
    s = wait_state(lambda st: st.sug(word), timeout, dock=dock)
    if not s:
        return False
    w, x, y = s.sug(word)
    tap(x, y)
    time.sleep(0.4)
    return True


def unit_w(st=None, ks=None):
    """Width of one key unit in px (the keyboard width less its side padding, / 10)."""
    st = st or state()
    a = st.keys_area if st else None
    w = a[2] if a else ui.screen_size()[0]
    return (w - 2 * ui.dp(4)) / 10.0


def popup_xy(key, index, count, st=None):
    """Screen point over choice `index` of a long-press list of `count` choices opened on `key` (kb.Popups geometry: cells of
    max(34dp, 0.95 unit) laid left to right from above the key, clamped inside the screen; row 0 = nearest the key)."""
    W = ui.screen_size()[0]
    uw = unit_w(st)
    cell = max(ui.dp(34), uw * 0.95)
    pad, margin = ui.dp(5), ui.dp(4)
    fit = max(1, int((W - 2 * margin - 2 * pad) / cell))
    per = max(1, min(count, fit))
    row, col = divmod(index, per)
    bw = per * cell + 2 * pad
    left = key.cx - cell / 2.0 - pad
    left = max(margin, min(left, W - margin - bw))
    x = left + pad + (col + 0.5) * cell
    cell_h = min(key.h, ui.dp(54) * 1.05)
    y = key.top - ui.dp(4) - pad - (row + 0.5) * cell_h if row > 0 else key.cy
    return x, y


def long_slide(key, index, count, hold_ms, st=None, background=False):
    """Long-press key, slide to choice index, release (the release types the choice)."""
    tx, ty = popup_xy(key, index, count, st)
    steps = [("DOWN", key.cx, key.cy, hold_ms / 1000.0 + 0.35)]
    n = 5
    for i in range(1, n + 1):
        f = i / float(n)
        steps.append(("MOVE", key.cx + (tx - key.cx) * f, key.cy + (ty - key.cy) * f, 0.05))
    steps.append(("MOVE", tx, ty, 0.4))
    steps.append(("UP", tx, ty, 0))
    return ui.gesture(steps, background)


# ================================================================== CLI
def main(argv):
    if len(argv) < 2:
        print(__doc__)
        return 2
    cmd = argv[1]
    if cmd == "keys":
        for r in rows(keys("--dock" in argv)):
            print(" | ".join("%s(%s)" % (k.name, k.id) for k in r))
        return 0
    if cmd == "state":
        print(cat("state.tsv"))
        return 0
    if cmd == "dock":
        print(cat("dock_state.tsv"))
        for r in rows(keys(True)):
            print(" | ".join(k.name for k in r))
        return 0
    if cmd == "editor":
        e = editor()
        print(e.state)
        for k in e.keys:
            print(k)
        for n in e.newrows:
            print("newrow", n)
        return 0
    if cmd == "type":
        ok = type_text(" ".join(argv[2:]))
        print("typed" if ok else "FAILED")
        return 0 if ok else 1
    if cmd == "hold":
        k = by_name(keys(), argv[2])
        if not k:
            print("missing key", argv[2])
            return 1
        hold(k.cx, k.cy, int(argv[3]) if len(argv) > 3 else 900)
        print("held", argv[2])
        return 0
    print("unknown command", cmd)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv))
