package ly.emad.midad.kb;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;

import ly.emad.midad.keys.KeyRules;
import ly.emad.midad.text.Suggester;

/** 3.1.19, his words «حطلي جميع تاثيرات ف اعدادات»: the twelve effects shown while a saved number or password is typed. Each
 *  one is drawn from the time since the tap, over the bar and the keys, and nothing runs once it is over. A password is only
 *  ever a fixed row of dots here (its characters and their count never reach this class), and no key ever lights by itself. */
final class KeepFx {
    /** One showing of an effect. Places are in the overlay's own coordinates. */
    static final class Run {
        final int fx, dur;
        final long t0;
        /** The number, or {@link #DOTS} for a password. */
        final String shown;
        final Suggester.Sug sug;
        final KeyRules.Plan plan;
        final boolean secret;
        final RectF k = new RectF(), chip = new RectF();
        float p, pShown;
        /** When it was all typed; when it was cut off (another field, his own key). 0 = not yet. */
        long done, cut;
        /** The field's cursor {x, y}, or null while its app says nothing about it. */
        float[] caret;
        int frames;

        Run(int fx, long t0, String shown, Suggester.Sug sug, KeyRules.Plan plan) {
            this.fx = fx; this.t0 = t0; this.shown = shown; this.sug = sug; this.plan = plan;
            secret = sug.n == 1;
            dur = Math.max(plan.lead + plan.ms * (plan.steps.size() - 1), MIN[fx]);
        }

        /** 1 while it plays, then down to 0. */
        float fade(long now) {
            float f = 1f;
            long d = done > 0 ? done : now - t0 > dur + 3000 ? t0 + dur + 3000 : 0;
            if (d > 0) f = 1f - (now - Math.max(d, t0 + dur) - HOLD) / (float) FADE;
            if (cut > 0) f = Math.min(f, 1f - (now - cut) / 140f);
            return Math.max(0, Math.min(1, f));
        }

        boolean over(long now) { return fade(now) <= 0; }

        /** The ✓: all typed, and the effect has played to its end. */
        boolean ticked(long now) { return done > 0 && now - t0 >= dur; }

        long left(long now) { return Math.max(0, Math.max(now, t0 + dur) + HOLD + FADE - now); }
    }

    static final String DOTS = "••••••••••";
    static final int HOLD = 420, FADE = 420, FLIGHT = KeyRules.FLIGHT_MS;
    private static final int GOLD = 0xFFBE3C, NIGHT = 0x0B1226;
    /** The least time each effect plays, so a short number doesn't make it a flash (index = the effect's number). */
    private static final int[] MIN = {0, 1000, 900, 900, 900, 800, 900, 1000, 1000, 900, 1000, 1100, 1050};
    /** The pill in the bar: how much it glows and how much of it is filled as the value goes in. */
    private static final float[] GLOW = {0, 1, 0.8f, 0.6f, 0.45f, 1, 1, 0.35f, 0.55f, 0.4f, 0.3f, 0.5f, 0.6f};
    private static final boolean[] FILL = {false, true, false, true, false, true, true, false, true, false, false, true, false};

    static float glow(Run r, long now) { return GLOW[r.fx] * r.fade(now); }

    static float fill(Run r) { return FILL[r.fx] ? r.pShown : 0; }

    static float scale(Run r, long now) {
        float u = now - r.t0;
        if (r.fx == 5) return u < 3 * KeyRules.GROUP_MS ? 1 + 0.16f * Math.max(0, 1 - u % KeyRules.GROUP_MS / 170f) : 1;
        if (r.fx == 6) return 1 + 0.14f * Math.max(0, 1 - u / 220f);
        return 1;
    }

    /** The rocket: the pill has left the bar, then comes back. */
    static float alpha(Run r, long now) {
        if (r.fx != 12) return 1;
        return clamp((rocket(now - r.t0) - 1.05f) * 4);
    }

    private static float rocket(float u) { return u < 140 ? -0.03f * (float) Math.sin(u / 140 * Math.PI) : (float) Math.pow((u - 140) / 760, 1.9); }

    private static float clamp(float x) { return Math.max(0, Math.min(1, x)); }

    private static float ease(float x) { return 1 - (float) Math.pow(1 - clamp(x), 2.4); }

