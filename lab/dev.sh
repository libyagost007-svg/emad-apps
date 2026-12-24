# lab/dev.sh <class> : one test class on the emulator, everything it saw kept in dev/
A=ly.emad.laqta; adb install -r "$(find a -name app-debug.apk)"; adb install -r "$(find a -name app-debug-androidTest.apk)"
adb shell mkdir -p /data/local/tmp/laqta; adb push a/s/. /data/local/tmp/laqta/ > /dev/null; [ -d model ] && adb push model/. /data/local/tmp/laqta/ > /dev/null; adb shell chmod -R a+rX /data/local/tmp/laqta
adb shell settings put global hide_error_dialogs 1; for i in 1 2 3; do adb shell am force-stop com.google.android.apps.nexuslauncher; sleep 3; done; mkdir -p dev; adb logcat -G 8M; adb logcat -c
timeout ${2:-1500} adb shell am instrument -w -r -e class $A.$1 $A.test/androidx.test.runner.AndroidJUnitRunner > dev/inst.txt 2>&1
adb logcat -d > dev/logcat.txt; grep -E "AndroidRuntime|LAQTA|laqta|F DEBUG|F libc" dev/logcat.txt | head -300 > dev/crash.txt
adb root > /dev/null; sleep 3; adb wait-for-device; adb shell rm -rf /sdcard/Android/data/$A/files/speech; adb pull /sdcard/Android/data/$A/files dev/ | tail -1
python3 .github/tools/inst-summary.py dev/inst.txt; echo $? > dev/code
