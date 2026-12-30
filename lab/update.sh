# lab/update.sh <old.apk> <new.apk> : the published version is used, then the new file goes over it as on a phone; nothing saved is lost
set -u; P=ly.emad.retry; F=0; export PATH="$ANDROID_HOME/platform-tools:$PATH"
ok() { if [ "$2" = 0 ]; then echo "PASS update.$1"; else echo "FAIL update.$1"; F=1; fi; }
adb root > /dev/null; sleep 4; adb wait-for-device
adb install -g "$1" | tail -1
adb shell am start -W -n $P/.MainActivity > /dev/null; sleep 4; adb shell input keyevent KEYCODE_HOME; sleep 1; adb shell am force-stop $P
D=/data/data/$P/shared_prefs; U=$(adb shell stat -c %u /data/data/$P | tr -d '\r')
cat > s.xml <<'X'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map><int name="interval" value="20" /><int name="max" value="30" /><int name="tries" value="7" /><boolean name="hidden" value="false" /><boolean name="jump" value="true" /><boolean name="paired" value="true" /><string name="pkg">com.android.settings</string><string name="label">Settings</string><string name="busy">رسالة محفوظة</string></map>
X
adb push s.xml $D/s.xml > /dev/null; adb shell chown $U:$U $D/s.xml; adb shell restorecon $D/s.xml
adb shell am start -W -n $P/.MainActivity > /dev/null; sleep 3; adb shell uiautomator dump /sdcard/a.xml > /dev/null; adb pull /sdcard/a.xml old.xml > /dev/null
grep -q "20 ثانية" old.xml; ok "oldVersionShowsTwentySeconds" $?
adb install -r "$2" | tail -1 | tee i.txt; grep -q Success i.txt; ok "installsOverTheOldOne" $?
adb shell dumpsys package $P | grep -E "versionCode|versionName" | head -2
adb shell am start -W -n $P/.MainActivity > /dev/null; sleep 3; adb shell uiautomator dump /sdcard/b.xml > /dev/null; adb pull /sdcard/b.xml new.xml > /dev/null; cp new.xml dev/ ; adb exec-out screencap -p > dev/after-update.png
grep -q "20 ثانية" new.xml; ok "twentyStaysTwenty" $?
grep -q "30 دقيقة" new.xml; ok "longestTimeKept" $?
grep -q 'text="7"' new.xml; ok "triesKept" $?
grep -q "القفز" new.xml; ok "modeKept" $?
adb shell cat $D/s.xml | grep -q "رسالة محفوظة"; ok "wordsKept" $?
adb shell cat $D/s.xml | grep -q 'name="paired" value="true"'; ok "pairingKept" $?
adb logcat -d | grep -A3 "FATAL EXCEPTION" | grep -q "$P" && ok "noCrash" 1 || ok "noCrash" 0
exit $F
