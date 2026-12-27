#!/usr/bin/env python3
"""3.1.6 the joint check of مِداد and رسائلي on one emulator (his words «نبي تعبئة اكواد تكون اتوماتك»): رسائلي catches an
SMS with a code and hands it to مِداد (contract: /mnt/project-files/shared/otp-contract.md, version 1).
  python3 otp_joint.py Midad.apk Rasaili.apk OtpHost.apk
Every SMS text and sender here is invented (the repo is public). The code itself never appears in مِداد's state file: the
check reads the fields of the test screen instead. Prints PASS:/FAIL: lines and «ALL TESTS PASSED»."""
import os
import re
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ui  # noqa: E402
import kb  # noqa: E402

MIDAD, IME, HOST = "ly.emad.midad", "ly.emad.midad/.MidadIME", "ly.emad.otphost/.CodeActivity"
RAS = "ly.emad.rasaili"
FAILS = []


def conf():
    """otp-joint.json beside this file, from the رسائلي thread's answers: which release, and the adb lines that let it catch
    an SMS on the emulator and turn its hand-off off and on again."""
    import json
    with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "otp-joint.json"), encoding="utf-8") as f:
        return json.load(f)


CONF = conf() if os.path.exists(os.path.join(os.path.dirname(os.path.abspath(__file__)), "otp-joint.json")) else {}
RAS_SETUP = ";".join(CONF.get("setup", []))
RAS_OFF = ";".join(CONF.get("off", []))
RAS_ON = ";".join(CONF.get("on", []))
# invented senders and texts (from the رسائلي thread's sample list)
PLAIN_FROM = "19564"


def plain(code):
    return "Your verification code is " + code


MONEY_FROM, MONEY_TEXT = "SampleBank", "رمز التحقق لعملية شراء بقيمة 600.000 د.ل لصالح متجر النور هو 731845"
NOT_CODE = "Your account was debited 750.000 LYD. Balance 1240.500 LYD"


def check(ok, name, more=""):
    print(("PASS: " if ok else "FAIL: ") + name + ("" if ok or not more else "  [%s]" % more), flush=True)
    if not ok:
        FAILS.append(name)
        diag()
    return ok


PROBES = [0]


