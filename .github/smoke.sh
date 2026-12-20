#!/bin/bash
# اختبار «مِداد» على محاكي أندرويد: تفعيله كيبورد، الكتابة بالعربي والإنجليزي، الاقتراحات، الاختصارات، الإيموجي، الحافظة، الثيمات.
set -u
APK="$1"; PKG=ly.emad.midad; IME=$PKG/.MidadIME; FAIL=0
fail() { echo "FAIL: $*"; FAIL=1; }
pass() { echo "PASS: $*"; }
UI() { python3 .github/ui.py "$@"; }
KB() { python3 .github/kb.py "$@"; }
shot() { adb exec-out screencap -p > "shot-$1.png"; }
field() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml | grep -o 'content-desc="خانة التجربة"[^>]*' | head -1; adb shell cat /sdcard/u.xml | python3 -c "import re,sys;x=sys.stdin.read();m=re.search(r'<node[^>]*class=\"android.widget.EditText\"[^>]*>',x);print(re.search(r'text=\"([^\"]*)\"',m.group(0)).group(1) if m else '')"; }
text() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml | python3 -c "import re,sys;x=sys.stdin.read();m=re.search(r'<node[^>]*class=\"android.widget.EditText\"[^>]*>',x);print(re.search(r' text=\"([^\"]*)\"',m.group(0)).group(1) if m else '')"; }
clear_field() { for i in $(seq 1 40); do adb shell input keyevent KEYCODE_DEL; done; }

adb install -r "$APK" && pass "install" || { fail "install"; exit 1; }
adb logcat -c
# أندرويد يحتاج ثواني ليتعرف على الكيبورد الجديد بعد التثبيت
for i in $(seq 1 20); do adb shell ime list -a -s | grep -q "$PKG" && break; sleep 1; done
adb shell ime list -a -s
adb shell ime enable $IME; adb shell ime set $IME; sleep 1
adb shell settings get secure default_input_method | grep -q $PKG && pass "set as the keyboard" || fail "set as the keyboard"

adb shell am start -W -n $PKG/.SettingsActivity >/dev/null; sleep 3
UI has "مِداد" && UI has "جرّب الكتابة" && pass "settings screen" || fail "settings screen"
shot 01-settings
UI tap "desc:خانة التجربة" && sleep 3
KB state | grep -q "panel	keyboard" && pass "keyboard opens on the field" || fail "keyboard did not open"
shot 02-keyboard-arabic

# الاختصار: سع + مسافة
KB keys "س" "ع" "مسافة" && sleep 1
T=$(text); echo "field: $T"
echo "$T" | grep -q "السلام عليكم ورحمة الله وبركاته" && pass "shortcut expands (سع)" || fail "shortcut did not expand"

# الاقتراحات: مرح ← مرحبا
KB keys "م" "ر" "ح" && sleep 1
KB state | grep -q "sug	مرحبا" && pass "Arabic suggestion (مرحبا)" || fail "no Arabic suggestion"
shot 03-suggestions
KB sug "مرحبا" && sleep 1
text | grep -q "مرحبا" && pass "picking a suggestion writes the word" || fail "suggestion not written"

# الحذف
KB keys "حذف" "حذف" && sleep 1
text | grep -q "مرحب" && pass "delete key" || fail "delete key"

# تبديل اللغة والإنجليزي والتصحيح
KB keys "تبديل اللغة" && sleep 1
KB state | grep -q "lang	en" && pass "switch to English" || fail "switch to English"
shot 04-keyboard-english
KB keys "مسافة" "t" "e" "h" "مسافة" && sleep 1
text | grep -q " the " && pass "autocorrect teh -> the" || fail "autocorrect"
KB keys "h" "e" "l" && sleep 1
KB state | grep -q "sug	hello" && pass "English suggestion (hello)" || fail "no English suggestion"

# الرموز
KB keys "الرموز والأرقام" && sleep 1
KB keys "1" "2" && sleep 1
text | grep -q "12" && pass "symbols and numbers" || fail "symbols"
KB keys "الحروف" "تبديل اللغة"

# الإيموجي (ضغط مطوّل على الكرة)
KB hold "تبديل اللغة"; sleep 2
KB state | grep -q "panel	emoji" && pass "emoji panel" || fail "emoji panel"
shot 05-emoji
adb shell input keyevent BACK; sleep 1
UI tap "desc:خانة التجربة"; sleep 2

# الحافظة
KB keys "مسافة"; sleep 1
KB state; adb shell dumpsys window | grep -i "mInputMethodWindow\|InputMethod.*frame" | head -3
KB tool "الحافظة"; sleep 2
KB state
KB state | grep -q "panel	clips" && pass "clipboard panel" || fail "clipboard panel"
shot 06-clipboard
adb shell input keyevent BACK; sleep 1

# ثيم كحلي ذهبي
adb shell am start -W -n $PKG/.SettingsActivity >/dev/null; sleep 2
UI tap "desc:كحلي ذهبي"; sleep 2
UI tap "desc:خانة التجربة"; sleep 3
KB state | grep -q "theme	كحلي ذهبي" && pass "keyboard with navy-gold theme" || fail "theme keyboard"
shot 07-navy-gold

if adb logcat -d | grep -A3 "FATAL EXCEPTION" | grep -q "$PKG"; then
  adb logcat -d | grep -A40 "FATAL EXCEPTION"; fail "crash in log"
else pass "no crash in log"; fi
[ $FAIL = 0 ] && echo "ALL TESTS PASSED" || { echo "TESTS FAILED"; exit 1; }
