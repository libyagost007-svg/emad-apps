package ly.emad.midad.theme;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/** Procedural backgrounds, all our own code art. Scenes 1–5 follow the spec; 6 (rainy city at night) and 7
 *  (floating letters in dark space) replace the studied app's videos; gen:* are generated still backgrounds. */
public final class Scenes {
    private Scenes() { }

    /** One lock for all code art (Scenes and Art share static paints): previews are drawn on a worker thread. */
    static final Object LOCK = new Object();

    private static final Paint P = new Paint(Paint.ANTI_ALIAS_FLAG), S = new Paint(Paint.ANTI_ALIAS_FLAG), G = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path PATH = new Path();
    private static final Matrix M = new Matrix();
    private static final float[][] RND = new float[8][];
    static { S.setStyle(Paint.Style.STROKE); S.setStrokeCap(Paint.Cap.ROUND); }

    private static float[] rnd(int scene, int n) {
        if (RND[scene] == null || RND[scene].length < n) {
            Random r = new Random(9173L * scene + 17);
            float[] a = new float[n];
            for (int i = 0; i < n; i++) a[i] = r.nextFloat();
            RND[scene] = a;
        }
        return RND[scene];
    }

    private static final int[][] GRAD = {
            null,
            {0xFF0A0F2E, 0xFF1A1446, 0xFF2B4A50},
            {0xFF0C1626, 0xFF13243A, 0xFF0A1322},
            {0xFF05030F, 0xFF140B2C, 0xFF080514},
            {0xFF0A0A0C, 0xFF0A0A0C, 0xFF0A0A0C},
            {0xFFFFD9EA, 0xFFE6DDFF, 0xFFCDEEFF},
            {0xFF0B1626, 0xFF16263A, 0xFF243B55},
            {0xFF000000, 0xFF05050A, 0xFF000000}};

    public static boolean isScene(int s) { return s >= 1 && s <= 7; }

    /** Draws scene s filling r at time t (ms). */
    public static void draw(Canvas c, RectF r, int s, long t) {
        synchronized (LOCK) {
        if (!isScene(s)) return;
        int[] g = GRAD[s];
        P.setShader(new LinearGradient(0, r.top, 0, r.bottom, g, new float[]{0, 0.55f, 1}, Shader.TileMode.CLAMP));
        c.drawRect(r, P);
        P.setShader(null);
        c.save();
        c.clipRect(r);
        c.translate(r.left, r.top);
        float w = r.width(), h = r.height(), u = h / 300f;
        switch (s) {
            case 1: ramadan(c, w, h, u, t); break;
            case 2: rainGlass(c, w, h, u, t); break;
            case 3: galaxy(c, w, h, u, t); break;
            case 4: goldPattern(c, w, h, u, t); break;
            case 5: clouds(c, w, h, u, t); break;
            case 6: city(c, w, h, u, t); break;
            case 7: letters(c, w, h, u, t); break;
        }
        c.restore();
    }
    }

    private static float tw(long t, float phase, float speed) { return (float) (0.5 + 0.5 * Math.sin(t * speed + phase * 6.283)); }

    private static void stars(Canvas c, float w, float h, float u, long t, float[] a, int off, int n, float maxY, int tint1, int tint2) {
        for (int i = 0; i < n; i++) {
            float x = a[off + i * 4] * w, y = a[off + i * 4 + 1] * h * maxY, k = a[off + i * 4 + 2], ph = a[off + i * 4 + 3];
            float al = 0.25f + 0.75f * tw(t, ph, 0.002f + k * 0.002f);
            int col = k > 0.85f ? tint1 : k > 0.7f ? tint2 : 0xFFFFFFFF;
            P.setColor(Col.alpha(col, al));
            c.drawCircle(x, y, (0.6f + k * 1.1f) * u, P);
        }
    }

