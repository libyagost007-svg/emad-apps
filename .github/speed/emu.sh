#!/bin/bash
# محاكي أندرويد بالنسخة المطلوبة (نفس إعداد جزء النغمات)
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
IMG="system-images;android-$1;google_apis;x86_64"
yes | sdkmanager --install "$IMG" emulator platform-tools > /dev/null
export ANDROID_AVD_HOME="$HOME/.android/avd"; mkdir -p "$ANDROID_AVD_HOME"
echo no | avdmanager create avd -n a -k "$IMG" --force -p "$ANDROID_AVD_HOME/a.avd" 2>&1 | tail -2
CFG="$ANDROID_AVD_HOME/a.avd/config.ini"
grep -q '^disk.dataPartition.size' "$CFG" && sed -i 's/^disk.dataPartition.size=.*/disk.dataPartition.size=4096M/' "$CFG" || echo "disk.dataPartition.size=4096M" >> "$CFG"
nohup emulator -avd a -no-window -gpu swiftshader_indirect -no-snapshot -noaudio -no-boot-anim -camera-back none -memory 4096 -partition-size 4096 > emu.log 2>&1 &
timeout 300 adb wait-for-device || { tail -40 emu.log; exit 1; }
for i in $(seq 1 240); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 3; done
adb shell getprop ro.build.version.release
for s in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $s 0; done
adb shell input keyevent 82; sleep 5
