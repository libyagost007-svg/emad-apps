package ly.emad.midad.theme;

import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;

/** Key press motions (spec §4.2) and the 20 language/number switch transitions (spec §4.1). Public so the keyboard can use them too. */
public final class Motion {
    private Motion() { }

    // ---------------- press motions ----------------
    public static final String[] PRESS_NAMES = {"بدون", "هزّة", "ميلان", "نطّة", "تكبير", "ضغطة", "جيلي", "لفّة", "غوص"};
    private static final int[] PRESS_MS = {0, 320, 380, 360, 240, 280, 460, 420, 300};

    public static int pressMs(int motion) { return motion >= 0 && motion < PRESS_MS.length ? PRESS_MS[motion] : 0; }

    /** Transforms the canvas for the pressed key r; p = elapsed / pressMs(motion), 0..1. Call between save/restore around body and label. */
    public static void applyPress(Canvas c, RectF r, int motion, float p, boolean wide) {
        if (motion <= 0 || p <= 0 || p >= 1) return;
        float m = Math.min(r.width(), r.height()), s = (float) Math.sin(Math.PI * p), decay = 1f - p;
        float cx = r.centerX(), cy = r.centerY();
        switch (motion) {
            case 1: c.translate((float) (0.10f * m * Math.sin(p * 3 * 2 * Math.PI)) * decay, 0); break;
            case 2: c.rotate((float) ((wide ? 3 : 8) * Math.sin(p * 2.5 * 2 * Math.PI)) * decay, cx, cy); break;
            case 3: c.translate(0, -0.2f * r.height() * (float) Math.abs(Math.sin(p * 2 * Math.PI)) * decay); break;
            case 4: { float k = 1 + 0.16f * s; c.scale(k, k, cx, cy); break; }
            case 5: c.scale(1 + 0.10f * s, 1 - 0.14f * s, cx, cy); break;
            case 6: { float f = (float) Math.sin(p * 2.5 * 2 * Math.PI) * decay; c.scale(1 + 0.14f * f, 1 - 0.14f * f, cx, cy); break; }
            case 7:
                if (wide) { float k = 1 + 0.08f * s; c.scale(k, k, cx, cy); }
                else { float e = 1 - (1 - p) * (1 - p) * (1 - p); c.rotate(360 * e, cx, cy); }
                break;
            case 8: { float k = 1 - 0.08f * s; c.translate(0, 0.10f * r.height() * s); c.scale(k, k, cx, cy); break; }
        }
    }

    // ---------------- layout transitions ----------------
    public static final String[] IDS = {"slide", "lift", "fade", "zoom_in", "zoom_out", "tilt", "flip", "wipe", "center", "diagonal",
            "iris", "diamond", "blinds", "tiles", "fan", "book", "arc", "spring", "stack", "spiral"};
    public static final String[] NAMES = {"انزلاق أفقي", "انزلاق عمودي", "تلاشٍ", "تكبير تدريجي", "تصغير تدريجي", "ميلان", "قلب أفقي", "كشف جانبي",
            "كشف من الوسط", "انزلاق قطري", "كشف دائري", "كشف ماسي", "ستائر أفقية", "مربعات متتابعة", "مروحة جانبية", "طيّ الصفحة", "انزلاق مقوّس",
            "تمدّد مرن", "تراكب البطاقات", "دوّامة"};
    public static final int[] MS = {190, 190, 170, 190, 190, 210, 210, 190, 200, 200, 300, 290, 300, 320, 280, 300, 280, 320, 280, 300};

    public static int index(String id) { for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return i; return 0; }
    public static int duration(String id) { return MS[index(id)]; }
    public static boolean isPro(String id) { return index(id) >= 10; }

    /** Something that can draw a keyboard layer (old or new layout) at the origin. */
    public interface Layer { void draw(Canvas c); }

    private static final Path P = new Path();

    private static void layer(Canvas c, Layer l, float alpha, float W, float H) {
        if (alpha <= 0.002f) return;
        if (alpha >= 0.998f) { l.draw(c); return; }
        int s = c.saveLayerAlpha(0, 0, W, H, Math.round(alpha * 255));
        l.draw(c);
        c.restoreToCount(s);
    }

