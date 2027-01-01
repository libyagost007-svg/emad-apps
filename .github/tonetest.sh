#!/bin/bash
# 1.17: كل رسالة واردة لازم تطلع بنغمة خطها، مش نغمة الجوال الافتراضية.
# نشوف من النظام نفسه أي إشعار شغّل الصوت (mSoundNotificationKey) وعلى أي قناة، في كل الحالات:
# شخص، مصرف بخصم كبير، راتب، شركة الاتصالات، رموز، التطبيق مقفول، رسالة طويلة، رسالة وسائط، نسخة النغمة ضايعة، وبعد إعادة تشغيل الجوال.
set -u
APK="$1"; PKG=ly.emad.rasaili; FAIL=0
fail() { echo "FAIL: $*"; FAIL=1; }
pass() { echo "PASS: $*"; }
UI() { python3 .github/ui.py "$@"; }
adb install -r "$APK" | tail -1
# أندرويد 15+ فيه «تهدئة الإشعارات»: لو جت إشعارات ورا بعض من نفس التطبيق يوطي صوتها أو يسكتها (مش نغمة افتراضية).
# نطفوها في الاختبار باش نشوفوا أي نغمة اختارها النظام لكل رسالة
for k in notification_cooldown_enabled notification_cooldown_all; do adb shell settings put system $k 0 >/dev/null 2>&1; done
adb shell settings list system | grep -i cooldown
for p in READ_CONTACTS READ_PHONE_STATE READ_PHONE_NUMBERS POST_NOTIFICATIONS; do adb shell pm grant $PKG android.permission.$p; done
# محاكي 14 مرات يعلّق في هذا الأمر أول ما يشتغل (TimeoutException): نعاودوه
for i in 1 2 3; do adb shell cmd role add-role-holder android.app.role.SMS $PKG 0; sleep 3; adb shell cmd role get-role-holders android.app.role.SMS | grep -q $PKG && break; sleep 10; done
adb shell cmd role get-role-holders android.app.role.SMS | grep -q $PKG && pass "default SMS app" || fail "default SMS app"
adb shell appops set $PKG SCHEDULE_EXACT_ALARM allow >/dev/null 2>&1 || true
adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 4
adb emu sms send 0912000001 "warmup"; sleep 6
UI tap "desc:المزيد" && sleep 1 && UI tap "الضبط" && sleep 2
UI tap "الإشعارات (" 5 && sleep 2
UI tap "نغمة الإشعار" 4 && sleep 3
python3 .github/pick_tone.py; sleep 2
adb exec-out screencap -p > shot-t-line-page.png
adb shell input keyevent HOME; sleep 2
PREV=none
probe() { # name text expect(message|silent)
  local n=$1 t=$2 want=$3 i r
  for i in $(seq 1 25); do adb shell dumpsys notification --noredact > "dump-t-$n.txt"; grep -q "$t" "dump-t-$n.txt" && break; sleep 1; done
  sleep 2; adb shell dumpsys notification --noredact > "dump-t-$n.txt"
  adb logcat -d | grep -E "Replacing|Muting recently|Rasaili|WapPush" > "log-t-$n.txt"
  r=$(python3 .github/toneprobe.py "dump-t-$n.txt" "$t" "$PREV"); echo "  $n: $r"
  case "$want" in
    message) grep "incoming tone:" "log-t-$n.txt" | tail -1 | grep -q "channel=line_.* sound=content://ly.emad.rasaili.tones/" \
               && pass "$n: app put it on the line's channel with the chosen tone" || fail "$n: app did not use the line's tone"
             echo "$r" | grep -q "channel=line_" && echo "$r" | grep -q "played=message" \
               && pass "$n: system played the line's own tone" || fail "$n: system did not play the line's tone ($r)";;
    silent)  echo "$r" | grep -q "played=no-new-sound" && pass "$n: stayed silent" || fail "$n: made a sound ($r)";;
  esac
  grep -q "Replacing content://ly.emad.rasaili" "log-t-$n.txt" && fail "$n: system replaced the line tone with the default"
  PREV=$(grep -oP "mSoundNotificationKey=\K\S+" "dump-t-$n.txt" || echo none)
  adb logcat -c; sleep 3
}
adb logcat -c
adb emu sms send 0912000111 "probeA contact hello"; probe A probeA message
# رسائل المصرف مخفية في الإشعار، فنلقوها باسم المرسل؛ كل مرسل جديد باش يبان صوت إشعاره هو
adb emu sms send 16601 "تم خصم 950.000 د.ل من حسابكم لصالح محل الاختبار. رصيدكم 100.000 د.ل"; probe B 16601 message
N=$(cat dump-t-B.txt)
echo "$N" | grep -q "bank_alert_q" && pass "big-debit alert shown" || fail "big-debit alert missing"
adb emu sms send 16602 "تم إيداع راتبك بقيمة 3300.000 LYD رصيدك الحالي: 3400.000LYD"; probe C 16602 message
echo "$(cat dump-t-C.txt)" | grep -q "salary_q" && pass "salary alert shown" || fail "salary alert missing"
TOM=$(date -d "+1 day" +%d/%m/%Y)
adb emu sms send 10110 "probeD متبقي في باقتك 1.2 جيجا من 10 جيجا، تنتهي بتاريخ $TOM"; probe D probeD message
adb emu sms send 19564 "probeE Your verification code is 771234"; probe E probeE message
adb emu sms send AlwahaBank "رمز التحقق لعملية شراء هو 551188"; probe E2 551188 message
adb emu sms send 17777 "عرض خاص probeF اشترك الان واربح"; probe F probeF silent
adb shell input keyevent HOME; sleep 1; adb shell am kill $PKG; sleep 2
adb emu sms send 0912000222 "probeG after kill"; probe G probeG message
adb emu sms send 0912000555 "probeI $(printf 'طويلة %.0s' $(seq 1 60)) end"; probe I probeI message
# كل قنوات التنبيهات المرافقة بدون صوت، والقديمة اللي كانت بالنغمة الافتراضية انشالت
CH=$(adb shell dumpsys notification --noredact | grep -oE "NotificationChannel\{mId='[a-z_]+_q', [^}]*" | sort -u)
echo "$CH" | cut -c1-220
for id in bank_alert_q salary_q bundles_sms_q; do
  echo "$CH" | grep "mId='$id'" | grep -q "mSound=null" && pass "$id has no sound" || fail "$id has a sound or is missing"
