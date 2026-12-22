package ly.emad.midad.theme;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.function.Consumer;
import java.util.function.IntConsumer;

import ly.emad.midad.core.AppIcons;
import ly.emad.midad.core.Prefs;

/** The companion app's look for the theme screens (spec app §1): colours by «مظهر التطبيق», cards, switches, buttons, chips, sheets. */
final class Ui {
    final Context c;
    final boolean dark;
    final float d;
    final int bg, text, text2, muted, accent, ink, danger, surface1, surface2;
    static final int GRAD1 = 0xFF0E2EA5, GRAD2 = 0xFF020217;

    Ui(Context c) {
        this.c = c;
        int look = Prefs.i(c, "app_look", 0);
        boolean sysDark = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        dark = look == 0 || (look == 2 && (Prefs.b(c, "theme_schedule_enabled", false) ? Themes.isNight(c) : sysDark));
        d = c.getResources().getDisplayMetrics().density;
        bg = dark ? 0xFF04060F : 0xFFF4F5FA;
        text = dark ? 0xFFF3F0EA : 0xFF14172B;
        text2 = dark ? 0xFFD0D3E6 : 0xFF3A3F5A;
        muted = dark ? 0xFFA5AAC4 : 0xFF5F6580;
        accent = dark ? 0xFFA0ADE6 : 0xFF0E2EA5;
        ink = dark ? 0xFFFFFFFF : 0xFF000000;
        danger = dark ? 0xFFEB5757 : 0xFFC62F2F;
        surface1 = dark ? 0xFF131316 : 0xFFF7F8FC;
        surface2 = dark ? 0xFF0A0A0C : 0xFFFFFFFF;
    }

    int dp(float v) { return Math.round(v * d); }

    static Typeface w(int weight) { return Typeface.create(Typeface.DEFAULT, weight, false); }

