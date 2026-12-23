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

endcall() { adb emu gsm cancel "$1" >/dev/null 2>&1; sleep 1; adb shell dumpsys telecom | grep -q "state=ACTIVE\|state=DIALING" && adb shell input keyevent KEYCODE_ENDCALL; sleep 1; adb shell dumpsys telecom | grep -q "state=ACTIVE\|state=DIALING" && adb shell input keyevent KEYCODE_ENDCALL; true; }

echo "## 5) مكالمة صادرة: فيه رنين قبل ما يرد الطرف الثاني (مودم المحاكي يرد بروحه بعد كم ثانية)"
adb logcat -c
adb shell input keyevent HOME; sleep 1
adb shell am start -a android.intent.action.CALL -d tel:0911222777 >/dev/null
sleep 1; adb emu gsm list
sleep 9
shot "out-talking"
adb emu gsm list
endcall 0911222777
sleep 8
D=$(diag); echo "$D" | grep -E "رد|انحفظ|انتهى" | tail -16
echo "$D" | grep -q "رد الطرف الثاني" && pass "outgoing: answer moment seen on the call screen" || echo "INFO: call timer not read on this emulator (call log used instead)"
CUT=$(echo "$D" | grep -o "قصّيت الرنين [0-9]*" | grep -o "[0-9]*$" | tail -1)
KEPT=$(echo "$D" | grep "قصّيت الرنين" | grep -o "← [0-9]*" | grep -o "[0-9]*$" | tail -1)
TALK=$(echo "$D" | grep -o "مدة الكلام [0-9]*" | grep -o "[0-9]*$" | tail -1)
echo "   ringing removed=${CUT:-?}ms kept=${KEPT:-?}ms talk(call log)=${TALK:-?}ms"
[ -n "$CUT" ] && [ "$CUT" -ge 800 ] && pass "outgoing: ringing removed from the start" || fail "outgoing: ringing not removed"
if [ -n "$KEPT" ] && [ -n "$TALK" ] && [ "$KEPT" -ge $((TALK - 1500)) ] && [ "$KEPT" -le $((TALK + 2500)) ]; then pass "outgoing: recording matches the talk time from the call log"; else fail "outgoing: kept ${KEPT:-?} vs talk ${TALK:-?}"; fi

echo "## 6) مكالمة صادرة الخط مشغول (ما ردّوش): ما تنحفظش رنين فاضي"
adb logcat -c
adb shell am start -a android.intent.action.CALL -d tel:0911222888 >/dev/null
sleep 1
adb emu gsm busy 0911222888
sleep 3
endcall 0911222888
sleep 8
D=$(diag); echo "$D" | grep -E "رد|انحفظ" | tail -6
if echo "$D" | grep -q "مدة الكلام 0مل"; then
  echo "$D" | grep -q "ما تمّش الرد عليها" && pass "unanswered outgoing call not kept" || fail "unanswered outgoing call kept as a recording"
else
  echo "INFO: emulator connected the call before 'busy' (talk>0) — unanswered case covered by the call-log rule"
fi

echo "## 7) رقم خدمة (120) والشبكة ما حسبتهاش مردود عليها: التسجيل ينحفظ كامل"
adb logcat -c
adb shell am start -a android.intent.action.CALL -d tel:120 >/dev/null
sleep 1
adb emu gsm busy 120
sleep 3
endcall 120
sleep 8
D=$(diag); echo "$D" | grep -E "رد|انحفظ|خدمة" | tail -6
echo "$D" | grep -q "رقم خدمة" && echo "$D" | grep -q "انحفظ في المكتبة" && ! echo "$D" | grep -q "ما تمّش الرد عليها" && pass "service number 120 kept even with zero talk time" || fail "service number 120 recording dropped"

adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 4
shot "2-library"
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; UIX=$(adb shell cat /sdcard/ui.xml)
echo "$UIX" | grep -q "تفعيل التقاط صوت المكالمة" && fail "connector dialog still shown after enabling" || pass "connector dialog gone once enabled"
# مكالمة 120 زادت سطر فوق، فالتسجيلات القديمة ممكن تنزل تحت الشاشة: نمرّروا القائمة لو ما بانتش
if ! echo "$UIX" | grep -q "KhaledSharif" || ! echo "$UIX" | grep -q "0911222444"; then
  adb shell input swipe 160 560 160 200 400; sleep 1
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; UIX="$UIX$(adb shell cat /sdcard/ui.xml)"
fi
echo "$UIX" | grep -q "0911222444" && pass "line recording listed in the library" || fail "recording not listed in the library"
echo "$UIX" | grep -q "120" && pass "service-number recording listed in the library" || fail "120 recording not listed"
echo "$UIX" | grep -q "KhaledSharif" && pass "recording named by contact name" || fail "contact name not shown for saved number"
SIMD=$(echo "$UIX" | grep -o 'content-desc="sim:[^"]*"' | head -3)
[ -n "$SIMD" ] && pass "SIM line shown on line calls: $SIMD" || echo "INFO: no SIM shown on the emulator's line call (call log account: $(adb shell content query --uri content://call_log/calls --projection subscription_id | head -2 | tr -d '\r'))"
adb logcat -d -s SadaDiag | grep -E "شريحة|اسم" | tail -6
CR=$(adb logcat -d -b crash 2>/dev/null; adb logcat -d | grep -E "FATAL EXCEPTION|Fatal signal" -A30)
if echo "$CR" | grep -q "Process: $PKG\|>>> $PKG\|pid.*$PKG"; then echo "$CR" | grep -E "FATAL|Process|Exception|Caused|at ly\.emad|Fatal signal|backtrace|#0[0-9]" | head -40; fail "app crashed"; else pass "no crash"; fi

[ $FAIL = 0 ] && echo "ALL TESTS PASSED" || { echo "TESTS FAILED"; exit 1; }
