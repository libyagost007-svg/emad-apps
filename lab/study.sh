# lab/study.sh : install, enable the third-party accessibility service, run the capture study, keep everything in dev/
export PATH="$ANDROID_HOME/platform-tools:$PATH"; A=ly.emad.qabas; mkdir -p dev
adb install -r a/app-debug.apk; adb install -r a/app-debug-androidTest.apk
adb shell svc power stayon true; adb shell wm dismiss-keyguard
for s in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $s 0; done
# enable the plain third-party accessibility service (Tree) the same way a user would from Settings
adb shell settings put secure enabled_accessibility_services "$A/$A.study.Tree"
adb shell settings put secure accessibility_enabled 1
adb shell appops set $A PROJECT_MEDIA allow 2>/dev/null || true
sleep 3
adb logcat -G 8M; adb logcat -c; (adb logcat -v threadtime > dev/logcat.txt &)
# a phone that has just started is busy with itself: wait until it is calm
for i in $(seq 1 25); do l=$(adb shell cat /proc/loadavg | cut -d. -f1); [ "${l:-9}" -lt 4 ] && break; sleep 4; done; echo "load $l after $((i*4)) s"
timeout ${1:-1500} adb shell am instrument -w -r -e class $A.MechStudyTest $A.test/androidx.test.runner.AndroidJUnitRunner > dev/inst.txt 2>&1 || echo "TIME UP" >> dev/inst.txt
grep -E "AndroidRuntime|QABASTEST|TREE|F DEBUG|F libc|ANR in|OTHERAPP" dev/logcat.txt | head -500 > dev/crash.txt
# pull every file the Tree service and the test wrote (node dumps, screenshots, tables)
timeout 150 adb pull /sdcard/Android/data/$A/files dev/ | tail -1
echo "=== study.txt ==="; cat dev/files/study.txt 2>/dev/null || true
echo "=== table.txt ==="; cat dev/files/table.txt 2>/dev/null || true
python3 .github/tools/inst-summary.py dev/inst.txt | tee dev/summary.txt; test ${PIPESTATUS[0]} = 0; echo $? > dev/code
