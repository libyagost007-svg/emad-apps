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
# 2.1.1 proof, manager copy only: the weak-network test must fail on the published 2.1 and pass on this build.
if [ "$F" = manager ]; then
  # The emulator's Wi-Fi ignores "network speed", so the weak network is a slow proxy on this machine (ci/slowproxy.py).
  python3 ci/slowproxy.py 8899 > "shots/$F/slowproxy.txt" 2>&1 &
  SP=$!; sleep 1
  slow() { adb shell settings put global http_proxy 10.0.2.2:8899; sleep 2; }
  fast() { adb shell settings put global http_proxy :0; sleep 2; }
  K2="-e throttled true -e class ly.ledger.app.DeviceTest#k2_savedSignInOnWeakNetwork"
  curl -sSL -o /tmp/old21.apk https://github.com/libyagost007-svg/emad-apps/releases/download/ledger-v2.1/Ledger-2.1.apk
  adb uninstall "$PKG" > /dev/null; adb install -g /tmp/old21.apk; adb install -r -g "$TEST"
  slow; adb shell am instrument -w -r $K2 "$PKG.test/androidx.test.runner.AndroidJUnitRunner" > "shots/$F/k2-on-2.1.txt"; fast
  adb uninstall "$PKG" > /dev/null; adb install -g "$APP"; adb install -r -g "$TEST"
  slow; adb shell am instrument -w -r $K2 "$PKG.test/androidx.test.runner.AndroidJUnitRunner" > "shots/$F/k2-on-new.txt"; fast
  adb logcat -d -s LedgerTest:I | grep "weak network" | tee "shots/$F/k2-proof.txt"
  grep -q "OK (1 test)" "shots/$F/k2-on-new.txt" && echo "k2 on this build: PASS" || { echo "::error::weak-network test fails on this build"; cat "shots/$F/k2-on-new.txt" | tail -20; K2FAIL=1; }
  grep -q "OK (1 test)" "shots/$F/k2-on-2.1.txt" && echo "::warning::k2 passed on 2.1 too (not a proof)" || echo "k2 on published 2.1: FAILS as expected"
  grep -c "slow tunnel" "shots/$F/slowproxy.txt" | sed 's/^/connections through the weak network: /'
  kill $SP 2>/dev/null
fi
grep -E "LedgerTest|FATAL|AndroidRuntime" "shots/$F/logcat.txt" | head -80 > "shots/$F/proof.txt"
cat "shots/$F/proof.txt"
K2FAIL=${K2FAIL:-} python3 - "$F" <<'PY'
import re, sys, os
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
ok = "OK (" in s and not any(v == "FAIL" for v in res.values()) and not os.environ.get("K2FAIL")
print(f"{f}: {'ALL PASS' if ok else 'FAILED'} ({len(res)} tests)")
sys.exit(0 if ok else 1)
PY
