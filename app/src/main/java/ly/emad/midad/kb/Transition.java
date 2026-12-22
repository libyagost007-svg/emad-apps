package ly.emad.midad.kb;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** Layout-switch transitions (pref "layout_transition", default "slide"). Draws the old snapshot and the new layout. Owner: kb. */
final class Transition {
    interface Content { void drawContent(Canvas c); }

    static final String[] IDS = {"slide", "lift", "fade", "zoom_in", "zoom_out", "tilt", "flip", "wipe", "center", "diagonal", "iris", "diamond",
            "blinds", "tiles", "fan", "book", "arc", "spring", "stack", "spiral"};
    static final String[] NAMES = {"انزلاق أفقي", "انزلاق عمودي", "تلاشٍ", "تكبير تدريجي", "تصغير تدريجي", "ميلان", "قلب أفقي", "كشف جانبي",
            "كشف من الوسط", "انزلاق قطري", "كشف دائري", "كشف ماسي", "ستائر أفقية", "مربعات متتابعة", "مروحة جانبية", "طيّ الصفحة", "انزلاق مقوّس",
            "تمدّد مرن", "تراكب البطاقات", "دوّامة"};
    static final int[] MS = {190, 190, 170, 190, 190, 210, 210, 190, 200, 200, 300, 290, 300, 320, 280, 300, 280, 320, 280, 300};

    static int duration(String id) { for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return MS[i]; return 190; }

    private final Path path = new Path();
    private final RectF rf = new RectF();
    private final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint dim = new Paint();

