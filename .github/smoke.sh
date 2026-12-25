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
for p in READ_CONTACTS READ_PHONE_STATE READ_PHONE_NUMBERS POST_NOTIFICATIONS; do adb shell pm grant $PKG android.permission.$p; done
adb shell cmd role add-role-holder android.app.role.SMS $PKG 0
ROLE=no
for i in $(seq 1 15); do adb shell cmd role get-role-holders android.app.role.SMS | grep -q $PKG && { ROLE=yes; break; }; sleep 1; done
[ $ROLE = yes ] && pass "default SMS app role" || fail "default SMS app role"
for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION; do adb shell pm grant $PKG android.permission.$p; done
adb shell appops set $PKG SCHEDULE_EXACT_ALARM allow >/dev/null 2>&1 || true
WH=$(adb shell wm size | grep -oE "[0-9]+x[0-9]+" | tail -1); W=${WH%x*}; H=${WH#*x}
down() { for k in 1 2 3; do adb shell input swipe $((W/2)) $((H*3/4)) $((W/2)) $((H/5)) 400; sleep 0.6; done; }
seek() { for k in 1 2 3 4 5 6; do UI has "$1" 2 >/dev/null 2>&1 && return 0; adb shell input swipe $((W/2)) $((H*2/3)) $((W/2)) $((H/3)) 300; sleep 1; done; return 1; }
up() { for k in 1 2 3 4; do adb shell input swipe $((W/2)) $((H/4)) $((W/2)) $((H*3/4)) 300; sleep 0.5; done; }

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

#@part 1  (التقسيم: كل جزء يشتغل على محاكي لحاله بعد نفس البداية، ونفس النهاية — شوف .github/part.py)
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

# 1.20: سحبة خفيفة = تبويب، والتبويب اللي جنبه يبان مع الصبع (ما فيش فراغ). النفضة السريعة ديما تبويب.
# سحبة طويلة على مهل يمين على محادثة فيها رقم: الصفحة تقعد مكانها والصف بروحه يتحرك، وتحته الأخضر بالاسم والرقم.
# الترك بعد ثلث الشاشة = قائمة الخطوط، والرجوع قبل الترك = ما يصير شي. ما فيش مكالمة حقيقية: المحاكي بس.
# «input motionevent» بطيء على المحاكي (كل حركة عملية جديدة)، فنطوّل وقت الضغطة الطويلة لين تخلص تجارب السحب
LPT=$(adb shell settings get secure long_press_timeout | tr -d '\r'); adb shell settings put secure long_press_timeout 6000
callstate() { adb shell dumpsys telephony.registry | grep -oE "mCallState=[0-9]" | head -1; }
# مكان العنصر: أرقام بس («not found» ما ينحسبش مكان)
pos2() { UI pos "$1" "$2" 2>/dev/null | grep -E "^[0-9]+ [0-9]+$" | head -1; }
rowy() { local y; y=$(pos2 "$1" 4 | awk '{print $2}')
  if [ -z "$y" ]; then shot rowy-miss; adb shell input keyevent BACK; sleep 1; adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 2; UI tap "=صندوق الوارد" 3 >/dev/null 2>&1; sleep 2; y=$(pos2 "$1" 4 | awk '{print $2}'); fi
  echo "${y:-$((H/3))}"; }
rowx() { pos2 "$1" 3 | awk '{print $1}'; }
# سحبة على مهل في أمر واحد (نفس اللمسة): من 10% لـ X% وتقعد، والترك عند END% (فاضي = نفس المكان)
# بين كل حركة 0.15 ثانية: سحبة على مهل حقيقية، مهما كان المحاكي سريع
slow() { local y=$1 to=$2 end=${3:-$2}; adb shell "input motionevent DOWN $((W*10/100)) $y; sleep 0.15; input motionevent MOVE $((W*14/100)) $y; sleep 0.15; input motionevent MOVE $((W*25/100)) $y; sleep 0.15; input motionevent MOVE $((W*40/100)) $y; sleep 0.15; input motionevent MOVE $((W*55/100)) $y; sleep 0.15; input motionevent MOVE $((W*to/100)) $y; sleep 0.4; input motionevent MOVE $((W*end/100)) $y; input motionevent UP $((W*end/100)) $y"; sleep 2; }
backinbox() { UI tap "=صندوق الوارد" 4 >/dev/null 2>&1; sleep 2; }

# وسط السحب: التبويب اللي جنبه (المصارف) لازم يبان في الجهة الفاضية، مش أبيض
BY=$(rowy "15555"); RY=$(rowy "See you after Asr"); echo "bank row y: $BY, person row y: $RY"
TOP=$(( (BY < RY ? BY : RY) - 60 ))
adb exec-out screencap > rest.raw
adb shell "input motionevent DOWN $((W*15/100)) $BY; sleep 0.15; input motionevent MOVE $((W*20/100)) $BY; sleep 0.15; input motionevent MOVE $((W*30/100)) $BY; sleep 0.15; input motionevent MOVE $((W*45/100)) $BY"
sleep 0.5; adb exec-out screencap > mid-drag.raw; adb exec-out screencap -p > shot-04a-mid-drag.png
adb shell input motionevent MOVE $((W*16/100)) $BY; adb shell input motionevent UP $((W*16/100)) $BY; sleep 2
python3 .github/blank.py mid-drag.raw 0 $TOP $((W*25/100)) $((TOP+400)) 0.03 --differs rest.raw 0.05 && pass "pager: the next tab shows beside the finger mid-drag (no blank area)" || fail "pager: blank area beside the finger mid-drag"
UI hasnt "1,240.500" 2 >/dev/null || backinbox

# سحبة خفيفة على مهل يمين على محادثة فيها رقم = تبويب
RY=$(rowy "See you after Asr")
adb shell input swipe $((W*15/100)) $RY $((W*47/100)) $RY 400; sleep 3
UI hasnt "اختيار خط الاتصال" 2 && UI has "1,240.500" 5 && pass "swipe call: light right swipe switches tab" || fail "swipe call: light right swipe did not switch tab"
backinbox
# نفضة سريعة طويلة = تبويب
RY=$(rowy "See you after Asr")
adb shell input swipe $((W*8/100)) $RY $((W*90/100)) $RY 110; sleep 3
UI hasnt "اختيار خط الاتصال" 2 && UI has "1,240.500" 5 && pass "swipe call: quick long flick stays a tab switch" || fail "swipe call: quick flick became a call"
backinbox
# مائلة (فيها نزول كبير) = تمرير عادي، لا تبويب ولا اتصال
RY=$(rowy "See you after Asr")
adb shell input swipe $((W*20/100)) $RY $((W*50/100)) $((RY+500)) 500; sleep 2
UI hasnt "اختيار خط الاتصال" 2 && UI hasnt "1,240.500" 2 && pass "swipe call: diagonal swipe neither calls nor switches tab" || fail "swipe call: diagonal swipe acted"
adb shell input swipe $((W/2)) $((H/3)) $((W/2)) $((H*3/4)) 300; sleep 1; backinbox
# من حافة الشاشة (مكان رجوع أندرويد): ما يتصلش وما يطيحش
RY=$(rowy "See you after Asr")
adb shell input swipe 2 $RY $((W*60/100)) $RY 500; sleep 2
UI hasnt "اختيار خط الاتصال" 2 && pass "swipe call: swipe from the screen edge never calls" || fail "swipe call: edge swipe called"
UI hasnt "اختيار خط الاتصال" 1 >/dev/null || adb shell input keyevent BACK; sleep 1
adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 2; alive "main list after an edge swipe"; backinbox
# مصرف أو رقم قصير: السحبة الطويلة تبويب بس
BY=$(rowy "15555"); slow $BY 85
UI hasnt "اختيار خط الاتصال" 2 && pass "swipe call: bank / short-code sender never calls" || fail "swipe call: bank sender opened the line list"
backinbox
# السحبة الطويلة على مهل: الصف بروحه يتحرك والصفحة واقفة، والأخضر فيه الاسم والرقم
RY=$(rowy "See you after Asr"); BX0=$(rowx "15555")
adb shell "input motionevent DOWN $((W*10/100)) $RY; sleep 0.15; input motionevent MOVE $((W*14/100)) $RY; sleep 0.15; input motionevent MOVE $((W*25/100)) $RY; sleep 0.15; input motionevent MOVE $((W*40/100)) $RY; sleep 0.15; input motionevent MOVE $((W*55/100)) $RY; sleep 0.15; input motionevent MOVE $((W*75/100)) $RY"
sleep 0.5
UI has "اترك لاختيار الخط" 3 && UI has "0912345678" 2 && pass "swipe call: green area shows the name and number" || fail "swipe call: green area without name and number"
BX1=$(rowx "15555"); echo "other row x: before $BX0, mid-call $BX1"
[ -n "$BX0" ] && [ -n "$BX1" ] && [ $(( BX1 > BX0 ? BX1 - BX0 : BX0 - BX1 )) -le 12 ] && UI hasnt "1,240.500" 1 && pass "swipe call: page stays in place, only the row moves" || fail "swipe call: page moved during the call swipe"
adb exec-out screencap -p > shot-04b-call-swipe.png
adb shell input motionevent UP $((W*75/100)) $RY; sleep 2
UI has 'content-desc="اختيار خط الاتصال' 5 && pass "swipe call: letting go past a third shows the line list" || fail "swipe call: no line list after letting go"
UI has 'content-desc="اتصال بـ' 2 && UI hasnt "الإرسال بأي خط" 2 && UI hasnt "1,240.500" 2 && pass "swipe call: clean list, tab not switched" || fail "swipe call: line list not clean or tab switched"
shot 04c-call-lines
adb shell input tap $((W/2)) $((H/12)); sleep 2
UI hasnt "اختيار خط الاتصال" 3 && [ "$(callstate)" = "mCallState=0" ] && pass "swipe call: tapping outside cancels, no call" || fail "swipe call: cancel did not work"
# طويلة على مهل ورجع قبل الترك: ما يصير شي (لا اتصال ولا تبويب)
RY=$(rowy "See you after Asr"); slow $RY 80 15
UI hasnt "اختيار خط الاتصال" 2 && UI hasnt "1,240.500" 2 && pass "swipe call: dragging back before letting go does nothing" || fail "swipe call: dragging back still acted"
adb logcat -d -s Rasaili:I | grep "swipe up:" | tail -1
backinbox
# 1.21: القرار من أول السحبة، والصفحة والصف ما يتبادلوش في نفس السحبة (فيديو 1.20: الصفحة تحركت 260 ملي ثانية وبعدين رجعت فجأة).
# حركة صبعك المسجلة من فيديو 1.20 (نفس التوقيت والمسار بالـdp) تنعاد بالضبط على المحاكي بأداة replay (للتجارب بس، مش في التطبيق).
DEN=$(adb shell wm density | grep -oE "[0-9]+" | tail -1); DEN=$(python3 -c "print(${DEN:-160}/160)")
adb push replay.dex /data/local/tmp/replay.dex >/dev/null; for f in .github/gesture/*.txt; do adb push "$f" /data/local/tmp/ >/dev/null; done
replay() { adb shell "CLASSPATH=/data/local/tmp/replay.dex app_process / Replay $((W*10/100)) $1 $DEN /data/local/tmp/$2 ${3:-1} ${4:-0} /data/local/tmp/mid.raw"; sleep 2; }
startmode() { adb logcat -d -s Rasaili:I | grep -oE "swipe start: mode=[a-z]+" | tail -1; }
upresult() { adb logcat -d -s Rasaili:I | grep -oE "result=[a-z]+" | tail -1; }
backinbox
RY=$(rowy "See you after Asr"); BY=$(rowy "15555"); echo "replay rows: person $RY, bank $BY, density $DEN"
adb exec-out screencap > rest.raw; adb logcat -c
replay $RY clip-1.20.txt 1 200
adb exec-out cat /data/local/tmp/mid.raw > clipmid.raw; adb logcat -d -s Rasaili:I | grep "swipe "
[ "$(startmode)" = "swipe start: mode=row" ] && ! adb logcat -d -s Rasaili:I | grep -q "mode=page" && pass "clip replay (your video's speed and path): only the row moves, from the first move" || fail "clip replay: the page moved first"
python3 .github/blank.py clipmid.raw 0 $((BY-15)) $W $((BY+15)) 0 --same rest.raw 0.02 && pass "clip replay: the other rows stay still mid-drag (no jump)" || fail "clip replay: other rows moved mid-drag"
python3 .github/blank.py clipmid.raw 0 $((RY-15)) $W $((RY+15)) 0 --differs rest.raw 0.05 && pass "clip replay: the swiped row itself moved mid-drag" || fail "clip replay: the row did not move mid-drag"
python3 -c "import sys;b=open('clipmid.raw','rb').read();w=int.from_bytes(b[0:4],'little');h=int.from_bytes(b[4:8],'little');print(w,h)" 2>/dev/null
UI has 'content-desc="اختيار خط الاتصال' 5 && UI hasnt "1,240.500" 1 && pass "clip replay: letting go opens the line list, tab not switched" || fail "clip replay: no line list after the clip's swipe"
shot 04d-clip-replay-lines
adb shell input tap $((W/2)) $((H/12)); sleep 2
UI hasnt "اختيار خط الاتصال" 3 && [ "$(callstate)" = "mCallState=0" ] && pass "clip replay: tapping outside cancels, no call" || fail "clip replay: cancel did not work"
# نفس حركتك أسرع بمرة ونص: لسه الصف بروحه واتصال
adb logcat -c; replay $RY clip-1.20.txt 1.5
[ "$(startmode)" = "swipe start: mode=row" ] && UI has 'content-desc="اختيار خط الاتصال' 5 && pass "clip replay at 1.5x speed: still row-only and the line list" || fail "clip replay at 1.5x speed"
adb shell input tap $((W/2)) $((H/12)); sleep 2; UI hasnt "اختيار خط الاتصال" 2 >/dev/null || adb shell input keyevent BACK
# نفضة من أولها: الصفحة من أول لحظة (التبويب اللي جنبه يبان) وتبويب، من غير ما الصف يتحرك بروحه
backinbox; RY=$(rowy "See you after Asr"); BY=$(rowy "15555")
adb exec-out screencap > rest.raw; adb logcat -c; replay $RY fast.txt 1 60
adb exec-out cat /data/local/tmp/mid.raw > fastmid.raw
[ "$(startmode)" = "swipe start: mode=page" ] && python3 .github/blank.py fastmid.raw 0 $((BY-15)) $W $((BY+15)) 0 --differs rest.raw 0.05 && pass "flick from the start: the page moves from the first move" || fail "flick from the start: page did not move first"
UI hasnt "اختيار خط الاتصال" 2 && UI has "1,240.500" 5 && pass "flick from the start: switches tab, no call" || fail "flick from the start: no tab switch"
# سحبة خفيفة قصيرة يمين على محادثة فيها رقم: الصف بروحه، والترك وهي ماشية = تبويب
backinbox; RY=$(rowy "See you after Asr"); adb logcat -c; replay $RY light.txt
[ "$(startmode)" = "swipe start: mode=row" ] && [ "$(upresult)" = "result=tab" ] && UI hasnt "اختيار خط الاتصال" 2 && UI has "1,240.500" 5 && pass "light short swipe on a callable row: row moves, then tab" || fail "light short swipe: no tab"
# قصيرة على مهل وتقعد وتترك: الصف يرجع، لا تبويب ولا اتصال
backinbox; RY=$(rowy "See you after Asr"); adb logcat -c; replay $RY short.txt
[ "$(upresult)" = "result=nothing" ] && UI hasnt "اختيار خط الاتصال" 2 && UI hasnt "1,240.500" 2 && pass "short slow swipe held and let go: row goes back, nothing else" || fail "short slow swipe acted"
backinbox
# الإذن مرفوض: يفتح الرقم في تطبيق الاتصال من غير مكالمة
adb shell pm revoke $PKG android.permission.CALL_PHONE >/dev/null 2>&1
adb shell pm set-permission-flags $PKG android.permission.CALL_PHONE user-fixed >/dev/null 2>&1
# سحب الإذن يقفل التطبيق (أندرويد يديرها): نفتحوه من جديد
sleep 1; adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 3; backinbox
RY=$(rowy "See you after Asr"); echo "person row y after relaunch: $RY"; slow $RY 80
UI tap "desc:اتصال بـ*" 5; sleep 3
adb shell dumpsys activity activities | grep -E "topResumedActivity|mResumedActivity" | grep -qiE "dialer|contacts" && [ "$(callstate)" = "mCallState=0" ] && pass "swipe call: permission refused opens the dialer, no call" || fail "swipe call: refused permission path"
adb shell input keyevent BACK; sleep 1
adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 2
alive "main list after the dialer"
backinbox
# الإذن موجود: المكالمة تطلع من الخط المختار (على المحاكي)
adb shell pm clear-permission-flags $PKG android.permission.CALL_PHONE user-fixed >/dev/null 2>&1
adb shell pm grant $PKG android.permission.CALL_PHONE
adb logcat -c
RY=$(rowy "See you after Asr"); slow $RY 80
UI tap "desc:اتصال بـ*" 5
CALLED=no; for i in $(seq 1 10); do [ "$(callstate)" != "mCallState=0" ] && { CALLED=yes; break; }; sleep 1; done
[ $CALLED = yes ] && pass "swipe call: call placed after picking the line" || fail "swipe call: no call after picking the line"
adb logcat -d -s Rasaili:I | grep -q "swipe call: sub=[0-9]* account=true" && pass "swipe call: call goes through the chosen SIM's phone account" || fail "swipe call: phone account of the chosen line not used"
adb emu gsm cancel 0912345678 >/dev/null 2>&1; adb shell input keyevent KEYCODE_ENDCALL; sleep 3
adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 2
alive "main list after the call"
backinbox
# 1.20: آخر رمز تحقق لمِداد بس: أي تطبيق ثاني (هني الـshell) ياخذ جواب فاضي، والرمز ما يدخلش السجل
adb logcat -c
adb emu sms send 19564 "Your verification code is 771204"; sleep 6
R=$(adb shell content call --uri content://ly.emad.rasaili.otp --method latest 2>&1); echo "otp provider answer to shell: $R"
echo "$R" | grep -q "771204" && fail "otp hand-off: an app that isn't مِداد got the code" || pass "otp hand-off: an app that isn't مِداد gets nothing"
adb logcat -d | grep -q "771204" && fail "otp hand-off: the code shows in the system log" || pass "otp hand-off: the code never goes to the log"
case "$LPT" in ''|null) adb shell settings delete secure long_press_timeout >/dev/null 2>&1 ;; *) adb shell settings put secure long_press_timeout "$LPT" ;; esac
UI tap "19564" && sleep 3
alive "chat opens"
UI has "نسخ الرمز 482913" 2 && pass "chat shows messages within 2 seconds" || fail "copy-code chip missing"
shot 05-chat-code
UI tap "desc:رسالة عبر*" 6 >/dev/null 2>&1
adb shell input text "hello%sfrom%stest"; sleep 1
UI tap "desc:إرسال" && sleep 2
UI has 'content-desc="اختيار خط الإرسال"' 5 && pass "asks which line before sending" || fail "no line confirmation before send"
UI hasnt "الإرسال بأي خط" 2 && UI hasnt "التجوال" 2 && pass "line list has no title, no roaming label and no warning (1.19)" || fail "line list still has the title or the roaming words"
UI hasnt "هذا الشهر" 3 && pass "line dialog shows no message count (1.18)" || fail "line dialog still shows the monthly count"
UI has "5555" 2 >/dev/null 2>&1 && echo "INFO: emulator SIM reports its number" || echo "INFO: emulator SIM does not report its number"
shot 06a-confirm-line
UI tap "desc:إرسال عبر *" 5 || fail "could not pick the line"
sleep 1
UI has 'content-desc="تراجع عن الإرسال"' 3 && pass "undo bar after choosing the line" || fail "no undo bar after choosing the line"
shot 06a2-undo-bar
# النظام يطلب تأكيداً عند الإرسال لأرقام قصيرة مثل 19564 (نفس سلوك أي تطبيق رسائل) — بعد مهلة التراجع
UI tap "Send" 14 >/dev/null 2>&1 || UI tap "إرسال" 3 >/dev/null 2>&1; sleep 4
adb shell content query --uri content://sms --projection type:body | grep -q "hello from test" && pass "outgoing message saved" || fail "outgoing message not saved"
shot 06-chat-sent
ST=$(adb shell content query --uri content://sms --projection body:status | grep "hello from test")
echo "delivery status row: $ST"
echo "$ST" | grep -qE "status=(32|0)" && pass "delivery report requested for sent message" || fail "delivery report not requested"
alive "after sending"
# فشل الإرسال: وضع الطيران، لازم يطلع إشعار «فشل الإرسال» بزر إعادة الإرسال ويتسجّل في السجل
adb shell cmd connectivity airplane-mode enable; sleep 4
UI tap "desc:رسالة عبر*" 6 >/dev/null 2>&1
adb shell input text "fail%stest"; sleep 1
UI tap "desc:إرسال" && sleep 2
UI tap "desc:إرسال عبر *" 5 && sleep 2
UI tap "Send" 12 >/dev/null 2>&1 || UI tap "إرسال" 2 >/dev/null 2>&1; sleep 6
adb shell dumpsys notification --noredact | grep -q "لم يتم الإرسال" && pass "send failure notification (airplane mode)" || fail "no send failure notification"
adb shell dumpsys notification --noredact | grep -q "إعادة الإرسال" && pass "failure notification has a resend button" || fail "failure notification without resend button"
adb shell cmd statusbar expand-notifications; sleep 2
shot 06b-fail-notification
adb shell cmd statusbar collapse; sleep 1
adb shell cmd connectivity airplane-mode disable; sleep 8
alive "after send failure"
home

#@shared  (نغمة الخط ورقم الخط: الجزئين 2 و3 يحتاجوهم، فيشتغلوا في بدايتهم زي ما اشتغلوا هنا)
UI tap "desc:المزيد" && sleep 1 && UI tap "الضبط" && sleep 2
UI has "ضبط الرسائل" && UI has "فئات المحادثة" && seek "التقارير والإحصائيات" && seek "مزيد من الضبط" && pass "settings screen" || fail "settings screen"
shot 07-settings
up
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
# 1.18: رقم الخط يتكتب في صفحة الخط ويبان في «الإرسال بأي خط؟»
seek "رقم الخط"; UI tap "رقم الخط" 4 && sleep 2
UI tap "class:android.widget.EditText#1" 3 >/dev/null 2>&1; sleep 1
adb shell input text "0925123456"; sleep 1
UI tap "حفظ" 4 && sleep 2
seek "0925123456" && pass "line number saved on the line page" || fail "line number not saved"
shot 07b1-line-number
#@endshared
seek "معاينة إشعار التسليم"; UI tap "معاينة إشعار التسليم" 4 && sleep 3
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
UI has "fail test" 8 && UI has "لم يتم الإرسال" && pass "send failure listed in the log" || fail "send failure in log"
seek "السبب" && pass "failure reason in log" || fail "failure reason in log"
seek "hello from test" && seek "· بعد" && pass "delivered message with send and delivery time in log" || fail "delivery time missing in log"
shot 08a-delivery-log
UI tap "«hello" 4 && sleep 3
UI has "مراحل الرسالة" 6 && UI has "خرجت من جوالك" && UI has "وصلت إلى جوال" && pass "delivery details timeline" || fail "delivery details timeline"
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
seek "مزيد من الضبط"; UI tap "مزيد من الضبط" && sleep 2 && UI has "نسخ رمز التحقق تلقائياً" && pass "extra settings screen" || fail "extra settings screen"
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

#@part 2
# ===================== مزايا 1.11 =====================
TODAY=$(adb shell date +%d/%m/%Y | tr -d '\r')
MUTE0=$(adb logcat -d | grep "Muting recently noisy" | grep -c "ly.emad.rasaili")
# 1.12: مرسل اسمه فيه bank، وآخر رسالة منه رمز تحقق فيه مبلغ كبير و«لصالح» (ورمز من مرسل عادي قبله)
adb emu sms send Google "Your Google verification code is 552211"; sleep 3
adb emu sms send AlwahaBank "تم إيداع 200.000 د.ل في حسابكم. رصيدكم 1400.000 د.ل"; sleep 3
adb emu sms send AlwahaBank "رمز التحقق لعملية شراء بقيمة 600.000 د.ل لصالح متجر النور هو 731845"; sleep 3
adb emu sms send 16666 "تم خصم 95.000 د.ل من حسابكم لصالح محطة وقود الهواري. رصيدكم 905.000 د.ل"; sleep 3
adb emu sms send 16666 "تم خصم 95.000 د.ل من حسابكم لصالح محطة وقود الهواري. رصيدكم 905.000 د.ل"; sleep 3
adb emu sms send 16666 "تم خصم 500.000 د.ل لصالح حساب رقم 0011004521. رصيدكم 405.000 د.ل"; sleep 3
adb emu sms send 16666 "تم إيداع راتبك بقيمة 3250.000 LYD رصيدك الحالي: 3655.000LYD"; sleep 3
adb emu sms send 10110 "رصيدك الحالي هو 12.350 د.ل"; sleep 3
adb emu sms send 10110 "متبقي في باقتك 4.2 جيجا من 10 جيجا، تنتهي بتاريخ $TODAY"; sleep 3
adb emu sms send 0912345678 "0123456789012"; sleep 2
adb emu sms send 0912345678 "0925112349"; sleep 2
adb emu sms send 0912345678 "Asr prayer then coffee"; sleep 2
adb emu sms send 0912345678 "هذا موقع المحل: https://maps.google.com/?q=32.12031,20.08114"; sleep 2
for i in $(seq 1 30); do
  Q=$(adb shell content query --uri content://sms/inbox --projection body)
  echo "$Q" | grep -q "32.12031" && echo "$Q" | grep -q "3250.000" && echo "$Q" | grep -q "باقتك" && echo "$Q" | grep -q "731845" && break; sleep 1
done
sleep 5
N=$(adb shell dumpsys notification --noredact)
echo "$N" | grep -q "وصل الراتب" && pass "salary notification" || fail "no salary notification"
echo "$N" | grep -q "تنتهي اليوم" && pass "bundle expiry reminder" || fail "no bundle expiry reminder"
adb shell cmd statusbar expand-notifications; sleep 2; shot 14-salary-bundle-notifications; adb shell cmd statusbar collapse; sleep 1
# 1.14: الراتب والخصم الكبير والباقة يطلعوا بدون صوت بعد إشعار الرسالة، فنغمة الرسالة ما تنكتمش
MUTE1=$(adb logcat -d | grep "Muting recently noisy" | grep -c "ly.emad.rasaili")
adb logcat -d | grep "Muting recently noisy" | grep "ly.emad.rasaili" | tail -3
[ "$MUTE1" = "$MUTE0" ] && pass "no message tone muted by the salary, big-debit or bundle alerts" || fail "a message tone was muted by a companion alert ($MUTE0 -> $MUTE1)"
for t in "وصل الراتب" "تنبيه: خصم كبير" "تنتهي اليوم"; do
  echo "$N" | python3 .github/notif.py silent "$t" | grep -q yes && pass "«$t» shows without a sound of its own" || fail "«$t» still makes its own sound"
done

# ===================== 1.12: أي مرسل فيه bank في «المصارف» =====================
adb shell content query --uri content://sms/inbox --projection address:body | grep 731845 | grep -q "address=AlwahaBank" \
  && pass "SMS from the AlwahaBank sender saved" || fail "SMS from the AlwahaBank sender not saved"
echo "$N" | grep -q "نسخ 731845" && pass "bank code notification keeps its copy button" || fail "bank code notification has no copy button"
echo "$N" | grep -q "خصم 600.000" && fail "bank code raised a big debit alert" || pass "bank code raised no big debit alert"
home
UI tap "المصارف" 4 && sleep 3 && UI has "AlwahaBank" 6 && UI has "لعملية شراء" 4 \
  && pass "bank sender stays in the banks tab when its last message is a code" || fail "bank sender with a code left the banks tab"
shot 14g-banks-alwaha
UI tap "الأكواد" 4 && sleep 3 && UI has "731845" 6 && pass "last code card shows the bank code" || fail "bank code missing from the last code card"
UI hasnt "لعملية شراء" 4 && pass "bank conversation not listed under codes" || fail "bank conversation still listed under codes"
UI has "Google" 3 && pass "other code senders stay under codes" || fail "codes tab lost other senders"
shot 14h-codes-tab
UI tap "صندوق الوارد" 4 >/dev/null 2>&1; sleep 1

# ===================== 1.13: أسماء المصارف من غير bank، ورموز G- و123-456 =====================
adb emu sms send WAHDA "رمز التحقق الخاص بك هو 918273"; sleep 3
adb emu sms send Google "G-552299 is your Google verification code."; sleep 3
adb emu sms send WhatsApp "Your WhatsApp code: 123-456 Do not share this code with others"; sleep 3
for i in $(seq 1 20); do
  Q=$(adb shell content query --uri content://sms/inbox --projection body)
  echo "$Q" | grep -q "918273" && echo "$Q" | grep -q "G-552299" && echo "$Q" | grep -q "123-456" && break; sleep 1
done
sleep 3
N=$(adb shell dumpsys notification --noredact)
echo "$N" | grep -q "نسخ 918273" && pass "code from WAHDA keeps its copy button" || fail "code from WAHDA without copy button"
echo "$N" | grep -q "نسخ 552299" && pass "Google G- code recognised with copy button" || fail "Google G- code not recognised"
echo "$N" | grep -q "نسخ 123456" && pass "WhatsApp 123-456 code recognised with copy button" || fail "WhatsApp 123-456 code not recognised"
# 1.14: رموز التحقق (من المصرف أو غيره) على قناة الخط بنغمته، مش قناة «رموز التحقق» بالصوت الافتراضي
for t in "نسخ 918273" "نسخ 552299" "نسخ 123456"; do
  ch=$(echo "$N" | python3 .github/notif.py channel "$t")
  case "$ch" in line_*) pass "code notification «$t» plays the line tone ($ch)";; *) fail "code notification «$t» not on the line tone ($ch)";; esac
done
home
UI tap "المصارف" 4 && sleep 3 && UI has "WAHDA" 6 && pass "bank named without the word bank stays in banks" || fail "WAHDA not in the banks tab"
shot 14i-banks-wahda
UI tap "الأكواد" 4 && sleep 3 && UI has "Google" 6 && UI has "WhatsApp" 3 && pass "Google and WhatsApp codes listed under codes" || fail "Google or WhatsApp missing under codes"
UI hasnt "WAHDA" 4 && pass "WAHDA not listed under codes" || fail "WAHDA still listed under codes"
UI has "123456" 3 && pass "last code card shows the WhatsApp code" || fail "last code card without the WhatsApp code"
shot 14j-codes-google-whatsapp
UI tap "صندوق الوارد" 4 >/dev/null 2>&1; sleep 1

# ملخص أدق: المكررة، حسب الجهة، حساباتي، الراتب
home
UI tap "desc:المزيد" && sleep 1 && UI tap "ملخص الحسابات" && sleep 5
UI has "لم تُحتسب" 8 && UI has "مكررة" && pass "duplicate bank SMS not counted" || fail "duplicate bank SMS counted"
shot 14a-summary
SEEN=no; for k in 1 2 3 4 5; do UI hasnt "متجر النور" 4 >/dev/null || SEEN=yes; adb shell input swipe $((W/2)) $((H*2/3)) $((W/2)) $((H/3)) 300; sleep 1; done; up
[ $SEEN = no ] && pass "bank code not counted in the summary" || fail "bank code counted in the summary"
seek "المصروف حسب الجهة" && seek "محطة وقود الهواري" && pass "expense grouped by payee" || fail "expense by payee missing"
shot 14b-summary-payees
UI tap "desc:جهة محطة وقود الهواري" 4 && sleep 4 && UI has "حركات الجهة" 6 && UI has "95.000" && pass "payee movements screen" || fail "payee movements screen"
shot 14c-payee
adb shell input keyevent BACK; sleep 3
seek "حساباتي" && seek 'content-desc="إضافة حساب"' && UI tap "desc:إضافة حساب" 4 && sleep 2 && UI tap "class:android.widget.EditText#1" 4 && sleep 1 && adb shell input text "4521" && sleep 1 && UI tap "إضافة" 4 && sleep 6 || fail "add my account"
up
UI has "تحويل إلى حساباتك 500.000" 8 && pass "transfer to my own account not counted" || fail "own-account transfer still counted"
shot 14d-own-accounts
UI tap "عرض الحركات التي لم تُحتسب" 4 && sleep 4 && UI has "مكررة" 6 && UI has "تحويل إلى حسابك" && pass "excluded movements screen" || fail "excluded movements screen"
shot 14e-excluded
adb shell input keyevent BACK; sleep 3
seek "راتب " && UI tap "راتب " 4 && sleep 4 && UI has "آخر 6 أشهر" 6 && UI has "طريقة التعرّف على الراتب" && UI has "3,250.000" && pass "salary screen with 6-month chart" || fail "salary screen"
shot 14f-salary
home

# رصيد الخطوط وعدّاد الرسائل
UI tap "desc:المزيد" && sleep 1 && UI tap "الضبط" && sleep 2
seek "رصيد الخطوط"; UI tap "رصيد الخطوط" 4 && sleep 4
UI has "12.350" 8 && UI has "4.2 جيجا من 10" && pass "line balance and bundle card" || fail "line balance card"
UI has "تنتهي" 2 && UI has "تعبئة كرت" && pass "bundle expiry and recharge button" || fail "bundle expiry or recharge button"
shot 15a-lines
UI tap "تعبئة كرت" 4 && sleep 2 && UI has "تعبئة كرت ·" 4 && pass "recharge dialog" || fail "recharge dialog"
UI tap "إلغاء" 3 >/dev/null 2>&1; sleep 1
adb shell input keyevent BACK; sleep 2
seek "التقارير والإحصائيات"; UI tap "التقارير والإحصائيات" 4 && sleep 5
UI has "مجموع الشهر" 8 && UI has "مرسلة" && UI has "واردة" && UI has "فشلت" && pass "reports: month totals" || fail "reports: month totals"
UI has "0925123456" 3 && pass "reports: line shows its number" || fail "reports: line without its number"
shot 15b-reports
seek "المصارف" && seek "الأكواد" && seek "الأشخاص" && pass "reports: categories" || fail "reports: categories"
shot 15b2-reports-cats
seek "حسب اليوم" && pass "reports: by day" || fail "reports: by day"
down; shot 15b3-reports-days
adb shell input keyevent BACK; sleep 2
# 1.19: أسماء الخطوط داخل رسائلي بس: الاسم الطويل يتقص 20 حرف، الإشعارات تاخذ الاسم، واسم الشريحة في الجوال ما يتغيرش، والفاضي يرجعه
simnames() { adb shell dumpsys isub 2>/dev/null | grep -oE "displayName=[^,]*" | sort -u | tr '\n' ' '; }
SN0=$(simnames); echo "system SIM names before: $SN0"
seek "أسماء الخطوط"; UI tap "أسماء الخطوط" 4 && sleep 3
UI has "اسمها في الجوال:" 5 && pass "line names page lists lines with the SIM name" || fail "line names page"
shot 15b4-names
UI tap "اسمها في الجوال:" 4 && sleep 2
UI tap "class:android.widget.EditText#1" 3 >/dev/null 2>&1
adb shell input text "Work%sline%sname%swith%stoo%smany"; sleep 1
UI tap "=حفظ" 4; sleep 3
UI has "Work line name with" 5 && UI hasnt "too many" 2 && pass "line name saved and cut at 20 letters" || fail "line name not saved or not cut"
adb shell dumpsys notification | grep -q "رسائل Work line name with" && pass "line's notification channel takes the new name" || fail "notification channel kept the old name"
SN1=$(simnames); [ "$SN0" = "$SN1" ] && pass "system SIM name untouched" || fail "system SIM name changed ($SN0 -> $SN1)"
UI tap "Work line name with" 4 && sleep 2
UI tap "class:android.widget.EditText#1" 3 >/dev/null 2>&1
adb shell input keyevent KEYCODE_MOVE_END; adb shell input keyevent $(printf '67 %.0s' $(seq 1 25)); sleep 1
UI tap "=حفظ" 4; sleep 3
UI hasnt "Work line" 3 && UI has "اسمها في الجوال:" 2 && pass "empty name falls back to the SIM name" || fail "empty name did not fall back"
adb shell input keyevent BACK; sleep 2
home
(UI tap "الشركات" 4 || { UI tap "الأكواد" 4; sleep 2; adb shell input swipe 90 520 300 520 250; }) >/dev/null 2>&1; sleep 4
UI has "12.350 د.ل" 8 && pass "telecom tab shows the line balance" || fail "telecom tab line balance"
shot 15c-telecom-tab
UI tap "صندوق الوارد" 4 >/dev/null 2>&1; sleep 1

# داخل المحادثة: خريطة الموقع، النسخ بلمسة، البحث، ذكّرني بعدين، التراجع، إرسال موقعي
adb shell am start -W -n $PKG/.ChatActivity --es address 0912345678 >/dev/null; sleep 4
alive "chat with a person opens"
UI has "فتح في الخرائط" 8 && pass "incoming location shows a map card" || fail "no map card for incoming location"
shot 16a-chat-location-in
UI tap "0123456789012" 6 && sleep 2
UI has "رقم حساب" 4 && UI has 'content-desc="نسخ رقم حساب"' && pass "tap account number opens copy sheet" || fail "account number sheet"
shot 16b-account-sheet
UI tap "desc:نسخ رقم حساب" 4 >/dev/null 2>&1; sleep 1
UI tap "0925112349" 6 && sleep 2
UI has "رقم هاتف" 4 && UI has 'text="اتصال"' && pass "tap phone number opens call/copy sheet" || fail "phone number sheet"
UI tap "إغلاق" 3 >/dev/null 2>&1; sleep 1
UI tap "desc:المزيد" 4 && sleep 1 && UI tap "بحث في المحادثة" 4 && sleep 2
# كتابة adb أحياناً تلخبط أول حرف لو الكيبورد لسه ما جهزش («sar» بدل «asr»): نتأكد من النص، ولو غلط نمسحه ونعاود
for k in 1 2 3; do
  adb shell input text "asr"; sleep 3
  UI has 'text="asr"' 2 >/dev/null 2>&1 && break
  echo "search field text wrong, retyping"; UI tap "desc:مسح البحث" 3 >/dev/null 2>&1; sleep 1
done
UI has "2 من 2" 6 && pass "search inside the chat counts matches" || fail "in-chat search count"
shot 16c-chat-search
UI tap "desc:النتيجة السابقة" 4 && sleep 2 && UI has "1 من 2" 4 && pass "search arrows move between matches" || fail "search arrows"
shot 16d-chat-search-prev
UI tap "desc:إغلاق البحث" 4; sleep 2
UI has 'content-desc="خيارات الإرسال"' 4 && pass "search closes back to the chat" || fail "search did not close"
UI long "See you after Asr" 6 && sleep 2 && UI tap "ذكّرني لاحقاً" 4 && sleep 2
UI has "ذكّرني بالرسالة" 4 && pass "remind-me-later sheet" || fail "remind-me-later sheet"
shot 16e-remind-sheet
UI tap "desc:بعد ساعة" 4 && sleep 2
UI long "See you after Asr" 6 && sleep 2
UI has "إلغاء التذكير" 4 && pass "reminder saved on the message" || fail "reminder not saved"
adb shell input keyevent BACK; sleep 1
UI tap "desc:رسالة عبر*" 6 >/dev/null 2>&1
adb shell input text "undo%sme"; sleep 1
UI tap "desc:إرسال" 4 && sleep 2 && UI tap "desc:إرسال عبر *" 5
shot 16x-undo-bar
UI tap "desc:تراجع عن الإرسال" 4 && sleep 2 || fail "undo button"
UI has 'text="undo me"' 4 && pass "undo puts the text back in the box" || fail "undo did not restore the text"
sleep 6
adb shell content query --uri content://sms --projection body | grep -q "undo me" && fail "message was sent after undo" || pass "undo stopped the message"
UI tap "desc:إرسال" 4 && sleep 2 && UI tap "desc:إرسال عبر *" 5 && sleep 9
adb shell content query --uri content://sms --projection body | grep -q "undo me" && pass "message goes out after the undo time" || fail "message not sent after the undo time"
# 1.18: وقت العد زر الإرسال يبان ويبعث الرسالة توا؛ ونافذة الخط فيها رقم الخط من غير عدد الرسائل
adb shell input text "now%sme"; sleep 1
# مكان زر الإرسال قبل نافذة الخط (يقعد في نفس المكان وقت العد)، باش نلمسوه بسرعة قبل ما تخلص الخمس ثواني
P=$(UI pos "desc:إرسال" 4); echo "send button at: $P"
UI tap "desc:إرسال" 4 && sleep 2
UI has "0925123456" 3 && pass "line dialog shows the line number" || fail "line dialog without the line number"
UI hasnt "هذا الشهر" 2 && pass "line dialog without the monthly count" || fail "line dialog still shows the monthly count"
shot 16y-line-number
UI tap "desc:إرسال عبر *" 5
UI has 'content-desc="أرسل الآن"' 2 && pass "send button shows during the countdown" || fail "no send button during the countdown"
T0=$(date +%s); adb shell input tap $P; sleep 1.2
shot 16y2-send-now
echo "send-now tapped $(( $(date +%s) - T0 ))s after the check"
adb shell content query --uri content://sms --projection body:type | grep "now me" | grep -qE "type=(2|4|5|6)" && pass "send-now sent at once (before the 5 seconds)" || fail "send-now did not send at once"
# 1.19: تأثير «الفقاعة» والحركات شغالة: الرسالة تطلع وتبان، والدائرة ثم الصح، ومن غير انهيار
for s in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $s 1; done
adb shell input text "bubble%sfx"; sleep 1
UI tap "desc:إرسال" 4 && sleep 2 && UI tap "desc:إرسال عبر *" 5; sleep 1
P2=$(UI pos "desc:أرسل الآن" 3); [ -n "$P2" ] && adb shell input tap $P2
FX=no; for i in $(seq 1 12); do UI has 'content-desc="أُرسلت"' 1 >/dev/null 2>&1 && { FX=yes; break; }; done
UI has "bubble fx" 4 && pass "bubble effect: the sent message shows in its place" || fail "bubble effect: message missing"
[ $FX = yes ] && pass "bubble effect: check mark once the network confirms" || fail "bubble effect: no check mark"
alive "chat alive with animations on"
shot 16z-bubble
for s in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $s 0; done
UI hasnt 'content-desc="تراجع عن الإرسال"' 2 && pass "undo bar gone after send-now" || fail "undo bar still showing after send-now"
sleep 5
adb shell dumpsys input_method | grep -q "mInputShown=true" && { adb shell input keyevent BACK; sleep 2; }
adb shell cmd location set-location-enabled true >/dev/null 2>&1
adb emu geo fix 20.06893 32.11712; sleep 2
UI tap "desc:خيارات الإرسال" 4 && sleep 1 && UI tap "إرسال موقعي" 4 && sleep 3
adb emu geo fix 20.06893 32.11712; sleep 3
UI has "32.11712, 20.06893" 20 && pass "location sheet shows the current position" || fail "location sheet without position"
sleep 4; shot 16f-location-sheet
UI tap "desc:إرسال الموقع" 4 && sleep 2 && UI tap "desc:إرسال عبر *" 5 && sleep 9
adb shell content query --uri content://sms --projection body | grep -q "maps.google.com/?q=32.11712,20.06893" && pass "location sent as a maps link" || fail "location not sent"
UI has 'content-desc="خريطة الموقع"' 6 && pass "sent location shows a map" || fail "no map on the sent location"
sleep 3; shot 16g-location-sent
# جدولة كل سنة بالهجري
UI tap "desc:رسالة عبر*" 6 >/dev/null 2>&1
adb shell input text "eid%stest"; sleep 1
UI tap "desc:المزيد" 4 && sleep 1 && UI tap "جدولة رسالة" 4 && sleep 2
UI tap "اختيار الوقت" 4 && sleep 2
UI tap "OK" 5 && sleep 2 && UI tap "OK" 5 && sleep 2
UI has "موعد الرسالة" 5 && pass "schedule dialog with repeat choices" || fail "schedule repeat dialog"
HL=$(python3 .github/hijri.py 2>/dev/null)
echo "expected hijri date: $HL"
[ -n "$HL" ] && UI has "التاريخ الهجري $HL" 4 && pass "hijri date under the date ($HL)" || fail "hijri date (expected $HL)"
shot 17a-schedule-hijri
UI tap "desc:كل سنة بالهجري" 4 && sleep 1 && UI tap "جدولة" 4 && sleep 2
UI tap "لاحقاً" 3 >/dev/null 2>&1; sleep 1
home
UI tap "desc:المزيد" && sleep 1 && UI tap "الرسائل المجدولة" && sleep 3
UI has "كل سنة هجرية" 6 && UI has "$HL" && pass "hijri yearly message in the scheduled list" || fail "hijri yearly message not listed"
shot 17b-scheduled-list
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

# المنبهات: التذكير والرسالة المجدولة مسجّلين كمنبه دقيق في وقتهم، وصاحي المنبه نفسه يطلع الإشعار ويبعت الرسالة
A=$(adb shell dumpsys alarm | grep -A3 "ly.emad.rasaili/.Receivers")
echo "$A" | grep "origWhen=" | head -5
C=$(echo "$A" | grep "type=RTC_WAKEUP" | grep -c "exactAllowReason=")
[ "$C" -ge 2 ] && pass "reminder and scheduled message are set as exact alarms ($C)" || fail "exact alarms not set ($C)"
adb root; sleep 4; adb wait-for-device; sleep 2; adb shell id
for id in 1 2 3; do adb shell 'am broadcast -n ly.emad.rasaili/.Receivers\$Alarm --el id '$id' --es kind remind' 2>&1 | tail -2; done
for i in $(seq 1 10); do adb shell dumpsys notification --noredact | grep -q "تذكير ·" && break; sleep 2; done
N=$(adb shell dumpsys notification --noredact)
echo "$N" | grep -q "تذكير ·" && pass "reminder notification when its alarm fires" || fail "reminder notification"
echo "$N" | grep -q "بعد ساعة" && pass "reminder has the «بعد ساعة» button" || fail "reminder without «بعد ساعة»"
adb shell cmd statusbar expand-notifications; sleep 2; shot 18-reminder-notification; adb shell cmd statusbar collapse; sleep 1
adb shell 'am broadcast -n ly.emad.rasaili/.Receivers\$Alarm --el id 1' 2>&1 | tail -2
for i in $(seq 1 15); do adb shell content query --uri content://sms --projection body:type | grep "eid test" | grep -qE "type=(2|4)" && break; sleep 2; done
adb shell content query --uri content://sms --projection body:type | grep "eid test" | grep -qE "type=(2|4)" && pass "scheduled message sends when its alarm fires" || fail "scheduled message not sent"
adb logcat -d -s Rasaili | tail -8
home
UI tap "desc:المزيد" && sleep 1 && UI tap "الرسائل المجدولة" && sleep 3
UI has "1449" 6 && UI has "كل سنة هجرية" && pass "next send moves to the same hijri day next year" || fail "next hijri year not computed"
shot 18b-scheduled-next-year
home

#@part 3
# 1.15: رسالة انبعتت من برا «رسائلي» (زي «رفض مع رسالة» من شاشة الاتصال، اللي يبعتها الجوال بدون طلب تقرير):
# تفاصيلها في السجل تقول السبب الصحيح، مش «شغّل طلب تقرير تسليم»
NOW=$(( $(adb shell date +%s | tr -d '\r') * 1000 ))
# الكتابة في الرسائل من برا تطبيق الرسائل الافتراضي تنتجاهل بصمت: نرجعو مستخدم الاختبار العادي (مش root) ونعطوه إذن الكتابة
adb unroot >/dev/null 2>&1; sleep 4; adb wait-for-device; sleep 2; adb shell id | cut -c1-40
adb shell appops set com.android.shell WRITE_SMS allow
adb shell content insert --uri content://sms/sent --bind address:s:0911222333 --bind body:s:call-reject-reply --bind date:l:$NOW --bind type:i:2 --bind read:i:1
if ! adb shell content query --uri content://sms --projection body | grep -q "call-reject-reply"; then
  echo "content insert ignored; trying the messages database directly"
  adb root >/dev/null 2>&1; sleep 4; adb wait-for-device; sleep 2
  DB=$(adb shell "ls /data/user_de/0/com.android.providers.telephony/databases/mmssms.db /data/data/com.android.providers.telephony/databases/mmssms.db 2>/dev/null" | head -1 | tr -d '\r')
  adb shell "sqlite3 $DB \"INSERT INTO sms(address,body,date,date_sent,type,read,seen,status,thread_id) VALUES('0911222333','call-reject-reply',$NOW,$NOW,2,1,1,-1,0);\"" 2>&1 | head -3
fi
adb shell content query --uri content://sms --projection body | grep -q "call-reject-reply" && pass "reply sent outside the app is in the phone's messages" || fail "could not add the outside reply"
UI tap "desc:المزيد" && sleep 1 && UI tap "الضبط" && sleep 2 && seek "سجل التسليم" && UI tap "سجل التسليم" 4 && sleep 3
UI tap "«call-reject-reply" 6 && sleep 3
UI has "مراحل الرسالة" 6 && UI has "رفض مع رسالة" 4 && pass "log explains a reply sent outside the app has no report" || fail "log does not explain the outside reply"
UI hasnt "شغّل «طلب تقرير تسليم»" 3 && pass "no wrong advice to turn on delivery reports" || fail "wrong advice to turn on delivery reports"
shot 18c-outside-reply-details
home

# ===================== 1.15: «رفض مع رسالة» من رسائلي (زر فوق المكالمة، يرفضها ويبعت الرد بتقرير) =====================
adb shell cmd role add-role-holder android.app.role.CALL_SCREENING $PKG 0
for i in $(seq 1 15); do adb shell cmd role get-role-holders android.app.role.CALL_SCREENING | grep -q $PKG && break; sleep 1; done
adb shell pm grant $PKG android.permission.ANSWER_PHONE_CALLS
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
UI tap "desc:المزيد" && sleep 1 && UI tap "الضبط" && sleep 2 && seek "رفض المكالمات برسالة" && UI tap "رفض المكالمات برسالة" 4 && sleep 3
UI has "إذن معرّف المتصل: مسموح" 6 && UI has "إذن المكالمات: مسموح" 2 && UI has "إذن الظهور فوق التطبيقات: مسموح" 2 \
  && pass "reject-with-message settings: all permissions allowed" || fail "reject-with-message settings: permissions not shown as allowed"
UI has "سأعاود الاتصال بك." 3 && pass "ready replies listed" || fail "ready replies missing"
shot 19a-callreply-settings
seek "+ إضافة رد" && UI tap "+ إضافة رد" 4 && sleep 2 && UI tap "class:android.widget.EditText#1" 4 && sleep 1 && adb shell input text "test%sreply%s15" && sleep 1 && UI tap "حفظ" 4 && sleep 2
seek "test reply 15" && pass "new ready reply saved" || fail "new ready reply not saved"
home; adb shell input keyevent HOME; sleep 2
cpill() { adb shell dumpsys window windows | python3 .github/overlay.py RasailiCallReply 2>/dev/null; }
adb emu gsm call 0911333777
P=""; for i in $(seq 1 15); do P=$(cpill); [ -n "$P" ] && break; sleep 1; done
[ -n "$P" ] && pass "رسائلي button over the incoming call" || fail "no رسائلي button over the incoming call"
sleep 1; shot 19b-call-button
[ -n "$P" ] && adb shell input tap $P; sleep 3
UI has "رفض مع رسالة" 8 && UI has "test reply 15" 3 && pass "reply sheet shows the ready replies" || fail "reply sheet did not open"
shot 19c-call-sheet
UI tap "سأعاود الاتصال بك." 5; sleep 2
for i in $(seq 1 15); do adb emu gsm list | grep -q 0911333777 || break; sleep 1; done
adb emu gsm list | grep -q 0911333777 && { fail "call not rejected by رسائلي"; adb emu gsm cancel 0911333777; } || pass "call rejected by رسائلي"
S=""; for i in $(seq 1 40); do S=$(adb shell content query --uri content://sms --projection address:body:type:status | grep 0911333777); echo "$S" | grep -q "status=0" && break; sleep 1; done
echo "$S"
echo "$S" | grep -q "status=0" && pass "reply to the rejected call delivered (report came back)" || fail "reply to the rejected call has no delivery report"
home
UI tap "desc:المزيد" && sleep 1 && UI tap "الضبط" && sleep 2 && seek "سجل التسليم" && UI tap "سجل التسليم" 4 && sleep 3
UI tap "«سأعاود" 6 && sleep 3
UI has "رفضت المكالمة واخترت الرد" 6 && UI has "رد على مكالمة رفضتها" 3 && pass "delivery log marks the reply to a rejected call" || fail "delivery log does not mark the call reply"
shot 19d-call-log
home
UI tap "0911333777" 6 && sleep 3 && UI has "رد على مكالمة رفضتها" 6 && pass "chat shows the call-reply tag" || fail "chat without the call-reply tag"
shot 19e-call-chat
home

# ===================== 1.16: ترتيب التبويبات (ضغطة طويلة، صفحة الترتيب، السحب بالمقبض، الإخفاء) =====================
# الشاشة 320×640: التبويبات الأخيرة برا الشاشة، فنفتحوها من قائمة «تصفية» (التبويب المختار يبان في الشريط)
pick() { UI tap "desc:تصفية" 4 && sleep 2 && UI tap "=$1" 4; sleep 2; }
adb emu sms send 17777 "عرض خاص: اشترك الان واربح جائزة"; sleep 6
home
UI tap "=صندوق الوارد" 6; sleep 2
UI hasnt "17777" 3 && pass "offers chat stays out of the inbox while its tab is shown" || fail "offers chat in the inbox while its tab is shown"
pick "العروض"
UI has "17777" 8 && pass "offers chat in the offers tab" || fail "offers chat missing from the offers tab"
shot 20a-offers-tab
# نرجعو لصندوق الوارد من «تصفية» (الشريط كان متزحلق لآخر تبويب، و«صندوق الوارد» برا الشاشة)
pick "الكل"
UI sel "صندوق الوارد" 4 >/dev/null
# ضغطة طويلة على «المصارف» ← «خلّيه الأول»
UI long "=المصارف" 5; sleep 2
UI has "حرّكه لليسار" 4 && UI has "إخفاء التبويب" 2 && UI has "ترتيب التبويبات…" 2 && pass "long-press tab menu" || fail "long-press tab menu"
shot 20b-tab-menu
UI tap "=اجعله الأول" 4; sleep 2
UI before "المصارف" "صندوق الوارد" 5 && pass "bank tab moved first" || fail "bank tab not moved first"
shot 20c-bank-first
# قائمة «تصفية» بنفس الترتيب، ومنها نفتح «العروض»
UI tap "desc:تصفية" 4 && sleep 2 && UI before "المصارف" "الكل" 4 && pass "filter menu follows the new order" || fail "filter menu order"
UI tap "=العروض" 4; sleep 2
# ضغطة طويلة على «العروض» ← «إخفاء التبويب»: يختفي ومحادثاته ترجع لصندوق الوارد
UI long "=العروض" 5; sleep 2
UI tap "=إخفاء التبويب" 4; sleep 4
UI hasnt "العروض" 3 && pass "offers tab hidden" || fail "offers tab still shown"
UI tap "=صندوق الوارد" 4; sleep 2
UI has "17777" 6 && pass "hidden offers tab: its chats show in the inbox" || fail "offers chats lost after hiding the tab"
shot 20d-offers-hidden
# السحب بين التبويبات يمشي بالترتيب الجديد: من «المصارف» (الأول) إصبع لليمين = التالي «صندوق الوارد»
UI tap "=المصارف" 4; sleep 2
UI sel "المصارف" 4 && pass "bank tab selected" || fail "bank tab not selected"
adb shell input swipe 90 520 300 520 250; sleep 3
UI sel "صندوق الوارد" 5 && pass "swiping goes to the next tab in the new order" || fail "swiping does not follow the new order"
# صفحة «ترتيب التبويبات» من الضبط
UI tap "desc:المزيد" && sleep 1 && UI tap "الضبط" && sleep 2
UI has "يبدأ بـ«المصارف» · تبويب واحد مخفي" 5 && pass "settings summary shows the new order" || fail "settings summary"
UI tap "=ترتيب التبويبات" 4 && sleep 3
UI has "ظاهر دائماً" 5 && seek "مخفي · محادثاته في صندوق الوارد" && pass "tab order screen with the hidden tab" || fail "tab order screen"
shot 20e-taborder
sleep 2; UI hasnt "فئة تلقائية" 3 && pass "chat counts under the tab names" || fail "no chat counts under the tab names"
seek "يفتح التطبيق على" && pass "open-on choices shown" || fail "open-on choices missing"
# السحب بالمقبض ≡: «الأكواد» فوق «المصارف»
up; sleep 1
read X1 Y1 <<< "$(UI pos "desc:اسحب لترتيب الأكواد" 5)"
read X2 Y2 <<< "$(UI pos "desc:اسحب لترتيب المصارف" 3)"
echo "drag from $X1,$Y1 to above ${Y2:-?}"
[[ "${Y1:-}" =~ ^[0-9]+$ && "${Y2:-}" =~ ^[0-9]+$ ]] && adb shell input swipe $X1 $Y1 $X1 $((Y2 - 30)) 1800; sleep 2
UI before "الأكواد" "المصارف" 4 && pass "drag by the handle reorders the tabs" || fail "drag by the handle did not reorder"
shot 20f-dragged
# «آخر تبويب فتحته»
seek "آخر تبويب فتحته" && UI tap "=آخر تبويب فتحته" 4; sleep 1
UI sel "آخر تبويب فتحته" 3 && pass "open-on choice saved" || fail "open-on choice"
home
UI before "الأكواد" "المصارف" 5 && pass "main tabs follow the dragged order" || fail "main tabs do not follow the dragged order"
pick "الأشخاص"
adb shell input keyevent HOME; sleep 2; adb shell am force-stop $PKG; sleep 1
adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 3
UI sel "الأشخاص" 6 && pass "opens on the last tab opened" || fail "does not open on the last tab opened"
shot 20g-open-last
# «أول تبويب في الترتيب»
UI tap "desc:المزيد" && sleep 1 && UI tap "الضبط" && sleep 2 && UI tap "=ترتيب التبويبات" 4 && sleep 3
seek "أول تبويب في الترتيب" && UI tap "=أول تبويب في الترتيب" 4; sleep 1
adb shell input keyevent HOME; sleep 2; adb shell am force-stop $PKG; sleep 1
adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 3
UI sel "الأكواد" 6 && pass "opens on the first tab in the order" || fail "does not open on the first tab"
# «رجّع الترتيب الأصلي»: الترتيب يرجع وكل التبويبات تظهر
UI tap "desc:المزيد" && sleep 1 && UI tap "الضبط" && sleep 2 && UI tap "=ترتيب التبويبات" 4 && sleep 3
seek "استعادة الترتيب الأصلي" && UI tap "=استعادة الترتيب الأصلي" 4 && sleep 2 && UI tap "=استعادة" 4; sleep 3
UI before "صندوق الوارد" "المصارف" 4 && pass "reset restores the original order" || fail "reset did not restore the order"
seek "يفتح التطبيق على"; UI hasnt "مخفي · محادثاته في صندوق الوارد" 3 && pass "reset shows every tab again" || fail "a tab is still hidden after reset"
shot 20h-reset
home
UI tap "=صندوق الوارد" 4; sleep 2
UI hasnt "17777" 3 && pass "offers tab back: its chats out of the inbox again" || fail "offers chats still in the inbox after reset"
home

#@end
# ويدجت ونشاط مقفول: يجب ألا ينهار شيء
adb shell am broadcast -a android.appwidget.action.APPWIDGET_UPDATE -n $PKG/.Widgets\$CodeWidget >/dev/null 2>&1 || true
sleep 2
if adb logcat -d | grep -A3 "FATAL EXCEPTION" | grep -q "$PKG"; then
  adb logcat -d | grep -A40 "FATAL EXCEPTION"; fail "crash in log"
else pass "no crash in log"; fi
[ $FAIL = 0 ] && echo "ALL TESTS PASSED" || { echo "TESTS FAILED"; exit 1; }
