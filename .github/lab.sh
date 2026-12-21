#!/bin/bash
# تجربة صدى: هل النظام يكتم تسجيل تطبيق عادي أثناء مكالمة خط (مكالمة وهمية من مودم المحاكي)؟
# ونفس الشي لما التطبيق عنده خدمة إتاحة مفعّلة (طريقة Cube Helper و ACR).
# الحكم يجي من النظام نفسه: AudioRecordingConfiguration.isClientSilenced().
set -u
APK="$1"; PKG=ly.emad.sadalab; NUM=0911000111
API=$(adb shell getprop ro.build.version.sdk | tr -d '\r'); REL=$(adb shell getprop ro.build.version.release | tr -d '\r')
echo "== Android $REL (API $API) =="
adb install -r -g "$APK" | tail -1
adb shell appops set $PKG RECORD_AUDIO allow
adb logcat -c
adb shell am start -W -n $PKG/.Main >/dev/null; sleep 4
adb shell input keyevent HOME; sleep 2
procstate() { adb shell dumpsys activity processes $PKG | grep -oE "procState=[0-9A-Z_]+|curProcState=[0-9]+|mCurProcState=[0-9]+|setProcState=[0-9]+" | sort -u | tr '\n' ' '; echo; }
rec() { # $1 tag $2 src $3 where(fgs|a11y) $4 extra args
  ACT=ly.emad.sadalab.REC; [ "$3" = a11y ] && ACT=ly.emad.sadalab.REC_A11Y
  adb shell am broadcast -a $ACT -p $PKG --es tag "$1" --ei src "$2" ${4:-} >/dev/null
  sleep 2.2
  adb shell dumpsys media.audio_policy 2>/dev/null | grep -iE "silenced|AudioRecordClient|uid" | grep -iE "silenced" | head -3 | sed "s/^/   [policy $1] /"
  sleep 3
}
callstate() { echo "   gsm: $(adb emu gsm list | tr -d '\r' | grep -v OK | tr '\n' ' ')"; echo "   audio mode: $(adb shell dumpsys audio | grep -iE '^ *(audio )?mode|mMode|Mode owner|mode:' | head -3 | tr -s ' ' | tr '\n' ' ')"; }

echo "## A) بدون مكالمة"
echo "   proc: $(procstate)"
rec A-MIC 1 fgs; rec A-VR 6 fgs

echo "## مكالمة خط وهمية"
adb shell am start -a android.intent.action.CALL -d tel:$NUM >/dev/null; sleep 6
adb emu gsm accept $NUM; sleep 4
if ! adb emu gsm list | grep -qi active; then
  echo "   outgoing not active, trying incoming"; adb emu gsm cancel $NUM; sleep 2
  adb emu gsm call $NUM; sleep 4; adb shell input keyevent KEYCODE_CALL; sleep 4
fi
callstate
adb exec-out screencap -p > shot-incall.png
echo "   proc: $(procstate)"

echo "## B) أثناء المكالمة — تطبيق عادي (خدمة أمامية ميكروفون، بدون إتاحة)"
for s in 1 6 7 9 4; do rec B-src$s $s fgs; done
rec B-VR-params 6 fgs "--ez params true"
rec B-VR-comm 6 fgs "--ez comm true"

echo "## C) نفس المكالمة — بعد تفعيل خدمة الإتاحة في نفس التطبيق"
adb shell settings put secure enabled_accessibility_services $PKG/$PKG.LabA11y
adb shell settings put secure accessibility_enabled 1
for i in $(seq 1 15); do adb logcat -d -s SADALAB | grep -q "a11y connected" && break; sleep 1; done
adb logcat -d -s SADALAB | grep -q "a11y connected" && echo "   a11y bound: yes" || echo "   a11y bound: NO"
echo "   proc: $(procstate)"
callstate
for s in 1 6 7 9 4; do rec C-src$s $s fgs; done
rec C-VR-params 6 fgs "--ez params true"
rec C-VR-comm 6 fgs "--ez comm true"

echo "## D) نفس المكالمة — الإتاحة بس (بدون خدمة أمامية)، التسجيل من داخل خدمة الإتاحة"
adb shell am broadcast -a ly.emad.sadalab.STOP_FGS -p $PKG >/dev/null; sleep 3
echo "   proc: $(procstate)"
for s in 1 6 7; do rec D-src$s $s a11y; done

echo "## E) تعطيل الإتاحة من جديد (تأكيد إنها هي السبب)"
adb shell settings put secure enabled_accessibility_services '""'
adb shell settings delete secure enabled_accessibility_services
sleep 3
adb shell am start -W -n $PKG/.Main >/dev/null; sleep 3; adb shell input keyevent HOME; sleep 2
# رجّع شاشة المكالمة للأمام
adb shell am start -a android.intent.action.MAIN -n com.android.dialer/com.android.incallui.InCallActivity >/dev/null 2>&1; sleep 2
callstate
rec E-VR 6 fgs; rec E-MIC 1 fgs

adb emu gsm cancel $NUM; sleep 3
echo "## F) بعد انتهاء المكالمة"
rec F-VR 6 fgs

echo; echo "===== النتائج ====="
adb logcat -d -s SADALAB | grep -E "RESULT|STATE|connected|fgs" | sed 's/^.*SADALAB: //'
