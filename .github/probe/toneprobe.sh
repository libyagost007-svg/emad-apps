#!/bin/bash
# فحص: أي رسالة واردة تطلع بالنغمة الافتراضية بدل نغمة الخط؟ (نسخة 1.16 بدون تعديل)
set -u
APK="$1"; PKG=ly.emad.rasaili
UI() { python3 .github/ui.py "$@"; }
adb install -r "$APK" | tail -1
for p in READ_CONTACTS READ_PHONE_STATE POST_NOTIFICATIONS; do adb shell pm grant $PKG android.permission.$p; done
adb shell cmd role add-role-holder android.app.role.SMS $PKG 0; sleep 3
adb shell cmd role get-role-holders android.app.role.SMS
adb shell appops set $PKG SCHEDULE_EXACT_ALARM allow >/dev/null 2>&1 || true
adb shell content query --uri content://telephony/siminfo --projection _id:sim_id:display_name 2>/dev/null | head
adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 4
adb emu sms send 0912000001 "warmup"; sleep 6
UI tap "desc:المزيد" && sleep 1 && UI tap "الضبط" && sleep 2
UI tap "الإشعارات (" 5 && sleep 2
UI tap "نغمة الإشعار" 4 && sleep 3
python3 .github/pick_tone.py; sleep 2
adb exec-out screencap -p > shot-line-page.png
adb shell run-as $PKG ls 2>&1 | head -2
adb shell input keyevent HOME; sleep 2
PREV=none
probe() { # name text
  local n=$1 t=$2 i
  for i in $(seq 1 25); do adb shell dumpsys notification --noredact > "dump-$n.txt"; grep -q "$t" "dump-$n.txt" && break; sleep 1; done
  sleep 2; adb shell dumpsys notification --noredact > "dump-$n.txt"
  adb logcat -d | grep -E "Replacing|Muting recently|NotificationPlayer|RingtonePlayer|error loading sound|Rasaili|WapPush|SMS_DELIVER|NotificationService: Suppressed|playSound|Notification.*sound" > "log-$n.txt"
  local r; r=$(python3 .github/probe/probe.py "dump-$n.txt" "$t" "$PREV")
  echo "SCENARIO $n: $r"; grep -E "Replacing|Muting" "log-$n.txt" | sed "s/^/   $n log: /" | tail -3
  PREV=$(grep -oP "mSoundNotificationKey=\K\S+" "dump-$n.txt" || echo none)
  adb logcat -c; sleep 3
}
adb logcat -c
adb emu sms send 0912000111 "probeA contact hello"; probe A probeA
adb emu sms send 16666 "تم خصم 950.000 د.ل من حسابكم لصالح محل probeB. رصيدكم 100.000 د.ل"; probe B probeB
adb emu sms send 16666 "تم إيداع راتبك بقيمة 3300.000 LYD probeC رصيدك الحالي: 3400.000LYD"; probe C probeC
TODAY=$(date -d "+1 day" +%d/%m/%Y)
adb emu sms send 10110 "probeD متبقي في باقتك 1.2 جيجا من 10 جيجا، تنتهي بتاريخ $TODAY"; probe D probeD
adb emu sms send 19564 "probeE Your verification code is 771234"; probe E probeE
adb emu sms send AlwahaBank "probeE2 رمز التحقق لعملية شراء هو 551188"; probe E2 probeE2
adb emu sms send 17777 "عرض خاص probeF اشترك الان واربح"; probe F probeF
adb shell input keyevent HOME; sleep 1; adb shell am kill $PKG; sleep 2; adb shell pidof $PKG || echo "app process killed"
adb emu sms send 0912000222 "probeG after kill"; probe G probeG
adb emu sms send 0912000333 "probeH1 first"; adb emu sms send 0912000444 "probeH2 second"; probe H1 probeH1; probe H2 probeH2
adb emu sms send 0912000555 "probeI $(printf 'طويلة %.0s' $(seq 1 60)) end"; probe I probeI
adb emu sms pdu "$(python3 .github/probe/mmspdu.py pj1)"; sleep 8
adb logcat -d | grep -iE "wap|mms" | tail -8
if ! adb shell dumpsys notification --noredact | grep -q "رسالة وسائط"; then adb emu sms pdu "$(python3 .github/probe/mmspdu.py pj2 --nosmsc)"; fi
probe J "رسالة وسائط"
# بعد إعادة تشغيل الجوال (أذونات قراءة النغمة تروح)
adb reboot; sleep 20; adb wait-for-device
for i in $(seq 1 120); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 3; done
adb shell input keyevent 82; sleep 20; adb logcat -c
PREV=none
adb emu sms send 0912000666 "probeK after reboot"; probe K probeK
adb emu sms send 0912000777 "probeL second after reboot"; probe L probeL
adb shell dumpsys notification --noredact | grep -A3 "AppSettings: ly.emad.rasaili" | head -5
adb shell dumpsys notification --noredact | grep -E "NotificationChannel\{mId='(line_|messages|bank_alert|salary|bundles|quiet)" | sed 's/^ */CH: /' | cut -c1-400
echo "PROBE DONE"
