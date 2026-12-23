#!/bin/bash
set -x
O=$PWD/out; mkdir -p $O
adb root; sleep 4; adb wait-for-device; sleep 30; adb shell input keyevent 3
adb install -r -g app/build/outputs/apk/debug/app-debug.apk; adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
timeout 1800 adb shell am instrument -w -e class ly.emad.jalib.LoginProbe,ly.emad.jalib.IgGateTest ly.emad.jalib.test/androidx.test.runner.AndroidJUnitRunner | tee $O/instr.txt
adb pull /sdcard/Android/data/ly.emad.jalib/files/ig $O/; adb pull /sdcard/Android/data/ly.emad.jalib/files/probe $O/
adb logcat -d | grep -E "jalib|AndroidRuntime|FATAL" | tail -200 > $O/logcat.txt
exit 0
