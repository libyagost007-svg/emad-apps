#!/bin/bash
# يتأكد إن النسخة الجديدة تتثبت فوق آخر نسخة منشورة (نفس مفتاح التوقيع ورقم نسخة أكبر)
# step 1 (بدون محاكي):  ci/upgrade_check.sh sign
# step 2 (في المحاكي):  ci/upgrade_check.sh install
set -u
NEW=app/build/outputs/apk/release/app-release.apk
BT=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
cert() { "$BT/apksigner" verify --print-certs "$1" | grep -m1 'certificate SHA-256' | awk '{print $NF}'; }
strict() { [ "${GITHUB_REF:-}" = "refs/heads/amr" ]; }
case "$1" in
sign)
  # المفتاح اللي على تلفونه (كل النسخ من 1.0 لين 2.4). أي نسخة بمفتاح غيره التلفون يرفضها.
  PIN=$(cat ci/amr-cert.sha256); B=$(cert "$NEW")
  echo "مفتاح الجديدة: $B"; echo "المفتاح المثبّت: $PIN"
  echo "skip" > upgrade.mode
  if [ "$B" != "$PIN" ]; then
    if strict; then echo "::error::مفتاح التوقيع مختلف عن النسخ اللي على تلفونه — التلفون يرفض التحديث (التطبيق ليس مثبتًا)"; exit 1; fi
    echo "::warning::مفتاح التوقيع على هذا الفرع مختلف (عادي في فرع التجارب، ممنوع في النشر)"; exit 0
  fi
  V=$(grep -oP 'versionName "\K[^"]+' app/build.gradle)
  # آخر نسخة منشورة بنفس المفتاح (3.0 انبنت بمفتاح غلط فتتخطى)
  for TAG in $(gh api "repos/$GITHUB_REPOSITORY/releases?per_page=100" --jq "[.[] | select(.tag_name|startswith(\"amr-v\")) | select(.tag_name != \"amr-v$V\")] | sort_by(.created_at) | reverse | .[].tag_name"); do
    gh release download "$TAG" -R "$GITHUB_REPOSITORY" -p '*.apk' -O prev.apk --clobber || continue
    if [ "$(cert prev.apk)" = "$PIN" ]; then echo "نجرب التحديث فوق $TAG"; echo same > upgrade.mode; exit 0; fi
    echo "$TAG مفتاحها غير — نتخطاها"
  done
  ;;
install)
  if [ "$(cat upgrade.mode 2>/dev/null)" != same ]; then strict && { echo "::error::ما لقيتش نسخة سابقة بنفس المفتاح نجرب فوقها"; exit 1; }; echo "تجربة التحديث متخطية"; exit 0; fi
  adb uninstall ly.emad.amr > /dev/null 2>&1
  adb install prev.apk | tail -1
  adb shell dumpsys package ly.emad.amr | grep -m1 versionName
  OUT=$(adb install -r "$NEW" 2>&1 | tail -1); echo "تحديث فوقها: $OUT"
  echo "$OUT" | grep -q '^Success' || { echo "::error::التحديث فوق النسخة القديمة فشل: $OUT"; exit 1; }
  adb shell dumpsys package ly.emad.amr | grep -m1 versionName
  adb shell am start -W -n ly.emad.amr/.Setup | tail -2
  ;;
esac
