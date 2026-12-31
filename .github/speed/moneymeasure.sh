#!/bin/bash
# moneymeasure.sh <1.22.apk> <الجديدة.apk أو -> <أداة القياس>: نفس البيانات المخترعة، نفس المحاكي، النسختان وراء بعض
export PATH="$ANDROID_HOME/platform-tools:$PATH"
PKG=ly.emad.rasaili
probe() { timeout 1500 adb shell am instrument -w "$@" ly.emad.rasaili.speed/ly.emad.rasaili.SpeedProbe | grep --line-buffered -vE "^INSTRUMENTATION|^$" | tee -a probe.txt; }
ready() {
  for p in READ_CONTACTS READ_PHONE_STATE READ_PHONE_NUMBERS POST_NOTIFICATIONS; do adb shell pm grant $PKG android.permission.$p; done
  adb shell cmd role add-role-holder android.app.role.SMS $PKG 0
  for i in $(seq 1 15); do adb shell cmd role get-role-holders android.app.role.SMS | grep -q $PKG && break; sleep 1; done
}
round() {
  echo "=== $1"; probe -e mode money_micro
  for s in summary summary salary reports lines; do adb shell am force-stop $PKG; sleep 2; probe -e mode money_cold -e screen $s; done
  adb shell am force-stop $PKG; sleep 1; probe -e mode money_ui
  adb shell am force-stop $PKG; sleep 1; probe -e mode money_dump -e name $1
  adb pull /sdcard/Android/data/$PKG/files/dump-$1.txt . >/dev/null 2>&1 || adb pull /data/media/0/Android/data/$PKG/files/dump-$1.txt .
}
: > probe.txt
adb install -r "$1"; adb install -r -t "$3"; ready
adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 5
KIND=money; source "$(dirname "$0")/seed.sh"
adb shell am force-stop $PKG; sleep 2
round old
[ "$2" = - ] && exit 0
adb install -r "$2"; ready; adb shell am force-stop $PKG; sleep 2
round new
diff dump-old.txt dump-new.txt > dump.diff && echo "PASS: every text on every screen is the same in both versions ($(wc -l < dump-new.txt) lines)" || { echo "FAIL: texts differ ($(grep -c '^[<>]' dump.diff) lines)"; head -40 dump.diff; }
