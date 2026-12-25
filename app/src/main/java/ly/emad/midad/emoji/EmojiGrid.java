package ly.emad.midad.emoji;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.OverScroller;

import java.util.ArrayList;
import java.util.List;

/** A scrolling grid of emoji drawn directly (only the visible rows), laid out right-to-left like the Arabic keyboard.
 *  Its height is whatever the panel gives it; it never asks for more. */
final class EmojiGrid extends View {
    interface Listener { void onEmoji(String e); }

    Listener listener;
    private List<String> items = new ArrayList<>();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hl = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private final OverScroller scroller;
    private final int slop, minFling, maxFling;
    private VelocityTracker vt;
    private float downX, downY, lastY;
    /** Long press on an emoji (favourites and skin tones). */
    interface LongListener { void onLong(String e); }
    LongListener longListener;
    private boolean longFired;
    private final Runnable longTask = () -> {
        if (this.pressed >= 0 && !this.dragging && this.pressed < this.items.size() && longListener != null) {
            longFired = true;
            String e = this.items.get(this.pressed);
            this.pressed = -1;
            invalidate();
            longListener.onLong(e);
        }
    };
    private boolean dragging;
    /** 3.1.8 his words «نبي سحب يمين يسار لتنقل بين صفحات الايموجي»: a sideways drag moves to the next or previous emoji page.
     *  The page follows the finger; let go past a quarter of the width, or with a quick flick, and the next page slides in;
     *  otherwise it goes back. The direction is decided once per touch by the larger move, so scrolling up and down is as before. */
    interface Swipe {
        /** dir +1 = the finger moves right, -1 = left. True when there is a page on that side. */
        boolean can(int dir);
        void go(int dir);
        void started();
    }
    Swipe swipe;
    private boolean sideways;
    private float downRawX;
    /** Test lines: the last sideways drag, «<dir> <went 0|1> <dx>». */
    String swipeLine = "-";
    private int pressed = -1;
    private float scrollY;
    private int cols = 8;
    private float cell;
    private String empty;
    private int textColor;

