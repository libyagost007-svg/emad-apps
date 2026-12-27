#!/usr/bin/env python3
"""3.1.18 «المحفوظات» على المحاكي: يحفظ رقمين وكلمة مرور مخترعة، يختار «مصرف المثال»، ويجرّب الشريط والكتابة بالتأثير.
   keys_test.py Midad.apk <lab dir>      النجاح = سطر «ALL TESTS PASSED». كل الأرقام والأسماء مخترعة."""
import os
import re
import subprocess
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import kb  # noqa: E402
import ui  # noqa: E402

APK, LAB = sys.argv[1], sys.argv[2]
OUT = "dev"
os.makedirs(OUT + "/shots", exist_ok=True)
N1, N2, P = "0910000001", "0920000002", "Ab7kiwi9Zq"
BANK, FL, CP = "ly.emad.testbank", "ly.emad.testflutter", "ly.emad.testcompose"
bad, good = [], []
sh = ui.sh


def shot(n):
    time.sleep(0.4)
    ui.shot("%s/shots/%s.png" % (OUT, n))


def check(name, ok, why=""):
    (good if ok else bad).append(name)
    print(("PASS " if ok else "FAIL ") + name + ("" if ok else "  << " + str(why)[:700]), flush=True)
    if not ok:
        shot("fail-%02d" % len(bad))
        open("%s/fail-%02d.txt" % (OUT, len(bad)), "w").write(name + "\n" + str(why) + "\n" + kb.state().raw)
    return ok


def wait(f, t=6.0):
    end = time.time() + t
    while True:
        v = f()
        if v or time.time() > end:
            return v
        time.sleep(0.2)


def got(i):
    v = ""
    for l in sh("logcat -d -v raw TestBank:I flutter:I '*:S'").splitlines():
        if l.startswith("field%d=" % i):
            v = l[7:].strip()
    return v


def trail(i):
    return [l[7:].strip() for l in sh("logcat -d -v raw TestBank:I flutter:I '*:S'").splitlines() if l.startswith("field%d=" % i)]


def chips(kind=None):
    out = []
    for v in kb.state().all("keep_chip"):
        k, _, rest = v.partition(" ")
        n, x, y = rest.rsplit(" ", 2)
        if kind in (None, k):
            out.append((n, int(x), int(y)))
    return out


def app(pkg, extra="", cls=".Login"):
    sh("am force-stop " + pkg)
    sh("input keyevent 4") if ui.ime_shown() else None
    sh("logcat -c")
    kb.reset()
    sh("am start -W -n %s/%s %s" % (pkg, cls, extra))
    time.sleep(1.2)


def bank(mode):
    app(BANK, "--es mode " + mode)


def edits():
    return [n for n in ui.nodes(ui.dump()) if n.is_edit and n.visible]


def field(i, pkg=BANK):
    if pkg == FL:                               # Flutter gives no fields to the screen reader here: known places
        w, _ = ui.screen_size()
        ui.tap_xy(w / 2, ui.dp(190 if i == 0 else 266) + (0))
    else:
        e = wait(lambda: (lambda l: l if len(l) > i else None)(edits()), 25)
        if not e:
            return check("الخانة %d" % i, False, ui.dump())
        ui.tap_xy(*e[i].center)
    wait(ui.ime_shown, 6)
    time.sleep(0.6)
    return True


def pick(name):
    c = wait(lambda: next((x for x in chips() if x[0] == name), None), 6)
    if c:
        time.sleep(0.6)             # a person's tap: the keyboard has finished sliding in, and the chip is read again
        c = next((x for x in chips() if x[0] == name), c)
        ui.tap_xy(c[1], c[2])
    return bool(c)


def pin(code="1357"):
    """The phone's own unlock sheet (on Android 17 its page can't be read, so the digits go in blind)."""
    time.sleep(2.2)
    x = ui.dump()
    n = ui.find_any(["Use PIN", "استخدام رقم التعريف الشخصي", "استخدام رقم PIN"], x)[1]
    if n:
        ui.tap_xy(*n.center)
        time.sleep(1.2)
    sh("input text " + code)
    time.sleep(0.4)
    sh("input keyevent 66")
    time.sleep(1.8)


