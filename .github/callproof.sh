#!/bin/bash
# إثبات «رفض مع رسالة» من رسائلي على المحاكي قبل البناء:
# الرقم يجي من دور «معرّف المتصل» (بدون إذن سجل المكالمات)، الزر يطلع فوق المكالمة (مفتوح ومقفول)،
# يتخبى تحت ورقة الردود ويرجع لو لغيتها، يختفي لما المتصل يقفل، والتطبيق يرفض المكالمة ويبعت الرد بتقرير تسليم.
set -u
APK="$1"; PKG=ly.emad.rasaili; FAIL=0
fail() { echo "FAIL: $*"; FAIL=1; }
pass() { echo "PASS: $*"; }
UI() { python3 .github/ui.py "$@"; }
shot() { adb exec-out screencap -p > "shot-$1.png"; }
API=$(adb shell getprop ro.build.version.sdk | tr -d '\r'); REL=$(adb shell getprop ro.build.version.release | tr -d '\r')
echo "== Android $REL (API $API) =="
adb install -r -g "$APK" && pass "install on Android $REL" || { fail "install"; exit 1; }
adb shell cmd role add-role-holder android.app.role.SMS $PKG 0
adb shell cmd role add-role-holder android.app.role.CALL_SCREENING $PKG 0
R=no; for i in $(seq 1 15); do adb shell cmd role get-role-holders android.app.role.CALL_SCREENING | grep -q $PKG && { R=yes; break; }; sleep 1; done
[ $R = yes ] && pass "caller-ID role held" || fail "caller-ID role not held"
for p in READ_CONTACTS READ_PHONE_STATE POST_NOTIFICATIONS ANSWER_PHONE_CALLS; do adb shell pm grant $PKG android.permission.$p 2>&1 | head -1; done
adb shell pm revoke $PKG android.permission.READ_CALL_LOG 2>&1 | head -1   # الرقم لازم يجي من الدور
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
adb shell dumpsys package $PKG | grep -E "READ_CALL_LOG: granted|ANSWER_PHONE_CALLS: granted" | sed 's/^ *//'
adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 5
adb shell input keyevent HOME; sleep 3

pill() { adb shell dumpsys window windows | python3 .github/overlay.py RasailiCallReply; }
waitpill() { P=""; for i in $(seq 1 ${1:-15}); do P=$(pill 2>/dev/null); [ -n "$P" ] && return 0; sleep 1; done; return 1; }
nopill() { for i in $(seq 1 ${1:-5}); do [ -z "$(pill 2>/dev/null)" ] && return 0; sleep 1; done; return 1; }
callgone() { for i in $(seq 1 15); do adb emu gsm list | grep -q "$1" || return 0; sleep 1; done; return 1; }
latency() {  # من بداية رنين المكالمة في تيليكوم لين طلع الزر
  python3 - "$1" <<'PY'
import re, subprocess, sys, datetime
log = subprocess.run(["adb", "logcat", "-d"], capture_output=True, text=True).stdout.splitlines()
def t(l): return datetime.datetime.strptime(l[:18], "%m-%d %H:%M:%S.%f")
ring = [l for l in log if "setCallState NEW -> RINGING" in l or "setCallState NEW -> SIMULATED_RINGING" in l]
shown = [l for l in log if "call reply button shown" in l]
scr = [l for l in log if "call screened" in l]
if ring and shown:
    d = (t(shown[-1]) - t(ring[-1])).total_seconds()
    print("%s: call ringing at %s, screened %s, button shown at %s -> %.2f s" % (sys.argv[1], ring[-1][6:18], scr[-1][6:18] if scr else "-", shown[-1][6:18], d))
else:
    print("%s: timing not found (ring=%d shown=%d)" % (sys.argv[1], len(ring), len(shown)))
PY
}

