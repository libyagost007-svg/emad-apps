# lab/widget.sh : muted groups from the WhatsApp widget, with an invented stand-in. Also: no WhatsApp, reboot, WhatsApp updated, app updated, signed out, WhatsApp removed
set -u; A=ly.emad.zil; W=com.whatsapp; F=0; export PATH="$ANDROID_HOME/platform-tools:$PATH"; DB=/data/data/$A/databases/zil.db
ok() { if [ "$2" = 0 ]; then echo "PASS widget.$1"; else echo "FAIL widget.$1"; F=1; fi; }
t() { timeout $2 adb shell am instrument -w -r -e class $A.$1 $A.test/androidx.test.runner.AndroidJUnitRunner > dev/inst-$1.txt 2>&1 || { echo "TIME UP in $(grep 'test=' dev/inst-$1.txt | tail -1)" | tee -a dev/inst-$1.txt; adb root > /dev/null; sleep 3; adb shell "debuggerd -j \$(pidof $A)" > dev/stuck-$1.txt 2>&1; grep -B2 -A45 -E '"main"|Instr:|pool-' dev/stuck-$1.txt | head -150; adb exec-out screencap -p > dev/stuck-$1.png; }; python3 .github/tools/inst-summary.py dev/inst-$1.txt || F=1; }
say() { adb shell "am broadcast -f 0x10000020 -a stub.CMD -n $W/.Cmd --es op add --es g 'غرفة بعد التشغيل' --es s '~ أحمد' --es t '$1' --es h '$(adb shell date '+%H:%M' | tr -d '\r')'" | grep -o "result=.*"; }
saved() { for i in $(seq 1 ${2:-70}); do adb shell "sqlite3 $DB \"select count(*) from msg where text='$1'\"" | tr -d '\r' | grep -qx 1 && { echo "  saved after $i s"; return 0; }; sleep 1; done; adb shell "sqlite3 $DB \"select conv,text,w from msg order by _id desc limit 5\""; adb logcat -d | grep -E " Zil |AndroidRuntime" | tail -12; return 1; }
other() { adb shell "su shell cmd notification post -t 'تطبيق آخر' other$RANDOM 'إشعار لا علاقة له بواتساب'" > /dev/null; }
# اندرويد 17 يجمّد تطبيق الخلفية: الرسالة تصل مع اول اشعار من اي تطبيق، ولا تضيع
arrives() { if saved "$1" 25; then echo "HOW $2: live"; ok "$2" 0; return; fi; adb logcat -d | grep -E "freezing [0-9]+ $A" | tail -1; other; if saved "$1" 40; then echo "HOW $2: with the next notification of any app"; ok "$2" 0; else ok "$2" 1; adb shell am start -W -n $A/.Main > /dev/null; saved "$1" 40 && echo "HOW $2: only on opening"; adb shell input keyevent KEYCODE_HOME; fi; }
up() { adb wait-for-device; for i in $(seq 1 120); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 2; done; adb root > /dev/null; sleep 5; adb wait-for-device; adb shell settings put global hide_error_dialogs 1; adb shell wm dismiss-keyguard; sleep 12; }
adb install -r -g a/app-debug.apk; adb install -r -g a/app-debug-androidTest.apk
for s in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $s 0; done
for i in $(seq 1 25); do l=$(adb shell cat /proc/loadavg | cut -d. -f1); [ "${l:-9}" -lt 4 ] && break; sleep 4; done
t NoWhatsAppTest 180
adb install -r a/wastub-debug.apk; sleep 2
t WidgetTest 1000
timeout 90 adb pull /sdcard/Android/data/$A/files dev/ | tail -1
adb logcat -d | grep ZILTEST | sed 's/.*ZILTEST *: //' | tail -80
adb logcat -d -b crash | grep -A4 "Process: $A" | head -20
adb reboot; sleep 8; up; (adb logcat -v threadtime >> dev/logcat.txt 2>&1 &)
say 'بعد إعادة التشغيل'; arrives 'بعد إعادة التشغيل' afterRebootWithoutOpeningTheApp
adb install -r a/wastub-debug.apk; sleep 6; say 'بعد تحديث واتساب'; arrives 'بعد تحديث واتساب' afterWhatsAppUpdate
adb install -r -g a/app-debug.apk; sleep 8; say 'بعد تحديث ظِل'; arrives 'بعد تحديث ظِل' afterAppUpdate
adb shell pm clear $W; sleep 4; say 'بعد تسجيل دخول جديد'; arrives 'بعد تسجيل دخول جديد' afterSigningInAgain
sleep 50; say 'بعد سكون طويل'; arrives 'بعد سكون طويل' afterLongQuiet
[ "$(adb shell "sqlite3 $DB \"select count(*) from msg where conv='غرفة بعد التشغيل'\"" | tr -d '\r')" = 5 ]; ok "nothingRepeatedOrLost" $?
adb uninstall $W; sleep 4; adb shell am start -W -n $A/.Main > /dev/null; sleep 5
adb shell uiautomator dump /sdcard/b.xml > /dev/null; adb pull /sdcard/b.xml dev/gone.xml > /dev/null; grep -q "واتساب غير مثبّت" dev/gone.xml; ok "whatsAppRemovedIsSaid" $?
adb exec-out screencap -p > dev/whatsapp-removed.png
adb logcat -d -b crash | grep -q "Process: $A" && { adb logcat -d -b crash | grep -A12 "Process: $A" | head -40; ok "noCrash" 1; } || ok "noCrash" 0
exit $F