    private static int a(int color, float a) { return Math.round(255 * clamp(a)) << 24 | color & 0xFFFFFF; }

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF t = new RectF();
    private final Matrix m = new Matrix();
    private final Path path = new Path();
    private Shader sh;
    private Run shOf;
    private Look look;

    private float d(float x) { return look.dp(x); }

    void draw(Canvas c, Run r, long now, Look look, SugBar bar) {
        this.look = look;
        float u = now - r.t0, f = r.fade(now), q = u / r.dur;
        if (f <= 0 || r.k.isEmpty()) return;
        if (shOf != r) { sh = null; shOf = r; }
        r.frames++;
        line.setStyle(Paint.Style.STROKE);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(look.fontBold);
        int ac = look.accent;
        RectF k = r.k, h = r.chip;
        float cx = h.centerX(), cy = h.centerY(), w = k.width();
        switch (r.fx) {
            case 1: shimmer(c, h, u, f, ac); break;
            case 2: fly(c, r, u, ac); break;
            case 3: wave(c, r, u, f, ac); break;
            case 4: topLine(c, r, q, f, ac); break;
            case 5: pulse(c, h, u, f, ac); break;
            case 6: sparks(c, h, u, ac); break;
            case 7: edges(c, r, u, f); break;
            case 8:
                c.save();
                c.clipRect(k);
                for (int j = 0; j < 4; j++) {
                    float e = (u - j * 170) / 1000f;
                    if (e <= 0 || e >= 1) continue;
                    float R = w * 1.28f * ease(e * 0.9f);
                    line.setStrokeWidth(d(35) * (1 - e * 0.5f)); line.setColor(a(ac, 0.28f * (1 - e) * f)); c.drawCircle(cx, cy, R, line);
                    line.setStrokeWidth(d(4)); line.setColor(a(0xFFFFFF, 0.9f * (1 - e) * f)); c.drawCircle(cx, cy, Math.max(1, R - d(6)), line);
                    line.setStrokeWidth(d(3.2f)); line.setColor(a(ac, 0.95f * (1 - e) * f)); c.drawCircle(cx, cy, R, line);
                }
                c.restore();
                break;
            case 9: counter(c, r, u, f, ac, bar); break;
            case 10: ring(c, r, now, u, f, ac); break;
            case 11: rain(c, r, u, f, ac); break;
            case 12: rocket(c, r, u, ac, bar); break;
            default: break;
        }
        text.setAlpha(255);
        line.setShader(null);
        fill.setShader(null);
    }

    /** Two rings of light leave the pill, so they are seen round the finger that is still on it. */
    private void shimmer(Canvas c, RectF h, float u, float f, int ac) {
        for (int j = 0; j < 2; j++) {
            float e = (u - 60 - j * 360) / 620f;
            if (e <= 0 || e >= 1) continue;
            float g = d(3) + d(30) * ease(e);
            t.set(h.left - g, h.top - g, h.right + g, h.bottom + g);
            line.setStrokeWidth(d(9) * (1 - e * 0.6f)); line.setColor(a(ac, 0.30f * (1 - e) * f)); c.drawRoundRect(t, t.height() / 2, t.height() / 2, line);
            line.setStrokeWidth(d(2.6f)); line.setColor(a(ac, 0.95f * (1 - e) * f)); c.drawRoundRect(t, t.height() / 2, t.height() / 2, line);
        }
    }

    /** Each character leaves the pill and lands where the field's cursor is; with no word of the cursor it rises and melts. */
    private void fly(Canvas c, Run r, float u, int ac) {
        int n = r.shown.length();
        float x0 = r.chip.centerX(), y0 = r.chip.top, every = n < 2 ? 0 : (r.plan.lead + r.plan.ms * (r.plan.steps.size() - 1) - FLIGHT) / (float) (n - 1);
        boolean lost = r.caret == null;
        float x1 = lost ? x0 : r.caret[0], y1 = lost ? y0 - d(115) : r.caret[1];
        if (r.cut > 0) return;
        for (int j = 0; j < n; j++) {
            float q = (u - j * every) / FLIGHT;
            if (q <= 0 || q >= 1) continue;
            String s = r.shown.substring(j, j + 1);
            for (int g = 3; g >= 0; g--) {
                float e = ease(q - g * 0.06f), x = x0 + (x1 - x0) * e, y = y0 + (y1 - y0) * e - d(24) * (float) Math.sin(Math.PI * Math.max(0, q - g * 0.06f));
                text.setTextSize(d(24) * (1.2f - 0.3f * q));
                text.setColor(a(ac, (g == 0 ? 1 : 0.32f / g) * (lost ? 1 - q : Math.min(1, (1 - q) * 5))));
                if (g == 0) text.setShadowLayer(d(7), 0, 0, a(ac, 0.8f));
                c.drawText(s, x, y, text);
                if (g == 0) text.clearShadowLayer();
            }
        }
    }

