#!/bin/bash
# اختبار مثبّت صدى على المحاكي: (1) تثبيت ناجح من صفر  (2) رفض متعمّد بتوقيع مختلف ويظهر السبب
#   (3) صدى بتوقيع مختلف عند مستخدم ثاني فقط (زي المجلد الآمن) ويظهر في التقرير
INST=$1; BADSADA=$2
P=ly.emad.sadainstaller; S=ly.emad.sada
fail=0; mkdir -p shots
dump() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull -q /sdcard/u.xml u.xml >/dev/null 2>&1; }
tap() { dump; xy=$(python3 .github/ui.py u.xml "$1"); [ -n "$xy" ] && adb shell input tap $xy && echo "tap [$1] at $xy" && return 0; echo "no node [$1]"; return 1; }
screen() { dump; python3 - <<'PY'
import xml.etree.ElementTree as ET
print(' | '.join(n.get('text') for n in ET.parse('u.xml').iter('node') if n.get('text')))
PY
}
shot() { adb exec-out screencap -p > shots/$1.png; }
launch() { adb shell am force-stop $P; adb shell am start -W -n $P/.InstallActivity >/dev/null; sleep 3; }
confirm() { # شاشة تأكيد النظام
  for k in 1 2 3 4 5 6 7 8; do sleep 2; dump
    if python3 .github/ui.py u.xml '^(Install|Update|تثبيت|تحديث)\||android:id/button1|ok_button' >/dev/null && [ -n "$(python3 .github/ui.py u.xml '^(Install|Update|تثبيت|تحديث)\||android:id/button1|ok_button')" ]; then
      tap '^(Install|Update|تثبيت|تحديث)\||android:id/button1|ok_button'; return 0; fi
  done; echo "no confirm dialog seen"; return 0; }
waitfor() { for k in $(seq 1 30); do sleep 2; s=$(screen); echo "$s" | grep -qE "$1" && { echo "$s"; return 0; }; done; echo "TIMEOUT waiting [$1]: $(screen)"; return 1; }

adb install -r -g $INST >/dev/null && echo "installer installed"
adb shell appops set $P REQUEST_INSTALL_PACKAGES allow

echo "=== 1. تثبيت صدى من صفر عبر المثبّت"
adb uninstall $S >/dev/null 2>&1
launch; shot 1a-start; screen
tap 'ثبّت صدى الآن' || fail=1
confirm
if waitfor 'تم تثبيت صدى|صدى مثبّت'; then
  v=$(adb shell dumpsys package $S | grep -m1 versionCode | tr -s ' ')
  echo "installed: $v"; echo "$v" | grep -q "versionCode=91" && echo "PASS 1 fresh install" || { echo "FAIL 1 version"; fail=1; }
else echo "FAIL 1"; fail=1; fi
shot 1b-done
echo "--- restricted permissions after installer install"
adb shell dumpsys package $S | grep -E "READ_CALL_LOG|READ_PHONE_STATE|RECORD_AUDIO" | head -6
adb shell pm grant $S android.permission.READ_CALL_LOG 2>&1 | head -2
adb shell dumpsys package $S | grep -A0 "READ_CALL_LOG" | head -4
adb shell appops get $S READ_CALL_LOG 2>&1 | head -2
adb shell dumpsys package $S | grep -q "android.permission.READ_CALL_LOG: granted=true" && echo "INFO CALLLOG grantable after installer install" || echo "INFO CALLLOG NOT granted after installer install"
adb shell monkey -p $S -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 4
adb shell pidof $S >/dev/null && echo "PASS 1 Sada opens" || { echo "FAIL 1 Sada did not start"; fail=1; }
shot 1c-sada

echo "=== 2. صدى بتوقيع مختلف مثبّت، المثبّت لازم يكتب السبب"
adb uninstall $S >/dev/null 2>&1
adb install $BADSADA >/dev/null && echo "other-key Sada installed"
launch; screen
tap 'ثبّت صدى الآن|إعادة التثبيت' || fail=1
confirm
if waitfor 'ما تثبّتش'; then
  s=$(screen); echo "$s" | grep -qE "توقيع مختلف" && echo "$s" | grep -qE "INCOMPATIBLE|SIGNATURE|CERTIFICATE" && echo "PASS 2 reason shown" || { echo "FAIL 2 reason text"; fail=1; }
else echo "FAIL 2"; fail=1; fi
shot 2-conflict

echo "=== 3. صدى عند مستخدم ثاني فقط (زي المجلد الآمن)"
adb uninstall $S >/dev/null 2>&1
U=$(adb shell pm create-user sadatest 2>&1 | grep -oE '[0-9]+$')
if [ -n "$U" ] && adb shell pm install-existing --user $U $P >/dev/null 2>&1; then
  adb push $BADSADA /data/local/tmp/bad.apk >/dev/null
  adb shell pm install --user $U /data/local/tmp/bad.apk
  adb shell pm list packages --user 0 $S; adb shell pm list packages --user $U $S
  launch; s=$(screen); echo "$s"
  echo "$s" | grep -q "Sada (this user): not installed" && echo "INFO 3 this user sees no Sada (like Samsung)"
  tap 'ثبّت صدى الآن'; confirm
  if waitfor 'ما تثبّتش|تم تثبيت صدى'; then s=$(screen); echo "$s" | grep -q "المجلد الآمن" && echo "$s" | grep -q "UPDATE_INCOMPATIBLE" && echo "PASS 3 refused with reason" || { echo "FAIL 3 reason"; fail=1; }; else fail=1; fi
  shot 3-otheruser
  adb shell pm remove-user $U >/dev/null 2>&1
else echo "INFO 3 skipped: no second user on this emulator ($U)"; fi

[ $fail = 0 ] && echo "ALL INSTALLER TESTS PASSED" || echo "SOME TESTS FAILED"
