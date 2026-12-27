# تطبيقات مخترعة للاختبار فقط: مصرف المثال (وتقليده بتوقيع آخر)، وصفحات Compose وFlutter
set -e
export PATH="$ANDROID_HOME/platform-tools:$PATH"; ROOT=$PWD; OUT=$ROOT/labout; mkdir -p "$OUT"
chmod +x gradlew
./gradlew --no-daemon -p lab :bank:assembleDebug :compose:assembleDebug
cp lab/bank/build/outputs/apk/debug/bank-debug.apk "$OUT/bank.apk"; cp lab/compose/build/outputs/apk/debug/compose-debug.apk "$OUT/compose-new.apk"
./gradlew --no-daemon -p lab :compose:assembleDebug -PcomposeUi=1.7.6 && cp lab/compose/build/outputs/apk/debug/compose-debug.apk "$OUT/compose-old.apk"
keytool -genkeypair -keystore /tmp/fake.jks -storepass fakefake -alias f -keyalg RSA -keysize 2048 -validity 100 -dname "CN=Fake"
S=$(ls -d $ANDROID_HOME/build-tools/* | sort -V | tail -1)/apksigner
"$S" sign --ks /tmp/fake.jks --ks-pass pass:fakefake --out "$OUT/bank-fake.apk" "$OUT/bank.apk"
( git clone -q --depth 1 -b stable https://github.com/flutter/flutter.git /tmp/flutter
  export PATH="/tmp/flutter/bin:$PATH"; cd /tmp
  flutter --disable-analytics >/dev/null 2>&1 || true
  flutter create -q --platforms android --org ly.emad --project-name testflutter testflutter
  cp "$ROOT/lab/flutter/main.dart" testflutter/lib/main.dart; rm -rf testflutter/test
  cd testflutter && flutter build apk --debug --target-platform android-x64
  cp build/app/outputs/flutter-apk/app-debug.apk "$OUT/flutter.apk"; flutter --version | head -1 ) || echo "::warning::flutter build failed"
ls -la "$OUT"