    private static Bitmap light;
    private static int lightOf;
    final Paint pic = new Paint(Paint.FILTER_BITMAP_FLAG);

    /** A band of light, clear at both ends and white in the middle, made once for a colour. It is a small picture and not a
     *  gradient shader: a five-colour line gradient stopped the graphics of the Android 14 and 16 emulators (3.1.19). */
    static Bitmap light(int accent) {
        if (light != null && lightOf == accent) return light;
        int n = 128;
        int[] px = new int[n];
        for (int i = 0; i < n; i++) {
            float x = Math.abs(i - (n - 1) / 2f) / ((n - 1) / 2f);              // 0 in the middle, 1 at the ends
            float al = x < 0.2f ? 0.75f - x * 1f : 0.55f * (1 - (x - 0.2f) / 0.8f), w = Math.max(0, 1 - x / 0.2f);
            int c = 0;
            for (int s = 16; s >= 0; s -= 8) c |= Math.round((accent >> s & 0xFF) * (1 - w) + 255 * w) << s;
            px[i] = a(c, al);
        }
        light = Bitmap.createBitmap(px, n, 1, Bitmap.Config.ARGB_8888);
        lightOf = accent;
        return light;
    }

    /** One slanted band of light over all the keys, the same for any value. */
    private void wave(Canvas c, Run r, float u, float f, int ac) {
        float q = u / 900f, top = r.chip.bottom + d(4), hb = d(110);
        if (q >= 1) return;
        float x = r.k.right + hb - q * (r.k.width() + 2 * hb + d(60));
        c.save();
        c.clipRect(r.k.left, top, r.k.right, r.k.bottom);
        c.translate(x, top);
        c.skew(-0.25f, 0);
        pic.setAlpha(Math.round(255 * f));
        t.set(-hb, 0, hb, r.k.bottom - top);
        c.drawBitmap(light(ac), null, t, pic);
        c.restore();
    }

    private void topLine(Canvas c, Run r, float q, float f, int ac) {
        RectF k = r.k;
        float x = k.right - k.width() * Math.min(1, q), y = k.top;
        if (sh == null) sh = new LinearGradient(0, y, 0, y + d(44), a(ac, 0.42f), a(ac, 0), Shader.TileMode.CLAMP);
        fill.setShader(sh);
        fill.setAlpha(Math.round(255 * f));
        c.drawRect(x, y, k.right, y + d(44), fill);
        fill.setShader(null);
        for (int g = 3; g >= 1; g--) { fill.setColor(a(ac, 0.28f * f / g)); c.drawRect(x, y, k.right, y + d(4 + 3.5f * g), fill); }
        fill.setColor(a(ac, f));
        c.drawRect(x, y, k.right, y + d(4.5f), fill);
        if (q < 1) {
            fill.setColor(a(ac, 0.45f)); c.drawCircle(x, y + d(3), d(15), fill);
            fill.setColor(a(0xFFFFFF, 1)); t.set(x - d(13), y - d(1), x + d(13), y + d(6)); c.drawOval(t, fill);
        }
    }

    private void pulse(Canvas c, RectF h, float u, float f, int ac) {
        for (int j = 0; j < 3; j++) {
            float e = (u - j * KeyRules.GROUP_MS) / 380f;
            if (e <= 0 || e >= 1) continue;
            float g = d(26) * ease(e);
            t.set(h.left - g, h.top - g * 0.7f, h.right + g, h.bottom + g * 0.7f);
            line.setStrokeWidth(d(7) * (1 - e)); line.setColor(a(ac, 0.75f * (1 - e) * f));
            c.drawRoundRect(t, t.height() / 2, t.height() / 2, line);
        }
    }

