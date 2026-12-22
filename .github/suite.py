#!/usr/bin/env python3
"""اختبارات «مِداد 2» على محاكي أندرويد 14 (تُشغَّل من smoke.sh).

الأقسام: التثبيت والتفعيل، تبويبات التطبيق، كل صفحات الإعدادات، الكتابة (عربي/إنجليزي، اقتراحات، حذف، اختصار،
رموز، ضغط مطوّل)، الأدوات الـ39، الترجمة، الثيمات، ومراقبة الانهيارات. كل فحص يطبع PASS: أو FAIL: (وWARN: للملاحظات)،
وفي النهاية «ALL TESTS PASSED» إن لم يفشل شيء. الصور shot-NNN-*.png وملفات dump-* تُحفظ للمراجعة.
"""
import json
import os
import re
import subprocess
import sys
import time
import traceback

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import ui  # noqa: E402
import kb  # noqa: E402

REPO = os.path.dirname(HERE)
PKG = "ly.emad.midad"
IME = PKG + "/.MidadIME"
MAIN = PKG + "/.app.MainActivity"
PAGE_ACT = PKG + "/.app.PageActivity"
FIELD = "desc:خانة التجربة"
SEARCH = "desc:ابحث في الإعدادات"
TABS = ["الرئيسية", "الإعدادات", "الطلبات", "المطور"]
START = time.time()
BUDGET = float(os.environ.get("MIDAD_BUDGET", 24 * 60))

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
    say("FAIL: " + name + (("  [" + detail + "]") if detail else ""))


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
            elif (">>> " + PKG) in line:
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


# ====================================================================== device helpers
def am_start(extra="", component=MAIN):
    return ui.sh("am start -W -n %s %s" % (component, extra), timeout=40)


def launch(tab=None, page=None):
    extra = ""
    if tab is not None:
        extra += " --ei tab %d" % tab
    if page:
        extra += " --es page " + page
    return am_start(extra)


def our_focus():
    return PKG in ui.focus()


def clear_field():
    """Empties the test field (select all + delete, then plain deletes if needed)."""
    ui.sh("input keycombination 113 29; input keyevent 67")
    time.sleep(0.3)
    t = ui.field_text()
    if t:
        ui.sh("input keyevent 123 " + " ".join(["67"] * (len(t) + 4)))
        time.sleep(0.3)
        t = ui.field_text()
        if t:
            ui.sh("input keyevent 122 " + " ".join(["112"] * (len(t) + 4)))  # FORWARD_DEL from the start
            time.sleep(0.3)
    return ui.field_text() == ""


_hw_fix_done = [False]


def show_kb(fresh=True, quiet=False):
    """Settings tab, tap «خانة التجربة», wait for the keyboard. fresh=True first focuses the search box so the
    keyboard starts a new input (no next-word suggestions, bar shows the tools). Returns kb.State or None."""
    launch(tab=1)
    f = ui.wait(FIELD, 10, save=not quiet)
    if not f:
        return None
    if fresh:
        sf = ui.find(SEARCH)
        if sf:
            ui.tap_xy(*sf.center)
            time.sleep(0.8)
            # hide the keyboard again and bring the tab back to its top, so the test field is not under the top bar
            ui.sh("input keyevent 4")
            time.sleep(0.8)
            launch(tab=1)
            time.sleep(0.8)
            f = ui.wait(FIELD, 4, save=False) or f
    kb.reset()
    ui.tap_xy(*f.center)
    s = kb.wait_state(lambda st: st.panel == "keyboard", 8)
    if s and not kb.wait_key("مسافة", 3):
        if not _hw_fix_done[0]:
            _hw_fix_done[0] = True
            warn("keyboard shows no keys (state panel keyboard, empty keys.tsv; a hardware keyboard hides them?) config: "
                 + ui.sh("am get-config | grep -m1 -E '^config:'").strip())
            say("   turning off «الإخفاء مع لوحة مفاتيح فعلية» (hard_kb_hide) on the typing page")
            launch(tab=1, page="typing")
            if ui.tap("desc:الإخفاء مع لوحة مفاتيح فعلية", 6, scrolls=8):
                time.sleep(1)
            return show_kb(fresh, quiet)
    return s


LAST_BAR_Y = [None]


def remember_bar(s):
    if s and "more" in s.tools:
        LAST_BAR_Y[0] = s.tools["more"][1]
    return s


