package ly.emad.midad.kb;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.PathInterpolator;

import ly.emad.midad.theme.KTheme;

/** The key surface: geometry (spec §1), drawing through KTheme, touch handling (§4). Owner: kb. No allocation in onDraw. */
public final class KeyView extends View implements Transition.Content {

    public interface Listener {
        void onPress(Key k);
        void onText(Key k, String text);
        void onFunction(Key k);
        /** Long press on a key without its own popup handling. Return true when handled. */
        boolean onLong(Key k);
        /** Dynamic popup items (e.g. Enter emoji), or null. */
        String[] popupFor(Key k);
        void onPopupShown();
        void onDelete(int repeat);
        void onDeleteSwipe(int words, boolean end, boolean commit);
        void onSpaceSwipe(int dir);
        void onCursor(int dx, int dy);
        void onCursorMode(boolean on);
        void onGlideStart();
        void onGlide(float[] xs, float[] ys, int n);
        void onTwoFinger(int dir);
        void onMomentaryEnd(Key k);
        void onOneHand(int action);
        void onLayoutReady();
        void onSecretLang();
        /** Fast drag in cursor mode: n whole words, visually to the right (n > 0) or left (n < 0). */
        default void onCursorWord(int n) { }
        /** Two fingers held still on the space bar: the text selection menu. */
        default void onTextMenu() { }
        /** Smart touch: relative likelihood of a letter key (1 = neutral). */
        float touchBias(Key k);
    }

    // ---------------------------------------------------------------- config
    public Listener listener;
    private KTheme theme = new KTheme();
    private KLayout layout;
    private final float d;
    public float heightScale = 1f, rowGapPct = 1f, topPct = 0.5f, bottomPct = 0.5f, gapXPct = 1f, textScale = 1f;
    public int sidePadDp = 0, oneHanded = 0, longPressMs = 300, spaceSwipe = 1, shift = 0;
    public boolean split, gesture = true, trail = true, deleteSwipe = true, keyPopup = true, showHints = true, iosLayout, labelFade = true,
            smartTouch, bigLetters, keyBorders = true, landscapeShort, secretKey, previewMode, swipe1;
    public int keyRoundPct = 50;
    public String spaceLabel = "", enterLabel = null;
    public int enterIcon = Icons.RETURN;
    public boolean enterAccent;
    public Overlay overlay;

    // ---------------------------------------------------------------- geometry
    private float unit, contentH, rowH, gapPx, defGapPx;
    private float areaX, areaW;
    private final RectF colRect = new RectF();
    private float animH = -1, yOff;
    private ValueAnimator hAnim;
    private static final PathInterpolator H_EASE = new PathInterpolator(0.2f, 0f, 0f, 1f);
    private static final PathInterpolator PRESS = new PathInterpolator(0.23f, 1f, 0.32f, 1f);

