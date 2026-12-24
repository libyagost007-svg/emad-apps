#!/usr/bin/env bash
# تجربة حقيقية: ننزّلوا النسخة المنشورة قبل، وفوقها الجديدة من غير مسح، ونتأكدوا إن الرقم زاد والبيانات قعدت.
set -euo pipefail
PKG=$1; PREFIX=$2; NEW=$3
new_v=$(basename "$NEW" .apk | sed 's/.*-//')
prev=$(gh api "repos/$GITHUB_REPOSITORY/releases?per_page=100" --jq '.[].tag_name' | grep "^$PREFIX" | grep -vx "$PREFIX$new_v" | sort -V | tail -1)
mkdir -p prev && gh release download "$prev" -R "$GITHUB_REPOSITORY" -p '*.apk' -D prev --clobber
code() { adb shell dumpsys package "$PKG" | grep -m1 -oP 'versionCode=\K\d+'; }
first() { adb shell dumpsys package "$PKG" | grep -m1 'firstInstallTime='; }
adb uninstall "$PKG" > /dev/null 2>&1 || true
adb install prev/*.apk
a=$(code); t=$(first)
adb install -r "$NEW"
b=$(code)
[ "$b" -gt "$a" ] && [ "$t" = "$(first)" ] || { echo "::error::install over $prev failed ($a -> $b)"; exit 1; }
adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1; sleep 5
adb shell pidof "$PKG" > /dev/null || { echo "::error::app did not open after the update"; exit 1; }
echo "INSTALL-OVER $prev ($a) -> $new_v ($b) ok, opened"
