package ly.emad.midad.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

/** The app's look: dark navy + gold (like 2.x), RTL, and the small building blocks every page uses. */
final class Ui {
    private Ui() { }

    static final int BG = 0xFF0B1226, BG2 = 0xFF0F1830, CARD = 0xFF141E3A, CARD2 = 0xFF1A2647, LINE = 0x26FFFFFF,
            TEXT = 0xFFF4F1E8, TEXT2 = 0xFFD6D9E6, MUTED = 0xFF98A0BC,
            DANGER = 0xFFE86A6F, OK = 0xFF4CC38A, WARN = 0xFFE9B949;
    /** The accent (3.1.1: his chosen blue, setting {@code accent}; was gold). Names kept so every page follows it. */
    static int GOLD = 0xFF0A84FF, GOLD2 = 0xFF5AACFF, GOLD_DARK = 0xFF0060C8, ON_GOLD = 0xFFFFFFFF;
    private static Context app;
    private static String fontId = ly.emad.midad.core.Style.DEFAULT_FONT;

    /** Takes the accent and font in effect (saved or unsaved); true when either changed. */
    static boolean apply(Context c, ly.emad.midad.core.Prefs.Src s) {
        app = c.getApplicationContext();
        int a = ly.emad.midad.core.Style.accent(s);
        String f = ly.emad.midad.core.Style.fontId(s);
        boolean changed = a != GOLD || !f.equals(fontId);
        GOLD = a;
        GOLD2 = mix(a, 0xFFFFFFFF, 0.35f);
        GOLD_DARK = mix(a, 0xFF000000, 0.25f);
        fontId = f;
        return changed;
    }

    /** The accent at alpha a (0..255). */
    static int ga(int a) { return (a << 24) | (GOLD & 0xFFFFFF); }

    static int mix(int x, int y, float t) {
        int r = Math.round(((x >> 16) & 255) * (1 - t) + ((y >> 16) & 255) * t);
        int g = Math.round(((x >> 8) & 255) * (1 - t) + ((y >> 8) & 255) * t);
        int b = Math.round((x & 255) * (1 - t) + (y & 255) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    interface OnBool { void on(boolean v); }
    interface OnInt { void on(int v); }
    interface OnStr { void on(String v); }

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    static Typeface font(int weight) {
        return app == null ? Typeface.create(Typeface.DEFAULT, weight, false) : ly.emad.midad.core.Style.typeface(app, fontId, weight);
    }

    /** Puts the chosen font on every text in v (keeps each one's weight). Views a page builds without {@link #text} too. */
    static void fontTree(View v) {
        if (v instanceof TextView) {
            TextView t = (TextView) v;
            Typeface cur = t.getTypeface();
            int w = cur == null ? 400 : cur.getWeight();
            Typeface want = font(w);
            if (cur != want) {
                t.setTypeface(want);
                // line height from the Latin face, as iOS keeps it: the Arabic face's tall metrics would make every line and
                // page much taller than with the phone's font
                t.setFallbackLineSpacing(!ly.emad.midad.core.Style.compact(fontId));
            }
        }
        if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) fontTree(g.getChildAt(i)); }
    }

    /** 3.1.18: a text that is never cut. With the line height taken from the Latin face, an Arabic letter can reach past the line
     *  (the dots under the last ي of «أهلًا بك في مِداد» were cut on his phone): only what its own letters need is added. */
    static final class Whole extends TextView {
        private String was;
        private float size;
        private Object face;
        private int up, down;

        Whole(Context c) { super(c); }

        private boolean fit() {
            android.graphics.Paint p = getPaint();
            if (p == null || isFallbackLineSpacing()) return false;        // p is null while the view is being made
            String s = String.valueOf(getText());
            if (!s.equals(was) || p.getTextSize() != size || p.getTypeface() != face) {
                was = s; size = p.getTextSize(); face = p.getTypeface();
                android.graphics.Rect r = new android.graphics.Rect();
                p.getTextBounds(s, 0, s.length(), r);
                android.graphics.Paint.FontMetricsInt m = p.getFontMetricsInt();
                boolean pad = getIncludeFontPadding();
                up = Math.max(0, (pad ? m.top : m.ascent) - r.top + 1);
                down = Math.max(0, r.bottom - (pad ? m.bottom : m.descent) + 1);
            }
            return true;
        }

        @Override public int getCompoundPaddingTop() { return super.getCompoundPaddingTop() + (fit() ? up : 0); }
        @Override public int getCompoundPaddingBottom() { return super.getCompoundPaddingBottom() + (fit() ? down : 0); }
    }

    static TextView text(Context c, CharSequence s, float sp, int weight, int color) {
        TextView t = new Whole(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTypeface(font(weight));
        t.setTextColor(color);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        t.setIncludeFontPadding(true);
        return t;
    }

    static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }

