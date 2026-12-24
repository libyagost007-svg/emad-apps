#!/usr/bin/env bash
P=ly.emad.roam; mkdir -p shots; O=shots/probe-$1.txt
b() { adb shell am broadcast -a $P.PROBE -n $P/.ProbeReceiver --es m "$1" >/dev/null; }
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
{ adb shell getprop ro.build.version.release; adb shell getprop ro.build.version.sdk; } > $O
adb logcat -c
adb shell settings put secure enabled_accessibility_services $P/$P.GuardService; adb shell settings put secure accessibility_enabled 1
sleep 6; adb shell input keyevent HOME
for m in plain covernow cover; do adb shell am force-stop com.android.settings; adb shell input keyevent HOME; sleep 1; b $m; sleep 21; adb exec-out screencap -p > shots/probe-$1-$m.png; adb shell input keyevent HOME; done
# الصورة الثابتة: تسجيل للشاشة كلها، والحركات شغالة زي جوال حقيقي
for a in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $a 1; done
adb shell am force-stop com.android.settings; adb shell input keyevent HOME; sleep 2; b snap; sleep 11
adb shell screenrecord --time-limit 14 --bit-rate 12000000 /sdcard/snap.mp4 & sleep 16; adb pull /sdcard/snap.mp4 shots/snap-$1.mp4
echo "== recents after snap" >> $O; adb shell dumpsys activity recents | grep -E "Recent #|baseIntent|intent=\{" | head -12 >> $O
b watch; sleep 3; b state; sleep 2
echo "== before" >> $O; adb shell settings list global | grep -i network_mode >> $O; adb shell cmd phone get-allowed-network-types-for-users -s 0 >> $O 2>&1
# 3G/2G فقط، ثم كل الأنواع
G3=00000000000000001000111110101111; ALL=11001111101111111111
adb shell cmd phone set-allowed-network-types-for-users -s 0 $G3 >> $O 2>&1; sleep 25
echo "== after 3G" >> $O; adb shell settings list global | grep -i network_mode >> $O; adb shell cmd phone get-allowed-network-types-for-users -s 0 >> $O 2>&1; b state; sleep 2
adb logcat -d -s RoamProbe:I | tail -5 >> $O
adb shell cmd phone set-allowed-network-types-for-users -s 0 $ALL >> $O 2>&1; sleep 25
echo "== after ALL" >> $O; adb shell settings list global | grep -i network_mode >> $O; adb shell cmd phone get-allowed-network-types-for-users -s 0 >> $O 2>&1; b state; sleep 2
echo "== log" >> $O; adb logcat -d | grep -E "RoamProbe|Background activity|BackgroundActivityStart|BAL_|balAllowed" >> $O
exit 0
