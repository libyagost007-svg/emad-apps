A=ly.emad.docslab; mkdir -p dev; adb install -r a/app-debug.apk; adb install -r a/app-debug-androidTest.apk
adb shell mkdir -p /data/local/tmp/docslab; adb push a/corpus/. /data/local/tmp/docslab/ > /dev/null; adb shell chmod -R a+rX /data/local/tmp/docslab
adb shell settings put global hide_error_dialogs 1; adb logcat -c; ls a/midad.apk && adb install a/midad.apk
for t in a1_typing_ed a2_typing_field5 a3_typing_field100 a4_typing_edit a5_typing_blocks b1_ime b12_real_keyboard b2_fuzz b3_justify b31_justify_cursor b4_hamza b5_compose_field_clip c1_pdf_out c11_pdf_text c2_print d1_import d2_khana_reader e1_db f1_app; do
  timeout 240 adb shell am instrument -w -r -e class "$A.LabTest#$t" $A.test/androidx.test.runner.AndroidJUnitRunner > dev/$t.txt 2>&1; echo "$t code=$? $(grep -cE '^OK' dev/$t.txt)" >> dev/run.txt; done
adb logcat -d | grep -E "AndroidRuntime|F DEBUG|F libc" | head -200 > dev/crash.txt
adb root > /dev/null; sleep 3; adb wait-for-device; adb pull /sdcard/Android/data/$A/files dev/ | tail -1; cat dev/run.txt dev/files/log.txt
