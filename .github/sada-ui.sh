#!/usr/bin/env bash
# اختبارات الشاشات والقص والدمج والتفريغ (androidTest) على نفس المحاكي
P=ly.emad.sada
adb install -r -d -g app-debug.apk || { echo "FAIL: install debug"; exit 1; }
adb install -r -g app-debug-androidTest.apk || { echo "FAIL: install test apk"; exit 1; }
for p in RECORD_AUDIO READ_CONTACTS READ_PHONE_STATE READ_PHONE_NUMBERS READ_CALL_LOG POST_NOTIFICATIONS READ_MEDIA_AUDIO; do adb shell pm grant $P android.permission.$p 2>/dev/null; done
adb shell appops set $P MANAGE_EXTERNAL_STORAGE allow 2>/dev/null
adb shell settings put secure enabled_accessibility_services $P/$P.CallConnectorService
adb shell settings put secure accessibility_enabled 1
adb shell rm -rf /sdcard/Android/data/$P/files/shots
# تسجيلات كيوب وسامسونج وهمية في مجالدهم الحقيقية (لاختبار التبويبات)
python3 - <<'PY'
import math, struct, wave
for name, secs, f in (("ext1.wav", 6, 440), ("ext2.wav", 7, 660)):
    w = wave.open(name, "wb"); w.setnchannels(1); w.setsampwidth(2); w.setframerate(16000)
    w.writeframes(b"".join(struct.pack("<h", int(9000 * math.sin(2 * math.pi * f * i / 16000))) for i in range(16000 * secs))); w.close()
PY
# كلام حقيقي (نفس عينة الاختبارات) لملفات كيوب اللي فيها حديث، ونغمة رنين (425 هرتز ثانية وتسكت 4) للي ما ردّوش
mkdir -p /tmp/apk && unzip -o -q app-debug-androidTest.apk assets/speech.mp3 -d /tmp/apk && TALK=/tmp/apk/assets/speech.mp3
ls -la "$TALK" || { echo "FAIL: no speech sample"; exit 1; }
python3 - <<'PY2'
import math, random, struct, wave
w = wave.open("ring.wav", "wb"); w.setnchannels(1); w.setsampwidth(2); w.setframerate(16000)
fr = []
for i in range(16000 * 25):
    t = i / 16000.0
    on = (t % 5.0) < 1.0
    v = (7000 * math.sin(2 * math.pi * 425 * t) if on else 0) + random.gauss(0, 40)
    fr.append(struct.pack("<h", int(max(-32767, min(32767, v)))))