    private void sparks(Canvas c, RectF h, float u, int ac) {
        float q = u / 820f, cx = h.centerX(), cy = h.centerY();
        if (q >= 1) return;
        for (int j = 0; j < 26; j++) {
            double an = j * 2.399 + 0.4;
            float s = d(34 + j * 37 % 52) * ease(q) * 1.25f, x = cx + (float) Math.cos(an) * (h.width() * 0.42f + s),
                    y = cy + (float) Math.sin(an) * (h.height() * 0.4f + s * 0.85f) + d(30) * q * q, z = d(3.4f + j % 3 * 1.5f) * (1 - q);
            fill.setColor(j % 3 == 0 ? a(GOLD, 1 - q * 0.5f) : a(ac, 1 - q * 0.6f));
            path.reset();
            path.moveTo(x, y - z * 1.7f); path.lineTo(x + z * 0.55f, y - z * 0.55f); path.lineTo(x + z * 1.7f, y); path.lineTo(x + z * 0.55f, y + z * 0.55f);
            path.lineTo(x, y + z * 1.7f); path.lineTo(x - z * 0.55f, y + z * 0.55f); path.lineTo(x - z * 1.7f, y); path.lineTo(x - z * 0.55f, y - z * 0.55f);
            path.close();
            c.drawPath(path, fill);
        }
    }

    private void edges(Canvas c, Run r, float u, float f) {
        RectF k = r.k;
        if (sh == null) sh = new SweepGradient(k.centerX(), k.centerY(), new int[]{0xFF0A84FF, 0xFF64D2FF, 0xFFBF5AF2, 0xFFFF375F, 0xFFFF9F0A, 0xFF0A84FF}, null);
        m.setRotate(u / 420f * 57.3f, k.centerX(), k.centerY());
        sh.setLocalMatrix(m);
        c.save();
        c.clipRect(k);
        line.setShader(sh);
        float b = f * (0.85f + 0.15f * (float) Math.sin(u / 90));
        t.set(k.left + d(2), k.top + d(2), k.right - d(2), k.bottom - d(2));
        for (int j = 7; j >= 1; j--) {
            line.setStrokeWidth(d(3.8f * j));
            line.setAlpha(Math.round(255 * b / Math.max(1, j * 1.15f)));
            c.drawRoundRect(t, d(23), d(23), line);
        }
        line.setShader(null);
        line.setAlpha(255);
        c.restore();
    }

    /** The bar turns into a counter: each place rolls over made-up digits, then settles. */
    private void counter(Canvas c, Run r, float u, float f, int ac, SugBar bar) {
        float al = Math.min(1, f * 1.4f) * Math.min(1, u / 90f);
        t.set(r.k.left + d(8), r.chip.top - d(6), r.k.right - d(8), r.chip.bottom + d(6));
        fill.setColor(a(0x0A1E46, 0.10f * al));
        for (int g = 3; g >= 1; g--) { RectF s = new RectF(t); s.inset(-d(g * 1.6f), -d(g * 1.6f)); c.drawRoundRect(s, d(16), d(16), fill); }
        fill.setColor(a(bar.pillBody(), al));
        c.drawRoundRect(t, d(14), d(14), fill);
        int n = r.shown.length();
        float cw = t.width() / (n + 1), size = Math.min(d(28), cw * 1.35f), hh = t.height(), land = r.dur * 0.85f / n;
        text.setTextSize(size);
        float base = t.centerY() + size * 0.36f;
        c.save();
        c.clipRect(t);
        for (int j = 0; j < n; j++) {
            float x = t.left + cw * (j + 1), at = land * (j + 1);
            if (u >= at) {
                float pop = 1 + 0.28f * Math.max(0, 1 - (u - at) / 160f);
                text.setTextSize(size * pop);
                text.setColor(a(ac, al));
                c.drawText(r.shown.substring(j, j + 1), x, base, text);
                text.setTextSize(size);
            } else {
                float z = u / 60f + j * 2.7f, fr = z % 1;
                int i = (int) z;
                text.setColor(a(0x959CA8, al));
                c.drawText(String.valueOf((i * 7 + j * 3) % 10), x, base - hh * fr, text);
                c.drawText(String.valueOf(((i + 1) * 7 + j * 3) % 10), x, base + hh * (1 - fr), text);
            }
        }
        c.restore();
    }