    // 1. Ramadan nights
    private static void ramadan(Canvas c, float w, float h, float u, long t) {
        float[] a = rnd(1, 400);
        stars(c, w, h, u, t, a, 0, 45, 0.8f, 0xFFFFE7A8, 0xFFFFFFFF);
        float mx = 0.88f * w, my = 0.17f * h, mr = 0.095f * h;
        G.setShader(new RadialGradient(mx, my, mr * 3, new int[]{0x66F7D27A, 0x22F7D27A, 0x00F7D27A}, new float[]{0, 0.45f, 1}, Shader.TileMode.CLAMP));
        c.drawCircle(mx, my, mr * 3, G);
        G.setShader(null);
        PATH.reset();
        PATH.addCircle(mx, my, mr, Path.Direction.CW);
        Path cut = new Path();
        cut.addCircle(mx + mr * 0.45f, my - mr * 0.25f, mr * 0.88f, Path.Direction.CW);
        PATH.op(cut, Path.Op.DIFFERENCE);
        P.setColor(0xFFF7D98C);
        c.drawPath(PATH, P);
        float[] lx = {0.08f, 0.22f, 0.66f}, ll = {0.09f, 0.15f, 0.06f};
        for (int i = 0; i < 3; i++) {
            float ang = (float) (5 * Math.sin(t * 0.0013 + i * 1.7));
            float x = lx[i] * w, len = ll[i] * h;
            c.save();
            c.rotate(ang, x, 0);
            S.setColor(0x99E2B857); S.setStrokeWidth(0.8f * u);
            c.drawLine(x, 0, x, len, S);
            lantern(c, x, len, u * (i == 1 ? 1.15f : 1f), t, i);
            c.restore();
        }
    }

    private static void lantern(Canvas c, float x, float top, float u, long t, int i) {
        float bw = 14 * u, bh = 24 * u, y = top + 5 * u;
        float pulse = 0.75f + 0.25f * (float) Math.sin(t * 0.004 + i);
        G.setShader(new RadialGradient(x, y + bh / 2, bh * 1.6f, new int[]{Col.alpha(0xFFFFB347, 0.45f * pulse), 0x00FFB347}, null, Shader.TileMode.CLAMP));
        c.drawCircle(x, y + bh / 2, bh * 1.6f, G);
        G.setShader(null);
        P.setColor(0xFFD4A64A);
        c.drawRect(x - bw * 0.35f, top, x + bw * 0.35f, y, P);
        PATH.reset();
        Shapes.poly(PATH, new float[]{x - bw * 0.35f, y, x + bw * 0.35f, y, x + bw / 2, y + bh * 0.3f, x + bw / 2, y + bh * 0.75f,
                x + bw * 0.3f, y + bh, x - bw * 0.3f, y + bh, x - bw / 2, y + bh * 0.75f, x - bw / 2, y + bh * 0.3f}, 1.5f * u);
        P.setColor(Col.mix(0xFFFF9F2E, 0xFFFFD27A, pulse));
        c.drawPath(PATH, P);
        S.setColor(0xFFE2B857); S.setStrokeWidth(1.2f * u);
        c.drawPath(PATH, S);
        c.drawLine(x, y, x, y + bh, S);
        c.drawLine(x - bw / 2, y + bh * 0.52f, x + bw / 2, y + bh * 0.52f, S);
        P.setColor(0xFFD4A64A);
        PATH.reset();
        PATH.moveTo(x - bw * 0.25f, y + bh); PATH.lineTo(x + bw * 0.25f, y + bh); PATH.lineTo(x, y + bh + 6 * u); PATH.close();
        c.drawPath(PATH, P);
    }

