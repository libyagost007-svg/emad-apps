package ly.emad.rasad;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/** مؤشر نابض: أخضر هادئ للمتصل، أحمر سريع للمنقطع، رمادي ساكن للمطفأ. */
final class PulseView extends View {
    static final int OK = 0, BAD = 1, OFF = 2, WAIT = 3;
    private int state = WAIT;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);

    PulseView(Context c) {
        super(c);
        ring.setStyle(Paint.Style.STROKE);
    }

    void set(int s) {
        if (s != state) { state = s; invalidate(); }
    }

    private int color() {
        switch (state) {
            case OK: return Ui.GREEN;
            case BAD: return Ui.RED;
            case OFF: return Ui.OFF;
            default: return Ui.GOLD2;
        }
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), cx = w / 2, cy = h / 2, r = Math.min(w, h) / 2;
        int col = color();
        float core = r * 0.34f;
        if (state != OFF) {
            long period = state == BAD ? 900 : 2200;
            for (int k = 0; k < 2; k++) {
                float t = ((SystemClock.uptimeMillis() + k * period / 2) % period) / (float) period;
                ring.setStrokeWidth(r * 0.08f * (1 - t) + 1);
                ring.setColor(col);
                ring.setAlpha((int) (170 * (1 - t)));
                c.drawCircle(cx, cy, core + (r - core) * t, ring);
            }
        }
        p.setShader(new RadialGradient(cx - core * 0.3f, cy - core * 0.3f, core * 1.4f,
                new int[]{0xFFFFFFFF, col, darker(col)}, new float[]{0f, 0.35f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, core, p);
        p.setShader(null);
        if (state != OFF) postInvalidateOnAnimation();
    }

    private static int darker(int c) {
        int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
        return 0xFF000000 | ((r * 55 / 100) << 16) | ((g * 55 / 100) << 8) | (b * 55 / 100);
    }
}
