# lab/lang.sh <locale> : the whole phone in another language, like his
export PATH="$ANDROID_HOME/platform-tools:$PATH"; adb root; sleep 3; adb wait-for-device; adb shell "setprop persist.sys.locale $1; setprop ctl.restart zygote"; sleep 12
for i in $(seq 1 90); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && adb shell pm path android >/dev/null 2>&1 && break; sleep 2; done
sleep 8; adb unroot; sleep 3; adb wait-for-device; adb shell input keyevent 82; for i in $(seq 1 40); do [ "$(adb shell getprop sys.user.0.ce_available | tr -d '\r')" = true ] && break; adb shell wm dismiss-keyguard; sleep 2; done; sleep 6; adb shell getprop persist.sys.locale