    TextView tv(String s, float sp, int color, int weight) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(w(weight));
        t.setTextDirection(View.TEXT_DIRECTION_ANY_RTL);
        return t;
    }

    static GradientDrawable round(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    GradientDrawable roundStroke(int color, float radiusDp, int strokeColor, float strokeDp) {
        GradientDrawable g = round(color, dp(radiusDp));
        g.setStroke(Math.max(1, Math.round(strokeDp * d)), strokeColor);
        return g;
    }

    GradientDrawable accentGrad(float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{GRAD1, GRAD2});
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    /** Glass card (dark) / white card (light), radius 24 dp. */
    android.graphics.drawable.Drawable cardBg(float radiusDp) {
        if (dark) {
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x18FFFFFF, 0x0AFFFFFF});
            g.setCornerRadius(dp(radiusDp));
            g.setStroke(Math.max(1, dp(0.8f)), 0x14FFFFFF);
            return g;
        }
        GradientDrawable g = round(0xFFFFFFFF, dp(radiusDp));
        g.setStroke(Math.max(1, dp(0.6f)), 0x0A000000);
        return g;
    }

    LinearLayout card() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(cardBg(24));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(dp(16), dp(6), dp(16), dp(6));
        l.setLayoutParams(lp);
        if (!dark) l.setElevation(dp(1));
        return l;
    }

    View divider() {
        View v = new View(c);
        v.setBackgroundColor(Col.alpha(ink, 0.07f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
        lp.setMargins(dp(18), 0, dp(18), 0);
        v.setLayoutParams(lp);
        return v;
    }

    /** Section header: accent pill, label, fading hairline. */
    View header(String title) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setPadding(dp(22), dp(14), dp(22), dp(10));
        View pill = new View(c);
        pill.setBackground(accentGradV(2));
        l.addView(pill, new LinearLayout.LayoutParams(dp(3), dp(14)));
        TextView t = tv(title, 13, text2, 600);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
        tp.setMarginStart(dp(8));
        tp.setMarginEnd(dp(8));
        l.addView(t, tp);
        View line = new View(c);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.RIGHT_LEFT, new int[]{Col.alpha(ink, 0.12f), 0});
        line.setBackground(g);
        l.addView(line, new LinearLayout.LayoutParams(0, Math.max(1, dp(1)), 1));
        return l;
    }

    GradientDrawable accentGradV(float r) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{dark ? 0xFF4F6BE8 : GRAD1, GRAD1});
        g.setCornerRadius(dp(r));
        return g;
    }

    TextView note(String s) {
        TextView t = tv(s, 12, muted, 400);
        t.setPadding(dp(18), dp(4), dp(18), dp(10));
        t.setLineSpacing(dp(2), 1f);
        return t;
    }

    static void press(View v, float to) {
        v.setOnTouchListener((x, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) x.animate().scaleX(to).scaleY(to).setDuration(90).start();
            else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) x.animate().scaleX(1).scaleY(1).setDuration(160).start();
            return false;
        });
    }

    TextView primary(String s, Runnable r) {
        TextView b = tv(s, 15, 0xFFFFFFFF, 600);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(18), dp(12), dp(18), dp(12));
        b.setBackground(accentGrad(22));
        b.setOnClickListener(v -> { if (v.isEnabled()) r.run(); });
        press(b, 0.97f);
        return b;
    }

    TextView secondary(String s, Runnable r) {
        TextView b = tv(s, 15, text, 600);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(16), dp(12), dp(16), dp(12));
        b.setBackground(roundStroke(Col.alpha(ink, 0.06f), 22, Col.alpha(ink, 0.12f), 1));
        b.setOnClickListener(v -> r.run());
        press(b, 0.97f);
        return b;
    }

    TextView textBtn(String s, Runnable r) {
        TextView b = tv(s, 15, accent, 600);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(14), dp(12), dp(14), dp(12));
        b.setOnClickListener(v -> r.run());
        return b;
    }

    /** Pill chip (spec gallery 2.1 item 5). */
    TextView chip(String label, int dot, boolean selected) {
        TextView t = tv(label, 13, selected ? text : text2, selected ? 700 : 500);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(13), dp(8), dp(13), dp(8));
        t.setSingleLine();
        if (selected) t.setBackground(roundStroke(Col.alpha(accent, dark ? 0.16f : 0.1f), 100, Col.alpha(accent, 0.55f), 1));
        else t.setBackground(roundStroke(0, 100, Col.alpha(ink, 0.13f), 1));
        if (dot != 0) {
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(dot);
            g.setStroke(Math.max(1, dp(0.6f)), Col.alpha(ink, 0.25f));
            g.setSize(dp(9), dp(9));
            t.setCompoundDrawablesRelative(g, null, null, null);
            t.setCompoundDrawablePadding(dp(6));
        }
        return t;
    }

    /** Segmented control with a sliding accent lens. */
    LinearLayout segmented(String[] labels, int sel, IntConsumer on) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setPadding(dp(4), dp(4), dp(4), dp(4));
        l.setBackground(roundStroke(Col.alpha(ink, 0.06f), 100, Col.alpha(ink, 0.08f), 1));
        for (int i = 0; i < labels.length; i++) {
            final int k = i;
            TextView t = tv(labels[i], 13.5f, i == sel ? 0xFFFFFFFF : text2, i == sel ? 700 : 500);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(6), dp(9), dp(6), dp(9));
            t.setSingleLine();
            t.setEllipsize(TextUtils.TruncateAt.END);
            if (i == sel) t.setBackground(accentGrad(100));
            t.setOnClickListener(v -> on.accept(k));
            l.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        return l;
    }

    /** Custom 52×32 switch. */
    final class Switch extends View {
        boolean on;
        float pos;
        Consumer<Boolean> listener;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Switch(boolean on) {
            super(c);
            this.on = on;
            pos = on ? 1 : 0;
            setOnClickListener(v -> set(!this.on, true));
        }
        void set(boolean v, boolean user) {
            on = v;
            ValueAnimator a = ValueAnimator.ofFloat(pos, v ? 1 : 0);
            a.setDuration(220);
            a.addUpdateListener(x -> { pos = (float) x.getAnimatedValue(); invalidate(); });
            a.start();
            if (user && listener != null) listener.accept(v);
        }
        @Override protected void onMeasure(int a, int b) { setMeasuredDimension(dp(52), dp(32)); }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            p.setShader(null);
            p.setColor(Col.alpha(ink, 0.12f));
            cv.drawRoundRect(0, 0, w, h, h / 2, h / 2, p);
            if (pos > 0) {
                p.setShader(new LinearGradient(0, 0, w, h, Col.alpha(GRAD1, pos), Col.alpha(dark ? 0xFF3A55D0 : 0xFF2A48C8, pos), Shader.TileMode.CLAMP));
                cv.drawRoundRect(0, 0, w, h, h / 2, h / 2, p);
                p.setShader(null);
            }
            float r = dp(13), cx = dp(16) + pos * dp(20);
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            if (rtl) cx = w - cx;
            p.setColor(0x33000000);
            cv.drawCircle(cx, h / 2 + dp(1), r, p);
            p.setColor(0xFFFFFFFF);
            cv.drawCircle(cx, h / 2, r, p);
            if (pos > 0.5f) {
                p.setColor(Col.alpha(GRAD1, (pos - 0.5f) * 2));
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dp(2));
                p.setStrokeCap(Paint.Cap.ROUND);
                float s = dp(4.5f);
                cv.drawLine(cx - s, h / 2, cx - s * 0.2f, h / 2 + s * 0.75f, p);
                cv.drawLine(cx - s * 0.2f, h / 2 + s * 0.75f, cx + s, h / 2 - s * 0.6f, p);
                p.setStyle(Paint.Style.FILL);
            }
        }
    }

    /** Switch row with title and optional subtitle. */
    LinearLayout switchRow(String title, String sub, boolean checked, Consumer<Boolean> on) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(12), dp(18), dp(12));
        LinearLayout texts = new LinearLayout(c);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(tv(title, 15, text, 500));
        if (sub != null) { TextView s = tv(sub, 12, muted, 400); s.setLineSpacing(dp(1.5f), 1f); texts.addView(s); }
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        Switch sw = new Switch(checked);
        sw.listener = on;
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, -2);
        sp.setMarginStart(dp(12));
        row.addView(sw, sp);
        row.setOnClickListener(v -> sw.set(!sw.on, true));
        row.setTag(sw);
        return row;
    }

    /** Row with title, subtitle and a trailing value (opens something). */
    LinearLayout valueRow(String title, String sub, String value, Runnable onClick) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(13), dp(18), dp(13));
        LinearLayout texts = new LinearLayout(c);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(tv(title, 15, text, 500));
        if (sub != null) texts.addView(tv(sub, 12, muted, 400));
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        if (value != null) {
            TextView v = tv(value, 13, accent, 600);
            v.setMaxWidth(dp(160));
            v.setSingleLine();
            v.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(v);
        }
        if (onClick != null) { row.setOnClickListener(x -> onClick.run()); press(row, 0.98f); }
        return row;
    }

    /** Slider row: title + value pill + SeekBar. */
    LinearLayout slider(String title, int min, int max, int val, String unit, IntConsumer on) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(12), dp(18), dp(8));
        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(tv(title, 15, text, 500), new LinearLayout.LayoutParams(0, -2, 1));
        TextView pill = tv(val + unit, 12, accent, 600);
        pill.setPadding(dp(9), dp(3), dp(9), dp(3));
        pill.setBackground(round(Col.alpha(accent, 0.14f), dp(100)));
        top.addView(pill);
        box.addView(top);
        SeekBar sb = new SeekBar(c);
        sb.setMin(min);
        sb.setMax(max);
        sb.setProgress(val);
        sb.getProgressDrawable().setTint(dark ? 0xFF6F86F0 : GRAD1);
        sb.getThumb().setTint(dark ? 0xFFFFFFFF : GRAD1);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) { pill.setText(p + unit); if (u) on.accept(p); }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(4);
        box.addView(sb, lp);
        return box;
    }

    /** Small view drawing a core.AppIcons glyph. */
    View icon(String name, float sizeDp, int color) {
        View v = new View(c) {
            @Override protected void onDraw(Canvas cv) { AppIcons.draw(cv, name, getWidth() / 2f, getHeight() / 2f, dp(sizeDp), color); }
        };
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp + 4), dp(sizeDp + 4)));
        return v;
    }

    /** Centred dialog card (radius 24, surface gradient, 1 dp border, max 85 % height, scrollable). */
    Dialog sheet(View content) {
        Dialog dl = new Dialog(c);
        dl.requestWindowFeature(Window.FEATURE_NO_TITLE);
        ScrollView sv = new ScrollView(c);
        sv.setFillViewport(false);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(content);
        FrameLayout frame = new FrameLayout(c) {
            @Override protected void onMeasure(int w, int h) {
                int max = (int) (getResources().getDisplayMetrics().heightPixels * 0.85f);
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
            }
        };
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{surface1, surface2});
        g.setCornerRadius(dp(24));
        g.setStroke(Math.max(1, dp(1)), Col.alpha(ink, 0.1f));
        frame.setBackground(g);
        frame.setClipToOutline(true);
        frame.addView(sv);
        frame.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        dl.setContentView(frame);
        Window win = dl.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            win.setLayout(c.getResources().getDisplayMetrics().widthPixels - dp(24), ViewGroup.LayoutParams.WRAP_CONTENT);
            win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            win.setDimAmount(0.55f);
        }
        return dl;
    }

    LinearLayout col(int padDp) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(padDp), dp(padDp), dp(padDp), dp(padDp));
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    HorizontalScrollView hscroll(View child) {
        HorizontalScrollView h = new HorizontalScrollView(c);
        h.setHorizontalScrollBarEnabled(false);
        h.setOverScrollMode(View.OVER_SCROLL_NEVER);
        h.addView(child);
        return h;
    }

    static LinearLayout.LayoutParams lp(int w, int h, float weight) { return new LinearLayout.LayoutParams(w, h, weight); }

    LinearLayout.LayoutParams margins(int w, int h, float l, float t, float r, float b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    void toast(String s) { android.widget.Toast.makeText(c, s, android.widget.Toast.LENGTH_SHORT).show(); }

    static final RectF R = new RectF();
    static LayerDrawable layers(android.graphics.drawable.Drawable... d) { return new LayerDrawable(d); }
}
