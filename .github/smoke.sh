#!/bin/bash
# اختبارات «مِداد 3.0» على محاكي أندرويد 14 (تُستدعى من .github/workflows/midad.yml):
#   bash .github/smoke.sh Midad-<v>.apk
# التثبيت والتفعيل، صفحات الإعدادات وكيبورد التجربة، الترتيب الافتراضي، الكتابة، المنبثق والتشكيل، المسافة والعدسة، الرموز
# ولوحة الأرقام، الاقتراحات، محرر الأزرار بالتفصيل، الحفظ والإعدادات المحفوظة، الحافظة، الإيموجي، الثيمات، السرعات، زر الترجمة،
# وفحص التداخل ومراقبة الانهيارات. المنطق في .github/suite.py (مع ui.py للشاشة و kb.py للكيبورد).
# النجاح = سطر «ALL TESTS PASSED» في السجل.
set -u
APK="${1:?usage: smoke.sh Midad-<version>.apk}"
HERE="$(cd "$(dirname "$0")" && pwd)"
command -v adb >/dev/null || { echo "FAIL: adb not on PATH"; echo "TESTS FAILED"; exit 1; }
command -v python3 >/dev/null || { echo "FAIL: python3 not found"; echo "TESTS FAILED"; exit 1; }
[ -f "$APK" ] || { echo "FAIL: $APK not found"; echo "TESTS FAILED"; exit 1; }
# حالة الكيبورد للتجارب (ملفات وسجل) تنكتب بس لما التجربة تشغلها: على تليفونه ما تنكتبش، توفيراً للبطارية
adb shell settings put global midad_test 1 || { echo "FAIL: could not turn on the test output"; echo "TESTS FAILED"; exit 1; }
# سقف زمني: 44 دقيقة للسكربت كله (الاختبارات نفسها تتوقف عند 42)
timeout -k 30 2640 python3 -u "$HERE/suite.py" "$APK"
rc=$?
if [ "$rc" = 124 ] || [ "$rc" = 137 ]; then
  echo "FAIL: the test suite ran out of time"
  adb exec-out screencap -p > shot-999-timeout.png 2>/dev/null
  echo "TESTS FAILED"
fi
exit "$rc"
