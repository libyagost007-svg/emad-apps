mkdir -p shots
adb shell settings put global hide_error_dialogs 1; sleep 45
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c
C=ly.emad.roam.rased.RasedDeviceTest
timeout 400 adb shell am instrument -w -r -e class $C#t98_windowCloses,$C#t99_windowStays ly.emad.roam.test/androidx.test.runner.AndroidJUnitRunner > shots/repro-inst.txt 2>&1
adb logcat -d -s REPRO:E > shots/repro.txt
cat shots/repro.txt; tail -5 shots/repro-inst.txt
exit 0