    // 2. Rain on glass
    private static void rainGlass(Canvas c, float w, float h, float u, long t) {
        float[] a = rnd(2, 800);
        int[] tints = {0xFFFFB86B, 0xFF6FA8FF, 0xFF6FE0D0};
        for (int i = 0; i < 9; i++) {
            float x = (a[i * 3] * w + (float) Math.sin(t * 0.0003 + i) * 6 * u), y = a[i * 3 + 1] * h, rr = (18 + a[i * 3 + 2] * 30) * u;
            int col = tints[i % 3];
            G.setShader(new RadialGradient(x, y, rr, new int[]{Col.alpha(col, 0.32f), Col.alpha(col, 0.12f), 0}, new float[]{0, 0.6f, 1}, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, rr, G);
        }
        G.setShader(null);
        S.setStrokeWidth(0.9f * u);
        for (int i = 0; i < 70; i++) {
            float sp = 0.25f + a[30 + i * 4] * 0.5f, len = (10 + a[31 + i * 4] * 22) * u, al = 0.12f + a[32 + i * 4] * 0.3f;
            float span = h + len;
            float y = (a[33 + i * 4] * span + t * sp * u) % span - len;
            float x = (a[30 + i * 4 + 280 % 400] * w + y * 0.15f) % w;
            S.setColor(Col.alpha(0xFFCFE6FF, al));
            c.drawLine(x, y, x + len * 0.15f, y + len, S);
        }
        for (int i = 0; i < 16; i++) {
            float sp = 0.004f + a[400 + i * 3] * 0.01f, rr = (2 + a[401 + i * 3] * 3) * u;
            float y = (a[402 + i * 3] * h + t * sp * u) % (h + 10 * u);
            float x = a[450 + i] * w;
            P.setColor(0x33BFD9FF);
            c.drawCircle(x, y, rr, P);
            S.setColor(0x55E6F2FF); S.setStrokeWidth(0.6f * u);
            c.drawCircle(x, y, rr, S);
            P.setColor(0xCCFFFFFF);
            c.drawCircle(x - rr * 0.35f, y - rr * 0.35f, rr * 0.25f, P);
        }
    }

    // 3. Galaxy
    private static void galaxy(Canvas c, float w, float h, float u, long t) {
        int[] neb = {0xFF7A3CFF, 0xFF3C6BFF, 0xFFFF4FB0};
        float[] nx = {0.25f, 0.7f, 0.5f}, ny = {0.35f, 0.55f, 0.8f};
        for (int i = 0; i < 3; i++) {
            float x = nx[i] * w + (float) Math.sin(t * 0.00025 + i * 2) * 0.08f * w, y = ny[i] * h + (float) Math.cos(t * 0.0002 + i) * 0.06f * h;
            float rr = 0.45f * Math.max(w, h) * (i == 2 ? 0.7f : 1f);
            G.setShader(new RadialGradient(x, y, rr, new int[]{Col.alpha(neb[i], 0.34f), Col.alpha(neb[i], 0.1f), 0}, new float[]{0, 0.5f, 1}, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, rr, G);
        }
        G.setShader(null);
        stars(c, w, h, u, t, rnd(3, 400), 0, 80, 1f, 0xFFD9C8FF, 0xFFBFD3FF);
        long cyc = t % 5200;
        float f = cyc / 5200f;
        if (f < 0.22f) {
            float p = f / 0.22f;
            float sx = 0.15f * w + p * 0.6f * w, sy = 0.1f * h + p * 0.35f * h, len = 60 * u;
            float al = (float) Math.sin(p * Math.PI);
            S.setStrokeWidth(1.6f * u);
            S.setShader(new LinearGradient(sx, sy, sx - len, sy - len * 0.58f, Col.alpha(0xFFFFFFFF, al), 0, Shader.TileMode.CLAMP));
            c.drawLine(sx, sy, sx - len, sy - len * 0.58f, S);
            S.setShader(null);
        }
    }

    // 4. Gold pattern
    private static Path latticePath; private static float latW, latH;
    private static void goldPattern(Canvas c, float w, float h, float u, long t) {
        if (latticePath == null || latW != w || latH != h) {
            latW = w; latH = h;
            Path p = new Path();
            float cell = 46 * u, s = 13 * u;
            for (float y = cell / 2; y < h + cell; y += cell)
                for (float x = cell / 2; x < w + cell; x += cell) {
                    p.addRect(x - s, y - s, x + s, y + s, Path.Direction.CW);
                    float d = s * 1.414f;
                    p.moveTo(x, y - d); p.lineTo(x + d, y); p.lineTo(x, y + d); p.lineTo(x - d, y); p.close();
                    float dx = x + cell / 2, dy = y + cell / 2, q = 3.2f * u;
                    p.moveTo(dx, dy - q); p.lineTo(dx + q, dy); p.lineTo(dx, dy + q); p.lineTo(dx - q, dy); p.close();
                }
            latticePath = p;
        }
        float f = (t % 7000) / 7000f;
        float span = w + h;
        float pos = -0.3f * span + f * 1.6f * span;
        S.setStrokeWidth(1.1f * u);
        S.setShader(new LinearGradient(pos - 0.25f * span, 0, pos, 0.25f * span,
                new int[]{0x66B8912A, 0xFFF6DC86, 0x66B8912A}, new float[]{0, 0.5f, 1}, Shader.TileMode.CLAMP));
        c.drawPath(latticePath, S);
        S.setShader(null);
        float cell = 46 * u;
        P.setColor(0x99D4AF37);
        for (float y = cell / 2; y < h + cell; y += cell) for (float x = cell / 2; x < w + cell; x += cell) c.drawCircle(x, y, 1.6f * u, P);
    }

    // 5. Pastel clouds
    private static void clouds(Canvas c, float w, float h, float u, long t) {
        float[] a = rnd(5, 200);
        for (int i = 0; i < 6; i++) {
            float sp = 0.004f + a[i * 3] * 0.008f, sc = (0.7f + a[i * 3 + 1] * 0.6f) * u;
            float span = w + 120 * sc;
            float x = ((a[i * 3 + 2] * span + t * sp) % span) - 60 * sc;
            float y = (0.12f + (i % 3) * 0.3f + a[60 + i] * 0.1f) * h;
            cloud(c, x, y, sc, i % 2 == 0 ? 0xE6FFFFFF : 0xB3FFFFFF);
        }
        for (int i = 0; i < 18; i++) {
            float x = a[100 + i * 3] * w, y = a[101 + i * 3] * h, al = tw(t, a[102 + i * 3], 0.003f);
            sparkle(c, x, y, (3 + a[102 + i * 3] * 3) * u, Col.alpha(0xFFFFFFFF, 0.3f + 0.7f * al));
        }
    }

    private static void cloud(Canvas c, float x, float y, float s, int col) {
        P.setColor(col);
        c.drawCircle(x, y, 18 * s, P);
        c.drawCircle(x + 20 * s, y - 8 * s, 22 * s, P);
        c.drawCircle(x + 42 * s, y, 16 * s, P);
        c.drawRoundRect(x - 12 * s, y, x + 56 * s, y + 14 * s, 7 * s, 7 * s, P);
    }

    static void sparkle(Canvas c, float x, float y, float r, int col) {
        synchronized (LOCK) {
        PATH.reset();
        PATH.moveTo(x, y - r);
        PATH.quadTo(x, y, x + r, y);
        PATH.quadTo(x, y, x, y + r);
        PATH.quadTo(x, y, x - r, y);
        PATH.quadTo(x, y, x, y - r);
        PATH.close();
        P.setColor(col);
        c.drawPath(PATH, P);
    }
    }

    // 6. Rainy city at night (our own replacement for a video)
    private static void city(Canvas c, float w, float h, float u, long t) {
        float[] a = rnd(6, 900);
        int[] tints = {0xFFFFC76B, 0xFFFF7A7A, 0xFF7FB2E5};
        for (int i = 0; i < 10; i++) {
            float x = a[i * 3] * w, y = (0.45f + a[i * 3 + 1] * 0.45f) * h, rr = (14 + a[i * 3 + 2] * 22) * u;
            int col = tints[i % 3];
            G.setShader(new RadialGradient(x, y, rr, new int[]{Col.alpha(col, 0.28f), 0}, null, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, rr, G);
        }
        G.setShader(null);
        float x = 0; int i = 0;
        while (x < w) {
            float bw = (18 + a[100 + (i % 60)] * 30) * u, bh = (0.25f + a[160 + (i % 60)] * 0.4f) * h;
            P.setColor(i % 2 == 0 ? 0xFF0E1A2A : 0xFF122236);
            c.drawRect(x, h - bh, x + bw, h, P);
            for (float wy = h - bh + 6 * u; wy < h - 4 * u; wy += 7 * u)
                for (float wx = x + 4 * u; wx < x + bw - 4 * u; wx += 6 * u) {
                    int k = (int) ((wx * 7 + wy * 13) / u) & 63;
                    if (a[220 + k] > 0.72f) {
                        P.setColor(a[300 + k] > 0.5f ? 0x99FFD58A : 0x66A9CFFF);
                        c.drawRect(wx, wy, wx + 2.4f * u, wy + 3f * u, P);
                    }
                }
            x += bw + 2 * u; i++;
        }
        S.setStrokeWidth(0.8f * u);
        for (int k = 0; k < 80; k++) {
            float sp = 0.35f + a[400 + k] * 0.45f, len = (8 + a[480 + k] * 18) * u;
            float span = h + len;
            float y = (a[560 + k] * span + t * sp * u) % span - len;
            float xx = a[640 + k] * w + y * 0.12f;
            S.setColor(Col.alpha(0xFFDCEBFF, 0.15f + a[720 + k] * 0.3f));
            c.drawLine(xx, y, xx + len * 0.12f, y + len, S);
        }
        P.setColor(0x14000000);
        c.drawRect(0, 0, w, h, P);
    }

    // 7. Floating letters in dark space (our own replacement for a video)
    private static final String GLYPHS = "أبتثجحخدذرزسشصضطظعغفقكلمنهويABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static void letters(Canvas c, float w, float h, float u, long t) {
        float[] a = rnd(7, 600);
        stars(c, w, h, u, t, a, 0, 40, 1f, 0xFFDDE6FF, 0xFFFFFFFF);
        P.setTypeface(Typeface.DEFAULT_BOLD);
        P.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < 26; i++) {
            float sp = 0.004f + a[200 + i] * 0.01f, size = (12 + a[230 + i] * 28) * u;
            float span = h + 2 * size;
            float y = span - ((a[260 + i] * span + t * sp * u) % span) - size;
            float x = a[290 + i] * w + (float) Math.sin(t * 0.0006 + i) * 10 * u;
            float depth = a[230 + i];
            P.setTextSize(size);
            P.setColor(Col.alpha(0xFFFFFFFF, 0.12f + depth * 0.45f));
            c.save();
            c.rotate((float) Math.sin(t * 0.0004 + i * 0.7) * 18, x, y);
            String gch = String.valueOf(GLYPHS.charAt((int) (a[320 + i] * GLYPHS.length()) % GLYPHS.length()));
            c.drawText(gch, x, y, P);
            c.restore();
        }
        P.setTypeface(null);
        P.setTextAlign(Paint.Align.LEFT);
    }

    // ---------- generated still backgrounds ----------
    private static final Map<String, Bitmap> GEN = new HashMap<>();

    /** Our own generated background for id gen:<name>; null when unknown. */
    /** The generated picture if it was made already, else null (never generates). */
    public static Bitmap genCached(String id) {
        synchronized (LOCK) { return id == null ? null : GEN.get(id); }
    }

    /** The plush texture if it was made already, else null. */
    public static Shader fibreCached() {
        synchronized (LOCK) { return fibres == null ? null : new BitmapShader(fibres, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT); }
    }

    public static Bitmap gen(String id) {
        if (id == null) return null;
        synchronized (LOCK) { Bitmap b = GEN.get(id); if (b != null) return b; }
        // made outside the lock (own paints) so an animated scene on the main thread never waits for it
        Bitmap b;
        switch (id) {
            case "gen:felt_pink": b = felt(0xFFF0BACB, 0xFFFFE3EC, 0xFFD995AD); break;
            case "gen:plaid_mint": b = plaid(); break;
            case "gen:collage": b = collage(); break;
            default: return null;
        }
        synchronized (LOCK) {
            Bitmap old = GEN.get(id);
            if (old != null) return old;
            GEN.put(id, b);
            return b;
        }
    }

    private static Bitmap felt(int base, int light, int dark) {
        Bitmap b = Bitmap.createBitmap(540, 360, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(base);
        Random r = new Random(41);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 9000; i++) {
            float x = r.nextFloat() * 540, y = r.nextFloat() * 360, len = 2 + r.nextFloat() * 6;
            double an = r.nextDouble() * Math.PI * 2;
            p.setStrokeWidth(0.6f + r.nextFloat() * 0.8f);
            p.setColor(Col.alpha(r.nextBoolean() ? light : dark, 0.18f + r.nextFloat() * 0.25f));
            c.drawLine(x, y, x + (float) Math.cos(an) * len, y + (float) Math.sin(an) * len, p);
        }
        p.setShader(new RadialGradient(270, 180, 380, 0x00000000, 0x22803050, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 540, 360, p);
        return b;
    }

    private static Bitmap plaid() {
        int W = 640, H = 400;
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(0xFFD8EEE8);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        c.save();
        c.rotate(45, W / 2f, H / 2f);
        float big = 64;
        for (float k = -W; k < 2 * W; k += big) {
            p.setColor(0x73FFFFFF);
            c.drawRect(k, -W, k + big * 0.45f, 2 * W, p);
            c.drawRect(-W, k, 2 * W, k + big * 0.45f, p);
            p.setColor(0x40A8D8C8);
            c.drawRect(k + big * 0.62f, -W, k + big * 0.7f, 2 * W, p);
            c.drawRect(-W, k + big * 0.62f, 2 * W, k + big * 0.7f, p);
        }
        c.restore();
        return b;
    }

    private static Bitmap collage() {
        int W = 720, H = 480;
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(0xFF2E2E31);
        Random r = new Random(5);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < 2600; i++) {
            p.setColor(Col.alpha(r.nextBoolean() ? 0xFFFFFFFF : 0xFF000000, 0.04f + r.nextFloat() * 0.05f));
            c.drawCircle(r.nextFloat() * W, r.nextFloat() * H, 0.6f + r.nextFloat() * 1.4f, p);
        }
        int ink = 0x8CFFFFFF;
        Art.sticker(c, "star", new RectF(20, 30, 230, 240), ink);
        Art.sticker(c, "web", new RectF(470, 10, 710, 230), 0x66FFFFFF);
        Art.sticker(c, "bow", new RectF(270, 280, 420, 450), ink);
        Art.sticker(c, "moon", new RectF(560, 270, 700, 430), ink);
        Art.sticker(c, "glitter", new RectF(260, 40, 420, 190), ink);
        Art.sticker(c, "stars", new RectF(60, 300, 240, 460), 0x73FFFFFF);
        p.setColor(0x26FFFFFF);
        c.save();
        c.rotate(-8, 470, 280);
        c.drawRoundRect(420, 250, 560, 300, 10, 10, p);
        p.setColor(0xB3FFFFFF);
        p.setTextSize(26);
        p.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        c.drawText("LATE NIGHT", 428, 284, p);
        c.restore();
        return b;
    }

    // ---------- plush fibre texture ----------
    private static Bitmap fibres;
    public static Shader fibreShader() {
        synchronized (LOCK) { if (fibres != null) return new BitmapShader(fibres, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT); }
        Bitmap made = makeFibres();
        synchronized (LOCK) {
            if (fibres == null) fibres = made;
            return new BitmapShader(fibres, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        }
    }

    private static Bitmap makeFibres() {
        Bitmap fibres;
        {
            fibres = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(fibres);
            Random r = new Random(77);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < 2400; i++) {
                float x = r.nextFloat() * 160, y = r.nextFloat() * 160, len = 1.5f + r.nextFloat() * 4;
                double an = r.nextDouble() * Math.PI * 2;
                p.setStrokeWidth(0.5f + r.nextFloat() * 0.7f);
                p.setColor(r.nextFloat() < 0.6f ? Col.alpha(0xFFFFFFFF, 0.25f + r.nextFloat() * 0.3f) : Col.alpha(0xFF000000, 0.08f + r.nextFloat() * 0.1f));
                for (int dx = -160; dx <= 160; dx += 160) for (int dy = -160; dy <= 160; dy += 160)
                    c.drawLine(x + dx, y + dy, x + dx + (float) Math.cos(an) * len, y + dy + (float) Math.sin(an) * len, p);
            }
        }
        return fibres;
    }
}
