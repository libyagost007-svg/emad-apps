#!/bin/bash
# measure.sh <القديمة> <الجديدة> <أداة القياس>: نفس البيانات المخترعة، القياس على النسختين
export PATH="$ANDROID_HOME/platform-tools:$PATH"
PKG=ly.emad.rasaili
probe() { timeout 1500 adb shell am instrument -w "$@" ly.emad.rasaili.speed/ly.emad.rasaili.SpeedProbe | grep --line-buffered -vE "^INSTRUMENTATION|^$"; }
ready() {
  for p in READ_CONTACTS READ_PHONE_STATE READ_PHONE_NUMBERS POST_NOTIFICATIONS; do adb shell pm grant $PKG android.permission.$p; done
  adb shell cmd role add-role-holder android.app.role.SMS $PKG 0
  for i in $(seq 1 15); do adb shell cmd role get-role-holders android.app.role.SMS | grep -q $PKG && break; sleep 1; done
}
adb install -r "$1"; adb install -r -t "$3"; ready
adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 5
source "$(dirname "$0")/seed.sh"
echo "=== OLD"; probe -e mode micro; probe -e mode ui
adb install -r "$2"; ready
echo "=== NEW"; probe -e mode ui
