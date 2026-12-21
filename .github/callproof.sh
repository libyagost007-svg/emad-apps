#!/bin/bash
# إثبات «رفض مع رسالة» من رسائلي على المحاكي قبل البناء: زر فوق المكالمة الواردة (والجوال مفتوح ومقفول)،
# ورقة الردود، رفض المكالمة من التطبيق، والرد ينبعت بطلب تقرير تسليم ويرجع التقرير.
set -u
APK="$1"; PKG=ly.emad.rasaili; FAIL=0
fail() { echo "FAIL: $*"; FAIL=1; }
pass() { echo "PASS: $*"; }
UI() { python3 .github/ui.py "$@"; }
shot() { adb exec-out screencap -p > "shot-$1.png"; }
API=$(adb shell getprop ro.build.version.sdk | tr -d '\r'); REL=$(adb shell getprop ro.build.version.release | tr -d '\r')
echo "== Android $REL (API $API) =="
adb install -r -g "$APK" && pass "install on Android $REL" || { fail "install"; exit 1; }
adb shell cmd role add-role-holder android.app.role.SMS $PKG 0; sleep 2
for p in READ_CONTACTS READ_PHONE_STATE POST_NOTIFICATIONS READ_CALL_LOG ANSWER_PHONE_CALLS; do adb shell pm grant $PKG android.permission.$p 2>&1 | head -1; done
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
adb shell dumpsys package $PKG | grep -E "READ_CALL_LOG: granted|ANSWER_PHONE_CALLS: granted" | sed 's/^ *//'
adb shell appops get $PKG SYSTEM_ALERT_WINDOW
adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 5
adb shell input keyevent HOME; sleep 2

pill() { adb shell dumpsys window windows | python3 .github/overlay.py RasailiCallReply; }
callgone() { for i in $(seq 1 15); do adb emu gsm list | grep -q "$1" || return 0; sleep 1; done; return 1; }

run_case() {  # $1 رقم المتصل، $2 اسم الحالة، $3 الرد
  adb logcat -c
  adb emu gsm call "$1"
  P=""; for i in $(seq 1 15); do P=$(pill); [ -n "$P" ] && break; sleep 1; done
  sleep 1; shot "$2-1-ringing"
  if [ -z "$P" ]; then
    fail "$2: no رسائلي button over the incoming call"
    adb logcat -d -s Rasaili | tail -12
    adb emu gsm cancel "$1"; sleep 3; return
  fi
  pass "$2: رسائلي button over the incoming call (at $P)"
  adb shell input tap $P; sleep 3
  shot "$2-2-sheet"
  UI has "رفض مع رسالة" 8 && UI has "$3" 3 && pass "$2: reply sheet opens over the call" || fail "$2: reply sheet did not open"
  UI tap "$3" 5; sleep 4
  shot "$2-3-after"
  callgone "$1" && pass "$2: call rejected by رسائلي" || { fail "$2: call still ringing"; adb emu gsm cancel "$1"; }
  [ -z "$(pill)" ] && pass "$2: button gone after the call" || fail "$2: button stayed after the call"
  S=""
  for i in $(seq 1 40); do S=$(adb shell content query --uri content://sms --projection address:body:type:status | grep "$1"); echo "$S" | grep -q "status=0" && break; sleep 1; done
  echo "$S"
  echo "$S" | grep -q "type=2" && pass "$2: reply sent from رسائلي" || fail "$2: reply not sent"
  echo "$S" | grep -q "status=0" && pass "$2: delivery report came back" || fail "$2: no delivery report"
  sleep 2
  adb shell dumpsys notification --noredact | grep -q "تم التسليم" && pass "$2: «تم التسليم» notification" || fail "$2: no delivered notification"
  adb shell content query --uri content://call_log/calls --projection number:type | grep "$1"
  adb logcat -d -s Rasaili | grep -i "call" | tail -8
  adb shell cmd notification cancel_all >/dev/null 2>&1 || true
}

run_case 0911222333 unlocked "سأعاود الاتصال بك."

# الجوال مقفول برقم سري والشاشة طافية
adb shell locksettings set-pin 1234 >/dev/null 2>&1
adb shell input keyevent KEYCODE_SLEEP; sleep 3
run_case 0911222444 locked "في الطريق."
adb shell dumpsys window | grep -E "mKeyguardShowing|isKeyguardShowing|mDreamingLockscreen" | head -3
adb shell input keyevent KEYCODE_WAKEUP; adb shell locksettings clear --old 1234 >/dev/null 2>&1

[ $FAIL = 0 ] && echo "ALL TESTS PASSED" || { echo "TESTS FAILED"; exit 1; }
