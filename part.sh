#!/bin/bash
# جزء من الاختبارات في هاتف افتراضي خاص بيه، بالتوازي مع ci.sh: part.sh <صنف الاختبار> <مجلد الصور>
set -x
CLS=$1; DIR=$2; O=$PWD/out; mkdir -p $O
./media.sh
S=$PWD/serve.py; (cd /tmp/srv && setsid nohup python3 $S 8080 > $O/http.txt 2>&1 < /dev/null &)
adb root; sleep 4; adb wait-for-device; adb logcat -c
adb shell settings put global hide_error_dialogs 1; adb shell settings put secure anr_show_background 0; adb shell wm size 720x1600; adb shell wm density 280; sleep 30; adb shell input keyevent 4; adb shell input keyevent 3
if [ "$CLS" = "StatusTest" ]; then
  # حالات واتساب في نفس مكانها الحقيقي في الجوال (صورتين وفيديو، وملف .nomedia زي واتساب)
  D=/sdcard/Android/media/com.whatsapp/WhatsApp/Media/.Statuses
  ffmpeg -y -loglevel error -f lavfi -i "color=c=0x25D366:size=720x1280" -frames:v 1 /tmp/s1.jpg
  ffmpeg -y -loglevel error -f lavfi -i "color=c=0x128C7E:size=720x1280" -frames:v 1 /tmp/s2.jpg
  adb shell mkdir -p $D; adb push /tmp/s1.jpg $D/s1.jpg; adb push /tmp/s2.jpg $D/s2.jpg; adb push /tmp/srv/clip.mp4 $D/s3.mp4; adb shell touch $D/.nomedia
  adb shell ls -la $D
fi
if [ "$CLS" = "LoginTest" ]; then
  # نت بطيء زي نت المستخدم لما الصفحة طلعت بيضا (13 لين 46 ك.ب في الثانية)
  # تبطيء من داخل الهاتف الافتراضي لحوالي 30 ك.ب في الثانية (تبطيء المحاكي العادي ما يأثرش)
  ./throttle.sh 240
fi
adb install -r -g app/build/outputs/apk/debug/app-debug.apk; adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell pm grant ly.emad.jalib android.permission.POST_NOTIFICATIONS; adb shell appops set ly.emad.jalib SYSTEM_ALERT_WINDOW allow
timeout 1500 adb shell am instrument -w -e debug false -e class ly.emad.jalib.$CLS ly.emad.jalib.test/androidx.test.runner.AndroidJUnitRunner | tee $O/test.txt
adb pull /sdcard/Android/data/ly.emad.jalib/files/$DIR $O/
adb logcat -d | grep -E "jalib|AndroidRuntime|FATAL" | tail -150 > $O/logcat.txt
pkill -f "serve.py 8080"
exit 0
