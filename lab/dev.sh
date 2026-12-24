adb install -r "$(find a -name app-debug.apk)"; adb install -r "$(find a -name app-debug-androidTest.apk)"
adb shell mkdir -p /data/local/tmp/laqta; adb push a/s/. /data/local/tmp/laqta/ > /dev/null; adb shell chmod -R a+rX /data/local/tmp/laqta
mkdir -p dev; adb logcat -c
adb shell am instrument -w -r -e class ly.emad.laqta.lab.$1 ly.emad.laqta.lab.test/androidx.test.runner.AndroidJUnitRunner > dev/inst.txt 2>&1
adb logcat -d > dev/logcat.txt; grep -E "AndroidRuntime|Transformer|LAQTA|DefaultVideoFrame" dev/logcat.txt | head -400 > dev/crash.txt
adb root > /dev/null; sleep 3; adb wait-for-device; adb pull /sdcard/Android/data/ly.emad.laqta.lab/files dev/ | tail -1
python3 .github/tools/inst-summary.py dev/inst.txt
