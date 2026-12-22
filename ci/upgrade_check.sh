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
  V=$(grep -oP 'versionName "\K[^"]+' app/build.gradle)
  TAG=$(gh api "repos/$GITHUB_REPOSITORY/releases?per_page=100" --jq "[.[] | select(.tag_name|startswith(\"amr-v\")) | select(.tag_name != \"amr-v$V\")] | sort_by(.created_at) | last | .tag_name")
  echo "آخر نسخة منشورة: $TAG"
  [ -n "$TAG" ] && [ "$TAG" != null ] || { echo "ما فيش نسخة سابقة"; exit 0; }
  gh release download "$TAG" -R "$GITHUB_REPOSITORY" -p '*.apk' -O prev.apk --clobber
  A=$(cert prev.apk); B=$(cert "$NEW")
  echo "مفتاح $TAG: $A"; echo "مفتاح الجديدة: $B"
  if [ "$A" = "$B" ]; then echo "same" > upgrade.mode; echo "نفس المفتاح ✓"; exit 0; fi
  echo "skip" > upgrade.mode
  if strict; then echo "::error::مفتاح التوقيع مختلف عن $TAG — التلفون يرفض التحديث (التطبيق ليس مثبتًا)"; exit 1; fi
  echo "::warning::مفتاح التوقيع على هذا الفرع مختلف عن $TAG (عادي في فرع التجارب، ممنوع في النشر)"
  ;;
install)
  [ "$(cat upgrade.mode 2>/dev/null)" = same ] || { echo "تجربة التحديث متخطية"; exit 0; }
  adb uninstall ly.emad.amr > /dev/null 2>&1
  adb install prev.apk | tail -1
  adb shell dumpsys package ly.emad.amr | grep -m1 versionName
  OUT=$(adb install -r "$NEW" 2>&1 | tail -1); echo "تحديث فوقها: $OUT"
  echo "$OUT" | grep -q '^Success' || { echo "::error::التحديث فوق النسخة القديمة فشل: $OUT"; exit 1; }
  adb shell dumpsys package ly.emad.amr | grep -m1 versionName
  adb shell am start -W -n ly.emad.amr/.Setup | tail -2
  ;;
esac