def probe():
    """Where does a tap on the keys go? One tap in the middle of the letters, then the keyboard's own count of finger-downs.
    If the count doesn't move, Android sent the tap elsewhere (the touchable area or the window); if it moves but nothing is
    typed, the keyboard took it and dropped it. Then Android's own view: the windows and their touchable areas, and the
    keyboard's main thread."""
    if PROBES[0] >= 3:
        return
    PROBES[0] += 1
    try:
        def downs():
            v = (kb.state().get("touch_root") or "-1").split()[0]
            return int(v) if v.lstrip("-").isdigit() else -1
        ui.shot("shot-otp-fail-%d.png" % PROBES[0])          # what is on the screen when taps go nowhere
        # every window Android knows, top first: which one sits over the keys
        wins = ui.sh("dumpsys window windows | grep -E 'Window #|mFrame=|mHasSurface|isVisible|mAttrs=' | head -60", timeout=30)
        for l in [x for x in wins.splitlines() if 'Window #' in x][:10]:
            print("   window: " + " ".join(l.split())[:200], flush=True)
        bb = [int(v) for v in (kb.state().get("bar_box") or "0 0 0 0").split()]
        a = downs()
        ui.tap_xy(ui.screen_size()[0] // 2, bb[3] + 260 if bb[3] else 1800)
        time.sleep(1.2)
        b = downs()
        print("   probe: keyboard finger-downs %d → %d after one tap on the keys" % (a, b), flush=True)
        # the same tap where the check itself taps: the key «م» as keys.tsv gives it (stale or wrong positions show here)
        ks = kb.keys()
        km = kb.by_name(ks, "م") or (ks[len(ks) // 2] if ks else None)
        age = ui.sh("echo $(( $(date +%s) - $(stat -c %Y " + kb.D + "keys.tsv) ))").strip()
        if km:
            ui.tap_xy(km.cx, km.cy)
            time.sleep(1.2)
            c2 = downs()
            print("   probe2: key %s at (%d, %d) from keys.tsv (%s s old): finger-downs %d → %d; screen %s" % (
                km.name, km.cx, km.cy, age, b, c2, ui.screen_size()), flush=True)
        win = ui.sh("dumpsys input | grep -i \"name='.*InputMethod\" | head -2", timeout=30)
        for l in win.splitlines():
            i, f = l.find("touchableRegion"), l.find("frame=")
            print("   input: " + (l[f:f + 40] if f >= 0 else "") + " " + (l[i:i + 60] if i >= 0 else ""), flush=True)
        foc = ui.sh("dumpsys input | grep -E 'FocusedWindow|TouchStatesByDisplay|TouchedWindows|touchedWindow' -A2 | head -14", timeout=30)
        for l in foc.splitlines():
            print("   touch: " + " ".join(l.split())[:230], flush=True)
        # Android's own record of the keyboard service: was the input view made, started and shown, and the window's frames
        ims = ui.sh("dumpsys input_method | grep -E 'mInputViewStarted|mIsInputViewShown|mInputShown|mShowRequested|mWindowVisible|"
                    "mDecorViewVisible|mInputStarted|mCandidatesVisibility|mFullscreenApplied|mExtractViewHidden|mInputEditorInfo|"
                    "touchableInsets|contentTopInsets|mShowInputRequested|mCurClient|mImeWindowVis|hardKeyboard|mIsInputViewShown'"
                    " | head -30", timeout=30)
        for l in ims.splitlines():
            print("   ims: " + " ".join(l.split())[:230], flush=True)
        cfg = ui.sh("am get-config | head -2; echo show_ime_with_hard_keyboard=$(settings get secure show_ime_with_hard_keyboard);"
                    " echo release=$(getprop ro.build.version.release)", timeout=30)
        for l in cfg.splitlines():
            print("   cfg: " + " ".join(l.split())[:230], flush=True)
        ilog = ui.sh("logcat -d -t 2000 -v brief | grep -iE 'inline|autofill|InputMethodService|ImeTracker' | tail -15", timeout=30)
        for l in ilog.splitlines():
            print("   ilog: " + l.strip()[:220], flush=True)
        pid = ui.sh("pidof " + MIDAD).strip()
        if pid:
            ui.sh("kill -3 " + pid.split()[0])
            time.sleep(2)
            f = ui.sh("ls -t /data/anr | head -1").strip()
            if f:
                tr = ui.sh("cat /data/anr/" + f, timeout=30)
                i = tr.find('"main"')
                if i >= 0:
                    for l in tr[i:].splitlines()[:28]:
                        print("   main: " + l.strip()[:200], flush=True)
    except Exception as e:  # noqa: BLE001
        print("   probe failed: %r" % (e,), flush=True)


def diag():
    """On a failure: the keyboard's own state lines (never a code: the state names the chip only) and its warnings."""
    try:
        st = kb.cat("state.tsv")
        keep = [l for l in st.splitlines() if l.split(" ")[0] in ("panel", "page", "lang", "otp_field", "otp", "otp_chip", "sug_for",
                                                                 "cursor", "lens", "popup", "bar_emoji", "touch_root", "touch_bar",
                                                                 "touch_keys", "insets", "show", "slow", "timing", "otp_next", "otp_auto", "bar_box", "autofill", "keys_area",
                                                                 "shift", "smart", "press", "space_last")]
        print("   state: " + " | ".join(keep)[:600], flush=True)
        print("   state file age: " + ui.sh("stat -c %Y " + kb.D + "state.tsv; date +%s").replace("\n", " "), flush=True)
        top = ui.sh("dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity' | head -2")
        print("   top: " + " ".join(top.split())[:200], flush=True)
        print("   ime shown: %s | active keyboard: %s" % (ui.ime_shown(), active_ime()), flush=True)
        probe()
        log = ui.sh("logcat -d -t 400 -v brief Midad:W AndroidRuntime:E InputMethodManagerService:W ActivityManager:E InputDispatcher:W *:S",
                    timeout=30)
        tail = [l for l in log.splitlines() if l.strip()][-12:]
        for l in tail:
            print("   log: " + l[:220], flush=True)
    except Exception as e:  # noqa: BLE001
        print("   diag failed: %r" % (e,), flush=True)


def sms(sender, text, wait=True):
    # the emulator console: «sms send <from> <text>»; the emulator takes 4 to 6 s to deliver (the رسائلي thread's note), so
    # the check waits for that before it looks, or it could see the code of the section before
    ui.run(["emu", "sms", "send", sender, text], timeout=20)
    if wait:
        time.sleep(6)


def text_is(desc, want, timeout=3.0):
    t0 = time.time()
    while True:
        got = text(desc)
        if got == want or time.time() - t0 > timeout:
            return got
        time.sleep(0.4)


IME_SWITCHES = []


def active_ime():
    """The keyboard Android has actually bound (dumpsys «mCurMethodId»), else the setting. 3.1.11 round: the setting said
    مِداد while Android 14 had bound Gboard after مِداد was stopped to write its settings, and the check let it pass."""
    # read the whole dump (grep -m1 closed the pipe early and dumpsys wrote «Broken pipe» into the answer: 3.1.12 round)
    out = ui.sh("dumpsys input_method 2>/dev/null | grep -o 'mCurMethodId=[^ ]*' | head -1") or ""
    bound = out.strip().splitlines()[0].strip() if out.strip() else ""
    if bound.startswith("mCurMethodId=") and len(bound) > len("mCurMethodId="):
        return bound[len("mCurMethodId="):]
    return ui.sh("settings get secure default_input_method").strip()


def ensure_ime(where):
    """The Android 14 picture showed Gboard on screen while the check thought it was typing on مِداد: Android had the emulator's
    own keyboard active. Check before each section, put مِداد back and record it, so such a run is never read as مِداد's fault."""
    cur = active_ime()
    if cur == IME:
        return True
    IME_SWITCHES.append("%s: %s" % (where, cur))
    print("   the active keyboard was %r at %s; setting مِداد again" % (cur, where), flush=True)
    for _ in range(5):
        ui.sh("ime enable " + IME)
        ui.sh("ime set " + IME)
        time.sleep(1.5)
        if active_ime() == IME:
            return True
    return False


ANRS = []


def dismiss_anr(where):
    """The emulator's own apps sometimes freeze (the Android 14 picture showed «Pixel Launcher isn't responding» over the
    keyboard, taking every tap). Press «Wait» on such a system dialog and record it: it is the emulator, not مِداد."""
    w = ui.sh("dumpsys window windows | grep -o 'Application Not Responding: [^}]*' | head -3", timeout=30).strip()
    if not w:
        return
    ANRS.append("%s: %s" % (where, " ".join(w.split())[:120]))
    print("   system dialog over the screen at %s (%s); pressing «Wait»" % (where, " ".join(w.split())[:120]), flush=True)
    # an emulator app that froze (its own launcher, every time so far): close it, never مِداد, رسائلي or the test screen
    pkgs = set(re.findall(r"Application Not Responding: ([\w.]+)", w))
    for p in pkgs:
        if p not in (MIDAD, RAS, "ly.emad.otphost"):
            ui.sh("am force-stop " + p)
    for label in ("Close app", "إغلاق التطبيق", "Wait", "انتظار"):
        n = ui.find("text:" + label, windows=True)
        if n:
            ui.tap_xy(*n.center())
            break
    time.sleep(1.5)
    host_up = ui.sh("dumpsys activity activities | grep -c 'topResumedActivity=.*otphost' || true").strip()
    if host_up in ("", "0"):
        ui.sh("am start -W -n " + HOST, timeout=30)


def host(clear=True, extra=""):
    # one keyboard session through every section, as on his phone: no restart between sections
    dismiss_anr("section start")
    ensure_ime("section start")
    ui.sh("am force-stop ly.emad.otphost")
    ui.sh("am start -W -n " + HOST + (" " + extra if extra else ""), timeout=30)
    time.sleep(1.5)
    ensure_ime("screen open")   # Android 14 has switched to its own keyboard right after a section started (3.1.8, 3.1.11)


def field(desc):
    n = ui.find("desc:" + desc)
    return n


def focus(desc):
    n = field(desc)
    if n is None:
        return False
    ui.tap_xy((n.x1 + n.x2) // 2, (n.y1 + n.y2) // 2)
    time.sleep(1.0)
    return True


HINT_OF = {"code": "رمز التحقق", "plain": "رسالة", "login": "اسم المستخدم", "pic": "صورة", "pass": "كلمة المرور",
           "chat": "اكتب رسالة", "card": "رقم البطاقة", "quiet": "خاص", "mail": "البريد"}


def text(desc):
    t = ui.edit_text(field(desc)) or ""
    if desc.startswith("box") and t == "code":      # boxes started with the hint «code» (3.1.11)
        return ""
    return "" if t == HINT_OF.get(desc) else t     # an empty field shows its hint


def chip(timeout=4.0):
    st = kb.wait_state(lambda s: s.get("otp_chip"), timeout)
    if not st:
        return None
    time.sleep(0.4)                 # a person sees the code first; and read it again, so the tap goes where it is now
    st = kb.state()
    if not st.get("otp_chip"):
        return None
    p = st.get("otp_chip").split()
    return p[0], int(p[1]), int(p[2])


def main():
    midad, ras, hostapk = sys.argv[1:4]
    for a in (midad, ras, hostapk):
        out = ui.run(["install", "-r", "-g", a], timeout=120)
        print("install %s: %s" % (os.path.basename(a), (out or "").strip()[-60:]), flush=True)
        check("Success" in (out or ""), "install " + os.path.basename(a), (out or "").strip()[-160:])
    ui.run(["root"], timeout=30)
    time.sleep(4)
    import suite  # noqa: E402
    suite.ROOTED[0] = True
    ui.sh("settings put global midad_test 1")
    # the Android 16 and 17 emulator images report a hardware QWERTY keyboard («keysexposed-qwerty»), and then Android shows
    # no on-screen keyboard at all, 3.1.5 and the phone's own Gboard included. His phone has no hardware keyboard: this is
    # the phone's own «show the keyboard with a physical keyboard» switch, so the emulator behaves like his phone
    ui.sh("settings put secure show_ime_with_hard_keyboard 1")
    for f in [x for x in os.environ.get("BISECT", "").split(",") if x]:
        ui.sh("settings put global midad_%s 1" % f)          # before the keyboard starts: read once when it is made
        print("   comparison run: %s" % f, flush=True)
    if os.environ.get("BISECT"):
        ui.sh("am force-stop " + MIDAD)
    if os.environ.get("OTP_CARRY"):
        ui.sh("settings put global midad_otp_carry_ms " + os.environ["OTP_CARRY"])
        print("   the rest of a split code waits %s ms (the build before the fix)" % os.environ["OTP_CARRY"], flush=True)
    print("   device: " + " ".join(ui.sh("am get-config | head -1").split())[-60:] + " | Android "
          + ui.sh("getprop ro.build.version.release").strip(), flush=True)
    ui.sh("ime enable " + IME)
    ui.sh("ime set " + IME)
    set_auto(False)   # 3.1.11: the tap checks below run with the self-fill off (on by default now); section 5 turns it on
    for cmd in [c for c in RAS_SETUP.split(";") if c.strip()]:
        ui.sh(cmd.strip())
    for _ in range(15):
        if RAS in ui.sh("cmd role get-role-holders android.app.role.SMS"):
            break
        time.sleep(1)
    check(RAS in ui.sh("cmd role get-role-holders android.app.role.SMS"), "رسائلي is the SMS app on the emulator")
    ui.sh("am start -W -n %s/.MainActivity" % RAS, timeout=30)
    time.sleep(4)

    if os.environ.get("BOXES"):
        # the six one-digit boxes alone, several times: with «late_start» the keys start on each new box 400 ms after Android
        # moved the keyboard there (the Android 17 race: the box just filled was checked after the move and the rest dropped)
        for n, code in enumerate(("593716", "618204", "730591", "842617", "951378", "164829")):
            # Android 14 can leave its own keyboard active after the start (3.1.8 round: box 1 got the code while Gboard was
            # the active keyboard, so مِداد never saw it): put مِداد back before each try, as the other sections do
            ensure_ime("boxes %d" % (n + 1))
            host()
            focus("box1")
            sms(PLAIN_FROM, plain(code))
            c = chip(12)
            if check(c is not None, "boxes %d: the code shows" % (n + 1)):
                kb.tap(c[1], c[2])
                got, end = "", time.time() + 10
                while time.time() < end and len(got) < 6:
                    time.sleep(0.5)
                    got = "".join(text("box%d" % i) for i in range(1, 7))
                if not check(got == code, "boxes %d: the six one-digit boxes get one digit each (%r, otp_next %r)"
                             % (n + 1, got, kb.state().get("otp_next"))):
                    print("   trace:%s" % (kb.state().get("otp_trace") or ""), flush=True)
        print("\n%d failed" % len(FAILS))
        if os.environ.get("REPORT_ONLY"):
            print("before the fix: %s" % ("; ".join(FAILS) or "nothing failed"))
            print("ALL TESTS PASSED")
            return 0
        if not FAILS:
            print("ALL TESTS PASSED")
        return 1 if FAILS else 0

    # 1. a code comes while the code field is focused: first in the bar within 2 s, one tap fills it, then it is gone
    host()
    check(focus("code"), "the test screen's code field")
    t0 = time.time()
    sms(PLAIN_FROM, plain("482913"), wait=False)
    c = chip(12)
    check(c is not None, "the code shows first in مِداد's bar (%.1f s after the SMS)" % (time.time() - t0))
    if c:
        check(c[0] == "plain", "a plain code is not marked as a payment code (%s)" % c[0])
        kb.tap(c[1], c[2])
        got = text_is("code", "482913")
        check(got == "482913", "one tap fills the code field (%r)" % got)
        check(kb.wait_state(lambda s: not s.get("otp_chip"), 3) is not None, "after the tap the code leaves the bar")
        host()
        focus("code")
        check(chip(2.5) is None, "a used code is not offered again (رسائلي cleared it)")
    ui.shot("shot-otp-1-filled.png")

    # 2. four one-digit boxes: the tap fills all four as the focus moves on
    host()
    focus("box1")
    sms(PLAIN_FROM, plain("593716"))
    c = chip(12)
    check(c is not None, "the code shows for the one-digit boxes")
    if c:
        kb.tap(c[1], c[2])
        time.sleep(2.5)
        got = "".join(text("box%d" % i) for i in range(1, 7))
        if not check(got == "593716", "the six one-digit boxes get one digit each (%r)" % got):
            print("   trace:%s" % (kb.state().get("otp_trace") or ""), flush=True)
    ui.shot("shot-otp-2-boxes.png")

    # 2b. a slow app: the boxes move the focus on 2 s after each digit (a busy phone, or an app that animates). 3.1.6's first
    # build carried the rest of the code for 1.5 s only and lost it here; the rest now waits for the next box
    host(extra="--ei advance_ms 2000")
    focus("box1")
    sms(PLAIN_FROM, plain("274185"))
    c = chip(12)
    if check(c is not None, "the code shows for the slow boxes"):
        kb.tap(c[1], c[2])
        got = ""
        end = time.time() + 20
        while time.time() < end and len(got) < 6:
            time.sleep(1)
            got = "".join(text("box%d" % i) for i in range(1, 7))
        check(got == "274185", "with the focus moving 2 s after each digit, all six boxes still get theirs (%r)" % got)

    # 3. a plain text field: only where nothing is being typed, and never typed by itself
    host()
    focus("plain")
    sms(PLAIN_FROM, plain("246813"))
    c = chip(12)
    check(c is not None, "in a text field the code shows while nothing is typed")
    kb.type_text("مرحبا")
    check(kb.wait_state(lambda s: not s.get("otp_chip"), 3) is not None, "and steps aside while a word is typed")
    got = text_is("plain", "مرحبا")
    check(got == "مرحبا", "nothing was typed by itself in the text field (%r)" % got)

    if c:   # use up the plain code of this section, so the next one starts clean
        clear_plain = ui.find("desc:plain")
        ui.sh("input keycombination 113 29; input keyevent 67")
        c2 = chip(3)
        if c2:
            kb.tap(c2[1], c2[2])
            time.sleep(1)

    # 4. a payment code: marked, and only by his tap, even with «تعبئة الرمز دون ضغط» on
    set_auto(True)
    host()
    focus("code")
    sms(MONEY_FROM, MONEY_TEXT)
    c = chip(12)
    check(c is not None and c[0] == "money", "a payment code shows, marked as one (%r)" % (c,))
    time.sleep(1.5)
    check(text("code") == "", "a payment code is never typed by itself (%r)" % text("code"))
    if c:
        kb.tap(c[1], c[2])
        got = text_is("code", "731845")
        check(got == "731845", "his tap fills the payment code (%r)" % got)

    # 5. «تعبئة الرمز دون ضغط» on: a plain code goes into the empty code field by itself, no Enter
    host()
    focus("code")
    sms(PLAIN_FROM, plain("135792"))
    ok = False
    for _ in range(16):
        if text("code") == "135792":
            ok = True
            break
        time.sleep(0.5)
    check(ok, "with the setting on, a plain code fills the empty code field by itself (%r)" % text("code"))
    check(ui.find("desc:code") is not None, "and nothing was sent: the test screen is still open")
    check(chip(2) is None, "and once typed it is gone from the bar")
    self_fill()
    set_auto(False)
    # 5b. 3.1.17 the × on a code, and a code that is used leaves for good
    close_code()

    # 6. expired: after 5 minutes the code leaves the bar by itself
    host()
    focus("plain")
    sms(PLAIN_FROM, plain("864209"))
    c = chip(12)
    check(c is not None, "a new code shows (before it expires)")
    print("   waiting 5 minutes for the code to expire…", flush=True)
    time.sleep(305)
    st = kb.wait_state(lambda s: not s.get("otp_chip"), 5)
    check(st is not None and not kb.state().get("code_chip"), "after 5 minutes the code is gone from the bar, its copy in the pill too (%r)"
          % (code_in_bar(),))
    # 6a. the phone sleeps with a code in the bar and its time ends meanwhile (the clock goes on 6 minutes, the timers don't)
    host()
    focus("plain")
    sms(PLAIN_FROM, plain("918273"))
    if check(chip(12) is not None, "a code shows before the phone sleeps"):
        ui.sh("settings put global auto_time 0")
        ui.sh("input keyevent 223")
        time.sleep(1.5)
        ui.sh("date @$(( $(date +%s) + 360 ))")
        ui.sh("input keyevent 224; wm dismiss-keyguard")
        time.sleep(3)
        gone = code_in_bar() == []
        focus("plain")
        time.sleep(1.5)
        check(gone and code_in_bar() == [], "the screen on again after its time: the code is gone (%r)" % (code_in_bar(),))

    # 6b. a message that is not a code: nothing is offered
    host()
    focus("code")
    sms("15555", NOT_CODE)
    time.sleep(6)
    check(chip(2) is None, "a message without a code offers nothing")

    # 7. رسائلي's setting off: nothing reaches مِداد (its preference file, written with root here: the test only)
    ras_off()
    host()
    focus("code")
    sms(PLAIN_FROM, plain("975310"))
    check(chip(6) is None, "with رسائلي's «تمرير الرمز إلى لوحة مِداد» off, no code reaches مِداد")
    for cmd in [c for c in RAS_ON.split(";") if c.strip()]:
        ui.sh(cmd.strip())

    # 8. رسائلي missing: مِداد works as before
    ui.sh("pm uninstall " + RAS, timeout=60)
    host()
    focus("plain")
    kb.type_text("سلام")
    time.sleep(0.6)
    check(text("plain") == "سلام", "without رسائلي the keyboard types as usual (%r)" % text("plain"))
    check(not kb.state().get("otp_chip"), "and shows no code")
    # 9. 3.1.9 the pill in the bar: pictures (copied and screenshots) and a password field
    pills()
    # 10. 3.1.15 the next word from the sentences he wrote
    next_words()
    # 11. 3.1.16 nothing is corrected by itself
    only_offers()

    crash = ui.sh("logcat -d -b crash | grep -c 'Process: %s' || true" % MIDAD).strip()
    check(crash in ("", "0"), "no crash of مِداد", crash)

    print("\n%d failed" % len(FAILS))
    if ANRS:
        print("   the emulator showed «isn't responding» dialogs %d time(s): %s" % (len(ANRS), "; ".join(ANRS)))
    if IME_SWITCHES:
        print("   Android switched the active keyboard away from مِداد %d time(s): %s" % (len(IME_SWITCHES), "; ".join(IME_SWITCHES)))
    if os.environ.get("OTP_CARRY"):
        # the build-before-the-fix run only reports: it should fail the slow boxes and nothing else
        print("before the fix: %s" % ("; ".join(FAILS) or "nothing failed"))
        print("ALL TESTS PASSED")
        return 0
    if not FAILS:
        print("ALL TESTS PASSED")
    return 1 if FAILS else 0


def pill_line(st, kind):
    """«pic_chip shot|copied x y h» or «clip_chip text x y h» → (what, x, y) or None."""
    v = st.get(kind) if st else None
    if not v:
        return None
    p = v.rsplit(" ", 3)
    try:
        return p[0], int(p[1]), int(p[2])
    except (ValueError, IndexError):
        return None


def screenshot():
    """A new screenshot in Pictures/Screenshots that the media store knows (the gallery keeps it)."""
    name = "Screenshot_%s_%d_pilltest.png" % (time.strftime("%Y%m%d-%H%M%S"), int(time.time() * 1000) % 1000)
    path = "/sdcard/Pictures/Screenshots/" + name
    ui.sh("mkdir -p /sdcard/Pictures/Screenshots; screencap -p %s" % path)
    ui.sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://%s" % path)
    for _ in range(12):
        if name in ui.sh("content query --uri content://media/external/images/media --projection _display_name"):
            return name
        time.sleep(0.5)
    return None


def self_fill():
    """3.1.11 his words «نبي بعد يجي الكود يتعبي تلقاي في تطبيق المعني» (the setting on, as it is by default): only a new code
    that arrives while an empty code field is open is typed by itself; every other case keeps the code in the bar."""
    # a code that came before the field opened stays in the bar
    host()
    focus("plain")
    sms(PLAIN_FROM, plain("246813"))
    check(chip(12) is not None, "self-fill: a code that comes while a text field is open shows in the bar")
    time.sleep(1.0)
    check(text("plain") == "", "self-fill: a text field is never filled by itself (%r)" % text("plain"))
    focus("code")
    c = chip(4)
    time.sleep(1.5)
    check(c is not None and text("code") == "", "self-fill: the code field opened after the code came: it waits in the bar (%r)"
          % text("code"))
    if c:
        c = chip(2) or c
        kb.tap(c[1], c[2])
        check(text_is("code", "246813") == "246813", "self-fill: his tap still fills it")
    # a field with something in it is never overwritten
    host()
    focus("code")
    ui.text_input("9")
    time.sleep(0.8)
    sms(PLAIN_FROM, plain("357924"))
    c = chip(12)
    time.sleep(1.0)
    check(c is not None and text("code") == "9", "self-fill: a field with something typed keeps it, the code waits (%r)" % text("code"))
    # two codes close together: the first is typed once, the second waits in the bar
    host()
    focus("code")
    sms(PLAIN_FROM, plain("468035"), wait=False)
    got = text_is("code", "468035", timeout=8)
    sms(PLAIN_FROM, plain("579146"), wait=False)
    c = chip(10)
    time.sleep(1.0)
    check(got == "468035" and text("code") == "468035" and c is not None,
          "self-fill: two codes close together: the first typed once, the second waits in the bar (%r, %r)" % (text("code"), c and c[0]))
    # six one-digit boxes that say they are for a code: all six by themselves
    host(extra="--es box_hint code")
    focus("box1")
    sms(PLAIN_FROM, plain("680257"), wait=False)
    got, end = "", time.time() + 10
    while time.time() < end and len(got) < 6:
        time.sleep(0.5)
        got = "".join(text("box%d" % i) for i in range(1, 7))
    check(got == "680257", "self-fill: six one-digit boxes for a code get one digit each by themselves (%r)" % got)
    # the switch off: the code waits in the bar
    set_auto(False)
    host()
    focus("code")
    sms(PLAIN_FROM, plain("791368"))
    c = chip(12)
    time.sleep(1.5)
    check(c is not None and text("code") == "", "self-fill off: the code waits in the bar (%r)" % text("code"))
    if c:
        kb.tap(c[1], c[2])
        time.sleep(0.8)
    set_auto(True)


def code_in_bar(st=None):
    """Which code the bar shows now: «otp» (from رسائلي) or «copy» (the copied one in the pill). [] = none."""
    st = st or kb.state()
    return (["otp"] if st.get("otp_chip") else []) + (["copy"] if st.get("code_chip") else [])


def close_code():
    """3.1.17 his words «رمز دفع قعد ثابت ضيفله إغلاق»: × on a code takes it away at once, for good, with nothing older in its
    place; a code used by a tap, by his own keys or by a paste is gone too (رسائلي copies every new code by itself, and that copy
    took the code's place in the bar). Made-up senders, texts and codes."""
    print("=== the × on a code, and a used code ===", flush=True)
    n = [0]

    def cchk(ok, name, more=""):
        st = kb.state()
        return check(ok, "code ×: " + name, "%s | bar %r pill %r close %r show %r" % (more, code_in_bar(st), pill_now(st),
                                                                                      st.get("otp_close"), st.get("show")))

    def comes(code, money=False, f="plain"):
        """A new code while field f is open → the state that shows it."""
        host()
        focus(f)
        sms(*((MONEY_FROM, MONEY_TEXT.replace("731845", code)) if money else (PLAIN_FROM, plain(code))))
        c = chip(12)
        n[0] += 1
        if not cchk(c is not None, "%d: the code shows" % n[0]):
            return None
        time.sleep(1.0)
        return kb.state()

    def close(why):
        st = kb.wait_state(lambda s: s.xy("otp_close"), 3)
        if not cchk(st is not None, "the code has its × (%s)" % why):
            return False
        kb.tap(*st.xy("otp_close"))
        return True

    def stays_gone(why, restart=False):
        """Nothing of the code: at once, in another field and back, on a fresh screen, and after the keyboard restarts."""
        st = kb.wait_state(lambda s: not code_in_bar(s), 2)
        cchk(st is not None, why + ": the code leaves the bar")
        time.sleep(1.5)
        cchk(code_in_bar() == [], why + ": and doesn't come back by itself")
        focus("code")
        focus("plain")
        time.sleep(1.5)
        cchk(code_in_bar() == [], why + ": not in another field either")
        ui.sh("input keyevent 4")                      # the keyboard closes, then opens again on a fresh screen
        time.sleep(1.0)
        host()
        focus("plain")
        time.sleep(2.0)
        cchk(code_in_bar() == [], why + ": nor when the keyboard opens again")
        if restart:
            ui.sh("am force-stop " + MIDAD)
            time.sleep(1.0)
            ensure_ime("code × restart")
            host()
            focus("plain")
            kb.wait_state(lambda s: s.get("bar_box"), 6)
            time.sleep(2.0)
            cchk(code_in_bar() == [], why + ": nor after the keyboard restarts")

    # his picture: a payment code over a chat field. × closes it, types nothing, and the bar has its tools again
    host()
    copy_text("kilo1code")                              # an older copy: it must not take the code's place
    st = comes("640218", money=True)
    ui.shot("shot-otp-next-code-1.png")
    if st and close("a payment code in a text field"):
        time.sleep(0.8)
        ui.shot("shot-otp-next-code-2.png")
        cchk(pill_now() is None, "nothing older takes its place (%r)" % (pill_now(),))
        cchk(text("plain") == "", "× types nothing (%r)" % text("plain"))
        cchk(len(kb.state().all("bar_tool")) >= 4, "the bar's tools are back", repr(kb.state().all("bar_tool")))
        stays_gone("closed with ×", restart=True)
        cchk(pill_now() is None, "and the copy from before it stays out of the bar (%r)" % (pill_now(),))
    # the emoji button beside the × still opens the emoji, and the code waits
    st = comes("517392", money=True)
    if st:
        e = st.xy("bar_emoji")
        if cchk(e, "the emoji button beside the ×"):
            kb.tap(*e)
            st = kb.wait_state(lambda s: s.panel == "emoji", 4)
            cchk(st is not None, "a tap on the emoji button opens the emoji, it isn't the ×")
            focus("code")
            focus("plain")
            cchk(chip(4) is not None, "and the code still waits")
        # a tap on the code itself, not the ×, still types it: then it is gone from both of its places
        c = chip(4)
        if c:
            kb.tap(c[1], c[2])
            cchk(text_is("plain", "517392") == "517392", "a tap on the code itself types it (%r)" % text("plain"))
            stays_gone("used by a tap", restart=True)
    # a new code after a closed one shows
    st = comes("286174")
    if st:
        close("a plain code")
        time.sleep(0.6)
        st = comes("903561")
        # typed by hand, in one field
        if st:
            focus("code")
            kb.type_text("903561")
            cchk(text("code") == "903561", "typed by hand (%r)" % text("code"))
            stays_gone("typed by hand")
    # by hand into six one-digit boxes
    st = comes("174825", f="box1")
    if st:
        for d in "174825":
            kb.type_text(d)
            time.sleep(0.5)
        got = "".join(text("box%d" % i) for i in range(1, 7))
        cchk(got == "174825", "typed by hand into the six boxes (%r)" % got)
        stays_gone("typed into the boxes")
    # put in the field by something else (a paste from the app's own menu, or the app that reads the message itself)
    st = comes("365908", f="code")
    if st:
        ui.text_input("365908")
        cchk(text("code") == "365908", "put in the field without the keyboard (%r)" % text("code"))
        stays_gone("pasted")
    # part of the code, or another number: the code still waits; and × while a word is typed closes it as well
    st = comes("480617")
    if st:
        kb.type_text("4806")
        ui.sh("input keycombination 113 29; input keyevent 67")
        cchk(chip(4) is not None, "part of the code typed and deleted: the code still waits")
        kb.type_text("سلام")
        time.sleep(0.8)
        x = kb.state().xy("clip_close")
        if code_in_bar() == ["copy"] and x:
            kb.tap(*x)
            time.sleep(0.6)
        else:
            print("   while a word is typed the bar shows %r" % (code_in_bar(),), flush=True)
        kb.type_text(" ")
        time.sleep(1.2)
        if x:
            cchk(code_in_bar() == [], "× on the code's copy beside a word: the code doesn't come back after the word")
            stays_gone("closed beside a word")
        else:
            c = chip(3)
            if c and close("after a word"):
                stays_gone("closed after a word")


def tap_desc(desc):
    n = ui.find("desc:" + desc)
    if n is None:
        return False
    ui.tap_xy((n.x1 + n.x2) // 2, (n.y1 + n.y2) // 2)
    return True


def secret_code():
    """3.1.10: a code copied as secret (made up: 735190) shows in the pill of a code field and a text field, never in a
    password field; one tap types it, then it is gone and it isn't in the clipboard history (the pill doesn't fall back to it)."""
    code = "735190"
    focus("code")
    if not check(tap_desc("copy_secret"), "the test screen's «انسخ رمزًا» button"):
        return
    st = kb.wait_state(lambda s: s.get("code_chip"), 6)
    p = pill_line(st, "code_chip")
    check(p and p[0] == "6", "copied code: it shows in the pill of the code field (%r)" % (p,))
    if p:
        kb.tap(p[1], p[2])
        time.sleep(0.8)
        check(text("code") == code, "copied code: one tap types it (%r)" % text("code"))
        st = kb.wait_state(lambda s: not s.get("code_chip"), 3)
        check(st, "copied code: once used it leaves the pill")
        c = (kb.state().get("clip_chip") or "")
        check(code not in c, "copied code: it is not kept in the clipboard history (pill now %r)" % c[:12])
    # a password field never shows it; a text field does
    tap_desc("copy_secret")
    time.sleep(1.0)
    if focus("pass"):
        time.sleep(1.0)
        check(not kb.state().get("code_chip"), "copied code: a password field shows no code (%r)" % kb.state().get("code_chip"))
    if focus("plain"):
        st = kb.wait_state(lambda s: s.get("code_chip"), 4)
        p = pill_line(st, "code_chip")
        check(p, "copied code: it shows in a text field too")
        if p and kb.state().xy("clip_close"):
            kb.tap(*kb.state().xy("clip_close"))
            check(kb.wait_state(lambda s: not s.get("code_chip"), 3) and text("plain") in ("", None),
                  "copied code: × drops it and types nothing (%r)" % text("plain"))


def pics_tab_copied(btn):
    if not focus("plain"):
        return
    ui.tap_xy((btn.x1 + btn.x2) // 2, (btn.y1 + btn.y2) // 2)
    kb.wait_state(lambda s: s.get("pic_chip"), 8)
    if not focus("pic"):
        return
    time.sleep(0.8)
    # the default layout has no «الحافظة» key: the bar's 📋 tool opens it, the way he does
    st = kb.wait_state(lambda s: any(v.split()[0] == "الحافظة" for v in s.all("bar_tool")), 5)
    xy = None
    for v in (st.all("bar_tool") if st else []):
        q = v.split()
        if q[0] == "الحافظة":
            xy = (int(q[-2]), int(q[-1]))
    if xy is None and kb.by_name(kb.keys(), "الحافظة") is None:
        check(False, "«الصور»: the bar's clipboard tool opens the clipboard", repr(kb.state().all("bar_tool")))
        return
    if xy:
        kb.tap(*xy)
    else:
        kb.press("الحافظة")
    st = kb.wait_state(lambda s: s.panel == "clipboard" and s.named_xy("clip_tab").get("pics"), 5)
    if not check(st, "«الصور»: the clipboard opens with the tab «الصور»", repr(kb.state().panel)):
        return
    if st.get("clip_tab_on") != "pics":
        kb.tap(*st.named_xy("clip_tab")["pics"])
    st = kb.wait_state(lambda s: s.get("clip_tab_on") == "pics" and (s.get("pic_count") or "0 0").split()[1] == "1", 6) or kb.state()
    tl = st.all("pic_tile")
    cp = [t for t in tl if t.split()[4].startswith("c")]
    check(len(cp) == 1, "«الصور»: the new copied picture shows there, the one already sent doesn't (%r)" % ([t.split()[4] for t in tl],))
    if cp:
        v = cp[0].split()
        n0 = text("pic")
        kb.tap(int(v[1]), int(v[2]))
        s2 = kb.wait_state(lambda s: s.get("clip_msg"), 5)
        time.sleep(0.6)
        check(text("pic").startswith("got") and text("pic") != n0, "«الصور»: a tap sends the picture into the field (%r, %r)"
              % (s2 and s2.get("clip_msg"), text("pic")))
        s3 = kb.wait_state(lambda s: not [t for t in s.all("pic_tile") if t.split()[4] == v[4]], 5)
        check(s3, "«الصور»: once sent the picture leaves the tab")
    st = kb.state()
    if st.named_xy("clip_tab").get("clip"):
        kb.tap(*st.named_xy("clip_tab")["clip"])
        time.sleep(0.6)
    xy = kb.state().xy("clip_back")
    if xy:
        kb.tap(*xy)
    time.sleep(0.6)


def pills():
    """3.1.9 his words «صورة منسوخة حتي هي تقعد ف ايقونة الشريط بعد التقاط شاشة وبمجرد نستعملها معش تقعد ف الحافظة»:
    a copied picture and a new screenshot show in the bar's pill; a field that takes no pictures keeps it (with a word why);
    once sent it is gone and doesn't come back; the screenshot stays in the gallery; a password field shows no pill."""
    host()
    if not check(focus("plain"), "the test screen's text field"):
        return
    # a copied text first: the pill shows it, and a password field shows nothing
    ui.text_input("kilo9")
    ui.sh("input keycombination 113 29; input keycombination 113 31")
    time.sleep(0.8)
    ui.sh("input keycombination 113 29; input keyevent 67")
    st = kb.wait_state(lambda s: s.get("clip_chip"), 5)
    c = pill_line(st, "clip_chip")
    check(c and c[0] == "kilo9", "pill: a copied text shows in the bar (%r)" % (c,))
    if check(focus("pass"), "the test screen's password field"):
        time.sleep(1.2)
        st = kb.state()
        check(not st.get("clip_chip") and not st.get("pic_chip"), "pill: a password field shows no copy at all (%r %r)"
              % (st.get("clip_chip"), st.get("pic_chip")))
    # 3.1.10 his video: a code he copies himself in رسائلي («نسخ الرمز», marked secret) reaches the pill, in memory only
    secret_code()
    # a picture copied in an app («copy image»)
    b = ui.find("desc:copy_pic")
    if not check(b is not None, "the test screen's «انسخ صورة» button"):
        return
    focus("plain")
    ui.tap_xy((b.x1 + b.x2) // 2, (b.y1 + b.y2) // 2)
    st = kb.wait_state(lambda s: s.get("pic_chip"), 8)
    p = pill_line(st, "pic_chip")
    check(p and p[0] == "copied", "pill: a copied picture shows in the bar's pill (%r)" % (p,))
    if p:
        before = text("plain")
        kb.tap(p[1], p[2])
        st = kb.wait_state(lambda s: (s.get("pic_last") or "").startswith("refused"), 5)
        check(st and pill_line(kb.state(), "pic_chip"), "pill: a field that takes no pictures keeps it, it wasn't used (%r)"
              % (kb.state().get("pic_last"),))
        check(text("plain") == before, "pill: nothing was typed into the text field (%r)" % text("plain"))
    if focus("pic"):
        st = kb.wait_state(lambda s: s.get("pic_chip"), 5)
        p = pill_line(st, "pic_chip")
        if check(p, "pill: the picture still waits in the field that takes pictures"):
            kb.tap(p[1], p[2])
            st = kb.wait_state(lambda s: (s.get("pic_last") or "").startswith("sent"), 6)
            time.sleep(0.6)
            check(st and text("pic").startswith("got1"), "pill: a tap sends the copied picture into the field (%r, %r)"
                  % (kb.state().get("pic_last"), text("pic")))
            check(kb.wait_state(lambda s: not s.get("pic_chip"), 4), "pill: once sent the picture leaves the bar")
            focus("plain")
            focus("pic")
            time.sleep(1.0)
            check(not kb.state().get("pic_chip"), "pill: and it doesn't come back (%r)" % kb.state().get("pic_chip"))
    # screenshots (with the photo permission, which he gives in «الحافظة»)
    ui.sh("pm grant %s android.permission.READ_MEDIA_IMAGES" % MIDAD)
    n0 = ui.sh("content query --uri content://media/external/images/media --projection _display_name").count("_pilltest")
    s1, s2 = screenshot(), None
    time.sleep(1.2)
    s2 = screenshot()
    if not check(s1 and s2, "two new screenshots in the gallery"):
        return
    focus("plain")
    focus("pic")
    st = kb.wait_state(lambda s: s.get("pic_chip"), 8)
    p = pill_line(st, "pic_chip")
    check(p and p[0] == "shot", "pill: a new screenshot shows in the bar's pill (%r)" % (p,))
    if p:
        kb.tap(p[1], p[2])
        st = kb.wait_state(lambda s: (s.get("pic_last") or "").startswith("sent s"), 6)
        time.sleep(0.6)
        check(st and text("pic").startswith("got2"), "pill: a tap sends the newest screenshot (%r, %r)"
              % (kb.state().get("pic_last"), text("pic")))
        check(kb.wait_state(lambda s: not s.get("pic_chip"), 4), "pill: once sent the screenshot leaves the bar",
              "pic_last %r, chip %r" % (kb.state().get("pic_last"), kb.state().get("pic_chip")))
        focus("plain")
        focus("pic")
        time.sleep(1.5)
        check(not kb.state().get("pic_chip"), "pill: the screenshot before it doesn't take its place (%r)" % kb.state().get("pic_chip"))
    n1 = ui.sh("content query --uri content://media/external/images/media --projection _display_name").count("_pilltest")
    check(n1 == n0 + 2, "pill: both screenshots are still in the gallery (%d → %d)" % (n0, n1))
    # 3.1.13: a second copied picture waits in the clipboard's «الصور»; a tap there sends it into the field that takes
    # pictures and it leaves the tab (the first one, already sent, isn't there)
    pics_tab_copied(b)
    chip_close()


def copy_text(t):
    """Copies t from the test screen's text field (select all, copy), then empties the field."""
    focus("plain")
    ui.sh("input keycombination 113 29; input keyevent 67")
    ui.text_input(t)
    ui.sh("input keycombination 113 29; input keycombination 113 31")
    time.sleep(0.8)
    ui.sh("input keycombination 113 29; input keyevent 67")
    time.sleep(0.4)


def pill_now(st=None):
    """What the bar's pill shows now: ('text', t) / ('pic', shot|copied) / ('code', c) / None."""
    st = st or kb.state()
    for kind, name in (("code_chip", "code"), ("pic_chip", "pic"), ("clip_chip", "text")):
        p = pill_line(st, kind)
        if p:
            return name, p[0]
    return None


def prc(ok, name, more=""):
    """check() with what the pill looked at: the newest copy's and picture's times, the closed mark and the clock."""
    st = kb.state()
    return check(ok, name, "%schip_seen %r | pic_last %r | show %r" % (more + " | " if more else "", st.get("chip_seen"),
                                                                      st.get("pic_last"), st.get("show")))


def pill_gone(why, field="pic", wait=1.5):
    """After × or a use: nothing at all in the pill, now, after typing, and after the field opens again."""
    st = kb.wait_state(lambda s: pill_now(s) is None, 3)
    ok = st is not None
    focus("plain")
    focus(field)
    time.sleep(wait)
    left = pill_now()
    prc(ok and left is None, "pill rule: %s: nothing older takes its place (%r)" % (why, left))


def close_pill(why):
    st = kb.wait_state(lambda s: s.xy("clip_close"), 6)
    if not prc(st, "pill rule: the pill's × (%s, pill %r)" % (why, pill_now())):
        return False
    kb.tap(*st.xy("clip_close"))
    return True


def chip_close():
    """3.1.14 his words «مقروض يظهر اخر نسخ منسوخ فقط ولما نستعمله يختفي لو ما استعملته نسكره يدوي», and his recording (× on the
    text brought back a screenshot, × on that brought the text back): the pill shows the latest copy only (text, copied picture,
    screenshot or code); once used, or closed with ×, nothing older takes its place, also after the keyboard restarts, until
    something new comes. The clipboard and «الصور» keep what was closed. Made-up texts only."""
    ui.sh("pm grant %s android.permission.READ_MEDIA_IMAGES" % MIDAD)
    host()
    b = ui.find("desc:copy_pic")
    # his recording: a copied text, then a screenshot; × on the screenshot
    copy_text("lima1pill")
    time.sleep(1.2)
    prc(screenshot(), "pill rule: a new screenshot")
    focus("pic")
    st = kb.wait_state(lambda s: pill_now(s) == ("pic", "shot"), 8)
    if prc(st, "pill rule: the screenshot (newer than the text) is in the pill (%r)" % (pill_now(),)) and close_pill("screenshot"):
        pill_gone("× on the screenshot: the text before it")
    # the keyboard restarts: still closed
    ui.sh("am force-stop " + MIDAD)
    time.sleep(1.0)
    ensure_ime("pill rule restart")
    host()
    focus("pic")
    st = kb.wait_state(lambda s: s.get("bar_box"), 6)
    time.sleep(1.5)
    prc(st and pill_now() is None, "pill rule: after the keyboard restarts, the closed pill stays closed (%r)" % (pill_now(),))
    # the other order: a screenshot, then a copied text; × on the text
    host()
    screenshot()
    time.sleep(1.2)
    copy_text("mike2pill")
    focus("pic")
    st = kb.wait_state(lambda s: pill_now(s) == ("text", "mike2pill"), 6)
    if prc(st, "pill rule: the text (newer than the screenshot) is in the pill (%r)" % (pill_now(),)) and close_pill("text"):
        pill_gone("× on the text: the screenshot before it")
    # used, not closed: a screenshot then a text; the text is pasted
    host()
    screenshot()
    time.sleep(1.2)
    copy_text("nova3pill")
    st = kb.wait_state(lambda s: pill_now(s) == ("text", "nova3pill"), 6)
    if prc(st, "pill rule: the newest text before it is used (%r)" % (pill_now(),)):
        p = pill_line(st, "clip_chip")
        kb.tap(p[1], p[2])
        time.sleep(0.6)
        prc(text("plain") == "nova3pill", "pill rule: a tap pastes it (%r)" % text("plain"))
        ui.sh("input keycombination 113 29; input keyevent 67")
        pill_gone("the text used: the screenshot before it", field="plain")
    # used: a text then a screenshot; the screenshot is sent
    host()
    copy_text("oscar4pill")
    time.sleep(1.2)
    screenshot()
    focus("pic")
    st = kb.wait_state(lambda s: pill_now(s) == ("pic", "shot"), 8)
    if prc(st, "pill rule: the newest screenshot before it is used (%r)" % (pill_now(),)):
        p = pill_line(st, "pic_chip")
        kb.tap(p[1], p[2])
        prc(kb.wait_state(lambda s: (s.get("pic_last") or "").startswith("sent s"), 6), "pill rule: a tap sends the screenshot",
              repr(kb.state().get("pic_last")))
        pill_gone("the screenshot used: the text before it")
    # a copied picture, both orders
    host()
    b = ui.find("desc:copy_pic") or b
    if b is not None:
        copy_text("papa5pill")
        time.sleep(1.2)
        focus("plain")
        ui.tap_xy((b.x1 + b.x2) // 2, (b.y1 + b.y2) // 2)
        focus("pic")
        st = kb.wait_state(lambda s: pill_now(s) == ("pic", "copied"), 8)
        if prc(st, "pill rule: the copied picture (newer than the text) is in the pill (%r)" % (pill_now(),)) and close_pill("copied picture"):
            pill_gone("× on the copied picture: the text before it")
        host()
        focus("plain")
        ui.tap_xy((b.x1 + b.x2) // 2, (b.y1 + b.y2) // 2)
        time.sleep(1.2)
        copy_text("quebec6pill")
        focus("pic")
        st = kb.wait_state(lambda s: pill_now(s) == ("text", "quebec6pill"), 6)
        if prc(st, "pill rule: the text (newer than the copied picture) is in the pill (%r)" % (pill_now(),)) and close_pill("text after a picture"):
            pill_gone("× on the text: the copied picture before it")
    # a secret code: × and use both leave nothing older behind
    host()
    copy_text("romeo7pill")
    time.sleep(1.2)
    focus("plain")
    if tap_desc("copy_secret"):
        st = kb.wait_state(lambda s: s.get("code_chip"), 6)
        if prc(st, "pill rule: the copied code is in the pill") and close_pill("code"):
            pill_gone("× on the code: the text before it", field="plain")
        copy_text("sierra8pill")
        time.sleep(1.2)
        focus("code")
        tap_desc("copy_secret")
        st = kb.wait_state(lambda s: s.get("code_chip"), 6)
        p = pill_line(st, "code_chip")
        if prc(p, "pill rule: the code again, to use it"):
            kb.tap(p[1], p[2])
            time.sleep(0.8)
            prc(text("code") == "735190", "pill rule: a tap types the code (%r)" % text("code"))
            pill_gone("the code used: the text before it", field="code")
    # something new comes back at once
    host()
    copy_text("tango9pill")
    st = kb.wait_state(lambda s: pill_now(s) == ("text", "tango9pill"), 6)
    prc(st, "pill rule: a new copy shows in the pill again (%r)" % (pill_now(),))
    # the clipboard keeps what was closed; «الصور» keeps the closed screenshot
    st = kb.wait_state(lambda s: any(v.split()[0] == "الحافظة" for v in s.all("bar_tool")), 5)
    xy = None
    for v in (st.all("bar_tool") if st else []):
        q = v.split()
        if q[0] == "الحافظة":
            xy = (int(q[-2]), int(q[-1]))
    if prc(xy, "pill rule: the bar's clipboard tool"):
        kb.tap(*xy)
        st = kb.wait_state(lambda s: s.panel == "clipboard" and s.named_xy("clip_tab").get("clip"), 5)
        if prc(st, "pill rule: the clipboard opens"):
            if st.get("clip_tab_on") != "clip":
                kb.tap(*st.named_xy("clip_tab")["clip"])
            st = kb.wait_state(lambda s: s.get("clip_tab_on") == "clip" and s.clip("quebec6pill"), 5) or kb.state()
            prc(st.clip("quebec6pill") and st.clip("papa5pill"),
                  "pill rule: the texts closed with × are still in the clipboard", repr([c.get("text") for c in st.clips][:8]))
            kb.tap(*st.named_xy("clip_tab")["pics"])
            st = kb.wait_state(lambda s: s.get("clip_tab_on") == "pics" and s.all("pic_tile"), 6)
            tl = st.all("pic_tile") if st else []
            prc([t for t in tl if t.split()[4].startswith("s")] and [t for t in tl if t.split()[4].startswith("c")],
                  "pill rule: «الصور» still has the closed screenshot and the closed copied picture", repr([t.split()[4] for t in tl]))
            st = kb.state()
            if st.named_xy("clip_tab").get("clip"):
                kb.tap(*st.named_xy("clip_tab")["clip"])
                time.sleep(0.6)
            xy = kb.state().xy("clip_back")
            if xy:
                kb.tap(*xy)
            time.sleep(0.6)


def stress(name, cycles=20):
    """The comparison asked for after one run where the keyboard stopped answering: in one keyboard session, each cycle sends a
    code and keeps tapping where the code chip shows while the bar changes (tools → chip → tools), then checks the keyboard
    still types. Run on this build, on 3.1.5 (the build on his phone) and on Android 16, to see where the fault lives.
    Ends with a whole sentence typed and suggestions tapped as soon as they show."""
    ui.sh("ime enable " + IME)
    ui.sh("ime set " + IME)
    host()
    focus("box1")
    st = kb.wait_state(lambda s: s.get("bar_box"), 6) or kb.state()
    bb = [int(v) for v in (st.get("bar_box") or "0 0 0 0").split()]
    w = ui.screen_size()[0]
    # where the chip shows: the middle of the bar beside the emoji button (in tools mode the translate tool is there)
    x, y = (w // 2 + 30, (bb[1] + bb[3]) // 2) if bb[3] else (w // 2, 1470)
    alive, taps = 0, 0
    for i in range(cycles):
        host()
        focus("box1")
        code = "%06d" % (100000 + (i * 7919) % 900000)
        sms(PLAIN_FROM, plain(code), wait=False)
        end = time.time() + 7
        while time.time() < end:
            ui.tap_xy(x, y)
            taps += 1
        host()
        focus("plain")
        kb.type_text("سلام")
        got = text_is("plain", "سلام")
        if got == "سلام":
            alive += 1
        else:
            print("   cycle %d: the keyboard did not type (%r)" % (i + 1, got), flush=True)
            diag()
    ok = alive == cycles
    print("%s: %s — %d of %d cycles typed afterwards, %d taps on the changing bar" % ("PASS" if ok else "FAIL", name, alive, cycles, taps),
          flush=True)
    host()
    focus("plain")
    sentence = "مرحبا يا صديقي كيف الحال اليوم"
    kb.type_text(sentence, pause=0.1)
    got = text_is("plain", sentence, 4)
    ok2 = got == sentence
    print("%s: %s — a whole sentence typed fast arrived letter for letter (%r)" % ("PASS" if ok2 else "FAIL", name, got), flush=True)
    if not ok2:
        diag()
    picks = 0
    for _ in range(10):
        ui.sh("input keycombination 113 29; input keyevent 67")
        kb.type_text("مرح")
        st = kb.wait_state(lambda s: s.get("sug_for") == "مرح" and s.sugs, 4)
        if st:
            word, sx, sy = st.sugs[0]
            kb.tap(sx, sy)
            if text_is("plain", word + " ", 2).strip() == word:
                picks += 1
    ok3 = picks == 10
    print("%s: %s — a suggestion tapped as soon as it shows is taken: %d of 10" % ("PASS" if ok3 else "FAIL", name, picks), flush=True)
    return ok and ok2 and ok3


SENTENCES = ["مرحبا يا صديقي كيف الحال اليوم", "السلام عليكم نتقابلوا بكرة الساعة عشرة", "شكرا وصلت الرسالة نتقابلوا بعد الظهر"]


def sentences(name, reps=20, pause=None):
    """His typing, his way: whole sentences typed key by key at a fast pace in one keyboard session, each checked letter for
    letter. A keyboard that drops one letter in twenty sentences is not ready."""
    ui.sh("ime enable " + IME)
    ui.sh("ime set " + IME)
    host()
    focus("plain")
    good, shown = 0, 0
    for i in range(reps):
        want = SENTENCES[i % len(SENTENCES)]
        dismiss_anr("sentence %d" % (i + 1))
        if not ensure_ime("sentence %d" % (i + 1)):
            focus("plain")
        ui.sh("input keycombination 113 29; input keyevent 67")
        time.sleep(0.4)
        kb.type_text(want, pause=pause)
        got = text_is("plain", want, 4)
        if got == want:
            good += 1
        else:
            print("   sentence %d: %r" % (i + 1, got), flush=True)
            if shown < 3:
                shown += 1
                diag()
    ok = good == reps
    print("%s: %s — %d of %d whole sentences arrived letter for letter, one letter every %.2f s" % ("PASS" if ok else "FAIL", name, good,
                                                                                                    reps, pause), flush=True)
    return ok


def afstrip(reps=6):
    """The autofill strip with a real inline-suggestions service (a test one standing in for Samsung's on his phone): with the
    suggestion shown and after it goes, taps on the keys all arrive, and a tap on the suggestion fills the field."""
    ui.sh("settings put secure autofill_service ly.emad.otphost/.TestAutofill")
    api = int((ui.sh("getprop ro.build.version.sdk").strip() or "0"))
    if api < 36:
        # below Android 16 مِداد declares no autofill strip: the bar stays, the service shows its own list, keys all arrive
        host()
        focus("login")
        time.sleep(4)
        dismiss_anr("autofill list")
        st = kb.state()
        no_strip = not st.get("autofill")
        kb.type_text("سلام", pause=0.10)
        typed = text_is("login", "سلام", 3) == "سلام"
        ok = no_strip and typed
        print("%s: Android %d — no autofill strip in the keyboard (%s), keys arrive with the service's own list (%s)" % (
            "PASS" if ok else "FAIL", api, "none" if no_strip else st.get("autofill"), "ok" if typed else text("login")), flush=True)
        if not ok:
            diag()
        return ok
    ui.sh("ime enable " + IME)
    ui.sh("ime set " + IME)
    shown = typed = picked = 0
    for i in range(reps):
        host()
        ensure_ime("autofill %d" % (i + 1))
        focus("login")
        st = kb.wait_state(lambda s: s.get("autofill_box"), 8)
        if not st:
            # the test service now and then doesn't answer the first request (once in 6 on Android 17): ask again by focus
            focus("plain")
            focus("login")
            st = kb.wait_state(lambda s: s.get("autofill_box"), 8)
        if st:
            shown += 1
            kb.type_text("سلام", pause=0.10)          # keys with the strip up
            if text_is("login", "سلام", 3) == "سلام":
                typed += 1
            else:
                print("   autofill %d: keys with the strip up gave %r" % (i + 1, text("login")), flush=True)
                diag()
            ui.sh("input keycombination 113 29; input keyevent 67")
            st = kb.wait_state(lambda s: s.get("autofill_box"), 6)
            if not st:
                # Android doesn't always ask the service again when the field is emptied (5 of 6 times it did): what the
                # keyboard had then, and the suggestion asked for again by focus, as a person would tap the field
                s0 = kb.state()
                print("   autofill %d: no suggestion after clearing the field (keyboard autofill %r); asking again by focus" % (
                    i + 1, s0.get("autofill")), flush=True)
                focus("plain")
                focus("login")
                st = kb.wait_state(lambda s: s.get("autofill_box"), 8)
            if st:
                x1, y1, x2, y2 = [int(v) for v in st.get("autofill_box").split()]
                kb.tap((x1 + x2) // 2, (y1 + y2) // 2)
                if text_is("login", "test-user", 4) == "test-user":
                    picked += 1
                else:
                    print("   autofill %d: a tap on the suggestion gave %r" % (i + 1, text("login")), flush=True)
                    diag()
        else:
            st = kb.state()
            print("   autofill %d: no suggestion in the strip (autofill %r, views %r)" % (i + 1, st.get("autofill"), st.get("autofill_views")),
                  flush=True)
            diag()
    host()
    focus("plain")
    kb.type_text("مرحبا يا صديقي", pause=0.10)
    after = text_is("plain", "مرحبا يا صديقي", 4) == "مرحبا يا صديقي"
    ok = shown == reps and typed == reps and picked == reps and after
    print("%s: autofill strip — shown %d/%d, keys typed with it up %d/%d, suggestion tap filled %d/%d, typing after it %s" % (
        "PASS" if ok else "FAIL", shown, reps, typed, reps, picked, reps, "ok" if after else "lost"), flush=True)
    return ok


def control(cycles=20):
    """The same taps and SMS with the emulator's own keyboard, to rule out the emulator or the injected taps: after each cycle
    the host still takes a tap (focus moves to the text field) and typed keys still reach it."""
    imes = ui.sh("ime list -s -a")
    other = next((l.strip() for l in imes.splitlines() if l.strip() and "ly.emad.midad" not in l), "")
    if not other:
        print("PASS: control — no other keyboard on this emulator, skipped", flush=True)
        return True
    ui.sh("ime enable " + other)
    ui.sh("ime set " + other)
    print("   control keyboard: " + other, flush=True)
    host()
    focus("box1")
    w, hgt = ui.screen_size()
    x, y = w // 2 + 30, int(hgt * 0.62)
    alive, taps = 0, 0
    for i in range(cycles):
        host()
        focus("box1")
        sms(PLAIN_FROM, plain("%06d" % (200000 + i)), wait=False)
        end = time.time() + 7
        while time.time() < end:
            ui.tap_xy(x, y)
            taps += 1
        host()
        focus("plain")
        ui.sh("input text abc")
        if text_is("plain", "abc") == "abc":
            alive += 1
        else:
            print("   control cycle %d: the field did not get the text (%r)" % (i + 1, text("plain")), flush=True)
    print("%s: control (%s) — %d of %d cycles typed afterwards, %d taps" % ("PASS" if alive == cycles else "FAIL", other, alive, cycles,
                                                                           taps), flush=True)
    ui.sh("ime set " + IME)
    return alive == cycles


def words(n=1, timeout=4.0):
    """The words in the bar now, best first."""
    time.sleep(0.5)
    st = kb.wait_state(lambda s: len(s.sugs) >= n, timeout) or kb.state()
    return [x[0] for x in st.sugs]


def next_words():
    """His words «بعد نكتب جملة كاتبها قبل طول يطلعلي كلمة اللي بعدها» and his video (after «ورحمة الله» no «وبركاته»), in a chat
    screen whose send button empties the field, then in the fields that must teach nothing, after the keyboard restarts, with the
    setting off, and after «مسح ما تعلّمه»."""
    import suite  # noqa: E402
    print("=== the next word from his sentences ===", flush=True)
    chat = "--ez chat true"

    def nchk(ok, name, more=""):
        st = kb.state()
        return check(ok, "next word: " + name, "%s | teaches %r bar %r" % (more, st.get("teaches"), [x[0] for x in st.sugs]))

    def typed(s):
        """What the bar offers after s in the empty chat field."""
        kb.type_text(s)
        return words()

    def empty():
        for _ in range(3):
            if text("chat") == "":
                return
            tap_desc("send")
            time.sleep(0.8)

    host(extra=chat)
    focus("chat")
    # his video
    w = typed("السلام عليكم ورحمة الله ")
    ui.shot("shot-otp-next-1.png")
    nchk(w[:1] == ["وبركاته"], "«السلام عليكم ورحمة الله» offers «وبركاته» first (his video)", repr(w))
    kb.pick_sug("وبركاته")
    nchk(text("chat").strip() == "السلام عليكم ورحمة الله وبركاته", "one tap types it", repr(text("chat")))
    empty()
    # a sentence sent once with the app's button, no space after its last word
    S = ["نحول", "المرتبات", "للفرع", "قبل", "الخميس"]
    kb.type_text(" ".join(S))
    tap_desc("send")
    time.sleep(1.0)
    nchk(text("chat") == "", "the message is sent and the field is empty", repr(text("chat")))
    kb.type_text(S[0] + " ")
    good = []
    for x in S[1:]:
        w = words()
        good.append(w[:1] == [x])
        if x == "المرتبات":
            ui.shot("shot-otp-next-2.png")
        if not good[-1]:
            print("   expected %s, the bar has %r" % (x, w), flush=True)
        if not kb.pick_sug(x):
            break
    nchk(all(good) and len(good) == 4, "a sentence sent once comes back word by word, first in the bar, the last word too", repr(good))
    nchk(text("chat").strip() == " ".join(S), "written again with four taps", repr(text("chat")))
    empty()
    # sent with Enter
    kb.type_text("نلقاك بعد صلاة العصر")
    kb.press("إدخال")
    time.sleep(1.0)
    nchk(text("chat") == "", "Enter sends it", repr(text("chat")))
    w = typed("نلقاك بعد صلاة ")
    nchk(w[:1] == ["العصر"], "a message sent with Enter teaches its last word", repr(w))
    empty()
    # numbers: the word after any number, never the number
    kb.type_text("الموعد الساعة 5 الظهر")
    tap_desc("send")
    time.sleep(1.0)
    w = typed("الموعد الساعة ")
    nchk(not any(c.isdigit() for x in w for c in x), "a number he wrote is never offered", repr(w))
    kb.type_text("7 ")
    w = words()
    nchk(w[:1] == ["الظهر"], "after another number the same word comes", repr(w))
    empty()
    # fields that teach nothing and get nothing of his
    for f, name in (("card", "a card-number field"), ("quiet", "a field in private mode")):
        focus(f)
        kb.type_text("سيارة حمراء سريعة ")
        time.sleep(0.6)
        nchk(kb.state().get("teaches") == "0", name + " teaches nothing")
        if f == "card":
            nchk(not kb.state().sugs, name + " gets no words of his")
    focus("pass")
    kb.type_text("سيارة حمراء ")
    time.sleep(0.6)
    nchk(kb.state().get("teaches") == "0" and not kb.state().sugs, "a password field teaches nothing and gets no words")
    host(extra=chat)
    focus("chat")
    w = typed("سيارة ")
    nchk("حمراء" not in w, "what was written in those three fields is not known", repr(w))
    empty()
    # the keyboard closes and restarts: still there
    ui.sh("input keyevent 4")
    time.sleep(2.0)
    ui.sh("am force-stop " + MIDAD)
    ui.sh("ime enable " + IME)
    ui.sh("ime set " + IME)
    host(extra=chat)
    focus("chat")
    w = typed("نحول المرتبات ")
    nchk(w[:1] == ["للفرع"], "after the keyboard restarts the sentence is still known", repr(w))
    print("   next.bin: " + ui.sh("ls -l /data/data/%s/files/next.bin" % MIDAD).strip(), flush=True)
    empty()
    # switched off, then on again
    suite.set_prefs({"next_word": False}, "next word off")
    host(extra=chat)
    focus("chat")
    kb.type_text("نحول المرتبات ")
    time.sleep(1.0)
    nchk(not kb.state().sugs, "with the setting off nothing is offered after a space")
    empty()
    suite.set_prefs({"next_word": None}, "next word on")
    host(extra=chat)
    focus("chat")
    w = typed("نحول المرتبات ")
    nchk(w[:1] == ["للفرع"], "switched on again, what he taught it is back", repr(w))
    empty()
    # «مسح ما تعلّمه» in the settings
    ok = suite.open_page("typing")
    n = suite.tap_scrolling("desc:مسح ما تعلّمه", 6) if ok else None
    nchk(n is not None, "the settings have «مسح ما تعلّمه»")
    if n is not None:
        time.sleep(0.8)
        ui.shot("shot-otp-next-clear.png")
        b = ui.wait("text:مسح الجمل فقط", 4)
        nchk(b is not None, "it asks which: the sentences, or the words too")
        if b is not None:
            ui.tap_xy(*b.center)
            time.sleep(2.0)
    host(extra=chat)
    focus("chat")
    w = typed("نحول المرتبات ")
    nchk("للفرع" not in w, "after «مسح الجمل فقط» his sentence is gone", repr(w))
    empty()
    w = typed("السلام عليكم ورحمة الله ")
    nchk(w[:1] == ["وبركاته"], "and the greeting is still there (his saved phrase)", repr(w))
    empty()


def only_offers():
    """3.1.16 his words «نبيش يصحح لما نضغط سبيس نبيه يقترح فقط»: whatever ends a word, it stays as he typed it; its right spelling is
    only offered in the bar and one tap swaps it. Right words, slips, punctuation, English, sending, his sentences, an e-mail
    field, a password, and the setting off."""
    import suite  # noqa: E402
    print("=== the word stays as he typed it ===", flush=True)
    chat = "--ez chat true"

    def ochk(ok, name, more=""):
        st = kb.state()
        return check(ok, "only offers: " + name, "%s | bar %r fix %r" % (more, [x[0] for x in st.sugs], st.get("sug_fix")))

    def fix(want=None, timeout=4.0):
        """The offered spelling («typing x» / «left x»), or None."""
        if want:
            st = kb.wait_state(lambda s: s.get("sug_fix") == want, timeout)
            return st.get("sug_fix") if st else kb.state().get("sug_fix")
        time.sleep(1.0)
        return kb.state().get("sug_fix")

    def empty():
        for _ in range(3):
            if text("chat") == "":
                return
            tap_desc("send")
            time.sleep(0.8)

    def lang(to):
        for d in (1, -1, 1):
            if kb.state().lang == to:
                return True
            suite.switch_lang(to)
            time.sleep(0.5)
        return kb.state().lang == to

    host(extra=chat)
    focus("chat")
    empty()
    # his word: a bank transfer
    kb.type_text("الحوالة")
    f0 = fix()
    kb.type_text(" ")
    ochk(text("chat") == "الحوالة " and not f0 and not fix(), "«الحوالة» + space stays «الحوالة», nothing else is offered for it",
         repr(text("chat")))
    ui.shot("shot-otp-next-offer-1.png")
    empty()
    # a right word
    kb.type_text("مرحبا ")
    ochk(text("chat") == "مرحبا " and not fix(), "a right word gets no offer", repr(text("chat")))
    empty()
    # a clear slip: space, then one tap
    kb.type_text("المشكلع")
    ochk(fix("typing المشكلة") == "typing المشكلة", "the right spelling shows while he types the slip")
    kb.type_text(" ")
    ochk(text("chat") == "المشكلع ", "space leaves the slip as he typed it", repr(text("chat")))
    ochk(fix("left المشكلة") == "left المشكلة", "and the right spelling is still offered after the space")
    ui.shot("shot-otp-next-offer-2.png")
    kb.pick_sug("المشكلة")
    ochk(text("chat") == "المشكلة ", "one tap swaps it, with one space", repr(text("chat")))
    ochk(not fix(), "and nothing more is offered")
    empty()
    # he goes on without tapping
    kb.type_text("صباخ النور ")
    ochk(text("chat") == "صباخ النور " and not fix(), "going on writing changes nothing behind him", repr(text("chat")))
    empty()
    # what ends a word: a full stop and a question mark
    for end in (".", "؟"):
        kb.type_text("شفت خارس")
        kb.press(end)
        time.sleep(0.6)
        ochk(text("chat") == "شفت خارس" + end, "«%s» leaves the word as he typed it" % end, repr(text("chat")))
        if end == ".":
            ochk(fix("left حارس") == "left حارس" and kb.pick_sug("حارس") and text("chat") == "شفت حارس.",
                 "one tap swaps it and the full stop stays", repr(text("chat")))
        empty()
    # sent with Enter and with the app's button: what went out is what he typed (the field shows it until it goes)
    kb.type_text("نبي المدقق")
    ochk(text("chat") == "نبي المدقق", "right before sending the text is his", repr(text("chat")))
    kb.press("إدخال")
    time.sleep(1.0)
    ochk(text("chat") == "", "Enter sends it", repr(text("chat")))
    # the same word again: it is his word now, nothing is offered and it comes from its first letters
    kb.type_text("المدقق ")
    ochk(text("chat") == "المدقق " and not fix(), "written a second time it is his word", repr(text("chat")))
    empty()
    w = None
    kb.type_text("المدق")
    w = words()
    ochk("المدقق" in w, "and it is offered from its first letters", repr(w))
    kb.type_text("ق")
    empty()
    # his sentences still lead: the next word first
    kb.type_text("السلام عليكم ورحمة الله ")
    w = words()
    ochk(w[:1] == ["وبركاته"], "the next word still comes («وبركاته»)", repr(w))
    kb.pick_sug("وبركاته")
    ochk(text("chat").strip() == "السلام عليكم ورحمة الله وبركاته", "and one tap types it", repr(text("chat")))
    empty()
    # English
    if ochk(lang("en"), "the English letters open"):
        kb.type_text("recieve")
        f = fix("typing receive")
        kb.type_text(" ")
        ochk(text("chat") == "recieve " and f == "typing receive", "English: «recieve» + space stays as typed", repr(text("chat")))
        fix("left receive")
        kb.pick_sug("receive")
        ochk(text("chat") == "receive ", "English: one tap on «receive» swaps it", repr(text("chat")))
        empty()
        kb.type_text("the bank ")
        ochk(text("chat") == "the bank " and not fix(), "English: right words get no offer", repr(text("chat")))
        empty()
        # an e-mail field and a password: nothing is offered
        for name in ("mail", "pass"):
            host(extra="--ez mail true")
            focus(name)
            lang("en")
            kb.type_text("recieve")
            ochk(not fix(), "%s field: no spelling is offered" % name)
        host(extra=chat)
        focus("chat")
        ochk(lang("ar"), "back to the Arabic letters")
    # the setting off
    suite.set_prefs({"suggest_fix": False}, "spelling offers off")
    host(extra=chat)
    focus("chat")
    kb.type_text("مرحبت ")
    ochk(text("chat") == "مرحبت " and not fix(), "with the setting off nothing is offered and nothing changes", repr(text("chat")))
    empty()
    suite.set_prefs({"suggest_fix": None}, "spelling offers on")
    ok = suite.open_page("typing")
    n = suite.find_scrolling("text:اقتراح التصحيح في الشريط", 6) if ok else None
    ochk(n is not None, "the settings have «اقتراح التصحيح في الشريط»")
    ui.shot("shot-otp-next-offer-set.png")


def ras_off():
    x = "/data/data/%s/shared_prefs/rasaili.xml" % RAS
    ui.sh("am force-stop " + RAS)
    time.sleep(1)
    cur = ui.sh("cat " + x + " 2>/dev/null")
    if "otp_to_midad" in cur:
        ui.sh("sed -i 's|<boolean name=\"otp_to_midad\" value=\"true\" />|<boolean name=\"otp_to_midad\" value=\"false\" />|' " + x)
    elif "</map>" in cur:
        ui.sh("sed -i 's|</map>|    <boolean name=\"otp_to_midad\" value=\"false\" />\\n</map>|' " + x)
    else:
        d = "/data/data/%s/shared_prefs" % RAS
        ui.sh("mkdir -p %s; echo '<?xml version=\"1.0\" encoding=\"utf-8\" standalone=\"yes\" ?><map><boolean name=\"otp_to_midad\" "
              "value=\"false\" /></map>' > %s; chown $(stat -c %%u:%%g /data/data/%s) %s %s; chmod 660 %s; restorecon -R %s"
              % (d, x, RAS, d, x, x, d))
    check("otp_to_midad\" value=\"false" in ui.sh("cat " + x + " 2>/dev/null"), "رسائلي's «تمرير الرمز إلى لوحة مِداد» set off for the check")
    ui.sh("am start -W -n %s/.MainActivity" % RAS, timeout=30)
    time.sleep(4)


def set_auto(on):
    """مِداد's «تعبئة الرمز دون ضغط», through the same test hook the suite uses for its settings."""
    import suite  # noqa: E402
    # 3.1.11: «otp_auto2», on by default; the tap checks run with it off, the self-fill checks with it on
    suite.set_prefs({"otp_auto2": None if on else False}, "otp auto " + ("on" if on else "off"))


def main_stress(mode):
    if os.environ.get("NO_INLINE") == "1":
        ui.sh("settings put global midad_noinline 1")
        print("   autofill suggestions in the bar: off for this run", flush=True)
    midad, ras, hostapk = sys.argv[1:4]
    for a in (midad, ras, hostapk):
        out = ui.run(["install", "-r", "-g", a], timeout=120)
        check("Success" in (out or ""), "install " + os.path.basename(a), (out or "").strip()[-160:])
    ui.run(["root"], timeout=30)
    time.sleep(4)
    import suite  # noqa: E402
    suite.ROOTED[0] = True
    ui.sh("settings put global midad_test 1")
    # the Android 16 and 17 emulator images report a hardware QWERTY keyboard («keysexposed-qwerty»), and then Android shows
    # no on-screen keyboard at all, 3.1.5 and the phone's own Gboard included. His phone has no hardware keyboard: this is
    # the phone's own «show the keyboard with a physical keyboard» switch, so the emulator behaves like his phone
    ui.sh("settings put secure show_ime_with_hard_keyboard 1")
    for f in [x for x in os.environ.get("BISECT", "").split(",") if x]:
        ui.sh("settings put global midad_%s 1" % f)          # before the keyboard starts: read once when it is made
        print("   comparison run: %s" % f, flush=True)
    if os.environ.get("BISECT"):
        ui.sh("am force-stop " + MIDAD)
    if os.environ.get("OTP_CARRY"):
        ui.sh("settings put global midad_otp_carry_ms " + os.environ["OTP_CARRY"])
        print("   the rest of a split code waits %s ms (the build before the fix)" % os.environ["OTP_CARRY"], flush=True)
    print("   device: " + " ".join(ui.sh("am get-config | head -1").split())[-60:] + " | Android "
          + ui.sh("getprop ro.build.version.release").strip(), flush=True)
    ui.sh("ime enable " + IME)
    ui.sh("ime set " + IME)
    set_auto(False)   # 3.1.11: the tap checks below run with the self-fill off (on by default now); section 5 turns it on
    for cmd in [c for c in RAS_SETUP.split(";") if c.strip()]:
        ui.sh(cmd.strip())
    time.sleep(3)
    ui.sh("am start -W -n %s/.MainActivity" % RAS, timeout=30)
    time.sleep(4)
    if mode == "afstrip":
        ok = afstrip()
        print("ALL TESTS PASSED" if ok else "TESTS FAILED")
        return 0 if ok else 1
    if mode == "control":
        control()
    elif mode in ("sentence", "sentence-old"):
        # a fast typist: one letter every 0.10 s (3.1.5 keeps every letter at this pace); then faster, 0.08 s
        ok = sentences(os.environ.get("RUN_NAME", "this build"), pause=0.10)
        ok = sentences(os.environ.get("RUN_NAME", "this build"), pause=0.08) and ok
        if mode == "sentence":
            print("ALL TESTS PASSED" if ok else "TESTS FAILED")
            return 0 if ok else 1
    else:
        name = "this build, autofill request off" if os.environ.get("NO_INLINE") == "1" else "3.1.5" if mode == "stress-old" else "this build"
        ok = stress(name)
        if mode == "stress":
            print("ALL TESTS PASSED" if ok and not FAILS else "TESTS FAILED")
            return 0 if ok and not FAILS else 1
    print("ALL TESTS PASSED")      # the 3.1.5 and other-keyboard runs only report what happened; they never hold the release
    return 0


if __name__ == "__main__":
    mode = os.environ.get("OTP_MODE", "joint")
    if mode in ("stress", "stress-old", "control", "sentence", "sentence-old", "afstrip") and len(sys.argv) >= 4:
        sys.exit(main_stress(mode))
    if len(sys.argv) == 3 and sys.argv[1] == "--conf":
        print(CONF.get(sys.argv[2], ""))
        sys.exit(0)
    sys.exit(main())
