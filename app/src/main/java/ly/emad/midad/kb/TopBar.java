package ly.emad.midad.kb;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import ly.emad.midad.theme.KTheme;
import ly.emad.midad.tools.Tools;

/** The 46 dp bar above the keys: suggestions ⇄ toolbar ⇄ panel header (spec §3). Drawn by hand, no allocation in onDraw. Owner: surface. */
public final class TopBar extends View {
    public static final int TOOLS = 0, SUGG = 1, PANEL = 2, HANDLE = 3;
    public static final int CHIP_SMS = 0, CHIP_CLIP = 1, CHIP_UNDO = 2;

    public interface Listener {
        void onSuggestion(Sug s);
        void onSuggestionLong(Sug s);
        void onTool(String id);
        void onMore();
        void onChip(int which);
        void onChipClose(int which);
        /** A smart action chip next to the copied-text chip (index into the actions given to setClipActions). */
        void onClipAction(int index);
        void onPanelBack();
        void onToolsReordered(List<String> ids);
        void onToolRemoved(String id);
        void onShowBar();
        void onBarPress();
    }

    /** One suggestion slot. */
    public static final class Sug {
        public String word, shown, tool;
        public boolean highlight, typed, emoji;
        /** label: drawn instead of word (long texts); phrase: a shortcut phrase or named text (not learned);
         *  replaceBefore: characters before the composing word that the pick replaces; aiFix: the AI check offer. */
        public String label;
        public boolean phrase, aiFix;
        public int replaceBefore;
        float w;
        final RectF r = new RectF();
        public Sug(String word) { this.word = word; this.shown = word; }
    }

    public Listener listener;
    private KTheme theme = new KTheme();
    private final float d;
    private float size = 1f;
    private boolean rtl, borders = true, animate = true, emojiButton = true;
    private int shape;
    private int mode = TOOLS, prevMode = TOOLS;
    private long modeT;
    private boolean gridOpen;
    private int count; // suggestion_count pref
    private float sugScale = 1f;
    private boolean quotes = true, contrast = true;
    private int sugColor, sugHiColor, txtCol, hiCol;

    private final List<Sug> sugs = new ArrayList<>();
    private final List<String> tools = new ArrayList<>();
    private final RectF[] toolR = new RectF[64];
    private final Set<String> selected = new HashSet<>();
    private final RectF gridR = new RectF(), emojiR = new RectF(), backR = new RectF(), undoR = new RectF();
    private final RectF[] chipR = {new RectF(), new RectF(), new RectF(), new RectF()};
    private final RectF[] chipX = {new RectF(), new RectF(), new RectF(), new RectF()};
    private String[] actLabels = new String[0], actIcons = new String[0];
    private String smsCode, clipText, panelTitle;
    /** «عرض آخر نص منسوخ: كامل» — the copied-text chip takes the whole bar (like Gboard); its × brings the tools back. Set by Keyboard. */
    public boolean clipFull;
    private final String[] chipShown = new String[4];
    private boolean undo;
    private float sugL, sugR, sugContent, sugScroll, toolL, toolR0, toolContent, toolScroll;
    private boolean sugScrolls;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private Typeface regular = Typeface.DEFAULT, semi = Typeface.DEFAULT_BOLD;
    private final RectF tmp = new RectF();

    // touch
    private final Handler h = new Handler(Looper.getMainLooper());
    private final int slop;
    private float downX, downY, lastX;
    private boolean scrolling, longFired, dragging, pressedValid;
    private int downArea; // 0 none 1 sugg 2 tool 3 grid 4 chip0 5 chip1 6 back 7 emoji 8 undo 9 chipclose0 10 chipclose1 11 handle
    private int downIndex = -1, dragIndex = -1;
    private float dragX;
    private final Runnable longPress = this::onLongPress;

    public TopBar(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        for (int i = 0; i < toolR.length; i++) toolR[i] = new RectF();
        tp.setTextAlign(Paint.Align.LEFT);
        try { semi = Typeface.create(Typeface.DEFAULT, 600, false); regular = Typeface.create(Typeface.DEFAULT, 400, false); } catch (Throwable ignored) { }
        rtl = TextUtils.getLayoutDirectionFromLocale(Locale.getDefault()) == View.LAYOUT_DIRECTION_RTL;
        setHapticFeedbackEnabled(false);
        setSoundEffectsEnabled(false);
    }

