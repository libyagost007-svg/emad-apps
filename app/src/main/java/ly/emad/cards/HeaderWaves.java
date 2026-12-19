package ly.emad.cards;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

/** خلفية البنر: أمواج ذهبية تتحرك ببطء زي حبال الجسر. تتوقف لما الشاشة ما تكونش ظاهرة. */
public final class HeaderWaves extends View {
    private final Paint bg = new Paint(), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private boolean running;
    private long start = System.nanoTime();
    private int deep = 0xFF03080E, top = 0xFF0B1B2D, wave = 0xFFDCB96E;

    /** ألوان البنر حسب المصرف المختار: الخلفية من الغامق للون المصرف، والأمواج بلون فاتح منه. */
    public void setColors(int deep, int top, int wave) {
        this.deep = deep; this.top = top; this.wave = wave;
        if (getWidth() > 0) onSizeChanged(getWidth(), getHeight(), 0, 0);
        invalidate();
    }

    public HeaderWaves(Context c, AttributeSet a) {
        super(c, a);
        line.setStyle(Paint.Style.STROKE);
    }

    public void setRunning(boolean r) {
        running = r;
        if (r) postInvalidateOnAnimation();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        bg.setShader(new LinearGradient(0, 0, w, h, top, deep, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), d = getResources().getDisplayMetrics().density;
        float t = (System.nanoTime() - start) / 1e9f;
        c.drawRect(0, 0, w, h, bg);
        for (int k = 0; k < 9; k++) {
            line.setColor(((int) ((0.55f - k * 0.05f) * 255) << 24) | (wave & 0xFFFFFF));
            line.setStrokeWidth((2.2f - k * 0.15f) * d);
            path.reset();
            for (float i = 0; i <= w; i += 6 * d) {
                // أبطأ بنسبة 30% من المعاينة الأصلية
                float y = h * 0.62f + (float) Math.sin(i / (110 * d) + t * 0.56f + k * 0.45f) * h * 0.12f * (1 - k * 0.06f)
                        + (float) Math.sin(i / (47 * d) - t * 0.35f + k) * h * 0.03f;
                if (i == 0) path.moveTo(i, y); else path.lineTo(i, y);
            }
            c.drawPath(path, line);
        }
        if (running) postInvalidateOnAnimation();
    }
}
