#!/bin/bash
# يشتغل داخل الهاتف الافتراضي في GitHub Actions. $1 = engine ولا flow ولا word ولا pic
set -x
PART=${1:-engine}; O=$PWD/out; rm -rf $O; mkdir -p $O/shots; adb root; sleep 4; adb wait-for-device; adb logcat -c
adb shell settings put global hide_error_dialogs 1; adb shell settings put secure anr_show_background 0; adb shell wm size 1080x2340; adb shell wm density 420; sleep 30; adb shell input keyevent 4; adb shell input keyevent 3
adb install -r -g apks/app-debug.apk; adb install -r -g apks/app-debug-androidTest.apk
R=ly.emad.khana.test/androidx.test.runner.AndroidJUnitRunner
F=/sdcard/Android/data/ly.emad.khana/files
if [ "$PART" = engine ]; then
  timeout 600 adb shell am instrument -w -e debug false -e class ly.emad.khana.DiagTest $R | tee $O/diag_run.txt; adb pull $F/diag $O/
  timeout 2400 adb shell am instrument -w -e debug false -e class ly.emad.khana.EngineTest $R | tee $O/test.txt
  adb pull $F/engine $O/
elif [ "$PART" = pic ]; then
  timeout 2400 adb shell am instrument -w -e debug false -e class ly.emad.khana.PdfPagesTest,ly.emad.khana.ToWordTest $R | tee $O/pic.txt
  adb pull $F/pic $O/
elif [ "$PART" = word ]; then
  timeout 1200 adb shell am instrument -w -e debug false -e class ly.emad.khana.WordRenderTest $R | tee $O/word.txt
  adb pull $F/word $O/; cat $O/word/log.txt
  if grep -q "Process crashed" $O/word.txt; then # نبي نعرفوا من قتل العملية: التطبيق نفسه ولا النظام
    adb logcat -d -b crash | tail -40; adb logcat -d -b all | grep -n "ly.emad.khana.*died\|Killing.*ly.emad" ; T=$(adb logcat -d -b all | grep -m1 "Process ly.emad.khana (pid.*died\|Process com.google.android.gms (pid.*died" | cut -c7-14); adb logcat -d -b all | grep " $T" | tail -150; adb shell dmesg | tail -40; adb shell cat /proc/meminfo | head -5
    # سجل الانهيار فاضي = النظام الوهمي قتل العملية (مات معاها غيرها)، مش التطبيق طاح: نعاودوا مرة وحدة بنفس التجارب كاملة
    if ! adb logcat -d -b crash | grep -q "ly.emad.khana"; then echo "== إعادة تجارب Word كاملة"; adb logcat -c; adb shell am force-stop ly.emad.khana; sleep 15; timeout 1200 adb shell am instrument -w -e debug false -e class ly.emad.khana.WordRenderTest $R | tee $O/word.txt; adb pull $F/word $O/; cat $O/word/log.txt; fi
  fi
  # النسخة النهائية المضغوطة (R8): البناء يضيف إليها بابًا للتجربة في هذا الملف وحده، ولا يدخل النسخة المنشورة
  if [ -f apks/app-release-hook.apk ]; then
    adb uninstall ly.emad.khana.test; adb uninstall ly.emad.khana; adb logcat -c; adb install apks/app-release-hook.apk
    adb shell am start -W -n ly.emad.khana/.MainActivity; sleep 5; adb shell am force-stop ly.emad.khana
    adb push app/src/androidTest/assets/word/misc.docx $F/t.docx; adb push app/src/androidTest/assets/pic/invoice.png $F/t.png; adb push app/src/androidTest/assets/pdf/mixed.pdf $F/s.pdf; adb shell chmod 666 $F/t.docx $F/t.png $F/s.pdf
    adb shell am start -W -n ly.emad.khana/.MainActivity --ez w2p true; for i in $(seq 40); do sleep 5; adb logcat -d | grep -q "W2P \(END\|BAD\)" && break; done
    adb logcat -d | grep W2P > $O/release.txt; adb logcat -d | grep -E "AndroidRuntime|FATAL" | head -30 >> $O/release.txt; cat $O/release.txt; adb pull $F/t.pdf $O/word/release.pdf
    adb shell input keyevent KEYCODE_HOME; sleep 20
    { echo "== في الخلفية بعد التحويل"; adb shell top -b -n 1 -o %CPU,ARGS | grep -iE "ly.emad.khana|sandboxed_process" || echo "مش شغّال"; echo "== wakelock"; adb shell dumpsys power | grep -i "ly.emad.khana" || echo "ما فيش"; echo "== ملفات مؤقتة"; adb shell ls /data/data/ly.emad.khana/cache; } >> $O/release.txt 2>&1
    { grep -q "W2P OK 2" $O/release.txt && grep -q "W2P PIC 1" $O/release.txt && grep -q "W2P PDF 3" $O/release.txt; } || echo "RELEASE FAILURES" >> $O/word.txt
  fi
