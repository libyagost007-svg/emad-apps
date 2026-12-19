package ly.emad.cards;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * بطاقات البنر أثناء الانتظار: التاريخ ثم نصائح مصرفية.
 * تدخل بمسحة ذهبية ناعمة من اليمين مع رذاذ خفيف، وتطلع بالعكس.
 */
public final class TipsCard extends View {
    private static final float IN = 2.0f, OUT = 1.0f;
    private final TextPaint tag = new TextPaint(Paint.ANTI_ALIAS_FLAG), big = new TextPaint(Paint.ANTI_ALIAS_FLAG), small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG), spark = new Paint(Paint.ANTI_ALIAS_FLAG), bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<String[]> cards = new ArrayList<>();
    private final List<float[]> parts = new ArrayList<>(); // x,y,vx,vy,life,size
    private final Random rnd = new Random();
    private final RectF rr = new RectF();
    private float[] durs = {};
    private long start;
    private boolean running;
    private int laidFor = -1;
    private StaticLayout lTag, lBig, lSmall;

    public TipsCard(Context c, AttributeSet a) {
        super(c, a);
        float sp = getResources().getDisplayMetrics().scaledDensity;
        Typeface bold = getResources().getFont(R.font.tajawal_bold), reg = getResources().getFont(R.font.tajawal_regular);
        tag.setTypeface(reg); tag.setTextSize(12.5f * sp); tag.setColor(0xFFC9A55B);
        big.setTypeface(bold); big.setTextSize(18 * sp); big.setColor(0xFFEBD8A6);
        small.setTypeface(reg); small.setTextSize(14 * sp); small.setColor(0xEBFFFFFF);
    }

    /** cards: {عنوان صغير، نص كبير، نص ثانوي}، والمدة بالثواني لكل بطاقة. */
    private int dotColor = 0xFFE9C97A;

    /** ألوان النص حسب ثيم المصرف. */
    public void setColors(int bigColor, int tagColor, int dot) {
        big.setColor(bigColor); tag.setColor(tagColor); dotColor = dot; laidFor = -1; invalidate();
    }

    public void setCards(List<String[]> c, float[] d) { cards.clear(); cards.addAll(c); durs = d; laidFor = -1; }

    public void start() { start = System.nanoTime(); running = true; parts.clear(); laidFor = -1; postInvalidateOnAnimation(); }

    public void stop() { running = false; parts.clear(); invalidate(); }

    private StaticLayout lay(String s, TextPaint p, int w) {
        return StaticLayout.Builder.obtain(s, 0, s.length(), p, w).setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setIncludePad(true).setLineSpacing(0, 1.12f).build();
    }

    private static float ease(float t) { t = Math.max(0, Math.min(1, t)); return 1 - (1 - t) * (1 - t) * (1 - t); }

    @Override
    protected void onDraw(Canvas c) {
        if (!running || cards.isEmpty()) return;
        float d = getResources().getDisplayMetrics().density, w = getWidth(), h = getHeight();
        float total = 0; for (float x : durs) total += x;
        float T = ((System.nanoTime() - start) / 1e9f) % total;
        int i = 0; while (i < durs.length - 1 && T > durs[i]) { T -= durs[i]; i++; }
        float dur = durs[i];
        if (laidFor != i) {
            String[] k = cards.get(i); int tw = (int) (w - 24 * d);
            lTag = lay(k[0], tag, tw); lBig = lay(k[1], big, tw); lSmall = lay(k[2], small, tw); laidFor = i;
        }
        boolean hasTag = !cards.get(i)[0].isEmpty();
        float blockH = (hasTag ? lTag.getHeight() + 2 * d : 0) + lBig.getHeight() + lSmall.getHeight() + 4 * d;
        float y0 = (h - 10 * d - blockH) / 2;
        float p = 1; boolean out = false;
        if (T < IN) p = ease(T / IN); else if (T > dur - OUT) { p = (dur - T) / OUT; out = true; }
        // المسحة: الدخول من اليمين لليسار، والخروج بالعكس
        float clipL = out ? 0 : w * (1 - p), clipR = out ? w * p : w;
        float ex = out ? clipR : clipL;
        c.save();
        c.clipRect(clipL, 0, clipR, h);
        c.translate(12 * d, y0);
        if (hasTag) { lTag.draw(c); c.translate(0, lTag.getHeight() + 2 * d); }
        lBig.draw(c); c.translate(0, lBig.getHeight() + 4 * d);
        lSmall.draw(c);
        c.restore();
        if (p < 1 && p > 0) {
            edge.setShader(new LinearGradient(ex - 10 * d, 0, ex + 10 * d, 0, new int[]{0x00E9C97A, 0x99FFF3C9, 0x00E9C97A}, null, Shader.TileMode.CLAMP));
            c.drawRect(ex - 10 * d, y0 - 4 * d, ex + 10 * d, y0 + blockH + 4 * d, edge);
            edge.setShader(null); edge.setColor(0xFFFFF0C2);
            c.drawRect(ex - 1.2f * d, y0, ex + 1.2f * d, y0 + blockH, edge);
            if (rnd.nextFloat() < 0.6f) {
                parts.add(new float[]{ex, y0 + rnd.nextFloat() * blockH, (out ? 1 : -1) * (0.4f + rnd.nextFloat() * 1.4f) * d,
                        (-0.8f + rnd.nextFloat() * 1.4f) * d, 1, (0.6f + rnd.nextFloat() * 1.2f) * d});
            }
        }
        for (int j = parts.size() - 1; j >= 0; j--) {
            float[] q = parts.get(j);
            q[0] += q[2]; q[1] += q[3]; q[3] += 0.04f * d; q[4] -= 0.022f;
            if (q[4] <= 0) { parts.remove(j); continue; }
            spark.setColor(((int) (q[4] * 255) << 24) | (255 << 16) | ((200 + (int) (40 * q[4])) << 8) | (120 + (int) (80 * q[4])));
            c.drawCircle(q[0], q[1], q[5] * q[4] + 0.3f * d, spark);
        }
        // نقاط توضح العبارة الحالية
        int n = cards.size();
        float dw = 6 * d, on = 16 * d, gap = 6 * d, tot = (n - 1) * (dw + gap) + on;
        float x = (w + tot) / 2, by = h - 6 * d;
        for (int k = 0; k < n; k++) {
            float ww = k == i ? on : dw;
            bar.setColor(k == i ? dotColor : 0x33FFFFFF);
            rr.set(x - ww, by, x, by + dw); c.drawRoundRect(rr, 3 * d, 3 * d, bar);
            x -= ww + gap;
        }
        if (running) postInvalidateOnAnimation();
    }
}
