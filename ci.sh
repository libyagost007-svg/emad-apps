#!/bin/bash
# يُشغَّل داخل الهاتف الافتراضي في GitHub Actions
set -x
O=$PWD/out; adb root; sleep 4; adb wait-for-device; adb logcat -c
adb shell settings put global hide_error_dialogs 1; adb shell settings put secure anr_show_background 0; adb shell wm size 720x1600; adb shell wm density 280; sleep 45; adb shell input keyevent 4; adb shell input keyevent 3
adb install -r app/build/outputs/apk/debug/app-debug.apk; adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
timeout 1500 adb shell am instrument -w -e debug false ly.emad.nasikh.test/androidx.test.runner.AndroidJUnitRunner | tee $O/test.txt
adb pull /sdcard/Android/data/ly.emad.nasikh/files/shots $O/; adb pull /sdcard/Android/data/ly.emad.nasikh/files/fillshots $O/; adb pull /sdcard/Download $O/saved
adb logcat -d | grep -E "nasikh|AndroidRuntime|DEBUG  " | tail -150 > $O/logcat.txt
# النسخة النهائية المضغوطة مع كاميرا المحاكي الحقيقية
adb uninstall ly.emad.nasikh.test; adb uninstall ly.emad.nasikh; adb logcat -c
adb install app/build/outputs/apk/release/app-release.apk; adb shell pm grant ly.emad.nasikh android.permission.CAMERA
adb shell am start -W -n ly.emad.nasikh/.MainActivity; sleep 10
S=($(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1 | tr x ' ')); X=$((S[0]/2)); adb shell input tap $((S[0]*62/100)) $((S[1]*72/100)); sleep 12; adb exec-out screencap -p > $O/shots/rel_cam.png
adb shell input tap $X $((S[1]*92/100)); sleep 14; adb exec-out screencap -p > $O/shots/rel_shot.png
adb shell input tap $((S[0]*16/100)) $((S[1]*92/100)); sleep 12; adb exec-out screencap -p > $O/shots/rel_doc.png
adb shell input tap $((S[0]*72/100)) $((S[1]*92/100)); sleep 5; adb exec-out screencap -p > $O/shots/rel_save.png; adb shell ls -la /sdcard/Download /sdcard/Download/* > $O/rel_files.txt
adb logcat -d | grep -E "nasikh|AndroidRuntime|FATAL" | tail -80 > $O/logcat_rel.txt
exit 0
