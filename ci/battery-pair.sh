#!/bin/bash
# One machine measures 1.0.28 and the new version, 3 minutes each. Even machines measure the new one first, so the order favours neither.
old() { python3 .github/tools/battery-check.py measure ci/old-1.0.28.apk battery-old.json 180; adb uninstall ly.ledger.app || true; }
new() { python3 .github/tools/battery-check.py measure "$(find apks -name app-manager-release.apk)" battery.json 180 || exit 1; adb uninstall ly.ledger.app || true; }
if [ $(( $1 % 2 )) = 0 ]; then new; old; else old; new; fi
