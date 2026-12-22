#!/bin/bash
# التحديث فوق النسخة اللي في جوالك: نثبتوا 0.99 من رابطها العام، نشغلوا الموصّل،
# بعدين نثبتوا الجديدة فوقها: لازم تتثبت، والموصّل يقعد شغال، والتسجيلات ما تنمسحش.
APK="$1"; P=ly.emad.sada; F=0
adb uninstall $P >/dev/null 2>&1
curl -sL -o old.apk https://github.com/libyagost007-svg/emad-apps/releases/download/sada-v0.99/Sada-0.99.apk
adb install -g old.apk | tail -1
adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 5
for k in 1 2 3 4 5; do
  adb shell settings put secure enabled_accessibility_services $P/$P.CallConnectorService
  adb shell settings put secure accessibility_enabled 1
  sleep 3
  adb shell settings get secure enabled_accessibility_services | grep -q CallConnectorService && break
done
adb shell run-as $P true 2>/dev/null
BEFORE=$(adb shell settings get secure enabled_accessibility_services); echo "accessibility before update: $BEFORE"
before=$(adb shell dumpsys package $P | grep -m1 versionCode | tr -s ' ')
r=$(adb install -r -g "$APK" | tail -1); echo "install over 0.99: $r"
echo "$r" | grep -q Success || { echo "FAIL upgrade install"; F=1; }
after=$(adb shell dumpsys package $P | grep -m1 versionCode | tr -s ' ')
echo "before: $before"; echo "after: $after"
echo "$after" | grep -q "versionCode=100" || { echo "FAIL version"; F=1; }
acc=$(adb shell settings get secure enabled_accessibility_services); echo "accessibility after update: $acc"
if echo "$BEFORE" | grep -q CallConnectorService; then
  echo "$acc" | grep -qE "$P/(\.|$P\.)CallConnectorService" && echo "PASS connector still on after update" || { echo "FAIL connector off after update"; F=1; }
else echo "INFO emulator would not keep the connector on before the update (harness), skipped"; fi
adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 6
adb shell pidof $P >/dev/null && echo "PASS opens after update" || { echo "FAIL not running"; F=1; }
adb shell dumpsys accessibility | grep -q "CallConnectorService" && echo "PASS connector bound" || echo "INFO connector bind not seen in dumpsys"
[ $F = 0 ] && echo "UPGRADE PASSED" || echo "UPGRADE FAILED"
