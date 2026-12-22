#!/bin/bash
# فحص صدى على المحاكي قبل النشر: مكالمة خط وهمية من مودم المحاكي.
# 1) بدون الموصّل: النظام لازم يكتم (يثبت إن الفحص يكشف الكتم فعلاً).
# 2) مع الموصّل: مصدر التعرف على الصوت ما يتكتمش، والتسجيل ينحفظ في المكتبة.
set -u
APK="$1"; PKG=ly.emad.sada; FAIL=0
fail() { echo "FAIL: $*"; FAIL=1; }
pass() { echo "PASS: $*"; }
shot() { adb exec-out screencap -p > "shot-$1.png"; }
API=$(adb shell getprop ro.build.version.sdk | tr -d '\r'); REL=$(adb shell getprop ro.build.version.release | tr -d '\r')
echo "== Android $REL (API $API) =="
adb install -r -g "$APK" | tail -1 | grep -q Success && pass "install" || { fail "install"; exit 1; }
adb shell appops set $PKG RECORD_AUDIO allow
adb shell settings delete secure enabled_accessibility_services >/dev/null 2>&1
adb logcat -c
adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 6
shot "1-first-open"
adb shell dumpsys activity services $PKG | grep -q "MicService" && pass "monitor service running" || fail "monitor service not running"

call() { # $1 number, $2 seconds in call
  adb shell input keyevent HOME; sleep 2
  adb emu gsm call "$1"; sleep 4
  A=no
  for t in 1 2 3 4 5; do
    adb shell input keyevent KEYCODE_CALL; sleep 2
    adb shell dumpsys telecom | grep -q "state=ACTIVE" && { A=yes; break; }
    sleep 2
  done
  echo "   call $1 answered: $A"
  [ $A = yes ] || echo "HARNESS: emulator did not answer call $1"
  shot "call-$1"
  sleep "$2"
  adb emu gsm cancel "$1"; sleep 5
}
diag() { adb logcat -d -s SadaDiag | sed 's/^.*SadaDiag: //'; }

echo "## 0) مكالمة تسخين للمحاكي (ما تنحسبش)"
call 0911222111 3
echo "## 1) مكالمة بدون الموصّل"
adb logcat -c
call 0911222333 8
D=$(diag); echo "$D" | tail -8
echo "$D" | grep -q "مكتوم=true" && pass "without connector: Android silences the recording (control case)" || fail "control case: no silenced=true seen"

echo "## 2) تفعيل الموصّل (خدمة الإتاحة)"
adb logcat -c
adb shell settings put secure enabled_accessibility_services $PKG/$PKG.CallConnectorService
adb shell settings put secure accessibility_enabled 1
for i in $(seq 1 20); do diag | grep -q "خدمة الإتاحة مفعّلة" && break; sleep 1; done
diag | grep -q "خدمة الإتاحة مفعّلة" && pass "connector bound" || fail "connector not bound"
sleep 3
NOTI=$(adb shell dumpsys notification --noredact | grep -c "NotificationRecord.*pkg=$PKG")
[ "$NOTI" = 0 ] && pass "no Sada notification once the connector is on" || fail "Sada still shows $NOTI notification(s)"

echo "## 3) مكالمة خط مع الموصّل"
adb logcat -c
call 0911222444 10
D=$(diag); echo "$D" | tail -10
echo "$D" | grep -q "الموصّل=مفعّل" && pass "line call used Cube method with connector on" || fail "connector not seen at call start"
echo "$D" | grep -q "نجح على المصدر 6" && pass "recording opened on VOICE_RECOGNITION" || fail "VOICE_RECOGNITION not opened"
echo "$D" | grep -q "مصدر=6 مكتوم=false" && pass "Android did NOT silence the line-call recording" || fail "recording silenced during the call"
echo "$D" | grep -q "انحفظ في المكتبة" && pass "recording saved to the library" || fail "recording not saved"

