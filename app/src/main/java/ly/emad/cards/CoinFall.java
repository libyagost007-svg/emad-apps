package ly.emad.cards;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import java.util.Random;

/** عملات ذهبية تتساقط فوق كرت الرصيد مرة واحدة عند ظهوره. */
final class CoinFall extends Drawable {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;
    private final int n = 14;
    private final float[] x = new float[n], delay = new float[n], spin = new float[n], sz = new float[n];
    private float t = -1;
    private ValueAnimator anim;

    CoinFall(float density) {
        d = density;
        Random r = new Random(7);
        for (int i = 0; i < n; i++) {
            x[i] = r.nextFloat();
            delay[i] = r.nextFloat() * .45f;
            spin[i] = (r.nextFloat() - .5f) * 6;
            sz[i] = 7 + r.nextFloat() * 6;
        }
    }

    void play() {
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(0, 1);
        anim.setDuration(1400);
        anim.addUpdateListener(a -> { t = (float) a.getAnimatedValue(); invalidateSelf(); });
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) { t = -1; invalidateSelf(); }
        });
        anim.start();
    }

    @Override public void draw(Canvas c) {
        if (t < 0) return;
        Rect b = getBounds();
        for (int i = 0; i < n; i++) {
            float lt = (t - delay[i]) / (1 - delay[i]);
            if (lt <= 0 || lt >= 1) continue;
            float cx = b.left + x[i] * b.width();
            float cy = b.top - 20 * d + (b.height() + 40 * d) * (lt * lt);
            float rx = sz[i] * d, ry = rx * (float) Math.abs(Math.cos(lt * spin[i] * Math.PI));
            float alpha = lt < .85f ? 1 : (1 - lt) / .15f;
            p.setShader(new RadialGradient(cx - rx * .3f, cy - ry * .3f, rx * 1.6f,
                    new int[]{0xFFFFF1C2, 0xFFD9B25C, 0xFF8C6A28}, new float[]{0, .55f, 1}, Shader.TileMode.CLAMP));
            p.setAlpha((int) (alpha * 255));
            c.drawOval(cx - rx, cy - ry, cx + rx, cy + ry, p);
            if (ry > rx * .4f) {
                p.setShader(null);
                p.setColor(0x558C6A28);
                p.setAlpha((int) (alpha * 90));
                c.drawLine(cx, cy - ry * .5f, cx, cy + ry * .5f, p);
            }
        }
    }

    @Override public void setAlpha(int a) { }
    @Override public void setColorFilter(ColorFilter f) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
