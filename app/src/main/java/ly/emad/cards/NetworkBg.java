package ly.emad.cards;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import java.util.Random;

/** خلفية «شبكة تواصل»: نقاط ذهبية تتحرك ببطء وتتوصل بخطوط لما تقرب من بعض. */
public final class NetworkBg extends View {
    private static final int N = 34;
    private final float[][] p = new float[N][4]; // x, y (نسبة) ، طور الحركة
    private final Paint bg = new Paint(), line = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG),
            halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final long start = System.nanoTime();
    private final float d;

    public NetworkBg(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        Random r = new Random(11);
        for (float[] q : p) { q[0] = r.nextFloat(); q[1] = r.nextFloat(); q[2] = r.nextFloat() * 6.28f; q[3] = 0.6f + r.nextFloat() * 0.8f; }
        line.setStrokeWidth(1f * d);
        dot.setColor(0xFFE9C97A);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        bg.setShader(new LinearGradient(0, 0, 0, h, 0xFF06101C, 0xFF0C1E30, Shader.TileMode.CLAMP));
        halo.setShader(new RadialGradient(w / 2f, h * 0.32f, w * 0.7f, 0x2216304A, 0x00000000, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), t = (System.nanoTime() - start) / 1e9f;
        c.drawRect(0, 0, w, h, bg);
        c.drawRect(0, 0, w, h, halo);
        float[] x = new float[N], y = new float[N];
        for (int i = 0; i < N; i++) {
            x[i] = p[i][0] * w + (float) Math.sin(t * 0.4f * p[i][3] + i) * 14 * d;
            y[i] = p[i][1] * h + (float) Math.cos(t * 0.3f * p[i][3] + i) * 14 * d;
        }
        float max = 110 * d;
        for (int i = 0; i < N; i++) for (int j = i + 1; j < N; j++) {
            float dist = (float) Math.hypot(x[i] - x[j], y[i] - y[j]);
            if (dist < max) {
                line.setColor(((int) (0.38f * (1 - dist / max) * 255) << 24) | 0xC9A55B);
                c.drawLine(x[i], y[i], x[j], y[j], line);
            }
        }
        for (int i = 0; i < N; i++) {
            float tw = 0.6f + 0.4f * (float) Math.sin(t * 2 + p[i][2]);
            dot.setAlpha((int) (255 * tw));
            c.drawCircle(x[i], y[i], 1.8f * d, dot);
        }
        if (isShown()) postInvalidateOnAnimation();
    }
}