echo "## 3ب) التطبيق في الخلفية دقيقة ونص بدون إشعار، المراقبة لازم تقعد شغالة"
adb shell input keyevent HOME; sleep 80
adb shell dumpsys activity services $PKG | grep -q "MicService" && pass "monitoring survives in background without a notification" || fail "monitoring stopped in background"
NOTI=$(adb shell dumpsys notification --noredact | grep -c "NotificationRecord.*pkg=$PKG")
[ "$NOTI" = 0 ] && pass "still no notification in background" || fail "notification appeared in background"
echo "## 4) مكالمة ثانية من رقم محفوظ (يتأكد إنه يكرر بروحه ويحط اسم جهة الاتصال)"
adb shell content insert --uri content://com.android.contacts/raw_contacts --bind account_type:s: --bind account_name:s: >/dev/null 2>&1
RID=$(adb shell content query --uri content://com.android.contacts/raw_contacts --projection _id | tr -d '\r' | grep -o '_id=[0-9]*' | tail -1 | cut -d= -f2)
adb shell content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$RID --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:KhaledSharif >/dev/null 2>&1
adb shell content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$RID --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:0911222555 --bind data2:i:2 >/dev/null 2>&1
adb logcat -c
call 0911222555 6
D=$(diag); echo "$D" | grep -q "مصدر=6 مكتوم=false" && pass "second call also not silenced" || fail "second call silenced"
echo "$D" | grep -q "انحفظ في المكتبة" && pass "second recording saved" || fail "second recording not saved"

echo "## 5) مكالمة صادرة: رنين 7 ثواني وبعدين الطرف الثاني يرد ويحكي 6 ثواني"
adb logcat -c
adb shell input keyevent HOME; sleep 1
adb shell am start -a android.intent.action.CALL -d tel:0911222777 >/dev/null
sleep 7
shot "out-ringing"
adb emu gsm accept 0911222777
sleep 6
shot "out-answered"
adb emu gsm cancel 0911222777; sleep 7
D=$(diag); echo "$D" | grep -E "رد|انحفظ|انتهى|خط" | tail -10
echo "$D" | grep -q "رد الطرف الثاني" && pass "outgoing: answer moment detected from the call timer" || fail "outgoing: answer moment not detected"
CUT=$(echo "$D" | grep -o "قصّيت الرنين [0-9]*" | grep -o "[0-9]*$" | tail -1)
KEPT=$(echo "$D" | grep "قصّيت الرنين" | grep -o "← [0-9]*" | grep -o "[0-9]*$" | tail -1)
echo "   ringing removed=${CUT:-?}ms kept=${KEPT:-?}ms"
[ -n "$CUT" ] && [ "$CUT" -ge 4000 ] && pass "outgoing: ringing removed from the start" || fail "outgoing: ringing not removed"
[ -n "$KEPT" ] && [ "$KEPT" -ge 4500 ] && [ "$KEPT" -le 10000 ] && pass "outgoing: recording starts at the answer" || fail "outgoing: kept length wrong"

echo "## 6) مكالمة صادرة ما ردّوش عليها: ما تنحفظش رنين فاضي"
adb logcat -c
adb shell am start -a android.intent.action.CALL -d tel:0911222888 >/dev/null
sleep 8
adb emu gsm cancel 0911222888; sleep 6
D=$(diag); echo "$D" | grep -E "رد|انحفظ" | tail -4
echo "$D" | grep -q "ما تمّش الرد عليها" && pass "unanswered outgoing call not kept" || fail "unanswered outgoing call kept as a recording"

adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 4
shot "2-library"
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; UIX=$(adb shell cat /sdcard/ui.xml)
echo "$UIX" | grep -q "تفعيل التقاط صوت المكالمة" && fail "connector dialog still shown after enabling" || pass "connector dialog gone once enabled"
echo "$UIX" | grep -q "0911222444" && pass "line recording listed in the library" || fail "recording not listed in the library"
echo "$UIX" | grep -q "KhaledSharif" && pass "recording named by contact name" || fail "contact name not shown for saved number"
adb logcat -d | grep -E "FATAL EXCEPTION|AndroidRuntime" -A3 | grep -q "$PKG" && fail "app crashed" || pass "no crash"

[ $FAIL = 0 ] && echo "ALL TESTS PASSED" || { echo "TESTS FAILED"; exit 1; }
