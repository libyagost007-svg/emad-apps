package ly.emad.midad.kb;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import ly.emad.midad.core.Prefs;

/** Draws one page of the design (with the number row above letter pages when it is on) and turns touches into key actions.
 *  Touch rules (each pointer on its own, so fast two-thumb typing never loses a tap):
 *  - text key: preview on press, typed on release; when another finger goes down first, it is typed right then (order kept);
 *    sliding to another key moves the press there; a hold of long_ms opens its long-press list (slide to choose, release types)
 *    or runs its long-press command.
 *  - delete: deletes on press and repeats while held (unless the key has a long-press list/command of its own).
 *  - shift: acts on press.
 *  - space: quick swipe (> 1.2 key widths before long_ms) = language switch; hold long_ms then slide = lens; tap = space.
 *  - while a long-press list or the lens is open other fingers are ignored. */
public final class KeyboardView extends View {

    public interface Listener {
        void onPress(KeyDef k);
        void onText(KeyDef k, String text);
        /** 3.1.6: a letter typed by a tap near another key: alt is what that key types (smart touch may take it). */
        default void onTextAlt(KeyDef k, String text, String alt) { onText(k, text); }
        void onCommand(KeyDef k, String cmd, boolean longPress);
        void onSpaceSwipe(int dir);
        void onLensStart();
        void onLensMove(int steps, boolean words);
        void onLensEnd();
        /** Letters the lens can still move to the right (+1) or left (-1) on screen; -1 = unknown. */
        default int onLensRoom(int dir) { return -1; }
        /** Preview / popup shown or hidden, page drawn again: the test files are written again. */
        void onVisualChange();
    }

    /** The tashkeel key's long-press list: shadda first (the key's own mark), then the other seven (no tatweel). */
    static final String HARAKAT = "\u0651 \u064E \u064F \u0650 \u0652 \u064B \u064C \u064D";
    static final float BASE_DP = 54f;

    private Look look;
    private final boolean interactive;
    private final Handler h = new Handler(Looper.getMainLooper());
    Listener listener;
    Popups popups;

    // configuration
    private Design design = Defaults.design();
    private String page = "ar";
    private String letterPage = "ar";
    private boolean numrow = true, hints = true, previewOn = true, lensOn = true, swipeOn = true;
    private String lensSpeed = "calm";
    private int longMs = 350;
    private String lang = "ar";
    private int shift;
    private String spaceText = "العربية";
    private int enterAction = EditorInfo.IME_ACTION_UNSPECIFIED;
    private boolean fixedPage; // preview: exactly the given page

    // layout
    private final List<KeyDef> keys = new ArrayList<>();
    private final List<RectF> rects = new ArrayList<>();
    /** 3.1.6 smart touch: on, and the key next to each finger's tap (-1 = none). */
    boolean smartTouch;
    private final java.util.Map<Integer, Integer> altOf = new java.util.HashMap<>();
    private final List<Integer> rowIdx = new ArrayList<>();
    // per key, for theme drawing: index in its row (rowIdx = its row)
    private final List<Integer> colIdx = new ArrayList<>();
    private int numRows; // number-row rows shown above a letter page (0 = none)
    private float[][] hit = new float[0][];
    private float[] rowTops = new float[0];
    private float base, unitW, padX, padTop, padBottom;
    private int laidW = -1;
    private String[] labels = new String[0];
    private float[] textPx = new float[0];
    private int[] bgs = new int[0], fgs = new int[0];
    private boolean[] icon = new boolean[0];
    // theme drawing: role, own colour (KeyDef.bg / active shift accent; 0 = theme colours), hint colour, key-picture slot
    private int[] roles = new int[0], own = new int[0], hintCols = new int[0];
    private String[] pics = new String[0];

