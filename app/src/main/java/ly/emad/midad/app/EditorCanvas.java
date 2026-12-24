package ly.emad.midad.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;

import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.core.Prefs;
import ly.emad.midad.kb.Cmd;
import ly.emad.midad.kb.Design;
import ly.emad.midad.kb.KeyDef;
import ly.emad.midad.kb.KeyboardView;
import ly.emad.midad.kb.Look;

/** The key editor's canvas: one page of the design drawn by the keyboard's own {@link KeyboardView#preview} (same proportions,
 *  theme and key colours as the keyboard), with selection, drag and drop on top.
 *  - tap a key = select it (gold outline);
 *  - drag a key (move past the touch slop, or hold then move) = it lifts and follows the finger; a gold marker shows where it
 *    will land between two keys of any row; an empty row shows as a dashed «اسحب زر لهنا» place; the «+ صف جديد» strip under
 *    the last row makes a new row with it.
 *  Touches that start off the keys go to the page (it scrolls). */
final class EditorCanvas extends ViewGroup {
    interface Listener {
        void onSelect(String id);
        /** Drop key id in (row, index): index among that row's keys without the dragged one. */
        void onDrop(String id, int row, int index);
        void onDropNewRow(String id);
        /** Geometry changed (layout, preview rebuilt): the test file is written again. */
        void onGeometry();
    }

    static final String EMPTY = "__empty";

    private final Listener listener;
    private View preview;
    private Design work;
    private String page = "ar";
    private String selected;
    private Prefs.Src src;

    // geometry in this view's coordinates
    final List<KeyDef> keys = new ArrayList<>();
    final List<RectF> rects = new ArrayList<>();
    final List<Integer> rowOf = new ArrayList<>(), idxOf = new ArrayList<>();
    final RectF strip = new RectF();
    int rowCount;

