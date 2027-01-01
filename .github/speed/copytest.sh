#!/bin/bash
# copytest.sh <التطبيق.apk> <أداة التجارب.apk>: 1.24، نسخ أي رقم وقت البحث داخل المحادثة، بلمسات حقيقية وأرقام مخترعة.
# يبدا من النسخة المنشورة قبلها، يحدّث فوقها، ويتأكد إن كل شيء قاعد.
export PATH="$ANDROID_HOME/platform-tools:$PATH"
PKG=ly.emad.rasaili; FAIL=0
probe() { timeout 900 adb shell am instrument -w "$@" ly.emad.rasaili.speed/ly.emad.rasaili.SpeedProbe | grep --line-buffered -vE "^INSTRUMENTATION|^$" | tee -a probe.txt; }
: > probe.txt
adb install old/Rasaili-*.apk >/dev/null && adb install -r -t "$2" >/dev/null && echo "PASS: previous release installed" || { echo "FAIL: install"; exit 1; }
for p in READ_CONTACTS READ_PHONE_STATE READ_PHONE_NUMBERS POST_NOTIFICATIONS; do adb shell pm grant $PKG android.permission.$p; done
adb shell cmd role add-role-holder android.app.role.SMS $PKG 0
for i in $(seq 1 15); do adb shell cmd role get-role-holders android.app.role.SMS | grep -q $PKG && break; sleep 1; done
adb root; sleep 3; adb wait-for-device
adb shell device_config put systemui clipboard_overlay_enabled false 2>/dev/null   # معاينة النسخ متاع محاكي جوجل تغطي الأزرار، وسامسونق ما عندهاش
adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 5; adb logcat -c
probe -e mode copy_before
adb install -r "$1" >/dev/null && echo "PASS: update over the previous release" || { echo "FAIL: update"; FAIL=1; }
adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 4
probe -e mode copy_after
# عرض الشاشة زي جوال عادي (385dp): شاشة المحاكي 320dp أضيق من أي جوال جديد. الشاشات الضيقة تتجرب لوحدها تحت
W0=$(adb shell wm density | grep -oE "[0-9]+" | tail -1); adb shell wm density $((W0 * 133 / 160)); sleep 3
probe -e mode copy_cases
adb shell cmd uimode night yes; sleep 2; probe -e mode copy_shots -e name dark; adb shell cmd uimode night no; sleep 2
adb shell settings put system font_scale 1.3; sleep 2; probe -e mode copy_shots -e name bigfont; adb shell settings put system font_scale 1.0; sleep 1
adb shell wm density $((W0 * 115 / 100)); sleep 3; probe -e mode copy_shots -e name narrow; adb shell wm density reset
for n in $(adb shell ls /sdcard/Android/data/$PKG/files | tr -d '\r' | grep '^shot-'); do adb pull "/sdcard/Android/data/$PKG/files/$n" . >/dev/null; done
for m in copy_before copy_after copy_cases copy_shots; do grep -q "DONE $m" probe.txt && echo "PASS: $m finished" || { echo "FAIL: $m did not finish"; FAIL=1; }; done
[ "$(grep -c 'DONE copy_shots' probe.txt)" = 3 ] || { echo "FAIL: a look is missing"; FAIL=1; }
grep -qE "^FAIL|^ERROR" probe.txt && FAIL=1
adb logcat -d | grep -E "FATAL EXCEPTION|ANR in $PKG" -A12 | grep -A12 "$PKG" && { echo "FAIL: crash or freeze in the log"; FAIL=1; }
[ $FAIL = 0 ] && echo "ALL TESTS PASSED" || { echo "SOME TESTS FAILED"; exit 1; }