    // ================================================================= config
    public void configure(KTheme t, float sizePct, boolean mirror, boolean borders, int shape, boolean animate, int count, float sugScale,
                          boolean quotes, boolean contrast, int sugColor, int sugHiColor, boolean emojiButton) {
        theme = t;
        size = sizePct;
        rtl = (TextUtils.getLayoutDirectionFromLocale(Locale.getDefault()) == View.LAYOUT_DIRECTION_RTL) ^ mirror;
        this.borders = borders; this.shape = shape; this.animate = animate; this.count = count; this.sugScale = sugScale;
        this.quotes = quotes; this.contrast = contrast; this.sugColor = sugColor; this.sugHiColor = sugHiColor; this.emojiButton = emojiButton;
        int bg = theme.bg;
        txtCol = sugColor != 0 ? sugColor : theme.text;
        hiCol = sugHiColor != 0 ? sugHiColor : theme.accent;
        if (contrast) { txtCol = Contrast.ensure(txtCol, bg, 4.5); hiCol = Contrast.ensure(hiCol, bg, 4.5); }
        relayout();
    }

    public int barHeight() { return Math.round(46 * d * size); }

    public void setMode(int m) {
        if (m == mode) return;
        prevMode = mode;
        mode = m;
        modeT = animate ? SystemClock.uptimeMillis() : 0;
        relayout();
    }

    public int mode() { return mode; }

    public void setSuggestions(List<Sug> l) {
        sugs.clear();
        sugs.addAll(l);
        sugScroll = 0;
        relayout();
    }

    public List<Sug> suggestions() { return sugs; }

    public void setTools(List<String> ids, Set<String> on) {
        tools.clear();
        for (String id : ids) if (tools.size() < toolR.length) tools.add(id);
        selected.clear();
        if (on != null) selected.addAll(on);
        relayout();
    }

    public void setGridOpen(boolean open) { gridOpen = open; invalidate(); }

    public void setChips(String sms, String clip, boolean undo) {
        this.smsCode = sms;
        this.clipText = clip == null ? null : clip.replace('\n', ' ');
        if (this.clipText != null && this.clipText.length() > 400) this.clipText = this.clipText.substring(0, 400);
        this.undo = undo;
        relayout();
    }

    /** Smart actions for the copied text (call, open link, unlock a secret message…), at most two, shown after the clip chip. */
    public void setClipActions(String[] labels, String[] icons) {
        actLabels = labels == null ? new String[0] : labels;
        actIcons = icons == null ? new String[0] : icons;
        relayout();
    }

    public void setPanelTitle(String t) { panelTitle = t; invalidate(); }

    @Override protected void onSizeChanged(int w, int hh, int ow, int oh) { relayout(); }