    // ---------------------------------------------------------------- drawing
    private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG), hp = new Paint(Paint.ANTI_ALIAS_FLAG), fp = new Paint(Paint.ANTI_ALIAS_FLAG),
            trailP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect bounds = new Rect();
    private final RectF r2 = new RectF();
    private float labelAlpha = 1f, labelFrom = 1f, labelTo = 1f;
    private long labelT;
    private long spaceLabelShownAt;

    // ---------------------------------------------------------------- transitions
    private final Transition transition = new Transition();
    private Bitmap snap;
    private String tType;
    private long tStart;
    private int tMs, tDir;
    /** Duration factor for the next layout transition only (language switch speed, pref layout_transition_speed). */
    public float nextTransitionScale = 1f;

    // ---------------------------------------------------------------- touch
    private static final int MAXP = 10;
    private final Ptr[] ptrs = new Ptr[MAXP];
    private final Handler h = new Handler(Looper.getMainLooper());
    private Ptr lpPtr;
    private final Runnable longPress = this::fireLongPress;
    private final Runnable delRepeat = this::fireDelRepeat;
    private final Runnable twoHold = this::fireTwoHold;
    private boolean twoHoldPending;
    private int delCount;
    private boolean momentary;

    // glide
    private float[] gx = new float[2048], gy = new float[2048];
    private int gn;
    private final float[] tx = new float[120], ty = new float[120];
    private final long[] tt = new long[120];
    private int tHead, tCount;
    private long trailEnd;
    private boolean gliding;

    private static final class Ptr {
        int id = -1;
        Key key;
        float downX, downY, x, y, lastCurX, lastCurY, velX, lastMoveX;
        long downT, lastMoveT;
        boolean longFired, consumed, glide, spaceMoved, cursor, cursor2d, delSwipe, popup, moved, onColumn, secret;
        int delWords;
    }

    public KeyView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        for (int i = 0; i < MAXP; i++) ptrs[i] = new Ptr();
        tp.setTextAlign(Paint.Align.CENTER);
        hp.setTextAlign(Paint.Align.CENTER);
        trailP.setStyle(Paint.Style.STROKE);
        trailP.setStrokeCap(Paint.Cap.ROUND);
        setHapticFeedbackEnabled(false);
        setSoundEffectsEnabled(false);
    }

    public KLayout layout() { return layout; }
    public float unit() { return unit; }
    public float yOffset() { return yOff; }
    public float rowHeight() { return rowH; }

    public void setTheme(KTheme t) {
        theme = t;
        if (overlay != null) overlay.setTheme(t);
        relayout();
    }

    /** Replaces the layout. transition: null = none, otherwise a transition id; dir = swipe direction. */
    public void setLayout(KLayout l, String transitionType, int dir) {
        if (transitionType != null && layout != null && getWidth() > 0 && contentH > 0 && !previewMode) snapshot(transitionType, dir);
        nextTransitionScale = 1f;
        float oldH = contentH;
        layout = l;
        if (!momentary) cancelTouches();
        relayout();
        if (oldH > 0 && Math.abs(oldH - contentH) > 0.5f && transitionType != null) animateHeight(oldH, contentH);
        else { animH = -1; requestLayout(); }
        spaceLabelShownAt = SystemClock.uptimeMillis();
        invalidate();
    }

    private void snapshot(String type, int dir) {
        int w = getWidth(), hh = (int) Math.ceil(contentH);
        if (w <= 0 || hh <= 0) return;
        try {
            if (snap == null || snap.getWidth() != w || snap.getHeight() != hh) {
                if (snap != null) snap.recycle();
                snap = Bitmap.createBitmap(w, hh, Bitmap.Config.ARGB_8888);
            } else snap.eraseColor(0);
            Canvas c = new Canvas(snap);
            drawContent(c);
            tType = type;
            tMs = Math.round(Transition.duration(type) * nextTransitionScale);
            tDir = dir == 0 ? 1 : dir;
            tStart = SystemClock.uptimeMillis();
        } catch (Throwable e) { tType = null; }
    }

    private void animateHeight(float from, float to) {
        if (hAnim != null) hAnim.cancel();
        hAnim = ValueAnimator.ofFloat(from, to);
        hAnim.setDuration(260);
        hAnim.setInterpolator(H_EASE);
        hAnim.addUpdateListener(a -> { animH = (float) a.getAnimatedValue(); requestLayout(); invalidate(); });
        hAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) { animH = -1; requestLayout(); invalidate(); if (listener != null) listener.onLayoutReady(); }
        });
        animH = from;
        hAnim.start();
    }

    /** Shift state change: only labels change (no new layout, active touches survive). */
    public void setShift(int s) {
        shift = s;
        if (layout == null) return;
        for (KLayout.Row r : layout.rows) for (Key k : r.keys) prepareLabel(k);
        invalidate();
    }

    /** Recomputes all geometry from the current width. */
    public void relayout() {
        if (layout == null) return;
        computeHeight();
        int w = getWidth();
        if (w > 0) layoutKeys(w);
        invalidate();
    }

    private void computeHeight() {
        float R = 54 * d * heightScale;
        float sum = layout.weightSum();
        if (landscapeShort) {
            float sh = getResources().getDisplayMetrics().heightPixels;
            R = Math.min(40 * d, 0.4f * sh / Math.max(1f, sum));
        }
        rowH = R;
        float minRow = Float.MAX_VALUE;
        for (KLayout.Row r : layout.rows) minRow = Math.min(minRow, R * r.weight);
        float dg = theme.rowGapDp() * d;
        dg = Math.min(dg, 0.4f * minRow);
        if (landscapeShort) dg *= Math.max(0.3f, Math.min(1f, (R / (54 * d)) * (R / (54 * d))));
        defGapPx = dg;
        gapPx = dg * rowGapPct;
        float top = (4 * d + dg) * topPct - gapPx;
        float bottom = (6 * d + dg) * bottomPct - gapPx;
        float h = top;
        for (KLayout.Row r : layout.rows) h += R * r.weight + 2 * (gapPx - dg);
        h += bottom;
        contentH = (float) Math.ceil(h);
        topOffset = top;
    }

    private float topOffset;

    private void layoutKeys(int width) {
        float W = width;
        float colW = oneHanded != 0 ? W * 0.15f : 0f;
        float x0 = oneHanded == 2 ? colW : 0f;
        float avail = W - colW;
        if (oneHanded == 1) colRect.set(avail, 0, W, contentH);
        else if (oneHanded == 2) colRect.set(0, 0, colW, contentH);
        else colRect.setEmpty();
        float side = Math.min(sidePadDp * d, avail * 0.15f);
        areaX = x0 + side;
        areaW = avail - 2 * side;
        float splitGap = split ? areaW * 0.22f : 0f;
        float effW = areaW - splitGap;
        float units = layout.units();
        unit = effW / Math.max(1f, units);
        float inset = (bigLetters ? (theme.ios ? 1.35f : 1.2f) : theme.keyInsetDp()) * d * gapXPct;
        float y = topOffset;
        float mid = areaX + effW / 2f;
        for (KLayout.Row r : layout.rows) {
            float pitch = rowH * r.weight + 2 * (gapPx - defGapPx);
            float ru = r.units();
            float x = areaX + (effW - unit * ru) / 2f;
            for (Key k : r.keys) {
                float kw = unit * k.w;
                float l = x, rr = x + kw;
                if (split) {
                    boolean straddles = l < mid - 0.5f && rr > mid + 0.5f;
                    if (straddles && k.type == Key.SPACE) rr += splitGap;      // the space bar absorbs the gap
                    else if ((l + rr) / 2f >= mid) { l += splitGap; rr += splitGap; }
                }
                k.slot.set(l, y, rr, y + pitch);
                k.vis.set(l + inset, y + gapPx, rr - inset, y + pitch - gapPx);
                if (k.hFrac < 1f) k.vis.inset(0, k.vis.height() * (1f - k.hFrac) / 2f); // kb hook: per-key height from the design
                x += kw;
                prepareLabel(k);
            }
            y += pitch;
        }
        if (listener != null && animH < 0) post(() -> { if (listener != null) listener.onLayoutReady(); });
    }

    // ---------------------------------------------------------------- labels
    private float Q(Key k) {
        float hh = k.vis.height();
        float full = 54 * d * heightScale - 2 * 4.2f * d;
        float q = hh >= full ? hh : Math.min(hh * 1.25f, full);
        return q * textScale;
    }

    static boolean arabicText(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) { char ch = s.charAt(i); if (ch >= 0x0600 && ch <= 0x06FF || ch >= 0x0750 && ch <= 0x077F || ch >= 0xFB50 && ch <= 0xFEFF) return true; }
        return false;
    }

    private void prepareLabel(Key k) {
        k.icon = -1;
        k.drawLabel = k.label;
        k.bold = false;
        k.scaleX = 1f;
        float q = Q(k);
        boolean ios = theme.ios;
        float kh = k.vis.height();
        float iconBase = Math.min(0.5f * kh, 26 * d);
        switch (k.type) {
            case Key.SHIFT: k.icon = shift == 2 ? Icons.CAPS : shift == 1 ? Icons.SHIFT_ON : Icons.SHIFT; k.iconSize = iconBase; return;
            case Key.DEL: k.icon = Icons.DEL; k.iconSize = iconBase * 0.95f; return;
            case Key.GLOBE: k.icon = Icons.GLOBE; k.iconSize = iconBase * 0.85f; return;
            case Key.EMOJI: k.icon = Icons.EMOJI; k.iconSize = iconBase * 0.9f; return;
            case Key.ENTER:
                if (enterLabel != null) {
                    k.drawLabel = enterLabel; k.bold = false; // the original draws the Enter word in the regular weight
                    float s = 0.34f * q;
                    tp.setTypeface(arabicText(enterLabel) ? theme.arFont : theme.enFont); tp.setTextScaleX(1f); tp.setTextSize(s);
                    float maxW = k.vis.width() * 0.86f;
                    int g = 0;
                    while (tp.measureText(enterLabel) > maxW && s > 6 * d && g++ < 40) { s *= 0.92f; tp.setTextSize(s); }
                    k.textSize = s;
                    k.baseY = baseline(k, enterLabel, arabicText(enterLabel), false);
                } else { k.icon = enterIcon; k.iconSize = iconBase; }
                return;
            case Key.SPACE: {
                k.drawLabel = spaceLabel;
                k.textSize = 0.30f * q;
                k.bold = false; // language name on the space bar: regular weight, hint colour
                tp.setTypeface(arabicText(spaceLabel) ? theme.arFont : theme.enFont); tp.setTextScaleX(1f); tp.setTextSize(k.textSize);
                fit(k, spaceLabel, k.vis.width() * 0.9f, false);
                k.baseY = baseline(k, spaceLabel, arabicText(spaceLabel), false);
                return;
            }
            default:
        }
        String s = k.label == null ? "" : k.label;
        if (shift > 0 && layout.latin && layout.page == Key.P_LETTERS && k.type == Key.CHAR) s = s.toUpperCase(java.util.Locale.ROOT);
        k.drawLabel = s;
        int cps = s.codePointCount(0, s.length());
        boolean ar = arabicText(s);
        boolean isChar = k.type == Key.CHAR && cps <= 2 && !(s.length() > 0 && s.charAt(0) == 'ـ' && cps > 2);
        if (k.type == Key.CHAR && Key.RIYAL.equals(s)) { k.icon = Icons.RIYAL; k.iconSize = iconBase; return; }
        float size;
        if (k.type == Key.CHAR && cps <= 2) size = (ar ? (ios ? 0.50f : 0.46f) : (ios ? 0.52f : 0.42f)) * q;
        else if (cps <= 3) size = (ios ? 0.36f : 0.30f) * q;
        else size = (ios ? 0.30f : 0.26f) * q;
        if (bigLetters && k.type == Key.CHAR && cps <= 2) size *= 1.15f;
        if (k.tPct != 100) size *= k.tPct / 100f; // kb hook: per-key text size from the design
        k.bold = k.type != Key.CHAR;
        Typeface tf = k.bold ? theme.boldFont : ar ? theme.arFont : theme.enFont;
        tp.setTypeface(tf);
        tp.setTextSize(size);
        k.textSize = size;
        fit(k, s, k.vis.width() * (bigLetters ? 0.98f : 0.92f), isChar);
        k.baseY = baseline(k, s, ar, true);
        k.hintSize = 0.22f * q;
    }

    private void fit(Key k, String s, float maxW, boolean allowCondense) {
        float w = tp.measureText(s);
        if (w <= maxW) return;
        if (allowCondense) {
            float sx = Math.max(0.78f, maxW / w);
            k.scaleX = sx;
            tp.setTextScaleX(sx);
            w = tp.measureText(s);
        }
        int g = 0;
        while (w > maxW && k.textSize > 6 * d && g++ < 40) { k.textSize *= 0.94f; tp.setTextSize(k.textSize); w = tp.measureText(s); }
        tp.setTextScaleX(1f);
    }

    private float baseline(Key k, String s, boolean arabic, boolean optical) {
        tp.setTextSize(k.textSize);
        float cy = k.vis.centerY();
        if (arabic && optical) cy -= 0.04f * k.vis.height();
        float base = cy - (tp.ascent() + tp.descent()) / 2f;
        if (arabic && optical && s.length() > 0) {
            // 75 % of the way from the metric baseline (centre raised 4 %) to the baseline that puts the glyph's
            // ink centre exactly on the key's centre
            tp.getTextBounds(s, 0, s.length(), bounds);
            float exact = k.vis.centerY() - (bounds.top + bounds.bottom) / 2f;
            base += (exact - base) * 0.75f;
        }
        return base;
    }

    // ---------------------------------------------------------------- measure / size
    @Override protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        if (layout != null && contentH <= 0) computeHeight();
        float hh = animH >= 0 ? animH : contentH;
        setMeasuredDimension(w, (int) Math.ceil(Math.max(hh, 1)));
    }

    public int contentHeight() { return (int) Math.ceil(contentH); }

    @Override protected void onSizeChanged(int w, int hh, int ow, int oh) { if (layout != null && w != ow) layoutKeys(w); }

    // ---------------------------------------------------------------- draw
    @Override protected void onDraw(Canvas c) {
        if (layout == null) return;
        long now = SystemClock.uptimeMillis();
        boolean more = false;
        float curH = animH >= 0 ? animH : contentH;
        yOff = curH - contentH;
        int s = c.save();
        c.translate(0, yOff);
        if (tType != null && snap != null) {
            float p = Math.min(1f, (now - tStart) / (float) Math.max(1, tMs));
            transition.draw(c, tType, H_EASE.getInterpolation(p), snap, getWidth(), (int) contentH, tDir, this);
            if (p >= 1f) tType = null; else more = true;
            more |= animatePress(now);
        } else {
            more |= animatePress(now);
            drawContent(c);
        }
        more |= drawTrail(c, now);
        c.restoreToCount(s);
        if (labelAlpha != labelTo) more = true;
        if (iosLayout && spaceLabel != null && now - spaceLabelShownAt < 1700) more = true;
        if (more || theme.animated()) postInvalidateOnAnimation();
    }

    private boolean animatePress(long now) {
        boolean more = false;
        for (KLayout.Row r : layout.rows) for (Key k : r.keys) {
            if (k.pressT == 0) continue;
            float t;
            if (k.down) {
                t = Math.min(1f, (now - k.pressT) / 45f);
                k.press = k.pressFrom + (1f - k.pressFrom) * PRESS.getInterpolation(t);
            } else {
                t = Math.min(1f, (now - k.pressT) / 170f);
                k.press = k.pressFrom * (1f - PRESS.getInterpolation(t));
                if (t >= 1f) { k.press = 0; k.pressT = 0; }
            }
            if (t < 1f) more = true;
        }
        if (labelAlpha != labelTo) {
            float t = Math.min(1f, (now - labelT) / 150f);
            labelAlpha = labelFrom + (labelTo - labelFrom) * t;
            if (t >= 1f) labelAlpha = labelTo;
        }
        return more;
    }

    @Override public void drawContent(Canvas c) {
        boolean ios = theme.ios;
        Context ctx = getContext();
        long now = SystemClock.uptimeMillis();
        for (KLayout.Row r : layout.rows) for (Key k : r.keys) {
            if (k.type == Key.SPACER) continue;
            int role = roleOf(k);
            RectF v = k.vis;
            float sc = k.press > 0 ? theme.pressScale(k.press) : 1f;
            boolean scaled = sc != 1f;
            int sv = 0;
            if (scaled) { sv = c.save(); c.scale(sc, sc, v.centerX(), v.centerY()); }
            if (keyBorders || !ios) {
                theme.drawKey(ctx, c, v, role, k.press, k.row, k.col);
                if (k.color != 0) {
                    float rad = Math.min(v.width(), v.height()) * keyRoundPct / 100f;
                    fp.setColor(k.color);
                    if (k.press > 0) fp.setColor(mix(k.color, 0xFF000000, 0.18f * k.press));
                    c.drawRoundRect(v, rad, rad, fp);
                }
            }
            int col = theme.labelColor(role, k.row, k.col);
            if (k.color != 0) col = lum(k.color) > 0.55f ? 0xFF000000 : 0xFFFFFFFF;
            if (k.fg != 0) col = k.fg;
            int a = (int) (255 * labelAlpha);
            if (k.type == Key.SPACE && iosLayout) {
                long dt = now - spaceLabelShownAt;
                if (dt > 1100) a = (int) (a * Math.max(0f, 1f - (dt - 1100) / 500f));
            }
            if (k.type == Key.SPACE) col = theme.hint;
            col = (col & 0x00FFFFFF) | ((((col >>> 24) * a) / 255) << 24);
            if (k.icon >= 0) {
                Icons.draw(c, k.icon, v.centerX(), v.centerY(), k.iconSize, col, Icons.STROKE_UNITS);
            } else if (k.drawLabel != null && k.drawLabel.length() > 0 && a > 0) {
                tp.setColor(col);
                theme.styleLabel(tp, role);
                tp.setTextSize(k.textSize);
                tp.setTextScaleX(k.scaleX);
                tp.setTypeface(k.bold ? theme.boldFont : arabicText(k.drawLabel) ? theme.arFont : theme.enFont);
                c.drawText(k.drawLabel, v.centerX(), k.baseY, tp);
            }
            float hx = v.right - 0.2f * v.width(), hy = v.top + 0.2f * v.height();
            if (k.hintSmiley && k.hint == null && a > 0) {
                // a key whose long-press opens the emoji panel always shows a small face in its corner (any page, hints on or off)
                Icons.draw(c, Icons.EMOJI, hx, hy + 0.02f * v.height(), k.hintSize / 0.22f * 0.26f, (theme.hint & 0x00FFFFFF) | (a << 24), Icons.STROKE_UNITS);
            } else if (layout.page == Key.P_LETTERS && showHints && !iosLayout && a > 0) {
                if (k.hint != null) {
                    hp.setTextSize(k.hintSize);
                    hp.setTypeface(arabicText(k.hint) ? theme.arFont : theme.enFont);
                    hp.setColor((theme.hint & 0x00FFFFFF) | (a << 24));
                    c.drawText(k.hint, hx, hy - (hp.ascent() + hp.descent()) / 2f, hp);
                }
            }
            if (scaled) c.restoreToCount(sv);
        }
        tp.clearShadowLayer();
        theme.drawOverlay(c, now);
        if (!colRect.isEmpty()) {
            float cw = colRect.width();
            float is = Math.min(0.45f * cw, 28 * d);
            int col = theme.textFn;
            Icons.draw(c, oneHanded == 1 ? Icons.CHEV_L : Icons.CHEV_R, colRect.centerX(), colRect.top + colRect.height() * 0.3f, is, col);
            Icons.draw(c, Icons.FULL, colRect.centerX(), colRect.top + colRect.height() * 0.7f, is * 0.85f, col);
        }
    }

    private int roleOf(Key k) {
        switch (k.type) {
            case Key.CHAR: {
                if (k.label != null && !k.label.isEmpty() && Character.isDigit(k.label.codePointAt(0))
                        && k.row >= 0 && k.row < layout.rows.size() && layout.rows.get(k.row).numberRow) return KTheme.ROLE_DIGIT;
                return KTheme.ROLE_LETTER;
            }
            case Key.SPACE: return KTheme.ROLE_SPACE;
            case Key.ENTER: return enterAccent ? KTheme.ROLE_ACCENT : KTheme.ROLE_FN;
            case Key.SHIFT: return KTheme.ROLE_SHIFT;
            case Key.DEL: return KTheme.ROLE_DELETE;
            case Key.MODE: case Key.DIGITS: return KTheme.ROLE_MODE;
            case Key.EMOJI: return KTheme.ROLE_EMOJI;
            case Key.GLOBE: case Key.LANG: return KTheme.ROLE_LANG;
            default: return KTheme.ROLE_FN;
        }
    }

    static int mix(int a, int b, float t) {
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return 0xFF000000 | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
    }

    static float lum(int c) { return (0.299f * ((c >> 16) & 255) + 0.587f * ((c >> 8) & 255) + 0.114f * (c & 255)) / 255f; }

    private boolean drawTrail(Canvas c, long now) {
        if (!trail || tCount < 2) return false;
        float fade = 1f;
        if (!gliding) {
            fade = 1f - (now - trailEnd) / 220f;
            if (fade <= 0) { tCount = 0; return false; }
        }
        int n = tCount;
        for (int i = 1; i < n; i++) {
            int i0 = (tHead - n + i - 1 + 120) % 120, i1 = (tHead - n + i + 120) % 120;
            float f = i / (float) (n - 1);
            trailP.setStrokeWidth((1.5f + 4.5f * f) * d);
            trailP.setColor(theme.accent);
            trailP.setAlpha((int) (255 * (0.35f + 0.65f * f) * fade));
            c.drawLine(tx[i0], ty[i0], tx[i1], ty[i1], trailP);
        }
        return true;
    }

    // ---------------------------------------------------------------- key lookup
    /** Key at x,y (content coordinates); gaps resolve to the nearest key; smart touch may pick a likelier neighbour. */
    public Key keyAt(float x, float y) {
        if (layout == null) return null;
        Key best = null;
        float bd = Float.MAX_VALUE;
        for (KLayout.Row r : layout.rows) for (Key k : r.keys) {
            if (k.type == Key.SPACER) continue;
            RectF s = k.slot;
            float dx = x < s.left ? s.left - x : x > s.right ? x - s.right : 0;
            float dy = y < s.top ? s.top - y : y > s.bottom ? y - s.bottom : 0;
            float dd = dx * dx + dy * dy;
            if (dd < bd) { bd = dd; best = k; if (dd == 0 && !smartTouch) return k; }
        }
        if (smartTouch && best != null && best.type == Key.CHAR && listener != null) {
            Key pick = best;
            float ps = -1;
            for (KLayout.Row r : layout.rows) for (Key k : r.keys) {
                if (k.type != Key.CHAR) continue;
                float hw = k.slot.width() / 2f, hh = k.slot.height() / 2f;
                float dx = x - k.slot.centerX(), dy = y - k.slot.centerY();
                if (Math.abs(dx) > 1.6f * hw || Math.abs(dy) > 1.5f * hh) continue;
                float g = (float) Math.exp(-2.2 * ((dx * dx) / (hw * hw) + (dy * dy) / (hh * hh)));
                float sc = g * listener.touchBias(k);
                if (sc > ps) { ps = sc; pick = k; }
            }
            return pick;
        }
        return best;
    }

    // ---------------------------------------------------------------- touch
    private Ptr ptr(int id) { for (Ptr p : ptrs) if (p.id == id) return p; return null; }
    private Ptr newPtr(int id) { for (Ptr p : ptrs) if (p.id == -1) { reset(p); p.id = id; return p; } return null; }
    private void reset(Ptr p) {
        p.id = -1; p.key = null; p.longFired = p.consumed = p.glide = p.spaceMoved = p.cursor = p.cursor2d = p.delSwipe = p.popup = p.moved = p.onColumn = p.secret = false;
        p.delWords = 0; p.velX = 0; p.lastMoveT = 0;
    }
    private int active() { int n = 0; for (Ptr p : ptrs) if (p.id != -1) n++; return n; }

    public void cancelTouches() {
        cancelTwoHold();
        h.removeCallbacks(longPress);
        h.removeCallbacks(delRepeat);
        for (Ptr p : ptrs) {
            if (p.id == -1) continue;
            if (p.key != null) release(p.key);
            if (p.cursor && listener != null) listener.onCursorMode(false);
            if (p.delSwipe && listener != null) listener.onDeleteSwipe(0, true, false);
            reset(p);
        }
        if (overlay != null) { overlay.hidePreviewNow(); overlay.hidePopup(); }
        gliding = false;
        momentary = false;
        setLabelAlpha(1f);
    }

    private void press(Key k) { k.pressFrom = k.press; k.down = true; k.pressT = SystemClock.uptimeMillis(); postInvalidateOnAnimation(); }
    private void release(Key k) { if (!k.down) return; k.pressFrom = k.press; k.down = false; k.pressT = SystemClock.uptimeMillis(); postInvalidateOnAnimation(); }

    private void setLabelAlpha(float to) {
        if (!labelFade) to = 1f;
        if (labelTo == to) return;
        labelFrom = labelAlpha; labelTo = to; labelT = SystemClock.uptimeMillis();
        postInvalidateOnAnimation();
    }

    private void syncOverlay() {
        if (overlay == null) return;
        int[] a = LOC_A, b = LOC_B;
        getLocationInWindow(a);
        overlay.getLocationInWindow(b);
        overlay.setOrigin(a[0] - b[0], a[1] - b[1] + yOff);
    }
    private static final int[] LOC_A = new int[2], LOC_B = new int[2];

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (layout == null || listener == null) return true;
        int act = e.getActionMasked();
        switch (act) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                int i = e.getActionIndex();
                down(e.getPointerId(i), e.getX(i), e.getY(i) - yOff);
                break;
            }
            case MotionEvent.ACTION_MOVE:
                for (int i = 0; i < e.getPointerCount(); i++) move(e.getPointerId(i), e.getX(i), e.getY(i) - yOff);
                twoFinger(e);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP: {
                int i = e.getActionIndex();
                up(e.getPointerId(i), e.getX(i), e.getY(i) - yOff);
                break;
            }
            case MotionEvent.ACTION_CANCEL:
                cancelTouches();
                break;
            default:
        }
        return true;
    }

    private float tfStartX, tfStartY;
    private boolean tfActive, tfDone;

    private void twoFinger(MotionEvent e) {
        if (e.getPointerCount() != 2) { tfActive = false; tfDone = false; return; }
        float cx = (e.getX(0) + e.getX(1)) / 2f, cy = (e.getY(0) + e.getY(1)) / 2f;
        if (!tfActive) { tfActive = true; tfDone = false; tfStartX = cx; tfStartY = cy; return; }
        if (tfDone) return;
        float dx = cx - tfStartX, dy = cy - tfStartY, th = unit * 1.6f;
        int dir = -1;
        if (Math.abs(dy) > th && Math.abs(dy) > Math.abs(dx) * 1.5f) dir = dy < 0 ? 0 : 1;
        else if (Math.abs(dx) > th * 1.4f && Math.abs(dx) > Math.abs(dy) * 1.5f) dir = dx > 0 ? 2 : 3;
        if (dir >= 0) {
            tfDone = true;
            cancelTwoHold();
            for (Ptr p : ptrs) if (p.id != -1) { p.consumed = true; if (p.key != null) release(p.key); }
            h.removeCallbacks(longPress);
            h.removeCallbacks(delRepeat);
            if (overlay != null) overlay.hidePreviewNow();
            listener.onTwoFinger(dir);
        }
    }

    private void down(int id, float x, float y) {
        Ptr p = newPtr(id);
        if (p == null) return;
        p.downX = p.x = p.lastCurX = x; p.downY = p.y = p.lastCurY = y; p.downT = SystemClock.uptimeMillis();
        if (secretKey && x < 7 && y + yOff < 7) { p.secret = true; return; }
        if (!colRect.isEmpty() && colRect.contains(x, y)) { p.onColumn = true; return; }
        if (keyAt(x, y) == null) return;
        // rollover: a new finger commits the previous character key at once
        for (Ptr o : ptrs) {
            if (o == p || o.id == -1 || o.consumed || o.key == null) continue;
            if (o.key.type == Key.CHAR && !o.longFired && !o.glide && !o.popup) {
                o.consumed = true;
                release(o.key);
                listener.onText(o.key, o.key.out);
            }
        }
        if (p.id != id) return; // the layout changed under us
        Key k = keyAt(x, y);
        if (k == null) return;
        if (gliding) { p.consumed = true; return; }
        p.key = k;
        press(k);
        listener.onPress(k);
        syncOverlay();
        if (k.type == Key.CHAR && keyPopup && overlay != null) overlay.showPreview(k, previewFace(k), arabicText(k.drawLabel));
        h.removeCallbacks(longPress);
        h.removeCallbacks(delRepeat);
        lpPtr = p;
        if (k.type == Key.DEL) { delCount = 0; h.postDelayed(delRepeat, 380); }
        else h.postDelayed(longPress, k.type == Key.SPACE ? 450 : longPressMs);
        // two fingers resting on the space bar: the text selection menu after the space long-press time
        h.removeCallbacks(twoHold);
        twoHoldPending = false;
        if (k.type == Key.SPACE && active() == 2) {
            boolean both = true;
            for (Ptr o : ptrs) if (o.id != -1 && (o.key == null || o.key.type != Key.SPACE || o.consumed || o.cursor || o.longFired)) both = false;
            if (both) {
                h.removeCallbacks(longPress);
                twoHoldPending = true;
                h.postDelayed(twoHold, 450);
            }
        }
    }

    private void cancelTwoHold() {
        if (!twoHoldPending) return;
        twoHoldPending = false;
        h.removeCallbacks(twoHold);
    }

    private void fireTwoHold() {
        if (!twoHoldPending) return;
        twoHoldPending = false;
        if (active() != 2 || tfDone) return;
        tfActive = true; tfDone = true; // no two-finger swipe after this
        for (Ptr o : ptrs) if (o.id != -1) { o.consumed = true; if (o.key != null) release(o.key); }
        h.removeCallbacks(longPress);
        if (overlay != null) overlay.hidePreviewNow();
        listener.onTextMenu();
    }

    private Typeface previewFace(Key k) { return arabicText(k.drawLabel) ? theme.arFont : theme.enFont; }

    private void move(int id, float x, float y) {
        Ptr p = ptr(id);
        if (p == null || p.consumed || p.secret || p.onColumn) return;
        p.x = x; p.y = y;
        if (twoHoldPending && (float) Math.hypot(x - p.downX, y - p.downY) > 0.4f * unit) cancelTwoHold();
        Key k = p.key;
        if (p.popup) { if (overlay != null) overlay.popupMove(x, y); return; }
        if (momentary && p.longFired && k != null && k.type == Key.MODE) {
            Key under = keyAt(x, y);
            if (under != null && under != p.key) { /* highlight while sliding over symbols */
                for (KLayout.Row r : layout.rows) for (Key kk : r.keys) if (kk.down && kk != under) release(kk);
                if (!under.down) press(under);
            }
            return;
        }
        if (k == null) return;
        float dx = x - p.downX, dy = y - p.downY;
        if (k.type == Key.SPACE) {
            if (p.cursor) { cursorMove(p, x, y); return; }
            if (spaceSwipe == 2 && Math.abs(dx) > 0.6f * unit) {
                h.removeCallbacks(longPress);
                p.cursor = true; p.cursor2d = false; p.lastCurX = x; p.lastCurY = y; p.lastMoveX = x; p.lastMoveT = SystemClock.uptimeMillis(); p.velX = 0;
                setLabelAlpha(0f);
                listener.onCursorMode(true);
                return;
            }
            if (Math.abs(dx) > 0.3f * unit) { p.spaceMoved = true; h.removeCallbacks(longPress); }
            return;
        }
        if (k.type == Key.DEL) {
            if (!deleteSwipe) return;
            float dist = p.downX - x;
            if (!p.delSwipe && dist > 0.6f * unit) {
                p.delSwipe = true;
                h.removeCallbacks(delRepeat);
            }
            if (p.delSwipe) {
                int words = dist <= 0.6f * unit ? 0 : 1 + (int) ((dist - 0.6f * unit) / (0.5f * unit));
                if (words != p.delWords) { p.delWords = words; listener.onDeleteSwipe(words, false, false); }
            }
            return;
        }
        if (p.glide) { addGlide(x, y); return; }
        if (k.type == Key.CHAR && gesture && layout.page == Key.P_LETTERS && active() == 1 && !p.longFired && !k.label.isEmpty()
                && Character.isLetter(k.label.codePointAt(0)) && (float) Math.hypot(dx, dy) > 0.75f * unit) {
            p.glide = true;
            gliding = true;
            h.removeCallbacks(longPress);
            release(k);
            if (overlay != null) overlay.hidePreviewNow();
            gn = 0; tCount = 0; tHead = 0;
            addGlide(p.downX, p.downY);
            addGlide(x, y);
            listener.onGlideStart();
            return;
        }
        if (swipe1 && k.type == Key.CHAR) {
            if ((float) Math.hypot(dx, dy) > 0.6f * unit) { h.removeCallbacks(longPress); if (overlay != null) overlay.hidePreview(); }
            return;
        }
        if (!p.longFired) {
            Key under = keyAt(x, y);
            if (under != k && under != null && (Math.abs(dx) > 0.5f * unit || Math.abs(dy) > 0.5f * rowH)) {
                // slide to another key (gesture off): follow the finger like iOS
                release(k);
                p.key = under;
                press(under);
                h.removeCallbacks(longPress);
                p.downT = SystemClock.uptimeMillis();
                if (under.type == Key.CHAR && keyPopup && overlay != null) { syncOverlay(); overlay.showPreview(under, previewFace(under), arabicText(under.drawLabel)); }
                else if (overlay != null) overlay.hidePreview();
                if (under.type != Key.DEL && under.type != Key.SPACE) h.postDelayed(longPress, longPressMs);
                lpPtr = p;
            }
        }
    }

    private void cursorMove(Ptr p, float x, float y) {
        float stepX = 0.3f * unit, stepY = 0.8f * rowH;
        int sx = 0, sy = 0;
        // speed of the finger (px per ms, smoothed): a fast drag jumps whole words, a slow one moves char by char
        long now = SystemClock.uptimeMillis();
        long dt = Math.max(1, now - p.lastMoveT);
        float v = dt > 120 ? 0f : (x - p.lastMoveX) / dt;
        p.velX = 0.55f * p.velX + 0.45f * v;
        p.lastMoveT = now; p.lastMoveX = x;
        if (Math.abs(p.velX) > 0.0065f * unit) {
            float wordStep = 0.75f * unit;
            int words = 0;
            while (x - p.lastCurX > wordStep) { words++; p.lastCurX += wordStep; }
            while (p.lastCurX - x > wordStep) { words--; p.lastCurX -= wordStep; }
            if (words != 0) listener.onCursorWord(words);
        } else {
            while (x - p.lastCurX > stepX) { sx++; p.lastCurX += stepX; }
            while (p.lastCurX - x > stepX) { sx--; p.lastCurX -= stepX; }
        }
        if (p.cursor2d) {
            while (y - p.lastCurY > stepY) { sy++; p.lastCurY += stepY; }
            while (p.lastCurY - y > stepY) { sy--; p.lastCurY -= stepY; }
        }
        if (sx != 0 || sy != 0) listener.onCursor(sx, sy);
    }

    private void addGlide(float x, float y) {
        if (gn < gx.length) { gx[gn] = x; gy[gn] = y; gn++; }
        tx[tHead] = x; ty[tHead] = y; tt[tHead] = SystemClock.uptimeMillis();
        tHead = (tHead + 1) % 120;
        if (tCount < 120) tCount++;
        if (trail) postInvalidateOnAnimation();
    }

    private void up(int id, float x, float y) {
        Ptr p = ptr(id);
        if (p == null) return;
        cancelTwoHold();
        if (p == lpPtr) { h.removeCallbacks(longPress); h.removeCallbacks(delRepeat); }
        Key k = p.key;
        try {
            if (p.secret) { if (x < 20 && y + yOff < 20) listener.onSecretLang(); return; }
            if (p.onColumn) {
                if (colRect.contains(x, y)) listener.onOneHand(y < colRect.top + colRect.height() / 2f ? 0 : 1);
                return;
            }
            if (p.consumed || k == null) { if (k != null) release(k); return; }
            release(k);
            if (overlay != null && k.type == Key.CHAR) overlay.hidePreview();
            if (p.popup) {
                String it = overlay != null ? overlay.popupItem() : null;
                if (overlay != null) overlay.hidePopup();
                if (it != null) listener.onText(k, it);
                return;
            }
            if (momentary && p.longFired && k.type == Key.MODE) {
                momentary = false;
                Key under = keyAt(x, y);
                for (KLayout.Row r : layout.rows) for (Key kk : r.keys) if (kk.down) release(kk);
                boolean still = Math.abs(x - p.downX) < 0.5f * unit && Math.abs(y - p.downY) < 0.5f * rowH;
                // a slow tap (no slide) simply stays on the symbols page
                if (!still) listener.onMomentaryEnd(under != null && under.type == Key.CHAR ? under : null);
                return;
            }
            if (p.glide) {
                gliding = false;
                trailEnd = SystemClock.uptimeMillis();
                postInvalidateOnAnimation();
                float[] xs = new float[gn], ys = new float[gn];
                System.arraycopy(gx, 0, xs, 0, gn);
                System.arraycopy(gy, 0, ys, 0, gn);
                listener.onGlide(xs, ys, gn);
                return;
            }
            if (k.type == Key.SPACE) {
                if (p.cursor) { setLabelAlpha(1f); listener.onCursorMode(false); return; }
                float dx = x - p.downX;
                if (spaceSwipe == 1 && Math.abs(dx) > 1.1f * unit) { listener.onSpaceSwipe(dx > 0 ? 1 : -1); return; }
                if (p.longFired) return;
                listener.onFunction(k);
                return;
            }
            if (k.type == Key.DEL) {
                if (p.delSwipe) { listener.onDeleteSwipe(p.delWords, true, p.delWords > 0); return; }
                if (delCount == 0) listener.onDelete(0);
                return;
            }
            if (p.longFired) return;
            if (swipe1 && k.type == Key.CHAR) {
                float dx = x - p.downX, dy = y - p.downY;
                if ((float) Math.hypot(dx, dy) > 1.5f * unit && SystemClock.uptimeMillis() - p.downT < 450) {
                    int dir = Math.abs(dy) > Math.abs(dx) ? (dy < 0 ? 4 : 5) : (dx > 0 ? 6 : 7);
                    listener.onTwoFinger(dir);
                    return;
                }
            }
            if (k.type == Key.CHAR) listener.onText(k, k.out);
            else listener.onFunction(k);
        } finally {
            reset(p);
            if (active() == 0) { tfActive = false; tfDone = false; }
        }
    }

    private void fireLongPress() {
        Ptr p = lpPtr;
        if (p == null || p.id == -1 || p.consumed || p.key == null || p.glide) return;
        Key k = p.key;
        if (k.type == Key.SPACE) {
            if (p.spaceMoved && spaceSwipe == 1) return;
            p.longFired = true;
            p.cursor = true; p.cursor2d = true; p.lastCurX = p.x; p.lastCurY = p.y; p.lastMoveX = p.x; p.lastMoveT = SystemClock.uptimeMillis(); p.velX = 0;
            setLabelAlpha(0f);
            listener.onCursorMode(true);
            return;
        }
        if (k.lng != null && listener.onLong(k)) {
            p.longFired = true;
            if (overlay != null) overlay.hidePreviewNow();
            return;
        }
        String[] dyn = listener.popupFor(k);
        String[] items = dyn != null ? dyn : k.pop;
        if (k.type == Key.CHAR && k.hintSmiley) {
            // comma: its variants, then the emoji panel item
            String[] base = k.pop != null ? k.pop : new String[0];
            items = new String[base.length + 1];
            System.arraycopy(base, 0, items, 0, base.length);
            items[base.length] = Overlay.EMOJI_ITEM;
        }
        if (items != null && shift > 0 && layout.latin && layout.page == Key.P_LETTERS && k.type == Key.CHAR) {
            String[] up = new String[items.length];
            for (int i = 0; i < items.length; i++) up[i] = items[i].startsWith("\u0001") ? items[i] : items[i].toUpperCase(java.util.Locale.ROOT);
            items = up;
        }
        if (items != null && items.length > 0 && overlay != null && (k.type == Key.CHAR || k.type == Key.ENTER || k.type == Key.TASHKEEL)) {
            p.longFired = true;
            p.popup = true;
            syncOverlay();
            overlay.showPopup(k, items, unit, previewFace(k), p.x);
            listener.onPopupShown();
            return;
        }
        if (k.type == Key.MODE) momentary = true;
        if (listener.onLong(k)) {
            p.longFired = true;
            if (overlay != null) overlay.hidePreviewNow();
        } else momentary = false;
    }

    private void fireDelRepeat() {
        Ptr p = lpPtr;
        if (p == null || p.id == -1 || p.key == null || p.key.type != Key.DEL || p.delSwipe || p.consumed) return;
        delCount++;
        listener.onDelete(delCount);
        h.postDelayed(delRepeat, delCount < 12 ? 60 : 35);
    }

    /** Key centres in screen px for tests. */
    public void appendKeys(StringBuilder b) {
        if (layout == null) return;
        int[] loc = new int[2];
        getLocationOnScreen(loc);
        boolean globe = false;
        for (KLayout.Row r : layout.rows) for (Key k : r.keys) {
            if (k.type == Key.SPACER) continue;
            if (k.type == Key.GLOBE) globe = true;
            b.append(k.testName()).append('\t').append(Math.round(loc[0] + k.vis.centerX())).append('\t')
                    .append(Math.round(loc[1] + yOff + k.vis.centerY())).append('\n');
        }
        if (!globe && secretKey) b.append("تبديل اللغة").append('\t').append(loc[0] + 2).append('\t').append(loc[1] + 2).append('\n');
    }

    /** Key centres (content coordinates) for the glide decoder. */
    public Key[] letterKeys() {
        if (layout == null) return new Key[0];
        java.util.ArrayList<Key> l = new java.util.ArrayList<>();
        for (KLayout.Row r : layout.rows) for (Key k : r.keys) if (k.type == Key.CHAR && !k.label.isEmpty() && Character.isLetter(k.label.codePointAt(0))) l.add(k);
        return l.toArray(new Key[0]);
    }

    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); cancelTouches(); }
}
