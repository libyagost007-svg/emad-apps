#!/bin/bash
# يُشغَّل داخل الهاتف الافتراضي في GitHub Actions
set -x
O=$PWD/out; mkdir -p $O /tmp/srv
# فيديو تجريبي 12 ثانية بصوت، يقدّمه خادم محلي يصل له الهاتف الافتراضي على 10.0.2.2
ffmpeg -y -loglevel error -f lavfi -i testsrc=size=640x360:rate=25 -f lavfi -i sine=frequency=440:sample_rate=44100 -t 12 -c:v libx264 -pix_fmt yuv420p -c:a aac -b:a 128k /tmp/srv/clip.mp4
ls -la /tmp/srv
S=$PWD/serve.py; (cd /tmp/srv && setsid nohup python3 $S 8080 > $O/http.txt 2>&1 < /dev/null &)
sleep 2; curl -sI http://127.0.0.1:8080/clip.mp4 | head -3
adb root; sleep 4; adb wait-for-device; adb logcat -c
adb shell settings put global hide_error_dialogs 1; adb shell settings put secure anr_show_background 0; adb shell wm size 720x1600; adb shell wm density 280; sleep 40; adb shell input keyevent 4; adb shell input keyevent 3
adb install -r -g app/build/outputs/apk/debug/app-debug.apk; adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell pm grant ly.emad.jalib android.permission.POST_NOTIFICATIONS; adb shell appops set ly.emad.jalib SYSTEM_ALERT_WINDOW allow
timeout 1700 adb shell am instrument -w -e debug false -e notClass ly.emad.jalib.IgGateTest ly.emad.jalib.test/androidx.test.runner.AndroidJUnitRunner | tee $O/test.txt
adb pull /sdcard/Android/data/ly.emad.jalib/files/shots $O/
adb pull /sdcard/Android/data/ly.emad.jalib/files/swipe $O/
adb shell ls -la /sdcard/Movies/جالب /sdcard/Music/جالب > $O/files.txt 2>&1
adb logcat -d | grep -E "jalib|AndroidRuntime|youtubedl|FATAL" | tail -250 > $O/logcat.txt
# النسخة النهائية: تشتغل وتفتح
adb uninstall ly.emad.jalib.test; adb uninstall ly.emad.jalib; adb logcat -c
adb install -g app/build/outputs/apk/release/app-release.apk; adb shell am start -W -n ly.emad.jalib/.MainActivity; sleep 12; adb exec-out screencap -p > $O/shots/rel_home.png
adb logcat -d | grep -E "jalib|AndroidRuntime|FATAL" | tail -60 > $O/logcat_rel.txt
pkill -f "serve.py 8080"
exit 0
