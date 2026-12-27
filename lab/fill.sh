# lab/fill.sh <class#methods|class> : تجهيز المحاكي وتشغيل اختبارات التعبئة
export PATH="$ANDROID_HOME/platform-tools:$PATH"; mkdir -p dev
adb install -r -g "$(find apks -name app-debug.apk)"; adb install -r "$(find apks -name app-debug-androidTest.apk)"
for a in bank compose-old compose-new flutter; do [ -f lab-apks/$a.apk ] && adb install -r lab-apks/$a.apk; done
adb push lab-apks/bank.apk /data/local/tmp/bank.apk; adb push lab-apks/bank-fake.apk /data/local/tmp/bank-fake.apk
gh release download midad-v3.1.16 -p '*.apk' -D mine || true; for f in mine/*.apk; do adb install -r -g "$f" || echo "not installed: $f"; done
[ -z "$2" ] || { adb root; sleep 3; adb shell "setprop persist.sys.locale $2; stop; start"; sleep 5; for i in $(seq 1 60); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 20; adb shell input keyevent 82; }
# المحاكي يجيب إعدادات قوقل وسط الجولة ويصفّر التعبئة: نوقفوها وقت التجربة
adb shell cmd device_config set_sync_disabled_for_tests persistent || adb shell device_config set_sync_disabled_for_tests persistent || true
adb shell pm disable-user --user 0 com.google.android.gms || true; sleep 5
adb shell cmd autofill set log_level verbose || true
adb logcat -G 16M; adb logcat -c; (adb logcat -v time > dev/logcat.txt &)
adb shell am instrument -w -r -e class "$1" ly.emad.idara.test/androidx.test.runner.AndroidJUnitRunner > dev/inst.txt 2>&1 || true
adb pull /sdcard/Android/data/ly.emad.idara/files/fill dev/shots > /dev/null || true
grep -aE "ly.emad|Autofill|AndroidRuntime|FillLab|RoamTest" dev/logcat.txt | tail -c 3000000 > dev/log.txt; rm -f dev/logcat.txt
python3 .github/tools/inst-summary.py dev/inst.txt | tee dev/summary.txt; exit ${PIPESTATUS[0]}
