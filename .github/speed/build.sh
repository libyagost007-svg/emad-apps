#!/bin/bash
# يبني أداة قياس السرعة (للتجارب على المحاكي بس، ما تدخلش في التطبيق): build.sh <مجلد كلاسات التطبيق> <الناتج.apk>
set -e
CLS="$1"; OUT="$2"; D=$(cd "$(dirname "$0")" && pwd)
BT=$(ls -d "$ANDROID_HOME"/build-tools/3[4-6]* | sort -V | tail -1); PJ=$(ls -d "$ANDROID_HOME"/platforms/android-34 | tail -1)/android.jar
T=$(mktemp -d); mkdir "$T/c" "$T/d"
javac -encoding UTF-8 --release 11 -cp "$PJ:$CLS" -d "$T/c" "$D"/src/ly/emad/rasaili/*.java "$D"/pure/ly/emad/rasaili/*.java "$D"/pure/ly/emad/rasaili/v122/*.java
"$BT/d8" --min-api 28 --lib "$PJ" --classpath "$CLS" --output "$T/d" $(find "$T/c" -name '*.class')
"$BT/aapt2" link -o "$T/u.apk" -I "$PJ" --manifest "$D/AndroidManifest.xml"
(cd "$T/d" && zip -q "$T/u.apk" classes.dex)
"$BT/zipalign" -f 4 "$T/u.apk" "$T/a.apk"
"$BT/apksigner" sign --ks "$D/../../app/app.keystore" --ks-pass pass:android --key-pass pass:android --ks-key-alias androiddebugkey --out "$OUT" "$T/a.apk"
ls -l "$OUT"
