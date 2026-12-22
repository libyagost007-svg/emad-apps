package ly.emad.midad.theme;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Draws a {@link KTheme}: the keyboard background (colour, glow, animated scene or generated picture) and key bodies (shape,
 *  gradient, depth, gloss, glass, outline, LED, sketch, key pictures). One painter per view/thread (its paints are its own).
 *  Ported from 2.x KTheme rendering; the 2.x user look settings (custom rounding, see-through, press lights…) are not in 3.0. */
public final class Painter {
    public final KTheme t;
    private final float density;
    /** Multiplies dp sizes (gallery cards draw smaller). */
    float scale = 1f;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG), over = new Paint(Paint.ANTI_ALIAS_FLAG),
            glowP = new Paint(Paint.ANTI_ALIAS_FLAG), bmpP = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path();
    private final RectF tmp = new RectF(), glowRect = new RectF();
    private final Matrix gm = new Matrix(), coverM = new Matrix();
    private final HashMap<Long, LinearGradient> grads = new HashMap<>();
    private Shader glow1, glow2;
    private Bitmap bgBitmap;
    private Shader fibre;

    // ---- spread light of the «لهب» themes (2.x: spreadLight = press light «انتشار» + the glow of coloured keys)
    private static final long LIFE = 520, RING = 900;
    private final float[] sx = new float[8], sy = new float[8], sw = new float[8];
    private final long[] sStart = {-1, -1, -1, -1, -1, -1, -1, -1}, sRel = new long[8];
    private final int[] sRow = new int[8], sCol = new int[8], sLight = new int[8];
    private final float[] ax = new float[12], ay = new float[12], aw = new float[12];
    private final int[] ac = new int[12];
    private int auraCount, auraNext, seq;
    private float tintAmt;

    /** Background work (generated pictures and textures): one low-priority thread, never the main thread. */
    static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> {
        Thread th = new Thread(r, "midad-theme");
        th.setDaemon(true);
        th.setPriority(Thread.MIN_PRIORITY + 1);
        return th;
    });
    static final Handler MAIN = new Handler(Looper.getMainLooper());

    /**
     * @param ready run on the main thread when a generated background picture or texture finished loading in the background
     *              (the view should redraw); may be null. When everything is ready already, it is not called.
     */
    public Painter(KTheme t, float density, Runnable ready) {
        this.t = t;
        this.density = density;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        boolean needBg = t.bgImage != null && t.bgImage.startsWith("gen:");
        boolean needFibre = "PLUSH".equals(t.contour);
        if (needBg || needFibre) {
            Bitmap cached = needBg ? Scenes.genCached(t.bgImage) : null;
            Shader f = needFibre ? Scenes.fibreCached() : null;
            if (cached != null) bgBitmap = cached;
            if (f != null) fibre = f;
            if ((needBg && cached == null) || (needFibre && f == null)) {
                WORK.execute(() -> {
                    Bitmap b = needBg ? Scenes.gen(t.bgImage) : null;
                    Shader s = needFibre ? Scenes.fibreShader() : null;
                    MAIN.post(() -> {
                        if (b != null) bgBitmap = b;
                        if (s != null) fibre = s;
                        if (ready != null) ready.run();
                    });
                });
            }
        }
    }

    private float px(float dp) { return dp * density * scale; }

    /** Gaps around a key body inside its touch cell, in dp: horizontal per side and vertical per side. */
    public float keyInsetDp() { return t.ios ? 3f : 2.6f; }
    public float rowGapDp() { return t.ios ? 5.5f : 4.2f; }

    // ================================================================== background
    /** Fills r (bar + keys) with the theme background at time timeMs (animated scenes). */
    public void drawBackground(Canvas cv, RectF r, long timeMs) {
        fill.setShader(null);
        fill.clearShadowLayer();
        fill.setColor(t.bg | 0xFF000000);
        cv.drawRect(r, fill);
        if (t.animatedBackground()) {
            Scenes.draw(cv, r, t.bgScene, timeMs);
            if (t.bgDim > 0) { fill.setColor(Col.withA(0, Math.round(t.bgDim * 2.55f))); cv.drawRect(r, fill); }
        } else if (bgBitmap != null) {
            float s = Math.max(r.width() / bgBitmap.getWidth(), r.height() / bgBitmap.getHeight());
            coverM.reset();
            coverM.postScale(s, s);
            coverM.postTranslate(r.left + (r.width() - bgBitmap.getWidth() * s) / 2, r.top + (r.height() - bgBitmap.getHeight() * s) / 2);
            cv.save();
            cv.clipRect(r);
            cv.drawBitmap(bgBitmap, coverM, bmpP);
            cv.restore();
            if (t.bgDim > 0) { fill.setColor(Col.withA(0, Math.round(t.bgDim * 2.55f))); cv.drawRect(r, fill); }
        }
        if (Col.a(t.glow) > 0) {
            if (glow1 == null || !glowRect.equals(r)) {
                glowRect.set(r);
                float rad = Math.max(1f, Math.max(r.width(), r.height()) * 0.75f);
                glow1 = new RadialGradient(r.centerX(), r.bottom - r.height() * 0.15f, rad, new int[]{t.glow, Col.alpha(t.glow, 0.35f), 0},
                        new float[]{0, 0.55f, 1}, Shader.TileMode.CLAMP);
                glow2 = new RadialGradient(r.left + r.width() * 0.2f, r.top, rad * 0.6f, new int[]{Col.alpha(t.glow, 0.6f), 0}, null, Shader.TileMode.CLAMP);
            }
            glowP.setShader(glow1);
            cv.drawRect(r, glowP);
            glowP.setShader(glow2);
            cv.drawRect(r, glowP);
            glowP.setShader(null);
        }
    }

    // ================================================================== keys
    /** Call once before drawing the keys of a frame (spread-light themes collect their glowing keys per frame). */
    public void beginFrame() { auraCount = auraNext; auraNext = 0; }

    /** True while a spread light is still fading (the view should draw the next frame). */
    public boolean effectsActive(long now) {
        if (!t.spreadLight) return false;
        if (auraNext != auraCount) return true;
        for (int i = 0; i < 8; i++)
            if (sStart[i] >= 0 && (sRel[i] < 0 || now - sRel[i] < RING + 300 || now - sStart[i] < RING + 300)) return true;
        return false;
    }

    private void track(RectF r, int role, float press, int row, int col, long now) {
        if (auraNext < ax.length) {
            int c = 0;
            if (t.accentKey(role)) c = t.accent;
            else if (role == KTheme.ROLE_SHIFT && t.shiftKey != 0) c = t.shiftKey;
            else if (role == KTheme.ROLE_DELETE && t.deleteKey != 0) c = t.deleteKey;
            else if (role == KTheme.ROLE_MODE && t.modeKey != 0) c = t.modeKey;
            if (c != 0) { int i = auraNext++; ax[i] = r.centerX(); ay[i] = r.centerY(); aw[i] = r.width(); ac[i] = c; }
        }
        int found = -1;
        for (int i = 0; i < 8; i++) if (sStart[i] >= 0 && sRow[i] == row && sCol[i] == col && sRel[i] < 0) { found = i; break; }
        if (press > 0.05f) {
            if (found < 0) {
                int slot = 0;
                long oldest = Long.MAX_VALUE;
                for (int i = 0; i < 8; i++) {
                    if (sStart[i] < 0) { slot = i; break; }
                    if (sStart[i] < oldest) { oldest = sStart[i]; slot = i; }
                }
                sStart[slot] = now; sRel[slot] = -1; sRow[slot] = row; sCol[slot] = col;
                sx[slot] = r.centerX(); sy[slot] = r.centerY(); sw[slot] = Math.min(r.width(), r.height() * 1.2f);
                seq++;
                sLight[slot] = t.dark ? t.accent : Col.darken(t.accent, 0.05f);
            }
        } else if (found >= 0) sRel[found] = now;
    }

    /** Light on a key from the pressed keys around it and the coloured keys near it; sets tintAmt, returns the colour. */
    private int tint(RectF r, int role, long now) {
        tintAmt = 0;
        int col0 = t.accent;
        final float strength = 0.7f, reach = 2.6f;
        float kx = r.centerX(), ky = r.centerY();
        for (int i = 0; i < 8; i++) {
            if (sStart[i] < 0) continue;
            long age = now - sStart[i];
            float fade = sRel[i] < 0 ? 1f : 1f - (now - sRel[i]) / (float) LIFE;
            if (fade <= 0 && age > RING) { sStart[i] = -1; continue; }
            fade = Math.max(0, fade);
            float d = (float) Math.hypot(kx - sx[i], (ky - sy[i]) * 1.15f) / Math.max(1, sw[i]);
            float amt = Math.max(0, 1f - d / reach) * fade;
            if (amt > tintAmt) { tintAmt = amt; col0 = sLight[i]; }
        }
        tintAmt *= 0.8f * strength;
        if (auraCount > 0 && role != KTheme.ROLE_ACCENT) {
            for (int i = 0; i < auraCount; i++) {
                if (Math.abs(ax[i] - kx) < 1 && Math.abs(ay[i] - ky) < 1) continue;
                float d = (float) Math.hypot(kx - ax[i], (ky - ay[i]) * 1.15f) / Math.max(1, Math.min(aw[i], r.width() * 1.4f));
                float amt = Math.max(0, 1f - d / 1.7f) * 0.32f * strength;
                if (amt > tintAmt) { tintAmt = amt; col0 = ac[i]; }
            }
        }
        return col0;
    }

    /** Height lost to the 3-D base of the key (label sits on the cap above it). */
    public float depthPx(float h) { return Math.min(px(t.keyDepthDp), h * 0.25f); }

    /** The visible cap of a key drawn in r with press (0..1): where the label goes. */
    public void capRect(RectF r, float press, RectF out) {
        float depth = depthPx(r.height());
        float sink = depth * 0.75f * press;
        out.set(r.left, r.top + sink, r.right, r.top + sink + r.height() - depth);
    }

    /** Scale of a pressed key around its centre (non-iPhone themes shrink a little). */
    public float pressScale(float press) { return t.ios ? 1f : 1f - 0.05f * press; }

    /**
     * Draws one key body (not its label) in r (gaps already removed).
     * @param press 0..1
     * @param row   row index (per-row colours), col = index in the row (checker colours, alternating shapes)
     * @param ownBg the key's own colour from the key editor (KeyDef.bg) or 0: it replaces the theme colours for this key only
     * @param pic   key-picture slot ("shift", "space", "r1c2" …) or null
     */
    public void drawKey(Canvas cv, RectF r, int role, float press, int row, int col, int ownBg, String pic) {
        float w = r.width(), h = r.height();
        if (w < 1 || h < 1) return;
        boolean own = ownBg != 0;
        boolean accentKey = !own && t.accentKey(role);
        boolean wide = role == KTheme.ROLE_SPACE || role == KTheme.ROLE_ACCENT || w > 1.6f * h;
        boolean special = wide || (role != KTheme.ROLE_LETTER && role != KTheme.ROLE_DIGIT);

        int top, bot;
        if (own) { top = bot = ownBg; }
        else { int[] kc = t.keyColors(role, row, col); top = kc[0]; bot = kc[1]; }
        int pressedCol = own ? pressedOf(ownBg) : accentKey ? Col.darken(t.accent, 0.2f) : t.keyPressed;
        boolean sculpt = t.sculpted && !own;
        if (press > 0 && !sculpt) {
            top = Col.mix(top, pressedCol, press);
            bot = Col.mix(bot, pressedCol, press);
        }
        int lightCol = 0;
        float lightAmt = 0;
        if (t.spreadLight) {
            long now = android.os.SystemClock.uptimeMillis();
            track(r, role, press, row, col, now);
            lightCol = tint(r, role, now);
            lightAmt = own ? 0 : tintAmt;
            if (lightAmt > 0) { top = Col.mixRgb(top, lightCol, lightAmt); bot = Col.mixRgb(bot, lightCol, lightAmt); }
        }

        float depth = depthPx(h);
        float capH = h - depth;
        float sink = depth * 0.75f * press;
        Path cap = shapePath(role, w, capH, special, row, col);

        cv.save();
        cv.translate(r.left, r.top);
        Paint f = fill;
        f.setShader(null);
        f.clearShadowLayer();

        if (accentKey && t.enterGlow) {
            f.setColor(t.accent);
            f.setShadowLayer(px(9), 0, px(2), Col.alpha(t.accent, 0.55f));
            cv.drawPath(cap, f);
            f.clearShadowLayer();
        }
        if (t.ios && !t.dark && depth == 0) {
            f.setColor(0x40000000);
            cv.save(); cv.translate(0, px(1)); cv.drawPath(cap, f); cv.restore();
        }
        if (depth > 0) {
            int base = t.keycap ? Col.darken(bot, t.dark ? 0.35f : 0.22f) : Col.darken(bot, t.dark ? 0.45f : 0.28f);
            f.setColor(base);
            cv.save(); cv.translate(0, depth); cv.drawPath(cap, f); cv.restore();
        }
        cv.translate(0, sink);

        if (sculpt) {
            drawSculpted(cv, cap, w, capH, top, press);
        } else {
            if (Col.a(t.softHighlight) > 0) {
                f.setColor(top);
                f.setShadowLayer(px(3), -px(1.4f), -px(1.4f), t.softHighlight);
                cv.drawPath(cap, f);
                f.clearShadowLayer();
            }
            if (Col.a(t.softShadow) > 0) {
                f.setColor(top);
                f.setShadowLayer(px(3.5f), 0, px(1.6f) * (1 - 0.5f * press), t.softShadow);
                cv.drawPath(cap, f);
                f.clearShadowLayer();
            }
            if (t.glass && !own) {
                if (accentKey) {
                    f.setShader(grad(t.accentStart, t.accentDeep, 1, w, capH));
                    cv.drawPath(cap, f);
                    f.setShader(null);
                    if (press > 0) { f.setColor(Col.alpha(0x2E000000, press)); cv.drawPath(cap, f); }
                    borderGrad(cv, cap, w, capH, Col.alpha(t.accent, 0.8f), Col.alpha(t.accent, 0.18f), px(1));
                } else {
                    f.setShader(grad(top, bot, 0, w, capH));
                    cv.drawPath(cap, f);
                    f.setShader(null);
                    topHighlight(cv, w, 0x40FFFFFF);
                    float b0 = (role == KTheme.ROLE_LETTER || role == KTheme.ROLE_SPACE ? 0.30f : 0.22f) * (1 + 0.25f * press);
                    borderGrad(cv, cap, w, capH, Col.alpha(0xFFFFFFFF, b0), Col.alpha(0xFFFFFFFF, 0.05f), px(1));
                }
            } else {
                int dir = t.gradientDir >= 0 ? t.gradientDir : 0;
                if (top != bot) f.setShader(grad(top, bot, dir, w, capH));
                else f.setColor(top);
                cv.drawPath(cap, f);
                f.setShader(null);
            }
        }

        // ---- overlays
        if (t.gloss) {
            over.setShader(grad(0x33FFFFFF, 0x00FFFFFF, 0, w, capH * 0.55f));
            cv.drawPath(cap, over);
            over.setShader(null);
        }
        if ("PLUSH".equals(t.contour) && fibre != null && !own) {
            over.setShader(fibre);
            over.setAlpha(150);
            cv.drawPath(cap, over);
            over.setShader(null);
            over.setAlpha(255);
        }
        if (t.glassSheen != 0) {
            int gs = t.glassSheen;
            over.setShader(gradStops(new int[]{0, Col.alpha(gs, 0.4f), gs, Col.alpha(gs, 0.4f), 0}, new float[]{0, 0.3f, 0.48f, 0.62f, 1f}, 2, w, capH));
            cv.drawPath(cap, over);
            over.setShader(null);
        }
        if (t.glassEdge != 0) {
            int ge = t.glassEdge;
            stroke.setStrokeWidth(px(1.3f));
            stroke.setShader(gradStops(new int[]{ge, Col.alpha(ge, 0.25f), 0, 0, Col.alpha(ge, 0.25f), ge}, new float[]{0, 0.2f, 0.38f, 0.62f, 0.8f, 1f}, 2, w, capH));
            cv.drawPath(cap, stroke);
            stroke.setShader(null);
        }
        if (t.sketch) drawSketch(cv, w, capH, role, row, col);
        int oc = t.outlineColor;
        float ow = px(t.outlineDp);
        if (oc != 0 && !t.sketch && ow > 0) {
            stroke.setStrokeWidth(ow);
            if (t.reflectedGradient) {
                int dir = t.gradientDir >= 0 ? t.gradientDir : 0;
                stroke.setShader(grad(oc, Col.alpha(oc, 0.28f), dir, w, capH));
                stroke.setColor(0xFFFFFFFF);
            } else { stroke.setShader(null); stroke.setColor(oc); }
            cv.save();
            cv.scale((w - ow) / w, (capH - ow) / capH, w / 2, capH / 2);
            cv.drawPath(cap, stroke);
            cv.restore();
            stroke.setShader(null);
        }
        if ("CAT_STICKER".equals(t.contour)) {
            stroke.setShader(null);
            stroke.setStrokeWidth(px(1.6f));
            stroke.setColor(Col.alpha(t.bg, 0.9f));
            cv.drawPath(cap, stroke);
        }
        if (Col.a(t.ledColor) > 0 && !accentKey) {
            stroke.setShader(null);
            stroke.setStrokeWidth(px(1.4f));
            stroke.setColor(Col.alpha(t.ledColor, 0.55f + 0.45f * press));
            stroke.setShadowLayer(px(4), 0, 0, Col.alpha(t.ledColor, 0.8f));
            float m = Math.min(w, capH);
            cv.drawLine(m * 0.3f, capH - px(1), w - m * 0.3f, capH - px(1), stroke);
            stroke.clearShadowLayer();
        }
        if (lightAmt > 0) {
            over.setShader(new RadialGradient(w / 2, capH / 2, Math.max(w, capH) * 0.7f,
                    new int[]{Col.alpha(lightCol, 0.45f * lightAmt), Col.alpha(lightCol, 0.12f * lightAmt), 0}, new float[]{0, 0.74f, 1},
                    Shader.TileMode.CLAMP));
            cv.drawPath(cap, over);
            over.setShader(null);
        }
        if ("RIBBON".equals(t.contour) && role != KTheme.ROLE_SPACE && !accentKey) {
            float bw = Math.min(w, capH) * 0.2f;
            Art.bow(cv, w / 2, bw * 0.55f, bw, 0xFFF4A7BB, false);
        }
        if ("PLUSH".equals(t.contour) && role == KTheme.ROLE_SPACE) {
            tmp.set(0, 0, w, capH);
            Art.kitten(cv, tmp);
        }
        cv.restore();
        if (pic != null && !t.keyPics.isEmpty()) {
            String art = t.keyPics.get(pic);
            if (art != null && art.startsWith("art:")) {
                float inset = Math.min(w, capH) * 0.12f;
                tmp.set(r.left + inset, r.top + sink + inset, r.right - inset, r.top + sink + capH - inset);
                Art.sticker(cv, art, tmp, Col.alpha(t.text, 0.85f));
            }
        }
    }

    /** A darker (or, on dark colours, lighter) shade of c for a pressed key with its own colour. */
    public static int pressedOf(int c) {
        return Col.lum(c) > 0.25 ? Col.darken(c, 0.18f) : Col.lighten(c, 0.22f);
    }

    /** Glow for labels of neon/terminal/galaxy themes; call before drawing a label (clears it otherwise). */
    public void styleLabel(Paint p) {
        if (Col.a(t.textGlow) > 0) p.setShadowLayer(px(5) * Math.max(0.5f, Col.a(t.textGlow) / 255f), 0, 0, t.textGlow);
        else p.clearShadowLayer();
    }

    private Path shapePath(int role, float w, float h, boolean special, int row, int col) {
        float m = Math.min(w, h);
        float rad;
        if (t.expressive) rad = m * (role == KTheme.ROLE_LETTER || role == KTheme.ROLE_DIGIT ? 0.38f : 0.5f);
        else if (t.radiusPct >= 0) rad = m * t.radiusPct / 100f;
        else if (t.ios) rad = 0.30f * m;
        else rad = px(t.glass || t.sketch ? 10 : 7);
        String shape = t.contour == null ? "ROUNDED" : t.contour;
        boolean sq = "ROUNDED".equals(shape) && !t.sketch;
        int variant = (Math.max(0, col) & 1) | ((Math.max(0, row) & 1) << 1);
        if (Shapes.decorative(shape) || "ROUNDED".equals(shape) || "CAPSULE".equals(shape)) variant = 0;
        return Shapes.get(shape, w, h, rad, sq, variant, special);
    }

    private void topHighlight(Canvas cv, float w, int col) {
        stroke.setStrokeWidth(Math.max(1f, px(0.5f)));
        stroke.setShader(new LinearGradient(w * 0.2f, 0, w * 0.8f, 0, new int[]{0, col, 0}, null, Shader.TileMode.CLAMP));
        float y = px(0.8f);
        cv.drawLine(w * 0.2f, y, w * 0.8f, y, stroke);
        stroke.setShader(null);
    }

    private void borderGrad(Canvas cv, Path p, float w, float h, int c1, int c2, float width) {
        stroke.setStrokeWidth(width);
        stroke.setShader(grad(c1, c2, 0, w, h));
        cv.drawPath(p, stroke);
        stroke.setShader(null);
    }

    private void drawSculpted(Canvas cv, Path body, float w, float h, int base, float press) {
        Paint f = fill;
        int top = Col.lighten(base, t.dark ? 0.06f : 0.12f), bot = Col.darken(base, t.dark ? 0.28f : 0.16f);
        f.setShader(grad(top, bot, 0, w, h));
        if (Col.a(t.softShadow) > 0) f.setShadowLayer(px(3.5f), 0, px(1.6f) * (1 - 0.6f * press), t.softShadow);
        cv.drawPath(body, f);
        f.clearShadowLayer();
        f.setShader(gradStops(new int[]{0, 0, 0x1F000000}, new float[]{0, 0.7f, 1f}, 1, w, h));
        cv.drawPath(body, f);
        f.setShader(null);
        float m = Math.min(w, h);
        float rad = (t.radiusPct >= 0 ? m * t.radiusPct / 100f : px(7)) * 0.8f;
        float l = w * 0.085f, tp = px(1.4f), rr = w - w * 0.085f, b = h * 0.8f;
        path.reset();
        Shapes.rounded(path, l, tp, rr, b, Math.min(rad, (b - tp) / 2), true);
        int face = Col.mix(base, t.pressTint != 0 ? t.pressTint : base, 0.55f * press);
        f.setShader(new LinearGradient(0, tp, 0, b, new int[]{Col.lighten(face, 0.1f), face, Col.darken(face, 0.06f)}, new float[]{0, 0.5f, 1},
                Shader.TileMode.CLAMP));
        cv.drawPath(path, f);
        f.setShader(null);
        stroke.setShader(null);
        stroke.setStrokeWidth(px(0.8f));
        stroke.setColor(Col.alpha(Col.darken(base, 0.25f), 0.5f));
        cv.drawPath(path, stroke);
        borderGrad(cv, body, w, h, t.dark ? 0x29FFFFFF : 0x80FFFFFF, 0, px(1));
    }

    private void drawSketch(Canvas cv, float w, float h, int role, int row, int col) {
        int ink = t.outlineColor != 0 ? t.outlineColor : t.label(role, row, col);
        stroke.setShader(null);
        stroke.setColor(Col.alpha(ink, 0.9f));
        stroke.setStrokeWidth(px(1.2f));
        long seed = (row * 31L + col) * 2654435761L;
        for (int pass = 0; pass < 2; pass++) {
            path.reset();
            float m = Math.min(w, h), rad = Math.min(m * 0.22f, px(10));
            float j = px(1.1f);
            float[] pts = {rad, 0, w - rad, 0, w, rad, w, h - rad, w - rad, h, rad, h, 0, h - rad, 0, rad};
            for (int i = 0; i < pts.length; i++) {
                seed = seed * 6364136223846793005L + 1442695040888963407L + pass;
                pts[i] += ((seed >>> 33) % 1000 / 1000f - 0.5f) * 2 * j;
            }
            path.moveTo(pts[0], pts[1]);
            path.lineTo(pts[2], pts[3]);
            path.quadTo(w, 0, pts[4], pts[5]);
            path.lineTo(pts[6], pts[7]);
            path.quadTo(w, h, pts[8], pts[9]);
            path.lineTo(pts[10], pts[11]);
            path.quadTo(0, h, pts[12], pts[13]);
            path.lineTo(pts[14], pts[15]);
            path.quadTo(0, 0, pts[0] + j, pts[1]);
            cv.save();
            float rot = ((seed >>> 40) % 100 / 100f - 0.5f) * 1.6f;
            cv.rotate(rot, w / 2, h / 2);
            cv.drawPath(path, stroke);
            cv.restore();
            stroke.setStrokeWidth(px(0.7f));
            stroke.setColor(Col.alpha(ink, 0.45f));
        }
    }

    // ---- gradient shader cache (unit shaders + local matrix)
    private Shader grad(int c1, int c2, int dir, float w, float h) {
        long k = ((long) c1 << 32) ^ (c2 & 0xFFFFFFFFL) ^ ((long) dir << 61);
        LinearGradient g = grads.get(k);
        if (g == null) {
            float x0 = 0, y0 = 0, x1 = 0, y1 = 1;
            if (dir == 1) { x1 = 1; y1 = 0; } else if (dir == 2) { x1 = 1; y1 = 1; } else if (dir == 3) { y0 = 1; x1 = 1; y1 = 0; }
            g = new LinearGradient(x0, y0, x1, y1, c1, c2, Shader.TileMode.CLAMP);
            if (grads.size() > 160) grads.clear();
            grads.put(k, g);
        }
        gm.setScale(w, h);
        g.setLocalMatrix(gm);
        return g;
    }

    private final Map<String, Shader> stops = new HashMap<>();

    private Shader gradStops(int[] cols, float[] pos, int dir, float w, float h) {
        StringBuilder sb = new StringBuilder();
        for (int c : cols) sb.append(c).append(',');
        sb.append(dir);
        String k = sb.toString();
        Shader s = stops.get(k);
        if (s == null) {
            float x0 = 0, y0 = 0, x1 = 0, y1 = 1;
            if (dir == 1) { x1 = 1; y1 = 0; } else if (dir == 2) { x1 = 1; y1 = 1; } else if (dir == 3) { y0 = 1; x1 = 1; y1 = 0; }
            s = new LinearGradient(x0, y0, x1, y1, cols, pos, Shader.TileMode.CLAMP);
            if (stops.size() > 40) stops.clear();
            stops.put(k, s);
        }
        gm.setScale(w, h);
        s.setLocalMatrix(gm);
        return s;
    }
}
