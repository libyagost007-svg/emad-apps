#!/bin/bash
# searchtest.sh <التطبيق.apk> <أداة القياس.apk>: 1.22، البحث بالاسم على مخزن كبير مخترع (40 ألف رسالة و4 آلاف اسم).
# النتائج لازم تطابق قاعدة 1.21 بالحرف، والجواب سريع، وكل حالات «شن يصير لو» تنجح.
export PATH="$ANDROID_HOME/platform-tools:$PATH"
PKG=ly.emad.rasaili; FAIL=0
probe() { timeout 1200 adb shell am instrument -w "$@" ly.emad.rasaili.speed/ly.emad.rasaili.SpeedProbe | grep -vE "^INSTRUMENTATION|^$" | tee -a probe.txt; }
adb install -r "$1" >/dev/null && adb install -r -t "$2" >/dev/null && echo "PASS: install" || { echo "FAIL: install"; exit 1; }
for p in READ_CONTACTS READ_PHONE_STATE READ_PHONE_NUMBERS POST_NOTIFICATIONS; do adb shell pm grant $PKG android.permission.$p; done
adb shell cmd role add-role-holder android.app.role.SMS $PKG 0
for i in $(seq 1 15); do adb shell cmd role get-role-holders android.app.role.SMS | grep -q $PKG && break; sleep 1; done
adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 5
adb logcat -c
: > probe.txt
probe -e mode seed -e contacts "${CONTACTS:-4000}" -e messages "${MESSAGES:-40000}"
probe -e mode cases
adb exec-out screencap -p > shot-search-cases.png
adb shell pm revoke $PKG android.permission.READ_CONTACTS; sleep 2
probe -e mode noperm
adb shell pm grant $PKG android.permission.READ_CONTACTS
for m in seed cases noperm; do grep -q "DONE $m" probe.txt && echo "PASS: $m finished" || { echo "FAIL: $m did not finish"; FAIL=1; }; done
grep -qE "^FAIL|^ERROR" probe.txt && FAIL=1
adb logcat -d | grep -E "FATAL EXCEPTION|ANR in $PKG" -A12 | grep -A12 "$PKG" && { echo "FAIL: crash or freeze in the log"; FAIL=1; }
[ $FAIL = 0 ] && echo "ALL TESTS PASSED" || { echo "SOME TESTS FAILED"; exit 1; }
