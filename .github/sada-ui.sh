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
if grep -q "^OK (" inst.log; then echo "UI TESTS PASSED"; else echo "==== FULL ===="; tail -120 inst.log; exit 1; fi
