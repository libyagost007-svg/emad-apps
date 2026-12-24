#!/usr/bin/env bash
mkdir -p shots
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
C=ly.emad.roam.rased.RasedDeviceTest
L=""
for t in t01_homeShowsEveryLineWithConfirmedCodes t02_detailShowsRingUsageAndForecast t05_codesTestWalksMenuButNeverPicksMoneyOptions t08_alertLimitsEditable t14_screensForReview t15_cardsTopButtonsLowNoScroll t16_progressShowsStepCodeAndDone t17_noNetworkSaysSoKeepsLastReadingAndStops t33_codeCheckRunsInquiryOnlyAndKeepsWorking t35_serviceFromCompanyWindowOptionsAndConfirm t53_coverShowsEachValueAsItIsRead t54_ourShareIsShorterThanTheOldFixedWaits t55_slowNetworkTurnsOrangeThenRecovers t56_noReplyIsRedAndKeepsLastReading t57_stopMidwayCancelsAndNothingElseIsDialed t60_twoLinesSameOperatorAreNamed; do L="$L,$C#$t"; done
adb logcat -c
timeout 700 adb shell am instrument -w -r -e class "${L#,}" ly.emad.roam.test/androidx.test.runner.AndroidJUnitRunner > shots/inst.txt 2>&1
python3 .github/tools/inst-summary.py shots/inst.txt
adb logcat -d -s RasedTest:I | grep BENCH > shots/bench.txt
adb pull /sdcard/Android/data/ly.emad.roam/files/shots/. shots/
adb shell am force-stop ly.emad.roam
adb shell am start -n ly.emad.roam/.MainActivity; sleep 4
for i in 1 2 3 4 5; do adb exec-out screencap -p > shots/main-$i.png; adb shell input swipe 200 1400 1100 1400 150; sleep 2; done
rm -f shots/*.apk; exit 0