    // touch
    private final int slop;
    private float downX, downY, fx, fy;
    private int downKey = -1;
    private boolean dragging, moved;
    private final Runnable longPress = () -> { if (downKey >= 0 && !dragging) startDrag(); };
    // drop target
    private boolean tNew;
    private int tRow = -1, tIndex = -1;
    private float tX, tTop, tBottom;
    private RectF tEmpty;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG),
            dash = new Paint(Paint.ANTI_ALIAS_FLAG), label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d1;
    private int bg;
    private String bgTheme;

    EditorCanvas(Context c, Listener l) {
        super(c);
        listener = l;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        d1 = c.getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setLayoutDirection(LAYOUT_DIRECTION_LTR); // the keyboard is laid out left to right, like on the phone
        stroke.setStyle(Paint.Style.STROKE);
        dash.setStyle(Paint.Style.STROKE);
        dash.setStrokeWidth(1.5f * d1);
        dash.setPathEffect(new DashPathEffect(new float[]{7 * d1, 5 * d1}, 0));
        label.setTextAlign(Paint.Align.CENTER);
        setContentDescription("لوحة تعديل الأزرار");
    }

    String page() { return page; }

    /** Shows page of the design (draws again from scratch). */
    void show(Design work, String page, String selected, Prefs.Src src) {
        this.work = work;
        this.page = page;
        this.selected = selected;
        this.src = src;
        cancelDrag();
        Design disp = new Design();
        List<List<KeyDef>> rows = work.rows(page);
        List<List<KeyDef>> dr = disp.rows(page);
        for (int r = 0; r < rows.size(); r++) {
            List<KeyDef> row = rows.get(r);
            List<KeyDef> copy = new ArrayList<>(row);
            if (row.isEmpty()) copy.add(placeholder(r));
            dr.add(copy);
        }
        String theme = src.s(Prefs.THEME, "");
        if (!theme.equals(bgTheme)) { bg = new Look(getContext(), src).bg; bgTheme = theme; }
        if (preview != null) removeView(preview);
        preview = KeyboardView.preview(getContext(), disp, page, src);
        preview.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(preview);
        // the display rows in drawing order (every row has at least one key: an empty row has the placeholder)
        keys.clear(); rowOf.clear(); idxOf.clear(); rects.clear();
        for (int r = 0; r < dr.size(); r++)
            for (int i = 0; i < dr.get(r).size(); i++) { keys.add(dr.get(r).get(i)); rowOf.add(r); idxOf.add(i); }
        rowCount = dr.size();
        requestLayout();
        invalidate();
    }

    void select(String id) {
        selected = id;
        invalidate();
    }

    private KeyDef placeholder(int r) {
        KeyDef k = new KeyDef();
        k.id = EMPTY + r;
        k.label = "صف فارغ — اسحب زرًا إلى هنا";
        k.w = 10f;
        k.ts = 0.75f;
        k.bg = Ui.ga(0x33);
        k.fg = Ui.GOLD2;
        return k;
    }

    static boolean isPlaceholder(KeyDef k) { return k.id.startsWith(EMPTY); }

    // ================================================================== measure / layout
    private int stripH() { return Math.round(46 * d1); }

    private int gap() { return Math.round(8 * d1); }

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws);
        if (MeasureSpec.getMode(ws) == MeasureSpec.UNSPECIFIED || w <= 0) w = getResources().getDisplayMetrics().widthPixels;
        int ph = 0;
        if (preview != null) {
            preview.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            ph = preview.getMeasuredHeight();
        }
        setMeasuredDimension(w, ph + gap() + stripH() + gap());
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l;
        int ph = preview == null ? 0 : preview.getMeasuredHeight();
        if (preview != null) preview.layout(0, 0, w, ph);
        float pad = 6 * d1;
        strip.set(pad, ph + gap(), w - pad, ph + gap() + stripH());
        capture();
        // the phone's edge «back» gesture must not steal a key drag (Android honours up to 200dp per edge)
        int ex = Math.min(b - t, Math.round(200 * d1));
        java.util.List<android.graphics.Rect> rs = new java.util.ArrayList<>();
        rs.add(new android.graphics.Rect(0, 0, w, ex));
        setSystemGestureExclusionRects(rs);
    }

    /** Key rectangles from the preview (it lays them out during its own layout). */
    private void capture() {
        rects.clear();
        if (preview instanceof KeyboardView) {
            List<RectF> rs = ((KeyboardView) preview).keyRects();
            List<KeyDef> ks = ((KeyboardView) preview).keys();
            if (rs.size() == keys.size()) {
                for (int i = 0; i < rs.size(); i++) {
                    RectF q = rs.get(i);
                    q.offset(preview.getLeft(), preview.getTop());
                    rects.add(q);
                }
                // same objects in the same order (identity check: the preview draws our display rows)
                for (int i = 0; i < ks.size(); i++) if (ks.get(i) != keys.get(i)) { rects.clear(); break; }
            }
        }
        listener.onGeometry();
        invalidate();
    }

    // ================================================================== touch
    @Override public boolean onInterceptTouchEvent(MotionEvent e) { return true; }

    private int hit(float x, float y) {
        for (int i = 0; i < rects.size(); i++) if (rects.get(i).contains(x, y) && !isPlaceholder(keys.get(i))) return i;
        return -1;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = fx = x;
                downY = fy = y;
                moved = false;
                dragging = false;
                downKey = hit(x, y);
                if (downKey < 0) return false; // off the keys: the page scrolls
                getParent().requestDisallowInterceptTouchEvent(true);
                postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
                return true;
            case MotionEvent.ACTION_MOVE:
                fx = x;
                fy = y;
                if (!moved && Math.hypot(x - downX, y - downY) > slop) moved = true;
                if (!dragging && moved && downKey >= 0) startDrag();
                if (dragging) { target(x, y); invalidate(); }
                return true;
            case MotionEvent.ACTION_UP:
                removeCallbacks(longPress);
                if (dragging) {
                    target(x, y);
                    String id = keys.get(downKey).id;
                    boolean nr = tNew;
                    int row = tRow, idx = tIndex;
                    cancelDrag();
                    if (nr) listener.onDropNewRow(id);
                    else if (row >= 0) listener.onDrop(id, row, idx);
                } else if (downKey >= 0 && !moved) {
                    listener.onSelect(keys.get(downKey).id);
                }
                downKey = -1;
                return true;
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(longPress);
                cancelDrag();
                downKey = -1;
                return true;
            default:
                return true;
        }
    }

    private void startDrag() {
        if (downKey < 0 || downKey >= rects.size()) return;
        dragging = true;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        target(fx, fy);
        invalidate();
    }

    private void cancelDrag() {
        dragging = false;
        tNew = false;
        tRow = tIndex = -1;
        tEmpty = null;
        invalidate();
    }

    boolean dragging() { return dragging; }

    /** Where a drop at (x, y) lands. */
    private void target(float x, float y) {
        tNew = false;
        tEmpty = null;
        tRow = tIndex = -1;
        if (y >= strip.top - gap() / 2f || rowCount == 0) { tNew = true; return; }
        // the row whose band holds y (else the nearest)
        int best = 0;
        float bd = Float.MAX_VALUE;
        float[] top = new float[rowCount], bot = new float[rowCount];
        for (int r = 0; r < rowCount; r++) { top[r] = Float.MAX_VALUE; bot[r] = -Float.MAX_VALUE; }
        for (int i = 0; i < rects.size(); i++) {
            int r = rowOf.get(i);
            top[r] = Math.min(top[r], rects.get(i).top);
            bot[r] = Math.max(bot[r], rects.get(i).bottom);
        }
        for (int r = 0; r < rowCount; r++) {
            if (top[r] == Float.MAX_VALUE) continue;
            float dd = y < top[r] ? top[r] - y : (y > bot[r] ? y - bot[r] : 0);
            if (dd < bd) { bd = dd; best = r; }
        }
        tRow = best;
        tTop = top[best];
        tBottom = bot[best];
        // the keys of that row without the dragged one, left to right
        List<RectF> rr = new ArrayList<>();
        for (int i = 0; i < rects.size(); i++) {
            if (rowOf.get(i) != best || i == downKey) continue;
            if (isPlaceholder(keys.get(i))) { tEmpty = rects.get(i); tIndex = 0; return; }
            rr.add(rects.get(i));
        }
        int idx = 0;
        for (RectF q : rr) if (q.centerX() < x) idx++;
        tIndex = idx;
        if (rr.isEmpty()) {
            RectF own = rects.get(downKey);
            tX = own.centerX();
        } else if (idx == 0) tX = rr.get(0).left;
        else if (idx == rr.size()) tX = rr.get(rr.size() - 1).right;
        else tX = (rr.get(idx - 1).right + rr.get(idx).left) / 2f;
    }

    // ================================================================== drawing
    @Override protected void onDraw(Canvas c) {
        float r = 14 * d1;
        fill.setColor(bg);
        float ph = preview == null ? 0 : preview.getMeasuredHeight();
        c.drawRoundRect(0, 0, getWidth(), ph, r, r, fill);
    }

    @Override protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);
        // the «+ صف جديد» strip
        boolean hot = dragging && tNew;
        fill.setColor(hot ? Ui.ga(0x55) : Ui.ga(0x14));
        float sr = 12 * d1;
        c.drawRoundRect(strip, sr, sr, fill);
        dash.setColor(hot ? Ui.GOLD2 : Ui.ga(0x88));
        c.drawRoundRect(strip, sr, sr, dash);
        label.setColor(Ui.GOLD2);
        label.setTextSize(13.5f * d1);
        label.setFakeBoldText(true);
        c.drawText(dragging ? "+ صف جديد (افلت هنا)" : "+ صف جديد — اسحب زرًا إلى هنا", strip.centerX(),
                strip.centerY() - (label.descent() + label.ascent()) / 2, label);
        label.setFakeBoldText(false);
        // empty rows get a dashed edge
        for (int i = 0; i < rects.size(); i++) if (isPlaceholder(keys.get(i))) {
            RectF q = rects.get(i);
            dash.setColor(tEmpty == q && dragging ? Ui.GOLD2 : Ui.ga(0x88));
            c.drawRoundRect(q.left + 3 * d1, q.top + 3 * d1, q.right - 3 * d1, q.bottom - 3 * d1, 8 * d1, 8 * d1, dash);
        }
        // a gold dot on every key that has a command on its long press (his card: «نقطة ذهبية على الزر اللي عنده أمر»)
        fill.setColor(Ui.GOLD2);
        for (int i = 0; i < rects.size(); i++) {
            KeyDef k = keys.get(i);
            if (isPlaceholder(k) || k.longCmd == null || k.longCmd.isEmpty()) continue;
            RectF q = rects.get(i);
            c.drawCircle(q.left + 7 * d1, q.top + 7 * d1, 3.2f * d1, fill);
        }
        // selection
        if (selected != null && !dragging) {
            for (int i = 0; i < rects.size(); i++) if (keys.get(i).id.equals(selected)) {
                RectF q = rects.get(i);
                fill.setColor(Ui.ga(0x2E));
                c.drawRoundRect(q.left + d1, q.top + d1, q.right - d1, q.bottom - d1, 9 * d1, 9 * d1, fill);
                stroke.setColor(Ui.GOLD);
                stroke.setStrokeWidth(2.5f * d1);
                c.drawRoundRect(q.left + 1.5f * d1, q.top + 1.5f * d1, q.right - 1.5f * d1, q.bottom - 1.5f * d1, 9 * d1, 9 * d1, stroke);
            }
        }
        if (!dragging || downKey < 0 || downKey >= rects.size()) return;
        // the lifted key's place
        RectF own = rects.get(downKey);
        fill.setColor((bg & 0x00FFFFFF) | 0xB0000000);
        c.drawRoundRect(own, 8 * d1, 8 * d1, fill);
        dash.setColor(Ui.ga(0x88));
        c.drawRoundRect(own.left + 3 * d1, own.top + 3 * d1, own.right - 3 * d1, own.bottom - 3 * d1, 8 * d1, 8 * d1, dash);
        // insertion marker
        if (!tNew && tEmpty == null && tRow >= 0) {
            stroke.setColor(Ui.GOLD2);
            stroke.setStrokeWidth(3.5f * d1);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(tX, tTop + 3 * d1, tX, tBottom - 3 * d1, stroke);
            fill.setColor(Ui.GOLD2);
            c.drawCircle(tX, tTop + 3 * d1, 4 * d1, fill);
            c.drawCircle(tX, tBottom - 3 * d1, 4 * d1, fill);
        }
        // the ghost under the finger (a little above it, so the finger doesn't hide it)
        KeyDef k = keys.get(downKey);
        float gw = Math.max(own.width(), 36 * d1) * 1.12f, gh = own.height() * 1.12f;
        float cx = Math.max(gw / 2, Math.min(getWidth() - gw / 2, fx));
        float cy = Math.max(gh / 2, Math.min(getHeight() - gh / 2, fy - gh * 0.6f));
        RectF g = new RectF(cx - gw / 2, cy - gh / 2, cx + gw / 2, cy + gh / 2);
        fill.setColor(0x55000000);
        c.drawRoundRect(g.left + 2 * d1, g.top + 4 * d1, g.right + 2 * d1, g.bottom + 4 * d1, 10 * d1, 10 * d1, fill);
        fill.setColor(k.bg != 0 ? (k.bg | 0xFF000000) : Ui.CARD2);
        c.drawRoundRect(g, 10 * d1, 10 * d1, fill);
        stroke.setColor(Ui.GOLD);
        stroke.setStrokeWidth(2 * d1);
        c.drawRoundRect(g, 10 * d1, 10 * d1, stroke);
        label.setColor(k.fg != 0 ? k.fg : Ui.TEXT);
        label.setTextSize(Math.min(gh * 0.42f, 20 * d1));
        String s = name(k);
        float tw = label.measureText(s);
        if (tw > gw - 8 * d1) label.setTextSize(label.getTextSize() * (gw - 8 * d1) / tw);
        c.drawText(s, g.centerX(), g.centerY() - (label.descent() + label.ascent()) / 2, label);
    }

    /** What a key shows, in words (commands by their Arabic name). */
    static String name(KeyDef k) {
        if (k.label != null && !k.label.isEmpty()) return k.label;
        if (k.isCmd()) {
            if (Cmd.SPACE.equals(k.cmd)) return "مسافة";
            if (Cmd.SYMBOLS.equals(k.cmd)) return "?123";
            if (Cmd.LETTERS.equals(k.cmd)) return "أبج";
            if (Cmd.TASHKEEL.equals(k.cmd)) return "\u0651";
            if (Cmd.TATWEEL.equals(k.cmd)) return "ـ";
            if (Cmd.NEXT.equals(k.cmd)) return "›";
            if (Cmd.PREV.equals(k.cmd)) return "‹";
            if (Cmd.DELETE.equals(k.cmd)) return "⌫";
            if (Cmd.ENTER.equals(k.cmd)) return "↵";
            if (Cmd.SHIFT.equals(k.cmd)) return "⇧";
            return Cmd.name(k.cmd);
        }
        return k.out == null ? "" : k.out;
    }

    // ================================================================== test lines
    /** editor.tsv lines in screen pixels: every key, every empty row, and the new-row strip. */
    void testLines(StringBuilder sb) {
        int[] loc = new int[2];
        getLocationOnScreen(loc);
        for (int i = 0; i < rects.size(); i++) {
            RectF q = rects.get(i);
            KeyDef k = keys.get(i);
            boolean ph = isPlaceholder(k);
            sb.append(ph ? "emptyrow" : k.id).append('\t').append(page).append('\t').append(rowOf.get(i)).append('\t')
                    .append(ph ? "-" : String.valueOf(idxOf.get(i))).append('\t');
            coords(sb, q, loc);
            if (!ph && k.longCmd != null && !k.longCmd.isEmpty()) sb.append("dot\t").append(k.id).append('\n');
        }
        sb.append("newrow\t").append(page).append("\t-\t-\t");
        coords(sb, strip, loc);
    }

    private static void coords(StringBuilder sb, RectF q, int[] loc) {
        sb.append(Math.round(loc[0] + q.centerX())).append('\t').append(Math.round(loc[1] + q.centerY())).append('\t')
                .append(Math.round(q.width())).append('\t').append(Math.round(q.height())).append('\n');
    }
}
