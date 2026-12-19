package ly.emad.roam;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

/** واجهة الحركة التي تغطي الشاشة بينما تعمل صفحة الإعدادات تحتها. */
final class LockView extends View {
    private final boolean lock;
    private final String name;
    private final long born = SystemClock.uptimeMillis();
    private long doneAt = -1, failAt = -1, goneAt = -1;
    private String title, sub;
    private int step = 1;
    private float shown = 0.02f;
    private Runnable end;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final float[] px = new float[22], py = new float[22], ps = new float[22];

    static final int LOCK = 0, UNLOCK = 1, SCAN = 2;

    LockView(Context c, int mode, String name) {
        super(c);
        Ui.init(c);
        this.lock = mode == LOCK;
        this.name = name;
        title = mode == LOCK ? "جارٍ قفل الخط" : mode == UNLOCK ? "جارٍ تفعيل الخط" : "جارٍ قراءة البطاقات";
        sub = name;
        java.util.Random r = new java.util.Random(7);
        for (int i = 0; i < px.length; i++) {
            double a = i * Math.PI * 2 / px.length + r.nextFloat() * 0.3;
            float d = 0.9f + r.nextFloat() * 0.6f;
            px[i] = (float) Math.cos(a) * d; py[i] = (float) Math.sin(a) * d; ps[i] = 0.6f + r.nextFloat() * 0.8f;
        }
    }

    void setStep(String s, int n) { sub = s; step = Math.max(step, n); }

    void succeed(String t, String s, Runnable e) { title = t; sub = s; step = 3; doneAt = now(); end = e; }

    void fail(String t, String s, Runnable e) { title = t; sub = s; failAt = now(); end = e; }

    private static long now() { return SystemClock.uptimeMillis(); }

    private static float clamp(float v) { return v < 0 ? 0 : Math.min(v, 1); }

    private static float ease(float t) { t = clamp(t); return 1 - (1 - t) * (1 - t) * (1 - t); }

