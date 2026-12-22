package ly.emad.midad.kb;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextDirectionHeuristics;
import android.text.TextPaint;
import android.view.View;
import android.view.animation.BounceInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;

import ly.emad.midad.theme.KTheme;

/** Transparent layer over the whole keyboard: iPhone balloon key previews, long-press popups (spec §2.11, §2.12) and the
 *  space-bar cursor lens (pref cursor_lens). Owner: surface. */
public final class Overlay extends View {
    static final String EMOJI_ITEM = "\u0001emoji";
    private final float d;
    private KTheme theme = new KTheme();
    private float ox, oy; // KeyView origin in overlay coordinates

    // ---- preview
    private boolean pOn, pClosing;
    private long pT, pOpenT;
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
    private float uOpenMs = 260, uCloseMs = 130;
    private String uEffect = "expand";
    private static final OvershootInterpolator OVER3 = new OvershootInterpolator(3f);
    private static final BounceInterpolator BOUNCE = new BounceInterpolator();

    // ---- cursor lens
    private boolean lOn, lClosing;
    private long lT;
    private StaticLayout lLayout;
    private float lCursorX, lTextSize;
    private boolean lRtl;
    private final RectF lBox = new RectF();
    private final TextPaint lPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path lClip = new Path();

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

    /** speed pref preview_speed: 0 instant, 1 fast (x0.5), 2 normal (x1) (the old three choices), or a slider speed
     *  25..400 % (100 = normal, 200 = fast, 400 = instant). */
    public void setSpeed(int speed) {
        float f = previewFactor(speed);
        pOpenMs = (theme.ios ? 150 : 150) * f;
        pCloseMs = (theme.ios ? 100 : 120) * f;
    }

    /** Duration factor of the key preview for a preview_speed value (0 = instant). */
    public static float previewFactor(int v) {
        if (v <= 0) return 0f;
        if (v == 1) return 0.5f;
        if (v < 10) return 1f;
        if (v >= 400) return 0f;
        return 100f / Math.max(25, v);
    }

