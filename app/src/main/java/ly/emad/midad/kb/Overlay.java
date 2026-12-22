package ly.emad.midad.kb;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;

import ly.emad.midad.theme.KTheme;

/** Transparent layer over the whole keyboard: iPhone balloon key previews and long-press popups (spec §2.11, §2.12). Owner: kb. */
public final class Overlay extends View {
    static final String EMOJI_ITEM = "\u0001emoji";
    private final float d;
    private KTheme theme = new KTheme();
    private float ox, oy; // KeyView origin in overlay coordinates

    // ---- preview
    private boolean pOn, pClosing;
    private long pT;
    private float pOpenMs = 75, pCloseMs = 50;
    private final Path balloon = new Path();
    private final RectF box = new RectF(), cap = new RectF(), tmp = new RectF();
    private String pLabel;
    private Typeface pFace;
    private boolean pArabic;
    private float pTextSize, pivotX, pivotY;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG), shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect bounds = new Rect();
    private static final PathInterpolator EASE = new PathInterpolator(0.23f, 1f, 0.32f, 1f);
    private static final OvershootInterpolator OVER = new OvershootInterpolator(1.5f);

    // ---- popup
    private boolean uOn, uClosing;
    private long uT;
    private String[] items = new String[0];
    private final RectF[] cells = new RectF[40];
    private final RectF popBox = new RectF();
    private int sel, count, perRow;
    private float cellW, cellH, uPivotX, uPivotY, fingerX, fingerY, uText;
    private Typeface uFace;

    public Overlay(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        for (int i = 0; i < cells.length; i++) cells[i] = new RectF();
        text.setTextAlign(Paint.Align.CENTER);
        setWillNotDraw(false);
        setClickable(false);
        setFocusable(false);
    }

    void setTheme(KTheme t) { theme = t; }
    void setOrigin(float x, float y) { ox = x; oy = y; }

    /** speed pref preview_speed: 0 instant, 1 fast (x0.5), 2 normal (x1). */
    void setSpeed(int speed) {
        float f = speed <= 0 ? 0f : speed == 1 ? 0.5f : 1f;
        pOpenMs = (theme.ios ? 150 : 150) * f;
        pCloseMs = (theme.ios ? 100 : 120) * f;
    }

    // ======================================================================= preview
    void showPreview(Key k, Typeface face, boolean arabic) {
        float kw = k.vis.width(), kh = k.vis.height();
        cap.set(k.vis.left + ox, k.vis.top + oy, k.vis.right + ox, k.vis.bottom + oy);
        pLabel = k.drawLabel != null ? k.drawLabel : k.label;
        pFace = face;
        pArabic = arabic;
        float W = getWidth();
        balloon.reset();
        if (theme.ios) {
            float bw = Math.max(1.6f * kw, 44 * d), bh = 1.08f * kh;
            float bottom = cap.top - 0.08f * kh;
            float left = cap.centerX() - bw / 2;
            left = Math.max(d, Math.min(W - d - bw, left));
            box.set(left, bottom - bh, left + bw, bottom);
            float rc = 0.3f * Math.min(kw, kh), rb = 0.3f * Math.min(bw, bh);
            float neckY = cap.top + 0.22f * kh;
            Path p = balloon;
            p.moveTo(cap.left, neckY);
            p.cubicTo(cap.left, neckY - 0.17f * kh, box.left, box.bottom + 0.14f * kh, box.left, box.bottom - 0.02f * kh);
            p.lineTo(box.left, box.top + rb);
            p.quadTo(box.left, box.top, box.left + rb, box.top);
            p.lineTo(box.right - rb, box.top);
            p.quadTo(box.right, box.top, box.right, box.top + rb);
            p.lineTo(box.right, box.bottom - 0.02f * kh);
            p.cubicTo(box.right, box.bottom + 0.14f * kh, cap.right, neckY - 0.17f * kh, cap.right, neckY);
            p.lineTo(cap.right, cap.bottom - rc);
            p.quadTo(cap.right, cap.bottom, cap.right - rc, cap.bottom);
            p.lineTo(cap.left + rc, cap.bottom);
            p.quadTo(cap.left, cap.bottom, cap.left, cap.bottom - rc);
            p.close();
            pTextSize = (pLabel.codePointCount(0, pLabel.length()) > 2 ? 0.34f : 0.60f) * bh;
            pivotX = cap.centerX(); pivotY = cap.bottom;
        } else {
            float bw = 1.12f * Math.max(kw, 34 * d), bh = 1.12f * kh;
            float bottom = cap.top + 2 * d;
            float left = Math.max(d, Math.min(W - d - bw, cap.centerX() - bw / 2));
            box.set(left, bottom - bh, left + bw, bottom);
            balloon.addRoundRect(box, 14 * d, 14 * d, Path.Direction.CW);
            pTextSize = (pLabel.codePointCount(0, pLabel.length()) > 2 ? 0.32f : 0.5f) * bh;
            pivotX = box.centerX(); pivotY = box.bottom;
        }
        pOn = true; pClosing = false;
        pT = SystemClock.uptimeMillis();
        postInvalidateOnAnimation();
    }

    void hidePreview() {
        if (!pOn || pClosing) return;
        if (pCloseMs <= 0) { pOn = false; invalidate(); return; }
        pClosing = true;
        pT = SystemClock.uptimeMillis();
        postInvalidateOnAnimation();
    }

    void hidePreviewNow() { pOn = false; pClosing = false; invalidate(); }

    // ======================================================================= popup
    boolean popupOn() { return uOn && !uClosing; }

    /** Shows the alternates popup for key k (KeyView coordinates), unit = key unit width px. */
    void showPopup(Key k, String[] its, float unit, Typeface face, float fx) {
        items = its;
        count = Math.min(its.length, cells.length);
        uFace = face;
        float kh = k.vis.height();
        cellH = 0.92f * kh;
        text.setTypeface(face);
        text.setTextScaleX(1f);
        text.setTextSize(0.36f * kh);
        float widest = 0;
        for (int i = 0; i < count; i++) if (!its[i].startsWith("\u0001") && !Key.RIYAL.equals(its[i])) widest = Math.max(widest, text.measureText(its[i]));
        cellW = Math.max(0.95f * unit, 18 * d + widest);
        perRow = Math.min(8, count);
        int rows = (count + perRow - 1) / perRow;
        float pad = 5 * d;
        float W = getWidth();
        float kx = k.vis.centerX() + ox;
        boolean toLeft = kx > W / 2f;
        float boxW = perRow * cellW + 2 * pad, boxH = rows * cellH + 2 * pad;
        float bottom = k.vis.top + oy;
        // first cell sits over the pressed key
        float firstLeft = kx - cellW / 2f;
        float left = toLeft ? firstLeft + cellW - perRow * cellW - pad : firstLeft - pad;
        left = Math.max(2 * d, Math.min(W - 2 * d - boxW, left));
        popBox.set(left, bottom - boxH, left + boxW, bottom);
        for (int i = 0; i < count; i++) {
            int r = i / perRow, c = i % perRow;
            int col = toLeft ? perRow - 1 - c : c;
            float x = popBox.left + pad + col * cellW;
            float y = popBox.bottom - pad - (r + 1) * cellH;
            cells[i].set(x, y, x + cellW, y + cellH);
        }
        sel = 0;
        uOn = true; uClosing = false;
        uT = SystemClock.uptimeMillis();
        uPivotX = kx; uPivotY = bottom;
        fingerX = fx + ox; fingerY = bottom;
        uText = cellH;
        hidePreviewNow();
        postInvalidateOnAnimation();
    }

    /** Finger moved (KeyView coordinates). */
    void popupMove(float x, float y) {
        if (!uOn) return;
        fingerX = x + ox; fingerY = y + oy;
        int best = sel;
        float bd = Float.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            RectF c = cells[i];
            float dx = fingerX < c.left ? c.left - fingerX : fingerX > c.right ? fingerX - c.right : 0;
            float dy = fingerY < c.top ? c.top - fingerY : fingerY > c.bottom ? (fingerY - c.bottom) * 0.25f : 0;
            float dd = dx * dx + dy * dy;
            if (dd < bd) { bd = dd; best = i; }
        }
        if (best != sel) { sel = best; invalidate(); }
    }

    String popupItem() { return uOn && sel < count ? items[sel] : null; }

    void hidePopup() {
        if (!uOn || uClosing) return;
        uClosing = true;
        uT = SystemClock.uptimeMillis();
        postInvalidateOnAnimation();
    }

    // ======================================================================= draw
    @Override protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        boolean more = false;
        if (pOn) more |= drawPreview(c, now);
        if (uOn) more |= drawPopup(c, now);
        if (more) postInvalidateOnAnimation();
    }

    private boolean drawPreview(Canvas c, long now) {
        float t;
        boolean more = false;
        float sc, alpha = 1f;
        if (!pClosing) {
            t = pOpenMs <= 0 ? 1f : Math.min(1f, (now - pT) / pOpenMs);
            float e = EASE.getInterpolation(t);
            float from = theme.ios ? 0.48f : 0.64f;
            sc = from + (1 - from) * e;
            more = t < 1f;
        } else {
            t = pCloseMs <= 0 ? 1f : Math.min(1f, (now - pT) / pCloseMs);
            float e = EASE.getInterpolation(t);
            sc = 1f - 0.3f * e;
            alpha = 1f - e;
            if (t >= 1f) { pOn = false; pClosing = false; return false; }
            more = true;
        }
        int s = c.save();
        c.scale(sc, sc, pivotX, pivotY);
        int a = (int) (255 * alpha);
        if (theme.ios) {
            shadow.setColor(theme.preview);
            shadow.setAlpha(a);
            shadow.setShadowLayer(4 * d, 0, 1 * d, theme.dark ? 0x66000000 : 0x38000000);
            c.drawPath(balloon, shadow);
        } else {
            fill.setColor(0xFF000000);
            fill.setAlpha(a * 50 / 255);
            c.save(); c.translate(0, 2 * d); c.drawPath(balloon, fill); c.restore();
            fill.setColor(theme.preview);
            fill.setAlpha(a);
            c.drawPath(balloon, fill);
        }
        text.setTypeface(pFace);
        text.setTextScaleX(1f);
        text.setTextSize(pTextSize);
        text.setColor(theme.previewText);
        text.setAlpha(a);
        fitText(text, pLabel, box.width() * 0.9f);
        drawCentered(c, pLabel, box.centerX(), box.centerY(), pArabic, text);
        c.restoreToCount(s);
        return more;
    }

    private boolean drawPopup(Canvas c, long now) {
        float sc, alpha = 1f;
        boolean more;
        if (!uClosing) {
            float t = Math.min(1f, (now - uT) / 260f);
            sc = 0.55f + 0.45f * OVER.getInterpolation(t);
            alpha = Math.min(1f, t * 3f);
            more = t < 1f;
        } else {
            float t = Math.min(1f, (now - uT) / 130f);
            sc = 1f - 0.06f * t;
            alpha = 1f - t;
            if (t >= 1f) { uOn = false; uClosing = false; return false; }
            more = true;
        }
        int s = c.save();
        c.scale(sc, sc, uPivotX, uPivotY);
        int a = (int) (255 * Math.max(0f, Math.min(1f, alpha)));
        float r = 14 * d;
        fill.setColor(0xFF000000);
        fill.setAlpha(a * (theme.dark ? 80 : 40) / 255);
        tmp.set(popBox); tmp.offset(0, 2 * d);
        c.drawRoundRect(tmp, r, r, fill);
        fill.setColor(theme.preview);
        fill.setAlpha(a);
        c.drawRoundRect(popBox, r, r, fill);
        for (int i = 0; i < count; i++) {
            RectF cell = cells[i];
            boolean on = i == sel;
            if (on) {
                fill.setColor(theme.selected);
                fill.setAlpha(a);
                c.drawRoundRect(cell, 9.8f * d, 9.8f * d, fill);
            }
            int col = on ? theme.accentText : theme.previewText;
            String it = items[i];
            float grow = 1f;
            if (!uClosing) {
                float dist = Math.abs(fingerX - cell.centerX()) / Math.max(1f, cellW);
                grow = 1f + 0.10f * Math.max(0f, 1f - dist);
            }
            int ic = iconFor(it);
            if (ic >= 0) {
                Icons.draw(c, ic, cell.centerX(), cell.centerY(), Math.min(cell.height() * 0.5f, 24 * d) * grow, (col & 0x00FFFFFF) | (a << 24));
                continue;
            }
            text.setTypeface(uFace);
            text.setTextScaleX(1f);
            text.setTextSize((it.codePointCount(0, it.length()) > 3 ? 0.30f : 0.45f) * cellH * grow);
            text.setColor(col);
            text.setAlpha(a);
            fitText(text, it, cell.width() * 0.92f);
            drawCentered(c, it, cell.centerX(), cell.centerY(), isArabic(it), text);
        }
        c.restoreToCount(s);
        return more;
    }

    static int iconFor(String it) {
        if (it == null) return -1;
        switch (it) {
            case Key.STAMP_DATE: return Icons.DATE;
            case Key.STAMP_HIJRI: return Icons.HIJRI;
            case Key.STAMP_TIME: return Icons.CLOCK;
            case Key.RIYAL: return Icons.RIYAL;
            case EMOJI_ITEM: return Icons.EMOJI;
            default: return -1;
        }
    }

    static boolean isArabic(String s) {
        for (int i = 0; i < s.length(); i++) { char ch = s.charAt(i); if (ch >= 0x0600 && ch <= 0x06FF || ch >= 0xFB50) return true; }
        return false;
    }

    private void fitText(Paint p, String s, float maxW) {
        float w = p.measureText(s);
        int guard = 0;
        while (w > maxW && p.getTextSize() > 6 * d && guard++ < 30) { p.setTextSize(p.getTextSize() * 0.94f); w = p.measureText(s); }
    }

    /** Draws text centred; Arabic glyphs optically centred (spec §1.6). */
    private void drawCentered(Canvas c, String s, float cx, float cy, boolean arabic, Paint p) {
        Paint.FontMetrics fm = null;
        float base = cy - (p.ascent() + p.descent()) / 2f;
        if (arabic) {
            p.getTextBounds(s, 0, s.length(), bounds);
            float vis = base + (bounds.top + bounds.bottom) / 2f;
            base += (cy - vis) * 0.75f;
        }
        c.drawText(s, cx, base, p);
    }
}
