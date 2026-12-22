#!/bin/bash
# يشغّل اختبارات الجهاز على المحاكي، ويسحب صور الشاشات والسجل حتى لو فشل اختبار.
set -u
mkdir -p shots
adb shell am instrument -w -r ly.emad.souq.test/androidx.test.runner.AndroidJUnitRunner > /tmp/inst.txt 2>&1
cat /tmp/inst.txt
adb pull /sdcard/Android/data/ly.emad.souq/files/shots/. shots/ > /dev/null 2>&1 || true
adb logcat -d -s SouqTest:I Souq:W > shots/logcat.txt || true
grep -E "LIVE|DISCOVER|TURKI" shots/logcat.txt | head -80 || true
grep -q "^OK (" /tmp/inst.txt
