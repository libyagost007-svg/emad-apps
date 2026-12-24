#!/bin/bash
# The released version (P) against the new one (N) on one machine, 3 minutes each, in mirrored order: P N N P or N P P N.
# The later a version is measured on a machine, the higher it reads (174, 244, 317, 316 ms for places 1 to 4 over 32 readings, 2026-12-24),
# so each version stands once early and once late, and the order cancels out.
N=$(find apks -name app-manager-release.apk); mkdir -p balanced
one() { local f=prev.apk; [ "$1" = N ] && f=$N; python3 .github/tools/battery-check.py measure "$f" "balanced/$1-$2.json" 180 || exit 1; adb uninstall ly.ledger.app || true; }
if [ $(( $1 % 2 )) = 0 ]; then one N 1; one P 1; one P 2; one N 2; else one P 1; one N 1; one N 2; one P 2; fi
