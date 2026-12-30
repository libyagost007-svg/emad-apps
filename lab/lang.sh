# lab/lang.sh <locale> : the whole phone in another language, like his
export PATH="$ANDROID_HOME/platform-tools:$PATH"; adb root; sleep 3; adb wait-for-device; adb shell "setprop persist.sys.locale $1; setprop ctl.restart zygote"; sleep 12
for i in $(seq 1 90); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && adb shell pm path android >/dev/null 2>&1 && break; sleep 2; done
sleep 15; adb unroot; sleep 3; adb wait-for-device; adb shell input keyevent 82; adb shell getprop persist.sys.locale