    /** Long-press popup motion: speed % (pref popup_anim_speed, 100 = the original 260 / 130 ms) and effect
     *  (pref popup_effect: expand = grows with a small overshoot (default), slide, fade, bounce). */
    public void setPopupMotion(int speedPct, String effect) {
        float f = 100f / Math.max(25, Math.min(400, speedPct <= 0 ? 100 : speedPct));
        uOpenMs = 260 * f;
        uCloseMs = 130 * f;
        uEffect = effect == null ? "expand" : effect;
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
            // outline: key cap (corners 0.3 × short side) → straight sides up to 22 % of the cap → necks (cubic, both
            // controls at the midpoint height between the box bottom and the neck start) flaring out to the box
            // sides 0.4 × box corner above the box bottom → box (corners 0.3 × its short side)
            float rc = 0.3f * Math.min(kw, kh), rb = 0.3f * Math.min(bw, bh);
            float neckY = cap.top + 0.22f * kh;
            float midY = (box.bottom + neckY) / 2f;
            float sideB = box.bottom - 0.4f * rb;
            Path p = balloon;
            p.moveTo(cap.left + rc, cap.bottom);
            p.lineTo(cap.right - rc, cap.bottom);
            p.quadTo(cap.right, cap.bottom, cap.right, cap.bottom - rc);
            p.lineTo(cap.right, neckY);
            p.cubicTo(cap.right, midY, box.right, midY, box.right, sideB);
            p.lineTo(box.right, box.top + rb);
            p.quadTo(box.right, box.top, box.right - rb, box.top);
            p.lineTo(box.left + rb, box.top);
            p.quadTo(box.left, box.top, box.left, box.top + rb);
            p.lineTo(box.left, sideB);
            p.cubicTo(box.left, midY, cap.left, midY, cap.left, neckY);
            p.lineTo(cap.left, cap.bottom - rc);
            p.quadTo(cap.left, cap.bottom, cap.left + rc, cap.bottom);
            p.close();
            pTextSize = (pLabel.codePointCount(0, pLabel.length()) > 2 ? 0.34f : 0.60f) * bh;
            pivotX = cap.centerX(); pivotY = cap.centerY();
        } else {
            float bw = 1.12f * Math.max(kw, 34 * d), bh = 1.12f * kh;
            float bottom = cap.top + 2 * d;
            float left = Math.max(d, Math.min(W - d - bw, cap.centerX() - bw / 2));
            box.set(left, bottom - bh, left + bw, bottom);
            balloon.addRoundRect(box, 14 * d, 14 * d, Path.Direction.CW);
            pTextSize = (pLabel.codePointCount(0, pLabel.length()) > 2 ? 0.32f : 0.5f) * bh;
            pivotX = cap.centerX(); pivotY = cap.centerY();
        }
        pOn = true; pClosing = false;
        pT = pOpenT = SystemClock.uptimeMillis();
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
        hl.setEmpty(); hlSnap = true; hlT = SystemClock.uptimeMillis();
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
        if (lOn) more |= drawLens(c, now);
        if (more) postInvalidateOnAnimation();
    }

    private boolean drawPreview(Canvas c, long now) {
        boolean more;
        // open: grows from the key (iOS scale 0.48 → 1, others 0.64 → 1 while gliding from the key centre to its place),
        // fading in from 24 %; close: a plain fade (others also shrink 8 %), keeping the open progress
        float tOpen = pOpenMs <= 0 ? 1f : Math.min(1f, (now - pOpenT) / pOpenMs);
        float e = EASE.getInterpolation(tOpen);
        float close = 0f;
        if (pClosing) {
            close = pCloseMs <= 0 ? 1f : Math.min(1f, (now - pT) / pCloseMs);
            if (close >= 1f) { pOn = false; pClosing = false; return false; }
            more = true;
        } else more = tOpen < 1f;
        float alpha = (0.24f + 0.76f * e) * (1f - close);
        int a = (int) (255 * Math.max(0f, Math.min(1f, alpha)));
        int s = c.save();
        if (theme.ios) {
            float sc = 0.48f + 0.52f * e;
            c.scale(sc, sc, pivotX, pivotY);
            shadow.setColor(theme.dark ? 0x66000000 : 0x38000000);
            shadow.setAlpha((int) (shadow.getAlpha() * Math.max(0f, Math.min(1f, alpha))));
            shadow.setShadowLayer(4 * d, 0, 1 * d, shadow.getColor());
            c.drawPath(balloon, shadow);
            shadow.clearShadowLayer();
            fill.setColor(theme.preview);
            fill.setAlpha(a);
            c.drawPath(balloon, fill);
        } else {
            float cx = pivotX + (box.centerX() - pivotX) * e, cy = pivotY + (box.centerY() - pivotY) * e;
            float sc = (0.64f + 0.36f * e) * (1f - 0.08f * close);
            c.translate(cx - box.centerX(), cy - box.centerY());
            c.scale(sc, sc, box.centerX(), box.centerY());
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
        c.drawText(pLabel, box.centerX(), box.centerY() - (text.ascent() + text.descent()) / 2f, text);
        c.restoreToCount(s);
        return more;
    }

    private boolean drawPopup(Canvas c, long now) {
        float sc, alpha = 1f, dy = 0f;
        boolean more;
        if (!uClosing) {
            float dur = "bounce".equals(uEffect) ? uOpenMs * 1.6f : uOpenMs;
            float t = dur <= 0 ? 1f : Math.min(1f, (now - uT) / dur);
            switch (uEffect) {
                case "slide": // rises out of the pressed key
                    sc = 1f;
                    dy = (1f - EASE.getInterpolation(t)) * 0.45f * popBox.height();
                    alpha = EASE.getInterpolation(Math.min(1f, t * 1.6f));
                    break;
                case "fade":
                    sc = 1f;
                    alpha = EASE.getInterpolation(t);
                    break;
                case "bounce": // drops a little from above and settles with small hops
                    sc = 0.92f + 0.08f * OVER3.getInterpolation(Math.min(1f, t * 1.4f));
                    dy = -(1f - BOUNCE.getInterpolation(t)) * 0.35f * cellH;
                    alpha = EASE.getInterpolation(Math.min(1f, t * 2.5f));
                    break;
                default: // expand (the original look)
                    sc = 0.55f + 0.45f * OVER.getInterpolation(t);
                    alpha = EASE.getInterpolation(Math.min(1f, t * 1.8f));
            }
            more = t < 1f;
        } else {
            float t = uCloseMs <= 0 ? 1f : Math.min(1f, (now - uT) / uCloseMs);
            if (t >= 1f) { uOn = false; uClosing = false; return false; }
            sc = "fade".equals(uEffect) || "slide".equals(uEffect) ? 1f : 1f - 0.06f * t;
            if ("slide".equals(uEffect)) dy = EASE.getInterpolation(t) * 0.25f * popBox.height();
            alpha = 1f - EASE.getInterpolation(t);
            more = true;
        }
        int s = c.save();
        if (dy != 0f) c.translate(0, dy);
        c.scale(sc, sc, uPivotX, uPivotY);
        int a = (int) (255 * Math.max(0f, Math.min(1f, alpha)));
        float r = 14 * d;
        // shadow: the same box 2 dp lower in 25 % black (iOS) / 20 % (others), then the box in the preview colour
        fill.setColor(theme.ios ? 0x40000000 : 0x32000000);
        fill.setAlpha(fill.getAlpha() * a / 255);
        tmp.set(popBox); tmp.offset(0, 2 * d);
        c.drawRoundRect(tmp, r, r, fill);
        fill.setColor(theme.preview);
        fill.setAlpha(a);
        c.drawRoundRect(popBox, r, r, fill);
        // the highlight glides to the chosen cell (exponential, ≈42 ms time constant)
        if (sel >= 0 && sel < count) {
            RectF target = cells[sel];
            long dt = Math.max(1, Math.min(50, now - hlT));
            hlT = now;
            if (hl.isEmpty() || hlSnap) { hl.set(target); hlSnap = false; }
            else {
                float k = 1f - (float) Math.exp(-dt / 42f);
                hl.set(hl.left + (target.left - hl.left) * k, hl.top + (target.top - hl.top) * k,
                        hl.right + (target.right - hl.right) * k, hl.bottom + (target.bottom - hl.bottom) * k);
                if (Math.abs(hl.left - target.left) > 0.5f || Math.abs(hl.top - target.top) > 0.5f) more = true; else hl.set(target);
            }
            fill.setColor(theme.selected);
            fill.setAlpha(a);
            c.drawRoundRect(hl, 9.8f * d, 9.8f * d, fill);
        }
        float hcx = hl.centerX();
        for (int i = 0; i < count; i++) {
            RectF cell = cells[i];
            // closeness to the highlight (same row only): blends the label colour to the accent text and grows it up to 10 %
            float near = sel >= 0 && sel < count && cell.top == cells[sel].top
                    ? 1f - Math.max(0f, Math.min(1f, Math.abs(cell.centerX() - hcx) / Math.max(1f, cell.width()))) : 0f;
            int col = blend(theme.previewText, theme.accentText, near);
            String it = items[i];
            float grow = 1f + 0.10f * near;
            int ic = iconFor(it);
            if (ic >= 0) {
                Icons.draw(c, ic, cell.centerX(), cell.centerY(), Math.min(cell.height() * 0.5f, 24 * d) * grow, (col & 0x00FFFFFF) | (a << 24));
                continue;
            }
            text.setTypeface(uFace);
            text.setTextScaleX(1f);
            String shown = onlyMarks(it) ? "ـ" + it : it; // a lone diacritic is shown on a tatweel
            text.setTextSize((shown.length() > 3 ? 0.30f : 0.45f) * cellH * grow);
            text.setColor(col);
            text.setAlpha(a * (col >>> 24) / 255);
            float tw = text.measureText(shown), maxW = cell.width() * 0.88f;
            if (tw > maxW) text.setTextSize(text.getTextSize() * maxW / tw);
            c.drawText(shown, cell.centerX(), cell.centerY() - (text.ascent() + text.descent()) / 2f, text);
        }
        c.restoreToCount(s);
        return more;
    }

    // ======================================================================= cursor lens
    boolean lensOn() { return lOn && !lClosing; }

    /** Shows (or updates) the cursor lens above the keys: the text around the cursor, enlarged, with the cursor bar in the
     *  middle. before / after = text before and after the cursor, rtl = paragraph direction. */
    void showLens(CharSequence before, CharSequence after, boolean rtl) {
        float W = getWidth();
        if (W <= 0) return;
        boolean fresh = !lOn || lClosing;
        float bh = 62 * d, bw = Math.min(W - 24 * d, Math.max(220 * d, W * 0.62f));
        float top = Math.max(4 * d, oy + 6 * d - bh);
        lBox.set((W - bw) / 2f, top, (W + bw) / 2f, top + bh);
        String b = flat(before), a = flat(after);
        String all = b + a;
        lRtl = rtl;
        lTextSize = 0.44f * bh;
        lPaint.setTextSize(lTextSize);
        lPaint.setTypeface(isArabic(all) ? theme.arFont : theme.enFont);
        try {
            int w = Math.max(1, (int) Math.ceil(Layout.getDesiredWidth(all, lPaint)) + 2);
            lLayout = StaticLayout.Builder.obtain(all, 0, all.length(), lPaint, w)
                    .setTextDirection(rtl ? TextDirectionHeuristics.RTL : TextDirectionHeuristics.LTR)
                    .setIncludePad(false)
                    .build();
            lCursorX = lLayout.getPrimaryHorizontal(b.length());
        } catch (Throwable e) { lLayout = null; }
        if (fresh) {
            lOn = true; lClosing = false;
            lT = SystemClock.uptimeMillis();
            hidePreviewNow();
        }
        postInvalidateOnAnimation();
    }

    void hideLens() {
        if (!lOn || lClosing) return;
        lClosing = true;
        lT = SystemClock.uptimeMillis();
        postInvalidateOnAnimation();
    }

    private static String flat(CharSequence s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) { char ch = s.charAt(i); b.append(ch == '\n' || ch == '\t' || ch == '\r' ? ' ' : ch); }
        return b.toString();
    }

    private boolean drawLens(Canvas c, long now) {
        float t = Math.min(1f, (now - lT) / (lClosing ? 120f : 170f));
        if (lClosing && t >= 1f) { lOn = false; lClosing = false; lLayout = null; return false; }
        float e = EASE.getInterpolation(t);
        float alpha = lClosing ? 1f - e : e;
        float sc = lClosing ? 1f - 0.06f * e : 0.82f + 0.18f * OVER.getInterpolation(t);
        int a = (int) (255 * Math.max(0f, Math.min(1f, alpha)));
        int s = c.save();
        c.scale(sc, sc, lBox.centerX(), lBox.bottom);
        float r = lBox.height() / 2f;
        shadow.setColor(theme.dark ? 0x80000000 : 0x48000000);
        shadow.setAlpha(shadow.getAlpha() * a / 255);
        shadow.setShadowLayer(9 * d, 0, 3 * d, shadow.getColor());
        c.drawRoundRect(lBox, r, r, shadow);
        shadow.clearShadowLayer();
        fill.setColor(theme.preview);
        fill.setAlpha(a);
        c.drawRoundRect(lBox, r, r, fill);
        lClip.reset();
        lClip.addRoundRect(lBox, r, r, Path.Direction.CW);
        c.clipPath(lClip);
        if (lLayout != null && lLayout.getLineCount() > 0) {
            int s2 = c.save();
            float cy = (lLayout.getLineTop(0) + lLayout.getLineBottom(0)) / 2f;
            c.translate(lBox.centerX() - lCursorX, lBox.centerY() - cy);
            lPaint.setColor(theme.previewText);
            lPaint.setAlpha(a * (theme.previewText >>> 24) / 255);
            lLayout.draw(c);
            c.restoreToCount(s2);
        }
        // soft ends: the text fades into the bubble at both sides
        float fw = Math.min(34 * d, lBox.width() / 5f);
        int solid = (theme.preview & 0x00FFFFFF) | (a << 24), clear = theme.preview & 0x00FFFFFF;
        lEdge.setShader(new LinearGradient(lBox.left, 0, lBox.left + fw, 0, solid, clear, Shader.TileMode.CLAMP));
        c.drawRect(lBox.left, lBox.top, lBox.left + fw, lBox.bottom, lEdge);
        lEdge.setShader(new LinearGradient(lBox.right - fw, 0, lBox.right, 0, clear, solid, Shader.TileMode.CLAMP));
        c.drawRect(lBox.right - fw, lBox.top, lBox.right, lBox.bottom, lEdge);
        lEdge.setShader(null);
        // the cursor bar
        float bw = 2.5f * d, bh = 0.6f * lBox.height();
        fill.setColor(theme.accent);
        fill.setAlpha(a);
        tmp.set(lBox.centerX() - bw / 2f, lBox.centerY() - bh / 2f, lBox.centerX() + bw / 2f, lBox.centerY() + bh / 2f);
        c.drawRoundRect(tmp, bw / 2f, bw / 2f, fill);
        c.restoreToCount(s);
        return t < 1f;
    }

    private final RectF hl = new RectF();
    private long hlT;
    private boolean hlSnap;

    static boolean onlyMarks(String s) {
        if (s == null || s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) if (Character.getType(s.charAt(i)) != Character.NON_SPACING_MARK) return false;
        return true;
    }

    private static int blend(int from, int to, float t) {
        if (t <= 0f) return from;
        if (t >= 1f) return to;
        int r = 0;
        for (int sh = 0; sh <= 24; sh += 8) {
            int x = (from >>> sh) & 255, y = (to >>> sh) & 255;
            r |= ((int) (x + (y - x) * t) & 255) << sh;
        }
        return r;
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
