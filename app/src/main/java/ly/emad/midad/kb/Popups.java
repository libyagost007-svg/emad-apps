package ly.emad.midad.kb;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextDirectionHeuristics;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.BounceInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

import java.util.ArrayList;
import java.util.List;

/** One transparent layer over the whole keyboard (and the room above it): the key preview bubble, the long-press list and the
 *  space-bar lens. Draws only; never takes touches. */
public final class Popups extends View {
    private Look look;

    void setLook(Look l) { look = l; invalidate(); }

    // speeds (ms) and effect
    private int previewMs = 70, popupMs = 180;
    private String effect = "expand";

    // ---- preview
    private String pText;
    private final RectF pKey = new RectF();
    private float pSize;
    private int pBg, pFg;
    private boolean pShown, pClosing;
    private long pT;

    // ---- long-press list
    private final List<String> items = new ArrayList<>();
    private final RectF box = new RectF(), uKey = new RectF();
    private float cellW, cellH, uSize, pad;
    private int perRow, rows, sel;
    private boolean uShown;
    private long uT;

    // ---- lens
    private boolean lShown;
    private CharSequence lBefore = "", lAfter = "";
    private boolean lRtl;
    private final RectF lBox = new RectF(), lAnchor = new RectF();
    private long lT;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint lPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmp = new RectF();
    private static final OvershootInterpolator OVER = new OvershootInterpolator(1.6f);
    private static final BounceInterpolator BOUNCE = new BounceInterpolator();
    private static final DecelerateInterpolator DEC = new DecelerateInterpolator(1.6f);

