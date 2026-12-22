package ly.emad.cards;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

/**
 * محتوى النافذة العائمة (PiP) فوق الإعدادات: هالة نابضة + سهم + نص يتنقّل تلقائيًا
 * بين خطوات التفعيل. يطفو وأنت داخل الإعدادات الحقيقية بلا أي إذن رسم فوق التطبيقات.
 */
final class PipHintView extends View {

    private final Theme th;
    private final boolean samsungMore;
    private final Typeface reg, bold;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;
    private final String[] hints;

    PipHintView(Context c, Theme th, DeviceGuide.Family fam) {
        super(c);
        this.th = th;
        this.samsungMore = (fam == DeviceGuide.Family.SAMSUNG);
        this.reg = c.getResources().getFont(R.font.tajawal);
        this.bold = c.getResources().getFont(R.font.tajawal_bold);
        this.d = c.getResources().getDisplayMetrics().density;
        String menu = samsungMore ? "«مزيد» أعلى اليسار" : "⋮ أعلى اليسار";
        this.hints = new String[]{
                "١· اضغط " + menu,
                "٢· السماح بالإعدادات المقيّدة",
                "٣· اضغط «السماح»"
        };
    }

    @Override
    protected void onDraw(Canvas cv) {
        float W = getWidth(), H = getHeight();
        // خلفية متدرّجة بلون المصرف
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, 0, W, H, th.deep, th.acc, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, W, H, p);
        p.setShader(null);

        int idx = (int) ((SystemClock.uptimeMillis() / 3000L) % hints.length);

        // هالة صغيرة أعلى اليسار تشير لموضع الزر
        float hx = W * 0.2f, hy = H * 0.3f;
        Halo.draw(cv, p, hx, hy, Math.min(W, H) * 0.08f, Math.min(W, H) * 0.2f, 0xFFFFFFFF);

        // سهم من الهالة نحو الزاوية العليا اليسرى (موضع «مزيد»)
        if (idx == 0) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(3));
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(0xFFFFFFFF);
            float ax = W * 0.1f, ay = H * 0.14f;
            cv.drawLine(hx, hy, ax, ay, p);
            cv.drawLine(ax, ay, ax + dp(9), ay, p);
            cv.drawLine(ax, ay, ax, ay + dp(9), p);
            p.setStyle(Paint.Style.FILL);
        }

        // العنوان
        p.setColor(0xFFFFFFFF);
        p.setTypeface(bold);
        p.setTextAlign(Paint.Align.RIGHT);
        p.setTextSize(H * 0.13f);
        cv.drawText("تفعيل جسر", W * 0.92f, H * 0.32f, p);

        // شريحة النص الحالي
        p.setTypeface(bold);
        p.setTextSize(H * 0.1f);
        RectF chip = new RectF(W * 0.06f, H * 0.52f, W * 0.94f, H * 0.78f);
        p.setColor(0x33FFFFFF);
        cv.drawRoundRect(chip, dp(14), dp(14), p);
        p.setColor(0xFFFFFFFF);
        p.setTextAlign(Paint.Align.CENTER);
        cv.drawText(hints[idx], W * 0.5f, H * 0.69f, p);

        // مؤشرات الخطوات
        float dotY = H * 0.9f, gap = W * 0.05f, cx0 = W * 0.5f - gap;
        for (int i = 0; i < hints.length; i++) {
            p.setColor(i == idx ? 0xFFFFFFFF : 0x66FFFFFF);
            cv.drawCircle(cx0 + i * gap, dotY, dp(i == idx ? 3.5f : 2.5f), p);
        }

        postInvalidateOnAnimation();
    }

    private float dp(float v) { return v * d; }
}
