#!/bin/bash
# يُشغَّل داخل الهاتف الافتراضي في GitHub Actions
set -x
O=$PWD/out; adb root; sleep 4; adb wait-for-device; adb logcat -c
adb shell settings put global hide_error_dialogs 1; adb shell settings put secure anr_show_background 0; adb shell wm size 720x1600; adb shell wm density 280; sleep 45; adb shell input keyevent 4; adb shell input keyevent 3
adb install -r app/build/outputs/apk/debug/app-debug.apk; adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
# التقسيم على أكثر من محاكي في نفس الوقت: SHARDS = عدد الأجزاء، SHARD = رقم الجزء. حالات EdgeTest والنسخة النهائية على الجزء 0 بس.
SH=""; if [ -n "${SHARDS:-}" ]; then adb shell am instrument -w -r -e log true -e notClass ly.emad.nasikh.EdgeTest ly.emad.nasikh.test/androidx.test.runner.AndroidJUnitRunner > $O/dry.txt; SH="-e class $(python3 .github/shard.py $O/dry.txt $SHARDS ${SHARD:-0})"; fi; S0=yes; [ -n "${SHARDS:-}" ] && [ "${SHARD:-0}" != 0 ] && S0=no
ONLY=$(cat ci_only.txt 2>/dev/null); if [ -n "$ONLY" ]; then timeout 2700 adb shell am instrument -w -e debug false -e class $ONLY ly.emad.nasikh.test/androidx.test.runner.AndroidJUnitRunner | tee $O/test.txt; else
timeout 2400 adb shell am instrument -w -e debug false -e notClass ly.emad.nasikh.EdgeTest $SH ly.emad.nasikh.test/androidx.test.runner.AndroidJUnitRunner | tee $O/test.txt; fi
if [ $S0 = yes ]; then
# حالات من خارج التطبيق: ذاكرة مليانة، وسكّير بالغصب أثناء المعالجة
I="adb shell am instrument -w -e debug false -e class"; R=ly.emad.nasikh.test/androidx.test.runner.AndroidJUnitRunner
timeout 600 $I ly.emad.nasikh.EdgeTest#prepLowStorage $R | tee $O/edge.txt
FREE=$(adb shell df -k /data | tail -1 | awk '{print $4}'); adb shell fallocate -l $(( (FREE - 6000) * 1024 )) /data/local/tmp/fill; adb shell df -h /data >> $O/edge.txt
timeout 600 $I ly.emad.nasikh.EdgeTest#e1_lowStorage $R | tee -a $O/edge.txt
adb shell rm -f /data/local/tmp/fill; adb shell df -h /data >> $O/edge.txt
timeout 600 $I ly.emad.nasikh.EdgeTest#prepResume $R | tee -a $O/edge.txt
adb shell am force-stop ly.emad.nasikh; sleep 2
timeout 600 $I ly.emad.nasikh.EdgeTest#e2_resumeAfterKill $R | tee -a $O/edge.txt
fi
adb pull /sdcard/Android/data/ly.emad.nasikh/files/shots $O/; adb pull /sdcard/Android/data/ly.emad.nasikh/files/fillshots $O/; adb pull /sdcard/Android/data/ly.emad.nasikh/files/scen $O/; adb pull /sdcard/Download $O/saved
adb logcat -d | grep -E "nasikh|AndroidRuntime|DEBUG  " | tail -150 > $O/logcat.txt
if [ $S0 = yes ]; then
# النسخة النهائية المضغوطة مع كاميرا المحاكي الحقيقية
adb uninstall ly.emad.nasikh.test; adb uninstall ly.emad.nasikh; adb logcat -c
adb install app/build/outputs/apk/release/app-release.apk; adb shell pm grant ly.emad.nasikh android.permission.CAMERA
adb shell am start -W -n ly.emad.nasikh/.MainActivity; sleep 10
S=($(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1 | tr x ' ')); X=$((S[0]/2))
# زر «مسح مستند» من شجرة الشاشة (مكانه تغيّر بعد شريط التبويبات)
adb shell uiautomator dump /sdcard/u.xml > /dev/null; B=($(adb shell cat /sdcard/u.xml | grep -o 'text="مسح مستند"[^>]*bounds="[^"]*"' | grep -oE 'bounds="[^"]*"' | head -1 | grep -oE '[0-9]+')); echo "scan bounds ${B[*]}" > $O/rel_tap.txt
if [ ${#B[@]} -eq 4 ]; then adb shell input tap $(( (B[0]+B[2])/2 )) $(( (B[1]+B[3])/2 )); else adb shell input tap $((S[0]*62/100)) $((S[1]*64/100)); fi; sleep 12; adb exec-out screencap -p > $O/shots/rel_cam.png
# من 2.4: الأزرار تنضغط باسمها من شجرة الشاشة (زر التصوير طلع فوق زر «تلقائي / يدوي»، وبعد الصورة يظهر السؤال)
tapt() { adb shell uiautomator dump /sdcard/u.xml > /dev/null; local B=($(adb shell cat /sdcard/u.xml | grep -oE "(text|content-desc)=\"$1\"[^>]*bounds=\"[^\"]*\"" | grep -oE 'bounds="[^"]*"' | head -1 | grep -oE '[0-9]+')); echo "$1: ${B[*]}" >> $O/rel_tap.txt; [ ${#B[@]} -eq 4 ] && adb shell input tap $(( (B[0]+B[2])/2 )) $(( (B[1]+B[3])/2 )); }
tapt "التقاط"; sleep 14; adb exec-out screencap -p > $O/shots/rel_shot.png
tapt "إنهاء وحفظ"; sleep 12; adb exec-out screencap -p > $O/shots/rel_doc.png
tapt "حفظ"; sleep 5; adb exec-out screencap -p > $O/shots/rel_save.png; adb shell ls -la /sdcard/Download /sdcard/Download/* > $O/rel_files.txt
# النسخة النهائية: تبويب «صلاحية وثائق» و«كَرت»
adb shell am start -W --activity-clear-top --activity-single-top -n ly.emad.nasikh/.MainActivity --ei tab 1; sleep 4; adb exec-out screencap -p > $O/shots/rel_muhla.png
adb shell am start -W --activity-clear-top --activity-single-top -n ly.emad.nasikh/.MainActivity --ei tab 2; sleep 4; adb exec-out screencap -p > $O/shots/rel_kart.png
adb logcat -d | grep -E "nasikh|AndroidRuntime|FATAL" | tail -80 > $O/logcat_rel.txt
fi
exit 0
