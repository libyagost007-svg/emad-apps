#!/bin/bash
# صدى 1.02 على المحاكي: كم ياكل معالج وهو ساكت، وهو يستقبل أحداث الإتاحة من تطبيقات ثانية، ومع ملفات كيوب.
APK=$1; P=ly.emad.sada
adb install -r -g "$APK" >/dev/null && echo "installed $APK"
adb shell dumpsys battery unplug; echo "battery: $(adb shell dumpsys battery | grep -E "AC powered|USB powered" | tr -d "\r" | tr "\n" " ")"
adb shell settings put secure enabled_accessibility_services $P/$P.CallConnectorService
adb shell settings put secure accessibility_enabled 1
adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 10
adb shell input keyevent HOME; sleep 10
pid=$(adb shell pidof $P | tr -d '\r'); echo "pid=$pid"
cpu() { adb shell cat /proc/$pid/stat | tr -d '\r' | awk '{print $14+$15}'; }
# وقت المعالج لكل خيط (الاسم والوقت): نعرفوا شن اللي ياكل
threads() { adb shell "for t in /proc/$pid/task/*; do echo \$(cat \$t/comm) \$(awk '{print \$14+\$15}' \$t/stat); done" | tr -d '\r' | sort -k2 -n -r | head -12; }
hz=$(adb shell getconf CLK_TCK 2>/dev/null | tr -d '\r'); hz=${hz:-100}
ms() { echo $(( $1 * 1000 / hz )); }
churn() { # نفس الحركة كل مرة: تمرير في الإعدادات (تتبدل محتويات الشاشة باستمرار)
  adb shell am start -W -a android.settings.SETTINGS >/dev/null; sleep 2
  for i in $(seq 1 40); do adb shell input swipe 540 1700 540 500 250; adb shell input swipe 540 500 540 1700 250; done
  adb shell input keyevent HOME; sleep 2
}
c0=$(cpu); sleep 90; c1=$(cpu); echo "RESULT idle_90s_ms=$(ms $((c1-c0)))"
c0=$(cpu); churn; c1=$(cpu); echo "RESULT churn_connector_on_ms=$(ms $((c1-c0)))"
adb shell settings put secure enabled_accessibility_services "\"\""; adb shell settings put secure accessibility_enabled 0; sleep 4
pid2=$(adb shell pidof $P | tr -d '\r'); echo "pid after disabling connector=$pid2"; pid=${pid2:-$pid}
c0=$(cpu); churn; c1=$(cpu); echo "RESULT churn_connector_off_ms=$(ms $((c1-c0)))"
adb shell settings put secure enabled_accessibility_services $P/$P.CallConnectorService; adb shell settings put secure accessibility_enabled 1; sleep 4
# كيوب: 2000 ملف اسمها رقم بس (زي جوالك)، أول فتح وثاني فتح
D=/sdcard/Documents/CubeCallRecorder/All; adb shell mkdir -p $D
adb push "$2" /sdcard/Download/b.mp3 >/dev/null
adb shell 'i=0; while [ $i -lt 2000 ]; do n=$((1000000+i)); cp /sdcard/Download/b.mp3 "'$D'/092$n 2026-11-19 09-00-00.mp3"; i=$((i+1)); done'
pid=$(adb shell pidof $P | tr -d '\r')
c0=$(cpu); adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 150; c1=$(cpu); echo "RESULT cube_first_open_150s_ms=$(ms $((c1-c0)))"
adb shell input keyevent HOME; sleep 3
echo "threads before second open:"; threads
c0=$(cpu); adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 60; c1=$(cpu); echo "RESULT cube_second_open_60s_ms=$(ms $((c1-c0)))"
echo "threads after second open (ticks):"; threads
adb shell input keyevent HOME; sleep 2
c0=$(cpu); sleep 60; c1=$(cpu); echo "RESULT after_closing_60s_ms=$(ms $((c1-c0)))"
echo "threads after closing:"; threads
adb logcat -d -s SadaDiag | grep -E "كيوب|مكتبة" | tail -6
adb shell dumpsys batterystats $P 2>/dev/null | grep -iE "wake lock|Wakelock|Job|Sync|Foreground service" | head -15
