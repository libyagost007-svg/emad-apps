#!/bin/bash
# يقطع شبكة المحاكي فعلًا ثم يرجعها، ويتحقق أن رَصَد اكتشف الضياع والعودة وحده.
set -u
adb logcat -c
adb shell am instrument -w -e class ly.emad.rasad.RadioE2ETest ly.emad.rasad.test/androidx.test.runner.AndroidJUnitRunner > /tmp/e2e.txt 2>&1 &
PID=$!
for i in $(seq 1 120); do adb logcat -d -s RasadE2E:I | grep -q READY && break; sleep 1; done
echo "رَصَد جاهز، نقطع الشبكة…"
adb emu gsm voice unregistered; adb emu gsm data unregistered
sleep 20
echo "نرجع الشبكة…"
adb emu gsm voice home; adb emu gsm data home
wait $PID
cat /tmp/e2e.txt
grep -q "^OK (1 test)" /tmp/e2e.txt