    // ================================================================= layout
    private void relayout() {
        float W = getWidth(), H = getHeight();
        if (W <= 0) { invalidate(); return; }
        float cy = H / 2f;
        float btnW = 46 * d * size, btnH = 36 * d * size;
        // grid (more tools) button: a 46 dp slot flush with the start edge, shown in the toolbar and next to the suggestions
        float gx = rtl ? W - btnW : 0;
        gridR.set(gx, cy - btnH / 2, gx + btnW, cy + btnH / 2);
        float start = btnW; // used width at start side
        float end = 0;
        // panel back button at the end side
        float bs = 40 * d;
        float bx = rtl ? 6 * d : W - 6 * d - bs;
        backR.set(bx, cy - bs / 2, bx + bs, cy + bs / 2);
        // emoji button (suggestions mode): a 46 dp slot flush with the end edge
        float ex = rtl ? 0 : W - btnW;
        emojiR.set(ex, cy - btnH / 2, ex + btnW, cy + btnH / 2);

        // ---- tools mode: [grid][undo][chips][tools...]
        float cur = start;
        if (undo) { place(undoR, cur, btnW, btnH, W, cy); cur += btnW; } else undoR.setEmpty();
        int acts = clipText == null ? 0 : Math.min(2, actLabels.length);
        int chips = (smsCode != null ? 1 : 0) + (clipText != null ? 1 : 0) + acts;
        float availAll = W - cur - 4 * d;
        int ci = 0;
        tp.setTextSize(13 * d * Math.min(1.1f, size));
        tp.setTypeface(regular);
        String[] texts = {smsCode != null ? "من الرسائل: " + smsCode : null, clipText, acts > 0 ? actLabels[0] : null, acts > 1 ? actLabels[1] : null};
        for (int i = 0; i < 4; i++) {
            chipR[i].setEmpty(); chipX[i].setEmpty(); chipShown[i] = null;
            if (texts[i] == null) continue;
            float maxW = i >= 2 ? availAll * 0.3f : chips >= 2 ? availAll * 0.34f : availAll * 0.5f;
            float needed = 10 * d + 16 * d + 6 * d + tp.measureText(texts[i]) + 10 * d;
            float cw = Math.min(maxW, needed);
            if (i == 1 && clipFull) cw = Math.max(cw, availAll - (smsCode != null ? availAll * 0.34f + 6 * d : 0) - acts * (availAll * 0.22f + 6 * d) - 6 * d);
            if (i >= 2 && clipFull) cw = Math.min(needed, availAll * 0.22f);
            float chH = Math.max(30 * d, 36 * d * size);
            place(chipR[i], cur + 3 * d, cw, chH, W, cy);
            chipShown[i] = TextUtils.ellipsize(texts[i], tp, cw - 42 * d, TextUtils.TruncateAt.END).toString();
            cur += cw + 6 * d;
            ci++;
        }
        if (clipFull && clipText != null) cur = W; // the clip owns the bar: no tool buttons until its × is pressed
        toolL = rtl ? 0 : cur;
        toolR0 = rtl ? W - cur : W;
        float avail = toolR0 - toolL;
        int n = tools.size();
        float slotW = n == 0 ? 0 : Math.max(avail / n, 42 * d);
        if (chips == 0 && n > 0) slotW = Math.max(Math.min(avail / n, btnW * 1.6f), 42 * d);
        toolContent = slotW * n;
        if (toolContent <= avail) toolScroll = 0;
        else toolScroll = Math.min(toolScroll, toolContent - avail);
        for (int i = 0; i < n; i++) {
            float a = i * slotW;
            float l = rtl ? toolR0 - a - slotW : toolL + a;
            if (chips == 0 && toolContent < avail) {
                // evenly distribute across the strip
                float sp = avail / n;
                a = i * sp + (sp - slotW) / 2;
                l = rtl ? toolR0 - a - slotW : toolL + a;
            }
            toolR[i].set(l, cy - btnH / 2, l + slotW, cy + btnH / 2);
        }

        // ---- suggestions
        // suggestions sit between the grid button (start) and the emoji button (end)
        float sl = rtl ? (emojiButton ? emojiR.right : 0) : gridR.right;
        float sr = rtl ? gridR.left : (emojiButton ? emojiR.left : W);
        sugL = sl; sugR = sr;
        float fs = Math.min((count > 3 ? 14 : 16) * getResources().getDisplayMetrics().scaledDensity, 0.68f * H) * sugScale;
        tp.setTextSize(fs);
        float minSlot = Math.max(2.8f * fs, 42 * d);
        float sw = sr - sl;
        for (Sug s : sugs) {
            s.shown = s.label != null ? s.label : s.typed && quotes ? "«" + s.word + "»" : s.word;
            tp.setTypeface(s.highlight ? semi : regular);
            // scrolling row: each chip wraps its text with 12 dp each side, at least 56 dp, and a 1 dp divider before it
            s.w = Math.min(sw, Math.max(Math.min(56 * d, sw), tp.measureText(s.shown) + 24 * d + (s.tool != null ? 22 * d : 0)));
        }
        if (count > 0 && !sugs.isEmpty() && sw >= minSlot * Math.min(count, sugs.size())) {
            // fixed N slots, best in the centre
            int N = Math.min(count, sugs.size());
            float weights = 0;
            for (int i = 0; i < N; i++) weights += sugs.get(i).typed || sugs.get(i).highlight ? 1.5f : 1f;
            Sug[] order = centreOrder(N);
            float x = 0;
            for (Sug s : order) {
                float w = sw * ((s.typed || s.highlight ? 1.5f : 1f) / weights);
                s.r.set(rtl ? sr - x - w : sl + x, 0, rtl ? sr - x : sl + x + w, H);
                x += w;
            }
            for (int i = N; i < sugs.size(); i++) sugs.get(i).r.setEmpty();
            sugContent = sw; sugScrolls = false;
        } else {
            // packed from the start side (not stretched), like a scrolling row
            float x = 0;
            boolean first = true;
            for (Sug s : sugs) {
                if (!first) x += d; // divider
                first = false;
                float w = s.w;
                s.r.set(rtl ? sr - x - w : sl + x, 0, rtl ? sr - x : sl + x + w, H);
                x += w;
            }
            sugContent = x;
            sugScrolls = x > sw + 0.5f;
        }
        invalidate();
    }

