package ly.emad.midad.app;

import android.content.Context;
import android.graphics.DashPathEffect;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** The key's long-press list in the key card, laid out like the real popup (3.1.1, his words «ترتيب حروف الي بالضغط المطول
 *  نبيهم بالعرض زي ما هوا يظهرلي عند ضغط المطول» and «مجرد ما نضغط على الحرف مطولا ونشيله بصبعي، نغير ترتيب بتاعها يمين
 *  ويسار»): left to right, the first cell (the one under the finger in the popup) in blue, more rows above when it doesn't fit.
 *  Tap a cell to pick it; hold it and slide left or right to move it. A corner symbol that is hidden on the key shows dashed
 *  with «مخفي». */
final class LongRow extends ViewGroup {
    interface Listener {
        void picked(int i);
        void moved(int from, int to);
    }

    private final List<TextView> cells = new ArrayList<>();
    private final int cw, ch, gap;
    private int perRow = 1, rows = 1, offX;
    private Listener listener;
    private int selected = -1;

    // drag
    private int dragFrom = -1, dragTo = -1;
    private float downX, downY;
    private boolean holding;
    private final Runnable startHold = this::startDrag;

    LongRow(Context c) {
        super(c);
        cw = Ui.dp(c, 46);
        ch = Ui.dp(c, 54);
        gap = Ui.dp(c, 6);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setClipChildren(false);
        int p = Ui.dp(c, 8);
        setPadding(p, p, p, p);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFFFFFFFF);
        bg.setCornerRadius(Ui.dp(c, 14));
        setBackground(bg);
    }

    /** items in popup order; hiddenFirst = the first item is a corner symbol hidden on the key. */
    void set(List<String> items, boolean hiddenFirst, int selected, Listener l) {
        listener = l;
        this.selected = selected;
        removeAllViews();
        cells.clear();
        for (int i = 0; i < items.size(); i++) {
            String s = items.get(i);
            FrameLayout cell = new FrameLayout(getContext());
            TextView t = Ui.text(getContext(), ly.emad.midad.kb.TextLogic.onCircle(s), 22, 500, 0xFF1C2230);
            t.setGravity(Gravity.CENTER);
            t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            boolean first = i == 0, hid = first && hiddenFirst;
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(Ui.dp(getContext(), 10));
            g.setColor(first ? Ui.GOLD : 0xFFF1F2F5);
            if (hid) { g.setColor(0xFFF1F2F5); g.setStroke(Ui.dp(getContext(), 2), Ui.GOLD, Ui.dp(getContext(), 5), Ui.dp(getContext(), 4)); }
            if (i == selected) g.setStroke(Ui.dp(getContext(), 2.5f), 0xFF1C2230);
            t.setBackground(g);
            if (first && !hid) t.setTextColor(0xFFFFFFFF);
            t.setContentDescription("اختيار " + s + (hid ? " مخفي" : "") + (first ? " الأول" : ""));
            final int idx = i;
            t.setOnClickListener(v -> { if (listener != null) listener.picked(idx); });
            cell.addView(t, new FrameLayout.LayoutParams(-1, -1));
            if (hid) {
                TextView tag = Ui.text(getContext(), "مخفي", 9.5f, 600, Ui.GOLD);
                tag.setGravity(Gravity.CENTER);
                FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
                tl.bottomMargin = Ui.dp(getContext(), 2);
                cell.addView(tag, tl);
            }
            addView(cell);
            cells.add(t);
        }
        requestLayout();
    }

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws);
        int inner = w - getPaddingLeft() - getPaddingRight();
        perRow = Math.max(1, (inner + gap) / (cw + gap));
        int n = Math.max(1, getChildCount());
        perRow = Math.min(perRow, n);
        rows = (n + perRow - 1) / perRow;
        for (int i = 0; i < getChildCount(); i++)
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(ch, MeasureSpec.EXACTLY));
        int used = perRow * cw + (perRow - 1) * gap;
        offX = getPaddingLeft() + Math.max(0, (inner - used) / 2);
        setMeasuredDimension(w, getPaddingTop() + getPaddingBottom() + rows * ch + (rows - 1) * gap);
    }

    /** Top-left of slot i: left to right, the first row at the bottom (nearest the key), like the popup. */
    private int[] slot(int i) {
        int col = i % perRow, row = i / perRow;
        int x = offX + col * (cw + gap);
        int y = getPaddingTop() + (rows - 1 - row) * (ch + gap);
        return new int[]{x, y};
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        for (int i = 0; i < getChildCount(); i++) {
            int[] s = slot(i);
            getChildAt(i).layout(s[0], s[1], s[0] + cw, s[1] + ch);
        }
    }

    private int at(float x, float y) {
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (x >= v.getLeft() && x < v.getRight() && y >= v.getTop() && y < v.getBottom()) return i;
        }
        return -1;
    }

    private int nearest(float x, float y) {
        int best = -1;
        double bd = Double.MAX_VALUE;
        for (int i = 0; i < getChildCount(); i++) {
            int[] s = slot(i);
            double d = Math.hypot(x - (s[0] + cw / 2f), y - (s[1] + ch / 2f));
            if (d < bd) { bd = d; best = i; }
        }
        return best;
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                dragFrom = at(downX, downY);
                holding = false;
                if (dragFrom >= 0 && getChildCount() > 1) postDelayed(startHold, 350);
                return false;
            case MotionEvent.ACTION_MOVE:
                if (holding) return true;
                if (Math.hypot(e.getX() - downX, e.getY() - downY) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) removeCallbacks(startHold);
                return false;
            default:
                removeCallbacks(startHold);
                return holding;
        }
    }

    private void startDrag() {
        if (dragFrom < 0) return;
        holding = true;
        dragTo = dragFrom;
        getParent().requestDisallowInterceptTouchEvent(true);
        View v = getChildAt(dragFrom);
        v.setElevation(Ui.dp(getContext(), 8));
        v.animate().scaleX(1.18f).scaleY(1.18f).setDuration(120).start();
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!holding) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) removeCallbacks(startHold);
            return true;
        }
        View v = getChildAt(dragFrom);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_MOVE: {
                v.setTranslationX(e.getX() - downX);
                v.setTranslationY(e.getY() - downY);
                int to = nearest(e.getX(), e.getY());
                if (to != dragTo && to >= 0) {
                    dragTo = to;
                    // the others slide to where they will be
                    for (int i = 0; i < getChildCount(); i++) {
                        if (i == dragFrom) continue;
                        int j = i;
                        if (dragFrom < dragTo && i > dragFrom && i <= dragTo) j = i - 1;
                        if (dragTo < dragFrom && i >= dragTo && i < dragFrom) j = i + 1;
                        int[] s = slot(j), o = slot(i);
                        getChildAt(i).animate().translationX(s[0] - o[0]).translationY(s[1] - o[1]).setDuration(110).start();
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                holding = false;
                int from = dragFrom, to = dragTo;
                dragFrom = dragTo = -1;
                for (int i = 0; i < getChildCount(); i++) {
                    View c = getChildAt(i);
                    c.animate().cancel();
                    c.setTranslationX(0);
                    c.setTranslationY(0);
                    c.setScaleX(1f);
                    c.setScaleY(1f);
                    c.setElevation(0);
                }
                if (e.getActionMasked() == MotionEvent.ACTION_UP && from >= 0 && to >= 0 && from != to && listener != null) listener.moved(from, to);
                return true;
            }
        }
        return true;
    }

    /** Screen centres of the cells, for the test file. */
    void testLines(StringBuilder sb, List<String> items) {
        int[] loc = new int[2];
        for (int i = 0; i < getChildCount() && i < items.size(); i++) {
            View v = getChildAt(i);
            if (v.getWidth() <= 0) continue;
            v.getLocationOnScreen(loc);
            sb.append("long_cell ").append(i).append(' ').append(loc[0] + v.getWidth() / 2).append(' ').append(loc[1] + v.getHeight() / 2)
                    .append(' ').append(items.get(i).replace('\n', ' ')).append('\n');
        }
    }
}
