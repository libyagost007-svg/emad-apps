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
adb logcat -c
adb shell am instrument -w -r $P.test/androidx.test.runner.AndroidJUnitRunner > inst.log 2>&1
cat inst.log | grep -E "INSTRUMENTATION_STATUS: (class|test)=|INSTRUMENTATION_STATUS_CODE|INSTRUMENTATION_CODE|^OK|FAILURES|Tests run|AssertionError|Exception" | head -150
adb logcat -d -v brief | grep -E "SadaTest|SadaAsr|SadaDiag|AndroidRuntime" | tail -200 > ui-logcat.txt
cat ui-logcat.txt | grep -E "SadaTest|SadaAsr|AndroidRuntime" | tail -40
mkdir -p shots && adb pull /sdcard/Android/data/$P/files/shots/. shots/ >/dev/null 2>&1; ls shots
if grep -q "^OK (" inst.log; then echo "UI TESTS PASSED"; else echo "==== FULL ===="; tail -120 inst.log; exit 1; fi