    /** Order for a fixed count: [... 4th, 2nd, 0th(centre), 1st, 3rd ...] left to right. */
    private Sug[] centreOrder(int n) {
        Sug[] o = new Sug[n];
        int mid = n / 2;
        o[mid] = sugs.get(0);
        int left = mid - 1, right = mid + 1;
        for (int i = 1; i < n; i++) {
            if (i % 2 == 1) { if (right < n) o[right++] = sugs.get(i); else o[left--] = sugs.get(i); }
            else { if (left >= 0) o[left--] = sugs.get(i); else o[right++] = sugs.get(i); }
        }
        return o;
    }

    private void place(RectF r, float startOffset, float w, float hh, float W, float cy) {
        float l = rtl ? W - startOffset - w : startOffset;
        r.set(l, cy - hh / 2, l + w, cy + hh / 2);
    }

    private float sx(float x, boolean tool) {
        // apply scroll: content moves toward the end side as scroll grows
        float s = tool ? toolScroll : sugScroll;
        return rtl ? x + s : x - s;
    }

    // ================================================================= draw
    @Override protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        float t = modeT == 0 ? 1f : Math.min(1f, (now - modeT) / 150f);
        if (t < 1f) {
            int s = c.saveLayerAlpha(0, 0, getWidth(), getHeight(), (int) (255 * (1 - t)));
            drawMode(c, prevMode);
            c.restoreToCount(s);
            s = c.saveLayerAlpha(0, 0, getWidth(), getHeight(), (int) (255 * t));
            drawMode(c, mode);
            c.restoreToCount(s);
            postInvalidateOnAnimation();
        } else drawMode(c, mode);
    }

    private void drawMode(Canvas c, int m) {
        switch (m) {
            case SUGG: drawSugg(c); break;
            case PANEL: drawPanel(c); break;
            case HANDLE: drawHandle(c); break;
            default: drawTools(c);
        }
    }

    private void drawHandle(Canvas c) {
        fill.setColor(theme.hint);
        fill.setAlpha(140);
        float w = 36 * d, hh = 4 * d;
        tmp.set(getWidth() / 2f - w / 2, getHeight() / 2f - hh / 2, getWidth() / 2f + w / 2, getHeight() / 2f + hh / 2);
        c.drawRoundRect(tmp, hh / 2, hh / 2, fill);
    }

    private void toolBody(Canvas c, RectF r, boolean on, boolean pressed) {
        float sc = pressed ? 0.9f : 1f;
        tmp.set(r);
        tmp.inset(2.5f * d * size, 0);
        if (sc != 1f) { float cx = tmp.centerX(), cy = tmp.centerY(), w = tmp.width() * sc / 2, hh = tmp.height() * sc / 2; tmp.set(cx - w, cy - hh, cx + w, cy + hh); }
        if (on) {
            fill.setColor(theme.selected);
            float rad = shape == 2 ? 8 * d : tmp.height() / 2;
            if (shape == 1) { float rr = tmp.height() / 2; c.drawCircle(tmp.centerX(), tmp.centerY(), rr, fill); }
            else c.drawRoundRect(tmp, rad, rad, fill);
            return;
        }
        if (theme.ios || !borders) return;
        if (shape == 0) theme.drawKey(getContext(), c, tmp, KTheme.ROLE_FN, pressed ? 1f : 0f, -1, 0);
        else {
            fill.setColor(theme.keyFn);
            if (shape == 1) c.drawCircle(tmp.centerX(), tmp.centerY(), tmp.height() / 2, fill);
            else c.drawRoundRect(tmp, 6 * d, 6 * d, fill);
        }
    }

    private void drawTools(Canvas c) {
        float is = 21 * d * size;
        boolean pressed = downArea == 3 && pressedValid;
        toolBody(c, gridR, gridOpen, pressed);
        Icons.draw(c, Icons.GRID, gridR.centerX(), gridR.centerY(), is, gridOpen ? theme.accentText : theme.toolbarIcon);
        if (!undoR.isEmpty()) {
            toolBody(c, undoR, false, downArea == 8 && pressedValid);
            Icons.draw(c, Icons.UNDO, undoR.centerX(), undoR.centerY(), is, theme.toolbarIcon);
        }
        for (int i = 0; i < 4; i++) {
            if (chipR[i].isEmpty() || chipShown[i] == null) continue;
            RectF r = chipR[i];
            fill.setColor(i >= 2 ? (theme.accent & 0x00FFFFFF) | 0x33000000 : theme.key);
            c.drawRoundRect(r, r.height() / 2, r.height() / 2, fill);
            float ix = rtl ? r.right - 10 * d - 8 * d : r.left + 10 * d + 8 * d;
            if (i >= 2) Tools.drawIcon(c, i - 2 < actIcons.length ? actIcons[i - 2] : "link", ix, r.centerY(), 16 * d, theme.text);
            else Icons.draw(c, i == 0 ? Icons.SMS : Icons.PASTE, ix, r.centerY(), 16 * d, theme.text);
            tp.setTypeface(regular);
            tp.setTextSize(13 * d * Math.min(1.1f, size));
            tp.setColor(theme.text);
            float tw = tp.measureText(chipShown[i]);
            float tx = rtl ? ix - 8 * d - 6 * d - tw : ix + 8 * d + 6 * d;
            c.drawText(chipShown[i], tx, r.centerY() - (tp.ascent() + tp.descent()) / 2, tp);
        }
        c.save();
        c.clipRect(toolL, 0, toolR0, getHeight());
        float is2 = 21 * d * size;
        for (int i = 0; i < tools.size(); i++) {
            if (i == dragIndex && dragging) continue;
            RectF r = toolR[i];
            float off = rtl ? toolScroll : -toolScroll;
            tmp.set(r); tmp.offset(off, 0);
            boolean on = selected.contains(tools.get(i));
            toolBody(c, tmp, on, downArea == 2 && downIndex == i && pressedValid);
            Tools.drawIcon(c, tools.get(i), tmp.centerX(), tmp.centerY(), is2, on ? theme.accentText : theme.toolbarIcon);
        }
        c.restore();
        if (dragging && dragIndex >= 0 && dragIndex < tools.size()) {
            RectF r = toolR[dragIndex];
            float w = r.width();
            tmp.set(dragX - w / 2, r.top, dragX + w / 2, r.bottom);
            fill.setColor(theme.key);
            fill.setAlpha(230);
            c.drawRoundRect(tmp, tmp.height() / 2, tmp.height() / 2, fill);
            fill.setAlpha(255);
            Tools.drawIcon(c, tools.get(dragIndex), tmp.centerX(), tmp.centerY(), is2 * 1.1f, theme.toolbarIcon);
        }
    }

    private void drawSugg(Canvas c) {
        float H = getHeight();
        c.save();
        c.clipRect(sugL, 0, sugR, H);
        float off = sugScrolls ? (rtl ? sugScroll : -sugScroll) : 0;
        int n = sugs.size();
        Sug last = null;
        for (int i = 0; i < n; i++) {
            Sug s = sugs.get(i);
            if (s.r.isEmpty()) continue;
            tmp.set(s.r); tmp.offset(off, 0);
            if (tmp.right < sugL - 1 || tmp.left > sugR + 1) continue;
            if (downArea == 1 && downIndex == i && pressedValid) {
                fill.setColor(theme.keyPressed);
                fill.setAlpha(110);
                tmp.inset(2 * d, 5 * d);
                c.drawRoundRect(tmp, 8 * d, 8 * d, fill);
                tmp.set(s.r); tmp.offset(off, 0);
            }
            tp.setTypeface(s.highlight ? semi : regular);
            tp.setColor(s.highlight ? hiCol : txtCol);
            float fs = Math.min((count > 3 ? 14 : 16) * getResources().getDisplayMetrics().scaledDensity, 0.68f * H) * sugScale;
            tp.setTextSize(fs);
            float avail = tmp.width() - 8 * d - (s.tool != null ? 22 * d : 0);
            String shown = s.shown;
            float tw = tp.measureText(shown);
            float scale = 1f;
            if (tw > avail && avail > 0) { scale = Math.max(0.6f, avail / tw); tp.setTextSize(fs * scale); tw = tp.measureText(shown); }
            float cx = tmp.centerX();
            if (s.tool != null) {
                float total = tw + 22 * d;
                float ix = rtl ? cx + total / 2 - 9 * d : cx - total / 2 + 9 * d;
                Tools.drawIcon(c, s.tool, ix, H / 2, 18 * d, hiCol);
                cx = rtl ? cx - 11 * d : cx + 11 * d;
            }
            if (tw > avail) {
                c.save(); c.clipRect(tmp.left + 4 * d, 0, tmp.right - 4 * d, H);
                c.drawText(shown, cx - tw / 2, H / 2 - (tp.ascent() + tp.descent()) / 2, tp);
                c.restore();
            } else c.drawText(shown, cx - tw / 2, H / 2 - (tp.ascent() + tp.descent()) / 2, tp);
            if (last != null) {
                // 1 × 20 dp divider, hint colour at 25 %, in the 1 dp gap before this chip (fixed slots: on the shared edge)
                float sx = sugScrolls || count == 0 ? (rtl ? tmp.right + 0.5f * d : tmp.left - 0.5f * d) : (rtl ? tmp.right : tmp.left);
                fill.setColor(theme.hint);
                fill.setAlpha(64);
                c.drawRect(sx - 0.5f * d, H / 2 - 10 * d, sx + 0.5f * d, H / 2 + 10 * d, fill);
            }
            last = s;
        }
        c.restore();
        if (emojiButton) {
            toolBody(c, emojiR, false, downArea == 7 && pressedValid);
            Icons.draw(c, Icons.EMOJI_FILL, emojiR.centerX(), emojiR.centerY(), 21 * d * size, theme.toolbarIcon);
        }
        toolBody(c, gridR, gridOpen, downArea == 3 && pressedValid);
        Icons.draw(c, Icons.GRID, gridR.centerX(), gridR.centerY(), 21 * d * size, gridOpen ? theme.accentText : theme.toolbarIcon);
    }

    private void drawPanel(Canvas c) {
        float H = getHeight();
        fill.setColor(theme.key);
        if (downArea == 6 && pressedValid) fill.setColor(theme.keyPressed);
        c.drawCircle(backR.centerX(), backR.centerY(), backR.width() / 2, fill);
        Icons.draw(c, Icons.KEYBOARD, backR.centerX(), backR.centerY(), 21 * d, theme.text);
        if (panelTitle != null) {
            tp.setTypeface(semi);
            tp.setTextSize(15 * getResources().getDisplayMetrics().scaledDensity);
            tp.setColor(theme.text);
            float tw = tp.measureText(panelTitle);
            float x = rtl ? getWidth() - 16 * d - tw : 16 * d;
            c.drawText(panelTitle, x, H / 2 - (tp.ascent() + tp.descent()) / 2, tp);
        }
    }

    // ================================================================= touch
    private int hit(float x, float y, int[] idx) {
        idx[0] = -1;
        switch (mode) {
            case HANDLE: return 11;
            case PANEL: return expand(backR, 8 * d, x, y) ? 6 : 0;
            case SUGG: {
                if (emojiButton && emojiR.contains(x, y)) return 7;
                if (expand(gridR, 0, x, y) && (rtl ? x >= sugR : x <= sugL)) return 3;
                float off = sugScrolls ? (rtl ? sugScroll : -sugScroll) : 0;
                for (int i = 0; i < sugs.size(); i++) {
                    RectF r = sugs.get(i).r;
                    if (!r.isEmpty() && x >= r.left + off && x < r.right + off) { idx[0] = i; return 1; }
                }
                return 0;
            }
            default: {
                if (expand(gridR, 2 * d, x, y)) return 3;
                if (!undoR.isEmpty() && expand(undoR, 2 * d, x, y)) return 8;
                for (int i = 0; i < 2; i++) if (!chipR[i].isEmpty() && chipR[i].contains(x, y)) return 4 + i;
                for (int i = 2; i < 4; i++) if (!chipR[i].isEmpty() && chipR[i].contains(x, y)) return 10 + i;
                if (x >= toolL && x <= toolR0) {
                    float off = rtl ? toolScroll : -toolScroll;
                    for (int i = 0; i < tools.size(); i++) {
                        RectF r = toolR[i];
                        if (x >= r.left + off && x < r.right + off) { idx[0] = i; return 2; }
                    }
                }
                return 0;
            }
        }
    }

    private static boolean expand(RectF r, float e, float x, float y) { return x >= r.left - e && x <= r.right + e && y >= r.top - e * 3 && y <= r.bottom + e * 3; }

    private final int[] idxOut = new int[1];

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = lastX = x; downY = y;
                scrolling = longFired = dragging = false;
                downArea = hit(x, y, idxOut);
                downIndex = idxOut[0];
                pressedValid = downArea != 0;
                if (downArea != 0 && listener != null) listener.onBarPress();
                h.postDelayed(longPress, 400);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = x - lastX;
                if (dragging) {
                    dragX = x;
                    int target = indexAtX(x);
                    if (target >= 0 && target != dragIndex) { tools.add(target, tools.remove(dragIndex)); dragIndex = target; }
                    invalidate();
                    return true;
                }
                if (!scrolling && Math.abs(x - downX) > slop) {
                    boolean canSug = mode == SUGG && sugScrolls, canTool = mode == TOOLS && toolContent > toolR0 - toolL + 1 && downArea == 2;
                    if (canSug || canTool) { scrolling = true; h.removeCallbacks(longPress); pressedValid = false; }
                    else if (Math.abs(x - downX) > slop * 3) { pressedValid = false; h.removeCallbacks(longPress); }
                }
                if (Math.abs(y - downY) > slop * 2 && !scrolling) {
                    if (mode == HANDLE && y - downY > slop * 2 && listener != null) { h.removeCallbacks(longPress); listener.onShowBar(); downArea = 0; }
                    pressedValid = false; h.removeCallbacks(longPress);
                }
                if (scrolling) {
                    float sign = rtl ? 1 : -1;
                    if (mode == SUGG) sugScroll = clamp(sugScroll + sign * dx, 0, Math.max(0, sugContent - (sugR - sugL)));
                    else toolScroll = clamp(toolScroll + sign * dx, 0, Math.max(0, toolContent - (toolR0 - toolL)));
                    invalidate();
                }
                lastX = x;
                return true;
            }
            case MotionEvent.ACTION_UP: {
                h.removeCallbacks(longPress);
                if (dragging) {
                    dragging = false;
                    if (y > getHeight() + getHeight() * 0.8f && dragIndex >= 0 && dragIndex < tools.size()) {
                        String id = tools.remove(dragIndex);
                        if (listener != null) listener.onToolRemoved(id);
                    } else if (listener != null) listener.onToolsReordered(new ArrayList<>(tools));
                    dragIndex = -1;
                    relayout();
                    downArea = 0;
                    return true;
                }
                boolean click = pressedValid && !scrolling && !longFired;
                int area = downArea, idx = downIndex;
                downArea = 0;
                invalidate();
                if (!click || listener == null) return true;
                int now = hit(x, y, idxOut);
                if (now != area || idxOut[0] != idx) return true;
                switch (area) {
                    case 1: if (idx >= 0 && idx < sugs.size()) listener.onSuggestion(sugs.get(idx)); break;
                    case 2: if (idx >= 0 && idx < tools.size()) listener.onTool(tools.get(idx)); break;
                    case 3: listener.onMore(); break;
                    case 4: listener.onChip(CHIP_SMS); break;
                    case 5: listener.onChip(CHIP_CLIP); break;
                    case 6: listener.onPanelBack(); break;
                    case 7: listener.onTool("emoji"); break;
                    case 8: listener.onChip(CHIP_UNDO); break;
                    case 11: listener.onShowBar(); break;
                    case 12: case 13: listener.onClipAction(area - 12); break;
                    default:
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                h.removeCallbacks(longPress);
                dragging = false; dragIndex = -1; downArea = 0;
                relayout();
                return true;
            default:
                return true;
        }
    }

    private int indexAtX(float x) {
        float off = rtl ? toolScroll : -toolScroll;
        for (int i = 0; i < tools.size(); i++) { RectF r = toolR[i]; if (x >= r.left + off && x < r.right + off) return i; }
        return -1;
    }

    private void onLongPress() {
        if (!pressedValid || listener == null) return;
        if (downArea == 2 && downIndex >= 0) {
            longFired = true; dragging = true; dragIndex = downIndex; dragX = downX; invalidate();
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        } else if (downArea == 1 && downIndex >= 0 && downIndex < sugs.size()) {
            longFired = true; listener.onSuggestionLong(sugs.get(downIndex));
        } else if (downArea == 4 || downArea == 5) {
            longFired = true; listener.onChipClose(downArea - 4);
        }
        invalidate();
    }

    private static float clamp(float v, float a, float b) { return Math.max(a, Math.min(b, v)); }

    /** Visible suggestion / tool centres in screen px, for tests. */
    public void appendState(StringBuilder b) {
        int[] loc = new int[2];
        getLocationOnScreen(loc);
        if (mode == SUGG) {
            float off = sugScrolls ? (rtl ? sugScroll : -sugScroll) : 0;
            for (Sug s : sugs) {
                if (s.r.isEmpty()) continue;
                float cx = s.r.centerX() + off;
                if (cx < sugL || cx > sugR) continue;
                b.append("sug\t").append((s.label != null ? s.label : s.word).replace('\n', ' ').replace('\t', ' ')).append('\t').append(Math.round(loc[0] + cx)).append('\t').append(Math.round(loc[1] + s.r.centerY())).append('\n');
            }
            b.append("tool\tmore\t").append(Math.round(loc[0] + gridR.centerX())).append('\t').append(Math.round(loc[1] + gridR.centerY())).append('\n');
            if (emojiButton) b.append("tool\temoji\t").append(Math.round(loc[0] + emojiR.centerX())).append('\t').append(Math.round(loc[1] + emojiR.centerY())).append('\n');
        } else if (mode == TOOLS) {
            b.append("tool\tmore\t").append(Math.round(loc[0] + gridR.centerX())).append('\t').append(Math.round(loc[1] + gridR.centerY())).append('\n');
            float off = rtl ? toolScroll : -toolScroll;
            for (int i = 0; i < tools.size(); i++) {
                float cx = toolR[i].centerX() + off;
                if (cx < toolL || cx > toolR0) continue;
                b.append("tool\t").append(tools.get(i)).append('\t').append(Math.round(loc[0] + cx)).append('\t').append(Math.round(loc[1] + toolR[i].centerY())).append('\n');
            }
            for (int i = 0; i < 4; i++) if (!chipR[i].isEmpty())
                b.append("chip\t").append(i == 0 ? "sms" : i == 1 ? "clip" : "action" + (i - 1)).append('\t').append(Math.round(loc[0] + chipR[i].centerX())).append('\t').append(Math.round(loc[1] + chipR[i].centerY())).append('\n');
        } else if (mode == PANEL) {
            b.append("tool\tkeyboard\t").append(Math.round(loc[0] + backR.centerX())).append('\t').append(Math.round(loc[1] + backR.centerY())).append('\n');
        }
    }
}
