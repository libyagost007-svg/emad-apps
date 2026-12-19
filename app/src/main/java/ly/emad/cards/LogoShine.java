package ly.emad.cards;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** شعار المصرف باهت في طرف البنر العلوي، ولمعة ضوء تعبر عليه كل كم ثانية. */
public class LogoShine extends View {
    private final Paint base = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint lit = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint band = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dst = new RectF();
    private Bitmap shape;
    private int color = Color.WHITE;
    private float t = -1;
    private ValueAnimator anim;

    public LogoShine(Context c, AttributeSet a) {
        super(c, a);
        setLayerType(LAYER_TYPE_HARDWARE, null);
    }

    /** يحوّل الشعار لشكل واحد (يشيل الخلفية الفاتحة) ويلوّنه بلون المصرف. */
    void set(Bitmap logo, int c) {
        color = c;
        shape = logo == null ? null : silhouette(logo);
        base.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
        lit.setColorFilter(new PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN));
        setVisibility(shape == null ? GONE : VISIBLE);
        invalidate();
    }

    static Bitmap silhouette(Bitmap src) {
        int w = src.getWidth(), h = src.getHeight();
        int[] px = new int[w * h];
        src.getPixels(px, 0, w, 0, 0, w, h);
        int minX = w, minY = h, maxX = -1, maxY = -1;
        for (int i = 0; i < px.length; i++) {
            int p = px[i], a = p >>> 24, r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
            int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
            boolean mark = (mx - mn) > 40 || (r + g + b) / 3 < 170;
            int na = mark ? a : 0;
            px[i] = (na << 24) | 0xFFFFFF;
            if (na > 20) { int x = i % w, y = i / w; minX = Math.min(minX, x); maxX = Math.max(maxX, x); minY = Math.min(minY, y); maxY = Math.max(maxY, y); }
        }
        if (maxX < 0) return null;
        Bitmap out = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
        return Bitmap.createBitmap(out, minX, minY, maxX - minX + 1, maxY - minY + 1);
    }

    void run(boolean on) {
        if (on && anim == null && shape != null) {
            anim = ValueAnimator.ofFloat(0, 1);
            anim.setDuration(3500);
            anim.setRepeatCount(ValueAnimator.INFINITE);
            anim.setInterpolator(new LinearInterpolator());
            anim.addUpdateListener(x -> { t = (float) x.getAnimatedValue(); invalidate(); });
            anim.start();
        } else if (!on && anim != null) { anim.cancel(); anim = null; }
    }

    @Override protected void onDetachedFromWindow() { run(false); super.onDetachedFromWindow(); }

    @Override protected void onDraw(Canvas c) {
        if (shape == null) return;
        float w = getWidth(), h = getHeight();
        float s = Math.min(w / shape.getWidth(), h / shape.getHeight());
        float bw = shape.getWidth() * s, bh = shape.getHeight() * s;
        dst.set((w - bw) / 2, (h - bh) / 2, (w + bw) / 2, (h + bh) / 2);
        base.setAlpha(46); // باهت
        c.drawBitmap(shape, null, dst, base);
        if (t < 0) return;
        // اللمعة: شريط مائل يعبر من اليمين لليسار
        int save = c.saveLayer(dst, null);
        lit.setAlpha(110);
        c.drawBitmap(shape, null, dst, lit);
        float x = dst.right - (dst.width() * 3f) * t + dst.width();
        band.setShader(new LinearGradient(x - bw * .35f, dst.top, x, dst.bottom,
                new int[]{0x00FFFFFF, 0xFFFFFFFF, 0x00FFFFFF}, new float[]{0f, .5f, 1f}, Shader.TileMode.CLAMP));
        band.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        c.drawRect(dst, band);
        c.restoreToCount(save);
    }
}
