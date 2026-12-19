package ly.emad.cards;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.PathInterpolator;

/**
 * شعار جسر المتحرك: منظور شخص يمشي على طريق الجسر نحو المصرف.
 * الخطوط والأعمدة تقترب، والمصرف يكبر حتى الوصول ثم يلمع. يعمل مرة عند الدخول، وتعيده لمسة.
 */
public final class Journey extends View {

    private static final int GOLD_LIGHT = 0xFFF5DC94, GOLD = 0xFFC9A55B, GOLD_DARK = 0xFF8E6A28;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private ValueAnimator anim;
    private float progress;     // 0 → 1 الوصول
    private float travel;       // المسافة المقطوعة (لحركة الخطوط)
    private float shine;        // لمعة الوصول

    public Journey(Context c, AttributeSet a) {
        super(c, a);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        setOnClickListener(v -> play());
    }

    public void play() {
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(3200);
        anim.setInterpolator(new PathInterpolator(0.25f, 0.1f, 0.25f, 1f));
        anim.addUpdateListener(v -> {
            float t = (float) v.getAnimatedValue();
            progress = Math.min(1f, t / 0.85f);
            // السرعة تتباطأ حتى التوقف أمام المصرف
            travel = 3.2f * (1f - (1f - progress) * (1f - progress));
            shine = t < 0.85f ? 0f : (float) Math.sin(Math.PI * (t - 0.85f) / 0.15f);
            invalidate();
        });
        anim.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        super.onDetachedFromWindow();
    }

    private void gold(float y0, float y1) {
        fill.setShader(new LinearGradient(0, y0, 0, y1,
                new int[]{GOLD_LIGHT, GOLD, GOLD_DARK}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), cx = w / 2f;
        float d = getResources().getDisplayMetrics().density;
        float horizon = h * 0.40f, bottom = h;
        // المصرف: يبدأ صغيرًا في الأفق ويكبر مع الاقتراب
        float s = 0.30f + 0.70f * progress * progress;
        float bw = w * 0.30f * s, bh = h * 0.34f * s;
        float bBase = horizon + 2 * d, bTop = bBase - bh;

        if (shine > 0) {
            glow.setShader(new RadialGradient(cx, bTop + bh * 0.5f, bw * 1.6f,
                    new int[]{(int) (shine * 110) << 24 | 0xF5DC94, 0x00F5DC94}, null, Shader.TileMode.CLAMP));
            c.drawCircle(cx, bTop + bh * 0.5f, bw * 1.6f, glow);
        }

        // الطريق: من تحت عريض إلى باب المصرف
        float nearHalf = w * 0.36f, farHalf = Math.max(bw * 0.18f, 3 * d);
        gold(horizon, bottom);
        fill.setAlpha(60);
        path.reset();
        path.moveTo(cx - nearHalf, bottom); path.lineTo(cx + nearHalf, bottom);
        path.lineTo(cx + farHalf, horizon); path.lineTo(cx - farHalf, horizon); path.close();
        c.drawPath(path, fill);
        fill.setAlpha(255);

        // الحواف والدرابزين
        line.setShader(new LinearGradient(0, horizon, 0, bottom, GOLD_DARK, GOLD_LIGHT, Shader.TileMode.CLAMP));
        for (int side = -1; side <= 1; side += 2) {
            line.setStrokeWidth(3 * d);
            c.drawLine(cx + side * farHalf, horizon, cx + side * nearHalf, bottom, line);
            line.setStrokeWidth(2 * d);
            float railFar = farHalf * 1.25f, railNear = nearHalf * 1.18f;
            float rTopFar = horizon - 6 * d * s, rTopNear = bottom - h * 0.30f;
            c.drawLine(cx + side * railFar, rTopFar, cx + side * railNear, rTopNear, line);
            // أعمدة الدرابزين تقترب مع المشي
            for (int i = 0; i < 9; i++) {
                float z = ((i + 1) / 9f - (travel % 1f) / 9f);
                float k = z * z;           // منظور
                float xb = cx + side * (farHalf + (nearHalf - farHalf) * k);
                float yb = horizon + (bottom - horizon) * k;
                float xt = cx + side * (railFar + (railNear - railFar) * k);
                float yt = rTopFar + (rTopNear - rTopFar) * k;
                line.setStrokeWidth((1f + 3f * k) * d);
                c.drawLine(xb, yb, xt, yt, line);
            }
        }
        // خطوط منتصف الطريق تمر تحت القدمين
        gold(horizon, bottom);
        for (int i = 0; i < 7; i++) {
            float z0 = ((i + 1) / 7f - (travel * 1.5f % 1f) / 7f);
            float z1 = Math.min(1f, z0 + 0.06f);
            float y0 = horizon + (bottom - horizon) * z0 * z0, y1 = horizon + (bottom - horizon) * z1 * z1;
            float half = (1.2f + 5f * z0) * d;
            c.drawRect(cx - half, y0, cx + half, y1, fill);
        }

        // المصرف
        gold(bTop, bBase);
        float ph = bh * 0.26f;
        path.reset();
        path.moveTo(cx - bw / 2f, bTop + ph); path.lineTo(cx, bTop); path.lineTo(cx + bw / 2f, bTop + ph); path.close();
        c.drawPath(path, fill);
        c.drawRect(cx - bw * 0.47f, bTop + ph + bh * 0.03f, cx + bw * 0.47f, bTop + ph + bh * 0.11f, fill);
        float colTop = bTop + ph + bh * 0.15f, colBot = bBase - bh * 0.13f;
        for (int i = 0; i < 4; i++) {
            float x = cx - bw * 0.40f + i * bw * 0.80f / 3f;
            c.drawRect(x - bw * 0.055f, colTop, x + bw * 0.055f, colBot, fill);
        }
        c.drawRect(cx - bw / 2f, bBase - bh * 0.10f, cx + bw / 2f, bBase, fill);
    }
}
