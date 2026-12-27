#!/bin/bash
# Installs the app and the trial copy together and runs ci/unified/device.mjs
adb wait-for-device; adb root; sleep 3; adb wait-for-device; adb shell settings put global window_animation_scale 0
for f in manager owner; do adb install -r -g "$(find apks -name "app-$f-debug.apk" | head -1)" || exit 1; done
adb logcat -c; mkdir -p shots/both; adb logcat -v time > shots/both/logcat.txt 2>&1 & LC=$!
node ci/unified/device.mjs app/src/main/assets | tee shots/both/result.txt; R=${PIPESTATUS[0]}
kill $LC; grep -E "FATAL|chromium.*(Error|Uncaught)" shots/both/logcat.txt | tail -20; exit $R
