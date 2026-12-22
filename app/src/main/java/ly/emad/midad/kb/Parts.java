package ly.emad.midad.kb;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;

import ly.emad.midad.theme.KTheme;
import ly.emad.midad.tools.Tools;

/** Smaller keyboard pieces: background card, floating drag strip, resize layer, iPhone bottom bar, quick row. Owner: kb. */
final class Parts {
    private Parts() { }

    /** Rounded keyboard body; draws the theme background behind bar + keys (spec §0, §1.7). */
    static final class Card extends LinearLayout {
        KTheme theme = new KTheme();
        float corner, d;
        boolean floating;
        private final RectF r = new RectF();
        private final Path clip = new Path();

        Card(Context c) {
            super(c);
            d = c.getResources().getDisplayMetrics().density;
            setOrientation(VERTICAL);
            setWillNotDraw(false);
            setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline o) {
                    if (floating) o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), corner);
                    else o.setRoundRect(0, 0, v.getWidth(), (int) (v.getHeight() + corner), corner);
                }
            });
        }

        void setLook(KTheme t, float cornerPx, boolean floating) {
            theme = t;
            corner = floating ? Math.max(cornerPx, 18 * d) : cornerPx;
            this.floating = floating;
            setClipToOutline(true);
            setElevation(floating ? 10 * d : 0);
            invalidateOutline();
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            r.set(0, 0, getWidth(), getHeight());
            if (floating) {
                clip.reset();
                clip.addRoundRect(r, corner, corner, Path.Direction.CW);
                c.save();
                c.clipPath(clip);
                theme.drawBackground(getContext(), c, r, corner, SystemClock.uptimeMillis());
                c.restore();
            } else theme.drawBackground(getContext(), c, r, corner, SystemClock.uptimeMillis());
            if (theme.animated()) postInvalidateOnAnimation();
        }
    }

    /** 22 dp strip on top of the floating keyboard: drag to move; the grip at the end resizes. */
    static final class DragStrip extends View {
        interface Mover { void onMove(float dx, float dy, boolean end); void onResize(float dx, float dy, boolean end); }
        KTheme theme = new KTheme();
        Mover mover;
        private final float d;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float lx, ly;
        private boolean resize;
        private final boolean rtl;

        DragStrip(Context c) {
            super(c);
            d = c.getResources().getDisplayMetrics().density;
            rtl = TextUtils.getLayoutDirectionFromLocale(Locale.getDefault()) == LAYOUT_DIRECTION_RTL;
        }

        @Override protected void onDraw(Canvas c) {
            int col = (theme.hint & 0x00FFFFFF) | 0x99000000;
            p.setColor(col);
            float w = 40 * d, h = 4 * d, cx = getWidth() / 2f, cy = getHeight() / 2f;
            c.drawRoundRect(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2, h / 2, h / 2, p);
            float gx = rtl ? 14 * d : getWidth() - 14 * d;
            Icons.draw(c, Icons.DRAG, gx, cy, 14 * d, col);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    lx = e.getRawX(); ly = e.getRawY();
                    resize = rtl ? e.getX() < 36 * d : e.getX() > getWidth() - 36 * d;
                    return true;
                case MotionEvent.ACTION_MOVE:
                case MotionEvent.ACTION_UP: {
                    float dx = e.getRawX() - lx, dy = e.getRawY() - ly;
                    lx = e.getRawX(); ly = e.getRawY();
                    boolean end = e.getActionMasked() == MotionEvent.ACTION_UP;
                    if (mover != null) { if (resize) mover.onResize(rtl ? -dx : dx, dy, end); else mover.onMove(dx, dy, end); }
                    return true;
                }
                default: return true;
            }
        }
    }

    /** Resize handles over the key area (resize tool): drag the top handle to change the height; ✓ closes. */
    static final class ResizeLayer extends View {
        interface Sizer { void onHeight(float dy, boolean end); void onDone(); }
        KTheme theme = new KTheme();
        Sizer sizer;
        private final float d;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), t = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF done = new RectF();
        private float ly;
        private boolean dragging;
        private final boolean rtl;

        ResizeLayer(Context c) {
            super(c);
            d = c.getResources().getDisplayMetrics().density;
            t.setTextAlign(Paint.Align.CENTER);
            t.setTextSize(13 * c.getResources().getDisplayMetrics().scaledDensity);
            rtl = TextUtils.getLayoutDirectionFromLocale(Locale.getDefault()) == LAYOUT_DIRECTION_RTL;
        }

        @Override protected void onDraw(Canvas c) {
            p.setColor((theme.bg & 0x00FFFFFF) | 0xB0000000);
            c.drawRect(0, 0, getWidth(), getHeight(), p);
            p.setColor(theme.accent);
            float w = 64 * d, h = 6 * d, cx = getWidth() / 2f;
            c.drawRoundRect(cx - w / 2, 10 * d, cx + w / 2, 10 * d + h, h / 2, h / 2, p);
            Icons.draw(c, Icons.DRAG, cx, getHeight() / 2f - 14 * d, 34 * d, theme.text);
            t.setColor(theme.text);
            c.drawText("اسحب للأعلى أو للأسفل لتغيير الطول", cx, getHeight() / 2f + 22 * d, t);
            float bs = 44 * d;
            float bx = rtl ? 12 * d : getWidth() - 12 * d - bs;
            done.set(bx, 22 * d, bx + bs, 22 * d + bs);
            p.setColor(theme.accent);
            c.drawCircle(done.centerX(), done.centerY(), bs / 2, p);
            Icons.draw(c, Icons.DONE, done.centerX(), done.centerY(), 24 * d, theme.accentText);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (done.contains(e.getX(), e.getY())) { if (sizer != null) sizer.onDone(); return true; }
                    dragging = true; ly = e.getRawY();
                    return true;
                case MotionEvent.ACTION_MOVE:
                case MotionEvent.ACTION_UP:
                    if (!dragging) return true;
                    float dy = e.getRawY() - ly; ly = e.getRawY();
                    boolean end = e.getActionMasked() == MotionEvent.ACTION_UP;
                    if (end) dragging = false;
                    if (sizer != null) sizer.onHeight(dy, end);
                    return true;
                default: dragging = false; return true;
            }
        }
    }

    /** iPhone-style bar under the keys: two 44 dp round buttons (globe / mic or a tool). */
    static final class IosBar extends View {
        interface Tap { void onIosButton(String id, boolean longPress); }
        KTheme theme = new KTheme();
        Tap tap;
        String left = "globe", right = "voice";
        boolean leftOn, rightOn;
        private final float d;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF lr = new RectF(), rr = new RectF();
        private int down;
        private boolean longDone;
        private final Handler h = new Handler(Looper.getMainLooper());
        private final Runnable lp = () -> { longDone = true; if (tap != null) tap.onIosButton(down == 1 ? left : right, true); };

        IosBar(Context c) { super(c); d = c.getResources().getDisplayMetrics().density; }

        @Override protected void onMeasure(int w, int h2) { setMeasuredDimension(MeasureSpec.getSize(w), (int) (50 * d)); }

        @Override protected void onDraw(Canvas c) {
            float s = 44 * d, cy = getHeight() / 2f;
            lr.set(14 * d, cy - s / 2, 14 * d + s, cy + s / 2);
            rr.set(getWidth() - 14 * d - s, cy - s / 2, getWidth() - 14 * d, cy + s / 2);
            btn(c, lr, left, leftOn, down == 1);
            btn(c, rr, right, rightOn, down == 2);
        }

        private void btn(Canvas c, RectF r, String id, boolean on, boolean pressed) {
            if (id == null || "none".equals(id)) return;
            if (on || pressed) {
                p.setColor(on ? (theme.accent & 0x00FFFFFF) | 0x38000000 : (theme.keyPressed & 0x00FFFFFF) | 0x80000000);
                c.drawCircle(r.centerX(), r.centerY(), r.width() / 2, p);
            }
            if ("globe".equals(id)) Icons.draw(c, Icons.GLOBE, r.centerX(), r.centerY(), 26 * d, theme.text);
            else if ("voice".equals(id)) Icons.draw(c, Icons.MIC, r.centerX(), r.centerY(), 26 * d, theme.text);
            else Tools.drawIcon(c, id, r.centerX(), r.centerY(), 26 * d, theme.text);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    down = lr.contains(e.getX(), e.getY()) ? 1 : rr.contains(e.getX(), e.getY()) ? 2 : 0;
                    longDone = false;
                    if (down != 0) h.postDelayed(lp, 450);
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                    h.removeCallbacks(lp);
                    if (down != 0 && !longDone && tap != null) tap.onIosButton(down == 1 ? left : right, false);
                    down = 0; invalidate();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    h.removeCallbacks(lp); down = 0; invalidate();
                    return true;
                default: return true;
            }
        }
    }

    /** Quick-actions row above the bar (quick_row_items). */
    static final class QuickRow extends HorizontalScrollView {
        interface Run { void onQuick(String id); }
        private final LinearLayout row;
        private final float d;

        QuickRow(Context c) {
            super(c);
            d = c.getResources().getDisplayMetrics().density;
            setHorizontalScrollBarEnabled(false);
            setOverScrollMode(OVER_SCROLL_NEVER);
            row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding((int) (6 * d), 0, (int) (6 * d), 0);
            addView(row, new LayoutParams(-2, -1));
        }

        void set(KTheme t, List<String> items, Run run) {
            row.removeAllViews();
            for (String id : items) {
                LinearLayout chip = new LinearLayout(getContext());
                chip.setOrientation(LinearLayout.HORIZONTAL);
                chip.setGravity(Gravity.CENTER_VERTICAL);
                chip.setPadding((int) (10 * d), 0, (int) (12 * d), 0);
                final int col = t.text;
                View icon = new View(getContext()) {
                    @Override protected void onDraw(Canvas c) {
                        try { Tools.drawQuickIcon(c, id, getWidth() / 2f, getHeight() / 2f, Math.min(getWidth(), getHeight()), col); } catch (Throwable ignored) { }
                    }
                };
                chip.addView(icon, new LinearLayout.LayoutParams((int) (17 * d), (int) (17 * d)));
                TextView v = new TextView(getContext());
                String label;
                try { label = Tools.quickLabel(id); } catch (Throwable e) { label = id.startsWith("t:") ? Tools.label(id.substring(2)) : Actions.name(id); }
                v.setText(label);
                v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                v.setTextColor(t.text);
                if (t.arFont != null) v.setTypeface(t.arFont);
                v.setGravity(Gravity.CENTER);
                v.setSingleLine(true);
                v.setPadding((int) (5 * d), 0, 0, 0);
                chip.addView(v, new LinearLayout.LayoutParams(-2, -1));
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                bg.setColor(t.key);
                bg.setCornerRadius(15 * d);
                chip.setBackground(bg);
                chip.setOnClickListener(x -> run.onQuick(id));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, (int) (30 * d));
                lp.setMargins((int) (3 * d), 0, (int) (3 * d), 0);
                row.addView(chip, lp);
            }
        }
    }
}
