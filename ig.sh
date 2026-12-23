#!/bin/bash
# اختبارات ريلز إنستقرام المقيّدة، في هاتف افتراضي ثاني بالتوازي مع ci.sh
set -x
O=$PWD/out; mkdir -p $O
adb root; sleep 4; adb wait-for-device; adb logcat -c
adb shell settings put global hide_error_dialogs 1; adb shell wm size 720x1600; adb shell wm density 280; sleep 30; adb shell input keyevent 3
adb install -r -g app/build/outputs/apk/debug/app-debug.apk; adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell pm grant ly.emad.jalib android.permission.POST_NOTIFICATIONS
timeout 1500 adb shell am instrument -w -e debug false -e class ly.emad.jalib.IgGateTest ly.emad.jalib.test/androidx.test.runner.AndroidJUnitRunner | tee $O/ig-test.txt
adb pull /sdcard/Android/data/ly.emad.jalib/files/ig $O/
adb logcat -d | grep -E "jalib|AndroidRuntime|FATAL" | tail -150 > $O/ig-logcat.txt
exit 0