else
  timeout 1500 adb shell am instrument -w -e debug false -e class ly.emad.khana.FlowTest $R | tee $O/flow.txt
  adb pull $F/shots $O/; adb pull "/sdcard/Download/خانة" $O/downloads
  adb logcat -d | grep -E "khana|AndroidRuntime|FATAL|System.err" | tail -300 > $O/logcat_flowtest.txt
  # النسخة النهائية المضغوطة: تنفتح وتنقرا صورة من غير ما تطيح
  adb uninstall ly.emad.khana.test; adb uninstall ly.emad.khana; adb logcat -c
  adb install apks/app-release.apk
  adb shell am start -W -n ly.emad.khana/.MainActivity; sleep 8; adb exec-out screencap -p > $O/shots/rel_home.png
  adb push app/src/androidTest/assets/form_naskh.png /sdcard/Download/rel_form.png; adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/rel_form.png; sleep 4
  ID=$(adb shell "content query --uri content://media/external/file --projection _id --where \"_display_name='rel_form.png'\"" | grep -oE "_id=[0-9]+" | head -1 | cut -d= -f2); echo "media id $ID" >> $O/rel.txt
  adb shell am start -W --grant-read-uri-permission -a android.intent.action.SEND -t image/png --eu android.intent.extra.STREAM content://media/external/file/$ID -n ly.emad.khana/.MainActivity
  sleep 45; adb exec-out screencap -p > $O/shots/rel_read.png
  adb logcat -d | grep -E "khana|AndroidRuntime|FATAL" | tail -80 > $O/logcat_rel.txt
  grep -q "FATAL EXCEPTION" $O/logcat_rel.txt && echo "RELEASE CRASH" >> $O/flow.txt
  # البطارية: بعد ما يتسكّر للخلفية، ما يقعدش يخدم ولا يمسك الهاتف صاحي ولا عنده منبهات ولا مهام
  adb shell input keyevent KEYCODE_HOME; sleep 20
  { echo "== CPU بعد 20 ثانية في الخلفية"; adb shell top -b -n 1 -o %CPU,ARGS | grep -i "ly.emad.khana" || echo "مش شغّال"
    echo "== قفل صحيان (wakelock)"; adb shell dumpsys power | grep -i "ly.emad.khana" || echo "ما فيش"
    echo "== منبهات"; adb shell dumpsys alarm | grep -i "ly.emad.khana" || echo "ما فيش"
    echo "== مهام في الخلفية"; adb shell dumpsys jobscheduler | grep -i "ly.emad.khana" || echo "ما فيش"
    echo "== خدمات"; adb shell dumpsys activity services ly.emad.khana | grep -i "ServiceRecord" || echo "ما فيش"
  } > $O/power.txt 2>&1
  # التنزيل فوق النسخ اللي عند المستخدم: ننزّلوا النسخ المنشورة نفسها من GitHub ونركّبوا الجديدة فوقها
  REL=https://github.com/libyagost007-svg/emad-apps/releases/download
  { for OLD in 1.1 1.4 1.5.2 1.6; do
      adb uninstall ly.emad.khana > /dev/null 2>&1
      curl -sfL -o old.apk "$REL/khana-v$OLD/Khana-$OLD.apk" || { echo "$OLD: ما نزلتش"; continue; }
      echo "== القديمة $OLD: $(adb install old.apk 2>&1 | tail -1)"
      [ $OLD = 1.6 ] || for NEW in 1.6; do curl -sfL -o new.apk "$REL/khana-v$NEW/Khana-$NEW.apk"; echo "   فوقها $NEW المنشورة: $(adb install -r new.apk 2>&1 | tail -1)"; done
      echo "   فوقها المبنية توا: $(adb install -r apks/app-release.apk 2>&1 | tail -1)"
      adb shell dumpsys package ly.emad.khana | grep -E "versionCode|signatures" | head -3
    done; } > $O/upgrade.txt 2>&1
fi
adb logcat -d | grep -E "khana|AndroidRuntime|FATAL|tesseract" | tail -250 > $O/logcat_$PART.txt
adb logcat -d -b crash | tail -80 > $O/crash_$PART.txt; echo "== crash log"; cat $O/crash_$PART.txt; [ -f $O/pic/log.txt ] && cat $O/pic/log.txt
exit 0
