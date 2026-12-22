#!/bin/bash
# يشتغل داخل الهاتف الافتراضي في GitHub Actions
set -x
O=$PWD/out; mkdir -p $O; adb root; sleep 4; adb wait-for-device; adb logcat -c
adb shell settings put global hide_error_dialogs 1; adb shell settings put secure anr_show_background 0; adb shell wm size 1080x2340; adb shell wm density 420; sleep 40; adb shell input keyevent 4; adb shell input keyevent 3
adb install -r -g app/build/outputs/apk/debug/app-debug.apk; adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
R=ly.emad.khana.test/androidx.test.runner.AndroidJUnitRunner
timeout 2400 adb shell am instrument -w -e debug false -e class ly.emad.khana.EngineTest $R | tee $O/test.txt
timeout 1500 adb shell am instrument -w -e debug false -e class ly.emad.khana.FlowTest $R | tee $O/flow.txt
F=/sdcard/Android/data/ly.emad.khana/files
adb pull $F/engine $O/; adb pull $F/shots $O/; adb pull "/sdcard/Download/خانة" $O/downloads
adb logcat -d | grep -E "khana|AndroidRuntime|FATAL|tesseract" | tail -250 > $O/logcat.txt
# النسخة النهائية المضغوطة: تنفتح وتنقرا صورة من غير ما تطيح
adb uninstall ly.emad.khana.test; adb uninstall ly.emad.khana; adb logcat -c
adb install app/build/outputs/apk/release/app-release.apk
adb shell am start -W -n ly.emad.khana/.MainActivity; sleep 8; adb exec-out screencap -p > $O/shots/rel_home.png
adb push app/src/androidTest/assets/form_naskh.png /sdcard/Download/rel_form.png; adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/rel_form.png; sleep 4
ID=$(adb shell "content query --uri content://media/external/file --projection _id --where \"_display_name='rel_form.png'\"" | grep -oE "_id=[0-9]+" | head -1 | cut -d= -f2); echo "media id $ID" >> $O/test_rel.txt
adb shell am start -W --grant-read-uri-permission -a android.intent.action.SEND -t image/png --eu android.intent.extra.STREAM content://media/external/file/$ID -n ly.emad.khana/.MainActivity
sleep 40; adb exec-out screencap -p > $O/shots/rel_read.png
adb logcat -d | grep -E "khana|AndroidRuntime|FATAL" | tail -80 > $O/logcat_rel.txt
grep -q "FATAL EXCEPTION" $O/logcat_rel.txt && echo "RELEASE CRASH" >> $O/test.txt
exit 0