check_sent() {  # $1 رقم، $2 اسم الحالة
  S=""
  for i in $(seq 1 40); do S=$(adb shell content query --uri content://sms --projection address:body:type:status | grep "$1"); echo "$S" | grep -q "status=0" && break; sleep 1; done
  echo "$S"
  echo "$S" | grep -q "type=2" && pass "$2: reply sent from رسائلي" || fail "$2: reply not sent"
  echo "$S" | grep -q "status=0" && pass "$2: delivery report came back" || fail "$2: no delivery report"
  sleep 2
  adb shell dumpsys notification --noredact | grep -q "تم التسليم" && pass "$2: «تم التسليم» notification" || fail "$2: no delivered notification"
  adb shell content query --uri content://call_log/calls --projection number:type | grep "$1"
  adb shell cmd notification cancel_all >/dev/null 2>&1 || true
}

# 1) الجوال مفتوح: زر، ورقة (الزر يتخبى تحتها)، رد، رفض، تقرير
adb logcat -c
adb emu gsm call 0911222333
if waitpill 15; then pass "unlocked: رسائلي button over the incoming call"; else fail "unlocked: no button"; fi
latency unlocked
sleep 1; shot "unlocked-1-ringing"
adb shell input tap $P; sleep 3
shot "unlocked-2-sheet"
UI has "رفض مع رسالة" 8 && UI has "سأعاود الاتصال بك." 3 && pass "unlocked: reply sheet opens" || fail "unlocked: reply sheet did not open"
nopill 3 && pass "unlocked: button hides under the sheet" || fail "unlocked: button covers the sheet"
UI tap "سأعاود الاتصال بك." 5; sleep 2
callgone 0911222333 && pass "unlocked: call rejected by رسائلي" || { fail "unlocked: call still ringing"; adb emu gsm cancel 0911222333; }
nopill 4 && pass "unlocked: button gone right after the reply" || fail "unlocked: button stayed after the reply"
shot "unlocked-3-after"
check_sent 0911222333 unlocked
adb logcat -d -s Rasaili | tail -12

# 2) لغيت الورقة: الزر يرجع؛ المتصل قفل: الزر يختفي
adb logcat -c; sleep 3
adb emu gsm call 0911222555
waitpill 15 && pass "cancel: button over the call" || fail "cancel: no button"
adb shell input tap $P; sleep 3
UI has "إلغاء" 6 && UI tap "إلغاء" 4; sleep 2
waitpill 5 && pass "cancel: button comes back after closing the sheet" || fail "cancel: button did not come back"
shot "cancel-1-back"
adb emu gsm cancel 0911222555; sleep 1
nopill 5 && pass "cancel: button gone when the caller hangs up" || fail "cancel: button stayed after the caller hung up"
adb emu gsm list | grep -q 0911222555 && fail "cancel: call still there" || pass "cancel: call ended by the caller, nothing sent"
adb logcat -d -s Rasaili | tail -8

# 3) الجوال مقفول برقم سري والشاشة طافية
adb shell locksettings set-pin 1234 >/dev/null 2>&1
adb shell input keyevent KEYCODE_SLEEP; sleep 4
adb logcat -c
adb emu gsm call 0911222444
for i in $(seq 1 20); do adb shell dumpsys activity activities | grep -E "topResumedActivity|mResumedActivity|ResumedActivity" | grep -q InCallActivity && break; sleep 1; done
adb shell dumpsys window | grep -E "isKeyguardShowing|mKeyguardOccluded|isKeyguardOccluded|KeyguardController" | head -4
if waitpill 12; then pass "locked: رسائلي button over the lock-screen call"; else fail "locked: no button over the lock-screen call"; adb shell dumpsys window windows | python3 .github/overlay.py RasailiCallReply; fi
latency locked
sleep 1; shot "locked-1-ringing"
if [ -n "$P" ]; then
  adb shell input tap $P; sleep 3
  if UI has "Got it" 2 >/dev/null 2>&1; then echo "NOTE: system «Viewing full screen» tip appeared"; fail "locked: full-screen tip covers the sheet"; UI tap "Got it" 3; sleep 1; fi
  shot "locked-2-sheet"
  UI has "رفض مع رسالة" 8 && UI has "في الطريق." 3 && pass "locked: reply sheet opens without unlocking" || fail "locked: reply sheet did not open"
  UI tap "في الطريق." 5; sleep 2
fi
callgone 0911222444 && pass "locked: call rejected by رسائلي" || { fail "locked: call still ringing"; adb emu gsm cancel 0911222444; }
nopill 4 && pass "locked: button gone after the reply" || fail "locked: button stayed"
shot "locked-3-after"
check_sent 0911222444 locked
adb logcat -d -s Rasaili | tail -10
adb shell input keyevent KEYCODE_WAKEUP; adb shell locksettings clear --old 1234 >/dev/null 2>&1

[ $FAIL = 0 ] && echo "ALL TESTS PASSED" || { echo "TESTS FAILED"; exit 1; }
