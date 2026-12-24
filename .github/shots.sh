#!/usr/bin/env bash
mkdir -p shots
adb shell settings put global hide_error_dialogs 1
sleep 45
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c
R=ly.emad.roam.test/androidx.test.runner.AndroidJUnitRunner
acc() { adb shell settings put secure enabled_accessibility_services '""'; sleep 3; }
C=ly.emad.roam.rased.RasedDeviceTest; L=""
for t in $(grep -oE "void t(01|06|07|13|32|33|34|40|50|65|66|67|68|69)_[A-Za-z0-9]+" app/src/androidTest/java/ly/emad/roam/rased/RasedDeviceTest.java | sed 's/void //'); do L="$L,$C#$t"; done
timeout 500 adb shell am instrument -w -r -e class "${L#,}" $R > shots/rased.txt 2>&1
python3 .github/tools/inst-summary.py shots/rased.txt | tee shots/sum-rased.txt
acc
timeout 200 adb shell am instrument -w -r -e class ly.emad.roam.Preview130Test $R > shots/prev.txt 2>&1
acc
C=ly.emad.roam.GuardFlowTest; L=""
for t in $(grep -oE "void t(97|98)[0-9]_[A-Za-z0-9]+" app/src/androidTest/java/ly/emad/roam/GuardFlowTest.java | sed 's/void //') t961_everyTabFitsWithoutScrolling t20_samsungLockNumericEsimWithHiddenMarks t97_modeOneUiNamatAlShabakaSecondLine; do L="$L,$C#$t"; done
timeout 700 adb shell am instrument -w -r -e class "${L#,}" $R > shots/inst.txt 2>&1
python3 .github/tools/inst-summary.py shots/inst.txt | tee shots/sum.txt
adb logcat -d -s RoamTest:E | grep -E "SPEED|FIT" > shots/speed.txt
adb pull /sdcard/Android/data/ly.emad.roam/files/shots/. shots/
exit 0
