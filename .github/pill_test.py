#!/usr/bin/env python3
"""3.1.20 المنسوخ في الشريط في كل خانة ينفع فيها اللصق (فيديو: رقم منسوخ لم يظهر في خانة بحث قوقل).
   pill_test.py Midad.apk OtpHost.apk          PILL_OLD=1: يصف نسخة قديمة فقط ولا يحكم عليها
كل النصوص والأرقام هنا مخترعة. النجاح = سطر «ALL TESTS PASSED»."""
import os
import re
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import kb  # noqa: E402
import ui  # noqa: E402

APK, HOSTAPK = sys.argv[1], sys.argv[2]
OLD = os.environ.get("PILL_OLD") == "1"
OUT = "dev"
os.makedirs(OUT, exist_ok=True)
IME, FA = "ly.emad.midad/.MidadIME", "ly.emad.otphost/.FieldActivity"
bad, good = [], []
sh = ui.sh


def shot(n):
    ui.shot("%s/%s.png" % (OUT, n))


def check(name, ok, why=""):
    (good if ok else bad).append(name)
    print(("PASS " if ok else "FAIL ") + name + ("" if ok else "  << " + str(why)[:500]), flush=True)
    if not ok:
        shot("fail-%02d" % len(bad))
        open("%s/fail-%02d.txt" % (OUT, len(bad)), "w").write(name + "\n" + str(why) + "\n" + kb.state().raw)
    return ok


def ime():
    o = sh("dumpsys input_method | grep -o 'mCurMethodId=[^ ]*' | head -1").strip()
    if IME not in o:
        print("   keyboard was %r, setting it again" % o, flush=True)
        for _ in range(5):
            sh("ime enable %s; ime set %s" % (IME, IME))
            time.sleep(1.5)
            if IME in sh("dumpsys input_method | grep -o 'mCurMethodId=[^ ]*' | head -1"):
                break


def info():
    """What the field says about itself, from Android's own record of the keyboard."""
    o = sh("dumpsys input_method", timeout=60)
    i = o.rfind("mInputEditorInfo")
    if i < 0:
        i = o.rfind("inputType=")
    part = o[i:i + 900]
    return " ".join(m for m in re.findall(r"(?:inputType|imeOptions|packageName|hintText|label|fieldName|privateImeOptions)=\S+", part))


def pill(st=None):
    st = st or kb.state()
    for k in ("clip_chip", "pic_chip", "code_chip"):
        v = st.get(k)
        if v:
            return k, v.rsplit(" ", 3)[0]
    return None


def pill_xy(st=None):
    v = (st or kb.state()).get("clip_chip")
    p = v.rsplit(" ", 3) if v else None
    return (int(p[1]), int(p[2])) if p else None


def copy(t):
    """Copied in another app while the keyboard is hidden, as in his video."""
    sh("am force-stop ly.emad.otphost")
    sh("am start -W -n %s --es copy '%s'" % (FA, t))
    time.sleep(1.6)


HINT = {"خانة", "بحث", "رقم", "رسالة", "كلمة المرور"}


def field(typ=1, hint="خانة", extra=""):
    sh("am force-stop ly.emad.otphost")
    kb.reset()
    sh("am start -W -n %s --ei type %d --es hint '%s' %s" % (FA, typ, hint, extra))
    kb.wait_state(lambda s: s.get("bar_box"), 8)
    time.sleep(1.0)


def look(spec, x):
    if spec.startswith("id:"):
        l = [n for n in ui.nodes(x) if n.visible and n.rid.endswith("/" + spec[3:])]
        return l[0] if l else None
    return ui.find(spec, x)


def text():
    n = ui.find("desc:f")
    if n is None:
        return None
    t = ui.edit_text(n) or ""
    return "" if t in HINT else t          # Android 14 gives an empty field's hint as its text


# ------------------------------------------------------------------ setup
for a in (APK, HOSTAPK):
    o = ui.run(["install", "-r", "-g", a], timeout=180)
    check("install " + os.path.basename(a), "Success" in o, o[-200:])
