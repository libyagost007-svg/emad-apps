package ly.emad.midad.kb;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.text.Suggester;

/** The bar above the keys (3.1.1, like the Samsung keyboard he sent: «نبي زيهم»).
 *  Words: up to sug_count cells, the first on the right for Arabic, on the left for English.
 *  Emoji just typed: ×3 ×5 ×10 ×20 and ✕ (Keyboard Pro's strip).
 *  Nothing to suggest: the tools 😊 📋 文A [T] ⋯; a fresh copy shows first as a white pill (blue paste icon, its text, grey ×),
 *  at most about half the bar («ايقونة الخط المنسوخ نبيها هك»). */
public final class SugBar extends View {
    public interface Listener {
        void onPick(Suggester.Sug s);
        default void onTool(String cmd) { }
        default void onClipClose(Suggester.Sug s) { }
        /** 3.1.3: a word held for LONG_MS: take it out of his words. */
        default void onSugLong(Suggester.Sug s) { }
    }

    static final int LONG_MS = 550;
    private final Runnable longTask = this::longPress;

    private void longPress() {
        int i = pressed;
        if (i < 0 || i >= items.size() || listener == null) return;
        Suggester.Sug s = items.get(i);
        if (s.kind != Suggester.Sug.WORD) return;
        pressed = -1;
        longDone = true;
        invalidate();
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        listener.onSugLong(s);
    }
    private boolean longDone;

    /** The tools, in reading order (from the right in Arabic). ⋯ always shows; the others give way to the copy pill. */
    static final String[] TOOLS = {Cmd.EMOJI, Cmd.CLIPBOARD, Cmd.TRANSLATE, Cmd.SCAN, Cmd.MORE};
    static final float HEIGHT_DP = 44f;

    private Look look;
    Listener listener;
    private final List<Suggester.Sug> items = new ArrayList<>();
    private final List<RectF> cells = new ArrayList<>();
    /** Tool cells by index in TOOLS; null = not shown. */
    private final RectF[] toolCells = new RectF[TOOLS.length];
    private final RectF closeCell = new RectF();
    private boolean rtl = true;
    private int pressed = -1, pressedTool = -1;
    private boolean pressedClose;
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmp = new RectF(), t2 = new RectF();
    private final Path path = new Path();

    public SugBar(Context c, Look look) {
        super(c);
        this.look = look;
        text.setTextAlign(Paint.Align.CENTER);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setForceDarkAllowed(false);
        setHapticFeedbackEnabled(false);
        setSoundEffectsEnabled(false);
    }

    void setLook(Look l) { look = l; layoutCells(); invalidate(); }

    /** Kept for callers; the bar keeps its own height now (the copy is a pill, not a key-tall cell). */
    void setKeyHeight(float px) { }

    private boolean clipShown() { return items.size() == 1 && items.get(0).kind == Suggester.Sug.CLIP; }

    private boolean emojiShown() { return !items.isEmpty() && items.get(0).kind == Suggester.Sug.EMOJI_X; }

    private boolean toolsShown() { return items.isEmpty() || clipShown(); }