    private void ring(Canvas c, Run r, long now, float u, float f, int ac) {
        float al = Math.min(1, u / 140f) * f, y = r.chip.bottom + (r.k.bottom - r.chip.bottom) / 2, x = r.k.centerX();
        float R = Math.min(d(68), (r.k.bottom - r.chip.bottom) / 2 - d(14)), p = r.ticked(now) ? 1 : Math.min(0.99f, u / r.dur);
        fill.setColor(a(NIGHT, 0.68f * al));
        c.drawRect(r.k, fill);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeWidth(d(12)); line.setColor(a(0xFFFFFF, 0.2f * al)); c.drawCircle(x, y, R, line);
        int lit = look.dark ? ac : 0xFF40A0FF;
        t.set(x - R, y - R, x + R, y + R);
        line.setStrokeWidth(d(22)); line.setColor(a(lit, 0.25f * al)); c.drawArc(t, -90, 360 * p, false, line);
        line.setStrokeWidth(d(12)); line.setColor(a(lit, al)); c.drawArc(t, -90, 360 * p, false, line);
        if (p >= 1) {
            line.setColor(a(0xFFFFFF, al)); line.setStrokeWidth(d(9)); line.setStrokeJoin(Paint.Join.ROUND);
            path.reset(); path.moveTo(x - R * 0.39f, y + R * 0.02f); path.lineTo(x - R * 0.11f, y + R * 0.30f); path.lineTo(x + R * 0.41f, y - R * 0.28f);
            c.drawPath(path, line);
        } else {
            text.setTextSize(R * 0.48f); text.setColor(a(0xFFFFFF, al));
            c.drawText(Math.round(p * 100) + "%", x, y + R * 0.17f, text);
        }
        line.setStrokeCap(Paint.Cap.BUTT);
    }

    /** Fixed made-up digits: nothing of his value is in the rain. */
    private void rain(Canvas c, Run r, float u, float f, int ac) {
        float al = Math.min(1, u / 120f) * f, top = r.chip.bottom + d(5), hh = r.k.bottom - top, w = r.k.width();
        c.save();
        c.clipRect(r.k.left, top, r.k.right, r.k.bottom);
        fill.setColor(a(NIGHT, 0.8f * al));
        c.drawRect(r.k, fill);
        text.setTextSize(d(20));
        int cols = Math.max(8, Math.round(w / d(27)));
        for (int i = 0; i < cols; i++) for (int j = 0; j < 8; j++) {
            float y = top + (u / 1000f * (1 + i * 7 % 5 * 0.16f) + i * 37 % 100 / 100f) % 1.55f * hh - j * d(21);
            text.setColor(j == 0 ? a(0xFFFFFF, al) : a(0x5AACFF, al * (1 - j / 8f)));
            c.drawText(String.valueOf((i * 3 + j * 7 + (int) (u / 90)) % 10), r.k.left + w * (i + 0.5f) / cols, y, text);
        }
        c.restore();
    }

    private void rocket(Canvas c, Run r, float u, int ac, SugBar bar) {
        float e = rocket(u);
        if (e >= 1.05f || r.cut > 0) return;
        RectF h = r.chip;
        float up = e * d(360), al = clamp(1 - Math.max(0, e - 0.72f) * 3.2f), base = h.bottom + d(3), cx = h.centerX();
        if (e > 0) for (int j = 26; j >= 0; j--) {
            float y = h.top - up + h.height() * 0.7f + j * d(8.5f);
            if (y > base) continue;
            float z = 1 - j / 27f;
            fill.setColor(j < 8 ? a(0xFF0028 | (150 + j * 10) << 8, al * z * 0.85f) : a(ac, al * z * 0.5f));
            c.drawCircle(cx + (float) Math.sin(j * 1.9 + u / 45) * d(2.3f + j * 0.38f), y, d(13 - j * 0.34f) * (j < 8 ? 1 : 0.8f), fill);
        }
        t.set(h.left, h.top - up, h.right, h.bottom - up);
        int s = al < 1 ? c.saveLayerAlpha(t.left - d(12), t.top - d(12), t.right + d(12), t.bottom + d(12), Math.round(255 * al)) : c.save();
        bar.paintPill(c, r.sug, new RectF(t), 1, 0, 0, false, false);
        c.restoreToCount(s);
    }
}