done
adb shell dumpsys notification --noredact | grep -qE "NotificationChannel\{mId='(bank_alert|salary)'," && fail "old loud companion channels still there" || pass "old loud companion channels removed"
# رسالة وسائط (MMS): نبعث إشعارها للتطبيق كأنه من النظام (adb root)
adb root >/dev/null 2>&1; sleep 4; adb wait-for-device
SUB=$(adb shell dumpsys notification --noredact | grep -oE "mId='line_[0-9]+_" | head -1 | grep -oE "[0-9]+")
echo "line sub on this emulator: $SUB"
adb shell 'am broadcast -a android.provider.Telephony.WAP_PUSH_DELIVER -t application/vnd.wap.mms-message -n ly.emad.rasaili/.Receivers\$MmsIn --ei subscription '"$SUB" 2>&1 | tail -1
probe J "رسالة وسائط" message
# نفس الشي من غير رقم الخط في البث: لازم يلقى الخط بروحه
adb shell 'am broadcast -a android.provider.Telephony.WAP_PUSH_DELIVER -t application/vnd.wap.mms-message -n ly.emad.rasaili/.Receivers\$MmsIn' 2>&1 | tail -1
probe J2 "رسالة وسائط" message
grep -h "line of incoming" log-t-J2.txt | tail -1
# نسخة النغمة داخل التطبيق ضاعت: التطبيق يعاود ينسخها ويجدد القناة، مش النغمة الافتراضية
adb shell "rm -f /data/data/$PKG/files/tones/*"; adb shell "ls /data/data/$PKG/files/tones/ | wc -l"
adb emu sms send 0912000888 "probeM copy lost"; probe M probeM message
grep -q "tone copy missing" log-t-M.txt && pass "missing tone copy noticed and copied again" || fail "missing tone copy not noticed"
[ "$(adb shell "ls /data/data/$PKG/files/tones/ | wc -l" | tr -d '\r ')" -ge 1 ] && pass "tone copy back in the app" || fail "tone copy still missing"
adb unroot >/dev/null 2>&1; sleep 4; adb wait-for-device
# بعد إعادة تشغيل الجوال
adb reboot; sleep 20; adb wait-for-device
for i in $(seq 1 120); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 3; done
adb shell input keyevent 82; sleep 20; adb logcat -c; PREV=none
adb emu sms send 0912000666 "probeK after reboot"; probe K probeK message
adb emu sms send 16603 "تم خصم 990.000 د.ل من حسابكم لصالح محل بعد التشغيل. رصيدكم 10.000 د.ل"; probe L 16603 message
[ $FAIL = 0 ] && echo "ALL TESTS PASSED" || echo "SOME TESTS FAILED"
