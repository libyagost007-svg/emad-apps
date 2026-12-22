package ly.emad.midad.tools;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import ly.emad.midad.core.Host;
import ly.emad.midad.core.Prefs;
import ly.emad.midad.theme.KTheme;

/** Small view kit for the tool panels. Everything takes its colours from the keyboard theme. */
final class Ui {
    private Ui() { }

    static final int MP = ViewGroup.LayoutParams.MATCH_PARENT, WC = ViewGroup.LayoutParams.WRAP_CONTENT;

    static float dp(Context c, float v) { return Prefs.dp(c, v); }
    static int px(Context c, float v) { return Math.round(Prefs.dp(c, v)); }

    static int alpha(int color, float a) { return (color & 0x00FFFFFF) | (Math.round(Color.alpha(color) * a) << 24); }

    static int mix(int a, int b, float t) {
        return Color.argb(Math.round(Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t),
                Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    static boolean isDark(int c) { return (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000 < 128; }

    /** Card colour for panel items: the key colour, made a bit see-through when the theme's keys are fully transparent. */
    static int card(KTheme t) { return Color.alpha(t.key) < 40 ? alpha(t.text, 0.10f) : t.key; }
    static int cardPressed(KTheme t) { return Color.alpha(t.keyPressed) < 40 ? alpha(t.text, 0.22f) : t.keyPressed; }
    static int sub(KTheme t) { return t.hint; }
    static int line(KTheme t) { return alpha(t.text, 0.12f); }

    static GradientDrawable round(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(r);
        return g;
    }

    static Drawable press(int normal, int pressed, float r) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, round(pressed, r));
        s.addState(new int[]{android.R.attr.state_selected}, round(pressed, r));
        s.addState(new int[]{}, round(normal, r));
        s.setExitFadeDuration(120);
        return s;
    }

    static boolean arabic(CharSequence s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x0600 && c <= 0x06FF || c >= 0x0750 && c <= 0x077F || c >= 0xFB50 && c <= 0xFEFF) return true;
            if (Character.isLetter(c)) return false;
        }
        return false;
    }

    static Typeface face(KTheme t, CharSequence s, boolean bold) {
        Typeface f = arabic(s) ? t.arFont : t.enFont;
        if (f == null) f = Typeface.DEFAULT;
        if (bold) return t.boldFont != null && !arabic(s) ? t.boldFont : Typeface.create(f, Typeface.BOLD);
        return f;
    }

    static TextView text(Context c, KTheme t, CharSequence s, float sp, int color, boolean bold) {
        TextView v = new TextView(c);
        v.setText(s);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        v.setTextColor(color);
        v.setTypeface(face(t, s, bold));
        v.setIncludeFontPadding(false);
        return v;
    }

    static void tap(View v) {
        Context c = v.getContext();
        if (Prefs.b(c, "vibrate", true) && !Prefs.b(c, "muted", false))
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
    }

    /** Pressed views shrink a little, like the keyboard's own buttons. */
    static void shrinkOnPress(View v) {
        v.setOnTouchListener((vv, e) -> {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) vv.animate().scaleX(0.94f).scaleY(0.94f).setDuration(70).start();
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) vv.animate().scaleX(1f).scaleY(1f).setDuration(110).start();
            return false;
        });
    }

    static LinearLayout row(Context c) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.HORIZONTAL); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    static LinearLayout col(Context c) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }

    static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    static LinearLayout.LayoutParams lp(int w, int h, float weight) { return new LinearLayout.LayoutParams(w, h, weight); }
    static LinearLayout.LayoutParams lpm(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h); p.setMargins(l, t, r, b); return p;
    }

    /** A plain icon. */
    static final class IconView extends View {
        String name; int color; float sizePx;
        IconView(Context c, String name, int color, float sizeDp) { super(c); this.name = name; this.color = color; sizePx = dp(c, sizeDp); }
        void set(String n, int col) { name = n; color = col; invalidate(); }
        @Override protected void onDraw(Canvas c) { ToolIcons.draw(c, name, getWidth() / 2f, getHeight() / 2f, sizePx, color); }
    }

    /** Round icon button (no background until pressed, like the iOS toolbar). */
    static View iconBtn(Host h, String icon, float boxDp, float iconDp, String desc, View.OnClickListener l) {
        KTheme t = h.theme();
        Context c = h.ctx();
        IconView v = new IconView(c, icon, t.toolbarIcon, iconDp);
        v.setBackground(press(0, alpha(t.text, 0.12f), dp(c, boxDp / 2)));
        v.setContentDescription(desc);
        v.setLayoutParams(lp(px(c, boxDp), px(c, boxDp)));
        v.setOnClickListener(x -> { tap(x); l.onClick(x); });
        return v;
    }

    /** Pill with optional icon and label, key coloured. */
    static TextView chip(Host h, String label, boolean selected, View.OnClickListener l) {
        KTheme t = h.theme(); Context c = h.ctx();
        TextView v = text(c, t, label, 13.5f, selected ? t.accentText : t.text, false);
        v.setGravity(Gravity.CENTER);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setPadding(px(c, 12), 0, px(c, 12), 0);
        v.setMinHeight(px(c, 32));
        v.setBackground(press(selected ? t.accent : card(t), selected ? mix(t.accent, Color.BLACK, 0.15f) : cardPressed(t), dp(c, 16)));
        if (l != null) v.setOnClickListener(x -> { tap(x); l.onClick(x); });
        return v;
    }

    /** Full button: accent (primary) or card coloured. */
    static TextView button(Host h, String label, boolean primary, View.OnClickListener l) {
        KTheme t = h.theme(); Context c = h.ctx();
        TextView v = text(c, t, label, 14.5f, primary ? t.accentText : t.text, true);
        v.setGravity(Gravity.CENTER);
        v.setSingleLine(true);
        v.setPadding(px(c, 14), 0, px(c, 14), 0);
        v.setBackground(press(primary ? t.accent : card(t), primary ? mix(t.accent, Color.BLACK, 0.18f) : cardPressed(t), dp(c, 10)));
        v.setOnClickListener(x -> { tap(x); l.onClick(x); });
        shrinkOnPress(v);
        return v;
    }

    /** Horizontal strip of chips, scrolling when needed, RTL. */
    static HorizontalScrollView chipStrip(Context c, LinearLayout inner) {
        HorizontalScrollView hs = new HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
        hs.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        inner.setPadding(px(c, 8), 0, px(c, 8), 0);
        hs.addView(inner, new FrameLayout.LayoutParams(WC, MP));
        return hs;
    }

    /** Scrolls an RTL strip back to its start (the right edge). */
    static void scrollStart(HorizontalScrollView hs) {
        hs.post(() -> {
            View ch = hs.getChildAt(0);
            if (ch != null) hs.scrollTo(Math.max(0, ch.getWidth() - hs.getWidth()), 0);
        });
    }

    static View spacer(Context c, float wDp) { View v = new View(c); v.setLayoutParams(lp(px(c, wDp), 1)); return v; }

    /** Root of every panel: content plus an overlay layer for menus, sheets and inline editors. */
    static class PanelRoot extends FrameLayout {
        final Host h;
        View overlay;
        PanelRoot(Host h) {
            super(h.ctx());
            this.h = h;
            setLayoutDirection(LAYOUT_DIRECTION_RTL);
            setClipChildren(true);
        }

        void setContent(View v) { removeAllViews(); addView(v, new LayoutParams(MP, MP)); overlay = null; }

        /** Covers the panel with v (full size). A dim layer closes it when tapped outside its children. */
        void showOverlay(View v, boolean dim) {
            closeOverlay();
            FrameLayout layer = new FrameLayout(getContext());
            if (dim) layer.setBackgroundColor(0x55000000);
            layer.setClickable(true);
            layer.setOnClickListener(x -> closeOverlay());
            layer.addView(v);
            addView(layer, new LayoutParams(MP, MP));
            overlay = layer;
            layer.setAlpha(0f);
            layer.animate().alpha(1f).setDuration(140).start();
        }

        /** Full-panel sheet (no dim) drawn on the keyboard background colour. */
        void showSheet(View v) {
            closeOverlay();
            FrameLayout layer = new FrameLayout(getContext());
            layer.setBackgroundColor(sheetBg(h.theme()));
            layer.setClickable(true);
            layer.addView(v, new LayoutParams(MP, MP));
            addView(layer, new LayoutParams(MP, MP));
            overlay = layer;
            layer.setTranslationY(dp(getContext(), 24)); layer.setAlpha(0f);
            layer.animate().translationY(0).alpha(1f).setDuration(160).start();
        }

        void closeOverlay() {
            if (overlay != null) { removeView(overlay); overlay = null; }
        }
        boolean hasOverlay() { return overlay != null; }
    }

    /** Opaque version of the keyboard background for sheets that cover the panel. */
    static int sheetBg(KTheme t) {
        int bg = t.bg;
        if (Color.alpha(bg) < 255) bg = t.dark ? 0xFF1C1C1E : 0xFFD1D4DA;
        return bg;
    }

    /** A centred popup menu card listing actions. */
    static View menu(Host h, PanelRoot root, String title, String[] labels, String[] icons, java.util.function.IntConsumer onPick) {
        KTheme t = h.theme(); Context c = h.ctx();
        LinearLayout box = col(c);
        box.setBackground(round(t.dark ? 0xFF2C2C2E : 0xFFFFFFFF, dp(c, 14)));
        box.setElevation(dp(c, 8));
        box.setPadding(0, px(c, 6), 0, px(c, 6));
        int fg = t.dark ? 0xFFFFFFFF : 0xFF000000;
        if (title != null && !title.isEmpty()) {
            TextView tt = text(c, t, title, 12.5f, t.dark ? 0xFF98989F : 0xFF6E6E73, false);
            tt.setPadding(px(c, 16), px(c, 6), px(c, 16), px(c, 6));
            tt.setMaxLines(2); tt.setEllipsize(TextUtils.TruncateAt.END);
            box.addView(tt);
        }
        for (int i = 0; i < labels.length; i++) {
            final int k = i;
            LinearLayout r = row(c);
            r.setPadding(px(c, 16), 0, px(c, 16), 0);
            r.setBackground(press(0, alpha(fg, 0.08f), 0));
            if (icons != null && icons[i] != null) {
                IconView iv = new IconView(c, icons[i], labels[i].startsWith("حذف") ? 0xFFFF3B30 : fg, 19);
                r.addView(iv, lp(px(c, 26), px(c, 26)));
                r.addView(spacer(c, 12));
            }
            TextView l = text(c, t, labels[i], 15, labels[i].startsWith("حذف") ? 0xFFFF3B30 : fg, false);
            r.addView(l, lp(0, WC, 1));
            r.setOnClickListener(x -> { tap(x); root.closeOverlay(); onPick.accept(k); });
            box.addView(r, lp(MP, px(c, 42)));
        }
        android.widget.ScrollView sv = new android.widget.ScrollView(c);
        sv.addView(box);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(px(c, 250), WC, Gravity.CENTER);
        p.topMargin = px(c, 6); p.bottomMargin = px(c, 6);
        sv.setLayoutParams(p);
        sv.setClickable(true);
        return sv;
    }

    static void animateHeight(View v, int from, int to) {
        ValueAnimator a = ValueAnimator.ofInt(from, to);
        a.setDuration(180);
        a.addUpdateListener(x -> { v.getLayoutParams().height = (int) x.getAnimatedValue(); v.requestLayout(); });
        a.start();
    }
}
