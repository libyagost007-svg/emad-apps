#!/usr/bin/env python3
"""اختبارات «مِداد 3.0» على محاكي أندرويد 14 (تُشغَّل من smoke.sh).

كل ميزة طلبها عماد تُجرَّب من أولها لآخرها عبر adb: التثبيت والتفعيل، صفحات الإعدادات وكيبورد التجربة، الترتيب الافتراضي
(صورته)، الكتابة، المنبثق ورموز الزوايا، التشكيل، المسافة (تبديل اللغة، العدسة)، الرموز ولوحة الأرقام، صف الأرقام،
الاقتراحات (العدد، الاختصارات، الليبي، التصحيح، التوقع اللي يتعلم)، محرر الأزرار بالتفصيل، الحفظ والإعدادات المحفوظة،
أزرار النسخ واللصق والقائمة، الحافظة، الإيموجي، الثيمات، السرعات والتأثيرات، زر الترجمة العايم، ثم فحص التداخل على تصميم
معدّل بقوة، ومراقبة الانهيارات. كل فحص يطبع PASS: أو FAIL: (وWARN: للملاحظات)، وفي النهاية «ALL TESTS PASSED» إن لم يفشل شيء.
الصور shot-NNN-*.png وملفات dump-* تُحفظ للمراجعة.
"""
import json
import os
import re
import sys
import tempfile
import time
import traceback
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import ui  # noqa: E402
import kb  # noqa: E402

PKG = "ly.emad.midad"
IME = PKG + "/.MidadIME"
MAIN = PKG + "/.app.MainActivity"
PREFS_XML = "/data/data/%s/shared_prefs/midad3.xml" % PKG
START = time.time()
BUDGET = float(os.environ.get("MIDAD_BUDGET", 42 * 60))

PAGES = ["fx", "themes", "style", "editor", "typing", "phrases", "clipboard", "emoji", "motion", "languages", "translate", "feedback", "profiles"]
# the app's own labels (app/MainActivity.java, LiveDock.java, KeyEditor.java, Pages.java …): every lookup below matches them exactly
DOCK = "desc:لوحة التجربة"            # LiveDock: the live test keyboard view
DOCK_FIELD = "desc:حقل التجربة"         # LiveDock: its test field (hint DOCK_HINT)
DOCK_HINT = "جرّب الكتابة هنا…"
HOME_FIELD = "desc:حقل تجربة لوحة المفاتيح"  # MainActivity home: the field typed by the real keyboard (hint «جرّب مِداد هنا…»)
SAVE = ["desc:حفظ الإعدادات"]            # top bar «حفظ» (selected while something is unsaved)
UNSAVED = r"^(\d+) تعديل غير محفوظ$"      # top bar count (desc = text), GONE when nothing is unsaved
SHEET = "~حفظ التعديلات"               # askSave sheet title «هل تريد حفظ التعديلات؟»
SAVE_OVER = "~احفظ على"                 # «احفظ على «<in use>»»
SAVE_NEW = "text:احفظ باسم جديد"
DISCARD = "text:تجاهل"
NAME_FIELD = "desc:الاسم"               # askName field; its buttons «احفظ» / «رجوع»
PAGE_NAMES = {"numrow": "صف الأرقام", "ar": "العربية", "en": "English", "sym1": "الرموز 1", "sym2": "الرموز 2",
              "sym3": "الرموز 3", "numpad": "لوحة الأرقام"}