    /** p = eased progress 0..1, dir = +1/-1 (direction of the swipe). */
    void draw(Canvas c, String type, float p, Bitmap old, int w, int h, int dir, Content fresh) {
        float q = 1f - p;
        int s;
        switch (type) {
            case "lift":
                drawOld(c, old, 0, -h * 0.35f * p, 1f, q);
                s = c.save(); c.translate(0, h * 0.35f * q); alpha(c, p, w, h, fresh); c.restoreToCount(s);
                return;
            case "fade":
                drawOld(c, old, 0, 0, 1f, q);
                alpha(c, p, w, h, fresh);
                return;
            case "zoom_in":
                drawOld(c, old, 0, 0, 1f + 0.12f * p, q);
                s = c.save(); c.scale(0.88f + 0.12f * p, 0.88f + 0.12f * p, w / 2f, h / 2f); alpha(c, p, w, h, fresh); c.restoreToCount(s);
                return;
            case "zoom_out":
                drawOld(c, old, 0, 0, 1f - 0.12f * p, q);
                s = c.save(); c.scale(1.12f - 0.12f * p, 1.12f - 0.12f * p, w / 2f, h / 2f); alpha(c, p, w, h, fresh); c.restoreToCount(s);
                return;
            case "tilt":
                s = c.save(); c.rotate(-7f * p * dir, w / 2f, h * 1.6f); drawOld(c, old, 0, 0, 1f, q); c.restoreToCount(s);
                s = c.save(); c.rotate(7f * q * dir, w / 2f, h * 1.6f); alpha(c, p, w, h, fresh); c.restoreToCount(s);
                return;
            case "flip":
                if (p < 0.5f) { s = c.save(); c.scale(1f - p * 2f, 1f, w / 2f, h / 2f); drawOld(c, old, 0, 0, 1f, 1f); c.restoreToCount(s); }
                else { s = c.save(); c.scale((p - 0.5f) * 2f, 1f, w / 2f, h / 2f); fresh.drawContent(c); c.restoreToCount(s); }
                return;
            case "wipe":
                drawOld(c, old, 0, 0, 1f, 1f);
                s = c.save();
                if (dir > 0) c.clipRect(w * q, 0, w, h); else c.clipRect(0, 0, w * p, h);
                fresh.drawContent(c);
                c.restoreToCount(s);
                return;
            case "center":
                drawOld(c, old, 0, 0, 1f, 1f);
                s = c.save(); c.clipRect(w / 2f * q, 0, w - w / 2f * q, h); fresh.drawContent(c); c.restoreToCount(s);
                return;
            case "diagonal":
                drawOld(c, old, -dir * w * 0.5f * p, -h * 0.5f * p, 1f, q);
                s = c.save(); c.translate(dir * w * 0.5f * q, h * 0.5f * q); alpha(c, p, w, h, fresh); c.restoreToCount(s);
                return;
            case "iris": {
                drawOld(c, old, 0, 0, 1f, 1f);
                float r = (float) Math.hypot(w / 2f, h / 2f) * p;
                path.reset(); path.addCircle(w / 2f, h / 2f, Math.max(r, 0.1f), Path.Direction.CW);
                s = c.save(); c.clipPath(path); fresh.drawContent(c); c.restoreToCount(s);
                return;
            }
            case "diamond": {
                drawOld(c, old, 0, 0, 1f, 1f);
                float r = (w / 2f + h / 2f) * p;
                path.reset(); path.moveTo(w / 2f, h / 2f - r); path.lineTo(w / 2f + r, h / 2f); path.lineTo(w / 2f, h / 2f + r); path.lineTo(w / 2f - r, h / 2f); path.close();
                s = c.save(); c.clipPath(path); fresh.drawContent(c); c.restoreToCount(s);
                return;
            }
            case "blinds": {
                drawOld(c, old, 0, 0, 1f, 1f);
                int n = 6;
                float sh = h / (float) n;
                path.reset();
                for (int i = 0; i < n; i++) path.addRect(0, i * sh, w, i * sh + sh * p, Path.Direction.CW);
                s = c.save(); c.clipPath(path); fresh.drawContent(c); c.restoreToCount(s);
                return;
            }
            case "tiles": {
                drawOld(c, old, 0, 0, 1f, 1f);
                int cols = 8, rows = 4;
                float tw = w / (float) cols, th = h / (float) rows;
                path.reset();
                for (int r = 0; r < rows; r++) for (int col = 0; col < cols; col++) {
                    int order = dir > 0 ? col + r : (cols - 1 - col) + r;
                    float start = order / (float) (cols + rows) * 0.6f;
                    float t = Math.max(0f, Math.min(1f, (p - start) / 0.4f));
                    if (t <= 0) continue;
                    float cx = col * tw + tw / 2, cy = r * th + th / 2;
                    path.addRect(cx - tw / 2 * t, cy - th / 2 * t, cx + tw / 2 * t, cy + th / 2 * t, Path.Direction.CW);
                }
                s = c.save(); c.clipPath(path); fresh.drawContent(c); c.restoreToCount(s);
                return;
            }
            case "fan":
                drawOld(c, old, 0, 0, 1f, q);
                s = c.save(); c.rotate(-22f * q * dir, dir > 0 ? w : 0, h); alpha(c, p, w, h, fresh); c.restoreToCount(s);
                return;
            case "book": {
                // the old page folds away around the far edge, revealing the new one
                fresh.drawContent(c);
                s = c.save();
                float ax = dir > 0 ? 0 : w;
                c.scale(Math.max(0.001f, q), 1f, ax, h / 2f);
                drawOld(c, old, 0, 0, 1f, 1f);
                dim.setColor(((int) (70 * p) << 24));
                c.drawRect(0, 0, w, h, dim);
                c.restoreToCount(s);
                return;
            }
            case "arc": {
                float dx = dir * w * q, dy = -h * 0.25f * (float) Math.sin(Math.PI * q);
                drawOld(c, old, -dir * w * p, -h * 0.25f * (float) Math.sin(Math.PI * p), 1f, q);
                s = c.save(); c.translate(dx, dy); fresh.drawContent(c); c.restoreToCount(s);
                return;
            }
            case "spring": {
                drawOld(c, old, 0, 0, 1f, q);
                float t = p;
                float sc = (float) (1 - Math.exp(-6 * t) * Math.cos(10 * t));
                s = c.save(); c.scale(sc, 0.6f + 0.4f * sc, w / 2f, h); fresh.drawContent(c); c.restoreToCount(s);
                return;
            }
            case "stack":
                s = c.save(); c.scale(1f - 0.08f * p, 1f - 0.08f * p, w / 2f, h / 2f); drawOld(c, old, 0, 0, 1f, 1f);
                dim.setColor(((int) (90 * p) << 24)); c.drawRect(0, 0, w, h, dim); c.restoreToCount(s);
                s = c.save(); c.translate(0, h * q); fresh.drawContent(c); c.restoreToCount(s);
                return;
            case "spiral":
                drawOld(c, old, 0, 0, 1f, q);
                s = c.save(); c.rotate(-90f * q * dir, w / 2f, h / 2f); c.scale(Math.max(0.01f, p), Math.max(0.01f, p), w / 2f, h / 2f);
                fresh.drawContent(c); c.restoreToCount(s);
                return;
            default: // slide
                drawOld(c, old, -dir * w * p, 0, 1f, 1f);
                s = c.save(); c.translate(dir * w * q, 0); fresh.drawContent(c); c.restoreToCount(s);
        }
    }

    private void drawOld(Canvas c, Bitmap old, float dx, float dy, float scale, float alpha) {
        if (old == null || alpha <= 0.001f) return;
        bmp.setAlpha((int) (255 * Math.max(0, Math.min(1, alpha))));
        int s = c.save();
        c.translate(dx, dy);
        if (scale != 1f) c.scale(scale, scale, old.getWidth() / 2f, old.getHeight() / 2f);
        c.drawBitmap(old, 0, 0, bmp);
        c.restoreToCount(s);
    }

    private void alpha(Canvas c, float a, int w, int h, Content fresh) {
        if (a >= 0.999f) { fresh.drawContent(c); return; }
        rf.set(-w, -h, w * 2, h * 2);
        int s = c.saveLayerAlpha(rf, (int) (255 * Math.max(0, a)));
        fresh.drawContent(c);
        c.restoreToCount(s);
    }
}
