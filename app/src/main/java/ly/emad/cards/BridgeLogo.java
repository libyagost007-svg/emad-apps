package ly.emad.cards;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

/** شعار «الجسر يحمل المصرف»: يتبنى عند الدخول، ثم نبض ضوء يمشي على الحبل للمصرف. */
public final class BridgeLogo extends View {
    private static final float W = 240, H = 170;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path p = new Path();
    private long start = System.nanoTime();
    private boolean running;

    public BridgeLogo(Context c, AttributeSet a) {
        super(c, a);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        setOnClickListener(v -> play());
    }

    public void play() { start = System.nanoTime(); setRunning(true); }

    public void setRunning(boolean r) { running = r; if (r) postInvalidateOnAnimation(); }

    private static float ease(float t) { t = Math.max(0, Math.min(1, t)); return 1 - (1 - t) * (1 - t) * (1 - t); }

    private static float back(float t) { t = Math.max(0, Math.min(1, t)); float c = 1.7f; return 1 + (c + 1) * (t - 1) * (t - 1) * (t - 1) + c * (t - 1) * (t - 1); }

    private int m0 = 0xFFFFE9A8, m1 = 0xFFD4AF5E, m2 = 0xFF8E6A28;

    /** لون المعدن حسب ثيم المصرف: فاتح، متوسط، غامق. */
    public void setMetal(int light, int mid, int dark) { m0 = light; m1 = mid; m2 = dark; invalidate(); }

    private Shader gold(float y0, float y1) {
        return new LinearGradient(0, y0, 0, y1, new int[]{m0, m1, m2}, new float[]{0, .5f, 1}, Shader.TileMode.CLAMP);
    }

    @Override
    protected void onDraw(Canvas c) {
        float t = (System.nanoTime() - start) / 1e9f;
        float s = Math.min(getWidth() / W, getHeight() / H);
        c.save();
        c.translate((getWidth() - W * s) / 2, (getHeight() - H * s) / 2);
        c.scale(s, s);
        float tower, cable, hang, deck, bankY;
        boolean bank, pulse = t > 2.2f;
        if (!pulse) {
            tower = ease(t / .5f); cable = ease((t - .4f) / .6f); hang = ease((t - .8f) / .4f); deck = ease((t - .9f) / .4f);
            bank = t > 1.2f; bankY = -60 * (1 - back((t - 1.2f) / .7f));
        } else { tower = cable = hang = deck = 1; bank = true; bankY = 0; }
        float L = 26, R = 214, top = 26, deckY = 128;
        if (pulse) {
            float g = .25f + .15f * (float) Math.sin(t * 3);
            glow.setShader(new RadialGradient(120, 96, 70, (int) (g * 0.55f * 255) << 24 | 0xFFE296, 0x00FFE296, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, W, H, glow);
        }
        fill.setShader(gold(top, deckY + 20));
        float th = (deckY + 22 - top) * tower;
        c.drawRect(L - 4, deckY + 22 - th, L + 4, deckY + 22, fill);
        c.drawRect(R - 4, deckY + 22 - th, R + 4, deckY + 22, fill);
        line.setShader(gold(top, deckY));
        if (cable > 0) {
            line.setStrokeWidth(3);
            p.reset();
            int n = 60;
            for (int i = 0; i <= n * cable; i++) {
                float u = i / (float) n, px = L + (R - L) * u, py = top + 4 + 4 * u * (1 - u) * (deckY + 18 - top);
                if (i == 0) p.moveTo(px, py); else p.lineTo(px, py);
            }
            c.drawPath(p, line);
        }
        line.setStrokeWidth(1.6f);
        float[] hx = {48, 66, 84, 156, 174, 192};
        for (int i = 0; i < hx.length; i++) {
            if (i / 6f > hang) break;
            float u = (hx[i] - L) / (R - L), py = top + 4 + 4 * u * (1 - u) * (deckY + 18 - top);
            c.drawLine(hx[i], py, hx[i], deckY, line);
        }
        if (deck > 0) { fill.setShader(gold(deckY, deckY + 7)); c.drawRect(120 - 104 * deck, deckY, 120 + 104 * deck, deckY + 7, fill); }
        if (bank) {
            float bw = 78, bh = 70, bx = 120 - bw / 2, by = deckY - bh + bankY;
            fill.setShader(gold(by, by + bh));
            p.reset(); p.moveTo(bx, by + 18); p.lineTo(120, by); p.lineTo(bx + bw, by + 18); p.close(); c.drawPath(p, fill);
            c.drawRect(bx + 3, by + 21, bx + bw - 3, by + 27, fill);
            for (int i = 0; i < 4; i++) c.drawRect(bx + 8 + i * 18, by + 31, bx + 18 + i * 18, by + 61, fill);
            c.drawRect(bx, by + bh - 7, bx + bw, by + bh, fill);
        }
        if (pulse) {
            float[] offs = {0, .33f, .66f};
            for (float off : offs) {
                float u = ((t - 2.2f) * .35f + off) % 1f, px = L + (R - L) * u, py = top + 4 + 4 * u * (1 - u) * (deckY + 18 - top);
                glow.setShader(new RadialGradient(px, py, 10, 0x99FFE6A0, 0x00FFE6A0, Shader.TileMode.CLAMP));
                c.drawCircle(px, py, 10, glow);
                glow.setShader(null); glow.setColor(0xF2FFF5D2);
                c.drawCircle(px, py, 3.2f, glow);
            }
        }
        c.restore();
        if (running) postInvalidateOnAnimation();
    }
}
