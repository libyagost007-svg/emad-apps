package ly.emad.midad.theme;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.List;

/** A small keyboard drawn with a theme: gallery cards, the detail sheet, the editor and the settings previews. */
final class Mini {
    private Mini() { }

    static final class Slot {
        final RectF r = new RectF();
        int role, row, col;
        String label;
        float press;
        long downAt = -1, upAt = -1;
    }

    private static final String[][] ROWS = {{"ض", "ص", "ث", "ق", "ف", "غ", "ع"}, {"ش", "س", "ي", "ب", "ل", "ا", "ت"}, {"ذ", "ء", "ر", "ى", "ة", "و"}};

    /** Lays out 4 rows inside box, left to right like the real keyboard (ض at the left, delete and Enter at the right). */
    static List<Slot> layout(RectF box, KTheme t, float density) {
        List<Slot> out = new ArrayList<>();
        float top = box.top + box.height() * 0.04f, bottom = box.bottom - box.height() * 0.03f;
        float rowH = (bottom - top) / 4f;
        float sd = density * t.scale;
        float gy = Math.min(t.rowGapDp() * sd, rowH * 0.2f), gx = Math.min(t.keyInsetDp() * sd, rowH * 0.15f);
        float side = box.width() * 0.012f;
        float unit = (box.width() - 2 * side) / 7f;
        for (int r = 0; r < 3; r++) {
            String[] keys = ROWS[r];
            for (int i = 0; i < keys.length; i++) {
                Slot s = new Slot();
                float left = box.left + side + i * unit;
                s.r.set(left + gx, top + r * rowH + gy, left + unit - gx, top + (r + 1) * rowH - gy);
                s.role = KTheme.ROLE_LETTER; s.row = r; s.col = i; s.label = keys[i];
                out.add(s);
            }
            if (r == 2) {
                Slot s = new Slot();
                float left = box.left + side + 6 * unit;
                s.r.set(left + gx, top + r * rowH + gy, left + unit - gx, top + (r + 1) * rowH - gy);
                s.role = KTheme.ROLE_DELETE; s.row = r; s.col = 6; s.label = "⌫";
                out.add(s);
            }
        }
        float[] w = {1.5f, 1f, 3f, 1.5f};
        int[] roles = {KTheme.ROLE_MODE, KTheme.ROLE_EMOJI, KTheme.ROLE_SPACE, KTheme.ROLE_ACCENT};
        String[] labels = {"١٢٣", "☺", "", "↵"};
        float x = box.left + side;
        for (int i = 0; i < 4; i++) {
            Slot s = new Slot();
            s.r.set(x + gx, top + 3 * rowH + gy, x + w[i] * unit - gx, bottom - gy);
            x += w[i] * unit;
            s.role = roles[i]; s.row = 3; s.col = i; s.label = labels[i];
            out.add(s);
        }
        return out;
    }

    private static final Paint TP = new Paint(Paint.ANTI_ALIAS_FLAG), IP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path IPATH = new Path();
    static { TP.setTextAlign(Paint.Align.CENTER); IP.setStyle(Paint.Style.STROKE); IP.setStrokeCap(Paint.Cap.ROUND); IP.setStrokeJoin(Paint.Join.ROUND); }

    /** Draws the whole preview keyboard (background + keys + labels) inside box, clipped by radius. */
    static void draw(Context c, Canvas cv, RectF box, KTheme t, long time, float radius, List<Slot> slots, int selectedRole) {
        float density = c.getResources().getDisplayMetrics().density;
        if (slots == null) slots = layout(box, t, density);
        cv.save();
        Path clip = new Path();
        clip.addRoundRect(box, radius, radius, Path.Direction.CW);
        cv.clipPath(clip);
        t.drawBackground(c, cv, box, 0, time);
        for (Slot s : slots) {
            float ps = t.pressScale(s.press);
            if (ps != 1f) { cv.save(); cv.scale(ps, ps, s.r.centerX(), s.r.centerY()); }
            t.drawKey(c, cv, s.r, s.role, s.press, s.row, s.col);
            label(c, cv, t, s);
            if (selectedRole >= 0 && group(s.role) == selectedRole) {
                IP.setStrokeWidth(density * 1.6f);
                IP.setColor(0xFFFFC94D);
                IP.setPathEffect(new android.graphics.DashPathEffect(new float[]{density * 3, density * 2.5f}, 0));
                cv.drawRoundRect(s.r.left - density, s.r.top - density, s.r.right + density, s.r.bottom + density, density * 6, density * 6, IP);
                IP.setPathEffect(null);
            }
            if (ps != 1f) cv.restore();
        }
        t.drawOverlay(cv, time);
        cv.restore();
    }