def page():
    sh("am start -W -n ly.emad.midad/.app.MainActivity")
    time.sleep(1.5)
    return ui.tap("desc:المحفوظات", scrolls=4)


def typein(hint, text):
    n = ui.wait("desc:" + hint, 8)
    if not n:
        return False
    ui.tap_xy(*n.center)
    time.sleep(0.7)
    ui.text_input(text)
    time.sleep(0.5)
    if ui.ime_shown():
        sh("input keyevent 4")
        time.sleep(0.6)
    return True


def record(name, seconds, act):
    p = subprocess.Popen(["adb", "shell", "screenrecord --time-limit %d --bit-rate 12000000 /sdcard/%s.mp4" % (seconds, name)])
    time.sleep(3)
    act()
    time.sleep(2.2)
    sh("pkill -2 screenrecord")
    p.wait()
    time.sleep(0.8)
    ui.run(["pull", "/sdcard/%s.mp4" % name, "%s/shots/%s.mp4" % (OUT, name)])


def leaks(where, text):
    """The password must be nowhere: not in the log, not in any of مِداد's files."""
    log = "\n".join(l for l in ui.run(["exec-out", "logcat -d"], timeout=60, binary=True).decode("utf-8", "replace").splitlines()
                    if "TestBank" not in l and "flutter" not in l)
    f = sh("grep -rlF '%s' /data/data/ly.emad.midad /data/user_de/0/ly.emad.midad /sdcard/Android/data/ly.emad.midad 2>/dev/null" % text).strip()
    check(where, text not in log and not f, f or [l for l in log.splitlines() if text in l][:3])


# ------------------------------------------------------------------ setup
def setup():
    for a in (APK, LAB + "/bank.apk", LAB + "/flutter.apk", LAB + "/compose-new.apk"):
        if os.path.exists(a):
            print(a, ui.run(["install", "-r", "-g", a], timeout=180).strip()[-40:])
    sh("settings put global midad_test 1")
    sh("settings put secure show_ime_with_hard_keyboard 1")
    sh("pm disable-user --user 0 com.google.android.gms")
    sh("ime enable ly.emad.midad/.MidadIME")
    sh("ime set ly.emad.midad/.MidadIME")
    sh("locksettings set-pin 1357")
    for s in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
        sh("settings put global %s 1" % s)
    time.sleep(2)