    private static int lerp(int a, int b, float t) {
        t = clamp(t);
        return Color.argb(
                (int) (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t),
                (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    private float dp(float v) { return Ui.dp(getContext(), v); }

    @Override protected void onDraw(Canvas cv) {
        long t = now();
        float age = (t - born) / 1000f;
        float w = getWidth(), h = getHeight(), cx = w / 2, cy = h * 0.40f;

        // ظهور واختفاء الغطاء
        if (goneAt < 0) shown = Math.min(1, shown + 0.08f);
        long endRef = doneAt > 0 ? doneAt : failAt;
        if (endRef > 0 && goneAt < 0 && t - endRef > (doneAt > 0 ? 1500 : 2200)) goneAt = t;
        float alpha = goneAt > 0 ? 1 - clamp((t - goneAt) / 450f) : ease(shown);
        if (goneAt > 0 && t - goneAt > 470) {
            Runnable e = end; end = null;
            if (e != null) post(e);
            return;
        }
        int a255 = (int) (alpha * 255);
        cv.saveLayerAlpha(0, 0, w, h, a255);

        // الخلفية
        int tint = failAt > 0 ? 0xFF2A0A0E : (lock ? 0xFF1A0A10 : 0xFF1D1608);
        p.setShader(new RadialGradient(cx, cy, Math.max(w, h) * 0.8f, tint, 0xFF050608, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, w, h, p);
        p.setShader(null);

        // نجوم ذهبية خافتة تتحرك ببطء
        p.setColor(0x22F7E3A6);
        for (int i = 0; i < 14; i++) {
            float sx = (i * 97 % 100) / 100f * w, sy = ((i * 53 % 100) / 100f * h + age * dp(6) * (1 + i % 3)) % h;
            cv.drawCircle(sx, sy, dp(1.2f + i % 2), p);
        }

        float R = dp(92), stroke = dp(5);
        float done = doneAt > 0 ? ease((t - doneAt) / 600f) : 0;
        float fail = failAt > 0 ? ease((t - failAt) / 400f) : 0;

        // توهج خلف الحلقة
        int glow = failAt > 0 ? 0x55FF5A6E : (lock ? 0x44FF5A6E : 0x55C79A3E);
        float pulse = 0.85f + 0.15f * (float) Math.sin(age * 3);
        p.setShader(new RadialGradient(cx, cy, R * (1.5f + done * 0.4f) * pulse, glow, 0x00000000, Shader.TileMode.CLAMP));
        cv.drawCircle(cx, cy, R * 2, p);
        p.setShader(null);

        // الحلقة
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(stroke);
        p.setColor(0xFF1C2233);
        cv.drawCircle(cx, cy, R, p);
        float prog = doneAt > 0 ? 0.88f + 0.12f * done : (failAt > 0 ? 0.88f : 0.88f * (1 - (float) Math.exp(-age / 2.2)));
        RectF ring = new RectF(cx - R, cy - R, cx + R, cy + R);
        if (failAt > 0) p.setColor(Ui.RED1);
        else {
            SweepGradient sg = new SweepGradient(cx, cy, new int[]{Ui.GOLD2, Ui.GOLD1, Ui.GOLD2}, null);
            Matrix m = new Matrix(); m.setRotate(-90 + age * 40, cx, cy); sg.setLocalMatrix(m);
            p.setShader(sg);
        }
        p.setStrokeCap(Paint.Cap.ROUND);
        cv.drawArc(ring, -90, 360 * prog, false, p);
        p.setShader(null);
        // نقطة مضيئة على رأس الحلقة أثناء العمل
        if (doneAt < 0 && failAt < 0) {
            double ang = Math.toRadians(-90 + 360 * prog);
            float hx = cx + (float) Math.cos(ang) * R, hy = cy + (float) Math.sin(ang) * R;
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(hx, hy, dp(14), 0xCCF7E3A6, 0x00F7E3A6, Shader.TileMode.CLAMP));
            cv.drawCircle(hx, hy, dp(14), p);
            p.setShader(null);
        }
        p.setStyle(Paint.Style.FILL);

        // الشريحة
        float shake = failAt > 0 ? (float) Math.sin((t - failAt) / 28.0) * dp(9) * (1 - clamp((t - failAt) / 600f)) : 0;
        float sw = dp(76), sh = dp(98);
        float scale = 0.6f + 0.4f * ease(age / 0.5f);
        if (lock && doneAt > 0) scale *= 1 - 0.1f * done;
        if (!lock && doneAt > 0) scale *= 1 + 0.06f * (float) Math.sin(done * Math.PI);
        cv.save();
        cv.translate(cx + shake, cy);
        cv.scale(scale, scale);
        Path card = Ui.sim(0, 0, sw, sh);
        int c1, c2;
        if (lock) {
            c1 = lerp(0xFFFF8796, 0xFF4A4F5E, done); c2 = lerp(Ui.RED2, 0xFF22252E, done);
        } else { c1 = Ui.GOLD1; c2 = Ui.GOLD3; }
        if (failAt > 0) { c1 = lerp(c1, 0xFF6B6F7A, fail); c2 = lerp(c2, 0xFF2A2D35, fail); }
        p.setShader(new LinearGradient(-sw / 2, -sh / 2, sw / 2, sh / 2, c1, c2, Shader.TileMode.CLAMP));
        cv.drawPath(card, p);
        p.setShader(null);
        // لمعة تمسح الشريحة أثناء العمل
        if (doneAt < 0 && failAt < 0) {
            cv.save();
            cv.clipPath(card);
            float sx = -sw + ((age * 0.9f) % 1.6f) * sw * 1.6f;
            p.setShader(new LinearGradient(sx - sw * 0.3f, 0, sx + sw * 0.3f, 0,
                    new int[]{0x00FFFFFF, 0x66FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
            cv.drawRect(-sw, -sh, sw, sh, p);
            p.setShader(null);
            cv.restore();
        }
        Ui.chip(cv, 0, sh * 0.1f, sw * 0.46f, sh * 0.3f, 0xFF2A1E08, lock ? 0x55FFFFFF : 0x88F7E3A6);
        cv.restore();

        // خط الشطب الأحمر عند القفل
        if (lock && doneAt > 0) {
            float len = dp(140) * ease((t - doneAt - 120) / 420f);
            if (len > 0) {
                cv.save();
                cv.rotate(-45, cx, cy);
                p.setShader(new RadialGradient(cx, cy, dp(90), 0x66FF5A6E, 0x00FF5A6E, Shader.TileMode.CLAMP));
                cv.drawRect(cx - len / 2 - dp(10), cy - dp(14), cx + len / 2 + dp(10), cy + dp(14), p);
                p.setShader(null);
                p.setColor(Ui.RED1);
                cv.drawRoundRect(new RectF(cx - len / 2, cy - dp(3.5f), cx + len / 2, cy + dp(3.5f)), dp(3.5f), dp(3.5f), p);
                cv.restore();
            }
        }

        // شرارات ذهبية عند التفعيل
        if (!lock && doneAt > 0) {
            float k = clamp((t - doneAt) / 900f);
            p.setColor(Ui.GOLD1);
            p.setAlpha((int) (255 * (1 - k)));
            for (int i = 0; i < px.length; i++) {
                float d = R * (0.4f + 0.9f * ease(k)) * ps[i];
                cv.drawCircle(cx + px[i] * d, cy + py[i] * d, dp(2.6f) * (1 - k * 0.6f), p);
            }
            p.setAlpha(255);
        }

        // علامة صح أو خطأ صغيرة فوق الحلقة
        if (doneAt > 0 || failAt > 0) {
            float k = ease(((doneAt > 0 ? doneAt : failAt) > 0 ? (t - (doneAt > 0 ? doneAt : failAt)) : 0) / 350f);
            float bx = cx + R * 0.72f, by = cy - R * 0.72f, br = dp(17) * k;
            p.setColor(failAt > 0 || lock ? Ui.RED1 : Ui.GOLD2);
            cv.drawCircle(bx, by, br, p);
            p.setColor(failAt > 0 || lock ? 0xFFFFFFFF : Ui.INK);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(2.6f));
            p.setStrokeCap(Paint.Cap.ROUND);
            float q = br * 0.42f;
            if (failAt > 0) {
                cv.drawLine(bx - q, by - q, bx + q, by + q, p);
                cv.drawLine(bx + q, by - q, bx - q, by + q, p);
            } else {
                Path ck = new Path();
                ck.moveTo(bx - q, by);
                ck.lineTo(bx - q * 0.2f, by + q * 0.8f);
                ck.lineTo(bx + q, by - q * 0.7f);
                cv.drawPath(ck, p);
            }
            p.setStyle(Paint.Style.FILL);
        }

        // النصوص
        float ty = cy + R + dp(62);
        tp.setTextAlign(Paint.Align.CENTER);
        tp.setTypeface(Ui.bold);
        tp.setTextSize(dp(22));
        tp.setColor(Ui.TEXT);
        cv.drawText(fit(title, w * 0.86f), cx, ty, tp);
        tp.setTypeface(Ui.reg);
        tp.setTextSize(dp(15));
        tp.setColor(failAt > 0 ? 0xFFE89AA4 : Ui.MUTED);
        cv.drawText(fit(sub, w * 0.86f), cx, ty + dp(32), tp);

        // مؤشر المراحل
        float bw = dp(26), bh = dp(4), gap = dp(8), sx = cx - (3 * bw + 2 * gap) / 2, by = ty + dp(62);
        for (int i = 0; i < 3; i++) {
            boolean on = i < step;
            p.setColor(failAt > 0 && on ? Ui.RED1 : on ? Ui.GOLD2 : 0xFF1C2233);
            cv.drawRoundRect(new RectF(sx, by, sx + bw, by + bh), bh, bh, p);
            sx += bw + gap;
        }

        // اسم التطبيق في الأسفل
        tp.setTypeface(Ui.med);
        tp.setTextSize(dp(13));
        tp.setColor(0x99A8946A);
        cv.drawText("حارس التجوال", cx, h - dp(48), tp);

        cv.restore();
        postInvalidateOnAnimation();
    }

    private String fit(String s, float max) {
        if (s == null) return "";
        return TextUtils.ellipsize(s, tp, max, TextUtils.TruncateAt.END).toString();
    }
}
