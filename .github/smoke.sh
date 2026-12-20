#!/bin/bash
# اختبار «رسائلي» على محاكي أندرويد: تثبيت، تعيينه تطبيق الرسائل الافتراضي، استقبال رسائل حقيقية من المحاكي،
# فتح المحادثة، الإرسال، كل الشاشات، الوضع الليلي، والتأكد من عدم وجود أي انهيار.
set -u
APK="$1"; PKG=ly.emad.rasaili; FAIL=0
fail() { echo "FAIL: $*"; FAIL=1; }
pass() { echo "PASS: $*"; }
UI() { python3 .github/ui.py "$@"; }
shot() { adb exec-out screencap -p > "shot-$1.png"; }
alive() { adb shell pidof $PKG >/dev/null && pass "$1" || fail "$1 (crashed)"; }
home() { adb shell input keyevent BACK; sleep 1; adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 2; }

adb install -r "$APK" && pass "install" || { fail "install"; exit 1; }
adb logcat -c
for p in READ_CONTACTS READ_PHONE_STATE POST_NOTIFICATIONS; do adb shell pm grant $PKG android.permission.$p; done
adb shell cmd role add-role-holder android.app.role.SMS $PKG 0
ROLE=no
for i in $(seq 1 15); do adb shell cmd role get-role-holders android.app.role.SMS | grep -q $PKG && { ROLE=yes; break; }; sleep 1; done
[ $ROLE = yes ] && pass "default SMS app role" || fail "default SMS app role"

adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 4
alive "main screen opens"
shot 01-main-empty

# رسائل حقيقية عبر شبكة المحاكي (تصل لتطبيق الرسائل الافتراضي فقط)
adb emu sms send 19564 "Your verification code is 482913"; sleep 4
adb emu sms send 15555 "Your account was debited 750.000 LYD. Balance 1240.500 LYD"; sleep 4
adb emu sms send 0912345678 "See you after Asr"; sleep 4
adb emu sms send 16666 "تم خصم 120.500 د.ل من حسابكم لصالح شركة ليبيانا. رصيدكم 1120.000 د.ل"; sleep 4

