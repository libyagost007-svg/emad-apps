#!/bin/bash
# يشتغل داخل الهاتف الافتراضي في GitHub Actions. ما فيش أي رسالة أو اتصال حقيقي: المحاكي معزول.
set -x
O=$PWD/out; mkdir -p $O/shots; P=ly.emad.cards
adb root; sleep 4; adb wait-for-device; adb logcat -c
adb shell settings put global hide_error_dialogs 1; adb shell settings put secure anr_show_background 0
sleep 40; adb shell input keyevent 82; adb shell input keyevent 3
adb install -r app/build/outputs/apk/debug/app-debug.apk || exit 1
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk || exit 1
: > $O/test.txt
run() { # يشغّل دالة اختبار وحدة ويسجل النتيجة
  echo "=== $1" >> $O/test.txt
  timeout 240 adb shell am instrument -w -e class $P.JisrTest#$1 $P.test/androidx.test.runner.AndroidJUnitRunner >> $O/test.txt 2>&1
  adb logcat -d | grep -E "AndroidRuntime|FATAL|$P" | tail -40 > $O/logcat_$1.txt; adb logcat -c
}
# أول فتح بدون أذونات
for t in a1_welcomeAndEnter a3_buyWithoutSmsPermission a4_buyDeniedTwiceShowsGuide a5_pinDialogEyeToggles a7_backFromEverywhere; do run $t; done
# أذونات ممنوحة (زي ما يمنحها المستخدم)
for perm in SEND_SMS RECEIVE_SMS READ_PHONE_STATE CALL_PHONE POST_NOTIFICATIONS; do adb shell pm grant $P android.permission.$perm; done
run b1_buyAndWait
adb emu sms send 10110 "تمت عملية شراء كرت ليبيانا فئة 10 د.ل بنجاح. رقم الكرت: 12345678901234"; sleep 6
run b2_realSmsReplyShown
for t in b4_debitNoticeKeepsCard b5_failureWithPhoneIsNotCard b6_statementRows b7_pinReplyUse b8_balanceWithAccountNumber; do run $t; done
# موت العملية أثناء الانتظار ثم وصول الرد
run b9_buyLeaveForKill
adb shell am kill $P; sleep 2; adb shell pidof $P > $O/pid_after_kill.txt
adb emu sms send 10110 "تمت عملية شراء كرت ليبيانا فئة 10 د.ل بنجاح. رقم الكرت: 12345678901234"; sleep 8
run b10_replyAfterProcessDeath
# وضع الطيران
adb shell cmd connectivity airplane-mode enable; sleep 5
run b11_airplaneSendFails
run c3_fxOffline
adb shell cmd connectivity airplane-mode disable; sleep 10
# خط كبير + إنقليزي
adb shell settings put system font_scale 1.3; sleep 2
run c1_englishAndBigFont
adb shell settings put system font_scale 1.0
run c2_fxOpensAndBack
run c4_purchasePinBoxes
run c5_purchasePinIncompleteShakes
run c6_purchaseWrongPinShakes
run c7_inquiryWrongPinReopensDialog
run c8_wrongPinTypingClearsAndDuplicateIgnored
adb pull /sdcard/Android/data/$P/files/shots $O/
exit 0
