#!/bin/bash
# One machine measures 1.0.28 and the new version, 3 minutes each. Even machines measure the new one first.
m() { python3 .github/tools/battery-check.py measure "$1" "$2" 180 || return 1; adb uninstall ly.ledger.app || true; }
old() { m ci/old-1.0.28.apk battery-old.json || true; }
new() { m "$(find apks -name app-manager-release.apk)" battery.json || exit 1; }
if [ $(( $1 % 2 )) = 0 ]; then new; old; else old; new; fi