    EmojiGrid(Context c, int highlight, int textColor) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        scroller = new OverScroller(c);
        ViewConfiguration vc = ViewConfiguration.get(c);
        slop = vc.getScaledTouchSlop();
        minFling = vc.getScaledMinimumFlingVelocity();
        maxFling = vc.getScaledMaximumFlingVelocity();
        paint.setTextAlign(Paint.Align.CENTER);
        hl.setColor(highlight);
        this.textColor = textColor;
        setVerticalScrollBarEnabled(true);
    }

    void setItems(List<String> l, String emptyText) {
        items = l == null ? new ArrayList<>() : l;
        empty = emptyText;
        scroller.forceFinished(true);
        scrollY = 0;
        pressed = -1;
        invalidate();
    }

    void setTypefaceEmoji(Typeface t) {
        paint.setTypeface(t);
        invalidate();
    }

    List<String> items() { return items; }

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs);
        if (MeasureSpec.getMode(hs) == MeasureSpec.UNSPECIFIED) h = Math.round(200 * density);
        setMeasuredDimension(w, h);
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        cols = Math.max(6, Math.round(w / (46 * density)));
        cell = w / (float) cols;
        clamp();
    }

    private int rows() { return (items.size() + cols - 1) / Math.max(1, cols); }

    private float maxScroll() { return Math.max(0, rows() * cell - getHeight()); }

    private void clamp() { scrollY = Math.max(0, Math.min(maxScroll(), scrollY)); }

    /** Centre of item i in this view's coordinates (RTL: index 0 at the top right). */
    float[] center(int i) {
        int r = i / cols, k = i % cols;
        float x = getWidth() - (k + 0.5f) * cell;
        float y = r * cell + cell / 2f - scrollY;
        return new float[]{x, y};
    }

    private int hit(float x, float y) {
        if (cell <= 0) return -1;
        int r = (int) ((y + scrollY) / cell), k = (int) ((getWidth() - x) / cell);
        if (k < 0 || k >= cols || r < 0) return -1;
        int i = r * cols + k;
        return i < items.size() ? i : -1;
    }

    @Override protected void onDraw(Canvas cv) {
        if (items.isEmpty()) {
            if (empty != null) {
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(15 * density);
                p.setColor((textColor & 0x00FFFFFF) | 0x99000000);
                cv.drawText(empty, getWidth() / 2f, getHeight() / 2f, p);
            }
            return;
        }
        paint.setTextSize(cell * 0.62f);
        Paint.FontMetrics fm = paint.getFontMetrics();
        float base = -(fm.ascent + fm.descent) / 2f;
        int first = Math.max(0, (int) (scrollY / cell)), last = Math.min(rows() - 1, (int) ((scrollY + getHeight()) / cell));
        for (int r = first; r <= last; r++) {
            for (int k = 0; k < cols; k++) {
                int i = r * cols + k;
                if (i >= items.size()) break;
                float[] c = center(i);
                if (i == pressed) {
                    float m = cell * 0.08f;
                    cv.drawRoundRect(new RectF(c[0] - cell / 2 + m, c[1] - cell / 2 + m, c[0] + cell / 2 - m, c[1] + cell / 2 - m),
                            cell * 0.22f, cell * 0.22f, hl);
                }
                cv.drawText(items.get(i), c[0], c[1] + base, paint);
            }
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (vt == null) vt = VelocityTracker.obtain();
        vt.addMovement(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                scroller.forceFinished(true);
                animate().cancel();
                setTranslationX(0);
                setAlpha(1f);
                sideways = false;
                downRawX = e.getRawX();
                downX = e.getX();
                downY = lastY = e.getY();
                dragging = false;
                longFired = false;
                pressed = hit(e.getX(), e.getY());
                removeCallbacks(longTask);
                if (pressed >= 0) postDelayed(longTask, 450);
                getParent().requestDisallowInterceptTouchEvent(true);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dxr = e.getRawX() - downRawX, dyr = e.getY() - downY;
                if (!dragging && !sideways && swipe != null && Math.abs(dxr) > slop && Math.abs(dxr) > Math.abs(dyr) * 1.2f) {
                    sideways = true;
                    pressed = -1;
                    removeCallbacks(longTask);
                    swipe.started();
                }
                if (sideways) {
                    int dir = dxr > 0 ? 1 : -1;
                    setTranslationX(swipe.can(dir) ? dxr : dxr * 0.25f);   // no page on that side: it gives a little and comes back
                    setAlpha(1f - Math.min(0.35f, Math.abs(getTranslationX()) / Math.max(1f, getWidth()) * 0.7f));
                    return true;
                }
                if (!dragging && Math.abs(dyr) > slop) { dragging = true; pressed = -1; removeCallbacks(longTask); }
                if (dragging) {
                    scrollY += lastY - e.getY();
                    clamp();
                    awakenScrollBars();
                    if (onScroll != null) onScroll.run();
                }
                lastY = e.getY();
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP:
                removeCallbacks(longTask);
                if (sideways) {
                    sideways = false;
                    float dxr = e.getRawX() - downRawX;
                    int dir = dxr > 0 ? 1 : -1;
                    vt.computeCurrentVelocity(1000, maxFling);
                    float vx = vt.getXVelocity();
                    boolean far = Math.abs(dxr) > getWidth() / 4f;
                    // a quick flick: by the finger's speed, or by how far it went in how little time (the speed alone can read low
                    // when the last moves come in late, as on the emulator: «1 0 216» for a 70 ms flick)
                    long dt = Math.max(1, e.getEventTime() - e.getDownTime());
                    boolean quick = dt < 250 && Math.abs(dxr) / dt > 0.4f * density;
                    boolean flick = Math.abs(dxr) > slop * 2 && ((Math.abs(vx) > minFling * 4 && Math.signum(vx) == dir) || quick);
                    boolean go = (far || flick) && swipe.can(dir);
                    swipeLine = dir + " " + (go ? 1 : 0) + " " + Math.round(dxr) + " " + dt + "ms " + Math.round(vx);
                    pressed = -1;
                    recycle();
                    if (go) {
                        final float w = Math.max(1f, getWidth());
                        animate().translationX(dir * w).alpha(0.4f).setDuration(110).withEndAction(() -> {
                            swipe.go(dir);
                            setTranslationX(-dir * w * 0.5f);
                            animate().translationX(0).alpha(1f).setDuration(150).start();
                        }).start();
                    } else {
                        animate().translationX(0).alpha(1f).setDuration(160).start();
                        if (swipe != null) swipe.go(0);
                    }
                    invalidate();
                    return true;
                }
                if (longFired) { longFired = false; pressed = -1; recycle(); invalidate(); return true; }
                if (dragging) {
                    vt.computeCurrentVelocity(1000, maxFling);
                    float v = -vt.getYVelocity();
                    if (Math.abs(v) > minFling) {
                        scroller.fling(0, Math.round(scrollY), 0, Math.round(v), 0, 0, 0, Math.round(maxScroll()));
                        postInvalidateOnAnimation();
                    }
                } else {
                    int i = hit(e.getX(), e.getY());
                    if (i >= 0 && i == pressed && listener != null) listener.onEmoji(items.get(i));
                }
                pressed = -1;
                recycle();
                invalidate();
                return true;
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(longTask);
                if (sideways) { sideways = false; animate().translationX(0).alpha(1f).setDuration(160).start(); }
                pressed = -1;
                recycle();
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private void recycle() {
        if (vt != null) { vt.recycle(); vt = null; }
    }

    @Override public void computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollY = scroller.getCurrY();
            clamp();
            postInvalidateOnAnimation();
            if (onScroll != null) onScroll.run();
        }
    }

    /** Called whenever the grid scrolls (the panel refreshes its test lines). */
    Runnable onScroll;

    @Override protected int computeVerticalScrollRange() { return Math.round(rows() * cell); }

    @Override protected int computeVerticalScrollOffset() { return Math.round(scrollY); }

    @Override protected int computeVerticalScrollExtent() { return getHeight(); }

    float scroll() { return scrollY; }
}
