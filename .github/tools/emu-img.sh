#!/bin/bash
# Starts an emulator from a system image the emulator action can't make (Android 17: android-37.x), then runs the command.
# Usage: emu-img.sh <image version, e.g. 37.0> <command…>
set -e
VER="$1"; shift
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
IMG="system-images;android-$VER;google_apis;x86_64"
sudo rm -rf /usr/share/dotnet /opt/ghc /usr/local/share/boost /usr/local/.ghcup /opt/hostedtoolcache/CodeQL /usr/local/share/chromium || true
yes | sdkmanager --install "$IMG" emulator platform-tools > /dev/null
export ANDROID_AVD_HOME="$HOME/.android/avd"; mkdir -p "$ANDROID_AVD_HOME"
echo no | avdmanager create avd -n img -k "$IMG" --device pixel_6 --force -p "$ANDROID_AVD_HOME/img.avd" 2>&1 | tail -2
CFG="$ANDROID_AVD_HOME/img.avd/config.ini"
sed -i '/^disk.dataPartition.size/d;/^hw.keyboard=/d;/^hw.ramSize/d' "$CFG"
printf 'disk.dataPartition.size=4096M\nhw.keyboard=no\nhw.ramSize=4096\n' >> "$CFG"
nohup emulator -avd img -no-window -gpu swiftshader_indirect -no-snapshot -noaudio -no-boot-anim -camera-back none -memory 4096 > emu.log 2>&1 &
timeout 300 adb wait-for-device || { echo "EMULATOR DID NOT START"; tail -40 emu.log; exit 1; }
for i in $(seq 1 240); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 3; done
[ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] || { echo "EMULATOR DID NOT BOOT"; tail -40 emu.log; exit 1; }
echo "Android $(adb shell getprop ro.build.version.release | tr -d '\r') (image $VER) booted"
for s in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $s 0; done
adb shell input keyevent 82 || true
"$@"
