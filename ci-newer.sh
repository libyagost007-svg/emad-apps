#!/bin/bash
# أندرويد 16 و17 (هاتفه One UI 9 = أندرويد 17): الحفظ، فتح الملف المحفوظ، التصوير، و«ممسوح ضوئيًا»
set -x
O=$PWD/out; mkdir -p $O; adb root; sleep 4; adb wait-for-device; adb logcat -c
adb shell settings put global hide_error_dialogs 1; adb shell wm size 720x1600; adb shell wm density 280; sleep 45; adb shell input keyevent 4; adb shell input keyevent 3
adb install -r app/build/outputs/apk/debug/app-debug.apk; adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell getprop ro.build.version.sdk > $O/sdk.txt; adb shell getprop ro.build.version.release >> $O/sdk.txt
T=ly.emad.nasikh.ScenarioTest
C=$T#s44_manualMode,$T#s45_askAfterEach,$T#s48_scanLook,$T#s49_modesInPageView,$T#s50_saveToOwnFolder,$T#s24_exportPdfOrImages,$T#s25_shareSheet,$T#s51_picturesInGallery,$T#s52_oldPicturesMove,$T#s53_eachPictureOwnPage,$T#s54_privatePictures,$T#s55_rotateAfterShot,$T#s56_rotatePicked
timeout 2400 adb shell am instrument -w -e debug false -e class $C ly.emad.nasikh.test/androidx.test.runner.AndroidJUnitRunner | tee $O/test.txt
adb pull /sdcard/Android/data/ly.emad.nasikh/files/scen $O/
adb logcat -d | grep -E "nasikh|AndroidRuntime|DEBUG  " | tail -150 > $O/logcat.txt
exit 0
