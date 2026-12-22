package ly.emad.cards;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LightingColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import java.util.Random;

/** شعار الافتتاح: يبدأ قطع زجاج متفرقة، وكل قطعة تطير وتدور لمكانها، ثم لمعة خفيفة. */
public final class GlassMark extends View {
    private static final int N = 7;
    private static final float SPREAD = 1.6f, STAGGER = 0.7f, FLY = 1.3f, FLASH = 0.6f;
    private final Bitmap bmp;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint flash = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final float[][] rnd = new float[N * N * 2][3];
    private final Path tri = new Path();
    private final RectF dst = new RectF();
    private long start = -1;

    public GlassMark(Context c, AttributeSet a) {
        super(c, a);
        bmp = BitmapFactory.decodeResource(getResources(), R.drawable.mark_lux);
    }

    /** مدة التجميع كاملة بالملي ثانية. */
    static long duration() { return (long) ((STAGGER + FLY + FLASH) * 1000); }

    public void play() {
        Random r = new Random();
        for (float[] q : rnd) { q[0] = r.nextFloat(); q[1] = r.nextFloat(); q[2] = r.nextFloat(); }
        start = System.nanoTime();
        postInvalidateOnAnimation();
    }

    private static float ease(float t) { t = Math.max(0, Math.min(1, t)); return 1 - (1 - t) * (1 - t) * (1 - t); }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        dst.set(0, 0, w, h);
        float t = start < 0 ? 99 : (System.nanoTime() - start) / 1e9f;
        if (t >= STAGGER + FLY) {
            paint.setAlpha(255);
            c.drawBitmap(bmp, null, dst, paint);
            float f = (t - STAGGER - FLY) / FLASH;
            if (f < 1) {
                int add = (int) (90 * (1 - f));
                flash.setColorFilter(new LightingColorFilter(0xFFFFFF, (add << 16) | (add * 7 / 8 << 8) | (add / 2)));
                c.drawBitmap(bmp, null, dst, flash);
                postInvalidateOnAnimation();
            }
            return;
        }
        float cw = w / N, ch = h / N;
        for (int i = 0; i < N; i++) for (int j = 0; j < N; j++) for (int k = 0; k < 2; k++) {
            float[] q = rnd[(i * N + j) * 2 + k];
            float u = ease((t - q[0] * STAGGER) / FLY);
            if (u <= 0) continue;
            float px = i * cw, py = j * ch, mx = px + cw / 2, my = py + ch / 2;
            float dx = (q[0] - .5f) * w * SPREAD * (1 - u), dy = (q[1] - .5f) * h * SPREAD * (1 - u);
            float rot = (q[2] - .5f) * 170 * (1 - u);
            tri.reset();
            if (k == 1) { tri.moveTo(px, py); tri.lineTo(px + cw, py); tri.lineTo(px, py + ch); }
            else { tri.moveTo(px + cw, py); tri.lineTo(px + cw, py + ch); tri.lineTo(px, py + ch); }
            tri.close();
            c.save();
            c.translate(dx, dy);
            c.rotate(rot, mx, my);
            c.clipPath(tri);
            paint.setAlpha((int) (255 * Math.min(1, u * 1.5f)));
            c.drawBitmap(bmp, null, dst, paint);
            c.restore();
        }
        postInvalidateOnAnimation();
    }
}
