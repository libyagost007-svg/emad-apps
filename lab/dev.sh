# lab/dev.sh <classes> : test classes on the emulator, everything they saw kept in dev/
export PATH="$ANDROID_HOME/platform-tools:$PATH"; A=ly.emad.darb; mkdir -p dev; adb install -r a/app-debug.apk; adb install -r a/app-debug-androidTest.apk
adb shell settings put secure show_ime_with_hard_keyboard 1; adb shell svc power stayon true
for s in window_animation_scale transition_animation_scale; do adb shell settings put global $s 0; done
# a phone that has just started is busy with itself, its screen can stay black for 20 s: the tests wait until it is calm
L=x; C=0; for i in $(seq 1 75); do P=$(adb shell pidof com.google.android.gms.persistent | tr -d '\r'); [ -n "$P" ] && [ "$P" = "$L" ] && C=$((C+1)) || C=0; L=$P; [ $C -ge 12 ] && break; sleep 2; done; echo "calm after $i looks"
adb logcat -G 8M; adb logcat -c; (adb logcat -v threadtime > dev/logcat.txt &)
CL=""; for c in ${1//,/ }; do CL="$CL,$A.$c"; done
took() { grep -c 'Killing.*darb.*depends on provider com.google.android.gms' dev/logcat.txt; }   # Google's own services restart once on a new phone and Android closes every app that uses them: only then the tests start over
for go in 1 2 3; do K=$(took); timeout ${2:-1500} adb shell am instrument -w -r -e class ${CL#,} $A.test/androidx.test.runner.AndroidJUnitRunner > dev/inst.txt 2>&1 || echo "TIME UP" >> dev/inst.txt; grep -q "Process crashed" dev/inst.txt && [ "$(took)" -gt "$K" ] || break; echo "closed with Google's services, once more from the start"; sleep 25; adb shell pm clear $A; done
grep -E "AndroidRuntime|DARBTEST|F DEBUG|F libc|ANR in" dev/logcat.txt | head -400 > dev/crash.txt
timeout 90 adb pull /sdcard/Android/data/$A/files dev/ | tail -1
python3 .github/tools/inst-summary.py dev/inst.txt | tee dev/summary.txt; test ${PIPESTATUS[0]} = 0; echo $? > dev/code
