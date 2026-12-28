package ly.emad.midad.kb;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.text.Suggester;

/** The bar above the keys (3.1.1, like the Samsung keyboard he sent: «نبي زيهم»).
 *  Words: up to sug_count cells, the first on the right for Arabic, on the left for English.
 *  Emoji just typed: ×3 ×5 ×10 ×20 and ✕ (Keyboard Pro's strip).
 *  Nothing to suggest: the tools 😊 📋 文A [T] ⋯; a fresh copy shows first as a white pill (blue paste icon, its text, grey ×),
 *  at most about half the bar («ايقونة الخط المنسوخ نبيها هك»).
 *  3.1.9 his words «ليش بعد نكتب نس منسوخ يعقد يختفي نبي مساحة ظهوره اقل للنصف» and «نسخ منسوخ يكون يمين وكل شي يمين ف لغة
 *  انجليزية»: the pill (a copied text or picture) is its own part of the bar, at most a quarter of its width, at the right
 *  in both languages, and it stays beside the words while he types until it is used, closed or replaced.
 *  3.1.12 his words «مقترحات مش كاملات الكلمات في العرض»: with 6 equal cells the words were cut («التجار…» three times). Now
 *  each word takes its own width, whole, the best first at the reading start; what doesn't fit is reached by sliding the
 *  words (only the words: the pill and the emoji button stay), the slide starts again at the start with each new letter,
 *  and the same word twice shows once. */
public final class SugBar extends View {
    public interface Listener {
        void onPick(Suggester.Sug s);
        default void onTool(String cmd) { }
        default void onClipClose(Suggester.Sug s) { }
        /** 3.1.3: a word held for LONG_MS: take it out of his words. */
        default void onSugLong(Suggester.Sug s) { }
        /** The words moved (a slide, a fling, its end) or a touch ended: the test state is written again (test mode only). */
        default void onBarMoved() { }
        /** 3.1.21: a button of the copied text («call», «wa», «code»…). */
        default void onChipAct(String id) { }
        /** 3.1.17: the screen came back on while the bar shows. */
        default void onBarWake() { }
    }

    private void moved() { if (listener != null) listener.onBarMoved(); }

    static final int LONG_MS = 550;
    private final Runnable longTask = this::longPress;

