# lab/dev.sh <classes> : test classes on the emulator, everything they saw kept in dev/
A=ly.emad.matn; mkdir -p dev; adb install -r "$(find a -name app-debug.apk)"; adb install -r "$(find a -name app-debug-androidTest.apk)"
[ -f a/midad.apk ] && [ "$2" = midad ] && adb install -r a/midad.apk
adb shell settings put global hide_error_dialogs 1; adb shell settings put secure show_ime_with_hard_keyboard 1
for i in 1 2 3; do adb shell am force-stop com.google.android.apps.nexuslauncher; sleep 2; done; adb logcat -G 8M; adb logcat -c
timeout ${3:-1500} adb shell am instrument -w -r -e class $1 $A.test/androidx.test.runner.AndroidJUnitRunner > dev/inst.txt 2>&1
# still running when time was up: what was every thread doing?
if [ $? = 124 ]; then echo "TIME UP" >> dev/inst.txt; timeout 20 adb root; sleep 3; timeout 20 adb shell "kill -3 \$(pidof $A)"; sleep 4; timeout 40 adb pull /data/anr dev/ | tail -1; timeout 20 adb shell top -b -n 1 | head -25 > dev/top.txt; fi
timeout 60 adb logcat -d > dev/logcat.txt; grep -E "AndroidRuntime|MATNTEST|F DEBUG|F libc|lowmemorykiller|ANR in" dev/logcat.txt | head -300 > dev/crash.txt
timeout 60 adb pull /sdcard/Android/data/$A/files dev/ | tail -1
python3 .github/tools/inst-summary.py dev/inst.txt; echo $? > dev/code
