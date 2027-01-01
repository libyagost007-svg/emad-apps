# lab/update.sh <old.apk> <new.apk> : 1.1 saves group messages from real notifications, then the new file goes over it as on a phone; nothing saved is lost
set -u; P=ly.emad.zil; F=0; export PATH="$ANDROID_HOME/platform-tools:$PATH"; D=/data/data/$P
ok() { if [ "$2" = 0 ]; then echo "PASS update.$1"; else echo "FAIL update.$1"; F=1; fi; }
q() { adb shell "sqlite3 $D/databases/zil.db \"$1\"" | tr -d '\r'; }
adb root > /dev/null; sleep 4; adb wait-for-device
adb install -g "$1" | tail -1
adb shell am start -W -n $P/.Main > /dev/null; sleep 3; adb shell am force-stop $P
U=$(adb shell stat -c %u $D | tr -d '\r')
cat > z.xml <<'E'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map><set name="testPkgs"><string>com.android.shell</string><string>android</string><string>root</string></set><int name="accMin" value="11" /></map>
E
adb shell mkdir -p $D/shared_prefs; adb push z.xml $D/shared_prefs/zil.xml > /dev/null; adb shell chown -R $U:$U $D/shared_prefs; adb shell restorecon -R $D
adb shell cmd notification allow_listener $P/$P.Listener; sleep 2
adb shell am start -W -n $P/.Main > /dev/null; sleep 4
adb shell "cmd notification post -S messaging --conversation 'غرفة قديمة' --message 'أحمد:رسالة محفوظة من قبل' --message 'نور:والثانية' t1 x" | tail -1; sleep 2
adb shell "cmd notification post -S messaging --conversation 'غرفة مكتومة' --message '📣 ذكرك:سالم المخترع: نص الإشارة القديم' t2 x" | tail -1; sleep 3
adb shell dumpsys notification --noredact | grep -E "NotificationRecord|android.(title|text|conversationTitle|messages|isGroup)|Live notification listeners|zil" | head -40
A=$(q "select count(*) from msg"); echo "messages saved by the old version: $A"; q "select conv,sender,text from msg"
[ "$A" = 3 ]; ok "oldVersionSavedThem" $?
adb install -r "$2" | tail -1 | tee i.txt; grep -q Success i.txt; ok "installsOverTheOldOne" $?
adb shell dumpsys package $P | grep -E "versionCode|versionName" | head -2
adb shell am start -W -n $P/.Main > /dev/null; sleep 6
q "select conv,sender,text,mention from msg order by _id" | tee dev/after.txt
[ "$(q 'select count(*) from msg')" = 3 ]; ok "allKeptNoneRepeated" $?
q "select sender||'='||text||'='||mention from msg where conv like '%مكتومة%'" | grep -q "^سالم المخترع=نص الإشارة القديم=1$"; ok "oldMentionShowsRealSender" $?
q "pragma user_version" | grep -q 2; ok "archiveUpgraded" $?
adb shell cat $D/shared_prefs/zil.xml | grep -q 'accMin" value="11"'; ok "settingsKept" $?
adb shell settings get secure enabled_notification_listeners | grep -q "$P"; ok "permissionKept" $?
adb shell "cmd notification post -S messaging --conversation 'غرفة قديمة' --message 'أحمد:رسالة محفوظة من قبل' --message 'خالد:وصلت بعد التحديث' t3 x" | tail -1; sleep 4
q "select text from msg" | grep -q "وصلت بعد التحديث"; ok "newMessagesArriveAfterUpdate" $?
adb shell uiautomator dump /sdcard/b.xml > /dev/null; adb pull /sdcard/b.xml new.xml > /dev/null; grep -q "غرفة قديمة" new.xml; ok "listShowsTheGroups" $?
adb exec-out screencap -p > dev/after-update.png
adb logcat -d | grep -A3 "FATAL EXCEPTION" | grep -q "$P" && ok "noCrash" 1 || ok "noCrash" 0
exit $F
