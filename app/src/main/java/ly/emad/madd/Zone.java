package ly.emad.madd;

/**
 * أين تبدأ السحبة، بالبكسل من أسفل الشاشة. قيست على أندرويد 14 و16 و17:
 * - ثلاثة أزرار: لا حركة للنظام من الحافة. الوضع الكامل يبدأ من الحافة نفسها، والخفيف يبدأ فوق شريط الأزرار لأن النظام يضع شريطه فوق نوافذ التطبيقات.
 * - إيماءات: آخر الشاشة محجوز لحركة الرئيسية (home)، ولا يستطيع تطبيق أخذه. نبدأ فوقه مباشرة.
 */
final class Zone {
    final int x, y, w, h;   // x من يسار الشاشة، y من أسفلها
    Zone(int x, int y, int w, int h) { this.x = x; this.y = y; this.w = w; this.h = h; }

    /** @param home ارتفاع منطقة النظام في الإيماءات، @param bar ارتفاع شريط الأزرار */
    static Zone of(boolean gestures, boolean full, int place, int width, int reach, int screenW, float d, int home, int bar) {
        int r = Math.max(0, Math.min(2, reach)), wi = Math.max(0, Math.min(2, width));
        int w, h, y;
        if (gestures) {
            w = Math.round((new int[]{60, 90, 130}[wi]) * d);
            h = Math.round((full ? new int[]{22, 34, 50} : new int[]{14, 22, 34})[r] * d);
            y = home + Math.round(d);
        } else {
            w = Math.round(screenW * new float[]{.36f, .62f, 1f}[wi]);
            h = Math.round((full ? new int[]{12, 18, 26} : new int[]{10, 16, 24})[r] * d);
            y = full ? 0 : bar;
        }
        w = Math.min(w, screenW);
        int x = place == P.RIGHT ? screenW - w : place == P.LEFT ? 0 : (screenW - w) / 2;
        return new Zone(x, y, w, h);
    }

    /** المكان عند عدم اختياره: الوسط مع الأزرار، والزاوية اليمنى مع الإيماءات. */
    static int place(int chosen, boolean gestures) { return chosen >= 0 ? chosen : gestures ? P.RIGHT : P.CENTER; }
}