    public Popups(Context c, Look look) {
        super(c);
        this.look = look;
        text.setTextAlign(Paint.Align.CENTER);
        line.setStyle(Paint.Style.STROKE);
        setClickable(false);
        setFocusable(false);
        setWillNotDraw(false);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setForceDarkAllowed(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override public boolean onTouchEvent(MotionEvent e) { return false; }

    /** preview appears/leaves in 70 ms × 100/preview_speed; the long-press list opens in 180 ms × 100/popup_speed with effect. */
    void setMotion(int previewMs, int popupMs, String effect) {
        this.previewMs = Math.max(0, previewMs);
        this.popupMs = Math.max(0, popupMs);
        this.effect = effect == null ? "expand" : effect;
    }

    int previewMs() { return previewMs; }
    int popupMs() { return popupMs; }
    String effect() { return effect; }

    // ================================================================== preview
    void showPreview(String label, RectF key, float size, int bg, int fg) {
        pText = label;
        pKey.set(key);
        pSize = size;
        pBg = bg;
        pFg = fg;
        pShown = true;
        pClosing = false;
        pT = SystemClock.uptimeMillis();
        invalidate();
    }

    void hidePreview() {
        if (!pShown || pClosing) return;
        pClosing = true;
        pT = SystemClock.uptimeMillis();
        if (previewMs <= 0) pShown = false;
        invalidate();
    }

    /** Text of the preview shown now, or null. */
    String previewText() { return pShown && !pClosing ? pText : null; }

    // ================================================================== long-press list
    void showPopup(List<String> choices, RectF key, float cellW, float cellH, float textSize) {
        items.clear();
        items.addAll(choices);
        uKey.set(key);
        this.cellW = cellW;
        this.cellH = cellH;
        uSize = textSize;
        pad = look.dp(5);
        float margin = look.dp(4);
        float W = getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
        int fit = Math.max(1, (int) ((W - 2 * margin - 2 * pad) / cellW));
        perRow = Math.max(1, Math.min(items.size(), fit));
        rows = (items.size() + perRow - 1) / perRow;
        float bw = perRow * cellW + 2 * pad, bh = rows * cellH + 2 * pad;
        float left = key.centerX() - cellW / 2f - pad;
        left = Math.max(margin, Math.min(left, W - margin - bw));
        float bottom = key.top - look.dp(4);
        box.set(left, bottom - bh, left + bw, bottom);
        sel = 0;
        anchorX = Float.NaN;
        tracking = false;
        uShown = true;
        uT = SystemClock.uptimeMillis();
        invalidate();
    }

    /** Finger at (x, y): selects the nearest choice (the row nearest the key is the first row). */
    void track(float x, float y) {
        if (!uShown || items.isEmpty()) return;
        // the first choice (the corner symbol) stays selected until the finger really moves: near the screen edge the list is
        // pushed sideways and the finger may rest over another cell, which a plain long-press must not type
        if (!tracking) {
            if (Float.isNaN(anchorX)) { anchorX = x; anchorY = y; return; }
            if (Math.hypot(x - anchorX, y - anchorY) < cellW * 0.45f) return;
            tracking = true;
        }
        int col = (int) Math.floor((x - box.left - pad) / cellW);
        col = Math.max(0, Math.min(perRow - 1, col));
        int row = (int) Math.floor((box.bottom - pad - y) / cellH);
        row = Math.max(0, Math.min(rows - 1, row));
        int i = row * perRow + col;
        if (i >= items.size()) i = items.size() - 1;
        if (i != sel) { sel = i; invalidate(); }
    }

    private float anchorX = Float.NaN, anchorY;
    private boolean tracking;

    String chosen() { return uShown && sel >= 0 && sel < items.size() ? items.get(sel) : null; }

    void hidePopup() {
        if (!uShown) return;
        uShown = false;
        invalidate();
    }

    /** Choices of the open list in order, or null. */
    List<String> popupChoices() { return uShown ? new ArrayList<>(items) : null; }

    int selected() { return sel; }

    // ================================================================== lens
    void showLens(CharSequence before, CharSequence after, boolean rtl, RectF space, float textSize) {
        if (!lShown) lT = SystemClock.uptimeMillis();
        lShown = true;
        lBefore = before == null ? "" : before;
        lAfter = after == null ? "" : after;
        lRtl = rtl;
        lAnchor.set(space);
        lPaint.setTextSize(textSize);
        // in the bar's place: as wide as the bar, a little inside it
        lBox.set(space.left + look.dp(6), space.top + look.dp(3), space.right - look.dp(6), space.bottom - look.dp(3));
        invalidate();
    }

    void hideLens() {
        if (!lShown) return;
        lShown = false;
        invalidate();
    }

    boolean lensShown() { return lShown; }

    /** The lens box in this view's coordinates (empty when hidden). */
    RectF lensBox() { return lShown ? new RectF(lBox) : new RectF(); }

    // ================================================================== drawing
    @Override protected void onDraw(Canvas c) {
        text.setTypeface(look.font);
        lPaint.setTypeface(look.font);
        long now = SystemClock.uptimeMillis();
        boolean more = false;
        if (pShown) more |= drawPreview(c, now);
        if (uShown) more |= drawPopup(c, now);
        if (lShown) more |= drawLens(c, now);
        if (keepRun != null) {
            keepFx.draw(c, keepRun, now, look, keepBar);
            if (keepRun.over(now)) keepRun = null; else more = true;
        }
        if (more) postInvalidateOnAnimation();
    }

    // ---- 3.1.19 the effects of «تأثيرات الكتابة»
    private KeepFx keepFx;
    private KeepFx.Run keepRun;
    private SugBar keepBar;

    void keepFx(KeepFx.Run r, SugBar bar) {
        if (r != null && keepFx == null) keepFx = new KeepFx();
        keepRun = r;
        keepBar = bar;
        invalidate();
    }

    private void shadowedBox(Canvas c, RectF r, float rad, int color) {
        fill.setColor(0x33000000);
        tmp.set(r.left, r.top + look.dp(1.5f), r.right, r.bottom + look.dp(2.5f));
        c.drawRoundRect(tmp, rad, rad, fill);
        fill.setColor(color);
        c.drawRoundRect(r, rad, rad, fill);
    }

    private boolean drawPreview(Canvas c, long now) {
        float p = previewMs <= 0 ? 1f : Math.min(1f, (now - pT) / (float) previewMs);
        float scale, alpha;
        if (pClosing) {
            if (p >= 1f) { pShown = false; return false; }
            scale = 1f - 0.1f * p;
            alpha = 1f - p;
        } else {
            float e = DEC.getInterpolation(p);
            scale = 0.7f + 0.3f * e;
            alpha = Math.min(1f, 0.2f + p * 1.2f);
        }
        float w = Math.max(pKey.width() * 1.15f, look.dp(44)), h = pKey.height() * 1.25f;
        float cx = pKey.centerX();
        float W = getWidth();
        cx = Math.max(w / 2f + look.dp(2), Math.min(W - w / 2f - look.dp(2), cx));
        float bottom = pKey.top - look.dp(2);
        tmp.set(cx - w / 2f, bottom - h, cx + w / 2f, bottom);
        int s = c.save();
        c.scale(scale, scale, cx, bottom);
        int a = Math.round(255 * alpha);
        int bg;
        if (look.themed()) bg = pBg != 0 ? pBg : look.popup; // theme: its preview colour, or the key's own colour
        else {
            bg = look.dark ? look.popup : 0xFFFFFFFF;
            if (pBg != look.key && pBg != look.cmdKey && pBg != 0) bg = pBg;
        }
        RectF r = new RectF(tmp);
        fill.setAlpha(a);
        shadowedBox(c, r, look.dp(10), (bg & 0x00FFFFFF) | (a << 24));
        text.setColor((pFg & 0x00FFFFFF) | (a << 24));
        text.setTextSize(Math.min(pSize * 1.35f, h * 0.6f));
        Paint.FontMetrics fm = text.getFontMetrics();
        c.drawText(pText == null ? "" : pText, r.centerX(), r.centerY() - (fm.ascent + fm.descent) / 2f, text);
        c.restoreToCount(s);
        return p < 1f;
    }

    private boolean drawPopup(Canvas c, long now) {
        float p = popupMs <= 0 || "none".equals(effect) ? 1f : Math.min(1f, (now - uT) / (float) popupMs);
        int s = c.save();
        float px = Math.max(box.left, Math.min(box.right, uKey.centerX())), py = box.bottom;
        float alpha = 1f;
        switch (effect) {
            case "slide": c.translate(0, cellH * 0.6f * (1 - DEC.getInterpolation(p))); alpha = p; break;
            case "fade": alpha = p; break;
            case "bounce": { float sc = BOUNCE.getInterpolation(p); c.scale(Math.max(0.01f, sc), Math.max(0.01f, sc), px, py); break; }
            case "none": break;
            default: { float sc = 0.3f + 0.7f * OVER.getInterpolation(p); c.scale(sc, sc, px, py); alpha = Math.min(1f, p * 2f); }
        }
        int a = Math.round(255 * Math.max(0f, Math.min(1f, alpha)));
        shadowedBox(c, box, look.dp(12), (look.popup & 0x00FFFFFF) | (a << 24));
        text.setTextSize(uSize);
        Paint.FontMetrics fm = text.getFontMetrics();
        for (int i = 0; i < items.size(); i++) {
            int row = i / perRow, col = i % perRow;
            float l = box.left + pad + col * cellW, b = box.bottom - pad - row * cellH;
            tmp.set(l + look.dp(1), b - cellH + look.dp(1), l + cellW - look.dp(1), b - look.dp(1));
            boolean on = i == sel;
            if (on) {
                fill.setColor((look.popupSel & 0x00FFFFFF) | (a << 24));
                c.drawRoundRect(tmp, look.dp(8), look.dp(8), fill);
            }
            text.setColor(((on ? look.popupSelText : look.popupText) & 0x00FFFFFF) | (a << 24));
            String shown = TextLogic.onCircle(items.get(i));
            float ts = uSize;
            float tw = text.measureText(shown);
            if (tw > tmp.width() - look.dp(4)) { text.setTextSize(ts * (tmp.width() - look.dp(4)) / tw); }
            c.drawText(shown, tmp.centerX(), Ink.baseline(shown, tmp.centerY(), text), text);
            text.setTextSize(uSize);
        }
        c.restoreToCount(s);
        return p < 1f;
    }

    private boolean drawLens(Canvas c, long now) {
        float p = Math.min(1f, (now - lT) / 120f);
        int a = Math.round(255 * p);
        shadowedBox(c, lBox, lBox.height() / 2f, (look.lens & 0x00FFFFFF) | (a << 24));
        line.setColor((look.accent & 0x00FFFFFF) | (a << 24));
        line.setStrokeWidth(look.dp(1.5f));
        c.drawRoundRect(lBox, lBox.height() / 2f, lBox.height() / 2f, line);
        String all = lBefore.toString() + lAfter;
        int cur = lBefore.length();
        lPaint.setColor((look.lensText & 0x00FFFFFF) | (a << 24));
        float cursorX;
        StaticLayout lay = null;
        try {
            lay = StaticLayout.Builder.obtain(all, 0, all.length(), lPaint, 100000)
                    .setTextDirection(lRtl ? TextDirectionHeuristics.RTL : TextDirectionHeuristics.LTR)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(1).setIncludePad(false).build();
            cursorX = lay.getPrimaryHorizontal(cur);
        } catch (Throwable t) { cursorX = 0; }
        int s = c.save();
        c.clipRect(lBox.left + lBox.height() / 3f, lBox.top, lBox.right - lBox.height() / 3f, lBox.bottom);
        float tx = lBox.centerX() - cursorX;
        float lh = lay == null ? lPaint.getTextSize() : lay.getHeight();
        float ty = lBox.centerY() - lh / 2f;
        if (lay != null) {
            c.save();
            c.translate(tx, ty);
            lay.draw(c);
            c.restore();
        }
        line.setStrokeWidth(look.dp(2.5f));
        c.drawLine(lBox.centerX(), ty - look.dp(2), lBox.centerX(), ty + lh + look.dp(2), line);
        c.restoreToCount(s);
        return p < 1f;
    }
}
