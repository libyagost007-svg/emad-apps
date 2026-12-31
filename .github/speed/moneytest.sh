#!/bin/bash
# moneytest.sh <التطبيق.apk> <أداة القياس.apk>: 1.23، صفحات الحسابات والتقارير على مخزن كبير مخترع (40 ألف رسالة، 30 شهراً).
# كل رقم لازم يطابق حساب 1.22، والصفحات تفتح بسرعة، وكل حالات «شن يصير لو» تنجح.
export PATH="$ANDROID_HOME/platform-tools:$PATH"
PKG=ly.emad.rasaili; FAIL=0
probe() { timeout 1200 adb shell am instrument -w "$@" ly.emad.rasaili.speed/ly.emad.rasaili.SpeedProbe | grep --line-buffered -vE "^INSTRUMENTATION|^$" | tee -a probe.txt; }
adb install -r "$1" >/dev/null && adb install -r -t "$2" >/dev/null && echo "PASS: install" || { echo "FAIL: install"; exit 1; }
for p in READ_CONTACTS READ_PHONE_STATE READ_PHONE_NUMBERS POST_NOTIFICATIONS; do adb shell pm grant $PKG android.permission.$p; done
adb shell cmd role add-role-holder android.app.role.SMS $PKG 0
for i in $(seq 1 15); do adb shell cmd role get-role-holders android.app.role.SMS | grep -q $PKG && break; sleep 1; done
adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 5
adb logcat -c
: > probe.txt
KIND=money; source "$(dirname "$0")/seed.sh"
probe -e mode money_cases
crash() { adb logcat -d | grep -E "FATAL EXCEPTION|ANR in $PKG" -A12 | grep -A12 "$PKG" && { echo "FAIL: crash or freeze in the log"; FAIL=1; }; }
# الصفحة مفتوحة ثم التطبيق في الخلفية: ما تبقى أي مراقبة ولا شغل
adb root >/dev/null; sleep 2; adb wait-for-device
adb shell am start -W -n $PKG/.MoreActivity --es screen summary >/dev/null; sleep 6; adb exec-out screencap -p > shot-money-summary.png
UIDN=$(adb shell dumpsys package $PKG | grep -oE "(userId|appId)=[0-9]+" | head -1 | grep -oE "[0-9]+")
seen() { adb shell dumpsys content | tr -d '\r' | awk '/Observer tree/{f=1} f' | grep -E "sms" | grep -cE "uid=$UIDN|pid=$(adb shell pidof $PKG | tr -d '\r') "; }
O1=$(seen); adb shell input keyevent HOME; sleep 3; O0=$(seen)
echo "watching the messages: page open $O1, in the background $O0"
[ "$O1" -ge 1 ] && [ "$O0" = 0 ] && echo "PASS: nothing watches the messages after leaving the page" || { echo "FAIL: message watching (open $O1, background $O0)"; FAIL=1; }
adb shell pm revoke $PKG android.permission.READ_CONTACTS; sleep 2
probe -e mode money_noperm
adb shell pm grant $PKG android.permission.READ_CONTACTS
crash
adb reboot; sleep 5; timeout 300 adb wait-for-device
for i in $(seq 1 100); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 3; done
adb shell input keyevent 82; sleep 12
probe -e mode money_boot
for m in seed money_cases money_noperm money_boot; do grep -q "DONE $m" probe.txt && echo "PASS: $m finished" || { echo "FAIL: $m did not finish"; FAIL=1; }; done
grep -qE "^FAIL|^ERROR" probe.txt && FAIL=1
crash
[ $FAIL = 0 ] && echo "ALL TESTS PASSED" || { echo "SOME TESTS FAILED"; exit 1; }