    /** The × of the copy pill or of the emoji strip, or null. */
    RectF closeCell() { return (clipShown() || emojiShown()) && !closeCell.isEmpty() ? closeCell : null; }

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws);
        if (MeasureSpec.getMode(ws) == MeasureSpec.UNSPECIFIED || w <= 0) w = getResources().getDisplayMetrics().widthPixels;
        setMeasuredDimension(w, Math.round(look.dp(HEIGHT_DP)));
    }

    void set(List<Suggester.Sug> list, int max, boolean rtl) {
        // 3.1.6 (the joint code check lost a tap): a finger already down on an item keeps it when the bar is set again with
        // the same item in the same place, as happens when a refresh arrives between the finger's down and up.
        Suggester.Sug held = pressed >= 0 && pressed < items.size() ? items.get(pressed) : null;
        List<Suggester.Sug> before = new ArrayList<>(items);
        List<RectF> beforeCells = new ArrayList<>();
        for (RectF r : cells) beforeCells.add(new RectF(r));
        RectF[] beforeTools = new RectF[toolCells.length];
        for (int i = 0; i < toolCells.length; i++) beforeTools[i] = toolCells[i] == null ? null : new RectF(toolCells[i]);
        int heldAt = pressed, heldTool = pressedTool;
        items.clear();
        if (list != null) for (Suggester.Sug s : list) {
            if (s == null || s.text == null || s.text.isEmpty()) continue;
            // the emoji strip always shows all its counts
            if (items.size() >= max && s.kind != Suggester.Sug.EMOJI_X) break;
            items.add(s);
        }
        boolean same = held != null && heldAt < items.size() && rtl == this.rtl && sameSug(held, items.get(heldAt));
        if (!sameList(before, items)) {
            changedAt = android.os.SystemClock.uptimeMillis();
            oldItems = before;
            oldCells = beforeCells;
            oldTools = beforeTools;
        }
        this.rtl = rtl;
        if (!same) {
            pressed = -1;
            removeCallbacks(longTask);
        }
        pressedClose = false;
        layoutCells();
        // a finger on a tool (the emoji button) that is still in the same place keeps it too
        pressedTool = heldTool >= 0 && heldTool < toolCells.length && toolCells[heldTool] != null ? heldTool : -1;
        invalidate();
    }

    /** 3.1.6: when the bar's items last changed. A finger that comes down within {@link #SETTLE_MS} of a change touched what was
     *  there before (a code that just appeared over the tools, or the other way round), so that touch does nothing: the code
     *  check once tapped the photo tool that sat where the code chip was a moment before, and the keyboard went away. */
    private long changedAt;
    static final long SETTLE_MS = 180;
    /** Off only for the emulator check that tries to bring the old fault back (test mode and «midad_noguard»). */
    boolean guard = true;
    private List<Suggester.Sug> oldItems = new ArrayList<>();
    private List<RectF> oldCells = new ArrayList<>();
    private RectF[] oldTools = new RectF[TOOLS.length];

    /** What a touch at x hits: an item («i» and its words) or a tool («t» and its index), in the bar as given. */
    private static String target(float x, List<Suggester.Sug> its, List<RectF> cs, RectF[] tools) {
        for (int i = 0; i < cs.size() && i < its.size(); i++) {
            RectF r = cs.get(i);
            if (x >= r.left && x < r.right) { Suggester.Sug s = its.get(i); return "i" + s.kind + ":" + s.text; }
        }
        for (int i = 0; i < tools.length; i++) { RectF r = tools[i]; if (r != null && x >= r.left && x < r.right) return "t" + i; }
        return "";
    }

    private static boolean sameList(List<Suggester.Sug> a, List<Suggester.Sug> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (!sameSug(a.get(i), b.get(i))) return false;
        return true;
    }

    private static boolean sameSug(Suggester.Sug a, Suggester.Sug b) {
        return a.kind == b.kind && a.n == b.n && a.text.equals(b.text) && java.util.Objects.equals(a.data, b.data);
    }

    List<Suggester.Sug> items() { return new ArrayList<>(items); }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { super.onSizeChanged(w, h, ow, oh); layoutCells(); }

    /** x of a cell that starts at the reading start: from the right in Arabic. */
    private float startX(float w, float from, float width) { return rtl ? w - from - width : from; }

    private void layoutCells() {
        cells.clear();
        closeCell.setEmpty();
        for (int i = 0; i < toolCells.length; i++) toolCells[i] = null;
        float w = getWidth() > 0 ? getWidth() : getMeasuredWidth();
        float h = getHeight() > 0 ? getHeight() : look.dp(HEIGHT_DP);
        if (w <= 0) return;
        float pad = look.dp(6);
        if (toolsShown()) {
            float used = pad;
            if (clipShown()) {
                // the pill: as wide as its text needs, at most 52% of the bar
                text.setTextSize(look.dp(14.5f));
                float want = text.measureText(items.get(0).text) + look.dp(30 + 34);
                float pw = Math.max(look.dp(96), Math.min(w * 0.52f, want));
                float ph = h - look.dp(10);
                float l = startX(w, used, pw);
                cells.add(new RectF(l, (h - ph) / 2f, l + pw, (h + ph) / 2f));
                // × at the pill's far end
                float xw = look.dp(30);
                if (rtl) closeCell.set(l, (h - ph) / 2f, l + xw, (h + ph) / 2f);
                else closeCell.set(l + pw - xw, (h - ph) / 2f, l + pw, (h + ph) / 2f);
                used += pw + look.dp(4);
            }
            float rest = w - used - pad;
            float min = look.dp(46);
            int fit = Math.max(1, Math.min(TOOLS.length, (int) (rest / min)));
            // keep ⋯ (the last) whatever fits
            List<Integer> show = new ArrayList<>();
            for (int i = 0; i < TOOLS.length - 1 && show.size() < fit - 1; i++) show.add(i);
            show.add(TOOLS.length - 1);
            float cw = rest / show.size();
            for (int k = 0; k < show.size(); k++) {
                float l = startX(w, used + k * cw, cw);
                toolCells[show.get(k)] = new RectF(l, 0, l + cw, h);
            }
            return;
        }
        int n = items.size();
        if (emojiShown()) {
            // ×3 ×5 ×10 ×20 then ✕ at the reading end
            float xw = look.dp(44);
            float cw = (w - 2 * pad - xw) / n;
            for (int i = 0; i < n; i++) {
                float l = startX(w, pad + i * cw, cw);
                cells.add(new RectF(l, 0, l + cw, h));
            }
            float l = startX(w, pad + n * cw, xw);
            closeCell.set(l, 0, l + xw, h);
            return;
        }
        // 3.1.6 his words «لما نكتب ونبي نضيف سمايل مانلقىش زر متاعه بسبب ظهور مقترحات»: the emoji button keeps a fixed
        // place at the bar's reading end whenever words (or a code) show, so it is one tap away and the words never move
        float ew = look.dp(EMOJI_DP);
        float cw = (w - 2 * pad - ew) / n;
        for (int i = 0; i < n; i++) {
            float l = startX(w, pad + i * cw, cw);
            cells.add(new RectF(l, 0, l + cw, h));
        }
        float l = startX(w, pad + n * cw, ew);
        toolCells[0] = new RectF(l, 0, l + ew, h);
    }

    static final float EMOJI_DP = 46;

    private RectF[] toolsNow() {
        RectF[] t = new RectF[toolCells.length];
        if (toolsShown()) System.arraycopy(toolCells, 0, t, 0, t.length);
        else if (emojiKey() != null) t[0] = toolCells[0];
        return t;
    }

    /** 3.1.6: the emoji button beside the words, or null. */
    RectF emojiKey() { return !toolsShown() && !emojiShown() ? toolCells[0] : null; }

    /** Tool i's cell while it shows, else null. */
    RectF toolCell(int i) { return toolsShown() && i >= 0 && i < toolCells.length ? toolCells[i] : null; }

    /** Cell of item i (a suggestion, an emoji count or the copy pill). */
    RectF cell(int i) { return i >= 0 && i < cells.size() ? cells.get(i) : null; }

    @Override protected void onDraw(Canvas c) {
        text.setTypeface(look.font);
        if (!look.themed()) c.drawColor(look.bg); // a theme's background is the keyboard column's background
        if (toolsShown()) {
            if (clipShown()) drawPill(c);
            drawTools(c);
            return;
        }
        float ts = look.dp(17);
        for (int i = 0; i < items.size() && i < cells.size(); i++) {
            Suggester.Sug s = items.get(i);
            RectF r = cells.get(i);
            if (i == pressed) {
                tmp.set(r.left + look.dp(2), r.top + look.dp(4), r.right - look.dp(2), r.bottom - look.dp(4));
                fill.setColor(look.pressed & 0x66FFFFFF);
                c.drawRoundRect(tmp, look.dp(10), look.dp(10), fill);
            }
            text.setColor(s.kind == Suggester.Sug.PHRASE || s.kind == Suggester.Sug.EMOJI_X ? look.barAccent : look.barText);
            text.setTextSize(ts);
            text.setTypeface(look.font);
            text.setFakeBoldText(i == 0 && s.kind != Suggester.Sug.EMOJI_X);  // as 3.1 drew the first suggestion
            CharSequence t = TextUtils.ellipsize(s.text, text, r.width() - look.dp(10), TextUtils.TruncateAt.END);
            Paint.FontMetrics fm = text.getFontMetrics();
            c.drawText(t, 0, t.length(), r.centerX(), r.centerY() - (fm.ascent + fm.descent) / 2f, text);
            text.setFakeBoldText(false);
            if (i < items.size() - 1) {
                RectF nx = cells.get(i + 1);
                float x = nx.left > r.left ? r.right : r.left;
                fill.setColor(look.barSep);
                c.drawRect(x - look.dp(0.5f), r.top + look.dp(12), x + look.dp(0.5f), r.bottom - look.dp(12), fill);
            }
        }
        if (emojiKey() != null) drawTools(c);
        if (emojiShown() && !closeCell.isEmpty()) {
            if (pressedClose) {
                tmp.set(closeCell.left + look.dp(4), closeCell.top + look.dp(6), closeCell.right - look.dp(4), closeCell.bottom - look.dp(6));
                fill.setColor(look.pressed & 0x66FFFFFF);
                c.drawRoundRect(tmp, look.dp(10), look.dp(10), fill);
            }
            drawX(c, closeCell.centerX(), closeCell.centerY(), look.dp(5.5f), look.barText);
        }
    }

    private void drawX(Canvas c, float cx, float cy, float d, int color) {
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setColor(color);
        stroke.setStrokeWidth(look.dp(1.8f));
        stroke.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(cx - d, cy - d, cx + d, cy + d, stroke);
        c.drawLine(cx - d, cy + d, cx + d, cy - d, stroke);
    }

    /** White pill: blue paste icon, the copied text, grey × (the Samsung look in his screenshot). */
    private void drawPill(Canvas c) {
        if (cells.isEmpty()) return;
        RectF r = cells.get(0);
        float rad = r.height() / 2f;
        fill.setStyle(Paint.Style.FILL);
        int body = look.dark && !look.themed() ? 0xFF3A3C41 : 0xFFFFFFFF;
        fill.setColor(pressed == 0 ? look.pressed : body);
        c.drawRoundRect(r, rad, rad, fill);
        // paste icon on the reading start side
        float s = look.dp(17), iconX = rtl ? r.right - look.dp(12) - s / 2f : r.left + look.dp(12) + s / 2f;
        drawPasteIcon(c, iconX, r.centerY(), s, look.accent);
        // the text between the icon and the ×
        text.setTypeface(look.font);
        text.setTextSize(look.dp(14.5f));
        text.setColor(look.dark && !look.themed() ? 0xFFF1F3F4 : 0xFF1F2023);
        float l = rtl ? closeCell.right + look.dp(2) : iconX + s / 2f + look.dp(8);
        float rr = rtl ? iconX - s / 2f - look.dp(8) : closeCell.left - look.dp(2);
        CharSequence t = TextUtils.ellipsize(items.get(0).text, text, Math.max(10, rr - l), TextUtils.TruncateAt.END);
        Paint.FontMetrics fm = text.getFontMetrics();
        text.setTextAlign(rtl ? Paint.Align.RIGHT : Paint.Align.LEFT);
        c.drawText(t, 0, t.length(), rtl ? rr : l, r.centerY() - (fm.ascent + fm.descent) / 2f, text);
        text.setTextAlign(Paint.Align.CENTER);
        if (pressedClose) {
            fill.setColor(look.pressed & 0x66FFFFFF);
            c.drawCircle(closeCell.centerX(), closeCell.centerY(), closeCell.height() * 0.38f, fill);
        }
        drawX(c, closeCell.centerX(), closeCell.centerY(), look.dp(4.5f), 0xFF8E9299);
    }

    /** Clipboard with an arrow into it (the paste icon). */
    private void drawPasteIcon(Canvas c, float cx, float cy, float s, int color) {
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setColor(color);
        stroke.setStrokeWidth(Math.max(1.5f, s * 0.1f));
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        float w = s * 0.78f, h = s;
        t2.set(cx - w / 2f, cy - h / 2f + s * 0.06f, cx + w / 2f, cy + h / 2f);
        c.drawRoundRect(t2, s * 0.12f, s * 0.12f, stroke);
        t2.set(cx - w / 4.5f, cy - h / 2f - s * 0.04f, cx + w / 4.5f, cy - h / 2f + s * 0.16f);
        c.drawRoundRect(t2, s * 0.05f, s * 0.05f, stroke);
        float ay = cy + s * 0.12f, ax0 = cx - w * 0.18f, ax1 = cx + w * 0.62f;
        c.drawLine(ax0, ay, ax1, ay, stroke);
        c.drawLine(ax0, ay, ax0 + s * 0.18f, ay - s * 0.16f, stroke);
        c.drawLine(ax0, ay, ax0 + s * 0.18f, ay + s * 0.16f, stroke);
    }

    private void drawTools(Canvas c) {
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        fill.setStyle(Paint.Style.FILL);
        int hole = look.themed() ? 0xFFFFFFFF & look.bg | 0xFF000000 : look.bg;
        for (int i = 0; i < TOOLS.length; i++) {
            RectF r = toolCells[i];
            if (r == null) continue;
            if (i == pressedTool) {
                float sz = Math.min(r.width(), r.height()) - look.dp(8);
                tmp.set(r.centerX() - sz / 2f, r.centerY() - sz / 2f, r.centerX() + sz / 2f, r.centerY() + sz / 2f);
                fill.setColor(look.pressed & 0x66FFFFFF);
                c.drawRoundRect(tmp, look.dp(10), look.dp(10), fill);
            }
            int fg = look.barText;
            stroke.setColor(fg);
            fill.setColor(fg);
            float s = look.dp(19), cx = r.centerX(), cy = r.centerY();
            stroke.setStrokeWidth(Math.max(1.5f, s * 0.09f));
            switch (TOOLS[i]) {
                case Cmd.CLIPBOARD: {
                    float w = s * 0.78f, hh = s;
                    t2.set(cx - w / 2f, cy - hh / 2f + s * 0.08f, cx + w / 2f, cy + hh / 2f + s * 0.04f);
                    c.drawRoundRect(t2, s * 0.12f, s * 0.12f, fill);
                    fill.setColor(hole);
                    t2.set(cx - w / 4.5f, cy - hh / 2f - s * 0.02f, cx + w / 4.5f, cy - hh / 2f + s * 0.2f);
                    c.drawRoundRect(t2, s * 0.05f, s * 0.05f, fill);
                    stroke.setColor(hole);
                    stroke.setStrokeWidth(Math.max(1.2f, s * 0.07f));
                    for (int k = 0; k < 3; k++) {
                        float y = cy + s * (0.02f + k * 0.17f);
                        c.drawLine(cx - w * 0.28f, y, cx + w * 0.28f, y, stroke);
                    }
                    break;
                }
                case Cmd.EMOJI: {
                    float rr = s * 0.52f;
                    c.drawCircle(cx, cy, rr, fill);
                    fill.setColor(hole);
                    c.drawCircle(cx - rr * 0.34f, cy - rr * 0.2f, rr * 0.11f, fill);
                    c.drawCircle(cx + rr * 0.34f, cy - rr * 0.2f, rr * 0.11f, fill);
                    stroke.setColor(hole);
                    t2.set(cx - rr * 0.45f, cy - rr * 0.15f, cx + rr * 0.45f, cy + rr * 0.55f);
                    c.drawArc(t2, 25, 130, false, stroke);
                    break;
                }
                case Cmd.TRANSLATE: {
                    text.setColor(fg);
                    text.setTypeface(look.fontBold);
                    text.setTextSize(s * 0.78f);
                    Paint.FontMetrics fm = text.getFontMetrics();
                    c.drawText("文", cx - s * 0.2f, cy - s * 0.12f - (fm.ascent + fm.descent) / 2f, text);
                    text.setTextSize(s * 0.62f);
                    fm = text.getFontMetrics();
                    c.drawText("A", cx + s * 0.32f, cy + s * 0.2f - (fm.ascent + fm.descent) / 2f, text);
                    text.setTypeface(look.font);
                    break;
                }
                case Cmd.SCAN: {
                    float h2 = s * 0.5f, k = s * 0.22f;
                    path.reset();
                    path.moveTo(cx - h2, cy - h2 + k); path.lineTo(cx - h2, cy - h2); path.lineTo(cx - h2 + k, cy - h2);
                    path.moveTo(cx + h2 - k, cy - h2); path.lineTo(cx + h2, cy - h2); path.lineTo(cx + h2, cy - h2 + k);
                    path.moveTo(cx + h2, cy + h2 - k); path.lineTo(cx + h2, cy + h2); path.lineTo(cx + h2 - k, cy + h2);
                    path.moveTo(cx - h2 + k, cy + h2); path.lineTo(cx - h2, cy + h2); path.lineTo(cx - h2, cy + h2 - k);
                    c.drawPath(path, stroke);
                    c.drawLine(cx - s * 0.2f, cy - s * 0.2f, cx + s * 0.2f, cy - s * 0.2f, stroke);
                    c.drawLine(cx, cy - s * 0.2f, cx, cy + s * 0.22f, stroke);
                    break;
                }
                default: { // ⋯
                    float rr = s * 0.09f, gap = s * 0.34f;
                    for (int k = -1; k <= 1; k++) c.drawCircle(cx + k * gap, cy, rr, fill);
                }
            }
        }
    }

    private int toolAt(float x) {
        if (!toolsShown()) return emojiKey() != null && x >= emojiKey().left && x < emojiKey().right ? 0 : -1;
        for (int i = 0; i < toolCells.length; i++) { RectF r = toolCells[i]; if (r != null && x >= r.left && x < r.right) return i; }
        return -1;
    }

    private int at(float x) {
        for (int i = 0; i < cells.size(); i++) { RectF r = cells.get(i); if (x >= r.left && x < r.right) return i; }
        return -1;
    }

    private boolean onClose(float x) { RectF cc = closeCell(); return cc != null && x >= cc.left && x <= cc.right; }

    int downs;
    String lastDrop = "-";

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) downs++;
        float x = e.getX();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                // within a moment of a change, a touch whose target changed under it (a code chip that replaced the tools, say)
                // was aimed at what was there before: it does nothing. A target that stayed the same works at once.
                if (guard && android.os.SystemClock.uptimeMillis() - changedAt < SETTLE_MS
                        && !target(x, oldItems, oldCells, oldTools).equals(target(x, items, cells, toolsNow()))) {
                    pressed = -1; pressedTool = -1; pressedClose = false;
                    lastDrop = "settle";
                    return true;
                }
                pressedClose = onClose(x);
                if (pressedClose) { pressed = -1; pressedTool = -1; invalidate(); return true; }
                pressedTool = toolAt(x);
                pressed = pressedTool >= 0 ? -1 : at(x);
                longDone = false;
                removeCallbacks(longTask);
                if (pressed >= 0) postDelayed(longTask, LONG_MS);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (pressed >= 0 && at(x) != pressed) { pressed = -1; removeCallbacks(longTask); invalidate(); }
                if (pressedTool >= 0 && toolAt(x) != pressedTool) { pressedTool = -1; invalidate(); }
                if (pressedClose && !onClose(x)) { pressedClose = false; invalidate(); }
                return true;
            case MotionEvent.ACTION_UP: {
                if (pressedClose) {
                    pressedClose = false;
                    invalidate();
                    if (onClose(x) && listener != null && !items.isEmpty()) listener.onClipClose(items.get(0));
                    return true;
                }
                int ti = pressedTool;
                pressedTool = -1;
                if (ti >= 0 && toolAt(x) == ti && listener != null) { invalidate(); listener.onTool(TOOLS[ti]); return true; }
                removeCallbacks(longTask);
                int i = pressed;
                pressed = -1;
                invalidate();
                if (longDone) { longDone = false; return true; }
                if (i >= 0 && i < items.size() && at(x) == i && listener != null) listener.onPick(items.get(i));
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(longTask);
                pressed = -1;
                pressedTool = -1;
                pressedClose = false;
                invalidate();
                return true;
        }
        return true;
    }
}