    private static float ease(float p) { return 1f - (1f - p) * (1f - p) * (1f - p); }

    /** Draws the transition at progress p (0..1, linear time); dir = +1 forward, −1 backward. */
    public static void draw(Canvas c, String id, float p, int dir, float W, float H, Layer old, Layer neu) {
        p = Math.max(0, Math.min(1, p));
        float e = ease(p);
        int s;
        switch (id == null ? "slide" : id) {
            case "lift":
                s = c.save(); c.translate(0, -dir * 0.27f * H * e); layer(c, old, 1 - e, W, H); c.restoreToCount(s);
                s = c.save(); c.translate(0, dir * 0.27f * H * (1 - e)); layer(c, neu, e, W, H); c.restoreToCount(s);
                break;
            case "fade":
                layer(c, old, 1 - p, W, H); layer(c, neu, p, W, H);
                break;
            case "zoom_in":
            case "zoom_out": {
                float k = "zoom_in".equals(id) ? 1 : -1;
                s = c.save(); float so = 1 + k * 0.23f * e; c.scale(so, so, W / 2, H / 2); layer(c, old, 1 - e, W, H); c.restoreToCount(s);
                s = c.save(); float sn = 1 - k * 0.23f * (1 - e); c.scale(sn, sn, W / 2, H / 2); layer(c, neu, e, W, H); c.restoreToCount(s);
                break;
            }
            case "tilt":
                s = c.save(); c.rotate(-dir * 11 * e, W / 2, H); c.translate(-dir * 0.10f * W * e, 0); layer(c, old, 1 - e, W, H); c.restoreToCount(s);
                s = c.save(); c.rotate(dir * 11 * (1 - e), W / 2, H); c.translate(dir * 0.10f * W * (1 - e), 0); layer(c, neu, e, W, H); c.restoreToCount(s);
                break;
            case "flip":
                if (p < 0.5f) {
                    float q = p / 0.5f;
                    s = c.save(); c.translate(-dir * 0.12f * W * q * 0.5f, 0); c.scale(1 - 0.975f * q, 1, W / 2, H / 2); old.draw(c); c.restoreToCount(s);
                } else {
                    float q = (p - 0.5f) / 0.5f;
                    s = c.save(); c.translate(dir * 0.12f * W * (1 - q) * 0.5f, 0); c.scale(0.025f + 0.975f * q, 1, W / 2, H / 2); neu.draw(c); c.restoreToCount(s);
                }
                break;
            case "wipe": {
                old.draw(c);
                s = c.save();
                if (dir > 0) c.clipRect(W * (1 - p), 0, W, H); else c.clipRect(0, 0, W * p, H);
                neu.draw(c);
                c.restoreToCount(s);
                break;
            }
            case "center":
                old.draw(c);
                s = c.save(); c.clipRect(W / 2 * (1 - e), 0, W / 2 * (1 + e), H); neu.draw(c); c.restoreToCount(s);
                break;
            case "diagonal":
                s = c.save(); c.translate(-dir * 0.21f * W * e, -0.24f * H * e); layer(c, old, 1 - e, W, H); c.restoreToCount(s);
                s = c.save(); c.translate(dir * 0.21f * W * (1 - e), 0.24f * H * (1 - e)); layer(c, neu, e, W, H); c.restoreToCount(s);
                break;
            case "iris":
                old.draw(c);
                P.reset(); P.addCircle(W / 2, H / 2, e * (float) Math.hypot(W / 2, H / 2), Path.Direction.CW);
                s = c.save(); c.clipPath(P); neu.draw(c); c.restoreToCount(s);
                break;
            case "diamond": {
                old.draw(c);
                float r = e * (W / 2 + H / 2);
                P.reset(); P.moveTo(W / 2, H / 2 - r); P.lineTo(W / 2 + r, H / 2); P.lineTo(W / 2, H / 2 + r); P.lineTo(W / 2 - r, H / 2); P.close();
                s = c.save(); c.clipPath(P); neu.draw(c); c.restoreToCount(s);
                break;
            }
            case "blinds": {
                old.draw(c);
                float sh = H / 5f;
                P.reset();
                for (int i = 0; i < 5; i++) { float cy = sh * (i + 0.5f), hh = sh / 2 * e; P.addRect(0, cy - hh, W, cy + hh, Path.Direction.CW); }
                s = c.save(); c.clipPath(P); neu.draw(c); c.restoreToCount(s);
                break;
            }
            case "tiles": {
                old.draw(c);
                float tw = W / 6f, th = H / 4f;
                P.reset();
                for (int i = 0; i < 6; i++) for (int j = 0; j < 4; j++) {
                    int step = (dir > 0 ? (5 - i) : i) + j;
                    float q = Math.max(0, Math.min(1, p * 1.8f - step * 0.1f));
                    if (q <= 0) continue;
                    float cx = tw * (i + 0.5f), cy = th * (j + 0.5f);
                    P.addRect(cx - tw / 2 * q, cy - th / 2 * q, cx + tw / 2 * q + 0.5f, cy + th / 2 * q + 0.5f, Path.Direction.CW);
                }
                s = c.save(); c.clipPath(P); neu.draw(c); c.restoreToCount(s);
                break;
            }
            case "fan": {
                float px = dir > 0 ? W : 0;
                s = c.save(); c.rotate(-dir * 32 * e, W - px, H); layer(c, old, 1 - e, W, H); c.restoreToCount(s);
                s = c.save(); c.rotate(dir * 32 * (1 - e), px, H); layer(c, neu, e, W, H); c.restoreToCount(s);
                break;
            }
            case "book": {
                float pivot = dir > 0 ? W : 0;
                s = c.save(); c.scale(0.22f + 0.78f * (1 - e), 1, W - pivot, H / 2); c.skew(0, -0.18f * e * dir); layer(c, old, 1 - e, W, H); c.restoreToCount(s);
                s = c.save(); c.scale(0.22f + 0.78f * e, 1, pivot, H / 2); c.skew(0, 0.18f * (1 - e) * dir); layer(c, neu, e, W, H); c.restoreToCount(s);
                break;
            }
            case "arc": {
                s = c.save(); c.translate(-dir * 0.3f * W * e, -0.18f * H * (float) Math.sin(Math.PI * e)); c.rotate(-dir * 6 * e, W / 2, H / 2); layer(c, old, 1 - e, W, H); c.restoreToCount(s);
                s = c.save(); c.translate(dir * 0.3f * W * (1 - e), -0.18f * H * (float) Math.sin(Math.PI * (1 - e))); c.rotate(dir * 6 * (1 - e), W / 2, H / 2); layer(c, neu, e, W, H); c.restoreToCount(s);
                break;
            }
            case "spring": {
                float f = (float) Math.sin(p * Math.PI * 2.5) * (1 - p);
                layer(c, old, 1 - Math.min(1, p * 2), W, H);
                s = c.save(); c.translate(dir * 0.1f * W * (1 - e), 0); c.scale(1 + 0.19f * f, 1 - 0.13f * f, W / 2, H); layer(c, neu, Math.min(1, p * 2), W, H); c.restoreToCount(s);
                break;
            }
            case "stack": {
                s = c.save(); float k = 1 - 0.16f * e; c.scale(k, k, W / 2, H / 2); layer(c, old, 1 - 0.5f * e, W, H); c.restoreToCount(s);
                s = c.save(); c.translate(dir * 0.65f * W * (1 - e), 0); neu.draw(c); c.restoreToCount(s);
                break;
            }
            case "spiral": {
                s = c.save(); c.rotate(-28 * e * dir, W / 2, H / 2); float ko = 1 - 0.36f * e; c.scale(ko, ko, W / 2, H / 2); layer(c, old, 1 - e, W, H); c.restoreToCount(s);
                s = c.save(); c.rotate(28 * (1 - e) * dir, W / 2, H / 2); float kn = 0.64f + 0.36f * e; c.scale(kn, kn, W / 2, H / 2); layer(c, neu, e, W, H); c.restoreToCount(s);
                break;
            }
            case "slide":
            default:
                s = c.save(); c.translate(-dir * 0.26f * W * e, 0); layer(c, old, 1 - e, W, H); c.restoreToCount(s);
                s = c.save(); c.translate(dir * 0.26f * W * (1 - e), 0); layer(c, neu, e, W, H); c.restoreToCount(s);
        }
    }
}
