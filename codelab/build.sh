# مصرف مخترع لتجربة رمز العمليات: صفحات أندرويد وCompose وFlutter، ونسخة تقلّد الأولى بتوقيع آخر. للاختبار فقط.
set -e
ROOT=$PWD; OUT=$ROOT/codeout; mkdir -p "$OUT"; chmod +x gradlew
./gradlew --no-daemon -p codelab :bank:assembleDebug :compose:assembleDebug
cp codelab/bank/build/outputs/apk/debug/bank-debug.apk "$OUT/codebank.apk"; cp codelab/compose/build/outputs/apk/debug/compose-debug.apk "$OUT/codecompose.apk"
keytool -genkeypair -keystore /tmp/fake.jks -storepass fakefake -alias f -keyalg RSA -keysize 2048 -validity 100 -dname "CN=Fake"
S=$(ls -d $ANDROID_HOME/build-tools/* | sort -V | tail -1)/apksigner
"$S" sign --ks /tmp/fake.jks --ks-pass pass:fakefake --out "$OUT/codebank-fake.apk" "$OUT/codebank.apk"
# صفحة Flutter بطيئة البناء: تُبنى مرة وتُحفظ على فرع midad-lab-flutter إلى أن يتغير ملفها
KEY=$(sha256sum codelab/flutter/main.dart | cut -c1-16); REPO="https://x-access-token:${GH_TOKEN}@github.com/${GITHUB_REPOSITORY}"
if git clone -q --depth 1 -b midad-lab-flutter "$REPO" /tmp/keep 2>/dev/null && [ "$(cat /tmp/keep/key)" = "$KEY" ]; then cp /tmp/keep/codeflutter.apk "$OUT/"; echo "flutter page reused"
else ( git clone -q --depth 1 -b stable https://github.com/flutter/flutter.git /tmp/flutter
  export PATH="/tmp/flutter/bin:$PATH"; cd /tmp
  flutter --disable-analytics >/dev/null 2>&1 || true
  flutter create --platforms android --org ly.emad --project-name codeflutter codeflutter
  cp "$ROOT/codelab/flutter/main.dart" codeflutter/lib/main.dart; rm -rf codeflutter/test
  cd codeflutter && flutter build apk --debug --target-platform android-x64
  cp build/app/outputs/flutter-apk/app-debug.apk "$OUT/codeflutter.apk"
  mkdir -p /tmp/k2 && cd /tmp/k2 && cp "$OUT/codeflutter.apk" . && echo "$KEY" > key && git init -q -b k && git config user.name github-actions && git config user.email github-actions@users.noreply.github.com
  git add -A && git commit -qm "invented Flutter code page, for tests" && git push -qf "$REPO" k:midad-lab-flutter ) || echo "::warning::flutter page not kept"
fi
[ -f "$OUT/codeflutter.apk" ] || { echo "::error::no flutter page"; exit 1; }
ls -la "$OUT"