def main():
    setup()
    # 0. his picture of 27 Dec: the dots under the last ي of the welcome line were cut. The line's own ink must end inside its box
    sh("am start -W -n ly.emad.midad/.app.MainActivity")
    n = ui.wait("text:أهلًا بك في مِداد", 12) or ui.wait("desc:أهلًا بك في مِداد", 3)
    time.sleep(1.5)
    r = ui.raw_screen()
    if n and r.ok:
        x1, y1, x2, y2 = n.rect
        ink = [y for y in range(y1 - 6, y2 + 6) if any((lambda c: c[2] > 150 and c[2] - c[0] > 70)(r.rgb(x, y)) for x in range(x1 + 1, x2 - 1))]
        check("سطر الترحيب كامل غير مقصوص", bool(ink) and min(ink) > y1 and max(ink) < y2 - 1, (n.rect, ink[:1], ink[-1:]))
        print("NOTE welcome line box", n.rect, "ink", ink[0] if ink else None, ink[-1] if ink else None)
    else:
        check("سطر الترحيب كامل غير مقصوص", False, (bool(n), r.ok))
    shot("h1-home")
    a = ui.wait("text:المحفوظات", 6)
    b = ui.wait("text:السمات", 6)
    check("«المحفوظات» أول الإعدادات فوق «السمات»", bool(a and b) and a.center[1] < b.center[1], (a and a.center, b and b.center))
    sh("input keyevent 3")
    # 1. the page, behind the phone's lock
    bank("std")
    field(0)
    check("قبل الحفظ لا يظهر شيء", not chips(), kb.state().raw)
    check("الصفحة في الإعدادات", bool(page()))
    time.sleep(1.5)
    pin()
    check("تُفتح بعد القفل", bool(ui.wait("desc:إضافة تطبيق", 10)), ui.dump())
    r = ui.raw_screen()
    w, h = ui.screen_size()
    lit = [(x, y) for x in range(20, w - 20, 37) for y in range(int(h * .08), int(h * .92), 37) if max(r.rgb(x, y)) > 24] if r.ok else []
    print("NOTE secure screen capture:", "black" if r.ok else "refused by the phone")
    check("صورة الشاشة سوداء", not lit, lit[:5])
    # للمعاينة فقط: محاكي التطوير يسمح بتصوير الشاشات المحمية، والهاتف لا
    sh("settings put secure disable_secure_windows 1")
    time.sleep(1)
    shot("p1-empty")
    # two numbers, then the app, then a password from inside the app
    ui.tap("desc:إضافة رقم")
    typein("رقم الهاتف", N1)
    ui.tap("desc:حفظ الرقم")
    ui.wait("desc:إضافة رقم", 8)
    ui.tap("desc:إضافة رقم")
    typein("رقم الهاتف", N2)
    ui.tap("desc:حفظ الرقم")
    ui.wait("desc:إضافة تطبيق", 8)
    ui.tap("desc:إضافة تطبيق")
    time.sleep(2)
    check("اختيار التطبيق", bool(ui.tap("desc:مصرف المثال", scrolls=8)), ui.dump())
    check("صفحة التطبيق", bool(ui.wait("desc:إزالة التطبيق", 8)), ui.dump())
    shot("p2-app")
    ui.tap("desc:إضافة كلمة مرور")
    typein("اسم يدل عليها، مثل حسابي", "Hesabi")
    typein("كلمة المرور", P)
    ui.tap("desc:حفظ كلمة المرور")
    check("التحذير مرة واحدة قبل أول كلمة مرور", bool(ui.wait("desc:احفظ بلا بصمة", 8)), ui.dump())
    shot("p3-warn")
    ui.tap("desc:احفظ بلا بصمة")
    check("رجع إلى صفحة التطبيق", bool(ui.wait("desc:إزالة التطبيق", 8)), ui.dump())
    x = ui.dump()
    check("كلمة المرور لا تظهر في الصفحة", P not in x and "Hesabi" in x, x)
    shot("p4-app")
    sh("input keyevent 4")
    time.sleep(1)
    shot("p5-home")
    sh("settings put secure disable_secure_windows 0")
    sh("input keyevent 3")
    time.sleep(1)

    # 2. numbers in the bar, typed with the effect
    bank("std")
    field(0)
    c = wait(lambda: chips("phone"), 8)
    check("الرقمان في الشريط والثابت أولًا", [n for n, _, _ in c or []] == [N1, N2], kb.state().raw)
    shot("a1-phone")
    record("type-phone", 15, lambda: pick(N1))
    check("الرقم كامل في الخانة", got(1) == N1, trail(1))
    t = trail(1)
    check("انكتب رقمًا رقمًا", len(t) >= 8 and all(a.startswith(b) for a, b in zip(t[1:], t)), t)
    pick(N2)
    check("رقم آخر يحل محله", wait(lambda: got(1) == N2, 4), trail(1))
    # 3. the password
    field(1)
    c = wait(lambda: chips("pass"), 8)
    check("كلمة المرور باسمها فقط", [n for n, _, _ in c or []] == ["Hesabi"] and not chips("phone"), kb.state().raw)
    shot("a2-pass")
    record("type-pass", 15, lambda: pick("Hesabi"))
    check("كلمة المرور كاملة في الخانة", got(2) == P, trail(2))
    t = trail(2)
    check("لا حرف واحد وحده يظهر في الخانة", len(t) >= 4 and all(len(a) - len(b) != 1 for a, b in zip(t, [""] + t)), t)
    check("لا يُضغط زر الدخول", "pressed" not in sh("logcat -d -v raw TestBank:I '*:S'"))
    shot("a3-done")
    sh("root") if False else ui.run(["root"])
    time.sleep(2.5)
    leaks("كلمة المرور ليست في السجل ولا في ملفات مِداد", P)

    # 4. other kinds of fields
    for mode, i, kind in (("label", 0, "phone"), ("digits", 1, "pass"), ("user", 0, "phone"), ("hints", 1, "pass"), ("web", 0, "phone"), ("web", 1, "pass"), ("no", 0, "phone"), ("secure", 1, "pass")):
        bank(mode)
        if mode == "web":
            time.sleep(2)
        field(i)
        check("يظهر في %s/%d" % (mode, i), bool(wait(lambda: chips(kind), 6)), kb.state().raw)
        if mode == "web" and i == 1:
            pick("Hesabi")
            time.sleep(1.8)
            e = edits()
            check("صفحة الويب أخذتها كاملة", len(e) > 1 and len(e[1].raw) == len(P), [n.raw for n in e] + [kb.state().raw])
    for mode in ("otp", "card", "mail", "search"):
        bank(mode)
        field(0)
        check("لا يظهر شيء في " + mode, not chips(), kb.state().raw)
    bank("nine")
    field(0)
    pick(N1)
    check("خانة 9 أرقام بلا الصفر", wait(lambda: got(1) == N1[1:], 5), trail(1))
    bank("full")
    field(0)
    pick(N1)
    check("الرقم القديم يتبدل بلمسة", wait(lambda: got(1) == N1, 5), trail(1))

    # a code from رسائلي at the same moment: it comes first and the saved numbers stay after it
    if os.path.exists("Rasaili.apk"):
        import json
        print("رسائلي", ui.run(["install", "-r", "-g", "Rasaili.apk"], timeout=120).strip()[-20:])
        for c in json.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "otp-joint.json")))["setup"]:
            sh(c)
        sh("am start -W -n $(cmd package resolve-activity --brief ly.emad.rasaili | tail -1)")
        time.sleep(3)
        bank("label")
        field(0)
        ui.run(["emu", "sms", "send", "19564", "Your verification code is 482913"], timeout=20)
        st = wait(lambda: (lambda x: x if x.all("otp_chip") or x.all("code_chip") else None)(kb.state()), 25)
        time.sleep(1)
        # the code takes the first place; what doesn't fit after it is one slide of the bar away
        st, c = kb.state(), chips("phone")
        code = (st.all("otp_chip") + st.all("code_chip") + ["- -1"])[0].split()
        check("رمز التحقق أولًا ومحفوظاته بعده", bool(c) and c[0][0] == N1 and int(code[1]) > c[0][1], st.raw)
        shot("a4-code")
        if N2 not in [n for n, _, _ in c]:
            ui.drag(c[0][1] - 40 if c else 380, c[0][2] if c else 1470, 860, c[0][2] if c else 1470)
        check("وبقية الأرقام بسحبة", bool(wait(lambda: [1 for n, _, _ in chips("phone") if n == N2], 5)), kb.state().raw)
        shot("a5-code-slid")
        pick(N2)
        check("واللمسة تكتب الرقم لا الرمز", wait(lambda: got(1) == N2, 5), trail(1))
        sh("pm uninstall ly.emad.rasaili")

    # 5. leaving the field half way: nothing goes elsewhere
    bank("std")
    field(0)
    e = edits()
    c = wait(lambda: chips("phone"), 6)
    if c and len(e) > 1:
        a, b = c[0], e[1].center
        ui.run(["shell", "input tap %d %d & sleep 0.18; input tap %d %d; wait" % (a[1], a[2], b[0], b[1])])
        time.sleep(2)
        check("ما بقي لا يُكتب في خانة أخرى", got(2) == "", (trail(1), trail(2)))
        print("NOTE half way:", got(1), "|", got(2))

    # 6. no animations: at once
    sh("settings put global animator_duration_scale 0")
    bank("std")
    field(0)
    pick(N1)
    wait(lambda: got(1) == N1, 5)
    check("بلا حركة ينكتب دفعة واحدة", trail(1) == [N1], trail(1))
    sh("settings put global animator_duration_scale 1")

    # 7. Flutter (the look of a real bank's page) and Compose, and an app he didn't pick
    app(FL, "--es route /off", ".MainActivity")
    time.sleep(2)
    field(0, FL)
    check("تطبيق لم يختره: لا شيء", not chips(), kb.state().raw)
    shot("b0-flutter")
    page()
    time.sleep(1.5)
    pin()
    ui.wait("desc:إضافة تطبيق", 10)
    for name in ("testflutter", "Compose"):
        ui.tap("desc:إضافة تطبيق")
        time.sleep(2)
        n = ui.tap("~" + name, scrolls=8)
        if n:
            ui.wait("desc:إزالة التطبيق", 8)
            ui.tap("desc:Hesabi", scrolls=2)
            time.sleep(0.6)
        else:
            print("NOTE no app", name, [m.desc for m in ui.nodes(ui.dump()) if m.desc][:30])
        sh("input keyevent 4")
        time.sleep(1)
    sh("input keyevent 3")
    for route in ("/off", "/plain", "/hints"):
        app(FL, "--es route " + route, ".MainActivity")
        time.sleep(2)
        field(0, FL)
        ok = check("Flutter%s: الأرقام" % route, bool(wait(lambda: chips("phone"), 6)), kb.state().raw)
        if route == "/off":
            shot("b1-flutter-phone")
            record("flutter-phone", 15, lambda: pick(N1))
        else:
            pick(N1)
        if ok:
            check("Flutter%s: الرقم كامل" % route, wait(lambda: got(1) == N1, 5), trail(1))
        field(1, FL)
        check("Flutter%s: كلمة المرور" % route, bool(wait(lambda: chips("pass"), 6)), kb.state().raw)
        if route == "/off":
            shot("b2-flutter-pass")
            record("flutter-pass", 15, lambda: pick("Hesabi"))
        else:
            pick("Hesabi")
        check("Flutter%s: كلمة المرور كاملة" % route, wait(lambda: got(2) == P, 5), trail(2))
        shot("b3-flutter-done" + route[1:])
    app(CP, "", "ly.emad.testcompose.Login")
    time.sleep(1)
    field(0, CP)
    print("NOTE compose", kb.state().get("keep"), chips())
    if wait(lambda: chips("phone"), 5):
        pick(N1)
        time.sleep(1.5)
        e = edits()
        check("Compose: الرقم كامل", bool(e) and N1 in e[0].raw, [n.raw for n in e])

    # 8. killed and started again; the phone's lock taken off; a look-alike app
    sh("am force-stop ly.emad.midad")
    sh("ime set ly.emad.midad/.MidadIME")
    bank("std")
    field(1)
    check("بعد إعادة تشغيل مِداد", bool(wait(lambda: chips("pass"), 8)), kb.state().raw)
    # the fingerprint choice
    page()
    time.sleep(1.5)
    pin()
    ui.tap("desc:اطلب البصمة قبل كلمة المرور", scrolls=5)
    time.sleep(0.8)
    shot("c0")
    sh("input keyevent 3")
    bank("std")
    field(1)
    pick("Hesabi")
    time.sleep(1.5)
    check("مع خيار البصمة لا تُكتب قبلها", got(2) == "", trail(2))
    pin()
    # the PIN goes in a second time only while the unlock sheet is still up and nothing was typed in the field: the window
    # read right after the sheet closes can be an old one, and the PIN would then land in the password field
    if not wait(lambda: got(2) != "" or "testbank" in (ui.focus() or ""), 6):
        print("NOTE still at", ui.focus())
        pin()
    check("وتُكتب بعدها", wait(lambda: got(2) == P, 8), (trail(2), kb.state().raw))
    sh("locksettings clear --old 1357")
    time.sleep(1.5)
    bank("std")
    field(1)
    check("بلا قفل شاشة لا تظهر كلمة المرور", not chips(), kb.state().raw)
    field(0)
    check("والأرقام تبقى", bool(wait(lambda: chips("phone"), 6)), kb.state().raw)
    ui.run(["uninstall", BANK])
    ui.run(["install", LAB + "/bank-fake.apk"], timeout=120)
    bank("std")
    field(0)
    check("تطبيق يقلّده بتوقيع آخر: لا شيء", not chips(), kb.state().raw)
    crash = [l for l in sh("logcat -d -b crash").splitlines() if "ly.emad.midad" in l]
    check("لا انهيار", not crash, crash[:5])
    print("%d passed, %d failed" % (len(good), len(bad)))
    print("ALL TESTS PASSED" if not bad else "TESTS FAILED: " + " | ".join(bad))
    return 1 if bad else 0


sys.exit(main())
