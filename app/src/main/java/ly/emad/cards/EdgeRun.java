package ly.emad.cards;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.graphics.drawable.Drawable;
import android.view.animation.LinearInterpolator;

/**
 * حافة الذهب نفس المثال: تدرّج دائري من مركز البنر (شفاف ثم ذهب ثم شفاف)
 * يلف 360° كل 3 ثواني، ويرسم على إطار البنر فقط.
 */
final class EdgeRun extends Drawable {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix m = new Matrix();
    private final RectF r = new RectF();
    private final float radius, width;
    private int color = 0xFFF3D88E;
    private float angle, cx, cy;
    private SweepGradient sweep;
    private ValueAnimator anim;

    EdgeRun(float density) {
        radius = 18 * density;
        width = 2f * density;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(width);
    }

    void setColor(int c) { color = c; build(); invalidateSelf(); }

    void start() {
        if (anim != null) return;
        anim = ValueAnimator.ofFloat(0, 360);
        anim.setDuration(3000);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(a -> { angle = (float) a.getAnimatedValue(); invalidateSelf(); });
        anim.start();
    }

    void stop() { if (anim != null) { anim.cancel(); anim = null; } }

    private void build() {
        int c0 = color & 0xFFFFFF;
        // نفس توزيع المثال: شفاف حتى 75%، ذهب عند 85%، شفاف من 95%
        sweep = new SweepGradient(cx, cy, new int[]{c0, c0, color, c0, c0},
                new float[]{0f, .75f, .85f, .95f, 1f});
        p.setShader(sweep);
    }

    @Override protected void onBoundsChange(Rect b) {
        float h = width / 2f;
        r.set(b.left + h, b.top + h, b.right - h, b.bottom - h);
        cx = b.exactCenterX();
        cy = b.exactCenterY();
        build();
    }

    @Override public void draw(Canvas c) {
        if (sweep == null) return;
        m.setRotate(angle - 90, cx, cy); // يبدأ من فوق مثل المثال
        sweep.setLocalMatrix(m);
        c.drawRoundRect(r, radius, radius, p);
    }

    @Override public void setAlpha(int a) { }
    @Override public void setColorFilter(ColorFilter f) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
