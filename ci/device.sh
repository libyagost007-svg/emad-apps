#!/bin/bash
# Runs the instrumented tests of one flavor on the emulator. Usage: ci/device.sh manager|owner
F=${1:-manager}
set -x
APP=$(find apks -name "app-$F-debug.apk" | head -1)
TEST=$(find apks -name "app-$F-debug-androidTest.apk" | head -1)
PKG=ly.ledger.app; [ "$F" = owner ] && PKG=ly.ledger.app.owner
mkdir -p "shots/$F"
adb wait-for-device
adb shell settings put global window_animation_scale 0
adb install -r -g "$APP" || exit 1
adb install -r -g "$TEST" || exit 1
adb logcat -c
adb logcat -v time > "shots/$F/logcat.txt" 2>&1 &
LC=$!
adb shell am instrument -w -r -e debug false "$PKG.test/androidx.test.runner.AndroidJUnitRunner" | tee "shots/$F/instrument.txt"
# The emulator's own Google Play services sometimes die and Android kills our process with them (not our code):
# run the whole suite once more in that case only. Any other crash fails as it is.
if grep -q "Process crashed" "shots/$F/instrument.txt" && grep -q "in dying proc com.google.android.gms" "shots/$F/logcat.txt"; then
  echo "::warning::Google Play services on the emulator died mid-run; running all tests again"
  sleep 20
  adb shell am instrument -w -r -e debug false "$PKG.test/androidx.test.runner.AndroidJUnitRunner" | tee "shots/$F/instrument.txt"
fi
sleep 2; kill $LC 2>/dev/null
adb pull "/sdcard/Android/data/$PKG/files/shots/." "shots/$F/" > /dev/null 2>&1 || true
grep -E "LedgerTest|FATAL|AndroidRuntime" "shots/$F/logcat.txt" | head -80 > "shots/$F/proof.txt"
cat "shots/$F/proof.txt"
python3 - "$F" <<'PY'
import re, sys
f = sys.argv[1]; s = open(f"shots/{f}/instrument.txt", encoding="utf8", errors="replace").read()
cls = name = None; res = {}
for line in s.splitlines():
    m = re.match(r"INSTRUMENTATION_STATUS: test=(.*)", line)
    if m: name = m.group(1)
    m = re.match(r"INSTRUMENTATION_STATUS_CODE: (-?\d+)", line)
    if m and name:
        c = int(m.group(1))
        if c != 1: res[name] = "PASS" if c == 0 else ("SKIP" if c in (-3, -4) else "FAIL")
for k, v in res.items(): print(v, k)
open(f"shots/{f}/result.txt", "w").write("\n".join(f"{v} {k}" for k, v in res.items()) + "\n")
ok = "OK (" in s and not any(v == "FAIL" for v in res.values())
print(f"{f}: {'ALL PASS' if ok else 'FAILED'} ({len(res)} tests)")
sys.exit(0 if ok else 1)
PY
