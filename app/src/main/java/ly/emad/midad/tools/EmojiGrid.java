package ly.emad.midad.tools;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.widget.OverScroller;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import ly.emad.midad.core.Prefs;
import ly.emad.midad.theme.KTheme;

/** Fast emoji grid drawn on one canvas: sections with headers, vertical scrolling, optional page mode and edge "wheel" effect. */
final class EmojiGrid extends View {
    interface Listener {
        void onTap(String emoji, float x, float y);
        void onLongPress(String emoji, float x, float y);
        void onSection(int index);
        void onSwipePage(int dir);
    }

    static final class Section {
        final String title, empty; final List<String> items;
        int top, rows;
        Section(String title, List<String> items, String empty) { this.title = title; this.items = items; this.empty = empty; }
    }

    private final KTheme t;
    private final List<Section> secs = new ArrayList<>();
    private final Paint ep = new Paint(Paint.ANTI_ALIAS_FLAG), hp = new Paint(Paint.ANTI_ALIAS_FLAG), sel = new Paint(Paint.ANTI_ALIAS_FLAG), pressP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final OverScroller scroller;
    private final GestureDetector gd;
    private Listener listener;
    private int cols = 9, contentH, lastSection = -1;
    private float cell, headerH, padX, scrollY, sizeScale;
    private final boolean wheel;
    private boolean pageMode;
    private Set<String> marked = new HashSet<>();
    private int pressIdx = -1, pressSec = -1;