    // drawing
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG),
            hintP = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmp = new RectF();
    private final Path path = new Path();

    // transition
    private Bitmap snap;
    private long trStart;
    private int trMs, trDir;
    private String trEffect;

    public KeyboardView(Context c, Look look, boolean interactive) {
        super(c);
        this.look = look;
        look.track(this);
        this.interactive = interactive;
        text.setTextAlign(Paint.Align.CENTER);
        hintP.setTextAlign(Paint.Align.RIGHT);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setForceDarkAllowed(false);
        setHapticFeedbackEnabled(false);
        setSoundEffectsEnabled(false);
    }

    /** Non-interactive drawing of one page of a design for the key editor; sizes itself to its width. */
    public static View preview(Context c, Design d, String page, Prefs.Src src) {
        Look look = new Look(c, src);
        KeyboardView v = new KeyboardView(c, look, false);
        if (look.themed()) v.setBackground(look.background());
        v.fixedPage = true;
        String lang = "en".equals(page) ? "en" : "ar";
        v.spaceText = "en".equals(lang) ? "English" : "العربية";
        v.configure(d, page, lang, src);
        return v;
    }

    // ================================================================== configuration
    void setLook(Look l) { look = l; l.track(this); prepare(); invalidate(); }

    void configure(Design d, String page, String lang, Prefs.Src src) {
        design = d;
        this.page = page;
        this.lang = lang;
        letterPage = lang;
        numrow = src.b(Prefs.NUMBER_ROW, true);
        hints = src.b(Prefs.SYMBOL_HINTS, true);
        press.setEffect(src.s(Prefs.PRESS_EFFECT, "dark"));
        press.setSpeed(src.i(Prefs.PRESS_SPEED, 100));
        previewOn = src.b(Prefs.PREVIEW, true);
        lensOn = src.b(Prefs.LENS, true);
        lensSpeed = src.s(Prefs.LENS_SPEED, "calm");
        String ls = src.s(Prefs.LANG_SWITCH, "both");
        swipeOn = !"key".equals(ls);
        longMs = clamp(src.i(Prefs.LONG_MS, 350), 150, 900);
        cancelAll();
        relayout();
    }

    void setState(String page, String lang, int shift, String spaceText, int enterAction) {
        boolean pageChanged = !page.equals(this.page) || !lang.equals(this.lang);
        this.page = page;
        this.lang = lang;
        this.letterPage = lang;
        this.shift = shift;
        this.spaceText = spaceText;
        this.enterAction = enterAction;
        if (pageChanged) { cancelAll(); relayout(); } else { prepare(); invalidate(); }
    }

    String page() { return page; }
    int longMs() { return longMs; }
    boolean swipeEnabled() { return swipeOn; }

    static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    static boolean isLetterPage(String p) { return "ar".equals(p) || "en".equals(p); }

    /** Rows drawn now: the number row (letter pages, when on) + the page's rows. */
    private List<List<KeyDef>> shownRows(String pg) {
        List<List<KeyDef>> out = new ArrayList<>();
        if (!fixedPage && isLetterPage(pg) && numrow) for (List<KeyDef> r : design.rows("numrow")) if (!r.isEmpty()) out.add(r);
        for (List<KeyDef> r : design.rows(pg)) if (!r.isEmpty()) out.add(r);
        return out;
    }

    private float baseFor(int width) {
        float b = look.dp(BASE_DP);
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        if (look.tamam && width > 0) {
            // «تمام»: a row is 150 px of a 1080 px wide keyboard, on any phone (and in the small previews)
            b = TamamGeo.px(TamamGeo.PITCH, width);
            if (!fixedPage && dm.widthPixels > dm.heightPixels) b = Math.min(b, dm.heightPixels * 0.095f);
            return b;
        }
        if (fixedPage) {
            float sw = Math.min(dm.widthPixels, dm.heightPixels);
            if (width > 0 && sw > 0) b = b * Math.min(1f, width / sw);
        } else if (dm.widthPixels > dm.heightPixels) {
            b = Math.min(b, dm.heightPixels * 0.095f); // landscape: leave room for the app
        }
        return b;
    }

    /** Height factor of every key: always 1 (the owner chose the default height; KeyDef.h is ignored). */
    private static float[][] heightsOf(List<List<KeyDef>> rows) {
        float[][] hs = new float[rows.size()][];
        for (int r = 0; r < rows.size(); r++) {
            hs[r] = new float[rows.get(r).size()];
            for (int i = 0; i < hs[r].length; i++) hs[r][i] = 1f; // key height is not editable in 3.0: KeyDef.h is ignored
        }
        return hs;
    }

    /** Height of the keys of a page (without padding). Pages other than letters fill the letter page's height so the keyboard
     *  does not jump when ?123 / numpad / panels open. */
    private float keysHeight(String pg, float b) {
        float nat = KbGeom.total(KbGeom.rowHeights(heightsOf(shownRows(pg)), b, 1f));
        if (fixedPage || isLetterPage(pg)) return nat;
        float letters = KbGeom.total(KbGeom.rowHeights(heightsOf(shownRows(letterPage)), b, 1f));
        return Math.max(nat, letters);
    }

    int heightFor(int width) {
        float b = baseFor(width);
        return Math.round(keysHeight(page, b) + look.dp(fixedPage ? 4 : 6) + look.dp(fixedPage ? 4 : 8));
    }

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws);
        if (MeasureSpec.getMode(ws) == MeasureSpec.UNSPECIFIED || w <= 0) w = getResources().getDisplayMetrics().widthPixels;
        setMeasuredDimension(w, heightFor(w));
    }

    @Override protected void onSizeChanged(int w, int hgt, int ow, int oh) {
        long t0 = Timing.start();
        try { onSizeChangedTimed(w, hgt, ow, oh); } finally { Timing.end("keysLayout", t0); }
    }

    private void onSizeChangedTimed(int w, int hgt, int ow, int oh) {
        super.onSizeChanged(w, hgt, ow, oh);
        relayout();
    }

    void relayout() {
        int w = getWidth() > 0 ? getWidth() : getMeasuredWidth();
        if (w <= 0) w = getResources().getDisplayMetrics().widthPixels;
        int want = heightFor(w);
        if (getHeight() > 0 && Math.abs(getHeight() - want) > 1) requestLayout();
        laidW = w;
        base = baseFor(w);
        padX = look.tamam ? TamamGeo.px(TamamGeo.SIDE - TamamGeo.GAP / 2f, w) : look.dp(fixedPage ? 2 : 4);
        padTop = look.dp(fixedPage ? 4 : 6);
        padBottom = look.dp(fixedPage ? 4 : 8);
        List<List<KeyDef>> rows = shownRows(page);
        float[][] hs = heightsOf(rows);
        float nat = KbGeom.total(KbGeom.rowHeights(hs, base, 1f));
        float want2 = keysHeight(page, base);
        float scale = nat > 0 ? want2 / nat : 1f;
        float[] rh = KbGeom.rowHeights(hs, base, scale);
        float[][] units = new float[rows.size()][];
        for (int r = 0; r < rows.size(); r++) {
            units[r] = new float[rows.get(r).size()];
            for (int i = 0; i < units[r].length; i++) units[r][i] = rows.get(r).get(i).w;
        }
        float[][][] g = KbGeom.layout(units, rh, w, padX, padTop);
        keys.clear(); rects.clear(); rowIdx.clear(); colIdx.clear();
        numRows = 0;
        if (!fixedPage && isLetterPage(page) && numrow) for (List<KeyDef> nr : design.rows("numrow")) if (!nr.isEmpty()) numRows++;
        rowTops = new float[rows.size()];
        for (int r = 0; r < rows.size(); r++) {
            rowTops[r] = r < g.length && g[r].length > 0 ? g[r][0][1] : 0;
            for (int i = 0; i < rows.get(r).size(); i++) {
                keys.add(rows.get(r).get(i));
                float[] q = g[r][i];
                rects.add(new RectF(q[0], q[1], q[2], q[3]));
                rowIdx.add(r);
                colIdx.add(i);
            }
        }
        hit = new float[rects.size()][];
        for (int i = 0; i < rects.size(); i++) { RectF q = rects.get(i); hit[i] = new float[]{q.left, q.top, q.right, q.bottom}; }
        unitW = (w - 2 * padX) / 10f;
        prepare();
        invalidate();
        if (listener != null) listener.onVisualChange();
    }

    // ================================================================== labels
    boolean shifted() { return shift > 0 && "en".equals(page); }

    /** Text a tap of this text key types (shifted on the English page when shift is on). */
    String outOf(KeyDef k) {
        String o = k.out == null ? "" : k.out;
        if (shifted() && !k.isCmd()) o = o.toUpperCase(Locale.ROOT);
        return o;
    }

    private String defaultCmdLabel(String cmd) {
        switch (cmd) {
            case Cmd.SPACE: return spaceText;
            case Cmd.SYMBOLS: return "?123";
            case Cmd.NUMPAD: return "123";
            case Cmd.LETTERS: return "en".equals(lang) ? "ABC" : "أبج";
            case Cmd.NEXT: return "›";
            case Cmd.PREV: return "‹";
            case Cmd.TASHKEEL: return "\u0651";
            case Cmd.TATWEEL: return "ـ";
            case Cmd.COPY: return "نسخ";
            case Cmd.PASTE: return "لصق";
            case Cmd.CUT: return "قص";
            case Cmd.SELECT_ALL: return "تحديد الكل";
            case Cmd.SELECT_WORD: return "تحديد كلمة";
            case Cmd.TEXT_MENU: return "تحديد";
            default: return null; // drawn as an icon
        }
    }

    private void prepare() {
        int n = keys.size();
        labels = new String[n];
        textPx = new float[n];
        bgs = new int[n];
        fgs = new int[n];
        icon = new boolean[n];
        roles = new int[n];
        own = new int[n];
        hintCols = new int[n];
        pics = new String[n];
        float letter = look.tamam ? base * TamamGeo.FONT / TamamGeo.PITCH : base * 0.42f;
        for (int i = 0; i < n; i++) {
            KeyDef k = keys.get(i);
            String l;
            if (Cmd.SPACE.equals(k.cmd) && (k.label == null || k.label.isEmpty())) l = spaceText;
            else if (k.label != null && !k.label.isEmpty()) l = (!k.isCmd() && shifted()) ? k.label.toUpperCase(Locale.ROOT) : k.label;
            else if (k.isCmd()) l = defaultCmdLabel(k.cmd);
            else l = TextLogic.display(outOf(k));
            // themes with capital letters (retro, terminal …) show English letters in capitals; typing is unchanged
            if (l != null && !k.isCmd() && look.themed() && look.theme.upperLetters && "en".equals(page)) l = l.toUpperCase(Locale.ROOT);
            icon[i] = l == null;
            labels[i] = l == null ? "" : l;
            colours(i, k);
            float size = (labels[i].codePointCount(0, labels[i].length()) <= 2 && !k.isCmd()) ? letter : letter * 0.62f;
            if (Cmd.TASHKEEL.equals(k.cmd)) size = letter;
            if (Cmd.SPACE.equals(k.cmd)) size = letter * 0.52f;
            size *= k.ts;
            RectF r = rects.get(i);
            float maxW = Math.max(4, r.width() - look.dp(8));
            if (!icon[i] && !labels[i].isEmpty()) {
                text.setTextSize(size);
                float tw = text.measureText(labels[i]);
                if (tw > maxW) size = size * maxW / tw;
                size = Math.min(size, r.height() * 0.8f);
            }
            textPx[i] = size;
        }
    }

    /** Body / label / hint colours of key i (keys.tsv writes bgs/fgs: the colours actually drawn). */
    private void colours(int i, KeyDef k) {
        boolean activeShift = Cmd.SHIFT.equals(k.cmd) && shift > 0 && k.bg == 0;
        int[] c;
        if (!look.themed()) {
            c = KeyColors.plainColours(k, activeShift, look.keyBg(k), look.keyFg(k), look.hint, look.accent, look.accentText, look.bg);
        } else {
            int r = rowIdx.get(i), col = colIdx.get(i);
            boolean num = r < numRows;
            int role = KeyColors.role(k, num, enterAction);
            roles[i] = role;
            pics[i] = isLetterPage(page) ? KeyColors.picSlot(k, num ? -1 : r - numRows, col) : null;
            c = KeyColors.themedColours(look.theme, k, role, r, col, activeShift, look.accent, look.accentText);
        }
        bgs[i] = c[0];
        fgs[i] = c[1];
        hintCols[i] = c[2];
        own[i] = c[3];
    }

    // ================================================================== drawing

    @Override protected void onDraw(Canvas c) {
        long t0 = Timing.start();
        try { onDrawTimed(c); } finally { Timing.end("keysDraw", t0); }
    }

    private void onDrawTimed(Canvas c) {
        text.setTypeface(look.font);
        hintP.setTypeface(look.font);
        if (trEffect != null && snap != null) {
            long now = SystemClock.uptimeMillis();
            float p = trMs <= 0 ? 1f : Math.min(1f, (now - trStart) / (float) trMs);
            float e = (float) (1 - Math.pow(1 - p, 3));
            drawTransition(c, e);
            if (p < 1f) { postInvalidateOnAnimation(); return; }
            trEffect = null;
            return;
        }
        drawContent(c);
    }

    private List<Integer> pressedNow = new ArrayList<>();
    final PressFx press = new PressFx();
    private final Paint fxP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF fxR = new RectF();

    private final RectF cap = new RectF();

    private void drawContent(Canvas c) {
        pressedNow = interactive ? gestures.pressed() : new ArrayList<>();
        long fxNow = SystemClock.uptimeMillis();
        press.update(pressedNow, fxNow);
        if (look.themed()) drawThemed(c); else drawPlain(c, fxNow);
        if (press.busy(fxNow)) postInvalidateOnAnimation();
    }

    /** Transform of a pressed key for the press effect (grow / lift); returns the canvas save count. */
    private int fxBegin(Canvas c, RectF box, float a) {
        int save = c.save();
        if (a <= 0f) return save;
        if ("grow".equals(press.effect)) { float sc = 1f + 0.12f * a; c.scale(sc, sc, box.centerX(), box.centerY()); }
        else if ("lift".equals(press.effect)) c.translate(0, -look.dp(4) * a);
        return save;
    }

    /** Drawn under the key: the lift shadow. */
    private void fxUnder(Canvas c, RectF box, float a, float rad) {
        if (a <= 0f || !"lift".equals(press.effect)) return;
        fxP.setStyle(Paint.Style.FILL);
        fxP.setColor(((int) (90 * a) << 24));
        fxR.set(box.left + look.dp(1), box.top + look.dp(5) * a, box.right - look.dp(1), box.bottom + look.dp(5) * a);
        c.drawRoundRect(fxR, rad, rad, fxP);
    }

    /** Drawn over the key body: the golden glow ring, or the ripple spreading from the middle. */
    private void fxOver(Canvas c, RectF box, int key, float a, float rad, long now) {
        if (a <= 0f) return;
        if ("glow".equals(press.effect)) {
            fxP.setStyle(Paint.Style.FILL);
            fxP.setColor(((int) (70 * a) << 24) | (look.accent & 0xFFFFFF));
            c.drawRoundRect(box, rad, rad, fxP);
            fxP.setStyle(Paint.Style.STROKE);
            fxP.setStrokeWidth(look.dp(1.6f));
            fxP.setColor(((int) (230 * a) << 24) | (look.accent & 0xFFFFFF));
            c.drawRoundRect(box, rad, rad, fxP);
            fxP.setStyle(Paint.Style.FILL);
        } else if ("ripple".equals(press.effect)) {
            float t = press.spread(key, now);
            int save = c.save();
            c.clipRect(box);
            fxP.setStyle(Paint.Style.FILL);
            fxP.setColor(((int) (110 * a * (1f - 0.6f * t)) << 24) | (look.accent & 0xFFFFFF));
            float rr = (float) Math.hypot(box.width(), box.height()) * 0.55f * (0.25f + 0.75f * t);
            c.drawCircle(box.centerX(), box.centerY(), rr, fxP);
            c.restoreToCount(save);
        }
    }

    private void drawPlain(Canvas c, long fxNow) {
        c.drawColor(look.bg);
        float gx = look.dp(fixedPage ? 2 : 3), gy = look.dp(fixedPage ? 3 : 4.5f), rad = look.dp(fixedPage ? 5 : 7);
        float shadowY = look.dp(1);
        if (look.tamam) {
            float w = Math.max(1, getWidth());
            gx = TamamGeo.px(TamamGeo.GAP / 2f, w);
            gy = base * (TamamGeo.PITCH - TamamGeo.KEY_H) / 2f / TamamGeo.PITCH;
            rad = TamamGeo.px(TamamGeo.RADIUS, w);
            shadowY = TamamGeo.px(TamamGeo.SHADOW, w);
        }
        for (int i = 0; i < keys.size(); i++) {
            KeyDef k = keys.get(i);
            RectF r = rects.get(i);
            tmp.set(r.left + gx, r.top + gy, r.right - gx, r.bottom - gy);
            if (tmp.width() <= 0 || tmp.height() <= 0) continue;
            int bg = bgs[i];
            float pa = press.amount(i, fxNow);
            if ("dark".equals(press.effect) && pa > 0f) bg = Look.blend(bg, Look.pressedOf(bg), pa);
            int fxSave = fxBegin(c, tmp, pa);
            fxUnder(c, tmp, pa, rad);
            if (!look.dark) {
                fill.setColor(look.shadow);
                tmp.offset(0, shadowY);
                c.drawRoundRect(tmp, rad, rad, fill);
                tmp.offset(0, -shadowY);
            }
            fill.setColor(bg);
            c.drawRoundRect(tmp, rad, rad, fill);
            fxOver(c, tmp, i, pa, rad, fxNow);
            int fg = fgs[i];
            if (icon[i]) drawIcon(c, k, tmp, fg);
            else if (!labels[i].isEmpty()) {
                text.setColor(fg);
                text.setTextSize(textPx[i]);
                c.drawText(labels[i], tmp.centerX(), Ink.baseline(labels[i], tmp.centerY(), text), text);
            }
            // corner symbol (not when the key has a long-press command)
            if (hintShown(k)) {
                hintP.setColor(hintCols[i]);
                float sc = Math.max(0.6f, Math.min(1.4f, k.ts));
                if (look.tamam) {
                    // «تمام»: small, grey, 10 px in from the key's right edge, its top 3 px under the key's top
                    float w = Math.max(1, getWidth()), hs = base * TamamGeo.HINT / TamamGeo.PITCH * sc;
                    hintP.setTextSize(hs);
                    c.drawText(TextLogic.display(k.hint), tmp.right - TamamGeo.px(TamamGeo.HINT_RIGHT, w),
                            tmp.top + TamamGeo.px(TamamGeo.HINT_TOP, w) + hs * 0.72f, hintP);
                } else {
                    float hs = base * 0.2f * sc;
                    hintP.setTextSize(hs);
                    c.drawText(TextLogic.display(k.hint), tmp.right - look.dp(4), tmp.top + hs + look.dp(1.5f), hintP);
                }
            }
            c.restoreToCount(fxSave);
        }
    }

    /** A theme draws the keys (the keyboard's background is the column's background drawable, see Look.background()). */
    private void drawThemed(Canvas c) {
        ly.emad.midad.theme.Painter p = look.painter;
        ly.emad.midad.theme.KTheme t = look.theme;
        float gx = look.dp(p.keyInsetDp()) * (fixedPage ? 0.7f : 1f), gy = look.dp(p.rowGapDp()) * (fixedPage ? 0.7f : 1f);
        long now = SystemClock.uptimeMillis();
        float W = Math.max(1, getWidth()), H = Math.max(1, getHeight());
        p.beginFrame();
        for (int i = 0; i < keys.size(); i++) {
            KeyDef k = keys.get(i);
            RectF r = rects.get(i);
            tmp.set(r.left + gx, r.top + gy, r.right - gx, r.bottom - gy);
            if (tmp.width() <= 0 || tmp.height() <= 0) continue;
            float pa = press.amount(i, now);
            // the theme's own press look follows the effect's timing; «بدون» turns it off
            float pv = pa;
            float sc = p.pressScale(pv);
            int save = fxBegin(c, tmp, pa);
            if (sc != 1f) c.scale(sc, sc, tmp.centerX(), tmp.centerY());
            int role = roles[i], row = rowIdx.get(i), col = colIdx.get(i);
            fxUnder(c, tmp, pa, look.dp(7));
            p.drawKey(c, tmp, role, pv, row, col, own[i], pics[i]);
            fxOver(c, tmp, i, pa, look.dp(7), now);
            p.capRect(tmp, pv, cap);
            int fg = fgs[i];
            if (t.animatedLabels() && k.fg == 0 && own[i] == 0)
                fg = t.label(role, row, col, tmp.centerX() / W, tmp.centerY() / H, now);
            if (icon[i]) drawIcon(c, k, cap, fg);
            else if (!labels[i].isEmpty()) {
                text.setColor(fg);
                text.setTextSize(textPx[i]);
                if (k.fg == 0) p.styleLabel(text);
                c.drawText(labels[i], cap.centerX(), Ink.baseline(labels[i], cap.centerY(), text), text);
                text.clearShadowLayer();
            }
            if (hintShown(k)) {
                hintP.setColor(hintCols[i]);
                float hs = base * 0.2f * Math.max(0.6f, Math.min(1.4f, k.ts));
                hintP.setTextSize(hs);
                c.drawText(TextLogic.display(k.hint), cap.right - look.dp(4), cap.top + hs + look.dp(1.5f), hintP);
            }
            c.restoreToCount(save);
        }
        // a key effect runs at full speed; a theme whose labels move all the time is drawn at 30 frames a second, which looks
        // the same and uses about half the battery (his rule: «يعمل باقل طاقة ممكنة بدون مايتاثر علي جودة تشغيل تطبيق»)
        if (p.effectsActive(now)) postInvalidateOnAnimation();
        else if (t.animatedLabels()) postInvalidateDelayed(33);
    }

    private void drawIcon(Canvas c, KeyDef k, RectF r, int fg) {
        float s = Math.min(r.height(), r.width()) * 0.34f * k.ts;
        float cx = r.centerX(), cy = r.centerY();
        stroke.setColor(fg);
        stroke.setStrokeWidth(Math.max(1.5f, s * 0.13f));
        fill.setColor(fg);
        path.reset();
        String cmd = k.cmd == null ? "" : k.cmd;
        switch (cmd) {
            case Cmd.DELETE: {
                float w = s * 1.25f, hh = s * 0.8f;
                float l = cx - w / 2f, rt = cx + w / 2f;
                path.moveTo(l, cy);
                path.lineTo(l + hh * 0.6f, cy - hh / 2f);
                path.lineTo(rt, cy - hh / 2f);
                path.lineTo(rt, cy + hh / 2f);
                path.lineTo(l + hh * 0.6f, cy + hh / 2f);
                path.close();
                c.drawPath(path, stroke);
                float xc = (l + hh * 0.6f + rt) / 2f + s * 0.05f, d = hh * 0.2f;
                c.drawLine(xc - d, cy - d, xc + d, cy + d, stroke);
                c.drawLine(xc - d, cy + d, xc + d, cy - d, stroke);
                return;
            }
            case Cmd.SHIFT: {
                float w = s * 0.9f, hh = s * 1.0f;
                path.moveTo(cx, cy - hh / 2f);
                path.lineTo(cx + w / 2f, cy);
                path.lineTo(cx + w / 4f, cy);
                path.lineTo(cx + w / 4f, cy + hh / 2f);
                path.lineTo(cx - w / 4f, cy + hh / 2f);
                path.lineTo(cx - w / 4f, cy);
                path.lineTo(cx - w / 2f, cy);
                path.close();
                if (shift > 0) c.drawPath(path, fill); else c.drawPath(path, stroke);
                if (shift == 2) c.drawLine(cx - w / 4f, cy + hh / 2f + s * 0.22f, cx + w / 4f, cy + hh / 2f + s * 0.22f, stroke);
                return;
            }
            case Cmd.ENTER: drawEnter(c, cx, cy, s); return;
            case Cmd.LANG: {
                float rr = s * 0.55f;
                c.drawCircle(cx, cy, rr, stroke);
                tmp2.set(cx - rr * 0.45f, cy - rr, cx + rr * 0.45f, cy + rr);
                c.drawOval(tmp2, stroke);
                c.drawLine(cx - rr, cy, cx + rr, cy, stroke);
                return;
            }
            case Cmd.EMOJI: {
                float rr = s * 0.55f;
                c.drawCircle(cx, cy, rr, stroke);
                c.drawCircle(cx - rr * 0.35f, cy - rr * 0.2f, rr * 0.09f, fill);
                c.drawCircle(cx + rr * 0.35f, cy - rr * 0.2f, rr * 0.09f, fill);
                tmp2.set(cx - rr * 0.5f, cy - rr * 0.25f, cx + rr * 0.5f, cy + rr * 0.55f);
                c.drawArc(tmp2, 20, 140, false, stroke);
                return;
            }
            case Cmd.CLIPBOARD: {
                float w = s * 0.85f, hh = s * 1.05f;
                tmp2.set(cx - w / 2f, cy - hh / 2f + s * 0.1f, cx + w / 2f, cy + hh / 2f + s * 0.1f);
                c.drawRoundRect(tmp2, s * 0.1f, s * 0.1f, stroke);
                tmp2.set(cx - w / 4f, cy - hh / 2f - s * 0.05f, cx + w / 4f, cy - hh / 2f + s * 0.2f);
                c.drawRoundRect(tmp2, s * 0.06f, s * 0.06f, fill);
                return;
            }
            case Cmd.SETTINGS: {
                float rr = s * 0.42f;
                c.drawCircle(cx, cy, rr, stroke);
                c.drawCircle(cx, cy, rr * 0.35f, stroke);
                for (int a = 0; a < 8; a++) {
                    double t = a * Math.PI / 4;
                    c.drawLine(cx + (float) Math.cos(t) * rr, cy + (float) Math.sin(t) * rr,
                            cx + (float) Math.cos(t) * rr * 1.4f, cy + (float) Math.sin(t) * rr * 1.4f, stroke);
                }
                return;
            }
            default:
                text.setColor(fg);
                text.setTextSize(base * 0.3f);
                c.drawText(Cmd.name(cmd), cx, cy + base * 0.1f, text);
        }
    }

    private final RectF tmp2 = new RectF();

    private void drawEnter(Canvas c, float cx, float cy, float s) {
        switch (enterAction) {
            case EditorInfo.IME_ACTION_SEARCH: {
                float rr = s * 0.38f;
                c.drawCircle(cx - s * 0.12f, cy - s * 0.12f, rr, stroke);
                c.drawLine(cx + rr * 0.55f, cy + rr * 0.55f, cx + s * 0.5f, cy + s * 0.5f, stroke);
                return;
            }
            case EditorInfo.IME_ACTION_SEND: {
                path.moveTo(cx - s * 0.6f, cy - s * 0.55f);
                path.lineTo(cx + s * 0.65f, cy);
                path.lineTo(cx - s * 0.6f, cy + s * 0.55f);
                path.lineTo(cx - s * 0.35f, cy);
                path.close();
                c.drawPath(path, fill);
                return;
            }
            case EditorInfo.IME_ACTION_DONE: {
                path.moveTo(cx - s * 0.55f, cy);
                path.lineTo(cx - s * 0.15f, cy + s * 0.4f);
                path.lineTo(cx + s * 0.6f, cy - s * 0.4f);
                c.drawPath(path, stroke);
                return;
            }
            case EditorInfo.IME_ACTION_NEXT:
            case EditorInfo.IME_ACTION_GO: {
                c.drawLine(cx - s * 0.6f, cy, cx + s * 0.55f, cy, stroke);
                c.drawLine(cx + s * 0.55f, cy, cx + s * 0.15f, cy - s * 0.4f, stroke);
                c.drawLine(cx + s * 0.55f, cy, cx + s * 0.15f, cy + s * 0.4f, stroke);
                return;
            }
            default: {
                // return arrow ↵
                path.moveTo(cx + s * 0.55f, cy - s * 0.5f);
                path.lineTo(cx + s * 0.55f, cy + s * 0.15f);
                path.lineTo(cx - s * 0.55f, cy + s * 0.15f);
                c.drawPath(path, stroke);
                c.drawLine(cx - s * 0.55f, cy + s * 0.15f, cx - s * 0.2f, cy - s * 0.2f, stroke);
                c.drawLine(cx - s * 0.55f, cy + s * 0.15f, cx - s * 0.2f, cy + s * 0.5f, stroke);
            }
        }
    }

    // ================================================================== language transition
    /** Snapshots what is drawn now; the next pages are drawn with the effect (slide / fade / flip) for ms. dir = the side the
     *  old keys leave to (+1 right, -1 left). */
    void startTransition(String effect, int ms, int dir) {
        if (effect == null || "none".equals(effect) || ms <= 0 || getWidth() <= 0 || getHeight() <= 0) { trEffect = null; return; }
        try {
            if (snap == null || snap.getWidth() != getWidth() || snap.getHeight() != getHeight()) {
                if (snap != null) snap.recycle();
                snap = Bitmap.createBitmap(getWidth(), getHeight(), Bitmap.Config.ARGB_8888);
            }
            Canvas c = new Canvas(snap);
            drawContent(c);
        } catch (Throwable t) { trEffect = null; return; }
        trEffect = effect;
        trMs = ms;
        trDir = dir == 0 ? 1 : dir;
        trStart = SystemClock.uptimeMillis();
        postInvalidateOnAnimation();
    }

    private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Camera cubeCam = new android.graphics.Camera();
    private final android.graphics.Matrix cubeM = new android.graphics.Matrix();

    private void drawTransition(Canvas c, float p) {
        int w = getWidth(), hh = getHeight();
        float oy = hh - snap.getHeight();
        if (!look.themed()) c.drawColor(look.bg); // a theme's background is drawn by the parent (it stays still)
        int s;
        switch (trEffect) {
            case "fade":
                bmpPaint.setAlpha(255);
                drawContent(c);
                bmpPaint.setAlpha(Math.round(255 * (1 - p)));
                c.drawBitmap(snap, 0, oy, bmpPaint);
                bmpPaint.setAlpha(255);
                return;
            case "flip":
                if (p < 0.5f) {
                    s = c.save();
                    c.scale(1f - p * 2f, 1f, w / 2f, hh / 2f);
                    c.drawBitmap(snap, 0, oy, bmpPaint);
                    c.restoreToCount(s);
                } else {
                    s = c.save();
                    c.scale((p - 0.5f) * 2f, 1f, w / 2f, hh / 2f);
                    drawContent(c);
                    c.restoreToCount(s);
                }
                return;
            case "zoom": {
                // the old letters shrink away while the new ones grow in from the middle
                bmpPaint.setAlpha(Math.round(255 * (1 - p)));
                s = c.save();
                float so = 1f - 0.25f * p;
                c.scale(so, so, w / 2f, hh / 2f);
                c.drawBitmap(snap, 0, oy, bmpPaint);
                c.restoreToCount(s);
                bmpPaint.setAlpha(255);
                s = c.save();
                float sn = 0.7f + 0.3f * p;
                c.scale(sn, sn, w / 2f, hh / 2f);
                c.saveLayerAlpha(0, 0, w, hh, Math.round(255 * p));
                drawContent(c);
                c.restoreToCount(s);
                return;
            }
            case "cube": {
                // the keyboard turns like the side of a cube: old face goes out on one side, new face comes in on the other
                android.graphics.Camera cam = cubeCam;
                float deg = 90f * p;
                s = c.save();
                cam.save();
                cam.rotateY(trDir * deg);
                cam.getMatrix(cubeM);
                cam.restore();
                float pivX = trDir > 0 ? 0 : w;
                cubeM.preTranslate(-pivX, -hh / 2f);
                cubeM.postTranslate(pivX + trDir * w * p, hh / 2f);
                c.concat(cubeM);
                c.drawBitmap(snap, 0, oy, bmpPaint);
                c.restoreToCount(s);
                s = c.save();
                cam.save();
                cam.rotateY(trDir * (deg - 90f));
                cam.getMatrix(cubeM);
                cam.restore();
                float pivN = trDir > 0 ? w : 0;
                cubeM.preTranslate(-pivN, -hh / 2f);
                cubeM.postTranslate(pivN - trDir * w * (1 - p), hh / 2f);
                c.concat(cubeM);
                drawContent(c);
                c.restoreToCount(s);
                return;
            }
            default: // slide
                s = c.save();
                c.translate(trDir * w * p, 0);
                c.drawBitmap(snap, 0, oy, bmpPaint);
                c.restoreToCount(s);
                s = c.save();
                c.translate(-trDir * w * (1 - p), 0);
                drawContent(c);
                c.restoreToCount(s);
        }
    }

    // ================================================================== geometry for others
    /** Keys of the page shown (number row first when it is shown), in drawing order. */
    public List<KeyDef> keys() { return Collections.unmodifiableList(new ArrayList<>(keys)); }

    /** Rectangles of {@link #keys()} in this view's coordinates (the full touch cell of each key). */
    public List<RectF> keyRects() {
        List<RectF> l = new ArrayList<>();
        for (RectF r : rects) l.add(new RectF(r));
        return l;
    }

    /** One keys.tsv line per key; ox/oy = this view's position on the screen. */
    void testLines(StringBuilder sb, int ox, int oy) {
        for (int i = 0; i < keys.size(); i++) {
            KeyDef k = keys.get(i);
            RectF r = rects.get(i);
            String name = k.isCmd() ? Cmd.name(k.cmd) : outOf(k);
            sb.append(clean(name)).append('\t')
                    .append(Math.round(ox + r.centerX())).append('\t').append(Math.round(oy + r.centerY())).append('\t')
                    .append(Math.round(r.width())).append('\t').append(Math.round(r.height())).append('\t')
                    .append(k.id).append('\t').append(bgs[i]).append('\t').append(fgs[i]).append('\t')
                    .append(Math.round(textPx[i])).append('\t').append(clean(icon[i] ? Cmd.name(k.cmd) : labels[i])).append('\t')
                    .append(hintShown(k) ? clean(k.hint) : "-").append('\n');
        }
    }

    static String clean(String s) { return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' '); }

    /** The rectangle of the first space key, in this view's coordinates, or null. */
    RectF spaceRect() {
        for (int i = 0; i < keys.size(); i++) if (Cmd.SPACE.equals(keys.get(i).cmd)) return new RectF(rects.get(i));
        return null;
    }

    float unitWidth() { return unitW; }

    String lensDebug() { return gestures.lensDbg; }
    float baseKey() { return base; }

    // ================================================================== touch (rules in Gestures)
    private final Gestures.Timer timer = new Gestures.Timer() {
        @Override public Object post(Runnable r, long ms) { h.postDelayed(r, ms); return r; }
        @Override public void cancel(Object token) { if (token instanceof Runnable) h.removeCallbacks((Runnable) token); }
    };

    private final Gestures.Keys gkeys = new Gestures.Keys() {
        @Override public int keyAt(float x, float y) { return KbGeom.nearest(hit, x, y); }
        @Override public void downAt(int key, float x, float y) {
            if (!smartTouch || key < 0 || key >= keys.size()) return;
            int n = keys.size();
            float[][] r = new float[n][];
            boolean[] letter = new boolean[n];
            for (int i = 0; i < n; i++) {
                RectF q = rects.get(i);
                r[i] = new float[]{q.left, q.top, q.right, q.bottom};
                KeyDef k = keys.get(i);
                letter[i] = !k.isCmd() && SmartTouch.isLetter(outOf(k));
            }
            int a = SmartTouch.neighbour(r, letter, key, x, y);
            altOf.put(key, a);
        }
        @Override public boolean contains(int key, float x, float y) { return key >= 0 && key < rects.size() && rects.get(key).contains(x, y); }
        @Override public String cmd(int key) { KeyDef k = keys.get(key); return k.isCmd() ? k.cmd : null; }
        @Override public boolean hasLongCmd(int key) { String c = keys.get(key).longCmd; return c != null && !c.isEmpty(); }
        @Override public boolean hasOwnList(int key) { return !keys.get(key).pops.isEmpty(); }
        @Override public float rowTop(int key) { return rowTops[Math.min(rowIdx.get(key), rowTops.length - 1)]; }
        @Override public float[] span(int key) {
            if (key < 0 || key >= rects.size()) return null;
            RectF r = rects.get(key);
            return new float[]{r.left, r.right};
        }
    };

    private final Gestures.Out gout = new Gestures.Out() {
        @Override public void press(int key) {
            KeyDef k = keys.get(key);
            invalidate();
            listener.onPress(k);
            if (previewOn && popups != null && !k.isCmd() && !labels[key].isEmpty())
                popups.showPreview(labels[key], toOverlay(rects.get(key)), textPx[key],
                        look.themed() ? own[key] : bgs[key], look.themed() && own[key] == 0 ? look.popupText : fgs[key]);
        }

        @Override public void release(int key) {
            if (popups != null) popups.hidePreview();
            invalidate();
        }

        @Override public void tap(int key) {
            KeyDef k = keys.get(key);
            if (k.isCmd()) listener.onCommand(k, k.cmd, false);
            else {
                String o = outOf(k);
                Integer a = altOf.remove(key);
                if (o.isEmpty()) return;
                if (a != null && a >= 0 && a < keys.size()) listener.onTextAlt(k, o, outOf(keys.get(a)));
                else listener.onText(k, o);
            }
        }

        @Override public void command(int key, String cmd) { listener.onCommand(keys.get(key), cmd, false); }

        @Override public void longCmd(int key) { KeyDef k = keys.get(key); listener.onCommand(k, k.longCmd, true); }

        @Override public boolean openPopup(int key) {
            if (popups == null) return false;
            KeyDef k = keys.get(key);
            List<String> ch = choicesFor(k);
            if (ch.isEmpty()) return false;
            popups.hidePreview();
            popupKey = key;
            RectF r = toOverlay(rects.get(key));
            popups.showPopup(ch, r, Math.max(look.dp(34), unitW * 0.95f), Math.min(r.height(), base * 1.05f), base * 0.42f);
            listener.onPress(null);
            return true;
        }

        @Override public void trackPopup(float x, float y) {
            if (popups == null) return;
            float[] o = overlayOffset();
            popups.track(x + o[0], y + o[1]);
        }

        @Override public void closePopup(boolean commit) {
            if (popups == null) return;
            String s = commit ? popups.chosen() : null;
            popups.hidePopup();
            if (s != null && popupKey >= 0 && popupKey < keys.size()) listener.onText(keys.get(popupKey), s);
            popupKey = -1;
        }

        @Override public void swipe(int dir) { listener.onSpaceSwipe(dir); }
        @Override public void lensStart() { listener.onLensStart(); }
        @Override public void lensMove(int steps, boolean words) { listener.onLensMove(steps, words); }
        @Override public void lensEnd() { listener.onLensEnd(); }
        @Override public int lensRoom(int dir) { return listener.onLensRoom(dir); }
        @Override public void changed() { invalidate(); listener.onVisualChange(); }
    };

    private int popupKey = -1;
    private final Gestures gestures = new Gestures(gkeys, gout, timer);
    String lastSpace() { return gestures.lastSpace; }

    String lastUp() { return gestures.lastUp; }

    int downs;

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) downs++;
        if (!interactive || listener == null) return false;
        gestures.longMs = longMs;
        gestures.unitW = unitW;
        gestures.width = getWidth();
        gestures.lensOn = lensOn;
        gestures.lensSpeed = lensSpeed;
        gestures.swipeOn = swipeOn;
        gestures.evTime = e.getEventTime();
        if (gestures.clock == null) gestures.clock = android.os.SystemClock::uptimeMillis;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                gestures.firstDown();
                // fallthrough
            case MotionEvent.ACTION_POINTER_DOWN: {
                int i = e.getActionIndex();
                gestures.down(e.getPointerId(i), e.getX(i), e.getY(i));
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                // a busy frame batches moves: hand them over one by one with their own times (a quick swipe stays a swipe)
                for (int h = 0; h < e.getHistorySize(); h++) {
                    gestures.evTime = e.getHistoricalEventTime(h);
                    for (int i = 0; i < e.getPointerCount(); i++)
                        gestures.move(e.getPointerId(i), e.getHistoricalX(i, h), e.getHistoricalY(i, h));
                }
                gestures.evTime = e.getEventTime();
                for (int i = 0; i < e.getPointerCount(); i++) gestures.move(e.getPointerId(i), e.getX(i), e.getY(i));
                return true;
            case MotionEvent.ACTION_POINTER_UP: {
                int i = e.getActionIndex();
                gestures.up(e.getPointerId(i), e.getX(i), e.getY(i));
                return true;
            }
            case MotionEvent.ACTION_UP: {
                int i = e.getActionIndex();
                gestures.up(e.getPointerId(i), e.getX(i), e.getY(i));
                gestures.cancelAll();
                gestures.allUp();
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                gestures.cancelAll();
                gestures.allUp();
                invalidate();
                return true;
            default:
                return true;
        }
    }

    /** The small corner symbol shows when the key has one (and no long-press command), by the key's own choice
     *  (KeyDef.hintShow: always / never) or else the setting «إظهار الرموز على الحروف». */
    boolean hintShown(KeyDef k) {
        if (k.hint == null || k.hint.isEmpty() || (k.longCmd != null && !k.longCmd.isEmpty())) return false;
        if (k.hintShow == KeyDef.HINT_ALWAYS) return true;
        if (k.hintShow == KeyDef.HINT_NEVER) return false;
        return hints;
    }

    /** Choices of a long-press list: tashkeel's harakat (+ its own list), else corner symbol + list (shifted on English).
     *  A hidden corner symbol still comes first in the list (his case: «الرمز يقعد يخدم بالضغط المطوّل حتى لو مخفي»). */
    List<String> choicesFor(KeyDef k) {
        List<String> l;
        if (Cmd.TASHKEEL.equals(k.cmd)) {
            l = new ArrayList<>(Arrays.asList(HARAKAT.split(" ")));
            for (String s : k.pops) if (s != null && !s.isEmpty() && !l.contains(s)) l.add(s);
        } else l = k.popChoices(true);
        if (shifted() && !k.isCmd()) { List<String> u = new ArrayList<>(); for (String s : l) u.add(s.toUpperCase(Locale.ROOT)); l = u; }
        return l;
    }

    /** Drops every finger without typing (field change, panel opened, settings reload); the rest of that touch is ignored. */
    void cancelAll() {
        gestures.cancelAll();
        if (popups != null) { popups.hidePreview(); popups.hidePopup(); }
        popupKey = -1;
        invalidate();
    }

    @Override protected void onDetachedFromWindow() { cancelAll(); gestures.allUp(); super.onDetachedFromWindow(); }

    // ================================================================== overlay coordinates
    private final int[] l1 = new int[2], l2 = new int[2];

    private float[] overlayOffset() {
        if (popups == null) return new float[]{0, 0};
        getLocationInWindow(l1);
        popups.getLocationInWindow(l2);
        return new float[]{l1[0] - l2[0], l1[1] - l2[1]};
    }

    RectF toOverlay(RectF r) {
        float[] o = overlayOffset();
        RectF q = new RectF(r);
        q.offset(o[0], o[1]);
        return q;
    }
}