# المحاكي بطيء أحياناً في تسليم الرسائل: ننتظر حتى 25 ثانية
for i in $(seq 1 25); do
  Q=$(adb shell content query --uri content://sms/inbox --projection address:body)
  echo "$Q" | grep -q 482913 && echo "$Q" | grep -q "750.000" && echo "$Q" | grep -q "Asr" && break; sleep 1
done
echo "$Q" | grep -q 482913 && pass "incoming code SMS saved by the app" || fail "incoming code SMS not saved"
echo "$Q" | grep -q "750.000" && pass "incoming bank SMS saved" || fail "incoming bank SMS not saved"
echo "$Q" | grep -q "Asr" && pass "incoming person SMS saved" || fail "incoming person SMS not saved"
N=$(adb shell dumpsys notification --noredact)
echo "$N" | grep -q "482913" && pass "code notification with copy button" || fail "no code notification"
echo "$N" | grep -q "bank_alert" && pass "big amount alert (750 >= 500)" || fail "no big amount alert"
echo "$N" | grep -q "رسالة جديدة من المصرف" && pass "bank notification content hidden" || fail "bank content not hidden"

adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 3
UI has "19564" 10 && pass "conversation list shows new threads" || fail "list missing thread"
UI has "صندوق الوارد" && pass "tabs shown" || fail "tabs missing"
UI has "رسالة غير مقروءة" && pass "big unread title" || fail "big unread title missing"
shot 02-main-list

# فتح التطبيق من جديد (بارد): القائمة لازم تظهر خلال 3 ثوانٍ
adb shell am force-stop $PKG; sleep 1
adb shell am start -n $PKG/.MainActivity >/dev/null
UI has "19564" 3 && pass "cold start shows the list within 3 seconds" || fail "cold start list too slow"
UI tap "الأكواد" && sleep 2 && UI has "آخر رمز تحقق" && pass "codes tab shows last code card" || fail "codes tab"
shot 03-codes-tab
UI tap "المصارف" && sleep 3 && UI has "1,240.500" 8 && pass "banks tab shows balance card" || fail "banks balance card"
shot 04-banks-tab
UI tap "صندوق الوارد"; sleep 2

# السحب بين التصنيفات: إصبع لليمين = التالي (المصارف)، لليسار = السابق (صندوق الوارد)
adb shell input swipe 90 520 300 520 250; sleep 3
UI has "1,240.500" 6 && pass "swipe right goes to next category (banks)" || fail "swipe right to next category"
shot 04b-swiped-banks
adb shell input swipe 300 520 90 520 250; sleep 3
UI has "See you after Asr" 6 && pass "swipe left goes back to inbox" || fail "swipe left back to inbox"
UI tap "19564" && sleep 3
alive "chat opens"
UI has "نسخ الرمز 482913" 2 && pass "chat shows messages within 2 seconds" || fail "copy-code chip missing"
shot 05-chat-code
UI tap "desc:رسالة عبر خط التجوال" 6 >/dev/null 2>&1
adb shell input text "hello%sfrom%stest"; sleep 1
UI tap "desc:إرسال" && sleep 2
UI has "الإرسال بأي خط؟" 5 && pass "asks which line before sending" || fail "no line confirmation before send"
shot 06a-confirm-line
UI tap "desc:إرسال عبر *" 5 && sleep 2 || fail "could not pick the line"
# النظام يطلب تأكيداً عند الإرسال لأرقام قصيرة مثل 19564 (نفس سلوك أي تطبيق رسائل)
UI tap "Send" 5 >/dev/null 2>&1 || UI tap "إرسال" 3 >/dev/null 2>&1; sleep 4
adb shell content query --uri content://sms --projection type:body | grep -q "hello from test" && pass "outgoing message saved" || fail "outgoing message not saved"
shot 06-chat-sent
ST=$(adb shell content query --uri content://sms --projection body:status | grep "hello from test")
echo "delivery status row: $ST"
echo "$ST" | grep -qE "status=(32|0)" && pass "delivery report requested for sent message" || fail "delivery report not requested"
alive "after sending"
# فشل الإرسال: وضع الطيران، لازم يطلع إشعار «فشل الإرسال» بزر إعادة الإرسال ويتسجّل في السجل
adb shell cmd connectivity airplane-mode enable; sleep 4
UI tap "desc:رسالة عبر خط التجوال" 6 >/dev/null 2>&1
adb shell input text "fail%stest"; sleep 1
UI tap "desc:إرسال" && sleep 2
UI tap "desc:إرسال عبر *" 5 && sleep 2
UI tap "Send" 4 >/dev/null 2>&1 || UI tap "إرسال" 2 >/dev/null 2>&1; sleep 6
adb shell dumpsys notification --noredact | grep -q "فشل الإرسال" && pass "send failure notification (airplane mode)" || fail "no send failure notification"
adb shell dumpsys notification --noredact | grep -q "إعادة الإرسال" && pass "failure notification has a resend button" || fail "failure notification without resend button"
adb shell cmd statusbar expand-notifications; sleep 2
shot 06b-fail-notification
adb shell cmd statusbar collapse; sleep 1
adb shell cmd connectivity airplane-mode disable; sleep 8
alive "after send failure"
home

UI tap "desc:المزيد" && sleep 1 && UI tap "الضبط" && sleep 2
UI has "ضبط الرسائل" && UI has "فئات المحادثة" && UI has "مزيد من الضبط" && pass "settings screen" || fail "settings screen"
shot 07-settings
WH=$(adb shell wm size | grep -oE "[0-9]+x[0-9]+" | tail -1); W=${WH%x*}; H=${WH#*x}
down() { for k in 1 2 3; do adb shell input swipe $((W/2)) $((H*3/4)) $((W/2)) $((H/5)) 400; sleep 0.6; done; }
UI tap "ضبط الدردشة" && sleep 2
UI has "تأكيد الخط قبل الإرسال" 4 && UI has "تقارير التسليم" && pass "send and delivery settings" || fail "send and delivery settings"
down
UI has "النغمات والإشعارات (" 4 && pass "chat settings link to each line's page" || fail "chat settings link to each line's page"
adb shell input keyevent BACK; sleep 1
# الضبط ← «الإشعارات (الخط)» يفتح صفحة التطبيق نفسه، مش صفحة النظام
UI tap "الإشعارات (" 5 && sleep 2
UI has "الرسائل الواردة على" 4 && UI has "نغمة الإشعار" && UI has "نغمة الإرسال" && UI has "مستوى صوت الإرسال" && pass "per-line notifications page" || fail "per-line notifications page"
shot 07a-line-notifications
# نغمة خاصة للخط: نختار نغمة من قائمة الجوال، ولازم القناة تستعمل نسخة التطبيق مش النغمة الافتراضية
adb logcat -c
UI tap "نغمة الإشعار" 4 && sleep 3
shot 07a0-tone-picker
python3 .github/pick_tone.py; sleep 2
shot 07a1-after-tone
UI has "الرسائل الواردة على" 4 && pass "back on the line page after picking a tone" || fail "stuck in the tone picker"
adb logcat -d | grep "Rasaili" | grep -i "tone" | tail -5
adb emu sms send 0911555444 "tone check"; sleep 8
adb shell dumpsys notification --noredact | grep -q "ly.emad.rasaili.tones" && pass "line tone is played from the app's copy" || fail "line tone not applied"
adb logcat -d | grep -q "Replacing content://ly.emad.rasaili.tones" && fail "system replaced the line tone with the default" || pass "system kept the line tone"
down
shot 07b-line-notifications-2
UI has "شكل إشعار التسليم" 4 && UI has "أيقونة الخط ولونها" && UI has "اسم الخط" && pass "delivery style and line icon rows" || fail "delivery style and line icon rows"
UI tap "معاينة إشعار التسليم" 4 && sleep 3
adb shell dumpsys notification --noredact | grep -q "تجربة : تم التسليم" && pass "delivery preview (style 2: envelope on the right)" || fail "delivery preview style 2"
echo "conversation shortcut mentions: $(adb shell dumpsys notification --noredact | grep -c delivery_report)"
adb shell cmd statusbar expand-notifications; sleep 2
shot 07c-shade-style2
adb shell cmd statusbar collapse; sleep 1
for st in 1 3 2; do
  down
  UI tap "شكل إشعار التسليم" 4 && sleep 1 && UI tap "$st. " 4 && sleep 3 || fail "choose delivery style $st"
  adb shell dumpsys notification --noredact | grep -q "تجربة : تم التسليم" && pass "delivery preview style $st" || fail "delivery preview style $st"
  if [ "$st" != "2" ]; then adb shell cmd statusbar expand-notifications; sleep 2; shot 07d-shade-style$st; adb shell cmd statusbar collapse; sleep 1; fi
done
down
UI tap "أيقونة الخط ولونها" 4 && sleep 2
UI has "الشكل" 4 && UI has "داخل الأيقونة" && pass "line icon page" || fail "line icon page"
UI tap "desc:شكل درع" 4 && sleep 2 && down
UI has "اللون" 4 && pass "line icon colors" || fail "line icon colors"
UI tap "desc:لون بنفسجي" 4 && sleep 2
UI has "أيقونة الخط: درع، بنفسجي" 4 && pass "line icon shape and color saved" || fail "line icon shape and color not saved"
shot 07e-line-icon
adb shell input swipe $((W/2)) $((H*3/4)) $((W/2)) $((H/3)) 400; sleep 1
shot 07f-line-icon-2
UI tap "حرف «" 4 && sleep 2 && UI has "أيقونة الخط: درع، بنفسجي، حرف" 4 && pass "line icon content letter" || fail "line icon content letter"
adb shell input keyevent BACK; sleep 1
adb shell input keyevent BACK; sleep 1
# سجل التسليم: تبويب في الضبط
seek() { for k in 1 2 3 4 5 6; do UI has "$1" 2 >/dev/null 2>&1 && return 0; adb shell input swipe $((W/2)) $((H*2/3)) $((W/2)) $((H/3)) 300; sleep 1; done; return 1; }
up() { for k in 1 2 3 4; do adb shell input swipe $((W/2)) $((H/4)) $((W/2)) $((H*3/4)) 300; sleep 0.5; done; }
UI tap "سجل التسليم" 4 && sleep 3
UI has "fail test" 8 && UI has "فشل الإرسال" && pass "send failure listed in the log" || fail "send failure in log"
seek "السبب" && pass "failure reason in log" || fail "failure reason in log"
seek "hello from test" && seek "· بعد" && pass "delivered message with send and delivery time in log" || fail "delivery time missing in log"
shot 08a-delivery-log
UI tap "«hello" 4 && sleep 3
UI has "مراحل الرسالة" 6 && UI has "طلعت من جوالك" && UI has "وصلت لجوال" && pass "delivery details timeline" || fail "delivery details timeline"
shot 08c-log-details
adb shell input keyevent BACK; sleep 3
UI tap "desc:تبويب فشل" 4 && sleep 3 && UI has "fail test" 6 && pass "failed tab" || fail "failed tab"
UI tap "desc:تبويب تم التسليم" 4 && sleep 3 && UI has "hello from test" 6 && pass "delivered tab" || fail "delivered tab"
UI tap "desc:تبويب الكل" 4 && sleep 3
UI tap "desc:فترة شهر" 4 && sleep 3 && seek "hello from test" && pass "range: month" || fail "range: month"
up
UI tap "desc:فترة أسبوع" 4 && sleep 3
UI tap "desc:من تاريخ *" 4 && sleep 2
(UI has "Cancel" 4 || UI has "إلغاء" 2) && pass "date picker (from)" || fail "date picker"
shot 08b-date-picker
UI tap "Cancel" 3 >/dev/null 2>&1 || UI tap "إلغاء" 2 >/dev/null 2>&1; sleep 1
UI tap "خيارات السجل" 6 && sleep 2 && UI has "إشعار فشل التسليم" 4 && UI has "مسح السجل" && pass "log options" || fail "log options"
UI tap "إغلاق" 3 >/dev/null 2>&1; sleep 1
adb shell input keyevent BACK; sleep 1
UI tap "مزيد من الضبط" && sleep 2 && UI has "نسخ رمز التحقق تلقائياً" && pass "extra settings screen" || fail "extra settings screen"
home
UI tap "desc:المزيد" && sleep 1 && UI tap "الرسائل المميزة بعلامة النجمة" && sleep 2 && UI has "الرسائل المميزة" && pass "starred screen" || fail "starred screen"
home
UI tap "desc:المزيد" && sleep 1 && UI tap "الرسائل المحظورة" && sleep 2 && UI has "لا توجد رسائل محظورة" && pass "blocked screen" || fail "blocked screen"
home
UI tap "desc:المزيد" && sleep 1 && UI tap "تعديل الفئات" && sleep 2 && UI has "+ فئة جديدة" && pass "categories screen" || fail "categories screen"
home
UI tap "desc:المزيد" && sleep 1 && UI tap "ملخص الحسابات" && sleep 3
UI has "مجموع الشهر" 8 && pass "accounts summary" || fail "accounts summary"
adb shell content query --uri content://sms --projection body | grep -q "لصالح" && pass "arabic bank SMS saved" || fail "arabic bank SMS not saved"
UI has "120.500" 4 && pass "summary counts a debit that has لصالح" || fail "summary missing the لصالح debit"
UI has "750.000" 2 >/dev/null 2>&1 && fail "summary counted a debit without لصالح" || pass "summary ignores debits without لصالح"
shot 08-summary
home
UI tap "desc:المزيد" && sleep 1 && UI tap "الرسائل المجدولة" && sleep 2
UI has "+ رسالة مجدولة جديدة" && pass "scheduled screen" || fail "scheduled screen"
home
UI tap "desc:المزيد" && sleep 1 && UI tap "سلة المحذوفات" && sleep 2
UI has "سلة المحذوفات" && pass "trash screen" || fail "trash screen"
home

UI tap "desc:بحث" && sleep 2 && adb shell input text "debited" && sleep 3
UI has "نتيجة" 6 && pass "search finds message" || fail "search"
shot 09-search
home

UI tap "desc:محادثة جديدة" && sleep 2 && UI has 'text="محادثة جديدة"' && pass "compose screen" || fail "compose screen"
shot 10-compose
home

# مستقبل الرسالة من شاشة المكالمة (الرد برسالة)
adb shell am start-foreground-service -a android.intent.action.RESPOND_VIA_MESSAGE -d smsto:0912345678 --es android.intent.extra.TEXT "busy-now" -n $PKG/.Services\$HeadlessSend >/dev/null 2>&1 || true

# الوضع الليلي
adb shell cmd uimode night yes; sleep 2
adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 3
alive "dark mode"
shot 11-main-dark
UI tap "See you after Asr" 6 >/dev/null 2>&1 || UI tap "0912345678" 6 >/dev/null 2>&1; sleep 3
shot 12-chat-dark
adb shell cmd uimode night no

# ويدجت ونشاط مقفول: يجب ألا ينهار شيء
adb shell am broadcast -a android.appwidget.action.APPWIDGET_UPDATE -n $PKG/.Widgets\$CodeWidget >/dev/null 2>&1 || true
sleep 2
if adb logcat -d | grep -A3 "FATAL EXCEPTION" | grep -q "$PKG"; then
  adb logcat -d | grep -A40 "FATAL EXCEPTION"; fail "crash in log"
else pass "no crash in log"; fi
[ $FAIL = 0 ] && echo "ALL TESTS PASSED" || { echo "TESTS FAILED"; exit 1; }