    EmojiGrid(Context c, KTheme t) {
        super(c);
        this.t = t;
        scroller = new OverScroller(c);
        wheel = Prefs.b(c, "emoji_wheel", true);
        sizeScale = Prefs.i(c, "emoji_size", 100) / 100f;
        ep.setTextAlign(Paint.Align.CENTER);
        try { android.graphics.Typeface tf = ly.emad.midad.theme.EmojiStyles.typeface(c); if (tf != null) ep.setTypeface(tf); } catch (Throwable ignored) { }
        hp.setColor(Ui.sub(t));
        hp.setTypeface(t.arFont);
        hp.setTextSize(Ui.dp(c, 12.5f));
        sel.setColor(Ui.alpha(t.accent, 0.28f));
        pressP.setColor(Ui.alpha(t.text, 0.13f));
        headerH = Ui.dp(c, 30);
        gd = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { scroller.forceFinished(true); hit(e.getX(), e.getY(), true); return true; }
            @Override public boolean onSingleTapUp(MotionEvent e) {
                String s = hitEmoji(e.getX(), e.getY());
                clearPress();
                if (s != null && listener != null) listener.onTap(s, e.getX(), e.getY());
                return true;
            }
            @Override public void onLongPress(MotionEvent e) {
                String s = hitEmoji(e.getX(), e.getY());
                if (s != null && listener != null) listener.onLongPress(s, e.getX(), e.getY());
                clearPress();
            }
            @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                clearPress();
                scrollBy(dy);
                return true;
            }
            @Override public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (a != null && Math.abs(vx) > Math.abs(vy) * 1.6f && Math.abs(vx) > Ui.dp(getContext(), 500) && listener != null) {
                    listener.onSwipePage(vx > 0 ? 1 : -1); // RTL: categories run right-to-left, so a swipe to the right shows the next one
                    return true;
                }
                scroller.fling(0, (int) scrollY, 0, (int) -vy, 0, 0, 0, Math.max(0, contentH - getHeight()));
                postInvalidateOnAnimation();
                return true;
            }
        });
        setLayoutDirection(LAYOUT_DIRECTION_RTL);
    }

    void setListener(Listener l) { listener = l; }
    void setPageMode(boolean p) { pageMode = p; }
    void setMarked(Set<String> m) { marked = m; invalidate(); }

    void setSections(List<Section> s) {
        secs.clear(); secs.addAll(s);
        layoutSections();
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { layoutSections(); }

    private void layoutSections() {
        int w = getWidth();
        if (w == 0) return;
        float target = Ui.dp(getContext(), 44) * Math.max(0.8f, Math.min(1.3f, sizeScale));
        cols = Math.max(6, Math.round(w / target));
        padX = Ui.dp(getContext(), 4);
        cell = (w - padX * 2) / cols;
        ep.setTextSize(cell * 0.66f * Math.min(1.15f, Math.max(0.75f, sizeScale)));
        int y = 0;
        for (Section s : secs) {
            s.top = y;
            s.rows = s.items.isEmpty() ? 0 : (s.items.size() + cols - 1) / cols;
            y += (int) (headerH + (s.items.isEmpty() ? cell * 1.6f : s.rows * cell));
        }
        contentH = y + (int) Ui.dp(getContext(), 8);
        scrollY = Math.max(0, Math.min(scrollY, Math.max(0, contentH - getHeight())));
        if (pending >= 0 && getHeight() > 0 && pending < secs.size()) {
            scrollY = Math.min(secs.get(pending).top, Math.max(0, contentH - getHeight()));
            pending = -1;
        }
    }

    private int pending = -1;

    void scrollToSection(int i, boolean smooth) {
        if (i < 0 || i >= secs.size()) return;
        if (getWidth() == 0 || getHeight() == 0) { pending = i; lastSection = i; return; }
        int target = Math.min(secs.get(i).top, Math.max(0, contentH - getHeight()));
        scroller.forceFinished(true);
        if (smooth) { scroller.startScroll(0, (int) scrollY, 0, (int) (target - scrollY), 260); postInvalidateOnAnimation(); }
        else { scrollY = target; invalidate(); }
        lastSection = i;
    }

    private void scrollBy(float dy) {
        scrollY = Math.max(0, Math.min(scrollY + dy, Math.max(0, contentH - getHeight())));
        invalidate();
        reportSection();
    }

    private void reportSection() {
        int cur = 0;
        for (int i = 0; i < secs.size(); i++) if (secs.get(i).top <= scrollY + headerH) cur = i;
        if (scrollY >= contentH - getHeight() - 2 && !secs.isEmpty() && contentH > getHeight()) {
            // at the very end: keep the section whose header is visible last
            for (int i = 0; i < secs.size(); i++) if (secs.get(i).top < scrollY + getHeight() / 2f) cur = i;
        }
        if (cur != lastSection) { lastSection = cur; if (listener != null) listener.onSection(cur); }
    }

    @Override public void computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollY = scroller.getCurrY();
            invalidate();
            reportSection();
            postInvalidateOnAnimation();
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        boolean r = gd.onTouchEvent(e);
        if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) clearPress();
        return r || super.onTouchEvent(e);
    }

    private void clearPress() { if (pressIdx >= 0) { pressIdx = -1; pressSec = -1; invalidate(); } }

    private float[] cellCenter(int col, int row, Section s) {
        float x = getWidth() - padX - (col + 0.5f) * cell; // RTL: first emoji at the right
        float y = s.top + headerH + (row + 0.5f) * cell - scrollY;
        return new float[]{x, y};
    }

    private void hit(float x, float y, boolean press) {
        for (int si = 0; si < secs.size(); si++) {
            Section s = secs.get(si);
            float top = s.top + headerH - scrollY;
            if (y < top || y >= top + s.rows * cell) continue;
            int row = (int) ((y - top) / cell);
            int col = (int) ((getWidth() - padX - x) / cell);
            if (col < 0 || col >= cols) return;
            int idx = row * cols + col;
            if (idx < s.items.size()) { if (press) { pressSec = si; pressIdx = idx; invalidate(); } }
            return;
        }
    }

    private String hitEmoji(float x, float y) {
        for (Section s : secs) {
            float top = s.top + headerH - scrollY;
            if (y < top || y >= top + s.rows * cell) continue;
            int row = (int) ((y - top) / cell);
            int col = (int) ((getWidth() - padX - x) / cell);
            if (col < 0 || col >= cols) return null;
            int idx = row * cols + col;
            return idx < s.items.size() ? s.items.get(idx) : null;
        }
        return null;
    }

    @Override protected void onDraw(Canvas c) {
        int h = getHeight();
        Paint.FontMetrics fm = ep.getFontMetrics();
        float base = -(fm.ascent + fm.descent) / 2f;
        float edge = h * 0.16f;
        for (int si = 0; si < secs.size(); si++) {
            Section s = secs.get(si);
            float top = s.top - scrollY;
            float bottom = top + headerH + (s.items.isEmpty() ? cell * 1.6f : s.rows * cell);
            if (bottom < 0 || top > h) continue;
            hp.setTextAlign(Paint.Align.RIGHT);
            c.drawText(s.title, getWidth() - padX - Ui.dp(getContext(), 8), top + headerH * 0.68f, hp);
            if (s.items.isEmpty()) {
                hp.setTextAlign(Paint.Align.CENTER);
                c.drawText(s.empty == null ? "" : s.empty, getWidth() / 2f, top + headerH + cell * 0.8f, hp);
                continue;
            }
            int firstRow = Math.max(0, (int) ((scrollY - s.top - headerH) / cell) - 1);
            int lastRow = Math.min(s.rows - 1, (int) ((scrollY + h - s.top - headerH) / cell) + 1);
            for (int r = firstRow; r <= lastRow; r++) {
                for (int col = 0; col < cols; col++) {
                    int idx = r * cols + col;
                    if (idx >= s.items.size()) break;
                    float[] p = cellCenter(col, r, s);
                    if (p[1] < -cell || p[1] > h + cell) continue;
                    String em = s.items.get(idx);
                    float sc = 1f;
                    if (wheel) {
                        if (p[1] < edge) sc = 0.72f + 0.28f * Math.max(0, p[1] / edge);
                        else if (p[1] > h - edge) sc = 0.72f + 0.28f * Math.max(0, (h - p[1]) / edge);
                    }
                    if (marked.contains(em)) c.drawCircle(p[0], p[1], cell * 0.46f, sel);
                    if (si == pressSec && idx == pressIdx) c.drawCircle(p[0], p[1], cell * 0.46f, pressP);
                    if (sc != 1f) { c.save(); c.scale(sc, sc, p[0], p[1]); }
                    c.drawText(em, p[0], p[1] + base, ep);
                    if (sc != 1f) c.restore();
                }
            }
        }
    }
}
