#!/usr/bin/env python3
"""3.1.21 بحث الحافظة، وأزرار المنسوخ (اتصال، واتساب، رمز الدولة، فتح، تنظيف)، ودمج المنسوخات، على مقاس شاشة هاتفه.
   clip_test.py Midad.apk OtpHost.apk Chat.apk ChatBiz.apk OUT part      part: find | acts | join
كل النصوص والأرقام والعناوين هنا مخترعة. النجاح = سطر «ALL TESTS PASSED»."""
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import kb  # noqa: E402
import ui  # noqa: E402

APK, HOSTAPK, CHAT, BIZ, OUT, PART = sys.argv[1:7]
os.makedirs(OUT, exist_ok=True)
IME, FA = "ly.emad.midad/.MidadIME", "ly.emad.otphost/.FieldActivity"
bad, good = [], []
sh = ui.sh
sys.argv = sys.argv[:1]
MULTI, LINE, NUMB, PHONE, PASS = 0x20001, 0x1, 0x2, 0x3, 0x81


def shot(n):
    ui.shot("%s/%s.png" % (OUT, n))


def check(name, ok, why=""):
    (good if ok else bad).append(name)
    print(("PASS " if ok else "FAIL ") + name + ("" if ok else "  << " + str(why)[:600]), flush=True)
    if not ok:
        shot("fail-%02d" % len(bad))
        open("%s/fail-%02d.txt" % (OUT, len(bad)), "w").write(name + "\n" + str(why) + "\n" + kb.state().raw)
    return bool(ok)


def ime():
    for _ in range(6):
        if IME in sh("dumpsys input_method | grep -o 'mCurMethodId=[^ ]*' | head -1"):
            return
        sh("ime enable %s; ime set %s" % (IME, IME))
        time.sleep(1.5)


def copy(t, extra=""):
    sh("am force-stop ly.emad.otphost")
    sh("am start -W -n %s --es copy '%s' %s" % (FA, t, extra))
    time.sleep(1.5)


def field(typ=MULTI, hint="رسالة", extra=""):
    ime()
    sh("am force-stop ly.emad.otphost")
    kb.reset()
    sh("am start -W -n %s --ei type %d --es hint '%s' %s" % (FA, typ, hint, extra))
    kb.wait_state(lambda s: s.get("bar_box"), 8)
    time.sleep(0.9)


def text():
    n = ui.find("desc:f")
    if n is None:
        return None
    t = kb.nfc(ui.edit_text(n) or "")
    return "" if t in ("رسالة", "بحث", "رقم", "كلمة المرور") else t          # Android 14 gives an empty field's hint as its text


def pill(st=None):
    v = (st or kb.state()).get("clip_chip")
    return v.rsplit(" ", 3)[0] if v else None


def chips(st=None):
    """{id: (x, y, label)} of the buttons beside the pill."""
    out = {}
    for v in (st or kb.state()).all("chip_act"):
        p = v.split(" ", 3)
        out[p[0]] = (int(p[1]), int(p[2]), p[3] if len(p) > 3 else "")
    return out


def wait_chips(sec=5):
    kb.wait_state(lambda s: chips(s), sec)
    time.sleep(0.4)
    return chips()


def chip(i):
    c = wait_chips().get(i)
    if c:
        kb.tap(c[0], c[1])
        time.sleep(0.9)
    return bool(c)


def btn(i, sec=4):
    st = kb.wait_state(lambda s: i in s.named_xy("acts_btn"), sec)
    if not st:
        return False
    time.sleep(0.3)
    kb.tap(*kb.state().named_xy("acts_btn")[i])
    time.sleep(0.9)
    return True


def bare(s):
    return "".join(c for c in (s or "") if c not in "\u2066\u2069\u200e\u200f")


def panel(tool=None):
    """The clipboard, opened from the bar."""
    if kb.state().panel != "clipboard":
        if "الحافظة" not in kb.state().named_xy("bar_tool"):          # words in the bar: a fresh field shows its tools
            field()
        t = kb.wait_state(lambda s: "الحافظة" in s.named_xy("bar_tool"), 5)
        if t:
            kb.tap(*t.named_xy("bar_tool")["الحافظة"])
    st = kb.wait_state(lambda s: s.panel == "clipboard", 5)
    time.sleep(0.6)
    st = kb.state()
    if st.get("clip_tab_on") != "clip" and "clip" in st.named_xy("clip_tab"):
        kb.tap(*st.named_xy("clip_tab")["clip"])
        time.sleep(0.7)
    return kb.state()


def menu(t):
    """⋮ of the row with this text: its buttons {name: (x, y)}."""
    st = panel()
    c = st.clip(t)
    if not c:
        return {}
    m = dict((int(k), v) for k, v in st.named_xy("clip_menu").items())
    if c["i"] not in m:
        return {}
    kb.tap(*m[c["i"]])
    kb.wait_state(lambda s: s.named_xy("clip_act"), 4)
    time.sleep(0.8)
    return kb.state().named_xy("clip_act")


def act(m, name):
    if name not in m:
        return False
    kb.tap(*m[name])
    time.sleep(0.9)
    return True


def prefs(vals):
    import suite as S
    S.ROOTED[0] = True
    S.set_prefs(vals, "clip_test")


# ------------------------------------------------------------------ setup
for a in (APK, HOSTAPK):
    o = ui.run(["install", "-r", "-g", a], timeout=180)
    check("install " + os.path.basename(a), "Success" in o, o[-200:])
ui.run(["root"], timeout=30)
time.sleep(4)
sh("settings put global midad_test 1; settings put secure show_ime_with_hard_keyboard 1; settings put global heads_up_notifications_enabled 0")
sh("input keyevent 224; wm dismiss-keyguard; svc power stayon true")
sh("wm size 1080x2340; wm density 450")          # his phone's size: the buttons have to fit there
for s in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
    sh("settings put global %s 0" % s)
time.sleep(3)
ime()
print("Android", sh("getprop ro.build.version.release").strip(), PART, flush=True)
exec(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "clip_%s.py" % PART), encoding="utf-8").read())
cr = sh("logcat -d -b crash | grep -c 'Process: ly.emad.midad' || true").strip()
check("لا انهيار في مِداد", cr in ("", "0"), sh("logcat -d -b crash -t 60"))
sh("wm size reset; wm density reset")
print("%d passed, %d failed" % (len(good), len(bad)))
print("ALL TESTS PASSED" if not bad else "TESTS FAILED")
sys.exit(1 if bad else 0)
