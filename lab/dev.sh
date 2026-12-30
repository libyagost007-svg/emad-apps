# lab/dev.sh <class> : one test class on the emulator, everything it saw kept in dev/
export PATH="$ANDROID_HOME/platform-tools:$PATH"; A=ly.emad.retry; adb install -r -g a/app-debug.apk; adb install -r -g a/app-debug-androidTest.apk
for s in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $s 0; done
for i in $(seq 1 25); do l=$(adb shell cat /proc/loadavg | cut -d. -f1); [ "${l:-9}" -lt 4 ] && break; sleep 4; done; echo "load $l after $((i*4)) s"
timeout 1500 adb shell am instrument -w -r -e class $A.$1 $A.test/androidx.test.runner.AndroidJUnitRunner > dev/inst.txt 2>&1 || echo "TIME UP" >> dev/inst.txt
timeout 90 adb pull /sdcard/Android/data/$A/files dev/ | tail -1
python3 .github/tools/inst-summary.py dev/inst.txt | tee dev/summary.txt; test ${PIPESTATUS[0]} = 0; echo $? > dev/code