ui.run(["root"], timeout=30)
time.sleep(4)
sh("settings put global midad_test 1; settings put secure show_ime_with_hard_keyboard 1; settings put global heads_up_notifications_enabled 0")
sh("input keyevent 224; wm dismiss-keyguard; svc power stayon true")
for s in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
    sh("settings put global %s 0" % s)
ime()
print("Android", sh("getprop ro.build.version.release").strip(), "| google app:",
      sh("dumpsys package com.google.android.googlequicksearchbox | grep versionName").split()[:1],
      "| chrome:", sh("dumpsys package com.android.chrome | grep versionName").split()[:1], flush=True)

NUM = "5550 1234 5678"            # invented, written in groups as قَبَس copies one

# ------------------------------------------------------------------ real apps on the emulator
DECLINE = ["text:NO THANKS", "text:No thanks", "text:No Thanks", "text:Use without an account", "text:Not now", "text:Skip", "text:SKIP",
           "text:No, thanks", "text:Got it", "text:Stay signed out"]


def real(name, starts, tap=None):
    """A real field of an app that is on the emulator: its offers to sign in are declined, then its search box is tapped."""
    copy(NUM)
    sh("input keyevent 3")
    time.sleep(1.5)
    kb.reset()
    for s in starts:
        print("   ", name, "|", " ".join(sh(s).split())[:160], flush=True)
        time.sleep(3)
        for _ in range(5):
            x = ui.dump()
            n = next((m for m in (ui.find(d, x) for d in DECLINE) if m), None)
            if n is None and not ui.ime_shown():
                n = next((m for m in (look(t, x) for t in (tap or [])) if m), None)
            if n is None:
                break
            ui.tap_xy(*n.center)
            time.sleep(2.5)
        if ui.ime_shown():
            break
    time.sleep(1.5)
    shot("real-" + name)
    up = ui.ime_shown()
    print("REAL %s | ime %s | focus %s | field %s | pill %s" % (name, up, ui.focus(), info(), pill() if up else None), flush=True)
    return up


QSB = "com.google.android.googlequicksearchbox"
g = real("google", ["am start -W -a android.search.action.GLOBAL_SEARCH",
                    "am start -W -n %s/.SearchActivity" % QSB,
                    "am start -W -n %s/com.google.android.googlequicksearchbox.SearchActivity" % QSB,
                    "am start -W -a android.intent.action.WEB_SEARCH -p " + QSB],
         ["id:search_container_hotseat", "id:googleapp_search_box", "id:search_box", "text:Search…", "text:Search...", "text:Search", "desc:Search"])
if g and QSB in ui.focus() and not OLD:
    st = kb.wait_state(lambda s: pill(s), 5)
    check("خانة بحث قوقل الحقيقية: المنسوخ يطلع", bool(st), info())
    if st:
        tap_real = pill_xy()
        kb.tap(*tap_real)
        time.sleep(1.5)
        shot("real-google-typed")
        check("خانة بحث قوقل الحقيقية: لمسة تكتبه ثم يختفي", (kb.state().cursor == len(NUM) or NUM in ui.dump()) and pill() is None, "%r %r" % (pill(), kb.state().cursor))
sh("input keyevent 3")
real("launcher", ["input keyevent 3; sleep 1; input swipe 540 1900 540 500 300"], ["id:fallback_search_view", "id:input", "text:Search apps", "text:Search"])
real("settings", ["am start -W -a android.settings.APP_SEARCH_SETTINGS", "am start -W -a android.settings.SETTINGS"], ["id:search_action_bar", "id:open_search_view_edit_text", "text:Search settings", "text:Search Settings"])
real("chrome", ["am start -W -n com.android.chrome/com.google.android.apps.chrome.Main"], ["id:url_bar", "id:search_box_text", "id:signin_fre_dismiss_button"])
real("contacts", ["am start -W -a android.intent.action.INSERT -t vnd.android.cursor.dir/contact"], ["text:Phone", "text:Phone (Mobile)", "text:Phone (mobile)"])
sh("input keyevent 3")
if os.environ.get("PILL_REAL") == "1":      # the real apps' fields alone
    sys.exit(0)