    private void longPress() {
        int i = pressed;
        if (i < 0 || i >= items.size() || listener == null) return;
        Suggester.Sug s = items.get(i);
        if (s.kind != Suggester.Sug.WORD && s.kind != Suggester.Sug.KEEP) return;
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
    /** 3.1.9: the pill, apart from the words and tools; its × and, for a picture, its small picture. */
    private Suggester.Sug chip;
    private final RectF chipCell = new RectF(), chipClose = new RectF();
    private android.graphics.Bitmap chipThumb;
    private boolean pressedChip;
    /** 3.1.21 «أزرار المنسوخ»: {id, label} beside the pill, while no words show; those that fit, in this order. */
    private List<String[]> acts = new ArrayList<>();
    private final List<String> actText = new ArrayList<>();   // their words as they fit
    private final List<RectF> actCells = new ArrayList<>();
    private int pressedAct = -1;

    /** Before {@link #set}: the buttons of the copy in the pill (empty: none). */
    void setActs(List<String[]> l) { acts = l == null ? new ArrayList<>() : l; pressedAct = pressedAct < acts.size() ? pressedAct : -1; }

    List<String[]> acts() { return acts; }
    /** Cell of button i while it shows, else null. */
    RectF actCell(int i) { return clipShown() && toolsShown() && i >= 0 && i < actCells.size() ? actCells.get(i) : null; }

    private int actAt(float x) {
        for (int i = 0; i < actCells.size(); i++) { RectF r = actCell(i); if (r != null && x >= r.left && x < r.right) return i; }
        return -1;
    }
    /** At most this part of the bar's width (3.1.8: 0.52; his «اقل للنصف»). */
    static final float CHIP_PART = 0.26f;
    private boolean rtl = true;
    private int pressed = -1, pressedTool = -1;
    private boolean pressedClose;
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmp = new RectF(), t2 = new RectF();
    /** 3.1.12: the words' own widths along the row (from the reading start), the visible part of the row, and the slide. */
    private final List<float[]> rowCells = new ArrayList<>();
    private final RectF wordsArea = new RectF();
    private float wordsFrom, slide, slideMax;
    private final android.widget.OverScroller scroller;
    private VelocityTracker vt;
    private float downX, slideAtDown;
    private boolean sliding, flingStopped;
    private final int touchSlop;
    private final Path path = new Path();

    public SugBar(Context c, Look look) {
        super(c);
        this.look = look;
        text.setTextAlign(Paint.Align.CENTER);
        scroller = new android.widget.OverScroller(c);
        touchSlop = android.view.ViewConfiguration.get(c).getScaledTouchSlop();
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setForceDarkAllowed(false);
        setHapticFeedbackEnabled(false);
        setSoundEffectsEnabled(false);
    }

    void setLook(Look l) { look = l; layoutCells(); invalidate(); }

    /** Kept for callers; the bar keeps its own height now (the copy is a pill, not a key-tall cell). */
    void setKeyHeight(float px) { }

    private boolean clipShown() { return chip != null && !chipCell.isEmpty(); }

    private boolean emojiShown() { return !items.isEmpty() && items.get(0).kind == Suggester.Sug.EMOJI_X; }

    private boolean toolsShown() { return items.isEmpty(); }

    /** 3.1.17 his words «رمز دفع قعد ثابت ضيفله إغلاق»: a code handed over by رسائلي fills the bar, and has its own ×. */
    boolean codeShown() { return !items.isEmpty() && items.get(0).kind == Suggester.Sug.OTP; }

    /** The × of the copy pill, of the emoji strip or of a code from رسائلي, or null. */
    RectF closeCell() {
        if (clipShown()) return chipClose;
        return (emojiShown() || codeShown()) && !closeCell.isEmpty() ? closeCell : null;
    }

    /** 3.1.17: Android's timers stand still while the phone sleeps, so a code's five minutes can end with the screen off: the
     *  bar is worked out again when it comes back on. */
    @Override public void onScreenStateChanged(int state) {
        super.onScreenStateChanged(state);
        if (state == SCREEN_STATE_ON && listener != null) listener.onBarWake();
    }

    /** 3.1.9: the pill's cell and its item, or null. */
    RectF chipCell() { return clipShown() ? chipCell : null; }
    Suggester.Sug chip() { return chip; }

    /** 3.1.9: the picture drawn in a picture pill (null: a plain frame until it is ready). */
    void setChipThumb(android.graphics.Bitmap b) { if (b != chipThumb) { chipThumb = b; invalidate(); } }

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws);
        if (MeasureSpec.getMode(ws) == MeasureSpec.UNSPECIFIED || w <= 0) w = getResources().getDisplayMetrics().widthPixels;
        setMeasuredDimension(w, Math.round(look.dp(HEIGHT_DP)));
    }

    void set(List<Suggester.Sug> list, int max, boolean rtl) { set(list, max, rtl, null); }

    void set(List<Suggester.Sug> list, int max, boolean rtl, Suggester.Sug chip) {
        // 3.1.6 (the joint code check lost a tap): a finger already down on an item keeps it when the bar is set again with
        // the same item in the same place, as happens when a refresh arrives between the finger's down and up.
        Suggester.Sug held = pressed >= 0 && pressed < items.size() ? items.get(pressed) : null;
        int heldAt = pressed, heldTool = pressedTool;
        List<Suggester.Sug> old = new ArrayList<>(items);
        items.clear();
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        if (list != null) for (Suggester.Sug s : list) {
            if (s == null || s.text == null || s.text.isEmpty()) continue;
            // 3.1.12: the same word twice shows once
            if (s.kind != Suggester.Sug.EMOJI_X && !seen.add(s.text.trim())) continue;
            // the emoji strip always shows all its counts
            if (items.size() >= max && s.kind != Suggester.Sug.EMOJI_X) break;
            items.add(s);
        }
        boolean sameChip = (chip == null) == (this.chip == null) && (chip == null || sameSug(chip, this.chip));
        boolean same = held != null && heldAt < items.size() && rtl == this.rtl && sameChip && sameSug(held, items.get(heldAt));
        this.rtl = rtl;
        if (!sameChip) { pressedChip = false; if (chip == null || chip.kind != Suggester.Sug.PIC) chipThumb = null; }
        this.chip = chip;
        if (!same) {
            pressed = -1;
            removeCallbacks(longTask);
        }
        if (!sameChip) pressedClose = false;
        // 3.1.12: new words (a new letter) start again at the start of the row
        boolean sameRow = old.size() == items.size();
        for (int i = 0; sameRow && i < old.size(); i++) sameRow = sameSug(old.get(i), items.get(i));
        if (!sameRow) { slide = 0; scroller.forceFinished(true); sliding = false; }
        layoutCells();
        // a finger on a tool (the emoji button) that is still in the same place keeps it too
        pressedTool = heldTool >= 0 && heldTool < toolCells.length && toolCells[heldTool] != null ? heldTool : -1;
        invalidate();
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
        fixedLast = false;
        fixedCell.setEmpty();
        chipCell.setEmpty();
        chipClose.setEmpty();
        actCells.clear();
        for (int i = 0; i < toolCells.length; i++) toolCells[i] = null;
        float w = getWidth() > 0 ? getWidth() : getMeasuredWidth();
        float h = getHeight() > 0 ? getHeight() : look.dp(HEIGHT_DP);
        if (w <= 0) return;
        float pad = look.dp(6);
        float used = pad;
        if (chip != null && !emojiShown()) {
            // the pill: as wide as its text needs, at most a quarter of the bar (half of 3.1.8's), first at the reading start
            text.setTextSize(look.dp(14.5f));
            float want = (chip.kind == Suggester.Sug.PIC ? look.dp(40) : text.measureText(chip.text)) + look.dp(30 + 38);   // 3.1.21: was 34, which cut the last digits of a short code
            // a copied code shows whole (up to about a third of the bar): a cut-off code is no use
            float part = chip.kind == Suggester.Sug.SECRET ? 0.36f : CHIP_PART;
            float pw = Math.max(look.dp(84), Math.min(w * part, want));
            float ph = h - look.dp(10);
            float l = startX(w, used, pw);
            chipCell.set(l, (h - ph) / 2f, l + pw, (h + ph) / 2f);
            // × at the pill's far end
            float xw = look.dp(28);
            if (rtl) chipClose.set(l, (h - ph) / 2f, l + xw, (h + ph) / 2f);
            else chipClose.set(l + pw - xw, (h - ph) / 2f, l + pw, (h + ph) / 2f);
            used += pw + look.dp(4);
        }
        if (toolsShown()) {
            // 3.1.21: the copied text's buttons, then the tools in the room left (the emoji button and ⋯ keep theirs)
            if (clipShown()) {
                text.setTypeface(look.font);
                text.setTextSize(look.dp(ACT_SP));
                text.setFakeBoldText(true);
                float ph = h - look.dp(12), room = w - used - pad - look.dp(2 * 40), gap = look.dp(4);
                float air = look.dp(16);
                int longest = 0;
                actText.clear();
                for (String[] a : acts) { actText.add(a[1]); if (text.measureText(a[1]) > text.measureText(actText.get(longest))) longest = actText.size() - 1; }
                // all of them have to show: tighter first, then the longest name is cut («‎+20 مص…»); the number of its country stays
                float over = -room - gap;
                for (String t : actText) over += Math.max(look.dp(38), text.measureText(t) + air) + gap;
                if (over > 0 && !actText.isEmpty()) {
                    air = look.dp(10);
                    over = -room - gap;
                    for (String t : actText) over += Math.max(look.dp(32), text.measureText(t) + air) + gap;
                    if (over > 0) {
                        String t = actText.get(longest);
                        float fit = Math.max(look.dp(48), text.measureText(t) - over);
                        int k = t.length();
                        while (k > 1 && text.measureText(t, 0, k) + text.measureText("…") > fit) k--;
                        actText.set(longest, t.substring(0, k).trim() + "…");
                    }
                }
                for (String t : actText) {
                    float cw = Math.max(look.dp(air > look.dp(12) ? 38 : 32), text.measureText(t) + air);
                    if (cw > room + 1) break;
                    float l = startX(w, used, cw);
                    actCells.add(new RectF(l, (h - ph) / 2f, l + cw, (h + ph) / 2f));
                    used += cw + gap;
                    room -= cw + gap;
                }
                text.setFakeBoldText(false);
            }
            float rest = w - used - pad;
            float min = look.dp(actCells.isEmpty() ? 46 : 38);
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
        float area = w - used - pad - ew;
        // 3.1.17: the × of a code, between the code and the emoji button (the place of the copied pill's ×: the reading end)
        float cxw = codeShown() ? look.dp(CLOSE_DP) : 0;
        area -= cxw;
        // 3.1.12: each word at its own width (the first drawn bold), whole; a word wider than the whole row (a link, an e-mail)
        // takes the row and is the one thing cut. When they all fit, the room left is shared out.
        text.setTextSize(look.dp(17));
        text.setTypeface(look.font);
        rowCells.clear();
        // the emoji or flag for the word (3.1.6: the bar's last place) keeps a fixed cell beside the emoji button, never slid
        // out of sight with the words
        fixedLast = n >= 2 && items.get(n - 1).kind == Suggester.Sug.EMOJI;
        int nw = fixedLast ? n - 1 : n;
        float fw = 0;
        if (fixedLast) {
            fw = Math.max(look.dp(MIN_WORD_DP), text.measureText(items.get(n - 1).text) + look.dp(22));
            area -= fw;
        }
        float total = 0;
        boolean keeps = false;
        for (int i = 0; i < nw; i++) {
            Suggester.Sug it = items.get(i);
            float tw = text.measureText(it.text) * (i == 0 && it.kind != Suggester.Sug.EMOJI_X ? 1.06f : 1f);
            if (it.kind == Suggester.Sug.KEEP) { text.setTextSize(look.dp(KEEP_SP)); tw = text.measureText(it.text) + look.dp(40); text.setTextSize(look.dp(17)); keeps = true; }
            float cw = Math.min(area, Math.max(look.dp(MIN_WORD_DP), tw + look.dp(22)));
            rowCells.add(new float[]{total, cw});
            total += cw;
        }
        if (total < area && nw > 0 && !keeps) {
            float extra = (area - total) / nw, x = 0;
            for (float[] rc : rowCells) { rc[0] = x; rc[1] += extra; x += rc[1]; }
            total = area;
        }
        wordsFrom = used;
        slideMax = Math.max(0, total - area);
        slide = Math.max(0, Math.min(slide, slideMax));
        float al = startX(w, used, area);
        wordsArea.set(al, 0, al + area, h);
        if (fixedLast) { float fl = startX(w, used + area, fw); fixedCell.set(fl, 0, fl + fw, h); } else fixedCell.setEmpty();
        placeWords(w, h);
        if (cxw > 0) { float cl = startX(w, used + area + fw, cxw); closeCell.set(cl, 0, cl + cxw, h); }
        float l = startX(w, used + area + fw + cxw, ew);
        toolCells[0] = new RectF(l, 0, l + ew, h);
    }

    static final float CLOSE_DP = 48;

    static final float EMOJI_DP = 46;
    static final float MIN_WORD_DP = 52;

    /** The words' cells on screen for the current slide (a cell outside the visible part keeps its place off it). */
    private void placeWords(float w, float h) {
        cells.clear();
        for (float[] rc : rowCells) {
            float l = startX(w, wordsFrom + rc[0] - slide, rc[1]);
            cells.add(new RectF(l, 0, l + rc[1], h));
        }
        if (fixedLast) cells.add(new RectF(fixedCell));
    }

    private boolean fixedLast;
    private final RectF fixedCell = new RectF();

    private boolean isFixed(int i) { return fixedLast && !toolsShown() && !emojiShown() && i == items.size() - 1; }

    /** Test hook: how many words don't fit whole in their cells (3.1.12: 0 unless one word is wider than the whole row). */
    int cutCount() {
        if (toolsShown() || emojiShown()) return 0;
        text.setTextSize(look.dp(17));
        text.setTypeface(look.font);
        int n = 0;
        for (int i = 0; i < items.size() && i < cells.size(); i++) {
            text.setFakeBoldText(i == 0);
            if (text.measureText(items.get(i).text) > cells.get(i).width() - look.dp(10)) n++;
        }
        text.setFakeBoldText(false);
        return n;
    }

    /** 3.1.12: how far the words are slid and how far they can go (0 0 when all fit). */
    float slide() { return slide; }
    float slideMax() { return slideMax; }

    /** Cell of word i if at least its middle is in view, else null (so nothing out of sight is tapped or reported). */
    RectF visibleCell(int i) {
        RectF r = cell(i);
        if (r == null || wordsArea.isEmpty() || toolsShown() || emojiShown() || isFixed(i)) return r;
        return r.centerX() >= wordsArea.left && r.centerX() <= wordsArea.right ? r : null;
    }

    private void setSlide(float v) {
        float nv = Math.max(0, Math.min(slideMax, v));
        if (nv == slide) return;
        slide = nv;
        float w = getWidth(), h = getHeight();
        if (w > 0) placeWords(w, h);
        invalidate();
        moved();
    }

    @Override public void computeScroll() {
        if (scroller.computeScrollOffset()) { setSlide(scroller.getCurrX()); postInvalidateOnAnimation(); }
    }

    /** 3.1.6: the emoji button beside the words, or null. */
    RectF emojiKey() { return !toolsShown() && !emojiShown() ? toolCells[0] : null; }

    /** Tool i's cell while it shows, else null. */
    RectF toolCell(int i) { return toolsShown() && i >= 0 && i < toolCells.length ? toolCells[i] : null; }

    /** Cell of item i (a suggestion, an emoji count or the copy pill). */
    RectF cell(int i) { return i >= 0 && i < cells.size() ? cells.get(i) : null; }

    @Override protected void onDraw(Canvas c) {
        long t0 = Timing.start();
        try { onDrawTimed(c); } finally { Timing.end("barDraw", t0); }
    }

    private void onDrawTimed(Canvas c) {
        text.setTypeface(look.font);
        if (!look.themed()) c.drawColor(look.bg); // a theme's background is the keyboard column's background
        if (clipShown()) drawPill(c);
        if (toolsShown()) {
            drawActs(c);
            drawTools(c);
            return;
        }
        float ts = look.dp(17);
        boolean clip = !emojiShown() && !wordsArea.isEmpty();
        if (clip) { c.save(); c.clipRect(wordsArea); }
        for (int i = 0; i < items.size() && i < cells.size(); i++) {
            if (clip && isFixed(i)) continue;
            drawItem(c, i, ts);
        }
        if (clip) {
            c.restore();
            // a soft fade where more words wait, so he knows to slide
            if (slideMax > 0) drawFade(c, slide < slideMax - 1, slide > 1);
            for (int i = 0; i < items.size() && i < cells.size(); i++) if (isFixed(i)) drawItem(c, i, ts);
        }
        if (emojiKey() != null) drawTools(c);
        if ((emojiShown() || codeShown()) && !closeCell.isEmpty()) {
            if (codeShown()) {
                // a quiet round button, so it reads as «close», apart from the emoji button beside it
                fill.setColor((look.barText & 0x00FFFFFF) | 0x24000000);
                c.drawCircle(closeCell.centerX(), closeCell.centerY(), look.dp(13), fill);
            }
            if (pressedClose) {
                tmp.set(closeCell.left + look.dp(4), closeCell.top + look.dp(6), closeCell.right - look.dp(4), closeCell.bottom - look.dp(6));
                fill.setColor(look.pressed & 0x66FFFFFF);
                c.drawRoundRect(tmp, look.dp(10), look.dp(10), fill);
            }
            drawX(c, closeCell.centerX(), closeCell.centerY(), look.dp(5.5f), look.barText);
        }
    }

    static final float ACT_SP = 13.5f;

    private void drawActs(Canvas c) {
        for (int i = 0; i < actCells.size() && i < acts.size(); i++) {
            RectF r = actCells.get(i);
            float rad = r.height() / 2f;
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(i == pressedAct ? look.pressed : look.themed() ? pillBody() : (look.accent & 0xFFFFFF) | 0x24000000);
            c.drawRoundRect(r, rad, rad, fill);
            text.setTypeface(look.font);
            text.setTextSize(look.dp(ACT_SP));
            text.setFakeBoldText(true);
            text.setColor(look.accent);
            if ("▾".equals(acts.get(i)[1])) text.setTextSize(look.dp(24));
            Paint.FontMetrics fm = text.getFontMetrics();
            c.drawText(i < actText.size() ? actText.get(i) : acts.get(i)[1], r.centerX(), r.centerY() - (fm.ascent + fm.descent) / 2f, text);
            text.setFakeBoldText(false);
        }
    }

    // ------------------------------------------------------------------ 3.1.18 saved numbers and passwords
    static final float KEEP_SP = 15.5f;
    /** The one being typed into the field and when it was done: its ✓ shows for a moment, also with no effect. */
    private String keepId;
    private long keepDoneAt;
    static final long KEEP_DONE_MS = 900;

    void keep(String id, boolean done) {
        keepId = id;
        keepDoneAt = done ? android.os.SystemClock.uptimeMillis() : 0;
        invalidate();
        if (done) postDelayed(() -> { if (keepDoneAt > 0 && android.os.SystemClock.uptimeMillis() - keepDoneAt >= KEEP_DONE_MS - 20) { keepId = null; keepDoneAt = 0; invalidate(); } }, KEEP_DONE_MS);
    }

    /** 3.1.19: the effect that plays with it (null: animations are off, only its ✓ shows). */
    private KeepFx.Run keepRun;

    void keepRun(KeepFx.Run r) { keepRun = r; invalidate(); }

    /** A pill with a phone or a lock; while its value is being typed it follows the effect he chose. */
    private void drawKeep(Canvas c, int i) {
        Suggester.Sug s = items.get(i);
        RectF r = cells.get(i);
        long now = android.os.SystemClock.uptimeMillis();
        t2.set(r.left + look.dp(3), r.top + look.dp(5), r.right - look.dp(3), r.bottom - look.dp(5));
        KeepFx.Run run = keepRun;
        if (run != null && s.data != null && s.data.equals(run.sug.data)) {
            if (run.over(now)) { keepRun = null; paintPill(c, s, t2, 0, 0, 0, false, i == pressed); return; }
            run.pShown += (run.p - run.pShown) * 0.4f;
            if (Math.abs(run.p - run.pShown) < 0.01f) run.pShown = run.p;
            float al = KeepFx.alpha(run, now), z = KeepFx.scale(run, now);
            if (al > 0) {
                int n = al < 1 ? c.saveLayerAlpha(r.left, r.top, r.right, r.bottom, Math.round(255 * al)) : c.save();
                c.scale(z, z, t2.centerX(), t2.centerY());
                paintPill(c, s, t2, KeepFx.glow(run, now), KeepFx.fill(run), run.fx == 1 ? (now - run.t0) / 520f : 0, run.ticked(now), i == pressed);
                c.restoreToCount(n);
            }
            postInvalidateOnAnimation();
            return;
        }
        boolean done = s.data != null && s.data.equals(keepId) && keepDoneAt > 0;
        paintPill(c, s, t2, done ? 0.7f : 0, 0, 0, done, i == pressed);
    }

    private final Paint shinePaint = new Paint(Paint.FILTER_BITMAP_FLAG);

    int pillBody() { return look.dark && !look.themed() ? 0xFF3A3C41 : 0xFFFFFFFF; }

    /** glow 0..1 round it, filled 0..1 from the reading start, shine = passes of a band of light over it (0 none). Only its
     *  own words are drawn: the number itself, or a password's name. */
    void paintPill(Canvas c, Suggester.Sug s, RectF t2, float glow, float filled, float shine, boolean done, boolean down) {
        float rad = t2.height() / 2f;
        fill.setStyle(Paint.Style.FILL);
        if (glow > 0) {
            stroke.setStyle(Paint.Style.STROKE);
            for (int g = 3; g >= 1; g--) {
                stroke.setStrokeWidth(look.dp(2.4f * g));
                stroke.setColor((Math.round(150 * glow / g) << 24) | look.accent & 0xFFFFFF);
                c.drawRoundRect(t2, rad, rad, stroke);
            }
        }
        int ink = look.dark && !look.themed() ? 0xFFF1F3F4 : 0xFF1F2023;
        fill.setColor(down ? look.pressed : pillBody());
        c.drawRoundRect(t2, rad, rad, fill);
        if (glow > 0 && filled > 0 || shine > 0 && shine < 3) {
            c.save();
            path.reset();
            path.addRoundRect(t2, rad, rad, Path.Direction.CW);
            c.clipPath(path);
            float w = t2.width() * filled;
            fill.setColor(Math.round(0x66 * Math.min(1, glow * 1.6f)) << 24 | look.accent & 0xFFFFFF);
            if (rtl) c.drawRect(t2.right - w, t2.top, t2.right, t2.bottom, fill); else c.drawRect(t2.left, t2.top, t2.left + w, t2.bottom, fill);
            if (shine > 0 && shine < 3) {
                float hb = look.dp(26), x = t2.right + hb - shine % 1 * (t2.width() + 2 * hb);
                tmp.set(x - hb, t2.top, x + hb, t2.bottom);
                c.drawBitmap(KeepFx.light(look.accent), null, tmp, shinePaint);
            }
            c.restore();
        }
        float s0 = look.dp(16), ix = rtl ? t2.right - look.dp(12) - s0 / 2f : t2.left + look.dp(12) + s0 / 2f, cy = t2.centerY();
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setColor(look.accent);
        stroke.setStrokeWidth(look.dp(1.8f));
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        if (done) {
            c.drawLine(ix - s0 * 0.36f, cy + s0 * 0.02f, ix - s0 * 0.08f, cy + s0 * 0.3f, stroke);
            c.drawLine(ix - s0 * 0.08f, cy + s0 * 0.3f, ix + s0 * 0.4f, cy - s0 * 0.28f, stroke);
        } else if (s.n == 1) {
            tmp.set(ix - s0 * 0.36f, cy - s0 * 0.06f, ix + s0 * 0.36f, cy + s0 * 0.46f);
            fill.setColor(look.accent);
            c.drawRoundRect(tmp, look.dp(2.5f), look.dp(2.5f), fill);
            tmp.set(ix - s0 * 0.22f, cy - s0 * 0.44f, ix + s0 * 0.22f, cy + s0 * 0.14f);
            c.drawArc(tmp, 180, 180, false, stroke);
        } else {
            tmp.set(ix - s0 * 0.28f, cy - s0 * 0.48f, ix + s0 * 0.28f, cy + s0 * 0.48f);
            c.drawRoundRect(tmp, look.dp(3), look.dp(3), stroke);
            c.drawLine(ix - s0 * 0.06f, cy + s0 * 0.28f, ix + s0 * 0.06f, cy + s0 * 0.28f, stroke);
        }
        text.setTypeface(look.font);
        text.setTextSize(look.dp(KEEP_SP));
        text.setColor(ink);
        text.setTextAlign(rtl ? Paint.Align.RIGHT : Paint.Align.LEFT);
        float x = rtl ? ix - s0 / 2f - look.dp(8) : ix + s0 / 2f + look.dp(8), room = rtl ? x - t2.left - look.dp(12) : t2.right - look.dp(12) - x;
        CharSequence t = TextUtils.ellipsize(s.text, text, Math.max(10, room), TextUtils.TruncateAt.END);
        Paint.FontMetrics fm = text.getFontMetrics();
        c.drawText(t, 0, t.length(), x, cy - (fm.ascent + fm.descent) / 2f, text);
        text.setTextAlign(Paint.Align.CENTER);
    }

    private void drawItem(Canvas c, int i, float ts) {
        if (items.get(i).kind == Suggester.Sug.KEEP) { drawKeep(c, i); return; }
        {
            Suggester.Sug s = items.get(i);
            RectF r = cells.get(i);
            if (i == pressed) {
                tmp.set(r.left + look.dp(2), r.top + look.dp(4), r.right - look.dp(2), r.bottom - look.dp(4));
                fill.setColor(look.pressed & 0x66FFFFFF);
                c.drawRoundRect(tmp, look.dp(10), look.dp(10), fill);
            }
            boolean fix = s.kind == Suggester.Sug.CORRECTION;
            text.setColor(s.kind == Suggester.Sug.PHRASE || s.kind == Suggester.Sug.EMOJI_X || fix ? look.barAccent : look.barText);
            text.setTextSize(ts);
            text.setTypeface(look.font);
            text.setFakeBoldText(i == 0 && s.kind != Suggester.Sug.EMOJI_X);  // as 3.1 drew the first suggestion
            CharSequence t = TextUtils.ellipsize(s.text, text, r.width() - look.dp(10), TextUtils.TruncateAt.END);
            Paint.FontMetrics fm = text.getFontMetrics();
            c.drawText(t, 0, t.length(), r.centerX(), r.centerY() - (fm.ascent + fm.descent) / 2f, text);
            if (fix) {
                // 3.1.16: a thin line under it tells the right spelling (it swaps his word) from a word that comes next
                float half = text.measureText(t, 0, t.length()) / 2f, y = r.centerY() - (fm.ascent + fm.descent) / 2f + look.dp(6);
                fill.setColor(look.barAccent);
                c.drawRoundRect(r.centerX() - half, y, r.centerX() + half, y + look.dp(1.6f), look.dp(1), look.dp(1), fill);
            }
            text.setFakeBoldText(false);
            if (i < items.size() - 1) {
                RectF nx = cells.get(i + 1);
                float x = nx.left > r.left ? r.right : r.left;
                fill.setColor(look.barSep);
                c.drawRect(x - look.dp(0.5f), r.top + look.dp(12), x + look.dp(0.5f), r.bottom - look.dp(12), fill);
            }
        }
    }

    private final Paint fade = new Paint();

    /** Fades at the row's ends: «more» on the reading end while words wait there, «back» on the start once slid. */
    private void drawFade(Canvas c, boolean more, boolean back) {
        int bg = look.themed() ? 0x00000000 : look.bg;
        int solid = (bg & 0x00FFFFFF) | 0xE6000000, clear = bg & 0x00FFFFFF;
        float fw = look.dp(18);
        RectF a = wordsArea;
        // reading end: the left in Arabic
        float endX = rtl ? a.left : a.right, startEdge = rtl ? a.right : a.left;
        if (look.themed()) return;   // over a picture theme a fade would show as a band
        if (more) {
            fade.setShader(new android.graphics.LinearGradient(endX, 0, rtl ? endX + fw : endX - fw, 0, solid, clear, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(Math.min(endX, rtl ? endX + fw : endX - fw), a.top, Math.max(endX, rtl ? endX + fw : endX - fw), a.bottom, fade);
        }
        if (back) {
            fade.setShader(new android.graphics.LinearGradient(startEdge, 0, rtl ? startEdge - fw : startEdge + fw, 0, solid, clear, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(Math.min(startEdge, rtl ? startEdge - fw : startEdge + fw), a.top, Math.max(startEdge, rtl ? startEdge - fw : startEdge + fw), a.bottom, fade);
        }
        fade.setShader(null);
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
        RectF r = chipCell;
        RectF closeCell = chipClose;
        float rad = r.height() / 2f;
        fill.setStyle(Paint.Style.FILL);
        int body = look.dark && !look.themed() ? 0xFF3A3C41 : 0xFFFFFFFF;
        fill.setColor(pressedChip ? look.pressed : body);
        c.drawRoundRect(r, rad, rad, fill);
        // paste icon on the reading start side; a picture shows itself there (3.1.9)
        float s = look.dp(17), iconX = rtl ? r.right - look.dp(12) - s / 2f : r.left + look.dp(12) + s / 2f;
        if (chip.kind == Suggester.Sug.PIC) {
            float th = r.height() - look.dp(8), tw = th;
            float tl = rtl ? r.right - look.dp(6) - tw : r.left + look.dp(6);
            t2.set(tl, r.centerY() - th / 2f, tl + tw, r.centerY() + th / 2f);
            c.save();
            path.reset();
            path.addRoundRect(t2, look.dp(6), look.dp(6), Path.Direction.CW);
            c.clipPath(path);
            if (chipThumb != null) {
                // centre-crop into the square
                float bw = chipThumb.getWidth(), bh = chipThumb.getHeight(), k = Math.max(tw / bw, th / bh);
                float dw = bw * k, dh = bh * k;
                tmp.set(t2.centerX() - dw / 2f, t2.centerY() - dh / 2f, t2.centerX() + dw / 2f, t2.centerY() + dh / 2f);
                c.drawBitmap(chipThumb, null, tmp, null);
            } else {
                fill.setColor(0xFFDADCE0);
                c.drawRect(t2, fill);
            }
            c.restore();
            iconX = rtl ? t2.left + s / 2f - look.dp(2) : t2.right - s / 2f + look.dp(2);
        } else drawPasteIcon(c, iconX, r.centerY(), s, look.accent);
        // the text between the icon and the ×
        text.setTypeface(look.font);
        text.setTextSize(look.dp(14.5f));
        text.setColor(look.dark && !look.themed() ? 0xFFF1F3F4 : 0xFF1F2023);
        float l = rtl ? closeCell.right + look.dp(2) : iconX + s / 2f + look.dp(8);
        float rr = rtl ? iconX - s / 2f - look.dp(8) : closeCell.left - look.dp(2);
        CharSequence t = TextUtils.ellipsize(chip.text, text, Math.max(10, rr - l), TextUtils.TruncateAt.END);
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
        if (fixedLast && !toolsShown() && !emojiShown() && x >= fixedCell.left && x < fixedCell.right) return items.size() - 1;
        if (!toolsShown() && !emojiShown() && !wordsArea.isEmpty() && (x < wordsArea.left || x >= wordsArea.right)) return -1;
        for (int i = 0; i < cells.size(); i++) { RectF r = cells.get(i); if (x >= r.left && x < r.right) return i; }
        return -1;
    }

    private boolean inWords(float x) {
        return !toolsShown() && !emojiShown() && slideMax > 0 && x >= wordsArea.left && x < wordsArea.right;
    }

    private boolean onClose(float x) { RectF cc = closeCell(); return cc != null && x >= cc.left && x <= cc.right; }

    private boolean onChip(float x) { return clipShown() && x >= chipCell.left && x < chipCell.right && !onClose(x); }

    int downs;
    /** Test hook: the last slide. */
    String slideLine = "-";
    /** Test line: what the last touch on the bar did (where it went down, its moves, how it ended). */
    String gesture = "-";
    private int moves;

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) downs++;
        float x = e.getX();
        if (vt == null) vt = VelocityTracker.obtain();
        vt.addMovement(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                gesture = "down " + Math.round(x) + " in " + (inWords(x) ? 1 : 0) + " max " + Math.round(slideMax) + " area "
                        + Math.round(wordsArea.left) + ".." + Math.round(wordsArea.right) + " tool " + toolAt(x) + " chip " + (onChip(x) ? 1 : 0);
                moves = 0;
                // 3.1.12: a finger on moving words stops them; that touch picks nothing
                flingStopped = !scroller.isFinished();
                scroller.forceFinished(true);
                downX = x;
                slideAtDown = slide;
                sliding = false;
                pressedClose = onClose(x);
                if (pressedClose) { pressed = -1; pressedTool = -1; invalidate(); return true; }
                pressedChip = onChip(x);
                if (pressedChip) { pressed = -1; pressedTool = -1; invalidate(); return true; }
                pressedAct = actAt(x);
                if (pressedAct >= 0) { pressed = -1; pressedTool = -1; invalidate(); return true; }
                pressedTool = toolAt(x);
                pressed = pressedTool >= 0 ? -1 : at(x);
                longDone = false;
                removeCallbacks(longTask);
                if (pressed >= 0) postDelayed(longTask, LONG_MS);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                moves++;
                if (!sliding && inWords(downX) && Math.abs(x - downX) > touchSlop && !pressedClose && !pressedChip && pressedTool < 0) {
                    sliding = true;
                    pressed = -1;
                    removeCallbacks(longTask);
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (sliding) {
                    // in Arabic the row goes on to the left: the finger moving right brings the next words in
                    setSlide(slideAtDown + (rtl ? x - downX : downX - x));
                    return true;
                }
                if (pressed >= 0 && at(x) != pressed) { pressed = -1; removeCallbacks(longTask); invalidate(); }
                if (pressedTool >= 0 && toolAt(x) != pressedTool) { pressedTool = -1; invalidate(); }
                if (pressedClose && !onClose(x)) { pressedClose = false; invalidate(); }
                if (pressedChip && !onChip(x)) { pressedChip = false; invalidate(); }
                if (pressedAct >= 0 && actAt(x) != pressedAct) { pressedAct = -1; invalidate(); }
                return true;
            case MotionEvent.ACTION_CANCEL:
                gesture += " | cancel after " + moves + " moves" + (sliding ? " sliding" : "");
                moved();
                sliding = false;
                pressed = -1; pressedTool = -1; pressedClose = false; pressedChip = false; pressedAct = -1;
                removeCallbacks(longTask);
                if (vt != null) { vt.recycle(); vt = null; }
                invalidate();
                return true;
            case MotionEvent.ACTION_UP: {
                gesture += " | up " + Math.round(x) + " after " + moves + " moves" + (sliding ? " sliding" : "");
                moved();
                if (sliding) {
                    sliding = false;
                    vt.computeCurrentVelocity(1000);
                    float v = vt.getXVelocity() * (rtl ? 1 : -1);
                    if (Math.abs(v) > android.view.ViewConfiguration.get(getContext()).getScaledMinimumFlingVelocity()) {
                        scroller.fling(Math.round(slide), 0, Math.round(-v * -1), 0, 0, Math.round(slideMax), 0, 0);
                        postInvalidateOnAnimation();
                    }
                    slideLine = "slid " + Math.round(slide) + " of " + Math.round(slideMax);
                    vt.recycle(); vt = null;
                    return true;
                }
                vt.recycle(); vt = null;
                if (flingStopped && pressed >= 0) { pressed = -1; flingStopped = false; invalidate(); return true; }
                if (pressedClose) {
                    pressedClose = false;
                    invalidate();
                    if (onClose(x) && listener != null) {
                        if (clipShown()) listener.onClipClose(chip);
                        else if (!items.isEmpty()) listener.onClipClose(items.get(0));
                    }
                    return true;
                }
                if (pressedChip) {
                    pressedChip = false;
                    invalidate();
                    if (onChip(x) && listener != null && chip != null) listener.onPick(chip);
                    return true;
                }
                if (pressedAct >= 0) {
                    int k = pressedAct;
                    pressedAct = -1;
                    invalidate();
                    if (actAt(x) == k && k < acts.size() && listener != null) listener.onChipAct(acts.get(k)[0]);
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
        }
        return true;
    }
}
