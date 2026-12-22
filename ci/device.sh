#!/bin/bash
# يشغّل اختبارات الجهاز على المحاكي، ويسحب صور الشاشات والسجل حتى لو فشل اختبار.
set -u
mkdir -p shots
adb shell am instrument -w -r ly.emad.rased.test/androidx.test.runner.AndroidJUnitRunner > /tmp/inst.txt 2>&1
cat /tmp/inst.txt
adb pull /sdcard/Android/data/ly.emad.rased/files/shots/. shots/ > /dev/null 2>&1 || true
adb logcat -d -s RasedTest:I Rased:W AndroidRuntime:E > shots/logcat.txt || true
grep -E "PASS|REAL|OCR|notifications" shots/logcat.txt | head -80 || true
grep -q "^OK (" /tmp/inst.txt