# ------------------------------------------------------------------ fields of every kind
NOSUG = 0x80000
CASES = [  # name, type, hint, shows in 3.1.20
    ("نص عادي", 0x1, "رسالة", True),
    ("نص يطلب عدم الاقتراح (مثل البحث)", 0x1 | NOSUG, "بحث", True),
    ("بحث بنوع الترشيح", 0xb1 | NOSUG, "بحث", True),
    ("نص متعدد الأسطر بلا اقتراحات", 0x20001 | NOSUG, "ملاحظة", True),
    ("إكمال تلقائي بلا اقتراحات", 0x10001 | NOSUG, "بحث", True),
    ("بريد", 0x21, "البريد", True),
    ("رابط بلا اقتراحات", 0x11 | NOSUG, "العنوان", True),
    ("رقم", 0x2, "المبلغ", True),
    ("رقم حساب", 0x2, "رقم الحساب", True),
    ("رقم عشري", 0x3002, "المبلغ", True),
    ("هاتف", 0x3, "رقم الهاتف", True),
    ("كلمة مرور", 0x81, "كلمة المرور", False),
    ("كلمة مرور بلا اقتراحات", 0x81 | NOSUG, "", False),
    ("كلمة مرور ظاهرة", 0x91, "", False),
    ("كلمة مرور ويب", 0xe1, "", False),
    ("رقم سري", 0x12, "", False),
    ("نص يطلب كلمة المرور", 0x1, "كلمة المرور", False),
    ("نص بلا اقتراحات يطلب كلمة السر", 0x1 | NOSUG, "أدخل كلمة السر", False),
    ("رقم يطلب PIN", 0x2, "PIN", False),
    ("رقم يطلب الرقم السري", 0x2, "الرقم السري", False),
]
copy(NUM)
for name, typ, hint, want in CASES:
    field(typ, hint)
    st = kb.wait_state(lambda s: pill(s), 2.5) if (want or OLD) else (time.sleep(1.2) or kb.state())
    p = pill(st) if st else None
    if OLD:
        print("OLD %-38s 0x%-6x pill %s" % (name, typ, p), flush=True)
    else:
        check("%s: %s" % (name, "المنسوخ يطلع" if want else "لا يطلع شيء"), (p == ("clip_chip", kb.nfc(NUM))) == want and (want or p is None),
              "0x%x %r %s" % (typ, p, kb.state().get("chip_seen")))
for web, want in (("search", True), ("tel", True), ("number", True), ("password", False)):
    sh("am force-stop ly.emad.otphost")
    kb.reset()
    sh("am start -W -n %s --es web %s" % (FA, web))
    n = []
    for _ in range(5):                      # the first page takes the emulator a while
        time.sleep(1.5)
        n = [x for x in ui.nodes(ui.dump()) if x.is_edit and x.visible]
        if n:
            break
    if ui.ime_shown():
        pass                                # the page taps its own field once it is loaded
    elif n:
        ui.tap_xy(*n[0].center)
    else:                                   # the page's field isn't always listed: it is at the top of the white page
        w = next((x for x in ui.nodes(ui.dump()) if "WebView" in x.cls and x.visible), None)
        ui.tap_xy((w.x1 + w.x2) // 2 if w else 500, w.y1 + 113 if w else 508)
    kb.wait_state(lambda s: s.get("bar_box"), 6)
    time.sleep(1.5)
    p = pill()
    if OLD:
        print("OLD web %-10s %s pill %s" % (web, info(), p), flush=True)
    elif check("صفحة ويب %s: فتحت لوحة المفاتيح" % web, ui.ime_shown(), "%d edits" % len(n)):
        check("صفحة ويب %s: %s" % (web, "المنسوخ يطلع" if want else "لا يطلع شيء"), bool(p) == want, "%r %s" % (p, info()))

if not OLD:
    exec(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "pill_more.py"), encoding="utf-8").read())

cr = sh("logcat -d -b crash | grep -c 'Process: ly.emad.midad' || true").strip()
check("لا انهيار في مِداد", cr in ("", "0"), sh("logcat -d -b crash -t 60"))
print("%d passed, %d failed" % (len(good), len(bad)))
print("ALL TESTS PASSED" if not bad else "TESTS FAILED")
sys.exit(1 if bad else 0)
