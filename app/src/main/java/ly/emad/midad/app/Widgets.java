package ly.emad.midad.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import ly.emad.midad.core.AppIcons;

/** Custom controls in the app style: switch, slider, segmented chips. Owner: app. */
public final class Widgets {
    private Widgets() { }

    public interface OnBool { void on(boolean v); }
    public interface OnInt { void on(int v); }

    /** 52×32 dp pill switch; 26 dp white thumb travelling 20 dp with a spring (damping .62, stiffness 640). */
    public static final class MSwitch extends View {
        boolean checked;
        float pos;
        ValueAnimator anim;
        OnBool listener;
        final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), on = new Paint(Paint.ANTI_ALIAS_FLAG), thumb = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF r = new RectF();
        static final Ui.Spring SPRING = new Ui.Spring(0.62, 640);

        public MSwitch(Context c, boolean value) {
            super(c);
            checked = value;
            pos = value ? 1 : 0;
            thumb.setColor(Color.WHITE);
            thumb.setShadowLayer(Ui.dpf(c, 2), 0, Ui.dpf(c, 1), 0x40000000);
            setLayerType(LAYER_TYPE_HARDWARE, null);
            setOnClickListener(v -> toggle());
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        }

        public void setListener(OnBool l) { listener = l; }
        public boolean isChecked() { return checked; }

        public void toggle() {
            if (!isEnabled()) return;
            set(!checked, true);
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (listener != null) listener.on(checked);
        }

        public void set(boolean v, boolean animate) {
            if (v == checked && (anim == null || !anim.isRunning()) && pos == (v ? 1 : 0)) return;
            checked = v;
            if (anim != null) anim.cancel();
            if (!animate) { pos = v ? 1 : 0; invalidate(); return; }
            anim = ValueAnimator.ofFloat(pos, v ? 1 : 0);
            anim.setDuration(SPRING.duration());
            anim.setInterpolator(SPRING);
            anim.addUpdateListener(a -> { pos = (float) a.getAnimatedValue(); invalidate(); });
            anim.start();
        }

