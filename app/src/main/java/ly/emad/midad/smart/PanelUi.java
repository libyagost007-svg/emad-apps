package ly.emad.midad.smart;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import ly.emad.midad.theme.KTheme;

/** View helpers for panels drawn inside the keyboard (colours from the keyboard theme, transparent background). */
public final class PanelUi {
    private PanelUi() { }

    public static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }
    public static int a(int color, float alpha) { return (color & 0x00FFFFFF) | (Math.round(Math.max(0, Math.min(1, alpha)) * 255) << 24); }

    public static GradientDrawable round(Context c, int fill, float rDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, rDp));
        return g;
    }

    public static GradientDrawable round(Context c, int fill, int stroke, float rDp) {
        GradientDrawable g = round(c, fill, rDp);
        g.setStroke(Math.max(1, dp(c, 1)), stroke);
        return g;
    }

    public static boolean hasArabic(CharSequence s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) { char ch = s.charAt(i); if (ch >= 0x0600 && ch <= 0x06FF || ch >= 0x0750 && ch <= 0x077F || ch >= 0xFB50 && ch <= 0xFEFF) return true; }
        return false;
    }

    public static Typeface face(KTheme t, CharSequence s, boolean bold) {
        if (bold) return t.boldFont != null ? t.boldFont : Typeface.DEFAULT_BOLD;
        Typeface f = hasArabic(s) || s == null || s.length() == 0 ? t.arFont : t.enFont;
        return f != null ? f : Typeface.DEFAULT;
    }

    public static TextView text(Context c, KTheme t, CharSequence s, float sp, int color, boolean bold) {
        TextView v = new TextView(c);
        v.setText(s);
        v.setTextSize(sp);
        v.setTextColor(color);
        v.setTypeface(face(t, s, bold));
        v.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        return v;
    }

    public static LinearLayout col(Context c) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }
    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    public static LinearLayout.LayoutParams lpw(float weight) { return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight); }
    public static LinearLayout.LayoutParams margins(LinearLayout.LayoutParams p, Context c, float l, float t, float r, float b) {
        p.setMargins(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
        return p;
    }

    /** Card surface over the keyboard background: same colour as keys. */
    public static GradientDrawable card(Context c, KTheme t) { return round(c, t.key, 14); }

    /** Pill chip; on = accent. */
    public static TextView chip(Context c, KTheme t, CharSequence s, boolean on, View.OnClickListener l) {
        TextView v = text(c, t, s, 13.5f, on ? t.accentText : t.text, false);
        v.setGravity(Gravity.CENTER);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setPadding(dp(c, 14), dp(c, 7), dp(c, 14), dp(c, 7));
        v.setBackground(round(c, on ? t.accent : t.key, 99));
        v.setMinHeight(dp(c, 34));
        if (l != null) { v.setOnClickListener(l); press(v); }
        return v;
    }

    /** Wide button; primary = accent filled. */
    public static TextView button(Context c, KTheme t, CharSequence s, boolean primary, View.OnClickListener l) {
        TextView v = text(c, t, s, 14.5f, primary ? t.accentText : t.text, primary);
        v.setGravity(Gravity.CENTER);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setPadding(dp(c, 14), dp(c, 9), dp(c, 14), dp(c, 9));
        v.setMinHeight(dp(c, 40));
        v.setBackground(round(c, primary ? t.accent : t.key, 12));
        if (l != null) { v.setOnClickListener(l); press(v); }
        return v;
    }

    /** Round icon button. */
    public static View iconButton(Context c, KTheme t, String icon, boolean filled, View.OnClickListener l) {
        IconView v = new IconView(c, icon, filled ? t.accentText : t.toolbarIcon, dp(c, 20));
        v.setBackground(round(c, filled ? t.accent : t.key, 99));
        v.setMinimumWidth(dp(c, 40));
        v.setMinimumHeight(dp(c, 40));
        if (l != null) { v.setOnClickListener(l); press(v); }
        return v;
    }

    /** Icon above a label, for grids of tools/actions. */
    public static LinearLayout tile(Context c, KTheme t, String icon, CharSequence label, View.OnClickListener l) {
        LinearLayout v = col(c);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(c, 4), dp(c, 10), dp(c, 4), dp(c, 8));
        v.setBackground(card(c, t));
        IconView iv = new IconView(c, icon, t.accent, dp(c, 22));
        v.addView(iv, lp(dp(c, 30), dp(c, 30)));
        TextView tv = text(c, t, label, 12.5f, t.text, false);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        v.addView(tv, margins(lp(-1, -2), c, 0, 4, 0, 0));
        if (l != null) { v.setOnClickListener(l); press(v); }
        return v;
    }

    public static ScrollView vscroll(Context c, View child) {
        ScrollView s = new ScrollView(c);
        s.setFillViewport(true);
        s.setVerticalScrollBarEnabled(false);
        s.setOverScrollMode(View.OVER_SCROLL_NEVER);
        s.addView(child, new FrameLayout.LayoutParams(-1, -2));
        return s;
    }

    /** Vertical scroll that grows with its content up to maxPx. */
    public static ScrollView vscrollMax(Context c, View child, int maxPx) {
        ScrollView s = new ScrollView(c) {
            @Override protected void onMeasure(int w, int h) {
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(maxPx, MeasureSpec.AT_MOST));
            }
        };
        s.setVerticalScrollBarEnabled(false);
        s.setOverScrollMode(View.OVER_SCROLL_NEVER);
        s.addView(child, new FrameLayout.LayoutParams(-1, -2));
        return s;
    }

    public static HorizontalScrollView hscroll(Context c, View child) {
        HorizontalScrollView s = new HorizontalScrollView(c);
        s.setHorizontalScrollBarEnabled(false);
        s.setOverScrollMode(View.OVER_SCROLL_NEVER);
        s.addView(child);
        return s;
    }

    public static View spinner(Context c, KTheme t) {
        ProgressBar p = new ProgressBar(c);
        p.setIndeterminate(true);
        p.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(t.accent));
        return p;
    }

    /** Centered message with optional button, for empty / error states. */
    public static LinearLayout message(Context c, KTheme t, String title, String body, String btn, View.OnClickListener l) {
        LinearLayout v = col(c);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(c, 24), dp(c, 12), dp(c, 24), dp(c, 12));
        if (title != null) {
            TextView tt = text(c, t, title, 16, t.text, true);
            tt.setGravity(Gravity.CENTER);
            v.addView(tt);
        }
        if (body != null) {
            TextView b = text(c, t, body, 13.5f, t.hint, false);
            b.setGravity(Gravity.CENTER);
            b.setLineSpacing(0, 1.15f);
            v.addView(b, margins(lp(-2, -2), c, 0, 6, 0, 0));
        }
        if (btn != null) v.addView(button(c, t, btn, true, l), margins(lp(-2, -2), c, 0, 14, 0, 0));
        return v;
    }

    @SuppressLint("ClickableViewAccessibility")
    public static void press(View v) {
        v.setOnTouchListener((x, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) x.animate().scaleX(0.96f).scaleY(0.96f).setDuration(80).start();
            else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) x.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
            return false;
        });
    }
}