    static LinearLayout.LayoutParams lp(int w, int h, float weight) { return new LinearLayout.LayoutParams(w, h, weight); }

    static LinearLayout.LayoutParams lpm(int w, int h, Context c, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMarginStart(dp(c, l));
        p.topMargin = dp(c, t);
        p.setMarginEnd(dp(c, r));
        p.bottomMargin = dp(c, b);
        return p;
    }

    static LinearLayout vbox(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout hbox(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static GradientDrawable round(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    static GradientDrawable outline(int fill, int stroke, int strokePx, float radius) {
        GradientDrawable g = round(fill, radius);
        g.setStroke(strokePx, stroke);
        return g;
    }

    static GradientDrawable goldGradient(float radius) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{GOLD2, GOLD, GOLD_DARK});
        g.setCornerRadius(radius);
        return g;
    }

    static Drawable ripple(Drawable content, Drawable mask) {
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), content, mask);
    }

    /** A soft card: navy gradient, hairline gold edge, 20 dp corners. */
    static void card(View v) {
        Context c = v.getContext();
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{CARD2, CARD});
        g.setCornerRadius(dp(c, 20));
        g.setStroke(Math.max(1, dp(c, 1)), Ui.ga(0x22));
        v.setBackground(g);
        v.setElevation(dp(c, 3));
    }

    static LinearLayout cardBox(Context c) {
        LinearLayout l = vbox(c);
        card(l);
        l.setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 12));
        return l;
    }

    /** Gentle press scale. */
    static void press(View v) {
        v.setOnTouchListener((view, e) -> {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) view.animate().scaleX(0.97f).scaleY(0.97f).setDuration(80).start();
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) view.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
            return false;
        });
    }

    /** Gold primary button. */
    static TextView primary(Context c, String s, View.OnClickListener l) {
        TextView t = text(c, s, 15, 700, ON_GOLD);
        t.setGravity(Gravity.CENTER);
        t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        t.setPadding(dp(c, 18), dp(c, 11), dp(c, 18), dp(c, 11));
        t.setBackground(ripple(goldGradient(dp(c, 22)), null));
        t.setOnClickListener(l);
        t.setContentDescription(s);
        press(t);
        return t;
    }

    /** Outline button (gold text on navy). */
    static TextView secondary(Context c, String s, View.OnClickListener l) {
        TextView t = text(c, s, 14, 600, GOLD2);
        t.setGravity(Gravity.CENTER);
        t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        t.setPadding(dp(c, 14), dp(c, 9), dp(c, 14), dp(c, 9));
        t.setBackground(ripple(outline(Ui.ga(0x14), Ui.ga(0x66), Math.max(1, dp(c, 1)), dp(c, 20)), null));
        t.setOnClickListener(l);
        t.setContentDescription(s);
        press(t);
        return t;
    }

    static TextView danger(Context c, String s, View.OnClickListener l) {
        TextView t = secondary(c, s, l);
        t.setTextColor(DANGER);
        t.setBackground(ripple(outline(0x14E86A6F, 0x66E86A6F, Math.max(1, dp(c, 1)), dp(c, 20)), null));
        return t;
    }

    /** Small square-ish button (− / + / ↑ / ↓ / ✕) with its own description. */
    static TextView small(Context c, String s, String desc, View.OnClickListener l) {
        TextView t = text(c, s, 17, 700, GOLD2);
        t.setGravity(Gravity.CENTER);
        t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        t.setMinWidth(dp(c, 40));
        t.setMinHeight(dp(c, 38));
        t.setPadding(dp(c, 8), 0, dp(c, 8), 0);
        t.setBackground(ripple(outline(Ui.ga(0x1A), Ui.ga(0x55), Math.max(1, dp(c, 1)), dp(c, 12)), null));
        t.setOnClickListener(l);
        t.setContentDescription(desc);
        return t;
    }

    /** Selectable pill. setSelected(true) = gold. */
    static TextView chip(Context c, String s, boolean selected, View.OnClickListener l) {
        TextView t = text(c, s, 13.5f, 600, TEXT2);
        t.setGravity(Gravity.CENTER);
        t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        t.setPadding(dp(c, 14), dp(c, 8), dp(c, 14), dp(c, 8));
        t.setContentDescription(s);
        t.setOnClickListener(l);
        setChip(t, selected);
        return t;
    }

    static void setChip(TextView t, boolean selected) {
        Context c = t.getContext();
        t.setSelected(selected);
        if (selected) {
            t.setBackground(ripple(goldGradient(dp(c, 18)), null));
            t.setTextColor(ON_GOLD);
        } else {
            t.setBackground(ripple(outline(0x10FFFFFF, LINE, Math.max(1, dp(c, 1)), dp(c, 18)), null));
            t.setTextColor(TEXT2);
        }
    }

    static View section(Context c, String title) {
        LinearLayout l = hbox(c);
        l.setPaddingRelative(dp(c, 22), dp(c, 18), dp(c, 22), dp(c, 8));
        View pill = new View(c);
        pill.setBackground(goldGradient(dp(c, 2)));
        l.addView(pill, lp(dp(c, 3), dp(c, 15)));
        TextView t = text(c, title, 13.5f, 700, GOLD2);
        LinearLayout.LayoutParams tl = lp(WRAP, WRAP);
        tl.setMarginStart(dp(c, 9));
        l.addView(t, tl);
        return l;
    }

    static TextView note(Context c, String s) {
        TextView t = text(c, s, 12.5f, 400, MUTED);
        t.setLineSpacing(dp(c, 3), 1f);
        return t;
    }

    static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(0x14FFFFFF);
        v.setLayoutParams(lp(MATCH, Math.max(1, dp(c, 1))));
        return v;
    }

    static EditText field(Context c, String hint, String desc) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setHintTextColor(0x88A7AEC6);
        e.setTextColor(TEXT);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        e.setTypeface(font(500));
        e.setBackground(outline(0x14FFFFFF, Ui.ga(0x33), Math.max(1, dp(c, 1)), dp(c, 14)));
        e.setPadding(dp(c, 14), dp(c, 10), dp(c, 14), dp(c, 10));
        e.setContentDescription(desc);
        e.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        return e;
    }

    static void ellipsize(TextView t, int lines) {
        t.setMaxLines(lines);
        t.setEllipsize(TextUtils.TruncateAt.END);
    }

    // ---------------------------------------------------------------- rows
    /** Title (+ optional one-line explanation) and a gold switch; the whole row toggles. desc of the switch = title. */
    static View switchRow(Context c, String title, String sub, boolean value, OnBool on) {
        LinearLayout row = hbox(c);
        row.setPadding(dp(c, 18), dp(c, 12), dp(c, 18), dp(c, 12));
        LinearLayout texts = vbox(c);
        texts.addView(text(c, title, 15, 600, TEXT));
        if (sub != null) {
            TextView s = note(c, sub);
            s.setPadding(0, dp(c, 2), 0, 0);
            texts.addView(s);
        }
        row.addView(texts, lp(0, WRAP, 1));
        // 3.1.6 (his picture: the switch was on and he read it as off): in Arabic the thumb of a switch that is on sits on the
        // left, so the state is also written beside it, and on and off differ clearly: white thumb on a solid track when on,
        // a dim grey thumb on a faint track when off.
        TextView state = text(c, "", 12, 700, TEXT2);
        state.setPadding(dp(c, 8), 0, dp(c, 6), 0);
        Switch sw = new Switch(c);
        sw.setChecked(value);
        sw.setContentDescription(title);
        sw.setThumbTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{0xFFFFFFFF, 0xFF7C8299}));
        sw.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{GOLD, 0x33FFFFFF}));
        sw.setTrackTintMode(android.graphics.PorterDuff.Mode.SRC_IN);
        setState(state, value);
        sw.setOnCheckedChangeListener((b, v) -> { setState(state, v); on.on(v); });
        row.addView(state, lp(WRAP, WRAP));
        row.addView(sw, lp(WRAP, WRAP));
        row.setOnClickListener(v -> sw.toggle());
        row.setBackground(ripple(null, round(Color.WHITE, dp(c, 16))));
        return row;
    }

    private static void setState(TextView t, boolean on) {
        t.setText(on ? "مفعّل" : "متوقف");
        t.setTextColor(on ? GOLD2 : 0xFF8A90A6);
        t.setContentDescription(on ? "الحالة مفعّل" : "الحالة متوقف");
    }

    /** Title, value pill and a gold slider with − / + steps (desc "<title> أقل" / "<title> أكثر"; the slider's desc = title). */
    static View sliderRow(Context c, String title, String sub, int min, int max, int step, int value, String unit, OnInt on) {
        LinearLayout box = vbox(c);
        box.setPadding(dp(c, 18), dp(c, 10), dp(c, 18), dp(c, 10));
        LinearLayout head = hbox(c);
        head.addView(text(c, title, 15, 600, TEXT), lp(0, WRAP, 1));
        TextView val = text(c, "", 13, 700, GOLD2);
        val.setPadding(dp(c, 10), dp(c, 3), dp(c, 10), dp(c, 3));
        val.setBackground(round(Ui.ga(0x22), dp(c, 20)));
        val.setContentDescription(title + " القيمة");
        head.addView(val, lp(WRAP, WRAP));
        box.addView(head);
        if (sub != null) box.addView(note(c, sub));
        LinearLayout line = hbox(c);
        line.setPadding(0, dp(c, 6), 0, 0);
        SeekBar sb = new SeekBar(c);
        sb.setMax((max - min) / step);
        int v0 = Math.max(min, Math.min(max, value));
        sb.setProgress((v0 - min) / step);
        sb.setContentDescription(title);
        sb.setProgressTintList(ColorStateList.valueOf(GOLD));
        sb.setThumbTintList(ColorStateList.valueOf(GOLD2));
        sb.setProgressBackgroundTintList(ColorStateList.valueOf(0x55FFFFFF));
        final int[] cur = {v0};
        Runnable show = () -> val.setText(cur[0] + unit);
        show.run();
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                cur[0] = min + p * step;
                show.run();
                if (user) on.on(cur[0]);
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        // the slider takes RTL: its start is on the right like the rest of the page
        line.addView(small(c, "−", title + " أقل", v -> {
            int n = Math.max(min, cur[0] - step);
            if (n == cur[0]) return;
            cur[0] = n;
            sb.setProgress((n - min) / step);
            show.run();
            on.on(n);
        }));
        line.addView(sb, lp(0, WRAP, 1));
        line.addView(small(c, "+", title + " أكثر", v -> {
            int n = Math.min(max, cur[0] + step);
            if (n == cur[0]) return;
            cur[0] = n;
            sb.setProgress((n - min) / step);
            show.run();
            on.on(n);
        }));
        box.addView(line);
        return box;
    }

    /** Title and a wrap of chips (one selected). opts = {value, label}; each chip's desc = "<title>: <label>". */
    static View choiceRow(Context c, String title, String sub, String[][] opts, String current, OnStr on) {
        LinearLayout box = vbox(c);
        box.setPadding(dp(c, 18), dp(c, 10), dp(c, 18), dp(c, 12));
        box.addView(text(c, title, 15, 600, TEXT));
        if (sub != null) box.addView(note(c, sub));
        Flow flow = new Flow(c, dp(c, 8));
        TextView[] chips = new TextView[opts.length];
        for (int i = 0; i < opts.length; i++) {
            final int idx = i;
            chips[i] = chip(c, opts[i][1], opts[i][0].equals(current), v -> {
                for (int j = 0; j < chips.length; j++) setChip(chips[j], j == idx);
                on.on(opts[idx][0]);
            });
            chips[i].setContentDescription(title + ": " + opts[i][1]); // the same word can be in two rows of a page
            flow.addView(chips[i]);
        }
        LinearLayout.LayoutParams fl = lp(MATCH, WRAP);
        fl.topMargin = dp(c, 8);
        box.addView(flow, fl);
        return box;
    }

    /** A row that opens something: title, small value line and a chevron. */
    static LinearLayout navRow(Context c, String title, String sub, View.OnClickListener l) {
        LinearLayout row = hbox(c);
        row.setPadding(dp(c, 18), dp(c, 14), dp(c, 14), dp(c, 14));
        LinearLayout texts = vbox(c);
        texts.addView(text(c, title, 15.5f, 600, TEXT));
        if (sub != null) {
            TextView s = note(c, sub);
            ellipsize(s, 1);
            texts.addView(s);
        }
        row.addView(texts, lp(0, WRAP, 1));
        TextView ch = text(c, "‹", 22, 400, GOLD);
        row.addView(ch, lp(WRAP, WRAP));
        row.setBackground(ripple(null, round(Color.WHITE, dp(c, 16))));
        row.setOnClickListener(l);
        row.setContentDescription(title);
        return row;
    }

    // ---------------------------------------------------------------- flow layout
    /** Wraps children into lines (right to left in RTL). Never grows past the width it is given. */
    static final class Flow extends ViewGroup {
        final int gap;

        Flow(Context c, int gap) { super(c); this.gap = gap; }

        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws);
            if (MeasureSpec.getMode(ws) == MeasureSpec.UNSPECIFIED) w = getResources().getDisplayMetrics().widthPixels;
            int x = 0, y = 0, lineH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View ch = getChildAt(i);
                if (ch.getVisibility() == GONE) continue;
                ch.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                int cw = ch.getMeasuredWidth(), chh = ch.getMeasuredHeight();
                if (x > 0 && x + cw > w) { x = 0; y += lineH + gap; lineH = 0; }
                x += cw + gap;
                lineH = Math.max(lineH, chh);
            }
            setMeasuredDimension(w, y + lineH);
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int w = r - l;
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            int x = 0, y = 0, lineH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View ch = getChildAt(i);
                if (ch.getVisibility() == GONE) continue;
                int cw = ch.getMeasuredWidth(), chh = ch.getMeasuredHeight();
                if (x > 0 && x + cw > w) { x = 0; y += lineH + gap; lineH = 0; }
                int left = rtl ? w - x - cw : x;
                ch.layout(left, y, left + cw, y + chh);
                x += cw + gap;
                lineH = Math.max(lineH, chh);
            }
        }
    }
}