HARAKAT = "ّ َ ُ ِ ْ ً ٌ ٍ".split(" ")  # 3.1: shadda first, no tatweel
PHRASE = "السلام عليكم ورحمة الله وبركاته"
DEFAULT_ROWS = [
    ["1", "2", "3", "4", "5", "6", "7", "8", "9", "0"],
    ["ض", "ص", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج"],
    ["ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك"],
    ["ظ", "ط", "ذ", "د", "ز", "ر", "و", "ة", "ث", "حذف"],
    ["الرموز", "التشكيل", "-", "المد", "مسافة", ".", "؟", "إدخال"],
]
NUMPAD_ROWS = [["1", "2", "3", "حذف"], ["4", "5", "6", "."], ["7", "8", "9", "إدخال"], ["الحروف", "0", "،", "مسافة"]]
CMD_KEYS = ["نسخ", "لصق", "قص", "تحديد الكل", "تحديد كلمة", "الحافظة", "الرموز التعبيرية", "تبديل اللغة"]

# what the run learns as it goes (ids of the default keys, the heavy design's choices)
DEF = {}          # name → id of the default Arabic page keys (+ "sym1:الحروف")
HEAVY = {}        # facts of the heavily edited design (colours, ratio, new key text, …)
DEFAULTS = {}     # default speeds read from the state

# ====================================================================== results
FAILS, WARNS = [], []
NPASS = [0]
SHOTS = [0]


def say(msg):
    print(msg, flush=True)


def ok(name):
    NPASS[0] += 1
    say("PASS: " + name)


def bad(name, detail=""):
    FAILS.append(name)
    say("FAIL: " + name + (("  [" + str(detail)[:400] + "]") if detail else ""))


def warn(name):
    WARNS.append(name)
    say("WARN: " + name)


def check(cond, name, detail=""):
    if cond:
        ok(name)
    else:
        bad(name, detail)
    return bool(cond)


def shot(name):
    SHOTS[0] += 1
    p = "shot-%03d-%s.png" % (SHOTS[0], re.sub(r"[^\w.-]+", "_", name)[:48])
    if not ui.shot(p):
        warn("screenshot failed: " + name)


def elapsed():
    return "%dm%02ds" % divmod(int(time.time() - START), 60)


def left():
    return BUDGET - (time.time() - START)


# ====================================================================== crash watch
class Crashes:
    seen = set()
    log = []

    @classmethod
    def new(cls):
        """New crash / native crash / ANR blocks of our package since the last call."""
        out = ui.sh("logcat -d -b crash -v threadtime; echo '=====ANR'; logcat -d -b system -v threadtime 'ActivityManager:E' '*:S'", timeout=40)
        lines = out.splitlines()
        found = []
        for i, line in enumerate(lines):
            key = None
            if "FATAL EXCEPTION" in line and any(("Process: " + PKG) in l for l in lines[i + 1:i + 4]):
                key = line
            elif (">>> " + PKG + " <<<") in line or (">>> " + PKG + ":") in line:
                key = line
            elif ("ANR in " + PKG) in line:
                key = line
            if key and key not in cls.seen:
                cls.seen.add(key)
                block = "\n".join(lines[i:i + 30])
                found.append(block)
                cls.log.append(block)
        return found


def no_crash(name):
    c = Crashes.new()
    if c:
        bad(name + " — app crashed", c[0].splitlines()[0])
        for b in c:
            say(b)
        ui.save_dump("crash-" + name)
        return False
    return True


# ====================================================================== settings file (adb root)
ROOTED = [False]


def read_prefs_xml():
    t = ui.run(["exec-out", "cat " + PREFS_XML + " 2>/dev/null"], timeout=20, binary=True).decode("utf-8", "replace")
    return t if "<map" in t else ""


def prefs():
    """{key: value} of the saved settings (bool/int/str)."""
    return parse_prefs(read_prefs_xml())


def parse_prefs(x):
    out = {}
    if not x:
        return out
    try:
        root = ET.fromstring(x.encode("utf-8"))
    except ET.ParseError:
        return out
    for el in root:
        n = el.get("name")
        if el.tag == "boolean":
            out[n] = el.get("value") == "true"
        elif el.tag in ("int", "long"):
            try:
                out[n] = int(el.get("value"))
            except (TypeError, ValueError):
                pass
        elif el.tag == "string":
            out[n] = el.text or ""
    return out


class LongV(int):
    """A value written as <long> (raw keys the app keeps with putLong, like clip_used_shot)."""


def with_prefs(xml, vals):
    """settings XML with vals set (bool → <boolean>, LongV → <long>, int → <int>, str → <string>, None → removed)."""
    from xml.sax.saxutils import escape, quoteattr
    if not xml or "<map" not in xml:
        xml = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n</map>\n"
    if "<map />" in xml:
        xml = xml.replace("<map />", "<map>\n</map>")
    for k, v in vals.items():
        xml = re.sub(r'\s*<(boolean|int|long|float|string|set)\s+name="%s"(?:[^>]*/>|.*?</\1>)' % re.escape(k), "", xml, flags=re.S)
        if v is None:
            continue
        if isinstance(v, bool):
            line = '    <boolean name=%s value="%s" />' % (quoteattr(k), "true" if v else "false")
        elif isinstance(v, LongV):
            line = '    <long name=%s value="%d" />' % (quoteattr(k), v)
        elif isinstance(v, int):
            line = '    <int name=%s value="%d" />' % (quoteattr(k), v)
        else:
            line = '    <string name=%s>%s</string>' % (quoteattr(k), escape(str(v)))
        xml = xml.replace("</map>", line + "\n</map>", 1)
    return xml


def set_prefs(vals, why=""):
    """Writes settings straight into midad3.xml (the app is stopped first so it can't overwrite them; learned words and the
    clipboard are given time to reach their files), then makes «مِداد» the keyboard again. True when the file reads back."""
    if not ROOTED[0]:
        bad("set settings %s (%s): needs adb root" % (sorted(vals), why))
        return False
    time.sleep(2.6)  # learn.json / clip.json are written ~2 s after the last change
    ui.sh("am force-stop " + PKG)
    time.sleep(0.5)
    xml = with_prefs(read_prefs_xml(), vals)
    fd, tmp = tempfile.mkstemp(suffix=".xml")
    with os.fdopen(fd, "w", encoding="utf-8") as fh:
        fh.write(xml)
    ui.run(["push", tmp, "/data/local/tmp/midad3.xml"], timeout=30)
    os.unlink(tmp)
    ui.sh("mkdir -p /data/data/%s/shared_prefs; cp /data/local/tmp/midad3.xml %s; "
          "chown $(stat -c %%u:%%g /data/data/%s) /data/data/%s/shared_prefs %s; chmod 771 /data/data/%s/shared_prefs; "
          "chmod 660 %s; restorecon -R /data/data/%s/shared_prefs; rm -f /data/local/tmp/midad3.xml"
          % (PKG, PREFS_XML, PKG, PKG, PREFS_XML, PKG, PREFS_XML, PKG))
    back = read_prefs_xml()
    ui.sh("ime enable " + IME)
    ui.sh("ime set " + IME)
    time.sleep(0.8)
    FIELD["opened"] = False
    good = back.strip() == xml.strip()
    if not good:
        bad("settings written for %s" % why, "read back differs")
    return good


def design_json():
    v = prefs().get("design") or ""
    try:
        return json.loads(v) if v.strip() else None
    except ValueError:
        return None


def design_rows(page="ar"):
    """[[id, …], …] of a page in the saved design (None when the default design is in use)."""
    d = design_json()
    if not d:
        return None
    try:
        return [[k.get("id") for k in r] for r in d["pages"][page]]
    except (KeyError, TypeError):
        return None


def design_key(kid):
    d = design_json()
    if not d:
        return None
    for p in d.get("pages", {}).values():
        for r in p:
            for k in r:
                if k.get("id") == kid:
                    return k
    return None


# ====================================================================== device helpers
def am_start(extra="", clear=True):
    FIELD["opened"] = False
    if "--es page" not in extra:
        ED_PAGE[0] = False
    ui.SCROLL_DEPTH[0] = 0
    flags = " -f 0x10008000" if clear else ""
    return ui.sh("am start -W -n %s%s %s" % (MAIN, flags, extra), timeout=40)


ED_PAGE = [False]


def open_page(pid):
    """Opens a settings page by its deep link; True when its «حفظ» bar shows."""
    ED_PAGE[0] = pid == "editor"
    am_start("--es page " + pid)
    s, n = ui.wait_any(SAVE + [DOCK], 10)
    return n is not None


def type_into(spec, text, label):
    """Types ASCII text into the focused field spec with `input text`, once the phone keyboard is up (keys injected while
    it is still opening can be dropped). Reads the field back; one more try (with a WARN saying so) when it came back
    without the text. True when the field holds it."""
    for _ in range(10):
        if ui.ime_shown():
            break
        time.sleep(0.3)
    time.sleep(0.4)
    for attempt in range(2):
        ui.sh("input keycombination 113 29; input keyevent 67")
        ui.text_input(text)
        time.sleep(0.6)
        n = ui.find(spec)
        got = ui.edit_text(n) if n is not None else None
        if got == text:
            if attempt:
                bad("%s: the field lost the focus when the phone keyboard opened (the 2nd tap worked)" % label)
            else:
                ok("%s: the tapped field keeps the focus when the phone keyboard opens, and takes the text" % label)
            return True
        foc = n is not None and getattr(n, "focused", None)
        trail = [l.split("MidadFocus", 1)[-1].strip(" :") for l in ui.sh("logcat -d -s MidadFocus:I").splitlines()
                 if "MidadFocus" in l][-4:]
        warn("%s: after typing %r the field holds %r (keyboard shown %r, focused %r; focus moves: %s)"
             % (label, text, got, ui.ime_shown(), foc, " | ".join(trail)))
        if n is not None and not foc:
            n = settled(spec, n)
            ui.tap_xy(*n.center)
            time.sleep(0.6)
    return False


def hide_ime():
    """Hides the real keyboard if it shows (Back only then, so the page is not left)."""
    if ui.ime_shown():
        ui.key(4)
        time.sleep(0.6)


def leave_page():
    """Back out of a settings page with unsaved edits: True when the «حفظ / تجاهل» question shows (a panel or sheet of the
    page may take the first Back)."""
    hide_ime()
    for _ in range(2):
        ui.key(4)
        s, n = ui.wait_any([DISCARD, SHEET], 3)
        if n is not None:
            return True
        if PKG not in ui.focus():
            return False
    return False


def sheet_tap(label, timeout=3.0):
    """Taps «label» in the app's bottom sheet. The sheet is drawn over the page, and the page under it can have a chip with the
    same words (the key card's «قائمة التحديد والنسخ»): ui.find takes the smallest match, the chip, and the tap then lands on
    whatever sheet row is over it. So: the match drawn last (on top), once two dumps agree it stopped sliding up."""
    spec = "text:" + label
    end = time.time() + timeout
    prev = None
    while time.time() < end:
        ms = [n for n in ui.nodes(ui.dump()) if ui.match(n, spec) and n.visible]
        if ms:
            n = max(ms, key=lambda m: m.index)
            if prev is not None and (prev.x1, prev.y1, prev.x2, prev.y2) == (n.x1, n.y1, n.x2, n.y2):
                ui.tap_xy(*n.center)
                return n
            prev = n
        time.sleep(0.3)
    if prev is not None:  # still moving at the end: tap where it was last seen
        ui.tap_xy(*prev.center)
    return prev


def sheet_yes(label, timeout=3.0):
    """Taps the yes item of the app's confirm sheet (MainActivity.confirm: «<label>» and «رجوع»). True when it showed."""
    n = sheet_tap(label, timeout)
    if n:
        time.sleep(0.6)
    return n is not None


def save_state(x=None):
    """(unsaved count shown in the top bar or 0, «حفظ» selected)."""
    x = x if x is not None else ui.dump()
    cnt = 0
    for nd in ui.nodes(x):
        m = re.match(UNSAVED, nd.desc) or re.match(UNSAVED, nd.text)
        if m and nd.visible:
            cnt = int(m.group(1))
    sv = ui.find(SAVE[0], x)
    return cnt, bool(sv and sv.selected)


def find_scrolling(spec, scrolls=5, avoid=(), min_h=None):
    """The node of spec scrolled into the page's view (down up to `scrolls` times, then back up as far). Pages scroll inside
    their ScrollView above the dock, so a node shown here is never under the dock. None when it never shows."""
    min_h = ui.dp(14) if min_h is None else min_h
    for i in range(2 * scrolls + 1):
        x = ui.dump()
        n = ui.find(spec, x)
        if n and n.y2 - n.y1 >= min_h:
            return n
        if i < scrolls:
            if not ui.scroll(True, avoid, x=x):
                time.sleep(0.6)  # a page still moving can leave no safe place to swipe for a moment: try once more
                if not ui.scroll(True, avoid):
                    break
        elif i < 2 * scrolls:
            ui.scroll(False, avoid, x=x)
    return None


def settled(spec, n, tries=4):
    """The node again once the page stopped moving: a tap on a ScrollView that is still flinging only stops the fling (the
    field under the finger never gets it), so wait until two dumps agree on where the node is."""
    for _ in range(tries):
        time.sleep(0.35)
        m = ui.find(spec, ui.dump())
        if m is None:
            return n
        if (m.x1, m.y1, m.x2, m.y2) == (n.x1, n.y1, n.x2, n.y2):
            return m
        n = m
    return n


def tap_scrolling(spec, scrolls=5, avoid=(), pause=0.6):
    n = find_scrolling(spec, scrolls, avoid)
    if n:
        n = settled(spec, n)
        ui.tap_xy(*n.center)
        time.sleep(pause)
    return n


# ---------------------------------------------------------------------- the real keyboard on a plain field
FIELD = {"mode": None, "sig": None, "opened": False}


def _edits(x):
    return [n for n in ui.nodes(x) if n.is_edit and n.visible]


def _sig(n):
    return (n.rid, n.hint, n.desc)


def _wait_real_kb(timeout=7.0):
    ks = kb.wait_keys(lambda ks: kb.by_name(ks, "مسافة") is not None or len(ks) > 10, timeout)
    if not ks:
        return None
    return kb.wait_state(lambda s: s.panel == "keyboard", 3)


def _try_field(n):
    kb.reset()
    ui.tap_xy(*n.center)
    st = _wait_real_kb()
    if st and ui.ime_shown() is not False:
        return st
    return None


def open_field(clear=True):
    """Brings a plain text field up with the real keyboard «مِداد» (the app's own field on the main screen; another app's field
    when that one is not typed by the real keyboard). Returns kb.State or None."""
    for mode in ([FIELD["mode"]] if FIELD["mode"] else ["app", "contacts"]):
        if mode == "app":
            am_start()
            time.sleep(1.2)
            x = ui.dump()
            eds = [n for n in _edits(x) if n.pkg == PKG]
            if FIELD["sig"]:
                eds.sort(key=lambda n: 0 if _sig(n) == FIELD["sig"] else 1)
            else:  # the home screen's own field first (desc «حقل تجربة لوحة المفاتيح»), never the dock's field
                eds.sort(key=lambda n: (0 if ui.match(n, HOME_FIELD) else 2 if ui.match(n, DOCK_FIELD) else 1, n.y1))
            for n in eds:
                st = _try_field(n)
                if st:
                    if FIELD["mode"] is None:
                        say("   test field: the app's own (%r hint=%r desc=%r)" % (n.rid, n.hint, n.desc))
                    FIELD["mode"], FIELD["sig"] = "app", _sig(n)
                    break
            else:
                st = None
        else:
            ui.sh("am start -W -a android.intent.action.INSERT -t vnd.android.cursor.dir/contact", timeout=30)
            time.sleep(2.5)
            x = ui.dump()
            st = None
            for n in _edits(x)[:3]:
                st = _try_field(n)
                if st:
                    if FIELD["mode"] is None:
                        warn("the app's main screen has no field typed by the real keyboard: using the Contacts editor")
                    FIELD["mode"], FIELD["sig"] = "contacts", _sig(n)
                    break
        if st:
            FIELD["opened"] = True
            if clear:
                clear_field(verify=True)
            return kb.state()
    ui.save_dump("no-field")
    return None


def field_text():
    for _ in range(3):
        n = ui.focused_edit()
        if n is not None:
            return ui.edit_text(n)
        time.sleep(0.4)
    return None


def clear_field(verify=False):
    """Empties the field (Ctrl+A, Delete). verify=True reads it back (a uiautomator dump) and deletes what is left."""
    ui.sh("input keycombination 113 29; input keyevent 67")
    time.sleep(0.3)
    if not verify:
        return True
    t = field_text()
    if t:
        ui.sh("input keyevent 123 " + " ".join(["67"] * (len(t) + 3)))
        time.sleep(0.4)
        t = field_text()
    return t == ""


def ensure_kb(clear=True):
    """The real keyboard on the test field, letters page, Arabic. Returns kb.State or None."""
    st = kb.state()
    if not FIELD["opened"] or not st.ok or not ui.ime_shown():
        st = open_field(clear)
        if not st:
            return None
    elif clear:
        clear_field()
    st = kb.state()
    if st.panel != "keyboard":
        close_panel()
    st = kb.state()
    if st.page not in ("ar", "en"):
        kb.press("الحروف")
    st = kb.wait_state(lambda s: s.page in ("ar", "en"), 3) or kb.state()
    if st.lang != "ar":
        switch_lang("ar")
    return kb.wait_state(lambda s: s.panel == "keyboard" and s.page == "ar", 3)


def close_panel():
    st = kb.state()
    if st.panel == "keyboard":
        return True
    for k in ("clip_back", "emoji_back"):
        p = st.xy(k)
        if p:
            kb.tap(*p)
            break
    else:
        n = ui.find("desc:العودة إلى الحروف", ui.dump(windows=True))
        if n:
            ui.tap_xy(*n.center)
    return kb.wait_state(lambda s: s.panel == "keyboard", 3) is not None


def space_key(ks=None):
    return kb.by_name(ks if ks is not None else kb.keys(), "مسافة")


def swipe_space(direction=1):
    ks = kb.keys()
    sp = space_key(ks)
    if not sp:
        return False
    uw = kb.unit_w()
    dx = 2.6 * uw * direction
    ui.swipe(sp.cx - dx / 2, sp.cy, sp.cx + dx / 2, sp.cy, 80)
    time.sleep(0.4)
    return True


def switch_lang(target):
    st = kb.state()
    if st.lang == target:
        return True
    lk = kb.by_name(kb.keys(), "تبديل اللغة")
    for i in range(3):
        if prefs().get("lang_switch") == "key" and lk:
            kb.tap(lk.cx, lk.cy)
        else:
            swipe_space(1 if i % 2 == 0 else -1)
        if kb.wait_state(lambda s: s.lang == target, 2.5):
            return True
    return False


def long_ms():
    return kb.state().int("long_ms", 350) or 350


def long_press_popup(k, extra=0.6, dock=False):
    """Holds key k past the long-press delay, reading the state while the finger is down. Returns (popup choices or None,
    state seen while held)."""
    lm = (kb.state(dock).int("long_ms", 350) or 350) / 1000.0
    p = ui.gesture([("DOWN", k.cx, k.cy, lm + extra + 0.9), ("UP", k.cx, k.cy, 0)], background=True)
    st = kb.wait_state(lambda s: s.popup is not None or s.panel != "keyboard", lm + 1.6, 0.15, dock=dock)
    seen = st or kb.state(dock)
    ui.finish(p)
    time.sleep(0.4)
    return (seen.popup if seen else None), seen


def rows_names(ks):
    return [kb.names(r) for r in kb.rows(ks)]


def lum(c):
    r, g, b = (c >> 16) & 255, (c >> 8) & 255, c & 255
    return (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0


# ====================================================================== 1. setup
def settle_system(limit=200):
    """A fresh emulator keeps Play services and the launcher busy for minutes after boot; on a slow runner the
    launcher then hangs («Pixel Launcher isn't responding») and takes focus from whatever app is tested.
    Wait until the system is mostly idle and nothing is «Not Responding» before testing."""
    t0, calm = time.time(), 0
    idle = -1
    while time.time() - t0 < limit:
        top = ui.sh("top -b -n 1 -m 1 | head -5")
        m = re.search(r"(\d+)%idle", top)
        idle = int(m.group(1)) if m else -1
        cpus = re.search(r"(\d+)%cpu", top)
        ncpu = int(cpus.group(1)) if cpus else 100
        foc = ui.sh("dumpsys window | grep -m1 mCurrentFocus")
        if "Not Responding" in foc:
            ui.sh("input keyevent KEYCODE_ENTER")
            ui.sh("am force-stop com.google.android.apps.nexuslauncher")
            calm = 0
        elif idle >= ncpu * 0.55:
            calm += 1
            if calm >= 3:
                break
        else:
            calm = 0
        time.sleep(3)
    ui.sh("input keyevent KEYCODE_HOME")
    say("   system settled after %ds (idle %d%%)" % (time.time() - t0, idle))


def s_setup(apk):
    ui.run(["wait-for-device"], timeout=120)
    for _ in range(90):
        if ui.sh("getprop sys.boot_completed").strip() == "1":
            break
        time.sleep(2)
    # adbd restarts as root in the background: "id -u" right after can still reach the old one, so try a few times
    for _ in range(6):
        o = ui.run(["root"], timeout=30)
        if "restarting" in o or "already running as root" in o:
            time.sleep(2)
            ui.run(["wait-for-device"], timeout=60)
            time.sleep(1)
        ROOTED[0] = ui.sh("id -u").strip() == "0"
        if ROOTED[0]:
            break
        time.sleep(3)
    check(ROOTED[0], "adb root (needed to set settings for the tests)")
    settle_system()
    ui.sh("input keyevent 224; wm dismiss-keyguard; svc power stayon true; settings put system screen_off_timeout 1800000; "
          "settings put secure show_ime_with_hard_keyboard 1; settings put secure spell_checker_enabled 0; "
          "settings put secure autofill_service null")
    say("   screen %s, density %.2f, config: %s" % (ui.screen_size(), ui.density(), ui.sh("am get-config | grep -m1 -E '^config:'").strip()))
    out = ui.run(["install", "-r", "-g", apk], timeout=300)
    if not check("Success" in out, "install " + os.path.basename(apk), out.strip()[-200:]):
        return False
    ui.sh("logcat -b all -c")
    ui.sh("logcat -G 16M")
    for perm in ("POST_NOTIFICATIONS",):
        ui.sh("pm grant %s android.permission.%s" % (PKG, perm))
    for _ in range(30):
        if IME in ui.sh("ime list -a -s"):
            break
        time.sleep(1)
    ui.sh("ime enable " + IME)
    for _ in range(20):
        if IME in ui.sh("ime list -s"):
            break
        time.sleep(0.5)
    ui.sh("ime set " + IME)
    cur = ""
    for _ in range(20):
        cur = ui.sh("settings get secure default_input_method").strip()
        if cur == IME:
            break
        time.sleep(0.5)
        ui.sh("ime set " + IME)
    check(IME in ui.sh("ime list -s"), "keyboard enabled (ime list -s)")
    check(cur == IME, "«مِداد» is the default input method", cur)
    vc = re.search(r"versionName=(\S+)", ui.sh("dumpsys package %s | grep -m2 -E 'versionName|versionCode'" % PKG))
    say("   installed version: %s" % (vc.group(1) if vc else "?"))
    return True


# ====================================================================== 2. the app's pages
def dock_shown(x=None):
    x = x if x is not None else ui.dump()
    return ui.find(DOCK, x) is not None


def _editor_canvas_on():
    e = kb.EditorView(kb.cat("editor.tsv"), kb.cat("editor_state.tsv"))
    return e.state.get("canvas") != "0"


def need_dock():
    """3.1.3: on the key editor page, a check of the test keyboard opens it first («جرّب الكتابة»: it takes the big keyboard's
    place)."""
    if not ED_PAGE[0] or not _editor_canvas_on():
        return
    if ui.tap("desc:إظهار لوحة التجربة", 2, save=False):
        for _ in range(12):
            time.sleep(0.25)
            if not _editor_canvas_on():
                break
        time.sleep(0.9)  # the test keyboard starts and writes its keys


def need_canvas():
    """3.1.3: on the key editor page, a check of the editing keyboard folds the test keyboard first."""
    if not ED_PAGE[0] or _editor_canvas_on():
        return
    if ui.tap("desc:إخفاء لوحة التجربة", 2, save=False):
        for _ in range(12):
            time.sleep(0.25)
            if _editor_canvas_on():
                break
        time.sleep(0.5)


kb.HOOKS["dock"] = need_dock
kb.HOOKS["editor"] = need_canvas


def unfold_dock():
    """Makes sure the docked test keyboard is open (taps «إظهار لوحة التجربة» when it is folded)."""
    x = ui.dump()
    if ui.find("desc:إظهار لوحة التجربة", x):
        ui.tap("desc:إظهار لوحة التجربة", 2)
        time.sleep(0.8)
        return True
    return dock_shown(x)


def s_pages():
    am_start()
    s, n = ui.wait_any(["~مِداد", "~مداد", DOCK] + SAVE, 12)
    shot("main-screen")
    x = ui.dump()
    check(any(nd.pkg == PKG for nd in ui.nodes(x)), "the app opens (main screen)", ui.focus())
    check(ui.find(HOME_FIELD, x) and not ui.find_any(SAVE, x)[1] and not dock_shown(x),
          "the main screen has the field «حقل تجربة لوحة المفاتيح», no «حفظ» and no dock", repr(ui.find(HOME_FIELD, x)))
    nav = tap_scrolling("desc:الاختصارات", 4)
    s, n = ui.wait_any(SAVE, 6)
    x = ui.dump()
    check(nav and n and ui.find("text:الاختصارات", x) and dock_shown(x),
          "tapping «الاختصارات» on the main list opens that page (title, «حفظ», dock)")
    no_crash("main screen")
    for pid in PAGES:
        if left() < 60:
            break
        am_start("--es page " + pid)
        s, n = ui.wait_any(SAVE, 10)
        x = ui.dump()
        has_save = ui.find_any(SAVE, x)[1] is not None
        has_dock = dock_shown(x) or ui.find("desc:إظهار لوحة التجربة", x) is not None
        fld = ui.find(DOCK_FIELD, x)
        hint = fld if fld and (fld.hint == ui.norm(DOCK_HINT) or ui.edit_text(fld) == "") else None
        shot("page-" + pid)
        check(has_save and has_dock, "page «%s» opens with «حفظ» and the docked test keyboard" % pid,
              "save=%s dock=%s focus=%s" % (has_save, has_dock, ui.focus()))
        if not hint:
            bad("page «%s» has the test field «%s»" % (pid, DOCK_HINT))
        no_crash("page " + pid)
    # the dock types into its own field; the real keyboard does not pop up over it
    if not open_page("typing"):
        bad("page typing for the dock test")
        return
    unfold_dock()
    ks = kb.wait_keys(lambda ks: kb.by_name(ks, "ب") is not None, 6, dock=True)
    if not check(ks, "the docked test keyboard writes dock_keys.tsv (letters shown)"):
        return
    f = ui.find(DOCK_FIELD)
    if f:
        ui.tap_xy(*f.center)
        time.sleep(0.8)
    check(ui.ime_shown() is not True, "tapping the test field does not bring the real keyboard over the dock")
    hide_ime()
    kb.press("ب", dock=True)
    kb.press("ي", dock=True)
    time.sleep(0.5)
    x = ui.dump()
    f = ui.find(DOCK_FIELD, x)
    check(f and ui.edit_text(f) == "بي", "the dock types into its own test field «حقل التجربة» (بي)", repr(f))
    if ui.tap("desc:إخفاء لوحة التجربة", 3, save=False):
        time.sleep(0.8)
        x = ui.dump()
        check(ui.find("desc:إظهار لوحة التجربة", x) and not dock_shown(x), "the dock folds («إخفاء لوحة التجربة»)")
        ui.tap("desc:إظهار لوحة التجربة", 3, save=False)
        time.sleep(0.8)
        check(dock_shown(), "the dock opens again («إظهار لوحة التجربة»)")
    else:
        bad("fold button «إخفاء لوحة التجربة» on the dock")
    shot("dock-typing")
    no_crash("dock")


# ====================================================================== 3. default layout on the real keyboard
def s_default_layout():
    st = open_field()
    if not check(st and st.panel == "keyboard", "the real keyboard opens on a test field", repr(kb.state())):
        return False
    st = kb.state()
    check(st.page == "ar" and st.lang == "ar", "it opens on the Arabic letters", repr(st))
    ks = kb.keys()
    got = rows_names(ks)
    check(got == DEFAULT_ROWS, "default layout = his screenshot + «ـ» (number row; ض…ج; ش…ك; ظ…ث ⌫; ?123 ّ - ـ space . ؟ ↵)",
          " / ".join(" ".join(r) for r in got))
    for k in ks:
        DEF.setdefault(k.name, k.id)
    sym = kb.by_name(ks, "الرموز")
    tsh = kb.by_name(ks, "التشكيل")
    sp = space_key(ks)
    check(sym and sym.label == "?123", "the symbols key shows «?123»", repr(sym))
    check(tsh and tsh.label == ui.nfc("ّ"), "the tashkeel key shows the shadda «ّ» (3.1, like the iPhone)", repr(tsh))
    tat = kb.by_name(ks, "المد")
    # 3.1.3 his words «نبيه هوا المد»: «ـ» is the key touching the space
    check(tat and tat.label == "ـ" and sp and kb.row_of(ks, tat) == kb.row_of(ks, sp)
          and abs(tat.cx - sp.cx) <= (tat.w + sp.w) / 2.0 + 12,
          "the tatweel key «ـ» touches the space", repr(tat))
    check(sp and "العربية" in sp.label, "the space shows «العربية»", repr(sp))
    check(st.int("numrow") == 1, "number row on by default (state numrow 1)")
    for k in ("preview_ms", "popup_ms", "long_ms"):
        DEFAULTS[k] = st.get(k)
    say("   defaults: %s, langs %s" % (DEFAULTS, st.get("langs")))
    shot("default-layout")
    # corner symbols: long-press shows the symbol first, release types it
    for name, want in (("ض", ["!"]), ("ي", ["=", "ى", "ئ"]), ("ا", ["]", "أ", "إ", "آ", "ء", "ٱ"])):
        clear_field()
        k = kb.by_name(kb.keys(), name)
        pop, _ = long_press_popup(k)
        check(pop == want, "long-press %s lists the corner symbol first, then its letters: %s" % (name, " ".join(want)), repr(pop))
        t = field_text()
        check(t == want[0], "releasing the long-press on %s types its first choice «%s»" % (name, want[0]), repr(t))
    shot("corner-symbol")
    no_crash("default layout")
    return True


# ====================================================================== 4. typing
def s_typing():
    if not ensure_kb():
        bad("keyboard for typing")
        return
    kb.type_text("مرحبا")
    check(field_text() == "مرحبا", "typing Arabic letters (مرحبا)", repr(field_text()))
    kb.press("مسافة")
    check(field_text() == "مرحبا ", "tapping space types a space", repr(field_text()))
    # delete once
    kb.press("حذف")
    check(field_text() == "مرحبا", "delete removes one letter", repr(field_text()))
    # delete held repeats
    clear_field()
    ui.text_input("abcdefghijklmnopqrst")
    time.sleep(0.4)
    d = kb.by_name(kb.keys(), "حذف")
    ui.hold(d.cx, d.cy, (long_ms() + 900))
    time.sleep(0.4)
    t = field_text() or ""
    check(len(t) <= 20 - 6, "holding delete repeats (20 → %d letters)" % len(t), repr(t))
    # enter
    clear_field()
    ui.text_input("ab")
    kb.press("إدخال")
    t = field_text() or ""
    if "\n" in t:
        ok("enter types a new line")
    else:
        warn("enter did not add a new line (the test field may be single-line): %r" % t)
    no_crash("enter")
    # English, shift, caps
    clear_field()
    if not check(switch_lang("en"), "space swipe switches to English", repr(kb.state())):
        return
    ks = kb.wait_keys(lambda ks: kb.by_name(ks, "q") is not None, 3)
    check(ks and rows_names(ks)[1][:3] == ["q", "w", "e"], "English letters (q w e …)", repr(ks and rows_names(ks)[:3]))
    kb.type_text("hello")
    check(field_text() == "hello", "typing English (hello)", repr(field_text()))
    kb.press("الأحرف الكبيرة")
    st = kb.wait_state(lambda s: s.shift == 1, 2)
    ks = kb.keys()
    check(st and kb.by_name(ks, "Q") is not None and any(k.name == "Q" for k in ks), "shift: state shift 1 and the keys are capitals",
          repr(kb.state()))
    kb.press("Q", ks=ks)
    st = kb.wait_state(lambda s: s.shift == 0, 2)
    check((field_text() or "").endswith("Q") and st, "shift types one capital and goes back to small letters", repr(field_text()))
    k = kb.by_name(kb.keys(), "الأحرف الكبيرة")
    ui.sh("input tap %d %d; input tap %d %d" % (k.cx, k.cy, k.cx, k.cy))
    st = kb.wait_state(lambda s: s.shift in (1, 2), 2)
    if st and st.shift == 2:
        ok("double tap on shift locks capitals (shift 2)")
        kb.type_text("AB")
        check((field_text() or "").endswith("AB") and kb.state().shift == 2, "caps lock stays on while typing", repr(field_text()))
        kb.press("الأحرف الكبيرة")
        kb.wait_state(lambda s: s.shift == 0, 2)
    else:
        warn("two adb taps on shift were too slow for a double tap (state %r)" % (st and st.shift))
        if kb.state().shift:
            kb.press("الأحرف الكبيرة")
    check(switch_lang("ar"), "space swipe switches back to Arabic", repr(kb.state()))
    no_crash("typing")


# ====================================================================== 5. long-press lists, tashkeel, long-press delay, speeds
def s_popups():
    if not ensure_kb():
        bad("keyboard for long-press")
        return
    a = kb.by_name(kb.keys(), "ا")
    out = kb.long_slide(a, 2, 6, long_ms(), kb.state())
    if ui.gesture_failed(out):
        bad("input motionevent works on this image", out[:200])
        return
    check(field_text() == "إ", "long-press ا and slide to the 3rd choice types «إ»", repr(field_text()))
    # tashkeel (3.1): tap = shadda, long-press = the harakat with no tatweel line, slide chooses
    clear_field()
    kb.type_text("ب")
    kb.press("التشكيل")
    check(ui.nfc(field_text() or "") == ui.nfc("بّ"), "tashkeel key tap types a shadda «ّ» (بّ)", repr(field_text()))
    clear_field()
    kb.type_text("ب")
    t = kb.by_name(kb.keys(), "التشكيل")
    pop, _ = long_press_popup(t)
    check(pop == HARAKAT, "tashkeel long-press lists ّ َ ُ ِ ْ ً ٌ ٍ (no «ـ» under them)", repr(pop))
    clear_field()
    kb.type_text("ب")
    kb.long_slide(t, 3, len(HARAKAT), long_ms(), kb.state())
    check(ui.nfc(field_text() or "") == ui.nfc("بِ"), "tashkeel long-press + slide to the 4th types «ِ» (بِ)", repr(field_text()))
    shot("tashkeel")
    no_crash("tashkeel")
    # tatweel (3.1): a tap = one «ـ»; held = it keeps stretching until the finger lifts; only after an Arabic letter
    clear_field()
    kb.type_text("سلام")
    kb.press("المد")
    check(field_text() == "سلامـ", "a tap on «ـ» after «سلام» types one (سلامـ)", repr(field_text()))
    tat = kb.by_name(kb.keys(), "المد")
    if tat:
        kb.hold(tat.cx, tat.cy, long_ms() + 900)
        time.sleep(0.4)
        n1 = (field_text() or "").count("ـ")
        time.sleep(0.8)
        n2 = (field_text() or "").count("ـ")
        check(n1 >= 6, "holding «ـ» keeps stretching while held (%d «ـ»)" % n1, repr(field_text()))
        check(n2 == n1, "it stops the moment the finger lifts (%d → %d)" % (n1, n2))
        shot("tatweel")
        # 3.1.3: «ـ» types after any character (3.1 refused after ا د ذ ر ز و ة ء, a space, an empty field)
        for w in ("دار", "هلا", "كلمة "):
            clear_field()
            kb.type_text(w)
            kb.press("المد")
            check(field_text() == w + "ـ", "«ـ» after «%s» types one" % w, repr(field_text()))
        clear_field()
        kb.press("المد")
        check(field_text() == "ـ", "«ـ» in an empty field types one", repr(field_text()))
    else:
        bad("the «ـ» key")
    no_crash("tatweel")
    # press effect and its speed (3.1): every effect draws, the speed sets its time, typing does not wait for it
    for eff, spd in (("glow", 200), ("grow", 50), ("ripple", 100), ("lift", 300), ("none", 100), ("dark", 25)):
        if not set_prefs({"press_effect": eff, "press_speed": spd}, "press effect %s %d%%" % (eff, spd)):
            continue
        ensure_kb(clear=True)
        st = kb.wait_state(lambda s: (s.get("press") or "").startswith(eff + " "), 4)
        want = round(90 * 100.0 / spd)
        got = int((st.get("press") or "x 0").split()[1]) if st else -1
        check(st and abs(got - want) <= 1, "press effect «%s» at %d%% → %d ms (state press)" % (eff, spd, want), repr(st and st.get("press")))
        kb.type_text("بيت", pause=0.06)
        check(field_text() == "بيت", "fast typing with «%s» loses no letter" % eff, repr(field_text()))
        clear_field()
    set_prefs({"press_effect": None, "press_speed": None}, "press effect back")
    no_crash("press effects")
    # 3.1 language switch effects «تكبير» and «مكعب», each with its speed
    for le, sp in (("zoom", 25), ("cube", 300)):
        if not set_prefs({"lang_effect": le, "lang_speed": sp}, "lang effect %s" % le) or not ensure_kb():
            continue
        swipe_space(1)
        st = kb.wait_state(lambda s: s.lang == "en" and (s.get("effect") or "").startswith(le + " "), 3)
        check(st, "language switch effect «%s» at %d%% (state effect %r)" % (le, sp, kb.state().get("effect")))
        shot("lang-" + le)
        switch_lang("ar")
    set_prefs({"lang_effect": None, "lang_speed": None}, "lang effect back")
    no_crash("lang effects")
    # long-press delay and the speeds: slow delay + fast animations
    if not set_prefs({"long_ms": 900, "preview_speed": 200, "popup_speed": 300, "popup_effect": "bounce",
                      "lang_effect": "fade", "lang_speed": 200}, "speeds 1"):
        return
    if not ensure_kb():
        return
    st = kb.state()
    check(st.int("long_ms") == 900, "long_ms 900 reaches the keyboard (state long_ms)", st.get("long_ms"))
    y = kb.by_name(kb.keys(), "ي")
    ui.hold(y.cx, y.cy, 380)
    time.sleep(0.4)
    check(field_text() == "ي", "with long_ms 900 a 380 ms hold types the letter (ي)", repr(field_text()))
    fast = st.int("preview_ms"), (st.get("popup_ms") or "").split()
    base_p = int((DEFAULTS.get("preview_ms") or "70").split()[0])
    base_u = int((DEFAULTS.get("popup_ms") or "180").split()[0])
    check(fast[0] is not None and fast[0] < base_p and abs(fast[0] * 2 - base_p) <= 3,
          "preview speed 200%% halves the preview time (%s → %s ms)" % (base_p, fast[0]))
    check(len(fast[1]) >= 2 and int(fast[1][0]) < base_u and fast[1][1] == "bounce",
          "popup speed 300%% + effect bounce (popup_ms %s → %s)" % (base_u, " ".join(fast[1])))
    swipe_space(1)
    st = kb.wait_state(lambda s: s.lang == "en" and s.get("effect"), 3)
    eff = (st.get("effect") if st else "") or ""
    check(eff.startswith("fade "), "language switch effect fade (state effect %r)" % eff)
    switch_lang("ar")
    ms_fast = int(eff.split()[1]) if len(eff.split()) > 1 else -1
    # fast delay + slow animations + no effect
    if not set_prefs({"long_ms": 150, "preview_speed": 50, "popup_speed": 50, "popup_effect": "fade",
                      "lang_effect": "none", "lang_speed": 50, "number_row": False}, "speeds 2 + number row off"):
        return
    if not ensure_kb():
        return
    st = kb.state()
    got = rows_names(kb.keys())
    check(st.int("numrow") == 0 and got == DEFAULT_ROWS[1:], "number row off: state numrow 0 and the digits row is gone",
          " / ".join(" ".join(r) for r in got))
    shot("number-row-off")
    check(st.int("long_ms") == 150, "long_ms 150 reaches the keyboard", st.get("long_ms"))
    y = kb.by_name(kb.keys(), "ي")
    ui.hold(y.cx, y.cy, 700)
    time.sleep(0.4)
    check(field_text() == "=", "with long_ms 150 a 700 ms hold opens the list and types its first choice «=»", repr(field_text()))
    slow = st.int("preview_ms"), (st.get("popup_ms") or "").split()
    check(slow[0] is not None and slow[0] > base_p, "preview speed 50%% slows the preview (%s → %s ms)" % (base_p, slow[0]))
    check(len(slow[1]) >= 2 and int(slow[1][0]) > base_u and slow[1][1] == "fade",
          "popup speed 50%% + effect fade (popup_ms %s → %s)" % (base_u, " ".join(slow[1])))
    time.sleep(0.8)  # the «=» list from the hold above closes first
    k = space_key()
    ok_none = lambda s: s.lang == "en" and (s.get("effect") or "").startswith("none")
    # 3.1: the space is 3 units wide (the «ـ» key took one), so the swipe starts inside it (±1.3 units, as swipe_space)
    swipe_space(1)
    st = kb.wait_state(ok_none, 3)
    if not st:
        s0 = kb.state()
        ks0 = kb.keys()
        bottom = sorted([q for q in ks0 if abs(q.cy - k.cy) < q.h / 2.0], key=lambda q: q.cx)
        warn("with long_ms 150 the space swipe did not switch (lang %s, cursor %s, effect %r, text %r, space_last %r); swiped %d→%d at y %d, "
             "unit %.0f; bottom row now: %s; space then %r; keys_area %r"
             % (s0.lang, s0.get("cursor"), s0.get("effect"), field_text(), s0.get("space_last"), k.cx - 1.4 * kb.unit_w(), k.cx + 1.4 * kb.unit_w(),
                k.cy, kb.unit_w(), " ".join("%s[%d..%d,%d]" % (q.name, q.cx - q.w / 2, q.cx + q.w / 2, q.cy) for q in bottom),
                k, s0.keys_area))
        say("   state: " + " | ".join("%s %s" % kv for kv in s0.lines if kv[0] not in ("key",))[:1500])
        if set_prefs({"long_ms": 400}, "long_ms 400 for the swipe") and ensure_kb():
            swipe_space(1)
            st = kb.wait_state(ok_none, 3)
    check(st, "language switch effect none (state effect %r)" % kb.state().get("effect"))
    if ms_fast > 0:
        say("   lang effect ms at 200%%: %d" % ms_fast)
    no_crash("speeds")  # the speeds go back to their defaults with the next settings write (suggestions)


SPEEDS_BACK = {"long_ms": None, "preview_speed": None, "popup_speed": None, "popup_effect": None, "lang_effect": None,
               "lang_speed": None, "number_row": None}


# ====================================================================== 6. the space bar
def long_sel():
    """The selected cell of the key card's long-press row (editor_state.tsv long_sel), -1 for none."""
    try:
        for line in (kb.cat("editor_state.tsv") or "").splitlines():
            if line.startswith("long_sel "):
                return int(line.split()[1])
    except Exception:
        pass
    return -1


def long_cells():
    """The key card's long-press row: [(x, y, text)] in list order (editor_state.tsv long_cell lines)."""
    out = []
    try:
        txt = kb.cat("editor_state.tsv")
    except Exception:
        txt = ""
    for line in (txt or "").splitlines():
        p = line.split(" ", 4)
        if len(p) >= 5 and p[0] == "long_cell":
            out.append((int(p[2]), int(p[3]), p[4]))
    return out


LENS_SLOW = [False]
APK_NAME = [""]


def lens_slide(dx_units, up=False, hold_extra=0.45, end_hold=1.2):
    """Space: hold past long_ms, (optionally move up above the row), slide dx_units key widths, read the state while held, lift.
    Returns (state while the finger was down, output of the gesture)."""
    # the state of a lens just lifted can still read lens 1 for a moment: start from a closed lens, or the wait below takes
    # that old state (its cursor) for this gesture
    kb.wait_state(lambda s: s.lens != 1, 2.0, 0.15)
    ks = kb.keys()
    sp = space_key(ks)
    uw = kb.unit_w()
    lm = long_ms() / 1000.0
    x, y = sp.cx, sp.cy
    steps = [("DOWN", x, y, lm + hold_extra)]
    if up:
        y2 = sp.top - sp.h * 0.6
        steps += [("MOVE", x, (y + y2) / 2, 0.08), ("MOVE", x, y2, 0.15)]
        y = y2
    n = max(3, int(abs(dx_units) * 4))
    for i in range(1, n + 1):
        steps.append(("MOVE", x + dx_units * uw * i / n, y, 0.07))
    steps.append(("MOVE", x + dx_units * uw, y, end_hold))
    if LENS_SLOW[0]:   # the slow drag: four times the time on each move
        steps = [steps[0]] + [(a, b, c, d * 4 if a == "MOVE" and d < 1 else d) for a, b, c, d in steps[1:]]
    steps.append(("UP", x + dx_units * uw, y, 0))
    p = ui.gesture(steps, background=True)
    st = kb.wait_state(lambda s: s.lens == 1, lm + 2.5, 0.15)
    held = None
    if st:
        held = kb.wait_state(lambda s: s.lens == 1 and s.cursor != st.cursor, 3.0, 0.15) or st
    out = ui.finish(p)
    time.sleep(0.5)
    return held, out


def lens_moves(st):
    """The steps of the last lens hold as the keyboard took them (test line lens_move): the cursor change of each move."""
    out = []
    for part in ((st and st.get("lens_move")) or "").split(" | ")[1:]:
        q = part.split()
        if "d" in q and q[0] != "skip":
            try:
                out.append(int(q[q.index("d") + 1]))
            except (ValueError, IndexError):
                pass
    return out


def s_lens_mixed():
    """3.1.7: the space-hold lens keeps one direction for the whole hold (his phone: an Arabic sentence with an English word
    or a number at the cursor made the cursor shake in place, about one hold in four on the emulator). Each hold here must
    move the cursor, and every one of its steps the same way."""
    if not ensure_kb():
        bad("keyboard for the mixed-text lens")
        return

    def hold(name, dx, sign, text):
        c0 = kb.state().cursor
        lens_slide(dx * 1.5)
        after = kb.wait_state(lambda s: s.lens == 0, 2) or kb.state()
        c1 = after.cursor
        ds = [d for d in lens_moves(kb.state()) if d != 0]
        steady = bool(ds) and all((d > 0) == (sign > 0) for d in ds)
        check(c1 is not None and c0 is not None and (c1 - c0) * sign > 0 and steady,
              "lens, %s: sliding %s moves the cursor %s, every step the same way (%s → %s, steps %r)"
              % (name, "right" if dx > 0 else "left", "back" if sign < 0 else "forward", c0, c1, ds))
        check(field_text() == text, "lens, %s: nothing typed" % name, repr(field_text()))

    def english(word):
        swipe_space(1)
        if not check(kb.wait_state(lambda s: s.lang == "en", 3), "lens: English for «%s»" % word):
            return False
        kb.type_text(word)
        swipe_space(-1)
        return check(kb.wait_state(lambda s: s.lang == "ar" and s.page == "ar", 3), "lens: back to Arabic after «%s»" % word)

    # 1. Arabic with an English word at the cursor (the case that shook): right = towards the start, left = back to the end
    clear_field()
    kb.type_text("سلام عليكم ")
    if english("ok"):
        t = field_text()
        hold("Arabic ending in an English word", 1, -1, t)
        hold("Arabic ending in an English word", -1, 1, t)
    # 2. Arabic with a number at the cursor
    clear_field()
    kb.type_text("السعر 25")
    t = field_text()
    hold("Arabic ending in a number", 1, -1, t)
    hold("Arabic ending in a number", -1, 1, t)
    # 3. English text (left to right): left = towards the start, right = back to the end
    clear_field()
    swipe_space(1)
    if check(kb.wait_state(lambda s: s.lang == "en", 3), "lens: English for the left-to-right text"):
        kb.type_text("hello world")
        t = field_text()
        hold("English text", -1, -1, t)
        hold("English text", 1, 1, t)
        swipe_space(-1)
        kb.wait_state(lambda s: s.lang == "ar" and s.page == "ar", 3)
    clear_field()


def s_space():
    if not ensure_kb():
        bad("keyboard for the space tests")
        return
    # a quick swipe switches language; the other way switches back
    swipe_space(1)
    st = kb.wait_state(lambda s: s.lang == "en", 3)
    check(st and st.page == "en", "a quick swipe on space switches the language (ar → en)", repr(kb.state()))
    eff = (kb.state().get("effect") or "")
    check(eff.startswith("slide "), "the default language effect is «slide» (state effect %r)" % eff)
    swipe_space(-1)
    check(kb.wait_state(lambda s: s.lang == "ar" and s.page == "ar", 3), "swiping the other way switches back (en → ar)",
          repr(kb.state()))
    check(field_text() == "", "a language swipe types nothing", repr(field_text()))
    # hold + slide: lens and cursor by letters, nothing typed
    kb.type_text("مرحبا بك")
    t0 = field_text()
    c0 = kb.state().cursor
    held, out = lens_slide(1.1)
    if ui.gesture_failed(out):
        bad("input motionevent works on this image", out[:200])
        return
    moved = held and held.cursor is not None and c0 is not None and held.cursor != c0
    if not moved:  # the cursor sits at the end: the other direction is the one that moves it
        held, out = lens_slide(-1.1)
        moved = held and held.cursor is not None and held.cursor != c0
    check(held and held.lens == 1, "holding space opens the lens (state lens 1)", repr(held))
    after = kb.wait_state(lambda s: s.lens == 0, 2)
    c1 = after.cursor if after else None
    # 3.1.12 «هادئة» (the default): a letter per three quarters of a key, so 1.1 key is one letter (it was two at half a key)
    check(moved and c1 is not None and 1 <= abs(c1 - c0) <= len(t0),
          "sliding ~1.1 key on the held space moves the cursor letter by letter (%s → %s)" % (c0, c1))
    check(after and after.lens == 0, "lifting the finger hides the lens (lens 0)", repr(after))
    check(field_text() == t0, "the space hold + slide typed nothing", "%r → %r" % (t0, field_text()))
    # 3.1.1: the lens sits where the bar is, covering no key, and the cursor ends on the letter it shows
    lb = [int(x) for x in ((held and held.get("lens_box")) or "0 0 0 0").split()]
    bb = [int(x) for x in ((held and held.get("bar_box")) or "0 0 0 0").split()]
    ka = [int(x) for x in ((held and held.get("keys_area")) or "0 0 0 0").split()]
    check(lb[3] > 0 and lb[1] >= bb[1] - 2 and lb[3] <= bb[3] + 2 and lb[3] <= ka[1] + 2,
          "the lens is in the bar's place, above the keys (lens %r bar %r keys top %r)" % (lb, bb, ka[1] if ka else None))
    if held and held.get("lens_at") and held.cursor is not None:
        # the lens and the field agree: the letters the lens shows before its cursor are the ones before the field's cursor
        b3 = (held.get("lens_at") or "|").split("|")[0]
        check(t0[:held.cursor].endswith(b3) or not b3,
              "the cursor is on the letter the lens shows (%r before %d in %r)" % (b3, held.cursor, t0))
    shot("lens-chars")
    # 3.1.2 his words «مؤشر مايمشيش لنهاية العبارة»: a long text is crossed from end to start and back. 3.1.12 («هي سريعة
    # تسبب ف لخبطة»): by resting the finger at the space bar's end, letter by letter, then word by word
    clear_field()
    kb.type_text("سلام عليكم يا جماعة الخير كيف الحال اليوم في بنغازي")
    t0 = field_text()
    sp = space_key()
    uw = kb.unit_w()
    if sp and uw and t0:
        to_end = (sp.w / 2.0 - 0.1 * uw) / uw          # to the bar's own end (not past it)
        c0 = kb.state().cursor
        held, out = lens_slide(to_end, end_hold=5.0)   # right = towards the start of Arabic text
        after = kb.wait_state(lambda s: s.lens == 0, 2)
        c1 = after.cursor if after else None
        check(c0 == len(t0) and c1 == 0, "resting at the space bar's right end takes the cursor from the end of %d letters "
              "to the start (%s → %s)" % (len(t0), c0, c1))
        held, out = lens_slide(-to_end, end_hold=5.0)
        after = kb.wait_state(lambda s: s.lens == 0, 2)
        c2 = after.cursor if after else None
        check(c2 == len(t0), "and resting at its left end takes it back to the end (%s → %s of %d)" % (c1, c2, len(t0)))
        check(field_text() == t0, "the long slides typed nothing", repr(field_text()))
    # above the row: by words
    clear_field()
    kb.type_text("واحد اثنين ثلاثة")
    t0 = field_text()
    c0 = kb.state().cursor
    held, out = lens_slide(1.3, up=True)
    if not (held and held.cursor not in (None, c0)):
        held, out = lens_slide(-1.3, up=True)
    after = kb.wait_state(lambda s: s.lens == 0, 2)
    c1 = after.cursor if after else None
    text = t0 or ""
    at_word = c1 is not None and (c1 == 0 or c1 >= len(text) or text[c1 - 1] == " " or text[c1:c1 + 1] == " ")
    check(held and c1 is not None and c0 is not None and abs(c1 - c0) >= 3 and at_word,
          "sliding above the space row moves the cursor by words (%s → %s in %r)" % (c0, c1, text))
    check(field_text() == t0, "the word slide typed nothing", repr(field_text()))
    no_crash("space")


# ====================================================================== 7. symbols and the number pad
def page_is(p, timeout=3):
    return kb.wait_state(lambda s: s.page == p, timeout) is not None


def s_symbols():
    if not ensure_kb():
        bad("keyboard for symbols")
        return
    kb.press("الرموز")
    ok1 = page_is("sym1")
    ks = kb.keys()
    check(ok1 and rows_names(ks)[0] == list("1234567890"), "?123 opens symbols page 1 (1 2 3 … 0)", repr(rows_names(ks)[:1]))
    k = kb.by_name(ks, "الحروف")
    if k:
        DEF["sym1:الحروف"] = k.id
    check(k and k.label == "أبج", "symbols page 1 has «أبج»", repr(k))
    kb.press("التالي")
    check(page_is("sym2"), "› goes to symbols page 2")
    kb.press("التالي")
    check(page_is("sym3"), "› goes to symbols page 3")
    kb.press("السابق")
    check(page_is("sym2"), "‹ goes back to symbols page 2")
    kb.press("السابق")
    check(page_is("sym1"), "‹ goes back to symbols page 1")
    for i, p in enumerate(("sym1", "sym2", "sym3")):
        if kb.state().page != "ar":
            kb.press("الحروف")
            page_is("ar")
        kb.press("الرموز")
        page_is("sym1")
        for _ in range(i):
            kb.press("التالي")
            time.sleep(0.2)
        if not page_is(p):
            bad("reach %s" % p, repr(kb.state()))
            continue
        kb.press("الحروف")
        check(page_is("ar"), "«أبج» on %s goes back to the letters" % p)
    # symbols type
    kb.press("الرموز")
    page_is("sym1")
    kb.press("@")
    kb.press("الحروف")
    page_is("ar")
    check(field_text() == "@", "a symbol types (@)", repr(field_text()))
    # long-press ?123 → number pad
    clear_field()
    k = kb.by_name(kb.keys(), "الرموز")
    ui.hold(k.cx, k.cy, long_ms() + 450)
    check(page_is("numpad"), "long-press ?123 opens the number pad", repr(kb.state()))
    got = rows_names(kb.keys())
    check(got == NUMPAD_ROWS, "number pad 4×3 like a calculator (1 2 3 ⌫ / 4 5 6 . / 7 8 9 ↵ / أبج 0 ، space)",
          " / ".join(" ".join(r) for r in got))
    shot("numpad")
    kb.type_text("123")
    kb.press("حذف")
    kb.press("0")
    check(field_text() == "120", "number pad types digits and deletes (120)", repr(field_text()))
    kb.press("الحروف")
    check(page_is("ar"), "«أبج» on the number pad goes back to the letters")
    # the «123» key of the symbol pages
    kb.press("الرموز")
    page_is("sym1")
    kb.press("لوحة الأرقام")
    check(page_is("numpad"), "«123» on the symbols page opens the number pad")
    kb.press("الحروف")
    page_is("ar")
    no_crash("symbols")


# ====================================================================== 9. suggestions
def sugs_for(word, n_min=1, timeout=6):
    """The bar once it was worked out for the word just typed (state «sug_for»), not a bar left from an earlier letter."""
    w = kb.nfc(word)
    st = kb.wait_state(lambda s: s.get("sug_for", "") == w and len(s.sugs) >= n_min, timeout)
    if st:
        return st.sugs
    st = kb.state()
    warn("suggestions for %r: the bar was for %r (%d items)" % (word, st.get("sug_for"), len(st.sugs)))
    return st.sugs if st.get("sug_for", "") == w else []


def typed_sugs(word, n_min=1, timeout=6):
    clear_field()
    kb.type_text(word)
    return sugs_for(word, n_min, timeout)


def s_suggestions():
    # regions first (each setting change restarts the keyboard)
    vals = dict(SPEEDS_BACK)
    vals.update({"sug_count": 7, "ly_east": False})
    if set_prefs(vals, "east off (+ speeds and number row back)"):
        if ensure_kb():
            st = kb.state()
            check(st.int("numrow") == 1 and rows_names(kb.keys()) == DEFAULT_ROWS and st.get("long_ms") == DEFAULTS.get("long_ms", "350"),
                  "number row back on (and the default long-press delay)", repr(st))
            s = typed_sugs("ال", 7, 10)
            check(len(s) == 7, "sug_count 7 shows 7 suggestions", repr([x[0] for x in s]))
            s = [x[0] for x in typed_sugs("هاض", 1)]
            check("هاضا" not in s, "ly_east off hides the east-only word هاضا", repr(s))
            s = [x[0] for x in typed_sugs("برش", 1)]
            check("برشا" in s, "ly_east off keeps the west word برشا", repr(s))
            s = [x[0] for x in typed_sugs("هلب", 1)]
            check("هلبا" in s, "ly_east off keeps هلبا (both regions)", repr(s))
    if set_prefs({"ly_east": None, "ly_west": False}, "west off"):
        if ensure_kb():
            s = [x[0] for x in typed_sugs("هاض", 1, 10)]
            check("هاضا" in s, "east on shows the east word هاضا", repr(s))
            s = [x[0] for x in typed_sugs("برش", 1)]
            check("برشا" not in s, "ly_west off hides the west-only word برشا", repr(s))
    if not set_prefs({"sug_count": None, "ly_west": None}, "suggestions default"):
        return
    if not ensure_kb():
        bad("keyboard for suggestions")
        return
    s = typed_sugs("ال", 3, 10)
    check(len(s) == 3, "default sug_count 3 shows 3 suggestions", repr([x[0] for x in s]))
    shot("suggestions")
    # picking
    clear_field()
    kb.type_text("مرح")
    ok1 = kb.pick_sug("مرحبا")
    check(ok1 and field_text() == "مرحبا ", "picking «مرحبا» writes it with a space", repr(field_text()))
    # his phrase: «الس» → the greeting first; tapping replaces the shortcut
    s = typed_sugs("الس", 1)
    check(s and s[0][0] == PHRASE, "typing «الس» shows «%s» first" % PHRASE, repr([x[0] for x in s]))
    if s and s[0][0] == PHRASE:
        kb.tap(s[0][1], s[0][2])
        time.sleep(0.5)
        check(field_text() == PHRASE + " ", "tapping it replaces «الس» with the phrase", repr(field_text()))
    # Libyan words: offered and never corrected
    s = [x[0] for x in typed_sugs("هلب", 1)]
    check("هلبا" in s, "Libyan «هلبا» is offered for «هلب»", repr(s))
    for w in ("هاضا", "باهي", "شنو"):
        clear_field()
        kb.type_text(w + " ")
        check(field_text() == w + " ", "Libyan «%s» + space stays as typed" % w, repr(field_text()))
    # 3.1.16 his words «نبيش يصحح لما نضغط سبيس نبيه يقترح فقط»: a slip stays as typed on space; the right word is only offered
    clear_field()
    kb.type_text("مرحبت")
    st = kb.wait_state(lambda st: st.get("sug_fix") == "typing مرحبا", 5)
    check(st, "«مرحبا» is offered while «مرحبت» is typed", repr(kb.state()))
    kb.press("مسافة")
    check(field_text() == "مرحبت ", "space leaves the word as he typed it (مرحبت)", repr(field_text()))
    st = kb.wait_state(lambda st: st.get("sug_fix") == "left مرحبا", 5)
    check(st, "after the space «مرحبا» is still offered in the bar", repr(kb.state()))
    shot("only-offers")
    kb.press("حذف")
    check(field_text() == "مرحبت", "delete takes only the space", repr(field_text()))
    kb.press("مسافة")
    # prefix learning: pick a word that is not first; the same two letters show it first next time
    s = typed_sugs("مس", 3)
    words = [x[0] for x in s]
    if len(s) >= 3:
        target = s[2][0]
        kb.tap(s[2][1], s[2][2])
        time.sleep(0.5)
        check(field_text() == target + " ", "picked the 3rd prediction «%s»" % target, repr(field_text()))
        HEAVY["learned"] = target
        s2 = [x[0] for x in typed_sugs("مس", 1)]
        check(s2 and s2[0] == target, "next time «مس» shows the picked «%s» first" % target, "%r → %r" % (words, s2))
    else:
        bad("three predictions for «مس»", repr(words))
    # 3.1 his case: «خارس» (meant «حارس», خ is beside ح): offered after the space, one tap swaps it (3.1.16: never by itself)
    clear_field()
    kb.type_text("خارس")
    kb.press("مسافة")
    check(field_text() == "خارس ", "his slip «خارس» + space stays «خارس»", repr(field_text()))
    kb.wait_state(lambda st: st.get("sug_fix") == "left حارس", 5)
    check(kb.pick_sug("حارس") and field_text() == "حارس ", "one tap on «حارس» swaps it, with one space", repr(field_text()))
    # … but a «خارس» he already wrote earlier in the same text is meant, and nothing is offered
    clear_field()
    kb.type_text("خارس")
    kb.press("-")
    kb.type_text("خارس")
    kb.press("مسافة")
    time.sleep(1.0)
    check(field_text() == "خارس-خارس " and not kb.state().get("sug_fix"), "«خارس» already in the text is kept and nothing is offered",
          "%r %r" % (field_text(), kb.state()))
    # the words of this field come first: after «تمام» the word that followed it here
    clear_field()
    kb.type_text("تمام نشوفك ")
    kb.type_text("تمام ")
    st = kb.wait_state(lambda s: s.sugs, 4)
    first = st.sugs[0][0] if st and st.sugs else None
    check(first == "نشوفك", "after «تمام» the word that followed it in this text comes first («نشوفك»)", repr(st and st.sugs))
    clear_field()
    # 3.1.3 his words «لما نكتب كلمة … مرة ثانية مجرد نكتب اول حرف يطلعلي الكلمة ف مقترحات»
    if ensure_kb():
        clear_field()
        kb.type_text("بكارو ")
        time.sleep(0.6)
        clear_field()
        kb.type_text("ب")
        st = kb.wait_state(lambda s: s.sugs, 4) or kb.state()
        check(st.sugs and st.sugs[0][0] == "بكارو", "a word typed once comes first from its first letter (ب → بكارو)",
              repr([x[0] for x in st.sugs]))
        if st.sugs and st.sugs[0][0] == "بكارو":
            kb.hold(st.sugs[0][1], st.sugs[0][2], 900)
            time.sleep(0.6)
            st2 = kb.wait_state(lambda s: s.get("forgot") == "بكارو", 3)
            st3 = kb.wait_state(lambda s: "بكارو" not in [x[0] for x in s.sugs], 3) or kb.state()
            check(st2 and "بكارو" not in [x[0] for x in st3.sugs],
                  "holding it in the bar takes it out of his words", repr([x[0] for x in st3.sugs]))
            check(field_text() == "ب", "holding a suggestion types nothing", repr(field_text()))
        clear_field()
    no_crash("suggestions")


# ====================================================================== 10. the key editor (deep)
def ed_open():
    """Opens the key editor page on a fresh read of editor.tsv. Returns kb.EditorView or None."""
    kb.reset_editor()
    if not open_page("editor"):
        return None
    return kb.wait_editor(lambda e: e.on("ar") and (e.page in (None, "ar")), 8)


def pos(e, kid):
    """(page, row, index) of a key in an editor view, or None."""
    k = e.key(kid) if e else None
    return (k.page, k.row, k.index) if k else None


def ed_avoid(e=None):
    """Rectangles a scroll swipe must not start on: the canvas keys, empty rows and the «+ صف جديد» strip (a swipe there would
    drag a key)."""
    e = e or kb.editor()
    page = e.page or "ar"
    return [k.rect for k in e.on(page)] + [n.rect for n in e.emptyrows] + [n.rect for n in e.newrows]


def ed_home():
    """Back to the top of the editor page. 3.1.3: the page chips and the big keyboard stay on screen and only the middle
    (hint, card, actions) scrolls, so go up until editor_state says that part is at its top (scroll_y 0)."""
    for _ in range(12):
        e = kb.editor()
        y = e.state.get("scroll_y")
        if y is not None and y.lstrip("-").isdigit() and int(y) <= 0:
            break
        if not ui.scroll(False, ed_avoid(e), frac=0.7):
            break
        time.sleep(0.3)
    ui.SCROLL_DEPTH[0] = 0
    time.sleep(0.5)


def ed_visible(k):
    """The editor key/strip k is on screen above the dock (whole height)."""
    h = ui.screen_size()[1]
    if k is None or not (0 < k.cy - k.h / 2.0 and k.cy + k.h / 2.0 < h):
        return False
    x = ui.dump()
    top = ui.dock_top(x)
    bar = ui.find(SAVE[0], x)
    return (top is None or k.cy + k.h / 2.0 < top) and (bar is None or k.cy - k.h / 2.0 > bar.y2)


def ed_key(kid, home=True):
    """The editor key of id, with the page scrolled back to the canvas first if this run scrolled it."""
    if home and ui.SCROLL_DEPTH[0] > 0:
        ed_home()
    return kb.editor().key(kid)


def ed_select(kid):
    """Taps key kid on the canvas (a tap without moving selects it: EditorCanvas onSelect). A key of a low row under the dock
    is scrolled into view first."""
    k = ed_key(kid)
    if k is None:
        return None
    for _ in range(4):
        if ed_visible(k):
            break
        ui.scroll(True, ed_avoid(), frac=0.25)
        time.sleep(0.5)
        k = kb.editor().key(kid) or k
    ui.tap_xy(k.cx, k.cy)
    return kb.wait_editor(lambda e: e.selected == kid, 3)


def ed_control(spec, scrolls=10):
    """Taps a control of the editor page (scrolled into view above the dock, swipes kept off the canvas keys)."""
    n = tap_scrolling(spec, scrolls, ed_avoid())
    return n is not None


def ed_chip(page):
    """The editor's page chip («صفحة <name>», KeyEditor.build; the chips sit at the top of the page)."""
    for attempt in range(3):
        # the key panel can scroll the page by itself (a selected key's panel opens under the canvas): always go back to the top
        ui.scroll_top(ed_avoid(), times=4 if attempt == 0 else 6, force=True)
        ui.SCROLL_DEPTH[0] = 0
        time.sleep(0.5)
        n = tap_scrolling("desc:صفحة " + PAGE_NAMES[page], 2, ed_avoid())
        if n is not None and kb.wait_editor(lambda e: e.page == page, 4) is not None:
            return True
    return False


def ed_drag_to(kid, x, y, hold_s=0.15):
    """Drags key kid to (x, y): with a short hold the move past the touch slop lifts it; with hold_s past the long-press
    timeout the hold lifts it first (both are EditorCanvas ways to drag)."""
    k = ed_key(kid)
    if k is None:
        return False
    ui.drag(k.cx, k.cy, x, y, hold_s=hold_s)
    time.sleep(0.6)
    return True


def dock_key(name, timeout=3.0):
    ks = kb.wait_keys(lambda ks: kb.by_name(ks, name) is not None, timeout, dock=True)
    return kb.by_name(ks, name) if ks else None


def same_row_between(ks, name, row_with, a, b):
    """name sits in row_with's row, between a and b (by x)."""
    k, r, ka, kb_ = kb.by_name(ks, name), kb.by_name(ks, row_with), kb.by_name(ks, a), kb.by_name(ks, b)
    if not (k and r and ka and kb_):
        return False
    return kb.row_of(ks, k) == kb.row_of(ks, r) and min(ka.cx, kb_.cx) < k.cx < max(ka.cx, kb_.cx)


def press_save():
    s = ui.tap_any(SAVE, 4)
    time.sleep(1.0)
    return s is not None


def sheet_shown(timeout=3.0):
    s, n = ui.wait_any([SHEET, SAVE_OVER, SAVE_NEW], timeout)
    return n is not None


def fill_name(text):
    """Types an ASCII name into the name prompt (MainActivity.askName: field «الاسم», buttons «احفظ» / «رجوع») and confirms it.
    True when the prompt closed (a refused name leaves it open with its reason)."""
    f = ui.wait(NAME_FIELD, 4)
    if f is None:
        return False
    ui.tap_xy(*f.center)
    time.sleep(0.4)
    ui.sh("input keycombination 113 29; input keyevent 67")
    ui.text_input(text)
    time.sleep(0.4)
    got = ui.edit_text(ui.find(NAME_FIELD))
    if got != text:
        say("   name field reads %r" % got)
    hide_ime()
    if not ui.tap("text:احفظ", 3):
        return False
    time.sleep(1.0)
    return ui.wait_gone(NAME_FIELD, 3)


def def_ids():
    """Ids of the default keys (from the real keyboard; else from the dock)."""
    if "ض" not in DEF:
        for k in kb.keys(dock=True):
            DEF.setdefault(k.name, k.id)
    return "ض" in DEF


def ed_reset():
    """«الرجوع للافتراضي» and its confirm sheet («هل تريد إعادة ترتيب لوحة المفاتيح وأزرارها كما كانت أول مرة؟» → «استعد الافتراضي»)."""
    if not ed_control("desc:الرجوع للافتراضي"):
        bad("button «الرجوع للافتراضي»")
        return False
    asked = ui.wait("~إعادة ترتيب لوحة المفاتيح", 3, save=False)
    yes = sheet_yes("استعد الافتراضي")
    return check(asked and yes, "«الرجوع للافتراضي» asks first («استعد الافتراضي» / «رجوع»)")


def ed_empty_row(kid, name):
    """«إضافة صف» (no key selected) adds an empty row under the last one: editor.tsv shows it as an «emptyrow» line (the dashed
    «صف فاضي — اسحب زر لهنا» place) and the state's rows grows; a key dropped on it lands there at index 0 (EditorCanvas.target:
    tEmpty) and the row is no longer empty."""
    e = kb.wait_editor(lambda e: e.page == "ar", 4) or kb.editor()
    if not kid or e.page != "ar":
        bad("empty row test: key %s on page ar" % name, repr(e.state))
        return
    n0 = e.nrows("ar")
    if e.selected not in (None, "-"):
        bad("empty row test: no key selected first", repr(e.selected))
    if not ed_control("desc:إضافة صف"):
        bad("button «إضافة صف»")
        return
    e = kb.wait_editor(lambda e: e.emptyrow("ar") is not None, 4)
    er = e.emptyrow("ar") if e else None
    check(er and er.row == n0 and e.nrows("ar") == n0 + 1,
          "«إضافة صف» adds an empty row under the last one (editor.tsv «emptyrow» row %d, state rows %d)" % (n0, n0 + 1),
          repr(e and (e.emptyrows, e.state)))
    if not er:
        return
    ed_home()
    folded = False
    er = kb.editor().emptyrow("ar")
    if not ed_visible(er) and ui.tap("desc:إخفاء لوحة التجربة", 2, save=False):
        folded = True
        time.sleep(1.0)
        er = kb.editor().emptyrow("ar")
    ed_drag_to(kid, er.cx, er.cy)
    if folded:
        ui.tap("desc:إظهار لوحة التجربة", 2, save=False)
        time.sleep(0.8)
    e = kb.wait_editor(lambda e: pos(e, kid) == ("ar", n0, 0) and e.emptyrow("ar") is None, 4)
    check(e and len(e.row("ar", n0)) == 1, "dropping %s on the empty row puts it there (row %d, index 0); the row is no longer empty"
          % (name, n0), repr(kb.editor().key(kid)))
    ks = kb.wait_keys(lambda ks: kb.by_name(ks, name) and len(kb.rows(ks)[kb.row_of(ks, kb.by_name(ks, name))]) == 1, 3, dock=True)
    check(ks, "the dock shows %s alone in that row" % name)


def s_editor_basics():
    # 3.1.3 (his pick: edit on the keyboard itself): the editor opens with one big keyboard, the test keyboard folded
    kb.reset_editor()
    if open_page("editor"):
        x = ui.dump()
        check(ui.find("desc:إظهار لوحة التجربة", x) is not None and not dock_shown(x),
              "the key editor opens with the test keyboard folded (one keyboard on screen)")
        cv = ui.find("desc:لوحة تعديل الأزرار", x)
        w = ui.screen_size()[0]
        check(cv is not None and (cv.x2 - cv.x1) >= w - ui.dp(30), "the editing keyboard takes the screen's width (%r of %d)"
              % (cv and (cv.x2 - cv.x1), w))
    e = ed_open()
    if not check(e, "the key editor opens and writes editor.tsv (page ar)", repr(kb.editor().state)):
        ui.save_dump("editor")
        return False
    shot("editor")
    def_ids()
    exp = [[DEF.get(n) for n in r] for r in DEFAULT_ROWS[1:]]
    got = [[k.id for k in e.row("ar", r)] for r in range(e.nrows("ar"))]
    check(got == exp, "the editor shows the Arabic rows as on the keyboard (ids, rows, order)", "%r vs %r" % (got, exp))
    check(e.nrows("ar") == 4 and not e.emptyrows and e.nkeys() == sum(len(r) for r in exp),
          "editor_state: rows 4 and keys %d, no empty row" % sum(len(r) for r in exp), repr(e.state))
    check(e.newrow("ar") is not None, "the editor shows the «new row» strip for page ar")
    x = ui.dump()
    check(ui.find("desc:لوحة تعديل الأزرار", x) and ui.find("desc:صفحة العربية", x) and ui.find("desc:صفحة English", x),
          "the editor page has its canvas «لوحة تعديل الأزرار» and the page chips («صفحة العربية» …)")
    # 3.1.3: the key card has three tabs (الحرف / المطوّل / الشكل); the test run keeps «الكل» on for its other checks
    if ed_select(DEF["ب"]):
        x = ui.dump()
        tab, cv = ui.find("desc:تبويب الشكل", x), ui.find("desc:لوحة تعديل الأزرار", x)
        check(tab is not None and cv is not None and tab.center[1] < cv.y1,
              "the key's card opens above the big keyboard (as in the preview he tried)", "%r %r" % (tab, cv))
        if ed_control("desc:تبويب الشكل"):
            x = ui.dump()
            check(find_scrolling("desc:العرض أكبر", 6, ed_avoid()) is not None and ui.find("desc:الرمز في الزاوية") is None,
                  "the «الشكل» tab shows the look (width) and hides the long-press list")
        if ed_control("desc:تبويب المطوّل"):
            check(find_scrolling("desc:الرمز في الزاوية", 6, ed_avoid()) is not None and ui.find("desc:العرض أكبر") is None,
                  "the «المطوّل» tab shows the long-press list and hides the look")
        ed_control("desc:تبويب الكل")
        ed_home()
    e = kb.editor()
    saved_before = prefs().get("design")
    dad, sin, ya = DEF["ض"], DEF["س"], DEF["ي"]
    a, b = e.key(sin), e.key(ya)
    ed_drag_to(dad, (a.cx + b.cx) / 2.0, (a.cy + b.cy) / 2.0)
    e2 = kb.wait_editor(lambda e: pos(e, dad) == ("ar", 1, 2), 4)
    check(e2, "drag ض to row 2, 3rd place → editor.tsv has it at row 1 index 2", repr(kb.editor().key(dad)))
    check(e2 and e2.dirty == "1", "the editor marks the change as unsaved (dirty 1)", repr(kb.editor().state))
    cnt, lit = save_state()
    check(cnt == 1 and lit, "the top bar shows «1 تعديل غير محفوظ» and «حفظ» lights up (selected)", "count %d lit %s" % (cnt, lit))
    ks = kb.wait_keys(lambda ks: same_row_between(ks, "ض", "ش", "س", "ي"), 4, dock=True)
    check(ks, "the docked test keyboard shows ض moved at once (between س and ي)",
          " / ".join(" ".join(r) for r in rows_names(kb.keys(dock=True))))
    check(prefs().get("design") == saved_before, "unsaved: the real keyboard's settings are unchanged before «حفظ»")
    shot("editor-dragged")
    # first save goes straight to the profile in use
    press_save()
    if sheet_shown(2.0):
        warn("the very first «حفظ» asked where to save (expected a direct save)")
        ui.tap(SAVE_OVER, 3)
        time.sleep(1.0)
    else:
        ok("the first «حفظ» saves directly")
    rows = None
    for _ in range(10):
        rows = design_rows("ar")
        if rows and len(rows) > 1 and len(rows[1]) > 2 and rows[1][2] == dad:
            break
        time.sleep(0.5)
    check(rows and rows[1][2] == dad, "«حفظ» writes the design (ض at row 2, 3rd)", repr(rows and rows[:2]))
    check(prefs().get("profile") in (None, "إعداداتي"), "saved on the default profile «إعداداتي»", repr(prefs().get("profile")))
    cnt, lit = save_state()
    check(cnt == 0 and not lit, "after «حفظ» nothing is left unsaved (no count, «حفظ» not lit)", "count %d lit %s" % (cnt, lit))
    no_crash("editor save")
    # the real keyboard has it there and it types
    if ensure_kb():
        ks = kb.keys()
        check(same_row_between(ks, "ض", "ش", "س", "ي"), "the real keyboard has ض in row 2 between س and ي after «حفظ»",
              " / ".join(" ".join(r) for r in rows_names(ks)))
        kb.press("ض")
        check(field_text() == "ض", "the moved ض types «ض»", repr(field_text()))
        shot("real-moved")
    # reset to default; the warning when the space is gone; a key moved to another page; leave with «تجاهل»: nothing is saved
    e = ed_open()
    if not e:
        bad("editor again")
        return False
    check(pos(e, dad) == ("ar", 1, 2), "the editor opens on the saved design (ض still moved)", repr(pos(e, dad)))
    if not ed_reset():
        return False
    e = kb.wait_editor(lambda e: pos(e, dad) == ("ar", 0, 0), 4)
    check(e, "«الرجوع للافتراضي» puts the default rows back in the editor", repr(kb.editor().key(dad)))
    sp = DEF.get("مسافة")
    if sp and ed_select(sp):
        ed_control("desc:حذف الزر")
        e = kb.wait_editor(lambda e: e.key(sp) is None, 3)
        check(e and any("العربية" in w and "مسافة" in w for w in e.warns),
              "deleting the space warns (editor_state «warn صفحة العربية لا تحتوي على زر مسافة»)", repr(e and e.warns))
        ed_home()
        check(find_scrolling("~لا تحتوي على زر مسافة", 3, ed_avoid()), "the editor page shows that warning")
        ed_home()
    else:
        bad("select the space key in the editor", repr(sp))
    if ed_select(dad):
        hdr = find_scrolling("desc:الزر المختار ض", 4, ed_avoid())
        check(hdr, "the key panel names the selected key («الزر المختار ض»)")
        ed_control("desc:انقل إلى صفحة English")
        e = kb.wait_editor(lambda e: e.page == "en" and e.key(dad) is not None, 4)
        last = e.row("en", e.nrows("en") - 1) if e else []
        check(e and last and last[-1].id == dad, "«انقل إلى صفحة English» moves ض to the end of the English page's last row",
              repr(e and e.key(dad)))
        ed_chip("ar")
    step("empty row", ed_empty_row, DEF.get("ج"), "ج")
    asked = leave_page()
    check(asked, "leaving with unsaved edits asks (حفظ / تجاهل)")
    if asked:
        ui.tap(DISCARD, 3)
        time.sleep(1.0)
        rows = design_rows("ar")
        check(rows and rows[1][2] == dad, "«تجاهل» drops the edits (saved design unchanged)", repr(rows and rows[:2]))
    e = ed_open()
    check(pos(e, dad) == ("ar", 1, 2) and not (e and e.warns), "after «تجاهل» the editor shows the saved design again",
          repr(pos(e, dad)))
    # reset and save: a later save asks (same profile or a new name)
    ed_reset()
    kb.wait_editor(lambda e: pos(e, dad) == ("ar", 0, 0), 4)
    press_save()
    asked = sheet_shown(3)
    check(asked, "a later «حفظ» asks: «احفظ على «إعداداتي»» / «احفظ باسم جديد»")
    x = ui.dump()
    if asked:
        for spec in (SAVE_OVER, SAVE_NEW, DISCARD):
            check(ui.find(spec, x), "the save sheet offers %s" % spec.lstrip("~").replace("text:", ""))
        o = ui.find(SAVE_OVER, x)
        check(o and "إعداداتي" in o.text, "«احفظ على» names the profile in use «إعداداتي»", repr(o))
        shot("save-sheet")
        ui.tap(SAVE_OVER, 3)
        time.sleep(1.0)
    rows = None
    for _ in range(8):
        rows = design_rows("ar")
        if rows is None or rows[0][0] == dad:
            break
        time.sleep(0.5)
    check(rows is None or rows[0][0] == dad, "reset to default + save writes the default design", repr(rows and rows[:1]))
    if ensure_kb():
        check(rows_names(kb.keys()) == DEFAULT_ROWS, "the real keyboard is back to the default layout",
              " / ".join(" ".join(r) for r in rows_names(kb.keys())))
    no_crash("editor basics")
    return True


def swatch(x, what, exclude=None):
    """The most saturated colour swatch «<what> #RRGGBB» (KeyEditor.palette: what = «لون الزر» / «لون الحرف») shown whole enough
    to tap → (node, 0xRRGGBB)."""
    pat = re.compile("^" + re.escape(what) + r" #([0-9A-F]{6})$")
    best = None
    for n in ui.nodes(x):
        m = pat.match(n.desc)
        if not m or not n.visible or (n.x2 - n.x1) < ui.dp(20) or (n.y2 - n.y1) < ui.dp(20):
            continue
        v = int(m.group(1), 16)
        r, g, b = (v >> 16) & 255, (v >> 8) & 255, v & 255
        sat = max(r, g, b) - min(r, g, b)
        if exclude is not None and v == exclude:
            continue
        if best is None or sat > best[2]:
            best = (n, v, sat)
    return (best[0], best[1]) if best else (None, None)


def pick_colour(what, exclude=None):
    """Scrolls the key panel to the «<what>» swatches, taps one; checks it is then marked (selected). Returns 0xRRGGBB."""
    n = v = None
    for i in range(16):
        x = ui.dump()
        n, v = swatch(x, what, exclude)
        if n is not None:
            break
        if not ui.scroll(True, ed_avoid(), frac=0.3, x=x):
            time.sleep(0.6)   # the page may still be moving: look again before giving up
            if i >= 3:
                break
    if n is None:
        bad("colour swatches «%s #RRGGBB» in the key panel" % what)
        ui.save_dump("no-swatch")
        return None
    x = ui.dump()
    check(ui.find("desc:" + {"لون الزر": "اللون الافتراضي للزر", "لون الحرف": "اللون الافتراضي للحرف"}[what], x),
          "«%s» has its «الافتراضي» choice" % what)
    ui.tap_xy(*n.center)
    time.sleep(0.8)
    m = ui.find("desc:%s #%06X" % (what, v))
    check(m and m.selected, "the tapped swatch «%s #%06X» is marked as the key's colour" % (what, v), repr(m))
    return v


def step(name, fn, *a):
    try:
        return fn(*a)
    except Exception as ex:
        bad("editor step «%s» raised %s: %s" % (name, type(ex).__name__, ex))
        traceback.print_exc()
        return None


def ed_add_key(kind, text=None):
    """«إضافة زر» (KeyEditor.addKeySheet): a text key = field «نص الزر الجديد» + «أضف الحرف»; a command key = its chip «أضف <name>».
    The key goes after the selected key (else at the end of the page's last row). Returns the new key's text, None on failure."""
    if not ed_control("desc:إضافة زر"):
        bad("button «إضافة زر»")
        return None
    f = ui.wait("desc:نص الزر الجديد", 3)
    if not f:
        bad("the «إضافة زر» sheet (field «نص الزر الجديد»)")
        return None
    if kind != "letter":
        if not ui.tap("desc:أضف " + text, 3):
            bad("chip «أضف %s» in the «إضافة زر» sheet" % text)
            ui.key(4)
            return None
        time.sleep(0.6)
        return text
    kb.reset()
    ui.tap_xy(*f.center)
    typed = None
    if _wait_real_kb(4):
        if kb.state().lang != "ar":
            switch_lang("ar")
        if kb.state().page != "ar":
            kb.press("الحروف")
        if kb.type_text(text):
            t = ui.edit_text(ui.focused_edit())
            typed = text if t == text else None
    if typed is None:
        ui.sh("input keycombination 113 29; input keyevent 67")
        ui.text_input("zz")
        typed = "zz"
        warn("typed the new key's text as «zz» (the real keyboard did not type «%s» there)" % text)
    hide_ime()
    if not ui.tap("desc:أضف الحرف", 3):
        bad("button «أضف الحرف»")
        return None
    time.sleep(0.8)
    return typed


def s_editor_heavy():
    """Builds the heavily edited design used by the rest of the suite and checks each edit in the editor and the dock."""
    e = ed_open()
    if not e:
        bad("editor for the heavy design")
        return False
    def_ids()
    dad, sin, ya, zah, tha = DEF["ض"], DEF["س"], DEF["ي"], DEF["ظ"], DEF["ث"]

    def move_dad():
        e = kb.editor()
        start = pos(e, dad)
        a, b = e.key(sin), e.key(ya)
        ed_drag_to(dad, (a.cx + b.cx) / 2.0, (a.cy + b.cy) / 2.0)
        ok1 = check(kb.wait_editor(lambda e: pos(e, dad) == ("ar", 1, 2), 4), "heavy: ض moved to row 2, 3rd")
        if not ok1:
            return False
        # 3.1.3 his words «زر التراجع نبيه فوق»: «↶ تراجع» in the top bar takes the move back, «↷» brings it back
        x = ui.dump()
        u, sv = ui.find("desc:تراجع", x), ui.find(SAVE[0], x)
        check(u is not None and sv is not None and abs(u.center[1] - sv.center[1]) < ui.dp(20), "«↶ تراجع» sits in the top bar beside «حفظ»",
              "%r %r" % (u, sv))
        if ed_control("desc:تراجع"):
            check(kb.wait_editor(lambda e: pos(e, dad) == start, 4), "«تراجع» puts ض back where it was %r" % (start,),
                  repr(kb.editor().key(dad)))
            if ed_control("desc:إعادة"):
                return check(kb.wait_editor(lambda e: pos(e, dad) == ("ar", 1, 2), 4), "«↷» makes the move again (ض row 2, 3rd)",
                             repr(kb.editor().key(dad)))
            bad("the «↷» button in the top bar")
        else:
            bad("the «↶ تراجع» button in the top bar")
        ed_home()
        e = kb.editor()
        a, b = e.key(sin), e.key(ya)
        ed_drag_to(dad, (a.cx + b.cx) / 2.0, (a.cy + b.cy) / 2.0)
        return check(kb.wait_editor(lambda e: pos(e, dad) == ("ar", 1, 2), 4), "heavy: ض moved to row 2, 3rd again")

    def zah_to_end():
        # this one is held past the long-press timeout first, then moved (EditorCanvas: «اضغط عليه شوية واسحب»)
        e = kb.editor()
        r0 = e.row("ar", 0)
        last, prev = r0[-1], r0[-2]
        sgn = 1 if last.cx > prev.cx else -1
        W = ui.screen_size()[0]
        x = max(4, min(W - 4, last.cx + sgn * last.w * 0.42))
        ed_drag_to(zah, x, last.cy, hold_s=0.9)
        e2 = kb.wait_editor(lambda e: pos(e, zah) == ("ar", 0, len(r0)), 4)
        check(e2, "hold ظ, then drag it from row 3 to the end of row 1 → editor.tsv row 0, last place", repr(kb.editor().key(zah)))
        ks = kb.wait_keys(lambda ks: kb.by_name(ks, "ظ") and kb.row_of(ks, kb.by_name(ks, "ظ")) == kb.row_of(ks, kb.by_name(ks, "ص")), 3, dock=True)
        check(ks, "the dock shows ظ in the first letter row at once")

    def new_row():
        e = kb.editor()
        n0 = e.nrows("ar")
        nr = e.newrow("ar")
        if nr is None:
            bad("the «new row» strip (editor.tsv newrow line)")
            return
        folded = False
        if not ed_visible(nr):
            ed_home()
            nr = kb.editor().newrow("ar")
        if not ed_visible(nr) and ui.tap("desc:إخفاء لوحة التجربة", 2, save=False):
            folded = True  # the strip is under the dock: fold the dock for the drag
            time.sleep(1.0)
            nr = kb.editor().newrow("ar")
        ed_drag_to(tha, nr.cx, nr.cy)
        if folded:
            ui.tap("desc:إظهار لوحة التجربة", 2, save=False)
            time.sleep(0.8)
        e2 = kb.wait_editor(lambda e: e.nrows("ar") == n0 + 1 and len(e.row("ar", e.key(tha).row)) == 1
                            and e.key(tha).row == n0, 4)
        check(e2, "dropping ث on the «new row» strip adds a row under the last one holding ث", "rows %d → %d, ث %r" % (
            n0, kb.editor().nrows("ar"), kb.editor().key(tha)))
        ks = kb.wait_keys(lambda ks: kb.by_name(ks, "ث") and len(kb.rows(ks)[kb.row_of(ks, kb.by_name(ks, "ث"))]) == 1, 3, dock=True)
        check(ks, "the dock shows the new row with ث")

    def width():
        shin = DEF["ش"]
        if not check(ed_select(shin), "tapping ش in the editor selects it (editor_state selected)", repr(kb.editor().state)):
            return
        check(find_scrolling("desc:الزر المختار ش", 4, ed_avoid()), "the key panel names the selected key («الزر المختار ش»)")
        e = kb.editor()
        r0 = e.key(shin).w / float(e.key(sin).w)
        ed_control("desc:العرض أكبر")
        ed_control("desc:العرض أكبر")
        e = kb.wait_editor(lambda e: e.key(shin).w / float(e.key(sin).w) > r0 * 1.08, 3) or kb.editor()
        r1 = e.key(shin).w / float(e.key(sin).w)
        check(r1 > r0 * 1.08, "«العرض أكبر» ×2 widens ش (w ratio to س %.2f → %.2f)" % (r0, r1))
        ed_control("desc:العرض أصغر")
        e = kb.wait_editor(lambda e: e.key(shin).w / float(e.key(sin).w) < r1 * 0.97, 3) or kb.editor()
        r2 = e.key(shin).w / float(e.key(sin).w)
        check(r0 < r2 < r1, "«العرض أصغر» narrows it again (%.2f)" % r2)
        check(find_scrolling("desc:العرض 1.25 وحدة", 3, ed_avoid()), "the panel shows the width «العرض 1.25 وحدة»")
        HEAVY["ratio"] = r2
        ks = kb.wait_keys(lambda ks: abs(kb.by_name(ks, "ش").w / float(kb.by_name(ks, "س").w) - r2) <= 0.08 * r2, 3, dock=True)
        ks = ks or kb.keys(dock=True)
        a, b = kb.by_name(ks, "ش"), kb.by_name(ks, "س")
        rd = a.w / float(b.w) if a and b else 0
        check(abs(rd - r2) <= 0.08 * r2, "the dock draws the same width ratio at once (%.2f vs %.2f)" % (rd, r2))

    def text_size():
        ks = kb.keys(dock=True)
        t0 = kb.by_name(ks, "ش").tp
        ed_control("desc:الخط أكبر")
        ed_control("desc:الخط أكبر")
        ks = kb.wait_keys(lambda ks: kb.by_name(ks, "ش").tp > t0, 3, dock=True)
        check(ks, "«الخط أكبر» ×2 grows the label of ش in the dock (textPx %d → %s)" % (
            t0, kb.by_name(kb.keys(dock=True), "ش").tp))
        ks = kb.keys(dock=True)
        check(kb.by_name(ks, "ش").tp > kb.by_name(ks, "س").tp * 1.05, "ش's label is now bigger than س's")
        check(find_scrolling("desc:حجم الخط 120%", 3, ed_avoid()), "the panel shows «حجم الخط 120%»")

    def colours():
        ba = DEF["ب"]
        ed_home()
        if not ed_select(ba):
            bad("select ب")
            return
        v = pick_colour("لون الزر")
        if v is None:
            return
        ks = kb.wait_keys(lambda ks: kb.by_name(ks, "ب").bg & 0xFFFFFF == v, 3, dock=True)
        check(ks, "«لون الزر» #%06X colours ب in the dock (bg)" % v, "%08X" % kb.by_name(kb.keys(dock=True), "ب").bg)
        HEAVY["bg"] = v
        f = pick_colour("لون الحرف", exclude=v)
        if f is None:
            return
        ks = kb.wait_keys(lambda ks: kb.by_name(ks, "ب").fg & 0xFFFFFF == f, 3, dock=True)
        check(ks, "«لون الحرف» #%06X colours ب's letter in the dock (fg)" % f, "%08X" % kb.by_name(kb.keys(dock=True), "ب").fg)
        HEAVY["fg"] = f

    def pop_list():
        ed_home()
        if not ed_select(ya):
            bad("select ي")
            return
        # 3.1 his ask: selecting a key shows everything its long press has, in order
        check(find_scrolling("desc:بالضغط المطوّل يظهر: = ى ئ", 6, ed_avoid()),
              "selecting ي shows what its long press has: «يظهر: = ى ئ»")
        # each item scrolled into view on its own: the list can run under the dock
        x = find_scrolling("desc:اختيار ى", 10, ed_avoid()) and find_scrolling("desc:اختيار ئ", 10, ed_avoid())
        if not check(x, "ي's long-press list shows «ى» and «ئ» (items «اختيار ى» …)",
                     "selected %r page %r" % (kb.editor().selected, kb.editor().page)):
            shot("editor-ya-list")
            ui.save_dump("editor-ya-list")
        f = tap_scrolling("desc:حرف جديد للقائمة", 10, ed_avoid(), pause=0.4)
        if not f:
            bad("field «حرف جديد للقائمة»")
            return
        type_into("desc:حرف جديد للقائمة", "x", "editor «حرف جديد للقائمة»")
        hide_ime()
        n = find_scrolling("desc:حرف جديد للقائمة", 4, ed_avoid())
        if n is None or ui.edit_text(n) != "x":
            warn("editor: «حرف جديد للقائمة» holds %r after the phone keyboard closed" % (n is not None and ui.edit_text(n)))
        ed_control("desc:أضف إلى القائمة")
        check(find_scrolling("desc:احذف x", 3, ed_avoid()), "«أضف إلى القائمة» adds x to ي's list (its «احذف x» button)")
        ed_control("desc:قدّم x")
        # 3.1.1: the list is a row like the popup; tap a letter to pick it, then «شيل»
        ed_control("desc:اختيار ى")
        ed_control("desc:احذف ى")
        check(ui.wait_gone("desc:اختيار ى", 3) and find_scrolling("desc:اختيار x", 3, ed_avoid()),
              "«احذف ى» removes ى from the list")
        ed_home()
        k = dock_key("ي")
        if k:
            pop, _ = long_press_popup(k, dock=True)
            check(pop == ["=", "x", "ئ"], "the dock's long-press on ي shows the edited list at once (= x ئ)", repr(pop))
        # 3.1.1 his ask: the list in the card is laid out like the popup (left to right) and a letter is moved by holding it
        # and sliding it left or right
        if ed_select(ya):
            find_scrolling("desc:اختيار ئ", 10, ed_avoid())
            cells = long_cells()
            if check(len(cells) == 3 and [c[2] for c in cells] == ["=", "x", "ئ"] and cells[0][0] < cells[1][0] < cells[2][0],
                     "the card shows ي's list left to right like the popup (= x ئ)", repr(cells)):
                # the row must sit above the docked test keyboard (a touch there goes to the dock), and the page's scroll
                # must have stopped (a moving ScrollView takes the touch)
                for _ in range(5):
                    time.sleep(1.0)
                    cells = long_cells()
                    x = ui.dump()
                    dt = ui.dock_top(x)
                    # 3.1.3: the big keyboard sits under the card: a touch on it would take a key, not the letter
                    cv = ui.find("desc:لوحة تعديل الأزرار", x)
                    lim = min([v for v in (dt, cv.y1 if cv is not None else None) if v is not None] or [None]) \
                        if (dt is not None or cv is not None) else None
                    if cells and (lim is None or max(c[1] for c in cells) + ui.dp(34) < lim):
                        break
                    ui.scroll(True, ed_avoid(), frac=0.2)
                time.sleep(1.0)
                cells = long_cells()
                (x0, y0, _), (x2, y2, _) = cells[0], cells[2]
                ui.gesture([("DOWN", x2, y2, 0.6), ("MOVE", (x2 + x0) / 2, y2, 0.12), ("MOVE", x0 + 4, y0, 0.25), ("UP", x0 + 4, y0, 0)])
                time.sleep(0.8)
                after = long_cells()
                check([c[2] for c in after] == ["ئ", "=", "x"],
                      "holding ئ and sliding it to the left puts it first (ئ = x)", repr(after))
                # «للخلف →» twice moves it back to the end (the later tests expect = x ئ)
                # the drag leaves ئ selected (a tap on it now would unselect it and hide the buttons)
                if long_sel() != 0:
                    ed_control("desc:اختيار ئ الأول")
                ed_control("desc:أخّر ئ")
                ed_control("desc:أخّر ئ")
                back = long_cells()
                check([c[2] for c in back] == ["=", "x", "ئ"], "«للخلف →» moves ئ back step by step (= x ئ)", repr(back))
                ed_home()
            dock_close_panel()

    def long_cmd():
        kaf = DEF["ك"]
        ed_home()
        if not ed_select(kaf):
            bad("select ك")
            return
        # «بطاقة الزر»: the long-press slot → «أمر» → the chooser; ك has a list (گ), so it asks first
        if not ed_control("desc:مطوّل أمر"):
            bad("the long-press slot «أمر» of the key card")
            return
        if not ed_control("desc:أمر الضغط المطوّل"):
            bad("chooser «أمر الضغط المطوّل»")
            return
        if not ui.wait("text:بدون (القائمة)", 3, save=False) or not sheet_tap("قائمة التحديد والنسخ", 3):
            bad("«قائمة التحديد والنسخ» in the long-press command chooser")
            return
        check(sheet_yes("متابعة"), "a command where there are symbols asks first («متابعة»)")
        time.sleep(0.6)
        check(find_scrolling("text:أمر الضغط المطوّل: قائمة التحديد والنسخ", 3, ed_avoid()),
              "ك's «أمر الضغط المطوّل» now reads «قائمة التحديد والنسخ»")
        check(not ui.find("desc:احذف گ") and not ui.find("desc:اختيار گ"), "setting a long-press command clears ك's list (no «گ»)")
        check(kaf in kb.editor().dots, "the editor marks ك with the gold dot (a command on its long press)", repr(kb.editor().dots))
        ed_home()  # the summary sits at the top of the card: from the canvas down, never past it
        check(find_scrolling("desc:ملخص الزر يكتب ك · مطوّل: قائمة التحديد والنسخ", 6, ed_avoid()),
              "the card's line says «يكتب ك · مطوّل: قائمة التحديد والنسخ»")
        ed_home()
        k = dock_key("ك")
        if k:
            pop, seen = long_press_popup(k, dock=True)
            check(pop is None and seen and seen.panel == "text_menu",
                  "the dock's long-press on ك opens the text menu (no list)", repr(seen))
            dock_close_panel()

    def his_case():
        """His report (Dec 23): a command on ت erased its letter. In «بطاقة الزر» the normal press is locked on the letter
        (only «بدّل الحرف» changes it) and a command goes on the long press."""
        ta = DEF.get("ت")
        if not ta:
            bad("ت in the default layout")
            return
        ed_home()
        if not ed_select(ta):
            bad("select ت")
            return
        check(find_scrolling("desc:بدّل الحرف", 6, ed_avoid()) and not ui.find("desc:أمر الضغط"),
              "a letter key's normal press is locked: «بدّل الحرف», no «أمر الضغط»")
        if not ed_control("desc:مطوّل أمر") or not ed_control("desc:أمر مطوّل تحديد الكل"):
            bad("ت: the long-press chip «تحديد الكل»")
            return
        check(sheet_yes("متابعة"), "ت has a corner symbol: the command asks first")
        time.sleep(0.6)
        ed_home()
        check(find_scrolling("desc:ملخص الزر يكتب ت · مطوّل: تحديد الكل", 6, ed_avoid()),
              "ت's card says «يكتب ت · مطوّل: تحديد الكل»")
        check(ta in kb.editor().dots, "ت gets the gold dot")
        k = dock_key("ت")
        check(k is not None, "the dock still shows ت")
        HEAVY["ta_long"] = bool(k)

    def undo_long():
        """His case: a command where there were symbols asks first, and «تراجع» brings the symbols back."""
        tah = DEF["ط"]
        ed_home()
        if not ed_select(tah):
            bad("select ط")
            return
        if not ed_control("desc:مطوّل أمر") or not ed_control("desc:أمر مطوّل نسخ"):
            bad("ط: the long-press chip «نسخ»")
            return
        check(sheet_yes("متابعة"), "ط has the corner symbol «<»: the command asks first")
        time.sleep(0.6)
        check(tah in kb.editor().dots, "ط gets the gold dot")
        if not ed_control("desc:تراجع"):
            bad("«تراجع» in the key card")
            return
        time.sleep(0.6)
        check(find_scrolling("desc:بالضغط المطوّل يظهر: <", 6, ed_avoid()) and tah not in kb.editor().dots,
              "«تراجع» brings ط's «<» back and takes the dot off")

    def swap_letter():
        """«بدّل الحرف» is the only way to change a letter; a missing letter is warned about; «تراجع» undoes it."""
        dhal = DEF["ذ"]
        ed_home()
        if not ed_select(dhal) or not ed_control("desc:بدّل الحرف"):
            bad("ذ: «بدّل الحرف»")
            return
        f = ui.wait("desc:نص الزر", 3)
        if not f:
            bad("the «بدّل الحرف» sheet (field «نص الزر»)")
            return
        ui.tap_xy(*f.center)
        type_into("desc:نص الزر", "q", "«بدّل الحرف» field")
        hide_ime()
        if not sheet_tap("بدّل", 3):
            bad("«بدّل» in the sheet")
            return
        time.sleep(0.8)
        check(dock_key("q"), "the dock shows the new letter q in place of ذ")
        e = kb.wait_editor(lambda e: any("ذ" in w for w in e.warns), 3) or kb.editor()
        check(any("الحرف ذ غير موجود" in w for w in e.warns), "a red warning says ذ is missing", repr(e.warns))
        ed_control("desc:تراجع")
        time.sleep(0.6)
        check(dock_key("ذ") and not kb.editor().warns, "«تراجع» brings ذ back and the warning goes", repr(kb.editor().warns))

    def reset_one():
        """«أعد الزر إلى أصله»: this key only, back to its default (it stays where it is)."""
        ed_home()
        if not ed_select(zah):
            bad("select ظ")
            return
        e0 = kb.editor()
        w0, p0 = e0.key(zah).w, pos(e0, zah)
        ed_control("desc:العرض أكبر")
        ed_control("desc:العرض أكبر")
        e1 = kb.wait_editor(lambda e: e.key(zah).w > w0 * 1.1, 3)
        check(e1, "ظ is wider before the reset")
        if not ed_control("desc:أعد الزر إلى أصله"):
            bad("«أعد الزر إلى أصله»")
            return
        e2 = kb.wait_editor(lambda e: abs(e.key(zah).w - w0) <= 2, 3) or kb.editor()
        check(abs(e2.key(zah).w - w0) <= 2 and pos(e2, zah) == p0, "«أعد الزر إلى أصله» gives ظ its width back and leaves it in place",
              "%r → %r" % (w0, e2.key(zah)))

    def hint_per_key():
        """His words «او تخصيص ظهورها بالحرف»: the corner symbol of one key hidden; it still comes first on the long press."""
        sad = DEF["ص"]
        ed_home()
        if not ed_select(sad) or not ed_control("desc:الرمز مخفي"):
            bad("ص: «الرمز مخفي»")
            return
        ks = kb.wait_keys(lambda ks: kb.by_name(ks, "ص") and kb.by_name(ks, "ص").hint == "", 3, dock=True) or kb.keys(dock=True)
        k = kb.by_name(ks, "ص")
        s_ = kb.by_name(ks, "ق")
        check(k and k.hint == "" and s_ and s_.hint == "#", "ص's symbol is hidden on the dock, ق's still shows (#)", "%r %r" % (k, s_))
        if k:
            pop, _ = long_press_popup(k, dock=True)
            check(pop and pop[0] == "@", "the hidden «@» is still the first long-press choice of ص", repr(pop))
            dock_close_panel()

    def add_letter():
        ed_home()
        t = ed_add_key("letter", "لا")
        if t:
            k = dock_key(t, 4)
            check(k, "«إضافة زر» → «%s» + «أضف الحرف» adds a key that the dock shows" % t)
            HEAVY["letter"] = t

    def add_cmds():
        got = []
        for name in CMD_KEYS:
            ed_home()
            if ed_add_key("cmd", name) and dock_key(name, 3):
                got.append(name)
        check(got == CMD_KEYS, "«إضافة زر» adds the command keys %s" % "، ".join(CMD_KEYS), "added: %s" % got)

    def lang_key_en():
        # the English page needs its own language key too, else «lang_switch = key» would leave him stuck in English
        if not ed_chip("en"):
            bad("page chip «صفحة %s»" % PAGE_NAMES["en"])
            return
        e = kb.editor()
        n0 = len(e.on("en"))
        ed_home()
        ed_add_key("cmd", "تبديل اللغة")
        e = kb.wait_editor(lambda e: len(e.on("en")) == n0 + 1, 3)
        check(e, "«تبديل اللغة» added to the English page too")
        ed_chip("ar")

    def delete_dash():
        dash = DEF["-"]
        ed_home()
        if not ed_select(dash):
            bad("select «-»")
            return
        if not ed_control("desc:حذف الزر", scrolls=18):
            bad("button «حذف الزر»")
            return
        e = kb.wait_editor(lambda e: e.key(dash) is None, 3)
        check(e, "«حذف الزر» deletes «-» from the editor")
        check(e and not e.warns, "no warning: the letter pages still have delete, enter and space", repr(e and e.warns))
        ks = kb.wait_keys(lambda ks: kb.by_name(ks, "-") is None, 3, dock=True)
        check(ks, "the dock no longer shows «-»")

    def abc_stays():
        if not ed_chip("sym1"):
            bad("page chip «صفحة %s»" % PAGE_NAMES["sym1"])
            return
        e = kb.editor()
        check(e.page == "sym1", "the page chip «صفحة الرموز 1» shows symbols page 1 in the editor", repr(e.state))
        kid = DEF.get("sym1:الحروف")
        if not kid or not e or not e.key(kid):
            bad("«أبج» of symbols page 1 in the editor", repr(kid))
        else:
            ed_select(kid)
            ed_control("desc:حذف الزر")
            time.sleep(0.8)
            check(kb.editor().key(kid) is not None and kb.editor().key(kid).page == "sym1",
                  "«أبج» can't be deleted from the symbol pages (still there)")
            ed_control("desc:انقل إلى صفحة العربية")
            time.sleep(0.8)
            e = kb.editor()
            check(e.page == "sym1" and e.key(kid) is not None and e.key(kid).page == "sym1",
                  "«أبج» can't be moved off the symbol pages either («انقل إلى صفحة العربية» keeps it)", repr(e.key(kid)))
            shot("abc-stays")
        ed_chip("ar")

    for name, fn in (("move ض", move_dad), ("ظ to the end of row 1", zah_to_end), ("new row", new_row), ("width", width),
                     ("text size", text_size), ("colours", colours), ("long-press list", pop_list),
                     ("long-press command", long_cmd), ("his case: a command on ت", his_case), ("undo a long-press command", undo_long),
                     ("«بدّل الحرف» + missing letter + undo", swap_letter), ("reset one key", reset_one),
                     ("corner symbol per key", hint_per_key),
                     ("add a letter key", add_letter), ("add command keys", add_cmds), ("language key on English", lang_key_en),
                     ("delete a key", delete_dash), ("«أبج» stays", abc_stays)):
        if left() < 240:
            bad("time budget: editor step «%s» skipped" % name)
            continue
        say("   -- %s (%s)" % (name, elapsed()))
        step(name, fn)
        no_crash("editor: " + name)
    shot("editor-heavy")
    # save under a new name
    ed_home()
    press_save()
    if not check(sheet_shown(3), "«حفظ» after more edits asks again"):
        return False
    ui.tap(SAVE_NEW, 3)
    time.sleep(0.8)
    check(fill_name("Heavy1"), "«احفظ باسم جديد» takes a name (Heavy1)")
    p = None
    for _ in range(10):
        p = prefs().get("profile")
        if p == "Heavy1":
            break
        time.sleep(0.5)
    check(p == "Heavy1", "saving under a new name makes «Heavy1» the profile in use", repr(p))
    no_crash("editor save as")
    return True


def dock_close_panel():
    st = kb.state(dock=True)
    if st.panel and st.panel != "keyboard":
        n = ui.find("desc:العودة إلى الحروف")
        if n:
            ui.tap_xy(*n.center)
            time.sleep(0.6)


# ====================================================================== 11. the heavy design on the real keyboard
def heavy_on_real(tag="heavy"):
    """Checks every edit of the heavy design on the real keyboard. Returns the keys."""
    if not ensure_kb():
        bad("keyboard for the heavy design (%s)" % tag)
        return None
    ks = kb.keys()
    shot("real-" + tag)
    check(same_row_between(ks, "ض", "ش", "س", "ي"), "[%s] ض is in row 2 between س and ي" % tag,
          " / ".join(" ".join(r) for r in rows_names(ks)))
    z, s_ = kb.by_name(ks, "ظ"), kb.by_name(ks, "ص")
    if z and s_:
        row = kb.rows(ks)[kb.row_of(ks, s_)]
        check(kb.row_of(ks, z) == kb.row_of(ks, s_) and row[-1].name == "ظ", "[%s] ظ is the last key of the first letter row" % tag,
              " ".join(kb.names(row)))
    else:
        bad("[%s] ظ and ص on the keyboard" % tag)
    t = kb.by_name(ks, "ث")
    check(t and len(kb.rows(ks)[kb.row_of(ks, t)]) == 1, "[%s] ث is alone in its own new row" % tag)
    check(kb.by_name(ks, "-") is None, "[%s] the deleted «-» is gone" % tag)
    for n in CMD_KEYS:
        check(kb.by_name(ks, n) is not None, "[%s] the added command key «%s» is there" % (tag, n))
    if HEAVY.get("letter"):
        check(kb.by_name(ks, HEAVY["letter"]) is not None, "[%s] the added letter key «%s» is there" % (tag, HEAVY["letter"]))
    a, b = kb.by_name(ks, "ش"), kb.by_name(ks, "س")
    if "ratio" in HEAVY and a and b:
        r = a.w / float(b.w)
        check(abs(r - HEAVY["ratio"]) <= 0.08 * HEAVY["ratio"] and r > 1.02,
              "[%s] ش keeps its width ratio (%.2f, editor %.2f)" % (tag, r, HEAVY["ratio"]))
    if a and b:
        check(a.tp > b.tp * 1.05, "[%s] ش keeps its bigger text (%d vs %d px)" % (tag, a.tp, b.tp))
    ba = kb.by_name(ks, "ب")
    if "bg" in HEAVY and ba:
        check(ba.bg & 0xFFFFFF == HEAVY["bg"], "[%s] ب keeps its own key colour #%06X" % (tag, HEAVY["bg"]), "%08X" % ba.bg)
    if "fg" in HEAVY and ba:
        check(ba.fg & 0xFFFFFF == HEAVY["fg"], "[%s] ب keeps its own text colour #%06X" % (tag, HEAVY["fg"]), "%08X" % ba.fg)
    return ks


def s_heavy_real():
    ks = heavy_on_real("heavy")
    if not ks:
        return
    for name in ("ض", "ظ", "ث"):
        clear_field()
        kb.press(name)
        check(field_text() == name, "the moved %s types «%s»" % (name, name), repr(field_text()))
    if HEAVY.get("letter"):
        clear_field()
        kb.press(HEAVY["letter"])
        check(field_text() == HEAVY["letter"], "the added letter key types «%s»" % HEAVY["letter"], repr(field_text()))
    # the edited long-press list
    clear_field()
    y = kb.by_name(kb.keys(), "ي")
    pop, _ = long_press_popup(y)
    check(pop == ["=", "x", "ئ"], "long-press ي shows the edited list in order (= x ئ)", repr(pop))
    clear_field()
    kb.long_slide(y, 1, 3, long_ms(), kb.state())
    check(field_text() == "x", "sliding to the 2nd choice types the added «x»", repr(field_text()))
    # long-press command instead of a list
    k = kb.by_name(kb.keys(), "ك")
    pop, seen = long_press_popup(k)
    check(pop is None and seen and seen.panel == "text_menu", "long-press ك runs its command: the text menu (no list)", repr(seen))
    names = set(kb.state().named_xy("menu"))
    check({"تحديد_الكل", "تحديد_كلمة", "نسخ", "قص", "لصق"} <= names, "the text menu has تحديد الكل، تحديد كلمة، نسخ، قص، لصق",
          repr(names))
    shot("text-menu")
    close_panel()
    # his case: ت types ت, its long press selects all
    if HEAVY.get("ta_long"):
        clear_field()
        kb.press("ت")
        check(field_text() == "ت", "a tap on ت still types «ت» (its long press is «تحديد الكل»)", repr(field_text()))
        clear_field()
        kb.type_text("مرحبا")
        k = kb.by_name(kb.keys(), "ت")
        pop, seen = long_press_popup(k)
        check(pop is None and field_text() == "مرحبا", "long-press ت opens no list and types nothing", repr((pop, field_text())))
        kb.press("ب")
        check(field_text() == "ب", "long-press ت selected all the text: the next letter replaces it", repr(field_text()))
        clear_field()
    # «أبج» still on the symbol page
    kb.press("الرموز")
    page_is("sym1")
    check(kb.by_name(kb.keys(), "الحروف") is not None, "symbols page 1 still has «أبج»")
    kb.press("الحروف")
    page_is("ar")
    no_crash("heavy design")


# ====================================================================== 12. saved settings (profiles)
def s_profiles():
    if not open_page("profiles"):
        bad("page profiles")
        return
    x = ui.dump()
    check(ui.find("text:الإعدادات المحفوظة", x), "the profiles page «الإعدادات المحفوظة»")
    mine, heavy = ui.find("text:إعداداتي", x), ui.find("text:Heavy1", x)
    check(mine and heavy, "it lists «إعداداتي» and «Heavy1»")
    check(ui.find("text:المستخدمة الآن", x) and ui.find("desc:استخدم إعداداتي", x) and not ui.find("desc:استخدم Heavy1", x)
          and ui.find("desc:حذف إعداداتي", x) and not ui.find("desc:حذف Heavy1", x)
          and ui.find("desc:تغيير اسم Heavy1", x) and ui.find("desc:تغيير اسم إعداداتي", x),
          "«Heavy1» is «المستخدمة الآن»: «استخدم» and «حذف» only on the other one, «تغيير الاسم» on both")
    shot("profiles")
    if not (mine and heavy):
        return

    def switch(name):
        if not tap_scrolling("desc:استخدم " + name, 3, pause=0.8):
            return False
        for _ in range(10):
            if prefs().get("profile") == name:
                return True
            time.sleep(0.5)
        return False

    check(switch("إعداداتي"), "«استخدم إعداداتي» switches to it (profile setting)", repr(prefs().get("profile")))
    x = ui.dump()
    check(ui.find("desc:استخدم Heavy1", x) and not ui.find("desc:استخدم إعداداتي", x),
          "the page then marks «إعداداتي» as in use («استخدم Heavy1» offered)")
    if ensure_kb():
        check(rows_names(kb.keys()) == DEFAULT_ROWS, "«إعداداتي» brings back its own (default) layout on the real keyboard",
              " / ".join(" ".join(r) for r in rows_names(kb.keys())))
    if not open_page("profiles"):
        return
    check(switch("Heavy1"), "«استخدم Heavy1» switches back", repr(prefs().get("profile")))
    ks = heavy_on_real("profile-back")
    no_crash("profiles")
    return ks


# ====================================================================== 13. live dock on a settings page + «تجاهل»
def s_live_dock():
    """The «صف الأرقام» switch of «الكتابة والاقتراحات» (Pages.Typing; a switch's desc is its title)."""
    if not open_page("typing"):
        bad("page typing for the live dock")
        return
    unfold_dock()
    kb.wait_keys(lambda ks: True, 4, dock=True)
    before = kb.state(dock=True)
    sw = find_scrolling("desc:صف الأرقام", 6)
    if not check(sw and sw.checkable, "page «typing» has the «صف الأرقام» switch", repr(sw)):
        ui.save_dump("no-numrow-switch")
        return
    was = sw.checked
    saved = prefs().get("number_row")
    want = 0 if before.int("numrow", 1) == 1 else 1
    ui.tap_xy(*sw.center)
    time.sleep(0.8)
    st = kb.wait_state(lambda s: s.int("numrow") == want, 4, dock=True)
    check(st, "the «صف الأرقام» switch changes the dock at once (numrow %d)" % want, repr(kb.state(dock=True)))
    x = ui.dump()
    sw2 = ui.find("desc:صف الأرقام", x)
    check(sw2 and sw2.checked != was, "the switch shows its new state", repr(sw2))
    cnt, lit = save_state(x)
    check(cnt == 1 and lit, "the top bar counts «1 تعديل غير محفوظ» and lights «حفظ»", "count %d lit %s" % (cnt, lit))
    check(prefs().get("number_row") == saved, "…but the real keyboard's setting is unchanged until «حفظ»")
    shot("dock-live-numrow")
    asked = leave_page()
    check(asked, "leaving the page with an unsaved change asks (حفظ / تجاهل)")
    if asked:
        ui.tap(DISCARD, 3)
        time.sleep(1.0)
        check(prefs().get("number_row") == saved, "«تجاهل» keeps the saved number row setting")
    no_crash("live dock")


def saved_has_lang_key():
    """The saved design has a «تبديل اللغة» key (tap or long-press command k:lang) on ar, en or the number row (Pages.hasLangKey)."""
    d = design_json()
    if not d:
        return False  # the default design has none
    for page in ("ar", "en", "numrow"):
        for r in (d.get("pages", {}).get(page) or []):
            for k in r:
                if "k:lang" in (k.get("c"), k.get("lc")):
                    return True
    return False


def s_settings_ui():
    """A slider and choice chips (Ui.sliderRow «<title> أكثر» / «<title> القيمة», Ui.choiceRow «<title>: <label>») reach the dock at
    once; the languages page points out a setting that would leave him with no way to switch; «تجاهل» drops it all."""
    if not open_page("motion"):
        bad("page motion")
        return
    unfold_dock()
    st0 = kb.wait_state(lambda s: s.int("long_ms") is not None, 4, dock=True)
    lm0 = st0.int("long_ms") if st0 else 350
    saved = {k: prefs().get(k) for k in ("long_ms", "popup_effect", "langs", "lang_switch")}
    title = "مدة الضغط المطوّل"
    plus = find_scrolling("desc:%s أكثر" % title, 5)
    if check(plus, "page motion: slider «%s» with its «+» step («%s أكثر»)" % (title, title)):
        ui.tap_xy(*plus.center)
        st = kb.wait_state(lambda s: s.int("long_ms") == lm0 + 50, 4, dock=True)
        check(st, "«+» makes the dock's long-press delay %d ms at once" % (lm0 + 50), repr(kb.state(dock=True).get("long_ms")))
        v = find_scrolling("desc:%s القيمة" % title, 2)
        check(v and v.text == "%d ms" % (lm0 + 50), "the slider's value shows «%d ms»" % (lm0 + 50), repr(v))
    ui.scroll_top((), times=8, force=True)
    ui.SCROLL_DEPTH[0] = 0
    time.sleep(0.5)
    chip = tap_scrolling("desc:تأثير الضغط: موجة", 5)
    if check(chip, "page motion: choice chip «تأثير الضغط: موجة» (3.1)"):
        st = kb.wait_state(lambda s: (s.get("press") or "").startswith("ripple "), 4, dock=True)
        check(st, "picking «موجة» gives the dock the ripple press effect at once", repr(kb.state(dock=True).get("press")))
    v = find_scrolling("desc:سرعة تأثير الضغط على الحرف القيمة", 5)
    check(v and v.text == "100%", "the press-effect speed slider shows its percentage «100%»", repr(v))
    chip = tap_scrolling("desc:شكل الانبثاق: قفزة", 9)
    if check(chip, "page motion: choice chip «شكل الانبثاق: قفزة»"):
        st = kb.wait_state(lambda s: (s.get("popup_ms") or "").endswith(" bounce"), 4, dock=True)
        check(st, "picking «قفزة» gives the dock the bounce popup effect at once", repr(kb.state(dock=True).get("popup_ms")))
        c2 = ui.find("desc:شكل الانبثاق: قفزة")
        check(c2 and c2.selected, "the picked chip is marked", repr(c2))
    if leave_page():
        ui.tap(DISCARD, 3)
        time.sleep(1.0)
    else:
        bad("leaving page motion with unsaved changes asks")
    if not open_page("languages"):
        bad("page languages")
        return
    if tap_scrolling("desc:طريقة تبديل اللغة: زر اللغة", 5):
        has_key = saved_has_lang_key()
        w = find_scrolling("~لا يحتوي على زر «تبديل اللغة»", 3)
        if has_key:
            check(not w, "«زر اللغة» with his «تبديل اللغة» key in the layout: no warning")
        else:
            check(w, "«زر اللغة» without a «تبديل اللغة» key in the layout: the page warns he couldn't switch")
    else:
        bad("choice chip «طريقة تبديل اللغة: زر اللغة»")
    if tap_scrolling("desc:لغات لوحة المفاتيح: العربية فقط", 5):
        check(find_scrolling("~لغة واحدة فقط", 3), "«العربية فقط»: the page says switching does nothing with one language")
        st = kb.wait_state(lambda s: s.get("langs") == "ar", 4, dock=True)
        check(st, "the dock has only Arabic at once (langs ar)", repr(kb.state(dock=True).get("langs")))
    else:
        bad("choice chip «لغات لوحة المفاتيح: العربية فقط»")
    if leave_page():
        ui.tap(DISCARD, 3)
        time.sleep(1.0)
    else:
        bad("leaving page languages with unsaved changes asks")
    after = {k: prefs().get(k) for k in saved}
    check(after == saved, "«تجاهل» left the saved delay, effect and languages as they were", "%r → %r" % (saved, after))
    no_crash("settings ui")


# ====================================================================== 14. his phrases (settings page)
def s_phrases():
    """«الاختصارات» (PhrasesPage): fields «الحروف» / «الجملة», buttons «أضف الاختصار» / «حفظ التعديل» / «إلغاء», items «تعديل <k>» /
    «حذف <k>»."""
    if not open_page("phrases"):
        bad("page phrases")
        return
    x = ui.dump()
    check(ui.find("text:الس", x) and ui.find("text:" + PHRASE, x), "the phrases page shows his example «الس» → «%s»" % PHRASE)
    check(ui.find("desc:تعديل الس", x) and ui.find("desc:حذف الس", x), "his example has its «تعديل» and «حذف» buttons")
    shot("phrases")
    # «تعديل» fills the form; «إلغاء» empties it again (nothing changes)
    if ui.tap("desc:تعديل الس", 3, save=False):
        time.sleep(0.8)
        hide_ime()
        b = find_scrolling("desc:حفظ التعديل", 4)
        f = ui.find("desc:الحروف")
        check(b and f and ui.edit_text(f) == "الس" and ui.find("desc:إلغاء"),
              "«تعديل الس» puts «الس» in the form and offers «حفظ التعديل» / «إلغاء»", repr(f))
        tap_scrolling("desc:إلغاء", 3)
        check(find_scrolling("desc:أضف الاختصار", 3) and not ui.find("desc:إلغاء"), "«إلغاء» goes back to «أضف الاختصار»")
        cnt, _ = save_state()
        check(cnt == 0, "opening and cancelling an edit changes nothing (no unsaved count)", "count %d" % cnt)
    else:
        bad("button «تعديل الس»")
    added = False

    def still_here(step):
        # a Back that lands after the keyboard already went would leave the page: say which step, so it is not hidden
        if ui.find("desc:الحروف") or find_scrolling("desc:الحروف", 3):
            return True
        warn("phrases: the page was left after %s (%s)" % (step, ui.current_activity() if hasattr(ui, "current_activity") else "?"))
        shot("phrases-left-" + step.replace(" ", "-"))
        return False

    kf = tap_scrolling("desc:الحروف", 5, pause=0.5)
    if kf:
        type_into("desc:الحروف", "brb", "phrases «الحروف»")
        still_here("typing brb")
        pf = tap_scrolling("desc:الجملة", 4, pause=0.5)
        if pf:
            f1 = ui.find("desc:الحروف")
            if f1 is not None and ui.edit_text(f1) != "brb":
                warn("phrases: «الحروف» lost «brb» when «الجملة» was tapped (now %r)" % ui.edit_text(f1))
            type_into("desc:الجملة", "be right back", "phrases «الجملة»")
            still_here("typing the sentence")
            f1, f2 = ui.find("desc:الحروف"), ui.find("desc:الجملة")
            check(f1 is not None and ui.edit_text(f1) == "brb" and f2 is not None and ui.edit_text(f2) == "be right back",
                  "the phrases form holds «brb» and «be right back» before «أضف الاختصار»",
                  repr((f1 and ui.edit_text(f1), f2 and ui.edit_text(f2))))
            if tap_scrolling("desc:أضف الاختصار", 4):
                time.sleep(0.8)
                still_here("«أضف الاختصار»")
                ui.scroll_top(force=True, times=3)
                added = find_scrolling("desc:تعديل brb", 4) is not None
    if not check(added, "adding a shortcut on the phrases page (brb → be right back) lists it («تعديل brb»)"):
        shot("phrases-added")
        ui.save_dump("phrases-added")
    if added:
        cnt, lit = save_state()
        check(cnt == 1 and lit, "the new shortcut is one unsaved change", "count %d lit %s" % (cnt, lit))
        press_save()
        if sheet_shown(3):
            ui.tap(SAVE_OVER, 3)
            time.sleep(1.0)
        ph = prefs().get("phrases") or ""
        try:
            lst = json.loads(ph) if ph else []
        except ValueError:
            lst = []
        check({"k": "brb", "v": "be right back"} in [{"k": o.get("k"), "v": o.get("v")} for o in lst if isinstance(o, dict)],
              "«حفظ» saves the new shortcut in the phrases setting", ph[:200])
        check(any(isinstance(o, dict) and o.get("k") == "الس" for o in lst), "his example «الس» is kept", ph[:200])
    else:
        ui.save_dump("phrases-add")
        set_prefs({"phrases": json.dumps([{"k": "الس", "v": PHRASE}, {"k": "brb", "v": "be right back"}], ensure_ascii=False)},
                  "phrases (fallback)")
    if ensure_kb():
        switch_lang("en")
        s = typed_sugs("brb", 1)
        check(s and s[0][0] == "be right back", "typing «brb» shows his phrase «be right back» first", repr([x[0] for x in s]))
        if s and s[0][0] == "be right back":
            kb.tap(s[0][1], s[0][2])
            time.sleep(0.5)
            check(field_text() == "be right back ", "tapping it replaces the shortcut", repr(field_text()))
        switch_lang("ar")
    no_crash("phrases")


# ====================================================================== 15. language switch: key only
def s_lang_key():
    if not set_prefs({"lang_switch": "key", "emoji_style": "noto"}, "lang_switch key + emoji style noto"):
        return
    if not ensure_kb():
        return
    sp = space_key()
    check(sp and "‹" not in sp.label and "›" not in sp.label, "lang_switch=key: the space shows no ‹ › (%r)" % (sp and sp.label))
    swipe_space(1)
    time.sleep(0.6)
    st = kb.state()
    check(st.lang == "ar" and field_text() == "", "lang_switch=key: a swipe on space switches nothing and types nothing",
          "%r %r" % (st.lang, field_text()))
    kb.press("تبديل اللغة")
    check(kb.wait_state(lambda s: s.lang == "en" and s.page == "en", 3), "the «تبديل اللغة» key switches to English")
    kb.press("تبديل اللغة")
    check(kb.wait_state(lambda s: s.lang == "ar" and s.page == "ar", 3), "the «تبديل اللغة» key switches back to Arabic")
    no_crash("lang key")
    # the emoji style setting (same settings write)
    kb.press("الرموز التعبيرية")
    st = kb.wait_state(lambda s: s.panel == "emoji", 5)
    check(st and st.get("emoji_style") == "noto", "the emoji style setting reaches the panel (noto)", repr(st and st.get("emoji_style")))
    st = kb.wait_state(lambda s: (s.get("emoji_font") or "").endswith(" 1"), 20)
    if st:
        ok("the Noto emoji font is in use (emoji_font %s)" % st.get("emoji_font"))
        shot("emoji-noto")
    else:
        warn("the Noto emoji font did not load here (download needs the network): %r" % kb.state().get("emoji_font"))
    close_panel()
    no_crash("emoji style")


# ====================================================================== 16. copy / paste / cut / select keys and the text menu
def s_text_keys():
    if not ensure_kb():
        bad("keyboard for the text keys")
        return
    ui.text_input("hello world")
    time.sleep(0.4)
    kb.press("تحديد الكل")
    kb.press("نسخ")
    ui.key(123)
    time.sleep(0.3)
    kb.press("لصق")
    check(field_text() == "hello worldhello world", "keys «تحديد الكل» + «نسخ» + «لصق» duplicate the text", repr(field_text()))
    kb.press("تحديد الكل")
    kb.press("قص")
    check(field_text() == "", "keys «تحديد الكل» + «قص» cut everything", repr(field_text()))
    kb.press("لصق")
    check(field_text() == "hello worldhello world", "«لصق» puts the cut text back", repr(field_text()))
    clear_field()
    ui.text_input("hello world")
    ui.key(123)
    ui.key(21, 21)
    time.sleep(0.3)
    kb.press("تحديد كلمة")
    kb.press("قص")
    t = field_text() or ""
    check("world" not in t and t.startswith("hello"), "«تحديد كلمة» selects the word at the cursor (cut → %r)" % t)
    # the text menu (long-press ك)
    clear_field()
    ui.text_input("abc")
    k = kb.by_name(kb.keys(), "ك")
    pop, seen = long_press_popup(k)
    if not check(seen and seen.panel == "text_menu", "long-press ك opens the text menu", repr(seen)):
        return
    m = kb.state().named_xy("menu")
    kb.tap(*m["تحديد_الكل"])
    time.sleep(0.4)
    check(kb.state().panel == "text_menu", "«تحديد الكل» in the menu keeps the menu open")
    m = kb.state().named_xy("menu")
    kb.tap(*m["نسخ"])
    check(kb.wait_state(lambda s: s.panel == "keyboard", 3), "«نسخ» in the menu copies and closes it")
    ui.key(123)
    time.sleep(0.3)
    long_press_popup(kb.by_name(kb.keys(), "ك"))
    m = kb.state().named_xy("menu")
    if "لصق" in m:
        kb.tap(*m["لصق"])
        time.sleep(0.5)
    check(field_text() == "abcabc", "«لصق» in the menu pastes (abcabc)", repr(field_text()))
    close_panel()
    no_crash("text keys")


# ====================================================================== 17. clipboard
def copy_ascii(t):
    """Puts t in the test field and copies it with Ctrl+C (the keyboard's clipboard listener sees the copy)."""
    ui.sh("input keycombination 113 29; input keyevent 67")
    ui.text_input(t)
    ui.sh("input keycombination 113 29; input keycombination 113 31")
    time.sleep(0.7)


def s_copy_history():
    """3.1.6 his words «لما نسخ بحرف مخصصه للنسخ زي ن يعطي تم نسخ ومانلقاش ف حافطة … حتي ق قص»: a copy or a cut made by the
    keyboard's own command (the same command a letter's long press runs) goes into the clipboard history, and pastes."""
    if not ensure_kb():
        bad("keyboard for copy into the history")
        return
    st = kb.wait_state(lambda s: len(s.named_xy("edit_row")) >= 3, 4)
    if not check(st, "the select all / copy / paste pills", repr(kb.state().all("edit_row"))):
        return
    er = st.named_xy("edit_row")
    clear_field()
    ui.text_input("delta4copy")
    time.sleep(0.4)
    kb.tap(*er["تحديد_الكل"])
    time.sleep(0.4)
    kb.tap(*er["نسخ"])
    time.sleep(1.2)
    st = open_clip()
    texts = [c["text"] for c in (st.clips if st else [])]
    check("delta4copy" in texts, "a copy made by the keyboard's «نسخ» is in the clipboard history", repr(texts[:5]))
    shot("copy-history")
    close_panel()
    clear_field()
    ui.text_input("echo5cut")
    time.sleep(0.4)
    kb.tap(*er["تحديد_الكل"])
    time.sleep(0.4)
    if "الكلمة" in er:
        kb.tap(*er["الكلمة"])
        m = kb.wait_state(lambda s: s.panel == "text_menu" and s.named_xy("menu"), 3)
        mm = m.named_xy("menu") if m else {}
        if check("قص" in mm, "the text menu has «قص»", repr(list(mm))):
            kb.tap(*mm["قص"])
            time.sleep(1.2)
            check(field_text() == "", "«قص» took the text out (%r)" % field_text())
            st = open_clip()
            texts = [c["text"] for c in (st.clips if st else [])]
            check("echo5cut" in texts, "a cut made by the keyboard's «قص» is in the clipboard history", repr(texts[:5]))
            close_panel()
    kb.wait_state(lambda s: s.panel == "keyboard", 3)
    kb.tap(*er["لصق"])
    time.sleep(0.8)
    check(field_text() == "echo5cut", "and it pastes (%r)" % field_text())
    clear_field()
    copy_timing_checks()


def copy_timing_checks():
    """3.1.6 his words «نلقاه في الحافظة بس يطول مايظهر»: with a full history (40 copies), a copy shows in the open clipboard
    at once, and a copy made while the keyboard is hidden is there as soon as the keyboard opens. Timed, no waiting loops
    in the app (the app reads the clip once when it opens)."""
    if not set_prefs({"clip_max": 50}, "a big clipboard"):
        return
    if not ensure_kb():
        bad("keyboard for the copy timing")
        return
    for i in range(40):
        copy_ascii("fill%02d some longer text to make the history heavy %d" % (i, i * 7919))
    clear_field()
    ui.text_input("foxtrot6open")
    st = open_clip()
    if not check(st, "the clipboard opens with 40 copies", repr(kb.state().panel)):
        return
    t0 = time.time()
    ui.sh("input keycombination 113 29; input keycombination 113 31")
    st = kb.wait_state(lambda s: s.clips and s.clips[0]["text"] == "foxtrot6open", 6)
    dt = time.time() - t0
    say("   copy → top of the open clipboard: %.2f s" % dt)
    check(st and dt < 0.8, "a copy shows at the top of the open clipboard in %.2f s (limit 0.8 s)" % dt, repr([c["text"] for c in kb.state().clips[:2]]))
    close_panel()
    clear_field()
    ui.text_input("golf7hidden")
    ui.key(4)                      # back: the keyboard hides, the field keeps its text
    time.sleep(1.5)
    ui.sh("input keycombination 113 29; input keycombination 113 31")
    time.sleep(0.5)
    FIELD["opened"] = False
    if ensure_kb(clear=False):
        t0 = time.time()
        st = open_clip()
        st = kb.wait_state(lambda s: s.clips and s.clips[0]["text"] == "golf7hidden", 6)
        dt = time.time() - t0
        check(st and dt < 4, "a copy made with the keyboard hidden is in the clipboard when it opens (%.1f s)" % dt,
              repr([c["text"] for c in kb.state().clips[:2]]))
        shot("copy-hidden")
        close_panel()
    clear_field()
    set_prefs({"clip_max": None}, "clipboard size back")


def open_clip(timeout=5, tab="clip"):
    """Opens the clipboard; 3.1.13 it opens on the tab used last, so it turns to tab (None: leave it where it opened)."""
    st = open_clip_raw(timeout)
    if st and tab and st.get("clip_tab_on") != tab:
        tabs = st.named_xy("clip_tab")
        if tab in tabs:
            kb.tap(*tabs[tab])
            st = kb.wait_state(lambda s: s.panel == "clipboard" and s.get("clip_tab_on") == tab and s.get("clip_page_x") == "0", timeout) or st
    return st


def open_clip_raw(timeout=5):
    close_panel()
    if kb.by_name(kb.keys(), "الحافظة") is None:
        # a design of his own without the «الحافظة» key (the update check): the bar's 📋 tool, the way he opens it
        st = kb.wait_state(lambda s: any(v.split()[0] == "الحافظة" for v in s.all("bar_tool")), 4)
        xy = None
        for v in (st.all("bar_tool") if st else []):
            q = v.split()
            if q[0] == "الحافظة":
                xy = (int(q[-2]), int(q[-1]))
        if xy is None:
            print("   no «الحافظة» key or bar tool; bar: %r" % (kb.state().all("bar_tool"),), flush=True)
            return None
        kb.tap(*xy)
    elif not kb.press("الحافظة"):
        return None
    return kb.wait_state(lambda s: s.panel == "clipboard" and (s.clip_count is not None or s.get("clip_tab_on") not in (None, "clip")), timeout)


def clip_scroll_to(text, tries=5):
    """Scrolls the clipboard list until the copy «text» is in view (3.1.1: tabs on top and the bottom bar leave fewer rows
    in view). The state with it, or None."""
    for i in range(tries):
        st = kb.state()
        if st.clip(text):
            return st
        ys = [c["y"] for c in st.clips]
        if not ys:
            return None
        cx = st.clips[0]["x"]
        y1, y0 = max(ys), min(ys)
        down = i < tries - 2
        ui.swipe(cx, y1 if down else y0, cx, (y1 if down else y0) - ui.dp(120) * (1 if down else -1), 450)
        time.sleep(0.8)
    st = kb.state()
    return st if st.clip(text) else None


def clip_menu_act(st, text, act):
    c = st.clip(text)
    if not c:
        st = clip_scroll_to(text) or st
        c = st.clip(text)
    if not c:
        return False
    m = st.indexed_xy("clip_menu").get(c["i"])
    if not m:
        return False
    kb.tap(*m)
    s2 = kb.wait_state(lambda s: act in s.named_xy("clip_act"), 3)
    if not s2:
        return False
    xy = s2.named_xy("clip_act")[act]
    kb.tap(*xy)
    time.sleep(0.6)
    return True


def pinned_order(st):
    return [c["text"] for c in st.clips if c["pinned"]]


def add_screenshot():
    """Puts a new screenshot in /sdcard/Pictures/Screenshots and makes sure the media store knows it."""
    name = "Screenshot_%s_midadtest.png" % time.strftime("%Y%m%d-%H%M%S")
    path = "/sdcard/Pictures/Screenshots/" + name
    ui.sh("mkdir -p /sdcard/Pictures/Screenshots; screencap -p %s" % path)
    ui.sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://%s" % path)
    for _ in range(10):
        if name in ui.sh("content query --uri content://media/external/images/media --projection _display_name"):
            return True
        time.sleep(0.5)
    ui.sh("content insert --uri content://media/external/images/media --bind _display_name:s:%s --bind relative_path:s:Pictures/Screenshots/ "
          "--bind mime_type:s:image/png" % ("x" + name))
    ui.sh("screencap -p /sdcard/Pictures/Screenshots/x%s" % name)
    return ("x" + name) in ui.sh("content query --uri content://media/external/images/media --projection _display_name")


def set_clock(epoch):
    t = time.gmtime(epoch)
    return ui.sh("date -u %s" % time.strftime("%m%d%H%M%Y.%S", t))


def s_clipboard():
    ui.sh("pm revoke %s android.permission.READ_MEDIA_IMAGES" % PKG)
    if not set_prefs({"clip_max": 10, "clip_keep": None, "lang_switch": None, "emoji_style": None}, "clipboard (+ lang switch, emoji back)"):
        return
    if not ensure_kb():
        bad("keyboard for the clipboard")
        return
    for t in ("alpha1", "bravo2", "charlie3"):
        copy_ascii(t)
    clear_field()
    st = open_clip()
    if not check(st, "the «الحافظة» key opens the clipboard panel", repr(kb.state())):
        return
    st = kb.wait_state(lambda s: s.clips and s.clips[0]["text"] == "charlie3", 3) or kb.state()
    top = st.clips[0] if st.clips else None
    check(top and top["text"] == "charlie3" and top["latest"], "the newest copy is on top as «آخر منسوخ»", repr(st.clips[:3]))
    # 3.1.4 his words «حول كلمة المثبتة والمنسوخ واخر نسخ … ايقونة هذي ادائرة زي ساعة»: no headings, a small clock on the
    # newest copy (top right of its row)
    x = ui.dump(windows=True)
    check(not ui.find("text:آخر منسوخ", x) and not ui.find("text:المثبّتة", x) and not ui.find("text:المنسوخ", x)
          and st.get("clip_heads") == "0", "no «آخر منسوخ» / «المثبّتة» / «المنسوخ» headings in the clipboard")
    ck = st.xy("clip_clock")
    check(ck and top and ck[0] > top["x"] and abs(ck[1] - top["y"]) < ui.dp(21),
          "the newest copy has the small clock at the top right of its row", "%r %r" % (ck, top))
    # 3.1.13: the offer to allow screenshots sits in «الصور»
    sp = open_clip(tab="pics")
    sp = kb.wait_state(lambda s: s.get("clip_tab_on") == "pics" and s.get("clip_perm") is not None, 4) or sp
    check(sp and sp.get("clip_perm") is not None, "without the photo permission «الصور» offers to allow screenshots (clip_perm)",
          repr(sp and sp.get("clip_tab_on")))
    st = open_clip(tab="clip") or st
    shot("clipboard-latest")
    # pin two
    for t in ("alpha1", "bravo2"):
        st = kb.state()
        check(clip_menu_act(st, t, "pin") and kb.wait_state(lambda s: s.clip(t) and s.clip(t)["pinned"], 3),
              "⋮ → «ثبّت» pins «%s»" % t, repr(kb.state().clips))
    st = kb.state()
    lat = [c for c in st.clips if c["latest"]]
    pins = [c for c in st.clips if c["pinned"]]
    check(lat and pins and lat[0]["y"] < min(c["y"] for c in pins), "«آخر منسوخ» stays above the pinned ones",
          repr(st.clips))
    shot("clipboard-pinned")
    # reorder pinned by dragging ≡
    order = pinned_order(st)
    if len(order) == 2:
        p0, p1 = st.clip(order[0]), st.clip(order[1])
        h = st.indexed_xy("clip_handle").get(p1["i"])
        if h:
            dy = p1["y"] - p0["y"]
            # 3.1.4: no ≡ handle (as in Tamam): hold the row, then slide it
            ui.gesture([("DOWN", h[0], h[1], 0.9), ("MOVE", h[0], h[1] - dy * 0.3, 0.05), ("MOVE", h[0], h[1] - dy * 0.7, 0.05),
                        ("MOVE", h[0], h[1] - dy * 1.15, 0.3), ("UP", h[0], h[1] - dy * 1.15, 0)])
            s2 = kb.wait_state(lambda s: pinned_order(s) == order[::-1], 3)
            check(s2, "holding a pinned row and sliding it reorders the pinned items (%s → %s)" % (order, pinned_order(kb.state())))
        else:
            bad("a pinned row to hold and slide (clip_handle)")
        st = kb.state()
        order = pinned_order(st)
        if len(order) == 2 and clip_menu_act(st, order[1], "up"):
            check(kb.wait_state(lambda s: pinned_order(s) == order[::-1], 3), "«انقل للأعلى» moves a pinned item up")
    # pasting the latest drops it into the list
    st = kb.state()
    c = st.clip("charlie3")
    if c:
        kb.tap(c["x"], c["y"])
        time.sleep(0.8)
        check(field_text() == "charlie3", "tapping «آخر منسوخ» pastes it", repr(field_text()))
        st = kb.wait_state(lambda s: s.clip_count and s.clip_count[0] == 0, 3)
        c2 = st.clip("charlie3") if st else None
        check(st and (c2 is None or not c2["latest"]), "after pasting, «آخر منسوخ» drops into the normal order",
              repr(kb.state().clip_count))
    close_panel()
    # at most clip_max unpinned items: the oldest is overwritten, pinned ones never
    clear_field()
    for i in range(1, 12):
        copy_ascii("m%02d" % i)
    clear_field()
    st = open_clip()
    cc = st.clip_count if st else None
    check(cc and cc[0] + cc[2] <= 10 and cc[1] == 2, "clip_max 10: at most 10 unpinned items, both pinned kept", repr(cc))
    check(st and st.clips and st.clips[0]["text"] == "m11" and st.clips[0]["latest"], "the newest copy m11 is «آخر منسوخ»",
          repr(st and st.clips[:2]))
    close_panel()
    # 3.1.13: screenshots show in their own tab «الصور» once the photo permission is given; tapping one sends it or says
    # the field can't take images
    ui.sh("pm grant %s android.permission.READ_MEDIA_IMAGES" % PKG)
    if not add_screenshot():
        warn("could not add a screenshot to the media store")
    st = open_clip(tab="pics")
    st = kb.wait_state(lambda s: s.get("clip_tab_on") == "pics" and s.all("pic_tile"), 6)
    if check(st, "a new screenshot shows in «الصور» (pic_tile)", repr(kb.state().all("pic_count"))):
        shot("clipboard-pictures")
        v = st.all("pic_tile")[0].split()
        kb.tap(int(v[1]), int(v[2]))
        s2 = kb.wait_state(lambda s: s.get("clip_msg"), 5)
        check(s2, "tapping the screenshot sends it or says the field can't take images (%r)" % (s2 and s2.get("clip_msg")))
    close_panel()
    add_screenshot()
    st = open_clip(tab="pics")
    st = kb.wait_state(lambda s: s.get("clip_tab_on") == "pics" and len(s.all("pic_tile")) >= 2, 6) or kb.state()
    n_two = len(st.all("pic_tile"))
    check(n_two >= 2, "two screenshots on the phone: «الصور» shows both (%d)" % n_two)
    close_panel()
    # a screenshot he used (sent from the clipboard) is gone from «الصور»; the picture stays in the gallery
    q = ui.sh("content query --uri content://media/external/images/media --projection _id:_display_name:relative_path "
              "--sort 'date_added DESC'")
    m = re.search(r"_id=(\d+), _display_name=[^,]*, relative_path=[^,\n]*Screenshots", q)
    if m and set_prefs({"clip_used_shot": LongV(int(m.group(1)))}, "mark the latest screenshot used") and ensure_kb():
        st = open_clip(tab="pics")
        st = kb.wait_state(lambda s: s.get("clip_tab_on") == "pics" and s.get("pic_count", "0 0").split()[1:] == ["1"], 6) or kb.state()
        tiles = [v.split()[4] for v in st.all("pic_tile")]
        check(("s" + m.group(1)) not in tiles, "after he used the latest screenshot it leaves «الصور» (%r)" % (tiles,))
        close_panel()
        set_prefs({"clip_used_shot": None}, "used screenshot back")
    else:
        warn("could not read the newest screenshot id: the «used» case was not tested")
    open_clip(tab="clip")
    close_panel()
    # clip_keep: items older than it disappear; pinned ones never
    if set_prefs({"clip_keep": "1h"}, "clip_keep 1h") and ensure_kb():
        now = int(ui.sh("date +%s").strip() or "0")
        if now > 0:
            t0 = time.time()
            ui.sh("settings put global auto_time 0")
            set_clock(now + 7300)
            time.sleep(1)
            st = open_clip()
            cc = st.clip_count if st else None
            check(cc and cc[0] == 0 and cc[2] == 0 and cc[1] == 2,
                  "clip_keep 1h: two hours later the unpinned copies are gone, the pinned stay", repr(cc))
            shot("clipboard-expired")
            close_panel()
            set_clock(now + int(time.time() - t0) + 1)
            ui.sh("settings put global auto_time 1")
        else:
            warn("could not read the device clock: clip_keep not tested")
    set_prefs({"clip_keep": None}, "clip_keep back")
    # 3.1: the newest copy in the bar: as tall as a key, tap pastes it, × hides it until a new copy
    if ensure_kb():
        copy_ascii("delta4")
        clear_field()
        st = kb.wait_state(lambda s: s.all("clip_chip"), 4)
        if check(st, "a new copy shows in the suggestions bar (clip_chip)", repr(kb.state().all("clip_chip"))):
            v = st.all("clip_chip")[0].split()
            chip_h = int(v[-1])
            bb = [int(x) for x in (st.get("bar_box") or "0 0 0 0").split()]
            check(v[0] == "delta4", "the bar shows the copied text «delta4»", repr(v))
            # 3.1.1 his screenshot: a white pill in the bar (paste icon, text, ×), beside the tools
            check(0 < chip_h <= bb[3] - bb[1] and bb[1] <= int(v[-2]) <= bb[3],
                  "it is a pill inside the bar (%d px high, bar %r)" % (chip_h, bb))
            check(len(st.all("bar_tool")) >= 2, "the bar's tools stay beside the pill", repr(st.all("bar_tool")))
            kb.tap(int(v[-3]), int(v[-2]))
            time.sleep(0.6)
            check(field_text() == "delta4", "tapping it pastes it", repr(field_text()))
            check(kb.wait_state(lambda s: not s.all("clip_chip"), 3), "once pasted it leaves the bar")
            shot("clip-chip")
        copy_ascii("echo5")
        clear_field()
        st = kb.wait_state(lambda s: s.all("clip_chip") and s.xy("clip_close"), 4)
        if st:
            kb.tap(*st.xy("clip_close"))
            check(kb.wait_state(lambda s: not s.all("clip_chip"), 3), "× hides it")
            kb.type_text("ب")
            kb.press("حذف")
            check(not kb.state().all("clip_chip"), "it stays hidden until a new copy")
            copy_ascii("foxtrot6")
            clear_field()
            check(kb.wait_state(lambda s: s.all("clip_chip") and s.all("clip_chip")[0].startswith("foxtrot6"), 4),
                  "a new copy shows again after ×")
        else:
            bad("the × of the newest copy (clip_close)")
    # 3.1: «آخر منسوخ فوق التبويبات»
    if set_prefs({"clip_last_top": True}, "clip_last_top on") and ensure_kb():
        copy_ascii("golf7")
        clear_field()
        st = open_clip()
        st = kb.wait_state(lambda s: s.panel == "clipboard" and s.clip("golf7"), 4) or kb.state()
        c = st.clip("golf7")
        others = [x for x in st.clips if x.get("text") != "golf7"]
        check(st.int("clip_top", 0) == 1 and c and all(c["y"] < x["y"] for x in others if x.get("y")),
              "«آخر منسوخ» shows on top of the panel", "%r %r" % (st.get("clip_top"), c))
        shot("clip-top")
        close_panel()
        set_prefs({"clip_last_top": None}, "clip_last_top back")
    # 3.1: «+ نص جديد»: a text he types in himself is pinned (the settings open on «الحافظة» with the field ready)
    if ensure_kb():
        st = open_clip()
        a = st.xy("clip_add") if st else None
        if check(a, "the clipboard's bottom bar has ＋ (clip_add)"):
            kb.tap(*a)
            time.sleep(2.0)
            f = find_scrolling("desc:نص جديد للمثبّت", 6)
            if check(f, "＋ opens the app on «ثبّت نص جديد» with its field"):
                ui.tap_xy(*f.center)
                type_into("desc:نص جديد للمثبّت", "hotel8", "pin field")
                hide_ime()
                n = find_scrolling("text:ثبّت النص", 4)
                if n:
                    ui.tap_xy(*n.center)
                    time.sleep(0.8)
                FIELD["opened"] = False
                if ensure_kb():
                    st = open_clip()
                    st = kb.wait_state(lambda s: s.clip("hotel8"), 4) or kb.state()
                    c = st.clip("hotel8")
                    check(c and c["pinned"], "«hotel8» he typed in is pinned in the clipboard", repr(st.clips[:4]))
                    close_panel()
    s_clipboard_kp()
    no_crash("clipboard")


def s_clipboard_kp():
    """3.1.4: the clipboard like Tamam (his screenshot): the tabs «الحافظة» and «الجمل المستخدمة», rows 42 dp, the bin, gear,
    lock and plus from the left and the keyboard key on the right; sentences with no shortcut; the lock."""
    if not ensure_kb():
        return
    clear_field()
    st = open_clip()
    if not st:
        bad("clipboard for the 3.1.1 checks")
        return
    # 3.1.4 his words «نبي الحافظة والجمل المستخدمة»: those two tabs only, «الحافظة» first (from the right)
    tabs = st.named_xy("clip_tab")
    check(set(tabs.keys()) == {"clip", "phrases", "pics"} and st.get("clip_tab_on") == "clip"
          and tabs["clip"][0] > tabs["phrases"][0] > tabs["pics"][0],
          "three tabs: «الحافظة» (open, on the right), «الجمل المستخدمة» and «الصور» (3.1.13)", repr(tabs))
    tools = st.named_xy("clip_tool")
    back = st.xy("clip_back")
    check(set(tools.keys()) >= {"add", "lock", "settings", "trash"} and back
          and tools["trash"][0] < tools["settings"][0] < tools["lock"][0] < tools["add"][0] < back[0],
          "the bottom bar: bin, gear, lock, plus from the left, the keyboard key on the right", "%r %r" % (tools, back))
    ys = sorted(c["y"] for c in st.clips)
    if len(ys) >= 2:
        pitch = ys[1] - ys[0]
        check(abs(pitch - ui.dp(42)) <= 3, "the rows are 42 dp, as in Tamam (%d px, want %d)" % (pitch, ui.dp(42)))
    shot("clipboard-kp")
    # 🗑: a second tap within 3 s clears the copies, the pinned stay
    st = kb.state()
    t = st.named_xy("clip_tool").get("trash")
    cc0 = st.clip_count
    if t and cc0:
        kb.tap(*t)
        s2 = kb.wait_state(lambda s: s.get("clip_msg"), 3)
        check(s2 and (kb.state().clip_count or cc0) == cc0, "the first 🗑 only asks (%r)" % (s2 and s2.get("clip_msg")))
        kb.tap(*t)
        s3 = kb.wait_state(lambda s: s.clip_count and s.clip_count[0] == 0 and s.clip_count[2] == 0, 3)
        check(s3 and s3.clip_count[1] == cc0[1], "the second 🗑 clears the copies and keeps the pinned (%r → %r)"
              % (cc0, kb.state().clip_count))
    close_panel()
    # «الجمل المستخدمة»: his shortcuts' sentences, and a sentence with no shortcut (3.1.4), tap types it
    ph = json.dumps([{"k": "الس", "v": "السلام عليكم ورحمة الله وبركاته"}, {"k": "", "v": "sentence without letters"}],
                    ensure_ascii=False)
    if set_prefs({"phrases": ph}, "a sentence with no shortcut") and ensure_kb():
        clear_field()
        st = open_clip()
        t = st.named_xy("clip_tab").get("phrases") if st else None
        if t:
            kb.tap(*t)
            s2 = kb.wait_state(lambda s: s.get("clip_tab_on") == "phrases" and len(s.all("clip_line")) >= 2, 3)
            lines = [" ".join(v.split()[3:]) for v in (s2.all("clip_line") if s2 else [])]
            check(s2 and "sentence without letters" in lines and any("السلام عليكم" in x for x in lines),
                  "«الجمل المستخدمة» lists his shortcut sentences and the one with no shortcut", repr(lines))
            shot("clipboard-phrases")
            for v in (s2.all("clip_line") if s2 else []):
                if v.endswith("sentence without letters"):
                    q = v.split()
                    kb.tap(int(q[1]), int(q[2]))
                    time.sleep(0.8)
                    check(field_text() == "sentence without letters", "tapping it types the sentence", repr(field_text()))
                    break
        else:
            bad("tab «الجمل المستخدمة»")
        close_panel()
        clear_field()
        set_prefs({"phrases": None}, "phrases back")
    clip_swipe_checks()
    # 🔒: locked → the clipboard shows the lock and the bar hides the newest copy
    if set_prefs({"clip_lock": True}, "clipboard lock on") and ensure_kb():
        copy_ascii("lima9")
        clear_field()
        s0 = kb.wait_state(lambda s: s.all("bar_tool"), 3) or kb.state()
        check(not s0.all("clip_chip"), "while locked the bar shows no copy", repr(s0.all("clip_chip")))
        st = open_clip()
        st = kb.wait_state(lambda s: s.panel == "clipboard" and s.get("clip_locked"), 3)
        check(st and st.xy("clip_unlock") and not st.clips, "the locked clipboard hides the copies and offers to open it",
              repr(kb.state().clips))
        shot("clipboard-locked")
        close_panel()
        set_prefs({"clip_lock": None}, "clipboard lock back")


def clip_swipe_checks():
    """3.1.5 his words «تنقل بين حافظة وجمل مستخدمة بالمسح»: a sideways swipe turns the page between the two tabs, right
    to left as the tabs read; a short or slanted move, or one toward no tab, leaves the tab as it is and the page in place.
    The «الجمل المستخدمة» tab may be empty here (his sentences were put back), which is one of the cases."""
    if not ensure_kb():
        return
    copy_ascii("swipe7")
    clear_field()
    st = open_clip()
    if not st:
        bad("clipboard for the swipe checks")
        return
    tabs = st.named_xy("clip_tab")
    tools = st.named_xy("clip_tool")
    if "clip" not in tabs or "trash" not in tools:
        bad("clipboard layout for the swipe checks", repr((tabs, tools)))
        close_panel()
        return
    w, _ = ui.screen_size()
    y = (tabs["clip"][1] + tools["trash"][1]) // 2

    def settle(want_tab, t=3):
        return kb.wait_state(lambda s: s.get("clip_tab_on") == want_tab and s.get("clip_page_x") == "0", t)

    # finger to the right: «الجمل المستخدمة» (on the left) comes in
    ui.swipe(w * 0.2, y, w * 0.8, y, 350)
    s1 = settle("phrases")
    check(s1 and (s1.get("clip_swipe") or "").startswith("switch phrases"),
          "a swipe to the right turns the page to «الجمل المستخدمة»",
          repr(kb.state().get("clip_tab_on")) + " " + repr(kb.state().get("clip_swipe")))
    shot("clipboard-swipe-phrases")
    # 3.1.13: further right «الصور» comes in (the last tab)
    ui.swipe(w * 0.2, y, w * 0.8, y, 350)
    s1b = settle("pics")
    check(s1b and (s1b.get("clip_swipe") or "").startswith("switch pics"), "another swipe to the right turns the page to «الصور»",
          repr(kb.state().get("clip_tab_on")) + " " + repr(kb.state().get("clip_swipe")))
    # further right: no tab on that side, the page stretches a little and comes back. Waits for this swipe's own result:
    # a state written while the finger was still down (page at 0, the last result still «switch pics») would otherwise be
    # taken for the end of it
    ui.swipe(w * 0.2, y, w * 0.8, y, 350)
    s2 = kb.wait_state(lambda s: s.get("clip_tab_on") == "pics" and s.get("clip_page_x") == "0"
                       and s.get("clip_swipe") in ("edge", "back"), 3)
    check(s2 and s2.get("clip_swipe") in ("edge", "back"), "with no tab on that side the page comes back, the tab stays",
          repr(kb.state().get("clip_tab_on")) + " " + repr(kb.state().get("clip_swipe")) + " x " + repr(kb.state().get("clip_page_x"))
          + " dbg " + repr(kb.state().get("clip_swipe_dbg")))
    # finger to the left twice: back to «الحافظة»
    ui.swipe(w * 0.8, y, w * 0.2, y, 350)
    settle("phrases")
    ui.swipe(w * 0.8, y, w * 0.2, y, 350)
    s3 = settle("clip")
    check(s3 and (s3.get("clip_swipe") or "").startswith("switch clip"), "a swipe to the left brings «الحافظة» back",
          repr(kb.state().get("clip_tab_on")) + " " + repr(kb.state().get("clip_swipe")))
    # a short slow drag springs back (its own result «back», not the last swipe's «switch clip»)
    ui.swipe(w * 0.45, y, w * 0.62, y, 700)
    s4 = kb.wait_state(lambda s: s.get("clip_tab_on") == "clip" and s.get("clip_page_x") == "0"
                       and s.get("clip_swipe") == "back", 3)
    check(s4 is not None, "a short slow drag springs back and the tab stays",
          repr(kb.state().get("clip_tab_on")) + " x " + repr(kb.state().get("clip_page_x")))
    # a slanted move (as far down as across) is a scroll, never a page turn
    dy = min(ui.dp(60), max(1, (tools["trash"][1] - tabs["clip"][1]) // 3))
    ui.swipe(w * 0.4, y - dy // 2, w * 0.4 + dy, y + dy // 2, 300)
    s5 = settle("clip")
    check(s5 is not None, "a slanted move does not turn the page", repr(kb.state().get("clip_tab_on")))
    # a tap on the «الجمل المستخدمة» tab still opens it
    kb.tap(*tabs["phrases"])
    s6 = settle("phrases")
    check(s6 is not None, "a tap on the tab still opens it", repr(kb.state().get("clip_tab_on")))
    # 3.1.13: the clipboard opens again on the tab he used last
    close_panel()
    s7 = open_clip(tab=None)
    check(s7 and s7.get("clip_tab_on") == "phrases", "the clipboard opens on the tab used last («الجمل المستخدمة»)",
          repr(s7 and s7.get("clip_tab_on")))
    open_clip(tab="clip")
    close_panel()
    clear_field()


def s_edit_row():
    """3.1.1: «تحديد الكل / نسخ / لصق» pills above the bar, and the setting that hides them."""
    if not ensure_kb():
        bad("keyboard for the edit row")
        return
    clear_field()
    st = kb.wait_state(lambda s: len(s.named_xy("edit_row")) == 4, 3)
    if not check(st, "four pills above the bar: تحديد الكل، نسخ، لصق، الكلمة (3.1.6)", repr(kb.state().all("edit_row"))):
        return
    er = st.named_xy("edit_row")
    bb = [int(x) for x in (st.get("bar_box") or "0 0 0 0").split()]
    check(all(v[1] < bb[1] for v in er.values()), "the pills sit above the bar", "%r %r" % (er, bb))
    shot("edit-row")
    kb.type_text("مرحبا")
    kb.tap(*er["تحديد_الكل"])
    time.sleep(0.5)
    kb.tap(*er["نسخ"])
    time.sleep(0.8)
    clear_field()
    kb.tap(*er["لصق"])
    time.sleep(0.8)
    check(field_text() == "مرحبا", "تحديد الكل → نسخ → لصق puts the text back", repr(field_text()))
    clear_field()
    word_ops_checks(er)
    edit_row_switch_checks()
    if set_prefs({"edit_row": False}, "edit row off") and ensure_kb():
        st = kb.wait_state(lambda s: s.all("bar_tool"), 3) or kb.state()
        check(not st.all("edit_row"), "the setting hides the pills", repr(st.all("edit_row")))
        set_prefs({"edit_row": None}, "edit row back")
    no_crash("edit row")


def edit_row_switch_checks():
    """3.1.6 his picture «الازرار مايختفوش»: the switch was on, and in Arabic a switch that is on has its thumb on the left, so
    he read it as off. Now its state is written beside it. Turned off on the page and saved (as he does it), the pills are
    gone from the real keyboard in another app: as it opens, with text selected, after the keyboard restarts and turned."""
    title = "أزرار تحديد الكل ونسخ ولصق"
    if not open_page("style"):
        bad("the style page for the pills switch")
        return

    def state_of():
        sw = find_scrolling("desc:" + title, 5)
        if sw is None:
            return None, None
        x = ui.dump()
        cy = (sw.y1 + sw.y2) // 2
        for n in ui.nodes(x):
            if n.desc.startswith("الحالة ") and n.visible and n.y1 - 20 <= cy <= n.y2 + 20:
                return sw, n.desc[len("الحالة "):]
        return sw, ""

    sw, st = state_of()
    if not check(sw is not None, "the pills switch is on the style page"):
        return
    check(st == "مفعّل", "the switch says «مفعّل» beside it while it is on (%r)" % st)
    shot("switch-on")
    ui.tap_xy((sw.x1 + sw.x2) // 2, (sw.y1 + sw.y2) // 2)
    time.sleep(0.6)
    sw, st = state_of()
    check(st == "متوقف", "after a tap it says «متوقف» (%r)" % st)
    shot("switch-off")
    cnt, sel = save_state()
    # 3.1.5 ignored this switch: «حفظ» then said «لا توجد تعديلات جديدة» (his words «يقولي لايوجد شي للحفظ»)
    check(cnt >= 1 or sel, "the page counts the switch as a change to save (count %d, حفظ selected %s)" % (cnt, sel))
    check(press_save(), "«حفظ» saves the switch")
    check(ui.find("~لا توجد تعديلات") is None, "«حفظ» doesn't say there is nothing to save")
    check(read_prefs_xml().find('name="edit_row" value="false"') >= 0 if ROOTED[0] else True,
          "the saved settings file holds the pills off", read_prefs_xml()[:300] if ROOTED[0] else "")
    FIELD["opened"] = False
    if not ensure_kb():
        bad("keyboard after turning the pills off")
        return

    def none(what):
        st2 = kb.wait_state(lambda s: s.all("bar_tool") or s.sugs or s.get("bar_box"), 3) or kb.state()
        check(not st2.all("edit_row"), "no pills %s" % what, repr(st2.all("edit_row")))

    none("as the keyboard opens in another app")
    kb.type_text("مرحبا")
    ui.sh("input keycombination 113 29")
    time.sleep(0.6)
    none("with the text selected")
    shot("pills-off-selected")
    clear_field()
    ui.sh("am force-stop " + PKG)
    time.sleep(1)
    ui.sh("ime enable " + IME)
    ui.sh("ime set " + IME)
    FIELD["opened"] = False
    if ensure_kb():
        none("after the keyboard restarts")
    ui.sh("settings put system accelerometer_rotation 0; settings put system user_rotation 1")
    time.sleep(2.5)
    FIELD["opened"] = False
    if ensure_kb():
        none("with the phone turned sideways")
        shot("pills-off-landscape")
    ui.sh("settings put system user_rotation 0")
    time.sleep(2.5)
    FIELD["opened"] = False
    set_prefs({"edit_row": None}, "pills back on")
    ensure_kb()


def word_ops_checks(er):
    """3.1.6 (his pictures): the word around the cursor: «الكلمة» opens the menu, the cursor goes to the word's start, middle
    or end, and the word is copied or cut whole."""
    if "الكلمة" not in er:
        bad("the «الكلمة» pill", repr(er))
        return
    kb.type_text("مرحبا يا صديقي")
    time.sleep(0.4)

    def menu():
        kb.tap(*er["الكلمة"])
        return kb.wait_state(lambda s: s.panel == "text_menu" and s.named_xy("menu"), 3)

    st = menu()
    if not check(st, "«الكلمة» opens the text menu", repr(kb.state().panel)):
        return
    m = st.named_xy("menu")
    for label, want, what in (("أول_الكلمة", 9, "start"), ("وسط_الكلمة", 12, "middle"), ("آخر_الكلمة", 14, "end")):
        if label not in m:
            bad("menu item «%s»" % label, repr(list(m.keys())))
            continue
        kb.tap(*m[label])
        s2 = kb.wait_state(lambda s: s.cursor == want, 3)
        check(s2 and s2.panel == "text_menu", "«%s» puts the cursor at the word's %s (%r, want %d)"
              % (label.replace("_", " "), what, kb.state().cursor, want))
    shot("text-menu-word")
    if "نسخ_الكلمة" in m:
        kb.tap(*m["نسخ_الكلمة"])
        check(kb.wait_state(lambda s: s.panel == "keyboard", 3), "«نسخ الكلمة» goes back to the letters")
        time.sleep(0.4)
        kb.tap(*er["لصق"])
        time.sleep(0.8)
        check(field_text() == "مرحبا يا صديقيصديقي", "«نسخ الكلمة» copied «صديقي» whole (%r)" % field_text())
    clear_field()
    kb.type_text("مرحبا يا صديقي")
    time.sleep(0.4)
    st = menu()
    m = st.named_xy("menu") if st else {}
    if "قص_الكلمة" in m:
        kb.tap(*m["قص_الكلمة"])
        time.sleep(0.8)
        check(field_text() == "مرحبا يا ", "«قص الكلمة» cuts «صديقي» whole (%r)" % field_text())
    else:
        bad("menu item «قص الكلمة»", repr(list(m.keys())))
        close_panel()
    clear_field()


def s_whole_words():
    """3.1.12 his words «مقترحات مش كاملات الكلمات في العرض»: with 6 suggestions each word shows whole at its own width, the
    best first at the right; the rest is reached by sliding the words; a tap after a slide types the word under the finger;
    a new letter starts the row again; the same word never shows twice; the pill keeps its place."""
    if not set_prefs({"sug_count": 6}, "six suggestions") or not ensure_kb():
        bad("keyboard with six suggestions")
        return
    switch_lang("ar")
    for typed in ("ال", "سعر الت"):
        clear_field()
        kb.type_text(typed)
        st = kb.wait_state(lambda s: s.sugs and s.get("sug_cut"), 4)
        if not check(st, "whole words: suggestions for «%s»" % typed, repr(kb.state().sugs)):
            continue
        cut = [int(x) for x in st.get("sug_cut").split()]
        check(cut[0] == 0, "whole words: no suggestion is cut for «%s» (%d of %d cut)" % (typed, cut[0], cut[1]))
        texts = [t for t, _, _ in st.sugs]
        check(len(texts) == len(set(texts)), "whole words: no word shows twice (%r)" % texts)
        xs = [x for _, x, _ in st.sugs]
        check(xs == sorted(xs, reverse=True), "whole words: the best first, at the right (%r)" % xs)
    shot("whole-words")
    # the row must have settled (a later refresh with other words starts the row again, as it should)
    st = kb.state()
    for _ in range(8):
        time.sleep(0.6)
        nx = kb.state()
        if nx and st and nx.sugs == st.sugs:
            st = nx
            break
        st = nx
    sc = [int(x) for x in (st.get("sug_scroll") or "0 0").split()]
    if sc[1] > 0:
        bb = [int(x) for x in (st.get("bar_box") or "0 0 0 0").split()]
        ycen = (bb[1] + bb[3]) // 2
        first = st.sugs[0][0] if st.sugs else None
        # slide the words: in Arabic the finger moves right to bring in the words waiting on the left
        x1 = bb[0] + (bb[2] - bb[0]) * 0.25
        ui.swipe(int(x1), ycen, int(x1 + (bb[2] - bb[0]) * 0.35), ycen, 500)
        time.sleep(0.8)
        # the words may still be gliding after the finger leaves (a fling): read them once they have stopped, as a person
        # taps a word once it stands still
        s2 = kb.state()
        for _ in range(10):
            time.sleep(0.4)
            nx = kb.state()
            if nx.get("sug_scroll") == s2.get("sug_scroll") and "| up" in (nx.get("sug_gesture") or ""):
                s2 = nx
                break
            s2 = nx
        sc2 = [int(x) for x in (s2.get("sug_scroll") or "0 0").split()]
        check(sc2[0] > 0, "whole words: sliding the words shows the ones that didn't fit (%r → %r)" % (sc, sc2),
              "slide %r, gesture %r, bar touches %r → %r, root %r, words before %r, after %r"
              % (s2.get("sug_slide"), s2.get("sug_gesture"), st.get("touch_bar"), s2.get("touch_bar"), s2.get("touch_root"),
                 [w for w, _, _ in st.sugs], [w for w, _, _ in s2.sugs]))
        check(field_text().endswith("الت"), "whole words: the slide typed nothing (%r)" % field_text())
        if s2.sugs:
            w, x, y = s2.sugs[-1]
            before = field_text()
            kb.tap(x, y)
            time.sleep(0.7)
            check(field_text().strip().endswith(w), "whole words: after the slide a tap types the word under the finger (%r → %r)"
                  % (w, field_text()))
        kb.type_text("م")
        s3 = kb.wait_state(lambda s: s.get("sug_scroll"), 3) or kb.state()
        check((s3.get("sug_scroll") or "0").split()[0] == "0", "whole words: a new letter starts the row again (%r)" % s3.get("sug_scroll"))
    else:
        say("   (every word fits here: no slide to check; sug_scroll %r)" % st.get("sug_scroll"))
    # the copied text's pill keeps its place beside the whole words
    copy_ascii("oscar5pill")
    clear_field()
    kb.type_text("ال")
    st = kb.wait_state(lambda s: s.all("clip_chip") and s.sugs and s.get("chip_box"), 4)
    if check(st, "whole words: the copied text's pill stays beside them", repr(kb.state().all("clip_chip"))):
        w, l, r, bw = [int(x) for x in st.get("chip_box").split()]
        check(r >= bw - ui.dp(12) and w <= bw * 0.27 + 2, "whole words: the pill keeps its place and width (%d..%d of %d)" % (l, r, bw))
        cx = int(st.all("clip_chip")[0].rsplit(" ", 3)[1])
        check(all(x < cx for _, x, _ in st.sugs), "whole words: the words sit to its left (%r)" % (st.sugs,))
    clear_field()
    # English too
    if switch_lang("en"):
        kb.type_text("th")
        st = kb.wait_state(lambda s: s.sugs and s.get("sug_cut"), 4)
        check(st and st.get("sug_cut").split()[0] == "0", "whole words: English suggestions whole too (%r)"
              % ((st and (st.sugs, st.get("sug_cut")),)))
        clear_field()
        switch_lang("ar")
    set_prefs({"sug_count": None}, "suggestions back to 3")
    no_crash("whole words")


def s_lens_calm():
    """3.1.12 his words «هي سريعة تسبب ف لخبطة»: by default the lens goes a letter per three quarters of a key, whatever the
    text's length (3.1.11 crossed the whole text within the space bar); «سريعة» in settings brings that back."""
    if not ensure_kb():
        bad("keyboard for the calm lens")
        return
    switch_lang("ar")
    clear_field()
    kb.type_text("سلام عليكم يا جماعة الخير كيف الحال اليوم في بنغازي")
    t0 = field_text()
    c0 = kb.state().cursor
    held, out = lens_slide(1.0, end_hold=0.6)
    after = kb.wait_state(lambda s: s.lens == 0, 2)
    c1 = after.cursor if after else None
    check(c0 is not None and c1 is not None and 1 <= c0 - c1 <= 3,
          "calm lens: a slide of one key (inside the space bar) moves a letter or two, not half the text (%s → %s of %d)" % (c0, c1, len(t0 or "")),
          "lens_dbg %r" % (held and held.get("lens_dbg"),))
    check(field_text() == t0, "calm lens: nothing typed", repr(field_text()))
    if set_prefs({"lens_speed": "fast"}, "lens speed fast") and ensure_kb():
        kb.wait_state(lambda s: s.lens != 1, 2)
        kb.type_text("سلام عليكم يا جماعة الخير كيف الحال اليوم في بنغازي")
        c0 = kb.state().cursor
        held, out = lens_slide(1.0, end_hold=0.6)
        after = kb.wait_state(lambda s: s.lens == 0, 2)
        c2 = after.cursor if after else None
        check(c0 is not None and c2 is not None and c0 - c2 >= 8,
              "«سريعة»: the same slide crosses much more of a long text, as in 3.1.11 (%s → %s)" % (c0, c2))
    set_prefs({"lens_speed": None}, "lens speed back to calm")
    clear_field()
    no_crash("calm lens")


def s_pics_313():
    """3.1.13 his words «صورة ملتقطة خليهم تبويب خاص ف الحافظة وحددلي زمان بقاهن ف حافظة»: «الصور» in the clipboard, each
    picture with the time it has left, sharp tiles clear of the panel's edge, the keep time chosen in the tab (an hour unless
    he changes it), a pinned picture that stays, an expired one that leaves, and the clipboard opening on the tab used last."""
    if not set_prefs({"pic_keep": None, "pic_pins": None, "pic_used_ids": None}, "pictures from the start") or not ensure_kb():
        bad("keyboard for «الصور»")
        return
    ui.sh("pm grant %s android.permission.READ_MEDIA_IMAGES" % PKG)
    add_screenshot()
    st = open_clip(tab="pics")
    st = kb.wait_state(lambda s: s.get("clip_tab_on") == "pics" and s.all("pic_tile") and s.all("pic_px")
                       and int(s.all("pic_px")[0].split()[1]) > 0, 8)
    if not check(st, "«الصور»: the new screenshot shows as a tile", repr(kb.state().all("pic_count"))):
        close_panel()
        return
    w, _ = ui.screen_size()
    v = st.all("pic_tile")[0].split()
    left, right, rest = int(v[5]), int(v[6]), " ".join(v[7:])
    check(st.get("pic_keep") == "1h", "«الصور»: a picture stays an hour unless he changes it (%r)" % st.get("pic_keep"))
    check(left >= ui.dp(6) and right <= w - ui.dp(6), "«الصور»: the tile stands clear of the panel's edges (%d..%d of %d)"
          % (left, right, w))
    px = st.all("pic_px")[0].split()
    check(int(px[1]) >= 0.8 * int(px[2]), "«الصور»: the tile's picture is made at its own size, so it is sharp (%s px for a %s px tile)"
          % (px[1], px[2]))
    check(rest.startswith("تختفي بعد") and ("ساعة" in rest or "دقيقة" in rest or "دقائق" in rest),
          "«الصور»: under the picture, the time it has left (%r)" % rest)
    shot("pictures-tab")
    # the keep time from the tab itself
    opts = {o.split()[0]: (int(o.split()[1]), int(o.split()[2])) for o in st.all("pic_keep_opt")}
    if check("10m" in opts, "«الصور»: the keep choices show in the tab (%r)" % list(opts)):
        kb.tap(*opts["10m"])
        check(kb.wait_state(lambda s: s.get("pic_keep") == "10m", 4), "«الصور»: «10 دقائق» chosen in the tab",
              repr(kb.state().get("pic_keep")))
    # pin the newest picture
    st = kb.wait_state(lambda s: s.all("pic_pin"), 4) or kb.state()
    pins = st.indexed_xy("pic_pin")
    pinned_id = None
    if check(0 in pins, "«الصور»: each picture has a pin"):
        pinned_id = st.all("pic_tile")[0].split()[4]
        kb.tap(*pins[0])
        s2 = kb.wait_state(lambda s: any(t.split()[4] == pinned_id and t.split()[3] == "1" for t in s.all("pic_tile")), 4)
        tl = [t for t in (s2.all("pic_tile") if s2 else []) if t.split()[4] == pinned_id]
        check(tl and " ".join(tl[0].split()[7:]) == "مثبّتة", "«الصور»: a pinned picture says «مثبّتة»", repr(tl))
    close_panel()
    # one more screenshot, not pinned; eleven minutes later (keep 10 minutes) it is gone and the pinned one stays
    add_screenshot()
    now = int(ui.sh("date +%s").strip() or "0")
    if now > 0:
        t0 = time.time()
        ui.sh("settings put global auto_time 0")
        set_clock(now + 11 * 60)
        time.sleep(1)
        st = open_clip(tab=None)
        check(st and st.get("clip_tab_on") == "pics", "the clipboard opens on the tab used last («الصور»)",
              repr(st and st.get("clip_tab_on")))
        st = kb.wait_state(lambda s: s.get("clip_tab_on") == "pics" and (s.get("pic_count") or "0 0").split()[1] == "1", 6) or kb.state()
        ids = [t.split()[4] for t in st.all("pic_tile")]
        check(pinned_id is not None and ids == [pinned_id],
              "«الصور»: after the keep time the unpinned pictures are gone and the pinned one stays (%r)" % (ids,))
        shot("pictures-expired")
        close_panel()
        set_clock(now + int(time.time() - t0) + 1)
        ui.sh("settings put global auto_time 1")
    else:
        warn("could not read the device clock: the keep time was not tested")
    set_prefs({"pic_keep": None, "pic_pins": None}, "pictures back")
    ensure_kb()
    open_clip(tab="clip")
    close_panel()
    no_crash("pictures tab")


def s_ios7():
    """3.1.12 his words «حط معاه ثيم ايفون 7»: «آيفون 7» light and dark (our own drawing in the colours of that keyboard)."""
    for tid, letter, fn in (("ios7_light", 0xFFFFFF, 0xACB3BC), ("ios7_dark", 0x585858, 0x3A3A3A)):
        if not set_prefs({"theme": tid}, "theme " + tid) or not ensure_kb():
            bad("keyboard with the theme " + tid)
            continue
        st = kb.wait_state(lambda s: s.get("look") == "theme", 3)
        check(st, "«%s»: the keyboard draws with the theme" % tid, repr(kb.state().get("look")))
        ks = kb.keys()
        s_, dl = kb.by_name(ks, "س"), kb.by_name(ks, "حذف")
        check(s_ and (s_.bg & 0xFFFFFF) == letter, "«%s»: letter keys in its colour (%s)" % (tid, s_ and "%06X" % (s_.bg & 0xFFFFFF)))
        check(dl and (dl.bg & 0xFFFFFF) == fn, "«%s»: the delete key in its darker colour (%s)" % (tid, dl and "%06X" % (dl.bg & 0xFFFFFF)))
        shot("theme-" + tid)
    set_prefs({"theme": None}, "theme back")


def s_tamam():
    """3.1.4 his words «ديره ليا نظام ثيم نضغط يتعدل حجم الازرار وكل شي سميه ثيم تمام»: the Tamam keyboard's sizes, measured
    on his screenshot (1080 px wide: rows 150 px apart, keys 96 px with 11 between, delete key grey); his own keys stay."""
    if not set_prefs({"theme": "tamam"}, "theme تمام") or not ensure_kb():
        bad("keyboard with the theme تمام")
        return
    st = kb.wait_state(lambda s: s.get("look") == "tamam", 3)
    check(st, "the keyboard draws with «تمام»", repr(kb.state().get("look")))
    ks = kb.keys()
    w = ui.screen_size()[0]
    a, b, dl, sp = kb.by_name(ks, "ض"), kb.by_name(ks, "ش"), kb.by_name(ks, "حذف"), space_key(ks)
    if a and b:
        pitch = abs(b.cy - a.cy) / 2.0 if kb.row_of(ks, b) - kb.row_of(ks, a) == 2 else abs(b.cy - a.cy)
        check(abs(pitch - 150.0 * w / 1080) <= 3, "rows are 150 px apart on a 1080 px screen (%.1f, want %.1f)"
              % (pitch, 150.0 * w / 1080))
        check(abs(a.w - 107.0 * w / 1080) <= 3, "a letter's cell is 107 px (key 96 + 11 between) (%d)" % a.w)
    check(dl and (dl.bg & 0xFFFFFF) == 0xABAFBA, "the delete key is Tamam's darker grey (%06X)" % ((dl.bg & 0xFFFFFF) if dl else 0))
    s_ = kb.by_name(ks, "س")
    check(s_ and (s_.bg & 0xFFFFFF) == 0xFDFDFF and (s_.fg & 0xFFFFFF) == 0, "letter keys white with black letters",
          repr(s_ and ("%06X" % (s_.bg & 0xFFFFFF), "%06X" % (s_.fg & 0xFFFFFF))))
    check(sp and kb.by_name(ks, "المد") is not None, "his own keys stay (the tatweel key beside the space)")
    shot("theme-tamam")
    # the gallery: «تمام» first, and «استعد شكلي قبل تمام» back to what he had
    set_prefs({"theme": None, "tamam_prev": None}, "no theme before the gallery")
    if open_page("themes"):
        x = ui.dump()
        t, d0 = ui.find("desc:سمة تمام", x), ui.find("desc:سمة مِداد (الافتراضي)", x)
        check(t and d0 and t.center[1] < d0.center[1], "the themes page shows «تمام» first", "%r %r" % (t, d0))
        if t:
            ui.tap_xy(*t.center)
            time.sleep(0.8)
            press_save()
            if sheet_shown(3):
                ui.tap(SAVE_OVER, 3)
                time.sleep(1.0)
            got = None
            for _ in range(8):
                got = prefs().get("theme")
                if got == "tamam":
                    break
                time.sleep(0.5)
            check(got == "tamam" and prefs().get("tamam_prev") == "", "one tap on «تمام» + «حفظ» picks it, and keeps the look he had",
                  repr((got, prefs().get("tamam_prev"))))
            if open_page("themes") and tap_scrolling("desc:استعد شكلي قبل تمام", 2, pause=0.8):
                press_save()
                if sheet_shown(3):
                    ui.tap(SAVE_OVER, 3)
                    time.sleep(1.0)
                back = None
                for _ in range(8):
                    back = prefs().get("theme")
                    if back in (None, ""):
                        break
                    time.sleep(0.5)
                check(back in (None, ""), "«استعد شكلي قبل تمام» brings back the look he had", repr(back))
            else:
                bad("«استعد شكلي قبل تمام» on the themes page")
    set_prefs({"theme": None, "tamam_prev": None}, "theme back")
    no_crash("tamam")


def s_style():
    """3.1.1: the blue (all its shades in the settings) and the font, on the keyboard."""
    st = kb.state() if ensure_kb() else None
    check(st and st.get("accent") == "0A84FF", "the keyboard's accent is iPhone's dark blue by default (%r)" % (st and st.get("accent")))
    check(st and st.get("font") == "phone", "the keys draw with the phone's font, as in 3.1 (%r)" % (st and st.get("font")))
    check(st and st.get("ui_font") == "ios", "the settings font is «آيفون القديم» by default (%r)" % (st and st.get("ui_font")))
    if set_prefs({"accent": "3478F6", "font": "tajawal"}, "blue and font") and ensure_kb():
        st = kb.wait_state(lambda s: s.get("accent") == "3478F6", 3)
        check(st and st.get("accent") == "3478F6" and st.get("ui_font") == "tajawal",
              "a chosen blue reaches the keyboard and the font choice is saved (%r %r)" % (kb.state().get("accent"), kb.state().get("ui_font")))
        check(st and st.get("font") == "phone", "a chosen settings font leaves the keys on the phone's font (%r)" % (st and st.get("font")))
        shot("style-tajawal")
        set_prefs({"accent": None, "font": None}, "blue and font back")
    if open_page("style"):
        d = ui.dump(windows=True)
        n = sum(1 for b in ("أزرق آيفون (غامق)", "أزرق آيفون (فاتح)", "أزرق لوحة المفاتيح", "أفتح قليلًا")
                if ui.find("desc:لون مِداد: " + b, d) or ui.find("desc:لون مِداد: " + b + "، مختار", d))
        check(n == 4, "«اللون والخط والشريط» shows the four blues (%d)" % n)
        check(find_scrolling("desc:خط صفحات الإعدادات: تجوال", 4), "the page has the settings font choices (خط صفحات الإعدادات: تجوال)")
        check(find_scrolling("text:أزرار تحديد الكل ونسخ ولصق", 6), "the page has the pills switch")
        shot("style-page")
    no_crash("style")


# ====================================================================== 18. emoji
def s_bar_tools():
    """3.1.1 (the Samsung keyboard he sent): no suggestions → the bar shows 😊 📋 文A [T] ⋯; a fresh copy shows first as a pill."""
    if not ensure_kb():
        bad("keyboard for the bar tools")
        return
    clear_field()
    st = kb.wait_state(lambda s: s.all("clip_chip") or len(s.all("bar_tool")) == 5, 4)
    if st and st.all("clip_chip"):
        x = st.xy("clip_close")
        check(x, "the newest copy in the bar has its × (clip_close)", repr(st.all("clip_chip")))
        if x:
            kb.tap(*x)
            st2 = kb.wait_state(lambda s: not s.all("clip_chip"), 3)
            check(st2, "× closes the newest copy in the bar", repr(kb.state().all("clip_chip")))
    st = kb.wait_state(lambda s: len(s.all("bar_tool")) == 5, 4)
    if not check(st, "empty bar shows 5 tools (إيموجي، الحافظة، الترجمة، استخراج النص، باقي الأدوات)",
                 repr(kb.state().all("bar_tool"))):
        return
    tools = {}
    for v in st.all("bar_tool"):
        p = v.split()
        tools[" ".join(p[:-2])] = (int(p[-2]), int(p[-1]))
    xs = [tools[n][0] for n in ("الرموز_التعبيرية", "الحافظة", "الترجمة", "استخراج_النص", "باقي_الأدوات") if n in tools]
    check(len(xs) == 5 and xs == sorted(xs, reverse=True), "the tools read from the right in Arabic (😊 📋 文A [T] ⋯)", repr(tools))
    shot("bar-tools")
    for name, panel in (("الحافظة", "clipboard"), ("الرموز_التعبيرية", "emoji"), ("الترجمة", "translate"), ("باقي_الأدوات", "more")):
        if name not in tools:
            bad("bar tool «%s»" % name)
            continue
        kb.tap(*tools[name])
        if panel == "translate":
            # 3.1.5 (his video): 文A opens a strip above the keys; the letters stay and type
            s3 = kb.wait_state(lambda s: s.get("tr_strip") == "1" and s.get("tr_status"), 4)
            check(s3 and s3.panel == "keyboard" and "اكتب" in (s3.get("tr_status") or ""),
                  "文A opens the translation strip above the keys and, with an empty field, says to type (%r)"
                  % ((s3 and (s3.panel, s3.get("tr_status"))),))
            check(kb.by_name(kb.keys(), "ب") is not None, "the letters stay on screen under the translation strip")
            # the strip makes the keyboard taller, so the bar (and 文A) moved up: read where 文A is now
            now = {}
            for v in kb.state().all("bar_tool"):
                q = v.split()
                now[" ".join(q[:-2])] = (int(q[-2]), int(q[-1]))
            if name in now:
                kb.tap(*now[name])
            check(kb.wait_state(lambda s: s.get("tr_strip") is None, 3), "文A again closes the strip", repr(now.get(name)))
            kb.wait_state(lambda s: len(s.all("bar_tool")) == 5, 3)
            continue
        s2 = kb.wait_state(lambda s: s.panel == panel, 4)
        check(s2, "bar tool «%s» opens the %s panel" % (name, panel), repr(kb.state().panel))
        if panel == "more":
            m = kb.state().named_xy("more")
            check(set(m.keys()) >= {"الإعدادات", "تعديل_الأزرار", "التحديد_والنسخ", "تبديل_اللغة", "لوحة_الأرقام", "الرموز"},
                  "⋯ has the other tools", repr(list(m.keys())))
            if "لوحة_الأرقام" in m:
                kb.tap(*m["لوحة_الأرقام"])
                check(kb.wait_state(lambda s: s.panel == "keyboard" and s.page == "numpad", 3), "⋯ → «لوحة الأرقام» opens the number pad",
                      repr((kb.state().panel, kb.state().page)))
                kb.press("أبج")
                kb.wait_state(lambda s: s.page == "ar", 3)
                continue
        close_panel()
        kb.wait_state(lambda s: s.panel == "keyboard", 3)
    # text from a photo: [T] opens «استخراج النص»; a picture with English words is read and «إدراج» types it
    if "استخراج_النص" in tools:
        img = make_text_png("MIDAD 311 OK")
        pushed = img and push_app_file(img, "scan_test.png")
        clear_field()
        kb.tap(*tools["استخراج_النص"])
        ok = ui.wait("text:استخراج النص", 6, windows=True)
        check(ok, "[T] opens «استخراج النص»")
        if ok and pushed:
            en = ui.find("text:English", ui.dump(windows=True))
            if en:
                ui.tap_xy(*en.center)
            got = None
            for _ in range(20):
                n = ui.find("desc:النص المستخرج", ui.dump(windows=True))
                t = ui.edit_text(n) if n else ""
                if t and "MIDAD" in t.upper():
                    got = t
                    break
                time.sleep(0.6)
            check(got, "the picture's English text is read on the phone (%r)" % got)
            shot("scan-text")
            ins = ui.find("text:إدراج", ui.dump(windows=True))
            if got and ins:
                ui.tap_xy(*ins.center)
                time.sleep(1.5)
                f = field_text()
                check(f and "MIDAD" in f.upper(), "«إدراج» types it into the field he came from (%r)" % f)
        else:
            ui.sh("input keyevent KEYCODE_BACK")
        time.sleep(0.6)
    clear_field()
    kb.type_text("مر")
    st = kb.wait_state(lambda s: s.all("sug"), 3)
    check(st and not st.all("bar_tool"), "typing a word replaces the bar tools with suggestions", repr(kb.state().all("bar_tool")))
    clear_field()
    no_crash("bar tools")


def make_text_png(text):
    """A white picture with big black text (for the text-from-photo check); its path, or None."""
    try:
        from PIL import Image, ImageDraw, ImageFont
    except Exception:
        warn("no PIL on the runner: text-from-photo reading not checked")
        return None
    img = Image.new("RGB", (900, 300), "white")
    d = ImageDraw.Draw(img)
    font = None
    for f in ("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", "/usr/share/fonts/truetype/liberation/LiberationSans-Bold.ttf"):
        if os.path.exists(f):
            font = ImageFont.truetype(f, 96)
            break
    d.text((40, 90), text, fill="black", font=font or ImageFont.load_default())
    fd, path = tempfile.mkstemp(suffix=".png")
    os.close(fd)
    img.save(path)
    return path


def push_app_file(local, name):
    """Puts a file in the app's own external files folder (where the test files are)."""
    dst = "/sdcard/Android/data/%s/files/%s" % (PKG, name)
    ui.run(["push", local, "/data/local/tmp/" + name], timeout=30)
    ui.sh("mkdir -p /sdcard/Android/data/%s/files; cp /data/local/tmp/%s %s; rm -f /data/local/tmp/%s" % (PKG, name, dst, name))
    return "No such" not in ui.sh("ls %s" % dst)


def s_emoji_sug():
    """3.1.6 (his pictures): a country's name shows its flag in the bar's last place, an emoji word shows its emoji, a near
    spelling still works, a tap puts it after the word, and the setting turns it off."""
    if not ensure_kb():
        bad("keyboard for emoji suggestions")
        return
    for word, want, what in (("ليبيا", "🇱🇾", "a country's name"), ("ليبيت", "🇱🇾", "one wrong letter"), ("حب", None, "an emoji word")):
        sg = typed_sugs(word)
        texts = [t for t, _, _ in sg]
        hit = [t for t in texts if (t == want if want else any(ord(ch) > 0x2000 and not ("\u0600" <= ch <= "\u06FF") for ch in t))]
        check(hit and texts[-1] == hit[0], "%s «%s» puts %s in the bar's last place" % (what, word, want or "an emoji"), repr(texts))
    sg = typed_sugs("ليبيا")
    flag = [x for x in sg if x[0] == "🇱🇾"]
    if flag:
        kb.tap(flag[0][1], flag[0][2])
        time.sleep(0.6)
        check(field_text() == "ليبيا 🇱🇾 ", "tapping the flag keeps the word and adds the flag after it (%r)" % field_text())
    shot("emoji-sug")
    clear_field()
    if set_prefs({"emoji_sug": False}, "emoji suggestions off") and ensure_kb():
        sg = typed_sugs("ليبيا")
        check(sg and not [x for x in sg if x[0] == "🇱🇾"], "the setting takes the flag off the bar", repr(sg))
        set_prefs({"emoji_sug": None}, "emoji suggestions back")
    clear_field()


def s_pill_319():
    """3.1.9 his words «نسخ منسوخ يكون يمين وكل شي يمين ف لغة انجليزية» and «ليش بعد نكتب نس منسوخ يعقد يختفي نبي مساحة ظهوره
    اقل للنصف»: the pill sits at the right in Arabic and in English, the tools and the select/copy/paste row keep the Arabic
    order in English, the pill takes at most a quarter of the bar, and it stays beside the suggestions or the tools while he
    types (no coming and going between words) until he uses it, closes it or copies something new."""
    if not ensure_kb():
        bad("keyboard for the pill")
        return
    switch_lang("ar")

    def look(why):
        st = kb.wait_state(lambda s: s.all("clip_chip") and s.get("chip_box") and s.get("bar_box"), 4)
        if not st:
            return None
        v = st.all("clip_chip")[0].rsplit(" ", 3)
        w, l, r, bw = [int(x) for x in st.get("chip_box").split()]
        bb = [int(x) for x in st.get("bar_box").split()]
        return {"st": st, "text": v[0], "x": int(v[1]), "y": int(v[2]), "w": w, "l": l, "r": r, "bw": bw, "bb": bb}

    def tools_x(st):
        out = {}
        for v in st.all("bar_tool"):
            q = v.split()
            out[" ".join(q[:-2])] = int(q[-2])
        return out

    copy_ascii("lima8pill")
    clear_field()
    a = look("ar")
    if not check(a, "pill: a new copy shows in the bar", repr(kb.state().all("clip_chip"))):
        return
    check(a["text"] == "lima8pill", "pill: it shows the copied text (%r)" % a["text"])
    check(a["w"] <= a["bw"] * 0.27 + 2, "pill: it takes at most a quarter of the bar, half of 3.1.8's (%d of %d px)" % (a["w"], a["bw"]))
    check(a["r"] >= a["bw"] - ui.dp(12), "pill: at the bar's right end in Arabic (%d..%d of %d)" % (a["l"], a["r"], a["bw"]))
    tx = tools_x(a["st"])
    check(len(tx) >= 4 and all(x < a["x"] for x in tx.values()), "pill: the tools sit to its left, more of them fit (%r)" % tx)
    shot("pill-arabic")
    er_ar = a["st"].named_xy("edit_row")
    # typing: the pill stays beside the words, at every step (no coming and going between words)
    seen = []
    for ch in ("م", "ر", " ", "ح", "ب"):
        kb.type_text(ch)
        time.sleep(0.5)
        seen.append(bool(kb.state().all("clip_chip")))
    check(all(seen), "pill: it stays while he types letters, a space and the next word (%r)" % seen)
    clear_field()
    kb.type_text("مر")
    st = kb.wait_state(lambda s: s.all("clip_chip") and s.sugs, 4)
    if check(st, "pill: beside the suggestions while a word is typed", repr((kb.state().all("clip_chip"), kb.state().sugs))):
        cx = int(st.all("clip_chip")[0].rsplit(" ", 3)[1])
        check(all(x < cx for _, x, _ in st.sugs), "pill: the suggestions sit to its left (%r, pill at %d)" % (st.sugs, cx))
        w0, x0, y0 = st.sugs[0]
        kb.tap(x0, y0)
        time.sleep(0.6)
        check(field_text().strip() == w0, "pill: a suggestion beside it still types (%r → %r)" % (w0, field_text()))
        check(kb.wait_state(lambda s: s.all("clip_chip"), 3), "pill: still there after the suggestion")
        shot("pill-typing")
    clear_field()
    kb.type_text("ظظظظ")
    st = kb.wait_state(lambda s: s.all("clip_chip"), 3)
    check(st, "pill: it stays with a word that has no suggestions", repr(kb.state().all("bar_tool")))
    clear_field()
    # English: the same arrangement as Arabic; the letter keys stay as they are
    if check(switch_lang("en"), "pill: English for the bar's direction"):
        e = look("en")
        if check(e, "pill: the copy still shows in English", repr(kb.state().all("clip_chip"))):
            check(e["r"] >= e["bw"] - ui.dp(12), "pill: at the bar's right end in English too (%d..%d of %d)" % (e["l"], e["r"], e["bw"]))
            tx = tools_x(e["st"])
            names = [n for n in ("الرموز_التعبيرية", "الحافظة", "الترجمة", "استخراج_النص", "باقي_الأدوات") if n in tx]
            xs = [tx[n] for n in names]
            check(len(xs) >= 4 and xs == sorted(xs, reverse=True) and all(x < e["x"] for x in xs),
                  "pill: in English the tools read from the right after the pill, as in Arabic (%r)" % tx)
            er_en = e["st"].named_xy("edit_row")
            if er_ar and er_en and "تحديد_الكل" in er_ar and "لصق" in er_en and "لصق" in er_ar and "تحديد_الكل" in er_en:
                same = (er_ar["تحديد_الكل"][0] > er_ar["لصق"][0]) == (er_en["تحديد_الكل"][0] > er_en["لصق"][0])
                check(same, "pill: the select all / copy / paste row keeps the Arabic order in English (%r / %r)" % (er_ar, er_en))
            q, p_ = kb.by_name(kb.keys(), "q"), kb.by_name(kb.keys(), "p")
            check(q and p_ and q.cx < p_.cx, "pill: the English letters keep their order (q left of p)")
            shot("pill-english")
            kb.type_text("he")
            st = kb.wait_state(lambda s: s.all("clip_chip") and s.sugs, 4)
            check(st, "pill: in English it stays beside the suggestions", repr((kb.state().all("clip_chip"), kb.state().sugs)))
            clear_field()
            e = look("en2") or e
            kb.tap(e["x"], e["y"])
            time.sleep(0.6)
            check(field_text() == "lima8pill", "pill: a tap pastes it in English (%r)" % field_text())
            check(kb.wait_state(lambda s: not s.all("clip_chip"), 3), "pill: once pasted it leaves the bar")
        switch_lang("ar")
    # × hides it, also while typing, until a new copy
    copy_ascii("mike7pill")
    clear_field()
    kb.type_text("مر")
    st = kb.wait_state(lambda s: s.all("clip_chip") and s.xy("clip_close"), 4)
    if check(st, "pill: its × while a word is typed", repr(kb.state().all("clip_chip"))):
        kb.tap(*st.xy("clip_close"))
        check(kb.wait_state(lambda s: not s.all("clip_chip"), 3), "pill: × hides it while typing")
        check(field_text() == "مر", "pill: × types nothing (%r)" % field_text())
        kb.type_text(" ب")
        time.sleep(0.5)
        check(not kb.state().all("clip_chip"), "pill: it stays hidden until a new copy")
    clear_field()
    copy_ascii("novem6pill")
    clear_field()
    a = look("new")
    check(a and a["text"] == "novem6pill", "pill: a new copy takes its place (%r)" % (a and a["text"]))
    clear_field()
    no_crash("the pill")


def s_emoji_button():
    """3.1.6 his words «لما نكتب ونبي نضيف سمايل مانلقىش زر متاعه بسبب ظهور مقترحات»: while words show, the emoji button keeps
    its place at the bar's end; one tap opens the emoji, and the word he typed stays as it was. With the pills on and off."""
    for pills in (True, False):
        if not pills and not set_prefs({"edit_row": False}, "pills off for the emoji button"):
            return
        if not ensure_kb():
            bad("keyboard for the emoji button")
            return
        what = "pills on" if pills else "pills off"
        places = set()
        for word in ("مر", "مرحب"):
            clear_field()
            kb.type_text(word)
            st = kb.wait_state(lambda s: s.get("sug_for") == word and s.sugs and s.xy("bar_emoji"), 4)
            check(st, "(%s) with words for «%s» the emoji button shows in the bar" % (what, word),
                  repr((kb.state().sugs, kb.state().all("bar_emoji"))))
            if st:
                places.add(st.xy("bar_emoji"))
        check(len(places) == 1, "(%s) the emoji button stays in one place as he types (%r)" % (what, places))
        st = kb.state()
        if st.xy("bar_emoji"):
            shot("emoji-button-words-" + ("pills" if pills else "nopills"))      # the button beside the words, before the tap
            kb.tap(*st.xy("bar_emoji"))
            s2 = kb.wait_state(lambda s: s.panel == "emoji" and s.emojis, 5)
            if check(s2, "(%s) one tap on it opens the emoji" % what, repr(kb.state().panel)):
                ch, x, y = s2.emojis[0]
                kb.tap(x, y)
                time.sleep(0.6)
                check(field_text() == "مرحب" + ch, "(%s) the emoji goes after «مرحب», which stays as typed (%r)" % (what, field_text()))
                shot("emoji-button-" + ("pills" if pills else "nopills"))
                close_panel()
        clear_field()
    set_prefs({"edit_row": None}, "pills back on")


def s_smart_touch():
    """3.1.6 «اللمس الذكي»: after «كتا», a tap on ي right at its edge next to ب types ب («كتاب»; «كتاي» starts no word), one ⌫
    brings back the ي he tapped, a tap in the middle of ي stays ي, and with the setting off nothing changes."""
    if not set_prefs({"smart_touch": True}, "smart touch on") or not ensure_kb():
        bad("keyboard with smart touch")
        return

    def edge_tap():
        ks = kb.keys()
        y, b = kb.by_name(ks, "ي"), kb.by_name(ks, "ب")
        if not y or not b:
            bad("keys ي and ب", repr([k.name for k in ks][:40]))
            return False
        dx = -1 if b.cx < y.cx else 1
        kb.tap(int(y.cx + dx * y.w * 0.42), y.cy)
        return True

    clear_field()
    kb.type_text("كتا")
    if edge_tap():
        time.sleep(0.5)
        check(field_text() == "كتاب", "a tap on ي's edge next to ب after «كتا» types ب (%r)" % field_text())
        check(kb.state().get("smart") == "ي>ب", "smart touch says it took ب for ي (%r)" % kb.state().get("smart"))
        kb.press("حذف")
        time.sleep(0.5)
        check(field_text() == "كتاي", "one ⌫ right after brings back the ي he tapped (%r)" % field_text())
    clear_field()
    kb.type_text("كتا")
    kb.press("ي")
    time.sleep(0.5)
    check(field_text() == "كتاي", "a tap in the middle of ي stays ي (%r)" % field_text())
    clear_field()
    kb.type_text("سلام")
    time.sleep(0.4)
    check(field_text() == "سلام", "a known word typed key by key is untouched (%r)" % field_text())
    clear_field()
    if set_prefs({"smart_touch": None}, "smart touch off") and ensure_kb():
        kb.type_text("كتا")
        if edge_tap():
            time.sleep(0.5)
            check(field_text() == "كتاي", "with the setting off the edge tap types ي (%r)" % field_text())
    clear_field()


def emoji_search_checks():
    """3.1.6 (his second picture): the emoji panel's search, typed with مِداد's own letters; the app's field stays as it was
    until a result is tapped, and the search stays open for another."""
    clear_field()
    kb.press("الرموز التعبيرية")
    st = kb.wait_state(lambda s: s.panel == "emoji" and s.xy("emoji_search"), 6)
    if not check(st, "the emoji panel has «بحث»", repr(kb.state().all("emoji_search"))):
        close_panel()
        return
    kb.tap(*st.xy("emoji_search"))
    st = kb.wait_state(lambda s: s.get("esearch") == "1" and s.panel == "keyboard", 3)
    if not check(st, "«بحث» brings the letters back with the search line above them", repr(kb.state().panel)):
        return
    kb.type_text("ليبيا")
    st = kb.wait_state(lambda s: s.get("esearch_q") == "ليبيا" and s.all("esearch_r"), 4)
    check(st, "the letters type into the search line (%r)" % kb.state().get("esearch_q"))
    check(field_text() == "", "the app's field is untouched while searching (%r)" % field_text())
    rs = [v.rsplit(" ", 2) for v in (st.all("esearch_r") if st else [])]
    check(rs and rs[0][0] == "🇱🇾", "«ليبيا» finds 🇱🇾 first", repr([r[0] for r in rs]))
    fl = st.xy("esearch_field") if st else None
    rr = st.xy("esearch_r") if st else None
    if fl and rs:
        check(int(rs[0][2]) < fl[1], "the results sit above the search line, the line is low", "%r %r" % (rs[0], fl))
    shot("emoji-search")
    if rs:
        kb.tap(int(rs[0][1]), int(rs[0][2]))
        time.sleep(0.5)
        check(field_text() == "🇱🇾", "a result goes into the app's field (%r)" % field_text())
        check(kb.state().get("esearch") == "1", "the search stays open for another")
    for _ in range(5):
        kb.press("حذف")
    time.sleep(0.3)
    check(field_text() == "🇱🇾", "⌫ while searching deletes in the search, not in the field (%r)" % field_text())
    kb.type_text("قلب")
    st = kb.wait_state(lambda s: s.get("esearch_q") == "قلب" and s.all("esearch_r"), 4)
    check(st, "«قلب» finds hearts", repr(kb.state().all("esearch_r")))
    c = kb.state().xy("esearch_close")
    if c:
        kb.tap(*c)
        st = kb.wait_state(lambda s: s.panel == "emoji" and not s.get("esearch"), 3)
        check(st, "✕ goes back to the emoji panel", repr(kb.state().panel))
    close_panel()
    kb.wait_state(lambda s: s.panel == "keyboard", 3)
    kb.type_text("هلا")
    time.sleep(0.4)
    check(field_text() == "🇱🇾هلا", "after the search the letters type in the field again (%r)" % field_text())
    clear_field()


def s_emoji_swipe():
    """3.1.8 his words «نبي سحب يمين يسار لتنقل بين صفحات الايموجي»: a sideways swipe on the emoji moves to the next or previous
    page (the pages run right to left like the tabs: the finger moving right brings in the page on the left). Short and slow
    goes back; a quick flick goes on; no page past the first or the last; up and down still scrolls; nothing is typed."""
    if not ensure_kb():
        bad("keyboard for the emoji swipe")
        return
    clear_field()
    kb.press("الرموز التعبيرية")
    # it opens on the page he used last (here ⭐, emptied by the favourites check): wait for the panel and its tabs only
    st = kb.wait_state(lambda s: s.panel == "emoji" and len(s.named_xy("emoji_cat")) >= 5, 6)
    if not check(st, "swipe: the emoji panel opens", repr(kb.state())):
        close_panel()
        return
    tabs = st.named_xy("emoji_cat")
    cats = list(tabs.keys())
    W = int(ui.sh("wm size").split()[-1].split("x")[0]) if "x" in ui.sh("wm size") else 1080

    def on(cat):
        kb.tap(*tabs[cat])
        return kb.wait_state(lambda s: s.get("emoji_tab") == cat and (s.emojis or cat in ("fav", "recent")), 3) or kb.state()

    def row_y(s):
        ys = sorted(e[2] for e in s.emojis) if s.emojis else []
        return ys[len(ys) // 2] if ys else None

    def sw(name, x1, x2, ms, y=None, y2=None):
        s0 = kb.state()
        y = y or row_y(s0) or 1500
        ui.swipe(x1, y, x2, y2 or y, ms)
        time.sleep(0.8)
        return kb.wait_state(lambda s: s.get("emoji_swipe") not in (None, s0.get("emoji_swipe")) or s.get("emoji_tab") != s0.get("emoji_tab"), 2) or kb.state()

    mid = cats[min(3, len(cats) - 2)]                      # a page with pages on both sides
    i = cats.index(mid)
    s = on(mid)
    y = row_y(s)
    s = sw("right", int(W * 0.25), int(W * 0.8), 300, y)
    check(s.get("emoji_tab") == cats[i + 1], "swipe: the finger moving right goes to the next page, the tab on the left "
          "(%s → %s, %r)" % (mid, s.get("emoji_tab"), s.get("emoji_swipe")))
    s = sw("left", int(W * 0.8), int(W * 0.25), 300, y)
    check(s.get("emoji_tab") == mid, "swipe: the finger moving left comes back (%r, %r)" % (s.get("emoji_tab"), s.get("emoji_swipe")))
    s = sw("short", int(W * 0.5), int(W * 0.5) + int(W * 0.12), 900, y)
    check(s.get("emoji_tab") == mid and (s.get("emoji_swipe") or "").split()[1:2] == ["0"],
          "swipe: a short slow drag goes back to the same page (%r, %r)" % (s.get("emoji_tab"), s.get("emoji_swipe")))
    s = sw("flick", int(W * 0.45), int(W * 0.45) + int(W * 0.2), 70, y)
    check(s.get("emoji_tab") == cats[i + 1], "swipe: a quick short flick goes to the next page (%r, %r)"
          % (s.get("emoji_tab"), s.get("emoji_swipe")))
    s = on(cats[0])
    s = sw("first", int(W * 0.8), int(W * 0.25), 300, y)
    check(s.get("emoji_tab") == cats[0], "swipe: past the first page (⭐) nothing moves (%r)" % s.get("emoji_tab"))
    s = on(cats[-1])
    s = sw("last", int(W * 0.25), int(W * 0.8), 300, y)
    check(s.get("emoji_tab") == cats[-1], "swipe: past the last page nothing moves (%r)" % s.get("emoji_tab"))
    # up and down still scrolls the page, and a mostly-upward drag never changes the page
    s = on(mid)
    first = s.emojis[0][0] if s.emojis else None
    ys = sorted(e[2] for e in s.emojis) if s.emojis else [1500]
    s2 = sw("up", int(W * 0.5), int(W * 0.5) + 60, 400, max(ys), min(ys))
    check(s2.get("emoji_tab") == mid and s2.emojis and s2.emojis[0][0] != first,
          "swipe: a drag up still scrolls the emoji, the page stays (%r)" % s2.get("emoji_tab"))
    # a long press opens its bar; a sideways swipe closes it and moves on
    s = on(mid)
    if s.emojis:
        ch, x, yy = s.emojis[0]
        ui.hold(x, yy, 800)
        s3 = kb.wait_state(lambda q: q.get("emoji_long"), 3)
        if check(s3, "swipe: a long press opens the emoji's bar first"):
            s4 = sw("after long", int(W * 0.25), int(W * 0.8), 300, y)
            check(not s4.get("emoji_long") and s4.get("emoji_tab") == cats[i + 1],
                  "swipe: the swipe closes that bar and moves to the next page (%r)" % s4.get("emoji_tab"))
    check(field_text() == "", "swipe: nothing was typed by the swipes", repr(field_text()))
    s = on(mid)
    if s.emojis:
        ch, x, yy = s.emojis[0]
        kb.tap(x, yy)
        time.sleep(0.5)
        check(field_text() == ch, "swipe: a tap on an emoji still types it (%s)" % ch, repr(field_text()))
    shot("emoji-swipe")
    close_panel()
    clear_field()


def s_emoji():
    if not ensure_kb():
        bad("keyboard for emoji")
        return
    kb.press("الرموز التعبيرية")
    st = kb.wait_state(lambda s: s.panel == "emoji" and len(s.emojis) >= 5, 6)
    if not check(st, "the «إيموجي» key opens the emoji panel with emojis", repr(kb.state())):
        close_panel()
        return
    check(st.get("emoji_style") == "system", "emoji style system by default (%r)" % st.get("emoji_style"))
    ch, x, y = st.emojis[0]
    kb.tap(x, y)
    time.sleep(0.5)
    check(field_text() == ch, "tapping an emoji types it (%s)" % ch, repr(field_text()))
    shot("emoji")
    # 3.1 emoji ×n: only the emoji just tapped, in the suggestions bar; one tap = 10 (not 11); once; ⌫ = back to one
    s2 = kb.wait_state(lambda s: len(s.all("emoji_x")) == 4, 3)
    xs = s2.all("emoji_x") if s2 else []
    check(len(xs) == 4 and all(ch in v for v in xs) and [v.split()[0] for v in xs] == ["3", "5", "10", "20"],
          "the bar offers %s ×3 ×5 ×10 ×20 (the emoji just tapped only)" % ch, repr(xs))
    check(s2 and s2.xy("clip_close"), "the ×n strip has its ✕")
    check(kb.state().panel == "emoji", "the emoji panel stays open after a tap (he can tap again)", repr(kb.state().panel))
    xs = [v for v in xs if v.split()[0] in ("10", "20")]
    if len(xs) == 2:
        p = xs[0].rsplit(" ", 2)
        kb.tap(int(p[1]), int(p[2]))
        time.sleep(0.6)
        check(field_text() == ch * 10, "×10 makes it 10 of %s (not 11)" % ch, repr(field_text()))
        # 3.1.2 his words «نبي لما نضغط الإيموجي 20 يسمح لي نضغط أخرى إيموجي 20»: the strip stays, each tap adds n more
        s6 = kb.wait_state(lambda s: len(s.all("emoji_x")) == 4, 3)
        check(s6 is not None, "the ×n strip stays after a tap (he can tap it again)", repr(kb.state().all("emoji_x")))
        if s6:
            x20 = [v for v in s6.all("emoji_x") if v.split()[0] == "20"]
            for want in (30, 50):
                if not x20:
                    break
                q = x20[0].rsplit(" ", 2)
                kb.tap(int(q[1]), int(q[2]))
                time.sleep(0.6)
                check(field_text() == ch * want, "×20 again adds 20 more (%d of %s)" % (want, ch), "%d" % (len(field_text()) // max(1, len(ch))))
                s7 = kb.wait_state(lambda s: len(s.all("emoji_x")) == 4, 3)
                x20 = [v for v in s7.all("emoji_x") if v.split()[0] == "20"] if s7 else []
            check(kb.state().panel == "emoji", "the emoji panel stays open through the ×20 taps", repr(kb.state().panel))
        d = kb.state().xy("emoji_del")
        if d:
            kb.tap(*d)
            time.sleep(0.5)
        # the panel's ⌫ deletes one emoji; the keyboard's ⌫ (letters) is the «back to one» one: try it on the keys
        close_panel()
        clear_field()
        kb.press("الرموز التعبيرية")
        st = kb.wait_state(lambda s: s.panel == "emoji" and len(s.emojis) >= 5, 6) or kb.state()
        if st.emojis:
            ch, x, y = st.emojis[0]
            kb.tap(x, y)
            s3 = kb.wait_state(lambda s: len(s.all("emoji_x")) == 4, 3)
            if s3:
                p = s3.all("emoji_x")[3].rsplit(" ", 2)
                kb.tap(int(p[1]), int(p[2]))
                time.sleep(0.6)
                check(field_text() == ch * 20, "×20 makes it 20", repr(field_text()))
                close_panel()
                kb.wait_state(lambda s: s.panel == "keyboard", 3)
                kb.press("حذف")
                time.sleep(0.5)
                check(field_text() == ch, "one ⌫ right after ×20 brings it back to one %s" % ch, repr(field_text()))
    close_panel()
    # 3.1 favourites: ⭐ first tab; long-press an emoji → «أضفه إلى المفضلة»; it shows in ⭐; long-press again → «شيله»
    clear_field()
    kb.press("الرموز التعبيرية")
    st = kb.wait_state(lambda s: s.panel == "emoji" and len(s.emojis) >= 5, 6) or kb.state()
    cats = list(st.named_xy("emoji_cat").keys())
    check(cats[:2] == ["fav", "recent"], "the emoji tabs start with ⭐ favourites, then recently used", repr(cats))
    tabs = st.named_xy("emoji_cat")
    if "smileys" in tabs:
        kb.tap(*tabs["smileys"])
        st = kb.wait_state(lambda s: s.get("emoji_tab") == "smileys" and len(s.emojis) >= 5, 3) or kb.state()
    if len(st.emojis) >= 3:
        e3, x, y = st.emojis[2]
        kb.hold(x, y, 800)
        s4 = kb.wait_state(lambda s: s.get("emoji_long") == e3, 3)
        btns = s4.named_xy("emoji_long_btn") if s4 else {}
        check("أضفه_إلى_المفضلة" in btns, "long-press %s shows «⭐ أضفه إلى المفضلة»" % e3, repr(btns))
        if "أضفه_إلى_المفضلة" in btns:
            kb.tap(*btns["أضفه_إلى_المفضلة"])
            s5 = kb.wait_state(lambda s: e3 in (s.get("emoji_favs") or "").split(), 3)
            check(s5, "%s is in the favourites" % e3, repr(kb.state().get("emoji_favs")))
            st = kb.state()
            kb.tap(*st.named_xy("emoji_cat")["fav"])
            s6 = kb.wait_state(lambda s: s.get("emoji_tab") == "fav" and [e[0] for e in s.emojis] == [e3], 3)
            check(s6, "the ⭐ tab shows it", repr(kb.state().emojis))
            shot("emoji-favourites")
            if s6:
                _, x, y = s6.emojis[0]
                kb.hold(x, y, 800)
                s7 = kb.wait_state(lambda s: "أزله_من_المفضلة" in s.named_xy("emoji_long_btn"), 3)
                if s7:
                    kb.tap(*s7.named_xy("emoji_long_btn")["أزله_من_المفضلة"])
                    check(kb.wait_state(lambda s: s.get("emoji_tab") == "fav" and not s.emojis, 3),
                          "«أزله من المفضلة» takes it out (⭐ is empty again)", repr(kb.state().emojis))
                else:
                    bad("«أزله من المفضلة» on a favourite")
    else:
        bad("emojis to long-press")
    close_panel()
    no_crash("emoji")


# ====================================================================== 19. themes (+ a key's own colour wins)
THEMES = [("amoled", "أسود", "dark"), ("light", "فاتح", "light"), ("galaxy", "مجرة", "animated")]
GALLERY_PICK = ("ios", "آيفون (تلقائي)")  # assets/themes/builtin.json: first theme of the first gallery category
THEME_EXTRA = {"light": {"clip_keep": None, "clip_max": None},
               "galaxy": {"float_translate": True}}  # settings written together to save restarts


def s_themes():
    # the gallery (ThemesPage): cells «ثيم <name>», «مِداد (الافتراضي)» first, then the categories (the first is the automatic
    # day/night themes, so «آيفون (تلقائي)» is near the top); a tap marks the cell (selected) and only «حفظ» keeps it
    gid, gname = GALLERY_PICK
    picked = False
    if prefs().get("theme") == gid:
        set_prefs({"theme": None}, "no theme")
    if open_page("themes"):
        x = ui.dump()
        d0 = ui.find("desc:سمة مِداد (الافتراضي)", x)
        check(d0, "the theme gallery starts with «مِداد (الافتراضي)»")
        shot("themes-page")
        cell = tap_scrolling("desc:سمة " + gname, 6, pause=1.0)
        if check(cell, "the gallery has «%s»" % gname):
            c2 = find_scrolling("desc:سمة " + gname, 2)
            check(c2 and c2.selected, "tapping «%s» marks it as the theme in use" % gname, repr(c2))
            check(prefs().get("theme") != gid, "…but nothing is saved before «حفظ»", repr(prefs().get("theme")))
            press_save()
            if sheet_shown(3):
                ui.tap(SAVE_OVER, 3)
                time.sleep(1.0)
            for _ in range(8):
                if prefs().get("theme") == gid:
                    picked = True
                    break
                time.sleep(0.5)
    check(picked, "picking the theme «%s» in the gallery + «حفظ» saves it" % gname, repr(prefs().get("theme")))
    seen = {}
    for tid, tname, kind in THEMES:
        vals = {"theme": tid}
        vals.update(THEME_EXTRA.get(tid, {}))
        if (prefs().get("theme") != tid or tid in THEME_EXTRA) and not set_prefs(vals, "theme " + tid):
            continue
        if not ensure_kb():
            bad("keyboard with theme " + tid)
            continue
        ks = kb.keys()
        s_ = kb.by_name(ks, "س")
        if not s_:
            bad("theme %s: key س" % tid)
            continue
        seen[tid] = (s_.bg, s_.fg)
        shot("theme-" + tid)
        if kind == "dark":
            check(lum(s_.bg) < 0.35 and lum(s_.fg) > 0.6, "dark theme «%s»: dark keys, light letters (bg %08X fg %08X)" % (tname, s_.bg, s_.fg))
        elif kind == "light":
            check(lum(s_.bg) > 0.7 and lum(s_.fg) < 0.4, "light theme «%s»: light keys, dark letters (bg %08X fg %08X)" % (tname, s_.bg, s_.fg))
        else:
            st = kb.state()
            a = st.keys_area
            if a:
                r1 = ui.raw_screen()
                time.sleep(1.5)
                r2 = ui.raw_screen()
                if r1.ok and r2.ok:
                    if r1.region(a[1], a[1] + a[3]) != r2.region(a[1], a[1] + a[3]):
                        ok("animated theme «%s» moves (two captures differ)" % tname)
                    else:
                        warn("animated theme «%s» did not move between two captures (animations are off on this emulator?)" % tname)
        ba = kb.by_name(ks, "ب")
        if "bg" in HEAVY and ba:
            check(ba.bg & 0xFFFFFF == HEAVY["bg"], "theme «%s»: ب keeps its own key colour #%06X" % (tname, HEAVY["bg"]), "%08X" % ba.bg)
            raw = ui.raw_screen()
            px = raw.rgb(ba.cx - ba.w * 0.3, ba.cy + ba.h * 0.25) if raw.ok else None
            want = ((HEAVY["bg"] >> 16) & 255, (HEAVY["bg"] >> 8) & 255, HEAVY["bg"] & 255)
            if px is not None and sum(abs(p - q) for p, q in zip(px, want)) > 90:
                warn("theme «%s»: the pixel inside ب is %s, its own colour is %s" % (tname, px, want))
        if "fg" in HEAVY and ba:
            check(ba.fg & 0xFFFFFF == HEAVY["fg"], "theme «%s»: ب keeps its own text colour #%06X" % (tname, HEAVY["fg"]), "%08X" % ba.fg)
    if len(seen) == 3:
        check(len(set(seen.values())) == 3, "the three themes draw the keys differently", repr(seen))
    no_crash("themes")


# ====================================================================== 20. floating translate
def s_translate_strip():
    """3.1.5 his video: in an empty search field 文A hid the letters and the white box did nothing. Now 文A opens a short
    strip above the keys: he types with the letters under it, the strip translates after a short pause, a tap on the result
    puts the translation in place of the text, and a password field gets no translation. The language file may not be
    downloaded on the test phone, so a missing translation is a warning, not a failure; the strip's own behaviour is checked."""
    if not ensure_kb():
        return
    clear_field()
    st = kb.wait_state(lambda s: any(v.split()[0] == "الترجمة" for v in s.all("bar_tool")), 4)
    tool = None
    for v in (st.all("bar_tool") if st else []):
        q = v.split()
        if q[0] == "الترجمة":
            tool = (int(q[-2]), int(q[-1]))
    if not tool:
        bad("the bar's 文A tool", repr(kb.state().all("bar_tool")))
        return
    kb.tap(*tool)
    s1 = kb.wait_state(lambda s: s.get("tr_strip") == "1", 4)
    if not check(s1 and s1.panel == "keyboard", "文A opens the translation strip and the keys stay", repr(kb.state().panel)):
        return
    sb = s1.get("tr_strip_box")
    ks = kb.keys()
    if sb and ks:
        top_keys = min(k.cy - k.h // 2 for k in ks)
        check(int(sb.split()[1]) <= top_keys + 2, "the strip sits above the keys (strip %s, keys from %d)" % (sb, top_keys))
    shot("translate-strip-empty")
    # he types with the strip open
    for ch in "سلام":
        kb.press(ch)
    typed = field_text()
    check(typed != "", "with the strip open the letters type (%r)" % typed)
    s2 = kb.wait_state(lambda s: s.get("tr_status") and "اكتب" not in s.get("tr_status"), 4)
    check(s2 is not None, "a moment after typing, the strip starts translating (%r)" % (kb.state().get("tr_status"),))
    s3 = kb.wait_state(lambda s: s.get("tr_result"), 25)
    shot("translate-strip-result")
    if s3 and s3.xy("tr_box"):
        # «تلقائي»: Arabic goes to English (ML Kit can take a short Arabic word for Persian; 3.1.5 keeps it Arabic)
        check(re.search("[A-Za-z]", s3.get("tr_result") or ""), "«تلقائي» translates the Arabic word into English (%r)"
              % s3.get("tr_result"))
        kb.tap(*s3.xy("tr_box"))
        time.sleep(1.0)
        t = field_text()
        check(t == s3.get("tr_result"), "tapping the result puts the translation in place of the text (%r → %r)" % (typed, t))
        check(kb.wait_state(lambda s: s.get("tr_strip") is None, 3), "after replacing, the strip closes")
    else:
        warn("no translation came (the language file needs a download on this phone): %r" % (kb.state().get("tr_status"),))
        x = kb.state().named_xy("tr_btn").get("إغلاق")
        if x:
            kb.tap(*x)
        check(kb.wait_state(lambda s: s.get("tr_strip") is None, 3), "✕ closes the translation strip")
    clear_field()
    kb.wait_state(lambda s: any(v.split()[0] == "الترجمة" for v in s.all("bar_tool")), 4)
    # opening another panel closes the strip
    kb.tap(*tool)
    if kb.wait_state(lambda s: s.get("tr_strip") == "1", 3):
        open_clip()
        check(kb.wait_state(lambda s: s.panel == "clipboard" and s.get("tr_strip") is None, 3),
              "opening the clipboard closes the translation strip")
        close_panel()
    no_crash("translate strip")


def s_translate():
    ui.sh("appops set %s SYSTEM_ALERT_WINDOW allow" % PKG)
    p = prefs()
    # 3.1.3: «تلقائي» (no translate_dir, no translate_to) = English → Arabic, Arabic → English
    if not (p.get("float_translate") is True and p.get("translate_to") is None and p.get("translate_dir") is None):
        if not set_prefs({"float_translate": True, "translate_to": None, "translate_dir": None}, "floating translate (auto)"):
            return
    if not ensure_kb():
        return
    n0 = ui.sh("logcat -d -v raw -s MidadTest:I | grep -c 'bubble shown'").strip()
    copy_ascii("good morning")
    seen = None
    end = time.time() + 6
    while time.time() < end:
        n1 = ui.sh("logcat -d -v raw -s MidadTest:I | grep -c 'bubble shown'").strip()
        x = ui.dump(windows=True)
        b = ui.find("desc:ترجمة المنسوخ", x)
        if b or (n1.isdigit() and n0.isdigit() and int(n1) > int(n0)):
            seen = b or True
            break
        time.sleep(0.5)
    if not check(seen, "copying shows the floating translate button («ترجمة المنسوخ»)"):
        return
    b = seen if seen is not True else ui.find("desc:ترجمة المنسوخ", ui.dump(windows=True))
    if b:
        ui.tap_xy(*b.center)
        card = ui.wait("~الترجمة", 4, windows=True, save=False)
        check(card, "tapping it opens the translation card")
        # CopyBubble: «نص الترجمة» reads «نترجموا…» / progress lines / an error until the translation comes; only a finished
        # translation enables the card's «نسخ» button (progress and error lines are Arabic too, so the text alone proves nothing)
        end = time.time() + 30
        out, done = "", False
        while time.time() < end:
            x = ui.dump(windows=True)
            n = ui.find("desc:نص الترجمة", x)
            out = n.text if n else ""
            done = any(c.enabled and c.pkg == PKG for c in ui.find_all("desc:نسخ", x))
            if done:
                break
            time.sleep(1.5)
        shot("translate-card")
        d = ui.find("desc:لغة الترجمة", ui.dump(windows=True))
        check(d and "تلقائي" in (d.text or "") and "الإنجليزي" in (d.text or "") and "العربي" in (d.text or ""),
              "«تلقائي» finds English and translates it to Arabic (%r)" % (d and d.text))
        if done and out and re.search("[\u0600-\u06ff]", out) and "good morning" not in out.lower():
            ok("the card shows an Arabic translation (%s)" % out[:40])
        else:
            warn("no translation shown (the language model needs a download): %r" % out[:80])
        ui.key(4)
    no_crash("translate")


# ====================================================================== 21. conflicts: everything together on the heavy design
SENTENCE = "مرحبا يا خوي ضابط ظل ثلاثة"


def cursor_to_end():
    """Puts the field's cursor after its last character (ctrl+end, then plain end), checked with state.tsv's cursor."""
    n = len(field_text() or "")
    for keys in ("keycombination 113 123", "keyevent 123", "keyevent 123"):
        ui.sh("input " + keys)
        if kb.wait_state(lambda s: s.cursor == n, 1.5):
            return True
    warn("cursor_to_end: the cursor is at %r, not %d" % (kb.state().cursor, n))
    return False


def s_conflicts():
    if not set_prefs({"theme": "galaxy", "number_row": False, "symbol_hints": False, "float_translate": None,
                      "translate_to": None}, "conflict design"):
        return
    if not ensure_kb():
        bad("keyboard for the conflict test")
        return
    st = kb.state()
    ks = kb.keys()
    check(st.int("numrow") == 0 and kb.by_name(ks, "1") is None, "conflict: number row off on the heavy design")
    check(same_row_between(ks, "ض", "ش", "س", "ي") and kb.by_name(ks, "ث") is not None, "conflict: the heavy layout is in use")
    shot("conflict-start")
    want = ""

    def same(step):
        t = field_text()
        check(t == want, "conflict: %s → the text is exactly %r" % (step, want), repr(t))
        return t == want

    kb.type_text(SENTENCE)
    want = SENTENCE
    same("typing the sentence key by key (moved ض ظ ث, theme, no number row)")
    # symbol hints off (3.1, his case «خفيت رموز الحروف»): the «!» is not drawn on ض, but its long press still offers it
    ks = kb.keys()
    k = kb.by_name(ks, "ض")
    check(k and k.hint == "", "conflict: with symbol hints off ض shows no corner symbol", repr(k))
    pop, _ = long_press_popup(k)
    check(pop == ["!"], "conflict: with symbol hints off the long press of ض still offers «!»", repr(pop))
    want += "!"
    same("long-press ض with hints off types its hidden «!»")
    kb.press("حذف")
    want = SENTENCE
    same("delete")
    # language: swipe + key
    kb.press("مسافة")
    want += " "
    swipe_space(1)
    check(kb.wait_state(lambda s: s.lang == "en", 3), "conflict: space swipe → English")
    kb.type_text("ok")
    want += "ok"
    swipe_space(-1)
    check(kb.wait_state(lambda s: s.lang == "ar" and s.page == "ar", 3), "conflict: space swipe → Arabic")
    kb.press("تبديل اللغة")
    check(kb.wait_state(lambda s: s.lang == "en", 3), "conflict: «تبديل اللغة» key → English")
    kb.press("تبديل اللغة")
    check(kb.wait_state(lambda s: s.lang == "ar" and s.page == "ar", 3), "conflict: «تبديل اللغة» key on English → Arabic")
    same("language round trips")
    # symbols and the number pad
    kb.press("مسافة")
    want += " "
    kb.press("الرموز")
    page_is("sym1")
    kb.press("التالي")
    page_is("sym2")
    kb.press("الحروف")
    check(page_is("ar"), "conflict: symbols ‹ › and «أبج» back")
    k = kb.by_name(kb.keys(), "الرموز")
    ui.hold(k.cx, k.cy, long_ms() + 450)
    if check(page_is("numpad"), "conflict: long-press ?123 → number pad", "key_up %r page %r long %r"
             % (kb.state().get("key_up"), kb.state().page, long_ms())):
        kb.press("5")
        want += "5"
        kb.press("الحروف")
        page_is("ar")
    same("symbols and number pad round trip")
    # panels open and close without typing
    for key, panel in (("الرموز التعبيرية", "emoji"), ("الحافظة", "clipboard")):
        kb.press(key)
        check(kb.wait_state(lambda s: s.panel == panel, 4), "conflict: «%s» opens its panel" % key)
        close_panel()
        check(kb.wait_state(lambda s: s.panel == "keyboard" and s.page == "ar", 3), "conflict: back to the letters from «%s»" % key)
    pop, seen = long_press_popup(kb.by_name(kb.keys(), "ك"))
    check(seen and seen.panel == "text_menu", "conflict: long-press ك → text menu")
    close_panel()
    same("emoji, clipboard and text menu opened and closed")
    # the lens
    c0 = kb.state().cursor
    # the cursor is at the end of «… ok 5», a left-to-right ending: only a slide to the left has letters to move over
    # (a slide to the right stays at the end, as it should), so the left slide comes first and the right one is the fallback
    held, _ = lens_slide(-1.1)
    first = held
    first_moves = kb.state().get("lens_move")
    after1 = kb.wait_state(lambda s: s.lens != 1, 2.0, 0.15)
    if after1 is None:
        warn("the lens stayed open after the finger lifted (its end never reached the keyboard; space_last %r)"
             % kb.state().get("space_last"))
    if not (held and held.cursor not in (None, c0)):
        held, _ = lens_slide(1.1)
    lens_ok = bool(held and held.lens == 1 and held.cursor != c0)
    if not lens_ok and "Midad-3.1.6" in APK_NAME[0]:
        # his choice for 3.1.6 only (24 Dec 20:13, «1»): this old fault (since 3.1.3, the same rate on 3.1.5) does not hold this
        # one release; it is still reported as failing, and it blocks again from 3.1.7, where it gets fixed
        warn("KNOWN FAULT, still failing (not blocking for 3.1.6 only, his choice): conflict: the lens moves the cursor %r" % held)
    elif not check(lens_ok, "conflict: the lens moves the cursor", repr(held)):
        pass
    if not lens_ok:
        say("   lens: moves of the 1st slide %r" % first_moves)
        # what the lens had to work with (length of its text, its cursor), the space key and the key width
    if not lens_ok:
        sp = space_key(kb.keys())
        say("   lens: space_last %r, last move %r" % (kb.state().get("space_last"), kb.state().get("lens_move")))
        say("   lens: c0 %r, 1st %r (text %r, dbg %r), 2nd text %r dbg %r, space %r, unit %r" % (
            c0, first and first.cursor, first and first.get("lens_text"), first and first.get("lens_dbg"),
            held and held.get("lens_text"), held and held.get("lens_dbg"), sp and (sp.cx, sp.w), kb.unit_w()))
    cursor_to_end()
    same("lens (cursor back to the end)")
    # his phrase and a learned pick show, nothing is typed by them
    kb.press("مسافة")
    want += " "
    s = typed_sugs_keep("الس")
    check(s and s[0][0] == PHRASE, "conflict: «الس» still shows his phrase first", repr([x[0] for x in s]))
    for _ in range(3):
        kb.press("حذف")
    if HEAVY.get("learned"):
        s = typed_sugs_keep("مس")
        check(s and s[0][0] == HEAVY["learned"], "conflict: the learned «%s» still comes first for «مس»" % HEAVY["learned"],
              repr([x[0] for x in s]))
        for _ in range(2):
            kb.press("حذف")
    same("phrase and learned prediction shown, nothing typed")
    kb.type_text("بنغازي")
    want += "بنغازي"
    same("final word")
    shot("conflict-end")
    no_crash("conflicts")


def typed_sugs_keep(word, timeout=5):
    kb.type_text(word)
    return sugs_for(word, 1, timeout)


# ====================================================================== update from the last release (3.1.3)
UPG = {}


def push_app_files(files):
    """Writes {name: text} into the app's files dir as the app's own user (needs root)."""
    for name, text in files.items():
        fd, tmp = tempfile.mkstemp()
        with os.fdopen(fd, "w", encoding="utf-8") as fh:
            fh.write(text)
        ui.run(["push", tmp, "/data/local/tmp/" + name], timeout=30)
        os.unlink(tmp)
        ui.sh("mkdir -p /data/data/{p}/files; cp /data/local/tmp/{n} /data/data/{p}/files/{n}; "
              "chown $(stat -c %u:%g /data/data/{p}) /data/data/{p}/files /data/data/{p}/files/{n}; "
              "chmod 660 /data/data/{p}/files/{n}; restorecon -R /data/data/{p}/files; rm -f /data/local/tmp/{n}"
              .format(p=PKG, n=name))


def s_upgrade_prep():
    """Before the new APK goes on: the last release, with his kind of data saved by it (a design of 3.1.x with his own edits,
    a shortcut, a learned word, a pinned copy). s_setup then installs the new APK over it with «install -r»."""
    prev = os.environ.get("MIDAD_PREV_APK", "")
    if not prev or not os.path.isfile(prev):
        bad("the last release's APK for the update check (MIDAD_PREV_APK)", prev)
        return False
    ui.run(["wait-for-device"], timeout=120)
    for _ in range(90):
        if ui.sh("getprop sys.boot_completed").strip() == "1":
            break
        time.sleep(2)
    for _ in range(6):
        o = ui.run(["root"], timeout=30)
        if "restarting" in o or "already running as root" in o:
            time.sleep(2)
            ui.run(["wait-for-device"], timeout=60)
            time.sleep(1)
        ROOTED[0] = ui.sh("id -u").strip() == "0"
        if ROOTED[0]:
            break
        time.sleep(3)
    ui.run(["uninstall", PKG], timeout=60)
    out = ui.run(["install", "-g", "--abi", "arm64-v8a", prev], timeout=300)   # the release is the arm64 phone build
    if not check("Success" in out, "the last release (%s) installs first" % os.path.basename(prev), out.strip()[-200:]):
        return False
    here = os.path.dirname(os.path.abspath(__file__))
    design = open(os.path.join(here, "fixtures", "design-312.json"), encoding="utf-8").read().strip()
    phrases = json.dumps([{"k": "الس", "v": "السلام عليكم ورحمة الله وبركاته"}, {"k": "زب", "v": "زبدة الكلام"}], ensure_ascii=False)
    ui.sh("monkey -p %s -c android.intent.category.LAUNCHER 1" % PKG)   # the app makes its folders
    time.sleep(3)
    if not set_prefs({"design": design, "phrases": phrases, "sug_count": 3}, "a 3.1.x design, shortcuts"):
        return False
    push_app_files({
        "learn.json": json.dumps({"v": 1, "seq": 5, "user": [["طرابلسية", 1, 5]], "picks": {}, "pairs": {}, "rejected": []},
                                 ensure_ascii=False),
        "clip.json": json.dumps({"v": 1, "seq": 3, "pinned": [{"id": "p1", "t": "upgrade-pin-77", "at": int(time.time() * 1000)}],
                                 "items": []}),
    })
    ui.sh("am force-stop " + PKG)
    UPG["design"] = json.loads(design)
    return True


def s_upgrade_check():
    """After «install -r» of the new APK over the last release: nothing of his is lost, the 3.1.3 changes apply on top."""
    if not UPG:
        return
    d = design_json()
    check(d is not None, "his saved design is still there after the update")
    if d:
        r1 = [k.get("o") or k.get("c") for k in d["pages"]["ar"][1]]
        check(r1 and r1[-1] == "ش", "his own edit stays (ش at the end of its row)", repr(r1))
    ks = kb.keys() if ensure_kb() else []
    sp, tat = space_key(ks), kb.by_name(ks, "المد")
    check(sp and tat and kb.row_of(ks, tat) == kb.row_of(ks, sp) and abs(tat.cx - sp.cx) <= (tat.w + sp.w) / 2.0 + 12,
          "his saved design gets «ـ» next to the space", repr(tat))
    ya = None
    for k in ks:
        if k.name == "ي":
            ya = k
    if ya:
        pop, _ = long_press_popup(ya)
        check(pop and "x" in pop, "his edit of ي's list stays (x in it)", repr(pop))
    p = prefs()
    check("زبدة الكلام" in (p.get("phrases") or ""), "his shortcuts stay («زب»)", repr(p.get("phrases")))
    clear_field()
    kb.type_text("ط")
    st = kb.wait_state(lambda s: s.sugs, 4) or kb.state()
    check(st.sugs and st.sugs[0][0] == "طرابلسية", "a word learned before the update comes from its first letter",
          repr([x[0] for x in st.sugs]))
    clear_field(verify=True)
    st = open_clip()
    c = st.clip("upgrade-pin-77") if st else None
    check(c and c.get("pinned"), "his pinned copy stays after the update", repr(st and st.clips[:3]))
    close_panel()
    # back to the defaults the rest of this part expects
    set_prefs({"design": None, "phrases": None}, "update check done")
    ui.sh("rm -f /data/data/%s/files/learn.json /data/data/%s/files/clip.json; am force-stop %s" % (PKG, PKG, PKG))
    # a stopped keyboard is not brought back by itself: select it again, as set_prefs does
    ui.sh("ime enable " + IME)
    ui.sh("ime set " + IME)
    time.sleep(0.8)
    FIELD["opened"] = False
    no_crash("update")


# ====================================================================== main
def learn_ids():
    """Part «b» alone: what part «a» leaves behind that part b's checks use, with no checks of its own:
    the key ids from the real keyboard (DEF: letters page, «أبج» of symbols page 1) and a learned prediction."""
    if not ensure_kb():
        say("could not open the real keyboard to learn the key ids")
        return
    for k in kb.keys():
        DEF.setdefault(k.name, k.id)
    kb.press("الرموز")
    if page_is("sym1"):
        k = kb.by_name(kb.keys(), "الحروف")
        if k:
            DEF["sym1:الحروف"] = k.id
        kb.press("الحروف")
        page_is("ar")
    # prefix learning, as part a's suggestions section does it: pick the 3rd prediction for «مس»
    # (the conflicts section checks that word still comes first)
    clear_field()
    s = typed_sugs("مس", 3)
    if len(s) >= 3:
        kb.tap(s[2][1], s[2][2])
        time.sleep(0.5)
        HEAVY["learned"] = s[2][0]
        say("learned «%s» for «مس» (like part a)" % s[2][0])
    clear_field()


def section(title, fn, *a, need=60):
    if left() < need:
        bad("time budget used up before «%s»" % title)
        return None
    say("\n=== %s  (%s) ===" % (title, elapsed()))
    try:
        return fn(*a)
    except Exception as e:
        bad("section «%s» raised %s: %s" % (title, type(e).__name__, e))
        traceback.print_exc()
        try:
            ui.save_dump("exception-" + title)
        except Exception:
            pass
        return None


def main():
    if len(sys.argv) < 2:
        print("usage: suite.py Midad-x.apk")
        return 2
    apk = sys.argv[1]
    APK_NAME[0] = os.path.basename(apk)
    say("Midad 3.0 device tests — %s" % apk)
    # MIDAD_PART: «a» أو «b» = نص الاختبارات بس (كل نص على محاكي لحاله في نفس الوقت)، فاضي = الكل زي قبل.
    # a = الصفحات والكتابة والاقتراحات والدوك وصفحة الجمل والترجمة؛ b = محرر الأزرار والتصميم الثقيل وكل اللي يحتاجه
    # (ومعاه السلايدرات والثيمات لأنهم يفحصوا زر اللغة وألوان ب من التصميم الثقيل).
    part = os.environ.get("MIDAD_PART", "").strip().lower()
    # «b1» و«b2»: النص الثاني مقسوم على محاكيين؛ كل واحد يبني التصميم الثقيل وبعدين نص الأقسام اللي تحتاجه (بنفس الترتيب)
    A = part in ("", "a")
    B1, B2 = part in ("", "b", "b1"), part in ("", "b", "b2")
    B = B1 or B2
    if part:
        say("part «%s» of the device tests (the other parts run on other emulators at the same time)" % part)
    if os.environ.get("MIDAD_ONLY") == "copy":   # a quick look at one fault (commit message «[only-copy]»), never a release run
        if A and section("install and enable", s_setup, apk):
            section("3.1.6 copy and cut by the keyboard go into the history", s_copy_history)
            section("3.1.9 the pill: right in English, a quarter wide, stays while typing", s_pill_319)
        say("\n%d passed, %d failed" % (NPASS[0], len(FAILS)))
        return 1 if FAILS else 0
    if A and os.environ.get("MIDAD_PREV_APK"):
        section("the last release with his data, before the update", s_upgrade_prep)
    if os.environ.get("MIDAD_ONLY") == "upgrade":   # the update from 3.1.5 alone (commit «[only-upgrade]»), never a release
        if section("the last release with his data, before the update", s_upgrade_prep) and \
                section("install and enable", s_setup, apk):
            section("update over the last release: nothing of his is lost", s_upgrade_check)
        Crashes.new()
        say("\n%d passed, %d failed" % (NPASS[0], len(FAILS)))
        if FAILS:
            say("failed: " + " | ".join(FAILS))
            say("TESTS FAILED")
            return 1
        say("ALL TESTS PASSED")
        return 0
    if os.environ.get("MIDAD_ONLY") == "words":   # the suggestion bar's slide, again and again (commit «[only-words]»), never a release
        if section("install and enable", s_setup, apk):
            for i in range(5):
                section("3.1.12 whole words in the bar, run %d" % (i + 1), s_whole_words)
        say("\n%d passed, %d failed" % (NPASS[0], len(FAILS)))
        if FAILS:
            say("failed: " + " | ".join(FAILS))
            say("TESTS FAILED")
            return 1
        say("ALL TESTS PASSED")
        return 0
    if os.environ.get("MIDAD_ONLY") == "lens":   # a quick look at the lens on the heavy design (commit «[only-lens]»), never a release
        if section("install and enable", s_setup, apk):
            learn_ids()
            if section("key editor: move, save, reset, «تجاهل», save sheet", s_editor_basics, need=200) and \
                    section("key editor: the heavy design", s_editor_heavy, need=240):
                section("clipboard", s_clipboard, need=150)
                section("themes and a key's own colour", s_themes)
                section("conflicts on the heavy design", s_conflicts, need=90)
                section("conflicts on the heavy design, again", s_conflicts, need=90)
                LENS_SLOW[0] = True
                section("conflicts on the heavy design, a slow drag", s_conflicts, need=90)
                section("conflicts on the heavy design, a slow drag again", s_conflicts, need=90)
                LENS_SLOW[0] = False
        say("\n%d passed, %d failed" % (NPASS[0], len(FAILS)))
        if FAILS:
            say("failed: " + " | ".join(FAILS))
            say("TESTS FAILED")
            return 1
        say("ALL TESTS PASSED")
        return 0
    if not section("install and enable", s_setup, apk):
        bad("cannot continue without the app")
    else:
        if A and UPG:
            section("update over the last release: nothing of his is lost", s_upgrade_check)
        if A:
            section("settings pages and the docked test keyboard", s_pages)
            if section("default layout (his screenshot) and corner symbols", s_default_layout):
                section("typing, shift, delete, enter", s_typing)
                section("space: language swipe and the lens", s_space)
                section("3.1.7 the lens in mixed right-to-left and left-to-right text", s_lens_mixed)
                section("symbols and the number pad", s_symbols)
                section("long-press lists, tashkeel, long-press delay, speeds, effects, number row", s_popups)
                section("suggestions, phrases, Libyan, spelling only offered, prefix learning", s_suggestions)
                section("3.1.12 whole words in the bar", s_whole_words)
                section("3.1.12 the calm lens", s_lens_calm)
        heavy = False
        if B and not A:
            learn_ids()
        if B:
            if section("key editor: move, save, reset, «تجاهل», save sheet", s_editor_basics, need=200):
                heavy = section("key editor: the heavy design", s_editor_heavy, need=240)
            if heavy and B1:
                section("the heavy design on the real keyboard", s_heavy_real)
                section("saved settings (profiles)", s_profiles)
        if A:
            section("live dock on a settings page + «تجاهل»", s_live_dock)
            section("3.1.1 the select all / copy / paste pills and their switch", s_edit_row)
            section("3.1.6 copy and cut by the keyboard go into the history", s_copy_history)
            section("3.1.9 the pill: right in English, a quarter wide, stays while typing", s_pill_319)
            section("3.1.1 the blue and the font", s_style)
            section("3.1.4 the theme «تمام»", s_tamam)
            section("3.1.12 the theme «آيفون 7»", s_ios7)
            section("3.1.13 the clipboard tab «الصور» and how long pictures stay", s_pics_313)
        if B1:  # with the heavy design: its language-key check needs the heavy design's «تبديل اللغة» key
            section("sliders and choices of the settings pages + «تجاهل»", s_settings_ui)
        if A:
            section("his phrases page", s_phrases)
        if B1 and heavy:
            section("copy / paste / cut / select keys and the text menu", s_text_keys)
            section("bar tools when there are no suggestions", s_bar_tools)
            section("emoji", s_emoji)
            section("3.1.6 the emoji panel's search", emoji_search_checks)
            section("3.1.8 swiping between the emoji pages", s_emoji_swipe)
            section("language switch by key only + emoji style", s_lang_key)
        if B2 and heavy:
            section("clipboard", s_clipboard, need=150)
        if B2:  # with the heavy design: it checks ب keeps the heavy design's own colours under every theme
            section("themes and a key's own colour", s_themes)
        if A:
            section("floating translate", s_translate)
            section("3.1.5 the translation strip above the keys", s_translate_strip)
            section("3.1.6 emoji and flags in the suggestions", s_emoji_sug)
            section("3.1.6 smart touch", s_smart_touch)
            section("3.1.6 the emoji button beside the words", s_emoji_button)
        if B2:
            if heavy:
                section("conflicts on the heavy design", s_conflicts, need=90)
            else:
                bad("the heavy design was not built: the command-key, clipboard, emoji and conflict sections were skipped")
        elif B1 and not heavy:
            bad("the heavy design was not built: the command-key and emoji sections were skipped")
    say("\n=== crash watch  (%s) ===" % elapsed())
    Crashes.new()
    all_logs = ui.sh("logcat -d -b crash -v threadtime", timeout=40)
    ours = [l for l in all_logs.splitlines() if ("Process: " + PKG) in l or (">>> " + PKG + " <<<") in l]
    anr = ui.sh("logcat -d -b system,main -v brief | grep -F 'ANR in %s'" % PKG, timeout=60).strip()
    check(not ours and not Crashes.log, "no FATAL EXCEPTION of %s in logcat" % PKG, "%d crash(es)" % max(len(ours), len(Crashes.log)))
    check(not anr and "ours" not in ui.ANR_SEEN, "no ANR in %s" % PKG, anr[:200])
    if "other" in ui.ANR_SEEN:
        warn("a system «isn't responding» dialog was dismissed %d time(s)" % ui.ANR_SEEN.count("other"))
    say("\n%d passed, %d failed, %d warnings, %d screenshots, %s" % (NPASS[0], len(FAILS), len(WARNS), SHOTS[0], elapsed()))
    if WARNS:
        say("warnings: " + " | ".join(WARNS))
    if FAILS:
        say("failed: " + " | ".join(FAILS))
        say("TESTS FAILED")
        return 1
    say("ALL TESTS PASSED")
    return 0


if __name__ == "__main__":
    sys.exit(main())
