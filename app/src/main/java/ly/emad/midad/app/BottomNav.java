package ly.emad.midad.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Floating glass bottom navigation: 4 tabs, rounded lens sliding with a spring (damping .72, stiffness 480),
 *  58 dp tall (50 dp when content is scrolled). RTL mirrors the order so the first tab is right-most. Owner: app. */
final class BottomNav extends FrameLayout {
    interface OnTab { void on(int i); }

    static final String[] LABELS = {"الرئيسية", "الإعدادات", "الطلبات", "المطور"};
    static final String[] ICONS = {"home", "settings", "request", "code"};
    static final Ui.Spring SPRING = new Ui.Spring(0.72, 480);

    final LinearLayout row;
    final View lens;
    final Ui.Icon[] icons = new Ui.Icon[4];
    final TextView[] labels = new TextView[4];
    final LinearLayout[] items = new LinearLayout[4];
    int selected;
    boolean collapsed;
    OnTab listener;
    final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG), hi = new Paint(Paint.ANTI_ALIAS_FLAG);
    final RectF rf = new RectF();
    ValueAnimator heightAnim;

    BottomNav(Context c) {
        super(c);
        setWillNotDraw(false);
        setLayoutDirection(LAYOUT_DIRECTION_RTL);
        int pad = Ui.dp(c, 5);
        setPadding(pad, pad, pad, pad);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Ui.dpf(c, 1));
        hi.setStyle(Paint.Style.STROKE);
        hi.setStrokeWidth(Ui.dpf(c, 1));
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), v.getHeight() / 2f); }
        });
        setElevation(Ui.dpf(c, 14));
        setOutlineSpotShadowColor(Ui.dark ? 0x66000000 : 0x26000000);
        setOutlineAmbientShadowColor(Ui.dark ? 0x66000000 : 0x26000000);
        lens = new View(c) {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), g = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas cv) {
                float w = getWidth(), h = getHeight();
                p.setShader(new LinearGradient(0, 0, w, h, Ui.G1, Ui.dark ? 0xFF0A1450 : Ui.G2, Shader.TileMode.CLAMP));
                cv.drawRoundRect(0, 0, w, h, h / 2, h / 2, p);
                g.setShader(new LinearGradient(0, 0, 0, h * 0.6f, 0x33FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
                cv.drawRoundRect(Ui.dpf(getContext(), 2), Ui.dpf(getContext(), 1.5f), w - Ui.dpf(getContext(), 2), h * 0.6f, h / 2, h / 2, g);
            }
        };
        addView(lens, new LayoutParams(0, LayoutParams.MATCH_PARENT, Gravity.LEFT | Gravity.TOP));
        row = Ui.hbox(c);
        addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.LEFT | Gravity.TOP));
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            LinearLayout it = Ui.vbox(c);
            it.setGravity(Gravity.CENTER);
            Ui.Icon ic = new Ui.Icon(c, ICONS[i], 20, i == 0 ? Color.WHITE : Ui.MUTED, false);
            it.addView(ic, Ui.lp(Ui.dp(c, 24), Ui.dp(c, 24)));
            TextView t = Ui.text(c, LABELS[i], 11, i == 0 ? 600 : 500, i == 0 ? Color.WHITE : Ui.MUTED);
            t.setGravity(Gravity.CENTER);
            t.setTextAlignment(TEXT_ALIGNMENT_CENTER);
            t.setSingleLine(true);
            t.setIncludeFontPadding(false);
            LinearLayout.LayoutParams tl = Ui.lp(Ui.WRAP, Ui.WRAP);
            tl.topMargin = Ui.dp(c, 2);
            it.addView(t, tl);
            it.setContentDescription(LABELS[i]);
            it.setClickable(true);
            it.setOnClickListener(v -> select(idx, true, true));
            Ui.pressScale(it, 0.92f);
            icons[i] = ic;
            labels[i] = t;
            items[i] = it;
            row.addView(it, Ui.lp(0, Ui.MATCH, 1));
        }
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        if (Ui.dark) {
            bg.setShader(new LinearGradient(0, 0, 0, h, 0xEE161A2C, 0xF20A0C18, Shader.TileMode.CLAMP));
            edge.setColor(0x1FFFFFFF);
            hi.setShader(new LinearGradient(0, 0, w * 0.5f, h, 0x40FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        } else {
            bg.setShader(new LinearGradient(0, 0, 0, h, 0xF7FFFFFF, 0xF2F7F8FC, Shader.TileMode.CLAMP));
            edge.setColor(0x14000000);
            hi.setShader(null);
            hi.setColor(0);
        }
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), s = edge.getStrokeWidth() / 2;
        rf.set(s, s, w - s, h - s);
        c.drawRoundRect(rf, h / 2, h / 2, bg);
        c.drawRoundRect(rf, h / 2, h / 2, edge);
        if (Ui.dark) c.drawRoundRect(rf, h / 2, h / 2, hi);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        placeLens(false);
    }

    void placeLens(boolean animate) {
        LinearLayout it = items[selected];
        if (it.getWidth() == 0) return;
        int l = getPaddingLeft(), t = getPaddingTop(), b = getHeight() - getPaddingBottom();
        if (lens.getWidth() != it.getWidth() || lens.getLeft() != l || lens.getBottom() != b) lens.layout(l, t, l + it.getWidth(), b);
        float target = row.getLeft() + it.getLeft() - l;
        if (animate) lens.animate().translationX(target).setDuration(SPRING.duration()).setInterpolator(SPRING).start();
        else lens.setTranslationX(target);
    }

    void select(int i, boolean animate, boolean notify) {
        boolean changed = i != selected;
        selected = i;
        for (int k = 0; k < 4; k++) {
            int col = k == i ? Color.WHITE : Ui.MUTED;
            icons[k].set(ICONS[k], col);
            labels[k].setTextColor(col);
            labels[k].setTypeface(Ui.font(getContext(), k == i ? 600 : 500));
            items[k].setSelected(k == i);
        }
        placeLens(animate);
        if (changed && notify) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        if (notify && listener != null) listener.on(i);
    }

    /** 58 dp → 50 dp and icon 20 → 19 dp while content is scrolled. */
    void setCollapsed(boolean c) {
        if (c == collapsed) return;
        collapsed = c;
        int from = getLayoutParams().height, to = Ui.dp(getContext(), c ? 50 : 58);
        if (heightAnim != null) heightAnim.cancel();
        heightAnim = ValueAnimator.ofInt(from, to);
        heightAnim.setDuration(220);
        heightAnim.setInterpolator(Ui.EASE);
        heightAnim.addUpdateListener(an -> {
            getLayoutParams().height = (int) an.getAnimatedValue();
            requestLayout();
        });
        heightAnim.start();
        for (int k = 0; k < 4; k++) {
            icons[k].sizeDp = c ? 19 : 20;
            icons[k].invalidate();
            labels[k].animate().alpha(c ? 0.9f : 1f).setDuration(200).start();
        }
    }
}
