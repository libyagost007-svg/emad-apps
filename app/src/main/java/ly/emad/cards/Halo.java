package ly.emad.cards;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.SystemClock;

/**
 * هالة نابضة تُرسم فوق المكان الصح: حلقات تتمدّد للخارج وتخفت، مع قلب نابض.
 * دالة ثابتة يستعملها كل من محاكاة الشاشة والنافذة العائمة، فتكون الحركة واحدة.
 */
final class Halo {

    private static final long PERIOD = 1500L; // زمن نبضة كاملة
    private static final int RINGS = 3;

    private Halo() {}

    /** الطور الحالي [0،1) من ساعة النظام — يجعل كل الهالات متزامنة. */
    static float phase() {
        return (SystemClock.uptimeMillis() % PERIOD) / (float) PERIOD;
    }

    /**
     * يرسم الهالة حول (cx,cy). rCore نصف قطر الحلقة الثابتة، rMax أقصى تمدّد.
     * accent لون المصرف.
     */
    static void draw(Canvas cv, Paint p, float cx, float cy, float rCore, float rMax, int accent) {
        float t = phase();
        // حلقات متمدّدة
        p.setStyle(Paint.Style.STROKE);
        for (int k = 0; k < RINGS; k++) {
            float f = frac(t + (float) k / RINGS);
            float r = rCore + f * (rMax - rCore);
            int a = (int) (200 * (1f - f) * (1f - f)); // تخفت بالتربيع
            if (a <= 2) continue;
            p.setColor(withAlpha(accent, a));
            p.setStrokeWidth(Math.max(2f, rMax * 0.045f * (1f - f) + 1.5f));
            cv.drawCircle(cx, cy, r, p);
        }
        // توهج داخلي خفيف
        float beat = 0.5f + 0.5f * (float) Math.sin(t * 2 * Math.PI);
        p.setStyle(Paint.Style.FILL);
        p.setColor(withAlpha(accent, (int) (46 + 40 * beat)));
        cv.drawCircle(cx, cy, rCore * (0.9f + 0.25f * beat), p);
        // حلقة القلب الثابتة النابضة
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(3f, rCore * 0.16f));
        p.setColor(withAlpha(accent, (int) (180 + 70 * beat)));
        cv.drawCircle(cx, cy, rCore, p);
    }

    static float frac(float x) { return x - (float) Math.floor(x); }

    static int withAlpha(int c, int a) {
        if (a < 0) a = 0; if (a > 255) a = 255;
        return Color.argb(a, Color.red(c), Color.green(c), Color.blue(c));
    }
}