    /** Key group used by the editor: 0 letters, 1 function keys, 2 Enter, 3 delete, 4 shift, 5 ?123, 6 number row. */
    static int group(int role) {
        switch (role) {
            case KTheme.ROLE_LETTER: case KTheme.ROLE_SPACE: return 0;
            case KTheme.ROLE_ACCENT: return 2;
            case KTheme.ROLE_DELETE: return 3;
            case KTheme.ROLE_SHIFT: return 4;
            case KTheme.ROLE_MODE: return 5;
            case KTheme.ROLE_DIGIT: return 6;
            default: return 1;
        }
    }

    static void label(Context c, Canvas cv, KTheme t, Slot s) {
        int col = t.labelColor(s.role, s.row, s.col);
        float h = s.r.height(), cx = s.r.centerX(), cy = s.r.centerY();
        float sink = 0;
        if (t.user3d || t.keyDepthDp > 0) {
            float depth = Math.min(h * 0.25f, (t.user3d ? t.userDepth : t.keyDepthDp) * c.getResources().getDisplayMetrics().density * t.scale);
            cy = s.r.top + (h - depth) / 2 + depth * 0.75f * s.press;
            sink = depth;
        }
        float hh = h - sink;
        if (s.role == KTheme.ROLE_DELETE || s.role == KTheme.ROLE_ACCENT || s.role == KTheme.ROLE_EMOJI) {
            float sz = Math.min(hh * 0.5f, s.r.width() * 0.5f) / 2f;
            IP.setColor(col);
            IP.setStrokeWidth(Math.max(1f, sz * 0.16f));
            IP.clearShadowLayer();
            IPATH.reset();
            if (s.role == KTheme.ROLE_DELETE) {
                IPATH.moveTo(cx - sz * 1.1f, cy);
                IPATH.lineTo(cx - sz * 0.45f, cy - sz * 0.72f);
                IPATH.lineTo(cx + sz, cy - sz * 0.72f);
                IPATH.lineTo(cx + sz, cy + sz * 0.72f);
                IPATH.lineTo(cx - sz * 0.45f, cy + sz * 0.72f);
                IPATH.close();
                cv.drawPath(IPATH, IP);
                float k = sz * 0.3f, ox = cx + sz * 0.22f;
                cv.drawLine(ox - k, cy - k, ox + k, cy + k, IP);
                cv.drawLine(ox - k, cy + k, ox + k, cy - k, IP);
            } else if (s.role == KTheme.ROLE_ACCENT) {
                IPATH.moveTo(cx + sz * 0.9f, cy - sz * 0.8f);
                IPATH.lineTo(cx + sz * 0.9f, cy + sz * 0.15f);
                IPATH.lineTo(cx - sz * 0.9f, cy + sz * 0.15f);
                cv.drawPath(IPATH, IP);
                cv.drawLine(cx - sz * 0.9f, cy + sz * 0.15f, cx - sz * 0.45f, cy - sz * 0.3f, IP);
                cv.drawLine(cx - sz * 0.9f, cy + sz * 0.15f, cx - sz * 0.45f, cy + sz * 0.6f, IP);
            } else {
                cv.drawCircle(cx, cy, sz * 0.95f, IP);
                cv.drawArc(cx - sz * 0.5f, cy - sz * 0.2f, cx + sz * 0.5f, cy + sz * 0.55f, 20, 140, false, IP);
                IP.setStyle(Paint.Style.FILL);
                cv.drawCircle(cx - sz * 0.35f, cy - sz * 0.25f, sz * 0.12f, IP);
                cv.drawCircle(cx + sz * 0.35f, cy - sz * 0.25f, sz * 0.12f, IP);
                IP.setStyle(Paint.Style.STROKE);
            }
            return;
        }
        if (s.label == null || s.label.isEmpty()) return;
        boolean letter = s.role == KTheme.ROLE_LETTER;
        TP.setTypeface(letter ? t.arFont : t.boldFont);
        float size = letter ? hh * (t.ios ? 0.53f : 0.49f) : hh * 0.36f;
        TP.setTextSize(size);
        TP.setColor(col);
        t.styleLabel(TP, s.role);
        Paint.FontMetrics fm = TP.getFontMetrics();
        float base = cy - (fm.ascent + fm.descent) / 2 - (letter ? hh * 0.04f : 0);
        cv.drawText(s.label, cx, base, TP);
        TP.clearShadowLayer();
    }
}
