#!/usr/bin/env bash
# اختبارات الشاشات والقص والدمج والتفريغ (androidTest) على نفس المحاكي
P=ly.emad.sada
adb install -r -d -g app-debug.apk || { echo "FAIL: install debug"; exit 1; }
adb install -r -g app-debug-androidTest.apk || { echo "FAIL: install test apk"; exit 1; }
for p in RECORD_AUDIO READ_CONTACTS READ_PHONE_STATE READ_CALL_LOG POST_NOTIFICATIONS READ_MEDIA_AUDIO; do adb shell pm grant $P android.permission.$p 2>/dev/null; done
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
CUBE=/sdcard/Android/media/com.catalinagroup.callrecorder/CubeCallRecorder/All
adb shell mkdir -p /sdcard/Recordings/Call "$CUBE"
adb push ext1.wav "/sdcard/Recordings/Call/Call recording محمد_241222_101530.wav"
adb push ext1.wav "$CUBE/علي (0912223344) 2026-12-22 09-00-00.wav"
adb push ext2.wav "$CUBE/Call@هدى_20261222080000.wav"
adb shell ls -la /sdcard/Recordings/Call "$CUBE"
adb logcat -c
adb shell am instrument -w -r $P.test/androidx.test.runner.AndroidJUnitRunner > inst.log 2>&1
cat inst.log | grep -E "INSTRUMENTATION_STATUS: (class|test)=|INSTRUMENTATION_STATUS_CODE|INSTRUMENTATION_CODE|^OK|FAILURES|Tests run|AssertionError|Exception" | head -150
adb logcat -d -v brief | grep -E "SadaTest|SadaAsr|SadaDiag|AndroidRuntime" | tail -200 > ui-logcat.txt
cat ui-logcat.txt | grep -E "SadaTest|SadaAsr|AndroidRuntime" | tail -40
mkdir -p shots && adb pull /sdcard/Android/data/$P/files/shots/. shots/ >/dev/null 2>&1; ls shots
BULK=0
echo "## مجلد كيوب فيه 2500 تسجيل: القائمة لازم تبان وما تتعطلش"
CUBEDOC=/sdcard/Documents/CubeCallRecorder/All
adb shell mkdir -p "$CUBEDOC"
adb push ext1.wav /sdcard/Download/bulk.wav >/dev/null
adb shell 'i=0; while [ $i -lt 2500 ]; do n=$((10000000+i)); cp /sdcard/Download/bulk.wav "'$CUBEDOC'/زبون $i (09$n) 2026-11-20 10-00-00.wav"; i=$((i+1)); done'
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
echo "$UIX" | grep -q "زبون" && echo "PASS: Cube rows listed" || { echo "FAIL: list empty with 2500 Cube files"; BULK=1; }
adb shell screencap -p /sdcard/bulk.png; adb pull /sdcard/bulk.png shot-bulk-cube.png >/dev/null 2>&1
adb logcat -d | grep -E "FATAL EXCEPTION" -A3 | grep -q "$P" && { echo "FAIL: crash with 2500 files"; BULK=1; }
adb shell rm -rf "$CUBEDOC"

if grep -q "^OK (" inst.log && [ $BULK = 0 ]; then echo "UI TESTS PASSED"; else echo "==== FULL ===="; tail -120 inst.log; exit 1; fi
