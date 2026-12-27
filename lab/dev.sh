# lab/dev.sh <classes> : test classes on the emulator, everything they saw kept in dev/
export PATH="$ANDROID_HOME/platform-tools:$PATH"; A=ly.emad.qabas; mkdir -p dev; adb install -r a/app-debug.apk; adb install -r a/app-debug-androidTest.apk
adb shell settings put secure show_ime_with_hard_keyboard 1; adb shell svc power stayon true
for s in window_animation_scale transition_animation_scale; do adb shell settings put global $s 0; done
adb logcat -G 8M; adb logcat -c; (adb logcat -v threadtime > dev/logcat.txt &)
# a phone that has just started is busy with itself: the tests wait until it is calm
for i in $(seq 1 25); do l=$(adb shell cat /proc/loadavg | cut -d. -f1); [ "${l:-9}" -lt 4 ] && break; sleep 4; done; echo "load $l after $((i*4)) s"
CL=""; for c in ${1//,/ }; do CL="$CL,$A.$c"; done
# between rounds one test can be asked for by name; never in a full round
case "$COMMIT_MSG" in *"[part:"*) o=$(printf %s "$COMMIT_MSG" | sed -n "s/.*\[only:\([A-Za-z0-9_]*\)\].*/\1/p" | head -1); [ -z "$o" ] || CL="$CL#$o";; esac
timeout ${2:-1500} adb shell am instrument -w -r -e class ${CL#,} $A.test/androidx.test.runner.AndroidJUnitRunner > dev/inst.txt 2>&1 || echo "TIME UP" >> dev/inst.txt
grep -E "AndroidRuntime|QABASTEST|F DEBUG|F libc|ANR in" dev/logcat.txt | head -400 > dev/crash.txt
timeout 90 adb pull /sdcard/Android/data/$A/files dev/ | tail -1
cp emu.log dev/ 2>/dev/null; free -m | tail -2; python3 .github/tools/inst-summary.py dev/inst.txt | tee dev/summary.txt; test ${PIPESTATUS[0]} = 0; echo $? > dev/code