w.writeframes(b"".join(fr)); w.close()
PY2
CUBE=/sdcard/Android/media/com.catalinagroup.callrecorder/CubeCallRecorder/All
adb shell mkdir -p /sdcard/Recordings/Call "$CUBE"
adb push ext1.wav "/sdcard/Recordings/Call/Call recording محمد_241222_101530.wav"
adb push "$TALK" "$CUBE/علي (0912223344) 2026-12-22 09-00-00.mp3"
adb push "$TALK" "$CUBE/Call@هدى_20261222080000.mp3"
adb push "$TALK" "$CUBE/0915550001 2026-12-22 06-00-00.mp3"
adb push ring.wav "$CUBE/0916660009 2026-12-22 05-00-00.wav"
# جهات اتصال بصيغ أرقام مختلفة عن اللي في التسجيلات (+218 / 00218 / 09)
addc() {
  adb shell content insert --uri content://com.android.contacts/raw_contacts --bind account_type:s: --bind account_name:s: >/dev/null 2>&1
  RID=$(adb shell content query --uri content://com.android.contacts/raw_contacts --projection _id | tr -d '\r' | grep -o '_id=[0-9]*' | tail -1 | cut -d= -f2)
  adb shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$RID --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:'$1'" >/dev/null 2>&1
  adb shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$RID --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:'$2' --bind data2:i:2" >/dev/null 2>&1
}
addc "سالم بوزيد" "+218 91-555-0001"
addc "عادل الفيتوري" "00218917770002"
addc "نوري" "0917770003"
adb shell content query --uri content://com.android.contacts/data/phones --projection display_name:data1 | tail -4
adb shell ls -la /sdcard/Recordings/Call "$CUBE"
adb logcat -c
# التقسيم على أكثر من محاكي في نفس الوقت: SHARDS = عدد الأجزاء، SHARD = رقم الجزء (بدونهم = كل الاختبارات)
SH=""; [ -n "${SHARDS:-}" ] && SH="-e numShards $SHARDS -e shardIndex ${SHARD:-0}"
adb shell am instrument -w -r $SH $P.test/androidx.test.runner.AndroidJUnitRunner > inst.log 2>&1
cat inst.log | grep -E "INSTRUMENTATION_STATUS: (class|test)=|INSTRUMENTATION_STATUS_CODE|INSTRUMENTATION_CODE|^OK|FAILURES|Tests run|AssertionError|Exception" | head -150
adb logcat -d -v brief | grep -E "SadaTest|SadaAsr|SadaDiag|AndroidRuntime" | tail -200 > ui-logcat.txt
cat ui-logcat.txt | grep -E "SadaTest|SadaAsr|AndroidRuntime" | tail -40
mkdir -p shots && adb pull /sdcard/Android/data/$P/files/shots/. shots/ >/dev/null 2>&1; ls shots
BULK=0
# فحص الـ 2500 تسجيل يكفي مرة وحدة: على الجزء 0 بس
if [ -n "${SHARDS:-}" ] && [ "${SHARD:-0}" != 0 ]; then
  if grep -q "^OK (" inst.log; then echo "UI TESTS PASSED"; exit 0; else echo "==== FULL ===="; tail -120 inst.log; exit 1; fi
fi
echo "## مجلد كيوب فيه 2500 تسجيل: القائمة لازم تبان وما تتعطلش"
CUBEDOC=/sdcard/Documents/CubeCallRecorder/All
adb shell mkdir -p "$CUBEDOC"
adb push "$TALK" /sdcard/Download/bulk.mp3 >/dev/null
adb shell 'i=0; while [ $i -lt 2500 ]; do n=$((10000000+i)); cp /sdcard/Download/bulk.mp3 "'$CUBEDOC'/زبون $i (09$n) 2026-11-20 10-00-00.mp3"; i=$((i+1)); done'
# 400 ملف اسمها رقم بس (زي كيوب لما الرقم مش محفوظ): هذول اللي كانوا يأخروا القائمة بعد كل مكالمة
adb shell 'i=0; while [ $i -lt 400 ]; do n=$((1000000+i)); cp /sdcard/Download/bulk.mp3 "'$CUBEDOC'/092$n 2026-11-19 09-00-00.mp3"; i=$((i+1)); done'
adb shell "ls '$CUBEDOC' | wc -l"
adb shell am force-stop $P
adb shell settings put secure enabled_accessibility_services $P/$P.CallConnectorService
adb shell settings put secure accessibility_enabled 1
adb logcat -c
T0=$(date +%s)
adb shell am start -W -n $P/.MainActivity >/dev/null
DONE=""
for k in $(seq 1 90); do
  L=$(adb logcat -d -s SadaDiag | grep "القراءة كاملة" | tail -1)
  [ -n "$L" ] && { DONE="$L"; break; }
  sleep 1
done
T1=$(date +%s)
echo "$DONE"
if [ -n "$DONE" ] && [ $((T1-T0)) -le 30 ]; then echo "PASS: 2500 Cube files read in $((T1-T0)) s"; else echo "FAIL: 2500 Cube files not read within 30 s ($((T1-T0)) s)"; BULK=1; fi
sleep 2
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; UIX=$(adb shell cat /sdcard/ui.xml)
if echo "$UIX" | grep -q "لاحقًا"; then   # إيقاف التطبيق بالقوة يطفّي الموصّل، فتطلع رسالة تفعيله فوق القائمة
  adb shell input keyevent KEYCODE_BACK; sleep 1
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; UIX=$(adb shell cat /sdcard/ui.xml)
fi
echo "$UIX" | grep -oE "كيوب [0-9]+" | head -2
N=$(echo "$UIX" | grep -oE "كيوب [0-9]+" | head -1 | grep -oE "[0-9]+")
if [ -n "$N" ] && [ "$N" -ge 2500 ]; then echo "PASS: Cube tab shows $N"; else echo "FAIL: Cube tab count '$N'"; BULK=1; fi
echo "$UIX" | grep -qE "زبون|0921000" && echo "PASS: Cube rows listed" || { echo "FAIL: list empty with 2500 Cube files"; echo "$UIX" | grep -oE 'text="[^"]{2,40}"' | head -15; BULK=1; }
adb shell screencap -p /sdcard/bulk.png; adb pull /sdcard/bulk.png shot-bulk-cube.png >/dev/null 2>&1

echo "## بعد ما تقفل الخط: جهات الاتصال تتبدل (أندرويد يكتب آخر اتصال)، والقائمة لازم تبان على طول"
adb shell input keyevent HOME; sleep 2
addc "زبون جديد" "0925559999"
sleep 1
adb logcat -c
adb shell am start -W -n $P/.MainActivity >/dev/null
for k in $(seq 1 30); do adb logcat -d -s SadaDiag | grep -q "الأسماء جت بعد العرض" && break; sleep 1; done
SHOWN=$(adb logcat -d -s SadaDiag | grep -o "القائمة بانت في [0-9]* مل.*" | tail -1)
NAMEMS=$(adb logcat -d -s SadaDiag | grep -o "الأسماء جت بعد العرض في [0-9]* مل.*" | tail -1)
echo "   $SHOWN"; echo "   $NAMEMS"
MS=$(echo "$SHOWN" | grep -oE "[0-9]+" | head -1)
if [ -n "$MS" ] && [ "$MS" -le 800 ]; then echo "PASS: list shown in $MS ms after contacts changed (2900 Cube files)"; else echo "FAIL: list took '${MS:-?}' ms after contacts changed"; BULK=1; fi
adb logcat -d | grep -E "FATAL EXCEPTION" -A3 | grep -q "$P" && { echo "FAIL: crash with 2500 files"; BULK=1; }
adb shell rm -rf "$CUBEDOC"

if grep -q "^OK (" inst.log && [ $BULK = 0 ]; then echo "UI TESTS PASSED"; else echo "==== FULL ===="; tail -120 inst.log; exit 1; fi
