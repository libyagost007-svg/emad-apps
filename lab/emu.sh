# lab/emu.sh <image api> : start an emulator by hand (also Android 17, which the ready-made action lacks)
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"; IMG="system-images;android-$1;google_apis;x86_64"
sudo rm -rf /usr/share/dotnet /opt/ghc /usr/local/.ghcup /opt/hostedtoolcache/CodeQL "$ANDROID_HOME/ndk" || true
echo 'KERNEL=="kvm", GROUP="kvm", MODE="0666", OPTIONS+="static_node=kvm"' | sudo tee /etc/udev/rules.d/99-kvm4all.rules; sudo udevadm control --reload-rules; sudo udevadm trigger --name-match=kvm
yes | sdkmanager --install "$IMG" emulator platform-tools > /dev/null
export ANDROID_AVD_HOME="$HOME/.android/avd"; mkdir -p "$ANDROID_AVD_HOME"
echo no | avdmanager create avd -n a -k "$IMG" -d pixel_6 --force -p "$ANDROID_AVD_HOME/a.avd" 2>&1 | tail -2
CFG="$ANDROID_AVD_HOME/a.avd/config.ini"; sed -i '/^disk.dataPartition.size/d' "$CFG"; echo "disk.dataPartition.size=4096M" >> "$CFG"
nohup emulator -avd a -no-window -gpu ${GPU:-swiftshader_indirect} ${EXTRA:-} -no-snapshot -noaudio -no-boot-anim -camera-back emulated -memory 4096 -cores 4 > emu.log 2>&1 &
timeout 300 adb wait-for-device || { tail -40 emu.log; exit 1; }
for i in $(seq 1 200); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 3; done
adb shell getprop ro.build.version.release; adb shell settings put global hide_error_dialogs 1; adb shell input keyevent 82; sleep 8; adb logcat -G 8M
