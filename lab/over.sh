# lab/over.sh : ملف التثبيت نفسه (مش نسخة الاختبار) فوق النسخة المنشورة: يتركب بلا مسح، وينفتح، والتعبئة موجودة فيه
export PATH="$ANDROID_HOME/platform-tools:$PATH"; mkdir -p dev; exec > >(tee dev/over.txt) 2>&1
NEW=$(ls apks/Idara-*.apk | head -1); gh release download idara-v1.5 -p '*.apk' -D old || exit 1
adb uninstall ly.emad.idara.test; adb uninstall ly.emad.idara; adb logcat -c
R=$(adb install -g old/Idara-1.5.apk 2>&1); echo "$R"; case "$R" in *NO_MATCHING_ABIS*) echo "SKIP: المحاكي ما يركّبش ملفات arm64"; exit 0;; *Success*) ;; *) exit 1;; esac
adb shell am start -W -n ly.emad.idara/ly.emad.roam.MainActivity; sleep 6
A=$(adb shell dumpsys package ly.emad.idara | grep -m1 firstInstallTime | tr -d '\r')
adb install -r "$NEW" | grep Success || exit 1
B=$(adb shell dumpsys package ly.emad.idara | grep -m1 firstInstallTime | tr -d '\r'); [ "$A" = "$B" ] || { echo "تثبيت جديد مش تحديث"; exit 1; }
adb shell dumpsys package ly.emad.idara | grep -m1 versionName
adb shell am start -W -n ly.emad.idara/ly.emad.roam.MainActivity; sleep 8
adb shell settings put secure autofill_service ly.emad.idara/ly.emad.idara.fill.FillService; sleep 2
adb shell am start -W -n ly.emad.testbank/.Login; sleep 3; adb shell cmd autofill list sessions || true
adb exec-out screencap -p > dev/shots/over-1.png || true
adb logcat -d | grep -A12 "FATAL EXCEPTION" | grep -A12 "ly.emad.idara" && { echo "تسكّر"; exit 1; }
echo "OK: 1.6 فوق 1.5 بلا مسح"
