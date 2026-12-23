#!/bin/bash
# يُشغَّل داخل الهاتف الافتراضي في GitHub Actions
set -x
O=$PWD/out; mkdir -p $O; P=ly.emad.mirsal; R=$P.test/androidx.test.runner.AndroidJUnitRunner; I="adb shell am instrument -w -e debug false"
adb root; sleep 4; adb wait-for-device; adb logcat -c
adb shell settings put global hide_error_dialogs 1; adb shell settings put secure anr_show_background 0; adb shell wm size 720x1600; adb shell wm density 280; sleep 40; adb shell input keyevent 4; adb shell input keyevent 3
adb install -r app/build/outputs/apk/debug/app-debug.apk; adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell pm grant $P android.permission.CAMERA
# جهات في التلفون كيف اللي يحطهم أوتلوك (اسم لاتيني من كلمتين، واسم عربي بكلمة وحدة)
add() { adb shell content insert --uri content://com.android.contacts/raw_contacts --bind account_type:n: --bind account_name:n:; ID=$(adb shell content query --uri content://com.android.contacts/raw_contacts --projection _id | tail -1 | grep -oE '_id=[0-9]+' | cut -d= -f2)
  adb shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$ID --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:'$1'"
  adb shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$ID --bind mimetype:s:vnd.android.cursor.item/email_v2 --bind data1:s:$2 --bind data2:i:2"; }
add "Mohamed Salem" m.salem@alwaha.test; add "الخزينة" treasury@alwaha.test
adb shell content query --uri content://com.android.contacts/data/emails --projection display_name:data1 > $O/contacts.txt
# أول حاجة: بلا إذن جهات الاتصال
timeout 600 $I -e class ly.emad.nasikh.EdgeTest#p0_noContactsPermission $R | tee $O/test0.txt
adb shell pm grant $P android.permission.READ_CONTACTS; adb shell am force-stop $P
timeout 2700 $I -e class ly.emad.nasikh.FlowTest $R | tee $O/test.txt
adb shell am force-stop $P
timeout 2700 $I -e class ly.emad.nasikh.EdgeTest -e notClass ly.emad.nasikh.EdgeTest#p0_noContactsPermission $R | tee $O/edge.txt
timeout 2700 $I -e class ly.emad.nasikh.MailTest $R | tee $O/mail.txt
adb pull /sdcard/Android/data/$P/files/shots $O/
adb logcat -d | grep -E "mirsal|nasikh|AndroidRuntime|FATAL|DEBUG  " | tail -200 > $O/logcat.txt
# النسخة النهائية (release) تفتح وما تطيحش
adb uninstall $P.test; adb uninstall $P; adb logcat -c
adb install app/build/outputs/apk/release/app-release.apk && adb shell am start -W -n $P/ly.emad.nasikh.MainActivity; sleep 8; adb exec-out screencap -p > $O/shots/rel_home.png
adb shell pidof $P > $O/rel_alive.txt; adb logcat -d | grep -E "AndroidRuntime|FATAL" | tail -40 > $O/logcat_rel.txt
# بطارية: بعد دقيقة بلا استعمال، التطبيق ما يخدمش في الخلفية
adb shell input keyevent 3; sleep 60; adb shell dumpsys cpuinfo | grep -i mirsal > $O/cpu_idle.txt; adb shell dumpsys jobscheduler | grep $P > $O/jobs_lines.txt; grep -c "JOB #" $O/jobs_lines.txt > $O/jobs.txt; adb shell dumpsys alarm | grep -c $P > $O/alarms.txt; adb shell dumpsys activity services $P | grep -c ServiceRecord > $O/services.txt
exit 0
