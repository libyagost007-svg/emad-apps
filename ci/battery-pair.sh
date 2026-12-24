#!/bin/bash
# One machine measures 1.0.28, the released version (prev.apk) and the new one, 3 minutes each. The order changes from machine to machine,
# because the later a version is measured on a machine, the higher it reads.
m() { python3 .github/tools/battery-check.py measure "$1" "$2" 180 || return 1; adb uninstall ly.ledger.app || true; }
old() { m ci/old-1.0.28.apk battery-old.json || true; }
prev() { m prev.apk battery-prev.json || exit 1; }
new() { m "$(find apks -name app-manager-release.apk)" battery.json || exit 1; }
case $1 in 1) old; prev; new;; 2) new; old; prev;; 3) prev; new; old;; 4) new; prev; old;; *) prev; old; new;; esac
