#!/bin/bash
# old.apk = the released version, new = this build; odd machines measure the old one first
old() { python3 .github/tools/battery-check.py measure old.apk old.json 180; adb uninstall ly.ledger.app; }
new() { python3 .github/tools/battery-check.py measure "$(find apks -name app-manager-release.apk)" new.json 180; adb uninstall ly.ledger.app; }
if [ $(( $1 % 2 )) = 0 ]; then new; old; else old; new; fi
echo "BATTERY old $(cat old.json | tr -d '\n')"; echo "BATTERY new $(cat new.json | tr -d '\n')"