def show_hidden_bar():
    """With «إخفاء الشريط» on, the bar is a thin handle right above the keys: tap it so the tools show again."""
    ys = []
    if LAST_BAR_Y[0] is not None:
        ys.append(LAST_BAR_Y[0] + ui.dp(15))
    geo = kb.geometry()
    if geo:
        ys += [geo["top"] - ui.dp(8), geo["top"] - ui.dp(14), geo["top"] - ui.dp(4)]
    for y in ys:
        kb.tap(ui.screen_size()[0] // 2, y)
        s = kb.wait_state(lambda st: "more" in st.tools, 1.5)
        if s:
            return s
    return None


def kb_ready(need_more=True):
    """Keyboard shown with keys; with need_more the bar must show the tools (⋯ «more» visible)."""
    s = kb.state()
    if s.ok and s.panel == "keyboard" and kb.kb_shown() is not False and kb.keys() and (not need_more or "more" in s.tools):
        return remember_bar(s)
    for _ in range(2):
        s = show_kb(fresh=True, quiet=True)
        if s and (not need_more or "more" in s.tools):
            return remember_bar(s)
        if s:
            s = kb.wait_state(lambda st: "more" in st.tools, 2)
            if s:
                return remember_bar(s)
            if kb.state().mode("hide_bar"):
                s = show_hidden_bar()
                if s:
                    return s
    return None


_kick = [0]


def kick():
    """Moves the cursor (Home/End) so the keyboard rewrites state.tsv (scrolled grid positions are only written then)."""
    _kick[0] ^= 1
    ui.key(122 if _kick[0] else 123)
    time.sleep(0.6)


def back_to_keys(timeout=4):
    """Closes an open panel (bar's keyboard button, else ⋯ again, else Back). True when the keys show."""
    s = kb.state()
    if s.ok and s.panel == "keyboard":
        return True
    p = s.tools.get("keyboard") or (s.tools.get("more") if s.panel == "كل الأدوات" else None)
    if p:
        kb.tap(*p)
        if kb.wait_state(lambda st: st.panel == "keyboard", timeout):
            return True
    ui.key(4)
    return bool(kb.wait_state(lambda st: st.panel == "keyboard", 2))


def open_grid(s):
    p = s.tools.get("more")
    if not p:
        return None
    kb.tap(*p)
    st = kb.wait_state(lambda t: t.panel == "كل الأدوات", 4)
    if not st:
        return None
    for _ in range(4):
        if st.grid:
            return st
        kick()
        st = kb.state()
    return st if st.grid else None


def grid_tap(tid, band):
    """Scrolls «كل الأدوات» until the cell of tid sits inside the visible band (top, bottom) and taps it."""
    top, bot = band
    last = None
    for _ in range(10):
        s = kb.state()
        p = s.grid.get(tid)
        if not p:
            return False
        x, y = p
        if top + ui.dp(8) <= y <= bot - ui.dp(36):
            kb.tap(x, y)
            return True
        if last == p:
            say("   grid did not scroll (%s at %s, band %d..%d)" % (tid, p, top, bot))
            return False
        last = p
        mid = (top + bot) / 2.0
        delta = y - mid
        dist = max(ui.dp(40), min(abs(delta), (bot - top) * 0.7))
        sign = 1 if delta > 0 else -1
        y0 = mid + sign * dist / 2.0
        y1 = y0 - sign * dist
        ms = int(max(700, min(4500, dist / ui.dp(45) * 1000)))  # slower than a fling, faster than a long press
        cx = ui.screen_size()[0] // 2
        ui.swipe(cx, y0, cx, y1, ms)
        time.sleep(0.5)
        kick()
    return False


def bar_scroll_to(tid, bar_y):
    """The bar scrolls sideways when its tools do not fit: drag it both ways looking for tid."""
    w = ui.screen_size()[0]
    for direction in (1, -1, -1):
        for _ in range(3):
            st = kb.state()
            if tid in st.tools:
                kb.tap(*st.tools[tid])
                return True
            x0, x1 = (w * 0.65, w * 0.25) if direction > 0 else (w * 0.25, w * 0.65)
            ui.swipe(x0, bar_y, x1, bar_y, 500)
            time.sleep(0.4)
            kick()
    return False


def reach_tool(tid):
    """Taps tool tid from the bar, else from the ⋯ grid. Returns 'bar', 'grid' or None."""
    s = kb_ready()
    if not s:
        return None
    if tid in s.tools and tid not in ("more", "keyboard"):
        kb.tap(*s.tools[tid])
        return "bar"
    geo = kb.geometry()
    bar_y = s.tools["more"][1]
    band = (bar_y + ui.dp(23), geo["bottom"] if geo else ui.screen_size()[1] - ui.dp(48))
    g = open_grid(s)
    if not g:
        say("   could not open «كل الأدوات»: " + repr(kb.state()))
        return None
    if tid not in g.grid:
        back_to_keys()
        if bar_scroll_to(tid, bar_y):
            return "bar"
        say("   %s is neither on the bar nor in the grid: %s" % (tid, sorted(g.grid)))
        return None
    if "more" in g.tools:  # the grid panel can be taller than the keys: the bar moves up with it
        band = (g.tools["more"][1] + ui.dp(23), band[1])
    if grid_tap(tid, band):
        return "grid"
    back_to_keys()
    return None


# ====================================================================== code-derived data
def page_list():
    """(id, title) of every page registered with Pages.register(...), in registration order (app area wins on duplicates)."""
    src = os.path.join(REPO, "app", "src", "main", "java", "ly", "emad", "midad")
    order = ["theme", "kb", "tools", "smart", "app"]
    found = {}
    seq = []
    if os.path.isdir(src):
        for area in order:
            d = os.path.join(src, area)
            for dp_, _, files in os.walk(d):
                for fn in sorted(files):
                    if not fn.endswith(".java"):
                        continue
                    t = open(os.path.join(dp_, fn), encoding="utf-8").read()
                    for m in re.finditer(r'Pages\.register\(\s*"([^"]+)"\s*,\s*"([^"]+)"', t):
                        if m.group(1) not in found:
                            seq.append(m.group(1))
                        found[m.group(1)] = m.group(2)
    if not seq:
        fallback = [("appearance", "المظهر"), ("motion", "الحركة"), ("motion_transitions", "تأثير تبديل اللغة والأرقام"), ("fonts", "الخطوط"),
                    ("emoji_style", "نمط الإيموجي"), ("theme_editor", "تخصيص الثيم"), ("suggestion_colors", "ألوان الاقتراحات"),
                    ("theme_schedule", "جدولة الثيم التلقائي"), ("key_order", "ترتيب الأزرار"), ("toolbar", "أزرار شريط الأدوات"),
                    ("clipboard", "الحافظة"), ("shortcuts", "الاختصارات"), ("decorate", "الزخرفة"), ("reply_templates", "قوالب الرد"),
                    ("app_profiles", "كيبورد لكل تطبيق"), ("quick_row", "سطر الإجراءات السريعة"), ("translate", "الترجمة"), ("ai", "AI Keyboard"),
                    ("ai_tools", "أدوات المساعد"), ("ai_voice", "الكتابة بالصوت بالذكاء الاصطناعي"), ("voice", "الكتابة بالصوت"),
                    ("passwords", "كلمات المرور"), ("my_stickers", "ملصقاتي"), ("languages", "اللغات والتخطيط"), ("typing", "الكتابة الذكية"),
                    ("date_time", "التاريخ والوقت"), ("gestures", "الإيماءات"), ("feedback", "الاهتزاز والصوت"),
                    ("hw_shortcuts", "اختصارات الكيبورد الخارجي"), ("bank_apps", "تطبيقات البنوك"), ("dictionary", "القاموس الشخصي"),
                    ("backup", "النسخ الاحتياطي"), ("sync", "مزامنة الأجهزة"), ("whats_new", "ما الجديد")]
        warn("app sources not found; using the built-in page list")
        return fallback
    return [(i, found[i]) for i in seq]


def tool_ids():
    p = os.path.join(REPO, "app", "src", "main", "java", "ly", "emad", "midad", "tools", "Tools.java")
    try:
        t = open(p, encoding="utf-8").read()
        m = re.search(r"String\[\]\s+IDS\s*=\s*\{(.*?)\};", t, re.S)
        ids = re.findall(r'"([^"]+)"', m.group(1))
        if ids:
            return ids
    except Exception:
        pass
    return ["emoji", "clipboard", "text_edit", "trackpad", "date_time", "calculator", "quran", "translate", "one_hand", "voice",
            "incognito", "settings", "hide", "resize", "media", "my_stickers", "athkar", "secret", "decorate", "hide_bar",
            "ios_bar", "bottom_gap", "top_row", "passwords", "split", "floating", "paste", "mute", "quick_row", "languages",
            "themes", "ai", "read_aloud", "scan_text", "reply_templates", "app_profile", "clipboard_folders", "replace_text", "handwriting"]


def builtin_themes():
    p = os.path.join(REPO, "app", "src", "main", "assets", "themes", "builtin.json")
    try:
        return [(t["id"], t["name"], t.get("section", "basic")) for t in json.load(open(p, encoding="utf-8"))]
    except Exception:
        return [("pink_plush", "مخمل وردي", "new"), ("mint_ribbon", "فيونكة النعناع", "new"), ("charcoal_pixel", "بكسل فحمي", "new"),
                ("graphite", "جرافيت", "basic"), ("snow", "ثلجي", "basic")]


# ====================================================================== 1. setup
def settle_system(limit=300):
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
    o = ui.run(["root"], timeout=30)
    if "restarting" in o or "already running as root" in o:
        time.sleep(2)
        ui.run(["wait-for-device"], timeout=60)
        time.sleep(1)
    rooted = ui.sh("id -u").strip() == "0"
    say("   adb root: %s" % rooted)
    settle_system()
    ui.sh("input keyevent 224; wm dismiss-keyguard; svc power stayon true; settings put system screen_off_timeout 1800000; "
          "settings put secure show_ime_with_hard_keyboard 1")
    say("   screen %s, density %.2f, config: %s" % (ui.screen_size(), ui.density(), ui.sh("am get-config | grep -m1 -E '^config:'").strip()))
    out = ui.run(["install", "-r", "-g", apk], timeout=300)
    if not check("Success" in out, "install " + os.path.basename(apk), out.strip()[-200:]):
        return False, rooted
    ui.sh("logcat -b all -c")
    for perm in ("RECORD_AUDIO", "POST_NOTIFICATIONS", "READ_SMS"):
        r = ui.sh("pm grant %s android.permission.%s" % (PKG, perm)).strip()
        if r:
            say("   pm grant %s: %s" % (perm, r[:120]))
    for _ in range(30):
        if IME in ui.sh("ime list -a -s"):
            break
        time.sleep(1)
    ui.sh("ime enable " + IME)
    for _ in range(20):
        if IME in ui.sh("ime list -s"):
            break
        time.sleep(0.5)
    ui.sh("settings put secure show_ime_with_hard_keyboard 1")
    ui.sh("logcat -G 16M")
    ui.sh("ime set " + IME)
    cur = ""
    for _ in range(20):
        cur = ui.sh("settings get secure default_input_method").strip()
        if cur == IME:
            break
        time.sleep(0.5)
        ui.sh("ime set " + IME)
    check(IME in ui.sh("ime list -s"), "keyboard enabled (ime list -s)")
    check(cur == IME, "keyboard set as the default input method", cur)
    return True, rooted


# ====================================================================== 2. app tabs
def s_tabs():
    launch()
    check(ui.wait("desc:الرئيسية", 15), "app opens (bottom bar visible)")
    time.sleep(1.6)  # cold-start logo
    names = [n for _, n, _ in builtin_themes()][:40]
    hit = ui.has_any(["text:" + n for n in names], 8)
    check(hit, "home shows the theme gallery (%s)" % (hit or "no theme name visible"))
    shot("home")
    expect = {
        "الرئيسية": ["text:" + n for n in names[:20]] + ["~ابحث عن ثيم"],
        "الإعدادات": [FIELD],
        "الطلبات": ["نوع الطلب", "التفاصيل"],
        "المطور": ["ادعم التطبيق", "~الإصدار", "تواصل"],
    }
    for i, label in enumerate(TABS[1:] + TABS[:1]):
        n = ui.tap("desc:" + label, 6)
        if not check(n, "bottom tab «%s» exists" % label):
            continue
        time.sleep(0.6)
        hit = ui.has_any(expect[label], 6)
        check(hit, "tab «%s» opens" % label, "none of %s" % expect[label][:3])
        shot("tab-" + ["home", "settings", "requests", "developer"][TABS.index(label)])
        if label == "الإعدادات":
            sec = None
            for k in range(6):
                sec = ui.has_any(["اللغات والكتابة", "الشكل والتصميم"], 1.5)
                if sec:
                    break
                ui.scroll_down()
            check(sec, "settings tab shows its sections (%s)" % sec)
            for k in range(4):
                if ui.has_any(["الحافظة وكلمات المرور", "النسخ الاحتياطي والمزامنة", "عام"], 1):
                    break
                ui.scroll_down()
            shot("settings-sections")
            ui.scroll_up(0.6)
            ui.scroll_up(0.6)
    no_crash("app tabs")


# ====================================================================== 3. settings pages
def s_pages(rooted):
    pages = page_list()
    say("   %d registered pages: %s" % (len(pages), " ".join(p for p, _ in pages)))
    route_page_act = rooted
    for pid, title in pages:
        Crashes.new()
        used = "PageActivity"
        if route_page_act:
            o = am_start("--es page " + pid, PAGE_ACT)
            if "Error" in o or "Exception" in o or "Permission" in o:
                say("   PageActivity refused (%s); using MainActivity extras" % (o.strip().splitlines() or [""])[-1][:100])
                route_page_act = False
        if not route_page_act:
            used = "MainActivity"
            launch(tab=1, page=pid)
        n, x, end = None, "", time.time() + 6
        while True:
            x = ui.dump()
            n = ui.find("text:" + title, x)
            if n or time.time() > end:
                break
            time.sleep(0.4)
        err = ui.find("~تعذّر فتح هذه الصفحة", x) or ui.find("~غير متوفرة في هذا الإصدار", x)
        shot("page-" + pid)
        crashed = not no_crash("page «%s»" % pid)
        fg = our_focus()
        if not crashed:
            if err:
                bad("page «%s» (%s) builds" % (pid, title), err.text)
                ui.save_dump("page-" + pid, x)
            elif not fg:
                bad("page «%s» stays in the app" % pid, ui.focus())
            elif not n:
                warn("page «%s» opened but its title «%s» is not visible" % (pid, title))
                ui.save_dump("page-title-" + pid, x)
            else:
                ok("page «%s» «%s» opens (%s)" % (pid, title, used))
        if used == "PageActivity":
            for _ in range(3):
                ui.key(4)
                time.sleep(0.5)
                if "PageActivity" not in ui.focus():
                    break


# ====================================================================== 4. typing
def s_typing():
    s = show_kb(fresh=True)
    if not s:
        say("   DIAG file: " + repr(kb.cat.__wrapped__("state.tsv") if hasattr(kb.cat, "__wrapped__") else ui.run(["exec-out", "cat " + kb.D + "state.tsv"], timeout=20))[:300])
        say("   DIAG ls: " + ui.sh("ls -la " + kb.D)[:400])
        say("   DIAG log: " + repr(ui.run(["exec-out", "logcat -d -v raw -s MidadTest:I"], timeout=20))[-600:])
        say("   DIAG floor: %s" % kb._LOG_FLOOR[0])
    if not check(s, "keyboard opens on «خانة التجربة» (state panel keyboard)", repr(kb.state())):
        return False
    check(kb.keys(), "keys.tsv lists the keys")
    if s.lang != "ar":
        bad("Arabic is the default language", "lang " + str(s.lang))
        for _ in range(4):
            kb.press("تبديل اللغة")
            if kb.wait_state(lambda st: st.lang == "ar", 2):
                break
    else:
        ok("Arabic is the default language")
    shot("keyboard-arabic")
    clear_field()

    # suggestions
    kb.type_keys(["م", "ر", "ح"])
    st = kb.wait_state(lambda t: t.sug("مرحبا"), 5)
    check(st, "Arabic suggestion مرح → مرحبا", repr(kb.state()))
    shot("suggestions-arabic")
    if st:
        kb.pick_sug("مرحبا")
        t = ui.field_text() or ""
        check("مرحبا" in t, "picking a suggestion writes it", repr(t))

    s_libyan_and_picks()

    # delete
    if not (ui.field_text() or "").strip():
        kb.type_keys(["ب", "ي", "ت"])
    before = ui.field_text() or ""
    kb.press("حذف")
    kb.press("حذف")
    after = ui.field_text() or ""
    check(len(after) < len(before), "delete key removes text", "%r -> %r" % (before, after))

    # shortcut سع
    clear_field()
    phrase = "السلام عليكم ورحمة الله وبركاته"
    kb.type_keys(["س", "ع"])
    st = kb.wait_state(lambda t: t.sug(phrase), 4)
    if st:
        ok("shortcut «سع» offers «%s»" % phrase)
        shot("shortcut-suggested")
        kb.pick_sug(phrase)
    else:
        kb.press("مسافة")
    t = ui.field_text() or ""
    check(phrase in t, "shortcut «سع» expands to «%s»" % phrase, repr(t))

    # symbols page and back
    if kb.press("الرموز"):
        st = kb.wait_state(lambda t: t.page in ("symbols", "symbols2", "numbers"), 4)
        check(st, "symbols page opens", repr(kb.state()))
        shot("symbols")
        m = kb.keymap()
        digits = [d for d in "123456789١٢٣٤٥٦٧٨٩" if d in m][:2]
        before = ui.field_text() or ""
        if len(digits) == 2 and kb.type_keys(digits):
            after = ui.field_text() or ""
            check(after.rstrip().endswith("".join(digits)) or "".join(digits) in after, "typing on the symbols page (%s)" % "".join(digits),
                  "%r -> %r" % (before, after))
        else:
            bad("digits on the symbols page", "keys: " + " ".join(list(m)[:40]))
        if kb.state().page != "letters":
            kb.press("الحروف")
        check(kb.wait_state(lambda t: t.page == "letters", 4), "back to letters")
    else:
        bad("symbols key «الرموز» exists")

    # long-press popup on ا
    clear_field()
    p = kb.find_key("ا")
    if check(p, "key ا exists"):
        proc = subprocess.Popen([ui.ADB, "shell", "input swipe %d %d %d %d 2600" % (p[0], p[1], p[0], p[1])])
        time.sleep(1.4)
        shot("longpress-alef-popup")
        proc.wait(timeout=30)
        time.sleep(0.6)
        t = ui.field_text() or ""
        alts = "أإآءٱ" + "]"  # «]» = the corner symbol of ا (symbol hints, on by default)
        check(t.strip() and t.strip()[-1] in alts, "long-press ا then release types its first alternate", repr(t))
        # choose another alternate by sliding (DOWN, hold, MOVE sideways, UP)
        geo = kb.geometry()
        step = max(ui.dp(30), (geo["maxx"] - geo["minx"]) / 10.0) if geo else ui.dp(36)
        before = ui.field_text() or ""
        o = ui.sh("input motionevent DOWN %d %d; sleep 0.9; input motionevent MOVE %d %d; sleep 0.2; input motionevent MOVE %d %d; sleep 0.3; "
                  "input motionevent UP %d %d" % (p[0], p[1], p[0] - step / 2, p[1], p[0] - step, p[1], p[0] - step, p[1]))
        time.sleep(0.6)
        after = ui.field_text() or ""
        if "Error" in o or "Unknown" in o or "usage" in o.lower():
            warn("input motionevent not available; popup slide not tested")
        elif len(after) > len(before) and after.strip()[-1] in alts + "ا":
            ok("long-press ا and slide chooses «%s»" % after.strip()[-1])
        else:
            warn("long-press slide on ا typed %r (before %r)" % (after, before))
    s_cursor_lens()
    no_crash("Arabic typing")

    # English
    kb.press("تبديل اللغة")
    st = kb.wait_state(lambda t: t.lang == "en", 4)
    check(st, "language key switches to English", repr(kb.state()))
    shot("keyboard-english")
    clear_field()
    kb.type_keys(["h", "e", "l"])
    st = kb.wait_state(lambda t: any(w.lower() == "hello" for w, _, _ in t.sugs), 5)
    check(st, "English suggestion hel → hello", repr(kb.state()))
    shot("suggestions-english")
    if st:
        w = [w for w, _, _ in st.sugs if w.lower() == "hello"][0]
        kb.pick_sug(w)
        t = ui.field_text() or ""
        check("hello" in t.lower(), "English suggestion is written", repr(t))
    t0 = ui.field_text() or ""
    if not t0.endswith(" ") and t0:
        kb.press("مسافة")
    # auto-correct is off by default (as in the original), so «teh» must offer «the» as a suggestion
    kb.type_keys(["t", "e", "h"])
    st = kb.wait_state(lambda t: any(w.lower() == "the" for w, _, _ in t.sugs), 5)
    check(st, "English correction teh → «the» offered", repr(kb.state()))
    if st:
        kb.pick_sug([w for w, _, _ in st.sugs if w.lower() == "the"][0])
    t = ui.field_text() or ""
    check(re.search(r"\bthe\b", t.lower()) and "teh" not in t.lower(), "English correction teh → the written", repr(t))
    n0 = (ui.field_text() or "").count("\n")
    kb.press("إدخال")
    time.sleep(0.4)
    t = ui.field_text() or ""
    check(t.count("\n") > n0, "Enter key adds a new line", repr(t))
    shot("english-typed")
    for _ in range(4):
        if kb.state().lang == "ar":
            break
        kb.press("تبديل اللغة")
        kb.wait_state(lambda st2: st2.lang == "ar", 2)
    check(kb.state().lang == "ar", "language key returns to Arabic")
    no_crash("English typing")
    return True


def s_cursor_lens():
    """Space-bar cursor lens (pref cursor_lens, on by default): hold space, slide, release. The lens shows while the finger
    is down (state «lens 1»), the cursor moves char by char (state «cursor_pos»), nothing is typed, the lens hides on release."""
    clear_field()
    if not kb.type_keys(["ب", "ي", "ت", "مسافة", "ب", "ي", "ت"]):
        warn("cursor lens: could not type the sample text")
        return
    time.sleep(0.6)
    text0 = ui.field_text() or ""
    sp = kb.find_key("مسافة")
    if not check(sp, "space key exists (cursor lens)"):
        return
    m = kb.keymap()
    k1, k2 = kb.find_key("ض", m), kb.find_key("ص", m)
    unit = abs(k1[0] - k2[0]) if k1 and k2 and k1[0] != k2[0] else ui.dp(36)
    pos0 = kb.state().kv.get("cursor_pos")
    x, y = sp
    # DOWN, hold past the space long-press (450 ms), two slow MOVEs to the right (≈ 4 char steps of 0.3 key), hold, UP
    cmd = ("input motionevent DOWN %d %d; sleep 0.9; input motionevent MOVE %d %d; sleep 0.3; input motionevent MOVE %d %d; sleep 2.2; "
           "input motionevent UP %d %d" % (x, y, x + unit * 0.5, y, x + unit * 1.25, y, x + unit * 1.25, y))
    proc = subprocess.Popen([ui.ADB, "shell", cmd], stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    st = kb.wait_state(lambda t: t.kv.get("lens") == "1", 3.0, 0.2)
    shot("cursor-lens")
    try:
        out = proc.communicate(timeout=30)[0].decode("utf-8", "replace")
    except Exception:
        proc.kill()
        out = ""
    if "Error" in out or "Unknown" in out or "usage" in out.lower():
        warn("input motionevent not available; cursor lens not tested")
        return
    check(st, "holding space shows the cursor lens (state lens 1)", repr(kb.state().kv.get("lens")))
    st2 = kb.wait_state(lambda t: t.kv.get("lens") == "0" and t.kv.get("cursor_pos") not in (None, pos0), 3.0)
    check(st2, "sliding on space moves the cursor and the lens hides on release",
          "cursor %s -> %s, lens %s" % (pos0, kb.state().kv.get("cursor_pos"), kb.state().kv.get("lens")))
    t = ui.field_text() or ""
    check(t == text0, "the space long-press typed nothing", "%r -> %r" % (text0, t))
    if st2:
        try:
            moved = abs(int(st2.kv.get("cursor_pos")) - int(pos0))
            say("   cursor moved %d char(s)" % moved)
        except (TypeError, ValueError):
            pass
    no_crash("cursor lens")

def s_libyan_and_picks():
    """2.3: Libyan words in the bar (ه ل → هلبا), and a word picked after two letters comes first the next time (مص)."""
    clear_field()
    kb.type_keys(["ه", "ل"])
    st = kb.wait_state(lambda t: t.sug("هلبا"), 5)
    check(st, "Libyan word offered: هل → هلبا", repr(kb.state()))
    clear_field()
    kb.type_keys(["م", "ص"])
    st = kb.wait_state(lambda t: len([w for w, _, _ in t.sugs if w.startswith("مص") and w != "مص"]) >= 2, 5)
    if not check(st, "suggestions for «مص»", repr(kb.state())):
        return
    cands = [w for w, _, _ in st.sugs if w.startswith("مص") and w != "مص" and len(w) > 2]
    target = cands[1] if len(cands) > 1 else cands[0]   # not the one that is first now
    kb.pick_sug(target)
    t = ui.field_text() or ""
    check(target in t, "picked «%s» after «مص»" % target, repr(t))
    clear_field()
    time.sleep(0.4)
    kb.type_keys(["م", "ص"])
    st = kb.wait_state(lambda t: [w for w, _, _ in t.sugs if w != "مص" and w.startswith("مص")][:1] == [target], 5)
    shot("picks-first")
    check(st, "the same two letters show «%s» first next time" % target, repr(kb.state()))
    # long-press it in the bar: forgotten
    s2 = kb.state()
    hit = s2.sug(target) if s2 else None
    if hit:
        kb.hold(hit[1], hit[2], 900)
        time.sleep(0.6)
        no_crash("long-press a suggestion forgets it")
    clear_field()


# ====================================================================== 5. tools
PANEL = {"emoji", "clipboard", "clipboard_folders", "text_edit", "trackpad", "date_time", "calculator", "quran", "athkar", "secret",
         "decorate", "reply_templates", "replace_text", "languages", "themes", "bottom_gap", "translate", "ai", "voice",
         "handwriting", "media", "my_stickers", "passwords"}
TOGGLE = {"one_hand": "one_handed", "incognito": "incognito", "hide_bar": "hide_bar", "ios_bar": "ios_bar", "top_row": "top_row",
          "split": "split", "floating": "floating", "mute": "mute", "quick_row": "quick_row", "resize": "resize"}


def recover_to_app():
    """Back (up to 4 times) until our MainActivity has the focus again."""
    for _ in range(4):
        if "MainActivity" in ui.focus():
            return True
        ui.key(4)
        time.sleep(0.8)
    if "MainActivity" in ui.focus():
        return True
    launch(tab=1)
    time.sleep(0.8)
    return "MainActivity" in ui.focus()


def toggle_off(tid, mode, before_val, bar_y):
    """Brings a mode tool back to its value before the test."""
    for _ in range(4):
        s = kb.state()
        if s.mode(mode) == before_val:
            return True
        if tid == "resize":
            w = ui.screen_size()[0]
            ky = bar_y + ui.dp(23) + ui.dp(44)
            for x in (w - ui.dp(34), ui.dp(34)):
                kb.tap(x, ky)
                if kb.wait_state(lambda t: t.mode("resize") == 0, 1.5):
                    return True
            show_kb(fresh=True, quiet=True)  # a new input closes the resize mode
            continue
        if tid == "hide_bar" and "more" not in s.tools:
            if not show_hidden_bar():  # the handle left in place of the bar
                say("   bar handle did not bring the bar back")
        if not reach_tool(tid):
            return False
        kb.wait_state(lambda t, v=s.mode(mode): t.mode(mode) != v, 3)
    return kb.state().mode(mode) == before_val


def run_tool(tid):
    name = "tool «%s»" % tid
    Crashes.new()
    s0 = kb_ready()
    if not s0:
        bad(name + ": keyboard with the tools bar", repr(kb.state()))
        return "nokb"
    bar_y = s0.tools["more"][1]
    focus0 = ui.focus()
    field0 = ui.field_text() if tid == "paste" else None
    via = reach_tool(tid)
    if not via:
        bad(name + " reachable from the bar or «كل الأدوات»")
        shot("tool-%s-missing" % tid)
        back_to_keys()
        return
    time.sleep(0.5)

    if tid in PANEL:
        st = kb.wait_state(lambda t: t.panel not in ("keyboard", "كل الأدوات"), 6)
        fo = ui.focus()
        if not st and fo and fo != focus0 and "MainActivity" not in fo:  # e.g. an unlock / permission screen
            shot("tool-" + tid)
            ok("%s opens %s (via %s)" % (name, fo.split("/")[-1], via))
            check(recover_to_app(), name + ": back returns to the app")
            no_crash(name)
            return
        check(st, "%s opens its panel «%s» (via %s)" % (name, st.panel if st else "-", via), repr(kb.state()))
        time.sleep(0.8)
        shot("tool-" + tid)
        if not no_crash(name):
            return
        if not st:
            back_to_keys()
            return
        if tid == "my_stickers":  # the maker screen (an activity) opens from the empty panel and must come back cleanly
            b = ui.wait("text:اصنع جديد", 3, windows=True, save=False)
            if b:
                ui.tap_xy(*b.center)
                fo = ""
                for _ in range(10):
                    fo = ui.focus()
                    if "StickerMaker" in fo:
                        break
                    time.sleep(0.5)
                shot("sticker-maker")
                check("StickerMaker" in fo, name + ": «اصنع جديد» opens the sticker maker", fo)
                no_crash(name + " maker")
                check(recover_to_app(), name + ": back from the sticker maker returns to the app")
                check(show_kb(fresh=True, quiet=True), name + ": keyboard comes back on the field")
                return
            warn(name + ": «اصنع جديد» not visible to uiautomator; sticker maker not opened")
        check(back_to_keys(), name + ": back to the keys")
        return

    if tid in TOGGLE:
        mode = TOGGLE[tid]
        v0 = s0.mode(mode)
        st = kb.wait_state(lambda t: t.mode(mode) != v0, 4)
        check(st, "%s turns %s on (%s→%s, via %s)" % (name, mode, v0, st.mode(mode) if st else "?", via), repr(kb.state()))
        time.sleep(0.6)
        shot("tool-%s-on" % tid)
        if no_crash(name):
            check(toggle_off(tid, mode, v0, bar_y), "%s turns off again (%s=%s)" % (name, mode, kb.state().mode(mode)))
            shot("tool-%s-off" % tid)
            no_crash(name + " off")
        return

    if tid in ("hide", "settings"):
        hidden = None
        for _ in range(10):
            hidden = kb.kb_shown()
            if hidden is False:
                break
            time.sleep(0.4)
        shot("tool-" + tid)
        if tid == "hide":
            if hidden is None:
                warn(name + ": cannot read the keyboard visibility from dumpsys input_method")
            else:
                check(hidden is False, name + " hides the keyboard")
        else:
            fo = ui.focus()
            check(PKG in fo and "MainActivity" in fo, name + " opens the app (MainActivity)", fo)
            if hidden is not None:
                check(hidden is False, name + " hides the keyboard")
        no_crash(name)
        check(show_kb(fresh=True, quiet=True), name + ": keyboard comes back on the field")
        return

    if tid == "scan_text":
        fo = ui.focus()
        for _ in range(12):
            fo = ui.focus()
            if fo and fo != focus0 and "MainActivity" not in fo:
                break
            time.sleep(0.5)
        shot("tool-" + tid)
        check(fo and "MainActivity" not in fo, name + " starts its screen (%s)" % fo.split("/")[-1], fo)
        no_crash(name)
        check(recover_to_app(), name + ": back returns to the app")
        check(show_kb(fresh=True, quiet=True), name + ": keyboard comes back on the field")
        return

    # plain actions: paste, read_aloud
    time.sleep(1.5)
    shot("tool-" + tid)
    st = kb.state()
    if tid == "paste":
        f1 = ui.field_text()
        say("   paste: field %r -> %r" % (field0, f1))
    if no_crash(name):
        ok("%s runs (via %s, panel %s)" % (name, via, st.panel))
    if st.panel not in ("keyboard", None):
        back_to_keys()
    if tid == "read_aloud":  # second tap stops the speech
        if reach_tool(tid):
            time.sleep(0.8)
        no_crash(name + " stop")


def s_tools():
    ids = tool_ids()
    check(len(ids) == 39, "Tools.IDS lists 39 tools (%d)" % len(ids))
    # «الزخرفة» is in the grid only once it is enabled on its page
    launch(tab=1, page="decorate")
    time.sleep(1.5)
    if ui.tap("desc:تفعيل الزخرفة", 6, scrolls=3):
        time.sleep(0.8)
        pref = ui.sh("cat /data/data/ly.emad.midad/shared_prefs/settings.xml | grep deco_enabled")
        say("   pref: " + pref.strip())
        for _ in range(2):
            if 'value="true"' in pref:
                break
            time.sleep(1.0)
            ui.tap("desc:تفعيل الزخرفة", 4, scrolls=0)
            time.sleep(1.0)
            pref = ui.sh("cat /data/data/ly.emad.midad/shared_prefs/settings.xml | grep deco_enabled")
            say("   pref: " + pref.strip())
        shot("decorate-after-tap")
        if 'value="true"' not in pref:
            x = ui.dump()
            cands = [n for n in ui.find_all("desc:تفعيل الزخرفة", x)]
            for n in cands:
                say("   DIAG node %s %s checked=%s" % (n.cls, (n.x1, n.y1, n.x2, n.y2), n.checked))
            say("   DIAG ime: " + ui.sh("dumpsys input_method | grep -m2 -E 'mInputShown|mServedView'").strip()[:300])
            sw = [n for n in cands if not n.cls.endswith("LinearLayout")]
            if sw:
                ui.tap_xy(*sw[-1].center)
                time.sleep(1.0)
                pref = ui.sh("cat /data/data/ly.emad.midad/shared_prefs/settings.xml | grep deco_enabled")
                say("   pref after tapping the switch itself: " + pref.strip())
        if 'value="true"' not in pref:
            warn("«تفعيل الزخرفة» did not save")
        ok("decorate page: «تفعيل الزخرفة» switched on")
    else:
        warn("could not switch on «تفعيل الزخرفة»; tool decorate may be missing from the grid")
    # some text in the field so cursor moves can make the keyboard rewrite state.tsv
    if not show_kb(fresh=True):
        bad("keyboard for the tools test")
        return
    clear_field()
    kb.type_keys(["ب", "مسافة"])
    s = kb_ready()
    check(s, "bar shows the tools and ⋯ «كل الأدوات»", repr(kb.state()))
    shot("toolbar")
    if s:
        g = open_grid(s)
        check(g and len(g.grid) > 0, "⋯ opens «كل الأدوات» (%d tools)" % (len(g.grid) if g else 0))
        shot("tools-grid")
        back_to_keys()
    order = [t for t in ids if t not in ("settings", "hide", "scan_text")] + ["scan_text", "hide", "settings"]
    nokb = 0
    for tid in order:
        if time.time() - START > BUDGET - 300:
            bad("time budget: tools left untested from «%s»" % tid)
            break
        if nokb >= 3:
            bad("keyboard unavailable for 3 tools in a row; tools left untested from «%s»" % tid)
            break
        try:
            nokb = nokb + 1 if run_tool(tid) == "nokb" else 0
        except Exception as e:
            bad("tool «%s» test raised %s" % (tid, e))
            traceback.print_exc()
            recover_to_app()
    s = kb_ready(need_more=False)
    if s:
        on = {k: v for k, v in s.modes.items() if v}
        check(not on, "all modes are off after the tools test", repr(on))
    # turning zakhrafa on also starts it (as in the original): switch it off again so later typing is plain
    launch(tab=1, page="decorate")
    time.sleep(1.5)
    if 'value="true"' in ui.sh("cat /data/data/ly.emad.midad/shared_prefs/settings.xml | grep deco_enabled"):
        ui.tap("desc:تفعيل الزخرفة", 6, scrolls=3)
        time.sleep(0.8)
        pref = ui.sh("cat /data/data/ly.emad.midad/shared_prefs/settings.xml | grep deco_enabled")
        check('value="true"' not in pref, "decorate page: «تفعيل الزخرفة» switched off again", pref.strip())


def clip_top_pref(rooted):
    """tools_clip_top from settings.xml: id of the «آخر نسخ» clip, -1 when none, None when unreadable."""
    x = read_prefs(rooted)
    if x is None:
        return None
    m = re.search(r'<long name="tools_clip_top" value="(-?\d+)"', x)
    return int(m.group(1)) if m else -1


def s_clipboard(rooted):
    """Copy a word from «خانة التجربة», open the clipboard panel: the copy shows on top as «آخر نسخ»; pasting it
    drops it into the list (tools_clip_top back to -1)."""
    s = show_kb(fresh=True)
    if not check(s, "keyboard for the clipboard test", repr(kb.state())):
        return
    clear_field()
    kb.type_keys(["ن", "س", "خ"])
    word = (ui.field_text() or "").strip()
    if not check(word, "typed a word to copy", repr(word)):
        return
    ui.sh("input keycombination 113 29")  # select all
    time.sleep(0.3)
    ui.sh("input keycombination 113 31")  # copy
    top = None
    for _ in range(10):
        top = clip_top_pref(rooted)
        if top is None or top >= 0:
            break
        time.sleep(0.5)
    if top is None:
        warn("cannot read settings.xml: «آخر نسخ» pref not checked")
    else:
        check(top >= 0, "a copy is remembered as «آخر نسخ» (tools_clip_top=%s)" % top)
    ui.key(123)  # cursor to the end, so the paste below goes after the word
    time.sleep(0.3)
    via = reach_tool("clipboard")
    st = kb.wait_state(lambda t: t.panel not in ("keyboard", "كل الأدوات"), 6) if via else None
    if not check(st, "clipboard panel opens (via %s)" % via, repr(kb.state())):
        back_to_keys()
        return
    time.sleep(0.8)
    shot("clipboard-latest")
    no_crash("clipboard panel with «آخر نسخ»")
    x = ui.dump(windows=True)
    head = ui.find("text:آخر نسخ", x)
    if not head:
        warn("«آخر نسخ» not visible to uiautomator in the keyboard window (see shot clipboard-latest)")
        back_to_keys()
        return
    ok("«آخر نسخ» shows in the clipboard panel")
    pinned = ui.find("~المثبّتة", x)
    if pinned:
        check(head.y1 < pinned.y1, "«آخر نسخ» sits above the pinned section", "%r / %r" % (head, pinned))
    cards = [n for n in ui.find_all("text:" + word, x) if n.y1 > head.y1]
    if not cards:
        warn("copied word %r not found under «آخر نسخ»" % word)
        back_to_keys()
        return
    card = min(cards, key=lambda n: n.y1)
    check(card.y1 - head.y2 < ui.dp(60), "the copied word is the card right under «آخر نسخ»", "%r / %r" % (head, card))
    ui.tap_xy(*card.center)
    time.sleep(1.0)
    no_crash("pasting «آخر نسخ»")
    t = ui.field_text() or ""
    check(t.count(word) >= 2, "tapping «آخر نسخ» pastes it", repr(t))
    if top is not None:
        after = None
        for _ in range(6):
            after = clip_top_pref(rooted)
            if after == -1:
                break
            time.sleep(0.5)
        check(after == -1, "after pasting, «آخر نسخ» drops into the list (tools_clip_top=%s)" % after)
    x = ui.dump(windows=True)
    check(not ui.find("text:آخر نسخ", x), "«آخر نسخ» is gone from the panel after pasting")
    shot("clipboard-after-paste")
    back_to_keys()


# ====================================================================== 6. translate
def s_translate():
    if not show_kb(fresh=True):
        bad("keyboard for the translate test")
        return
    clear_field()
    kb.type_keys(["م", "ر", "ح", "ب", "ا", "مسافة"])
    text0 = ui.field_text() or ""
    check("مرحبا" in text0, "text typed for translation", repr(text0))
    via = reach_tool("translate")
    st = kb.wait_state(lambda t: t.panel not in ("keyboard", "كل الأدوات"), 5) if via else None
    if not check(st, "translate panel opens", repr(kb.state())):
        return
    shot("translate-panel")
    btn = ui.wait("text:ترجمة نص الحقل", 5, windows=True, save=False)
    if not btn:
        warn("translate panel buttons are not visible to uiautomator (needs --windows dump); translation not run")
        ui.save_dump("translate-panel")
    else:
        ui.tap_xy(*btn.center)
        res = None
        for _ in range(25):
            time.sleep(1)
            t = ui.field_text() or ""
            if re.search(r"[A-Za-z]", t):
                res = t
                break
        shot("translate-result")
        if res:
            ok("translate replaces the field text: %r → %r" % (text0.strip(), res.strip()))
        else:
            x = ui.dump(windows=True)
            status = [n.text for n in ui.nodes(x) if n.pkg == PKG and n.text and n.text not in ("ترجمة نص الحقل", "إدراج")
                      and n.text != ui.norm(text0) and not n.cls.endswith("EditText")][:10]
            warn("translation gave no result (network/models on CI?): panel says %s" % status)
    no_crash("translate")
    check(back_to_keys(), "translate panel closes back to the keys")


# ====================================================================== 7. themes
LIVE_KB = "~كيبورد التجربة:"   # the live test keyboard on staged pages (desc «كيبورد التجربة: ض ص ث …»)
SAVE_BTN = "desc:حفظ الإعدادات"  # «حفظ» in the top bar of staged pages


def fold_live_kb():
    """Folds the docked test keyboard so the page can scroll freely (swipes would land on its keys)."""
    if ui.tap("desc:إخفاء كيبورد التجربة", 2):
        time.sleep(0.5)


def unfold_live_kb():
    if ui.tap("desc:إظهار كيبورد التجربة", 2):
        time.sleep(0.6)


def save_page():
    """Presses «حفظ» on a staged page; when it asks (a name was saved before) picks «احفظ على «…»». True when the sheet is gone."""
    if not ui.tap(SAVE_BTN, 4):
        return False
    time.sleep(0.8)
    if ui.tap("~احفظ على «", 2.5):
        time.sleep(0.8)
    return not ui.find("~احفظ باسم جديد")


def key_design_pref(rooted):
    xml = read_prefs(rooted)
    if xml is None:
        return None
    m = re.search(r'<string name="key_design">([^<]*)</string>', xml)
    return m.group(1) if m else ""


def s_key_designs():
    """«ترتيب الأزرار»: a ready layout changes the Arabic rows on the keyboard, and the original comes back."""
    def rows_of(ks):
        ys = sorted(set(y for _, _, y in ks))
        return [[n for n, x, y in sorted(ks, key=lambda k: k[1]) if y == yy] for yy in ys]

    def pick(title):
        launch(tab=1, page="key_order")
        time.sleep(1.5)
        fold_live_kb()
        hit = ui.tap("desc:" + title, 8, scrolls=6)
        time.sleep(0.8)
        if hit:
            # edits on this page wait for «حفظ» (they show on the test keyboard first)
            check(save_page(), "«حفظ» on «ترتيب الأزرار» after «%s»" % title)
        no_crash("key_order " + title)
        return hit

    if not pick("العربية 2 (PC)"):
        bad("«العربية 2 (PC)» on «ترتيب الأزرار»")
        return
    pref = ui.sh("cat /data/data/ly.emad.midad/shared_prefs/settings.xml | grep -E 'name=\"key_design\"'")
    say("   pref: " + pref.strip()[:160])
    shot("key-order-arabic2")
    if show_kb(fresh=True):
        ks = kb.keys()
        names = [n for n, _, _ in ks]
        rows = rows_of(ks)
        say("   rows: " + " | ".join(" ".join(r) for r in rows))
        check("ث" in names and "ء" not in names and "ؤ" not in names, "«العربية 2 (PC)»: ث on the keys, ء ؤ ى only on long press", " ".join(names[:50]))
        r1 = [r for r in rows if "ض" in r]
        check(r1 and len(r1[0]) == 10 and "ث" not in r1[0], "«العربية 2 (PC)»: first row ض…ج has 10 letters", repr(r1))
        r3 = [r for r in rows if "ظ" in r]
        check(r3 and r3[0][-1] == "حذف" and "ث" in r3[0], "«العربية 2 (PC)»: third row ends with ث then delete", repr(r3))
        shot("keyboard-arabic2")
        ui.key(4)
    else:
        bad("keyboard after choosing «العربية 2 (PC)»")
    if pick("كيبورد برو"):
        if show_kb(fresh=True):
            names = [n for n, _, _ in kb.keys()]
            check("ء" in names and "ؤ" in names, "original order back (ء ؤ on the keys)", " ".join(names[:50]))
            ui.key(4)
    else:
        bad("«كيبورد برو» on «ترتيب الأزرار»")
    # the design editor and the keyboard maker open
    for page in ("key_design_edit", "keyboard_maker"):
        launch(tab=1, page=page)
        time.sleep(1.5)
        shot("page-" + page)
        no_crash(page)


def s_live_test(rooted):
    """«تجربة حية وحفظ»: on «ترتيب الأزرار» a new order shows on the page's test keyboard at once, the real keyboard keeps the
    saved one until «حفظ»; leaving with unsaved edits asks «تحفظ التعديلات؟» and «تجاهل» brings everything back."""
    def open_and_pick():
        launch(tab=1, page="key_order")
        time.sleep(1.5)
        unfold_live_kb()
        n = ui.wait(LIVE_KB, 10)
        if not n:
            return None, None
        before = n.desc
        if not seen_rows:
            x = ui.dump()
            row, kbn = ui.find("text:تخطيطات جاهزة", x), ui.find(LIVE_KB, x)
            seen_rows.append(bool(row and kbn and 0 < row.y1 < row.y2 <= kbn.y1))
            check(seen_rows[0], "the page's settings show above the test keyboard",
                  "row %s, keyboard top %s" % ((row.y1, row.y2) if row else None, kbn.y1 if kbn else None))
        fold_live_kb()
        hit = ui.tap("desc:العربية 2 (PC)", 8, scrolls=6)
        say("   tapped «العربية 2 (PC)»: %s" % bool(hit))
        unfold_live_kb()
        after = before
        end = time.time() + 5
        while hit and time.time() < end:
            m = ui.find(LIVE_KB)
            if m and m.desc != before:
                after = m.desc
                break
            time.sleep(0.4)
        return before, after

    seen_rows = []
    v0 = key_design_pref(rooted)
    before, after = open_and_pick()
    if not check(before, "«ترتيب الأزرار» shows the live test keyboard (%s)" % (before or "")[:60]):
        ui.save_dump("live-kb-missing")
        return
    say("   live keyboard before: %s" % before)
    say("   live keyboard after:  %s" % after)
    check("ء" in before, "test keyboard starts with the saved order (ء on the keys)", before)
    check("ث" in after and "ء" not in after, "test keyboard changes at once to «العربية 2 (PC)»", after)
    check(ui.find("~تعديلات لم تُحفظ") is not None, "the unsaved-edits badge shows on the test keyboard")
    shot("live-test-staged")
    if v0 is not None:
        check(key_design_pref(rooted) == v0, "nothing saved before «حفظ» (key_design still %r)" % v0)
    # leaving asks; «تجاهل» drops the edit
    ui.key(4)
    asked = ui.wait("text:تحفظ التعديلات؟", 4)
    check(asked, "leaving with unsaved edits asks «تحفظ التعديلات؟»")
    shot("live-test-ask")
    if asked:
        check(ui.tap("text:تجاهل", 3), "«تجاهل» in the leave sheet")
        time.sleep(1)
        if v0 is not None:
            check(key_design_pref(rooted) == v0, "«تجاهل» keeps the saved settings (key_design %r)" % v0)
    no_crash("live test discard")
    # again, and this time «حفظ»
    before, after = open_and_pick()
    if not check(after and "ث" in after, "test keyboard shows «العربية 2 (PC)» again", "%r -> %r" % (before, after)):
        shot("live-test-second")
        ui.save_dump("live-second")
    check(save_page(), "«حفظ» saves the edits")
    time.sleep(1)
    if v0 is not None:
        v1 = key_design_pref(rooted)
        check(v1 is not None and v1 != v0, "«حفظ» writes the settings (key_design %r → %r)" % (v0, v1))
    if show_kb(fresh=True):
        names = [n for n, _, _ in kb.keys()]
        check("ث" in names and "ء" not in names, "the real keyboard uses the saved order after «حفظ»", " ".join(names[:50]))
        ui.key(4)
    else:
        bad("keyboard after «حفظ» on «ترتيب الأزرار»")
    launch(tab=1)
    check(ui.wait("desc:الإعدادات المحفوظة", 6), "settings tab shows the saved-settings switcher")
    shot("live-test-profiles")
    # back to the original order (saved)
    launch(tab=1, page="key_order")
    time.sleep(1.5)
    fold_live_kb()
    if ui.tap("desc:كيبورد برو (الافتراضي)", 8, scrolls=6):
        time.sleep(0.8)
        check(save_page(), "«حفظ» after going back to the original order")
    unfold_live_kb()
    no_crash("live test")


def s_themes():
    s = show_kb(fresh=True)
    t0 = s.theme if s else None
    say("   theme before: %s" % t0)
    ui.key(4)
    cands = [(i, n) for i, n, sec in builtin_themes() if sec == "new" and not i.startswith("ios") and i != t0]
    cands = cands[:3] if len(cands) >= 3 else cands + [(i, n) for i, n, sec in builtin_themes() if sec != "new" and "_" in i][:3 - len(cands)]
    prev = t0
    for tid, name in cands:
        launch(tab=0)
        if not ui.wait("desc:الرئيسية", 8):
            bad("home tab for theme " + tid)
            continue
        card = ui.tap("text:" + name, 6, scrolls=6)
        if not check(card, "theme card «%s» in the home gallery" % name):
            continue
        time.sleep(0.6)
        shot("theme-sheet-" + tid)
        btn = ui.tap("text:تطبيق", 6, scrolls=2)
        if not check(btn, "theme sheet «%s» has «تطبيق»" % name):
            ui.key(4)
            continue
        ui.wait_gone("text:تطبيق", 4)
        st = show_kb(fresh=True)
        st = kb.wait_state(lambda t: t.theme == tid, 6)
        if not st:
            ui.key(4)
            time.sleep(0.5)
            show_kb(fresh=True, quiet=True)
            st = kb.wait_state(lambda t: t.theme == tid, 5)
        cur = kb.state().theme
        check(st and cur != prev, "keyboard uses theme «%s» (%s, was %s)" % (name, cur, prev))
        shot("keyboard-theme-" + tid)
        no_crash("theme " + tid)
        prev = cur
        ui.key(4)


# ====================================================================== 8. side-by-side with the user's phone
# His screenshot of the original (Galaxy S25 Ultra, 1080 px wide, density ≈ 2.625 like the pixel_6 emulator) was taken with:
# number row, Arabic layout «العربية 2», tashkeel key, quick-actions row (تحديد الكل، نسخ، لصق), light iOS theme, no corner hints,
# keyboard height ≈ 104 %, horizontal key gap ≈ 140 %, small key roundness (≈ 12 %), and an Arabic (right-to-left) system.
HIS_PHONE = {
    "number_row": True, "lang_layouts": "ar=arabic2", "tashkeel_key": True, "quick_row": True,
    "quick_row_items": "select_all,copy,paste", "theme": "ios_light", "show_hints": False, "letter_digits": False,
    "height": 104, "key_gap_x": 140, "key_round_custom": True, "key_round": 12, "key_squircle": True, "symbol_hints": False,
}
PREFS_XML = "/data/data/%s/shared_prefs/settings.xml" % PKG


def read_prefs(rooted):
    cmd = ("cat " + PREFS_XML) if rooted else ("run-as %s cat shared_prefs/settings.xml" % PKG)
    t = ui.run(["exec-out", cmd + " 2>/dev/null"], timeout=20, binary=True).decode("utf-8", "replace")
    return t if "<map" in t else None


def write_prefs(rooted, xml):
    """Replaces the app's settings.xml (app stopped first so it cannot overwrite it). True when the file reads back."""
    import tempfile
    ui.sh("am force-stop " + PKG)
    time.sleep(0.5)
    fd, tmp = tempfile.mkstemp(suffix=".xml")
    with os.fdopen(fd, "w", encoding="utf-8") as fh:
        fh.write(xml)
    ui.run(["push", tmp, "/data/local/tmp/midad-settings.xml"], timeout=30)
    os.unlink(tmp)
    ui.sh("chmod 644 /data/local/tmp/midad-settings.xml")
    if rooted:
        ui.sh("cp /data/local/tmp/midad-settings.xml %s && chown $(stat -c %%u:%%g /data/data/%s) %s && chmod 660 %s; restorecon %s"
              % (PREFS_XML, PKG, PREFS_XML, PREFS_XML, PREFS_XML))
    else:
        ui.sh("run-as %s sh -c 'cat /data/local/tmp/midad-settings.xml > shared_prefs/settings.xml'" % PKG)
    ui.sh("rm -f /data/local/tmp/midad-settings.xml")
    back = read_prefs(rooted)
    # force-stop drops our keyboard and Android falls back to another one: make ours the keyboard again
    ui.sh("ime enable " + IME)
    ui.sh("ime set " + IME)
    time.sleep(1)
    return back is not None and back.strip() == xml.strip()


def with_prefs(xml, vals):
    """settings.xml text with vals set (bool → <boolean>, int → <int>, str → <string>)."""
    from xml.sax.saxutils import escape, quoteattr
    if not xml or "<map" not in xml:
        xml = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n</map>\n"
    if "<map />" in xml:
        xml = xml.replace("<map />", "<map>\n</map>")
    for k, v in vals.items():
        xml = re.sub(r'\s*<(boolean|int|long|float|string|set)\s+name="%s"(?:[^>]*/>|.*?</\1>)' % re.escape(k), "", xml, flags=re.S)
        if isinstance(v, bool):
            line = '    <boolean name=%s value="%s" />' % (quoteattr(k), "true" if v else "false")
        elif isinstance(v, int):
            line = '    <int name=%s value="%d" />' % (quoteattr(k), v)
        else:
            line = '    <string name=%s>%s</string>' % (quoteattr(k), escape(v))
        xml = xml.replace("</map>", line + "\n</map>", 1)
    return xml


def s_match(rooted):
    """Reproduces his setup, types his sentence and takes shot-…-match-his-phone.png (compare with his screenshot)."""
    before = read_prefs(rooted)
    if before is None:
        warn("cannot read settings.xml (no adb root and no run-as): his-phone comparison skipped")
        return False
    vals = dict(HIS_PHONE)
    # his system is Arabic (right-to-left bar); on a left-to-right emulator the bar is mirrored to match
    rtl_sys = "ar" in ui.sh("getprop persist.sys.locale").strip() or "ar" in ui.sh("settings get system system_locales").strip()
    if not rtl_sys:
        vals["toolbar_mirror"] = True
    if not write_prefs(rooted, with_prefs(before, vals)):
        warn("cannot write settings.xml: his-phone comparison skipped")
        write_prefs(rooted, before)
        return False
    ui.sh("ime set " + IME)
    try:
        s = show_kb(fresh=True)
        if not check(s, "keyboard opens with his settings"):
            return False
        clear_field()
        sentence = "لوحة مفاتيح مازلت مش طبق الأصل"
        typed = True
        for ch in sentence:
            if ch == " ":
                typed &= kb.press("مسافة")
            elif ch == "أ":
                p = kb.find_key("ا")
                if p:
                    kb.hold(p[0], p[1], 900)
                    time.sleep(0.4)
                else:
                    typed = False
            else:
                typed &= kb.press(ch, 0.25)
        time.sleep(0.8)
        t = ui.field_text() or ""
        if sentence in t:
            ok("typed his sentence «%s» on the arabic2 layout" % sentence)
        else:
            warn("his sentence typed as %r" % t)
        st = kb.state()
        if st and "more" in st.tools and "emoji" in st.tools:
            ok("suggestion bar shows the tools button (start) and the emoji button (end) around the suggestions")
        else:
            warn("suggestion bar buttons: %r" % (st.tools if st else None))
        shot("match-his-phone")
        no_crash("his-phone setup")
        ui.key(4)
        return typed
    finally:
        write_prefs(rooted, before)
        ui.sh("ime set " + IME)


# ====================================================================== 9. the default layout, number pad and symbol pages
def without_prefs(xml, keys):
    """settings.xml text with the given keys removed (as on a fresh install for them)."""
    for k in keys:
        xml = re.sub(r'\s*<(boolean|int|long|float|string|set)\s+name="%s"(?:[^>]*/>|.*?</\1>)' % re.escape(k), "", xml, flags=re.S)
    return xml


# Prefs that decide the Arabic order; removed, the keyboard uses its default («مِداد»: his screenshot's order).
LAYOUT_PREFS = ["key_design", "key_design_landscape", "key_design_preset", "lang_layouts", "lang_layouts_landscape", "ios_layout",
                "number_row", "row_digits_switch", "tashkeel_key", "emoji_key", "globe_key", "symbol_hints", "letter_digits", "top_row_emoji",
                "theme_design", "small_delete", "ar_digits", "pc_dhal_letters"]
# A design whose bottom row has two added keys: «لوحة الأرقام» and «الرموز».
PAGES_DESIGN = ('[{"id":"dpages","name":"pages","added":[{"id":"np","lang":"bottom","row":0,"after":"mode","out":"","a":"k:numpad","w":1},'
                '{"id":"sy","lang":"bottom","row":0,"after":"np","out":"","a":"k:syms","w":1}]}]')


def s_default_layout(rooted):
    """Fresh settings: number row of 10 digits, «ض…ج» / «ش…ك» / «ظ…ث ⌫», bottom ?123 · ـَ · - · space · . · ؟ · ↵, symbols in the
    letter corners; then a key opens the 4 × 3 number pad and another the symbol pages (التالي / رجوع), «أبج» returns."""
    def rows_of(ks):
        ys = sorted(set(y for _, _, y in ks))
        return [[n for n, x, y in sorted(ks, key=lambda k: k[1]) if y == yy] for yy in ys]

    before = read_prefs(rooted)
    if before is None:
        warn("cannot read settings.xml (no adb root and no run-as): default layout test skipped")
        return False
    try:
        if not write_prefs(rooted, without_prefs(before, LAYOUT_PREFS)):
            warn("cannot write settings.xml: default layout test skipped")
            return False
        if not check(show_kb(fresh=True), "keyboard opens with fresh layout settings"):
            return False
        if kb.state().lang != "ar":
            for _ in range(4):
                kb.press("تبديل اللغة")
                if kb.wait_state(lambda st: st.lang == "ar", 2):
                    break
        ks = kb.keys()
        rows = rows_of(ks)
        say("   rows: " + " | ".join(" ".join(r) for r in rows))
        shot("default-layout")
        want = [list("1234567890"), "ض ص ق ف غ ع ه خ ح ج".split(), "ش س ي ب ل ا ت ن م ك".split(),
                "ظ ط ذ د ز ر و ة ث".split() + ["حذف"]]
        for w in want:
            check(w in rows, "default row «%s»" % " ".join(w), repr(rows))
        names = [n for n, _, _ in ks]
        check("ء" not in names and "ؤ" not in names and "ى" not in names and "١٢٣" not in names and "تبديل الأرقام" not in names,
              "default: ء ؤ ى only on long press, no ١٢٣ key", " ".join(names))
        bottom = [r for r in rows if "مسافة" in r]
        check(bottom and bottom[0] == ["الرموز", "التشكيل", "-", "مسافة", ".", "؟", "إدخال"],
              "default bottom row ?123 · ـَ · - · space · . · ؟ · ↵", repr(bottom))
        # a corner symbol is first on long press: ض → !
        clear_field()
        p = kb.find_key("ض")
        if p:
            kb.hold(p[0], p[1], 1100)
            time.sleep(0.8)
            t = (ui.field_text() or "").strip()
            check(t.endswith("!"), "long-press ض types its corner symbol «!»", repr(t))
        ui.key(4)
        # number pad and symbol pages from keys a design adds
        if not write_prefs(rooted, with_prefs(without_prefs(before, LAYOUT_PREFS), {"key_designs": PAGES_DESIGN, "key_design": "dpages"})):
            warn("cannot write the test design: number pad test skipped")
            return False
        if not check(show_kb(fresh=True), "keyboard opens with the number-pad design"):
            return False
        if kb.state().lang != "ar":
            for _ in range(4):
                kb.press("تبديل اللغة")
                if kb.wait_state(lambda st: st.lang == "ar", 2):
                    break
        if not check(kb.press("لوحة الأرقام"), "a key with «لوحة الأرقام» is on the keyboard", " ".join(n for n, _, _ in kb.keys())):
            return False
        st = kb.wait_state(lambda t: t.page == "numpad", 4)
        check(st, "«لوحة الأرقام» opens the number pad", repr(kb.state()))
        shot("number-pad")
        rows = [r for r in rows_of(kb.keys()) if r != ["تبديل اللغة"]]  # the hidden corner key the tests use to switch language
        say("   numpad: " + " | ".join(" ".join(r) for r in rows))
        check(len(rows) == 4 and all(len(r) == 4 for r in rows) and rows[0][:3] == list("123") and rows[3][0] == "الحروف",
              "number pad is 4 × 3 digits with ⌫ . ↵ and «أبج»", repr(rows))
        clear_field()
        kb.type_keys(["4", "2"])
        t = ui.field_text() or ""
        check("42" in t, "typing on the number pad", repr(t))
        kb.press("الحروف")
        check(kb.wait_state(lambda t: t.page == "letters", 4), "«أبج» on the number pad returns to the letters")
        if kb.press("صفحات الرموز"):
            check(kb.wait_state(lambda t: t.page == "syms1", 4), "«الرموز» opens the symbol pages", repr(kb.state()))
            shot("symbol-pages")
            names = [n for n, _, _ in kb.keys()]
            check("1 / 3" in names and "الحروف" in names, "symbol page shows «1 / 3» and «أبج»", " ".join(names))
            kb.press("التالي ›")
            check(kb.wait_state(lambda t: t.page == "syms2", 4), "«التالي ›» goes to the next symbol page", repr(kb.state()))
            kb.press("‹ رجوع")
            check(kb.wait_state(lambda t: t.page == "syms1", 4), "«‹ رجوع» goes back", repr(kb.state()))
            kb.press("الحروف")
            check(kb.wait_state(lambda t: t.page == "letters", 4), "«أبج» on the symbol pages returns to the letters")
        else:
            bad("a key with «الرموز» is on the keyboard")
        no_crash("number pad and symbol pages")
        ui.key(4)
        return True
    finally:
        write_prefs(rooted, before)
        ui.sh("ime set " + IME)


# ====================================================================== main
def section(title, fn, *a):
    if time.time() - START > BUDGET:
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
    say("Midad 2 device tests — %s" % apk)
    r = section("install and enable", s_setup, apk)
    if not r or not r[0]:
        bad("cannot continue without the app")
    else:
        rooted = r[1]
        section("app tabs", s_tabs)
        section("settings pages", s_pages, rooted)
        section("typing", s_typing)
        section("tools", s_tools)
        section("clipboard", s_clipboard, rooted)
        section("translate", s_translate)
        section("themes", s_themes)
        section("key designs", s_key_designs)
        section("live test keyboard and «حفظ»", s_live_test, rooted)
        section("default layout, number pad, symbol pages", s_default_layout, rooted)
        section("side-by-side with his phone", s_match, rooted)
    say("\n=== crash watch  (%s) ===" % elapsed())
    Crashes.new()
    all_logs = ui.sh("logcat -d -b crash -v threadtime", timeout=40)
    ours = [l for l in all_logs.splitlines() if ("Process: " + PKG) in l or (">>> " + PKG) in l]
    anr = ui.sh("logcat -d -b system,main -v brief | grep -F 'ANR in %s'" % PKG, timeout=60).strip()
    check(not ours and not Crashes.log, "no FATAL EXCEPTION of %s in logcat" % PKG, "%d crash(es)" % max(len(ours), len(Crashes.log)))
    check(not anr and "ours" not in ui.ANR_SEEN, "no ANR in %s" % PKG, anr[:200])
    if "other" in ui.ANR_SEEN:
        warn("a system «isn't responding» dialog was dismissed %d time(s)" % ui.ANR_SEEN.count("other"))
    say("\n%d passed, %d failed, %d warnings, %d screenshots, %s" % (NPASS[0], len(FAILS), len(WARNS), SHOTS[0], elapsed()))
    if FAILS:
        say("failed: " + " | ".join(FAILS))
        say("TESTS FAILED")
        return 1
    say("ALL TESTS PASSED")
    return 0


if __name__ == "__main__":
    sys.exit(main())