        @Override protected void onMeasure(int w, int h) {
            setMeasuredDimension(Ui.dp(getContext(), 52), Ui.dp(getContext(), 32));
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            on.setShader(new LinearGradient(0, 0, w, h, Ui.G1, Ui.dark ? 0xFF1A2A7A : Ui.G2, Shader.TileMode.CLAMP));
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), rad = h / 2f;
            float p = Math.max(0, Math.min(1, pos));
            r.set(0, 0, w, h);
            track.setColor(Ui.ink(0.12f));
            c.drawRoundRect(r, rad, rad, track);
            on.setAlpha(Math.round(255 * p));
            c.drawRoundRect(r, rad, rad, on);
            float d = Ui.dpf(getContext(), 26), travel = Ui.dpf(getContext(), 20), inset = (h - d) / 2f;
            boolean rtl = Ui.rtl(this);
            float start = rtl ? w - inset - d / 2 : inset + d / 2;
            float cx = start + (rtl ? -1 : 1) * travel * pos;
            c.drawCircle(cx, h / 2, d / 2, thumb);
            if (p > 0.01f) {
                int col = Ui.dark ? 0xFF0E2EA5 : Ui.ACCENT;
                AppIcons.draw(c, "check", cx, h / 2, Ui.dpf(getContext(), 15) * (0.6f + 0.4f * p), Ui.alpha(col, p));
            }
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName("android.widget.Switch");
            info.setCheckable(true);
            info.setChecked(checked);
        }

        @Override public void setEnabled(boolean e) { super.setEnabled(e); setAlpha(e ? 1f : 0.4f); }
    }

    /** Horizontal slider: 4 dp track, accent active part, 22 dp white thumb. */
    public static final class MSlider extends View {
        int min, max, value, step = 1;
        OnInt onChange, onRelease;
        final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), active = new Paint(Paint.ANTI_ALIAS_FLAG), thumb = new Paint(Paint.ANTI_ALIAS_FLAG),
                ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        boolean dragging;
        float downX, thumbScale = 1f;
        final int slop;

        public MSlider(Context c, int min, int max, int value) {
            super(c);
            this.min = min; this.max = Math.max(min + 1, max); this.value = clamp(value);
            thumb.setColor(Color.WHITE);
            thumb.setShadowLayer(Ui.dpf(c, 2.5f), 0, Ui.dpf(c, 1), 0x40000000);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(Ui.dpf(c, 2));
            slop = ViewConfiguration.get(c).getScaledTouchSlop();
            setLayerType(LAYER_TYPE_HARDWARE, null);
            setFocusable(true);
        }

        int clamp(int v) { return Math.max(min, Math.min(max, v)); }
        public void setValue(int v) { value = clamp(v); invalidate(); }
        public int getValue() { return value; }

        @Override protected void onMeasure(int w, int h) {
            setMeasuredDimension(MeasureSpec.getSize(w), Ui.dp(getContext(), 34));
        }

        float pad() { return Ui.dpf(getContext(), 13); }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), pad = pad(), cy = h / 2f, th = Ui.dpf(getContext(), 4);
            boolean rtl = Ui.rtl(this);
            float frac = (value - min) / (float) (max - min);
            float x = rtl ? w - pad - frac * (w - 2 * pad) : pad + frac * (w - 2 * pad);
            track.setColor(Ui.ink(0.12f));
            c.drawRoundRect(pad, cy - th / 2, w - pad, cy + th / 2, th / 2, th / 2, track);
            active.setColor(Ui.ACCENT);
            if (rtl) c.drawRoundRect(x, cy - th / 2, w - pad, cy + th / 2, th / 2, th / 2, active);
            else c.drawRoundRect(pad, cy - th / 2, x, cy + th / 2, th / 2, th / 2, active);
            float r = Ui.dpf(getContext(), 11) * thumbScale;
            c.drawCircle(x, cy, r, thumb);
            ring.setColor(Ui.alpha(Ui.ACCENT, 0.55f));
            c.drawCircle(x, cy, r - ring.getStrokeWidth() / 2, ring);
        }

        void setFromX(float ex) {
            float w = getWidth(), pad = pad();
            float frac = (ex - pad) / (w - 2 * pad);
            if (Ui.rtl(this)) frac = 1 - frac;
            frac = Math.max(0, Math.min(1, frac));
            int v = clamp(Math.round((min + frac * (max - min)) / (float) step) * step);
            if (v != value) {
                value = v;
                if (onChange != null) onChange.on(v);
                if (v == min || v == max) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                invalidate();
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (!isEnabled()) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getX();
                    dragging = false;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    grow(1.15f);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!dragging && Math.abs(e.getX() - downX) > slop / 2f) dragging = true;
                    if (dragging) setFromX(e.getX());
                    return true;
                case MotionEvent.ACTION_UP:
                    setFromX(e.getX());
                    grow(1f);
                    if (onRelease != null) onRelease.on(value);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    grow(1f);
                    if (onRelease != null) onRelease.on(value);
                    return true;
            }
            return false;
        }

        void grow(float to) {
            ValueAnimator a = ValueAnimator.ofFloat(thumbScale, to);
            a.setDuration(160);
            a.addUpdateListener(x -> { thumbScale = (float) x.getAnimatedValue(); invalidate(); });
            a.start();
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName("android.widget.SeekBar");
            info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, min, max, value));
        }

        @Override public void setEnabled(boolean e) { super.setEnabled(e); setAlpha(e ? 1f : 0.4f); }
    }

    /** Full-width segmented control; the selected segment sits on an accent lens that slides with a spring. */
    public static final class Segmented extends FrameLayout {
        final LinearLayout row;
        final View lens;
        final TextView[] items;
        int selected;
        OnInt listener;
        static final Ui.Spring SPRING = new Ui.Spring(0.72, 480);

        public Segmented(Context c, String[] labels, int sel) {
            super(c);
            selected = sel;
            int pad = Ui.dp(c, 3);
            setPadding(pad, pad, pad, pad);
            setBackground(Ui.round(Ui.ink(0.06f), Ui.dp(c, 30)));
            lens = new View(c);
            lens.setBackground(Ui.gradient(Ui.dp(c, 30)));
            addView(lens, new LayoutParams(0, LayoutParams.MATCH_PARENT, Gravity.LEFT | Gravity.TOP));
            row = Ui.hbox(c);
            addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, Ui.dp(c, 36), Gravity.LEFT | Gravity.TOP));
            items = new TextView[labels.length];
            for (int i = 0; i < labels.length; i++) {
                final int idx = i;
                TextView t = Ui.text(c, labels[i], 13, i == sel ? 600 : 500, i == sel ? Color.WHITE : Ui.TEXT2);
                t.setGravity(Gravity.CENTER);
                t.setTextAlignment(TEXT_ALIGNMENT_CENTER);
                t.setSingleLine(true);
                t.setContentDescription(labels[i]);
                t.setOnClickListener(v -> select(idx, true, true));
                items[i] = t;
                row.addView(t, Ui.lp(0, Ui.MATCH, 1));
            }
        }

        public void setListener(OnInt l) { listener = l; }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            placeLens(false);
        }

        void placeLens(boolean animate) {
            if (selected < 0 || selected >= items.length) { lens.setVisibility(INVISIBLE); return; }
            TextView it = items[selected];
            if (it.getWidth() == 0) return;
            lens.setVisibility(VISIBLE);
            int l = getPaddingLeft(), t = getPaddingTop(), b = getHeight() - getPaddingBottom();
            if (lens.getWidth() != it.getWidth() || lens.getLeft() != l) lens.layout(l, t, l + it.getWidth(), b);
            float target = row.getLeft() + it.getLeft() - l;
            if (animate) lens.animate().translationX(target).setDuration(SPRING.duration()).setInterpolator(SPRING).start();
            else lens.setTranslationX(target);
        }

        public void select(int idx, boolean animate, boolean notify) {
            if (idx == selected && !notify) return;
            boolean changed = idx != selected;
            selected = idx;
            for (int i = 0; i < items.length; i++) {
                items[i].setTextColor(i == idx ? Color.WHITE : Ui.TEXT2);
                items[i].setTypeface(Ui.font(getContext(), i == idx ? 600 : 500));
            }
            placeLens(animate);
            if (changed) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (notify && changed && listener != null) listener.on(idx);
        }

        @Override public void setEnabled(boolean e) {
            super.setEnabled(e);
            setAlpha(e ? 1f : 0.4f);
            for (TextView t : items) t.setEnabled(e);
        }
    }
}
