package ly.emad.midad.tools;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import ly.emad.midad.app.Page;
import ly.emad.midad.app.Sheets;
import ly.emad.midad.app.Ui;

/** Small building blocks for settings pages that Page has no call for: a note inside a card, an inline field,
 *  buttons inside a card, icon buttons on a row, radio rows. Used by the tools and smart pages. Owner: tools. */
public final class PageBits {
    private PageBits() { }

    /** A muted note line placed inside the current card (the original puts these under the rows of a card). */
    public static TextView cardNote(Page p, String text) {
        TextView t = Ui.text(p.act, text, 12.5f, 400, Ui.MUTED);
        t.setLineSpacing(Ui.dpf(p.act, 3), 1f);
        t.setPaddingRelative(Ui.dp(p.act, 18), Ui.dp(p.act, 10), Ui.dp(p.act, 18), Ui.dp(p.act, 12));
        p.view(t);
        return t;
    }

    /** A box with padding for custom content placed inside a card. */
    public static LinearLayout box(Context c) {
        LinearLayout b = Ui.vbox(c);
        b.setPaddingRelative(Ui.dp(c, 18), Ui.dp(c, 12), Ui.dp(c, 18), Ui.dp(c, 12));
        return b;
    }

    public static TextView label(Context c, String s) {
        TextView t = Ui.text(c, s, 13, 500, Ui.MUTED);
        t.setPadding(0, Ui.dp(c, 4), 0, Ui.dp(c, 6));
        return t;
    }

    public static EditText field(Context c, String hint, String value, boolean multi) {
        EditText e = Sheets.field(c, hint, value, multi);
        if (multi) e.setMinLines(2);
        return e;
    }

    /** Full-width primary button (accent). */
    public static TextView primary(Context c, String s, View.OnClickListener l) {
        return Ui.primary(c, s, l);
    }

    /** Full-width outlined/quiet button; danger paints it red. */
    public static TextView secondary(Context c, String s, boolean danger, View.OnClickListener l) {
        TextView t = Ui.text(c, s, 15, 600, danger ? Ui.DANGER : Ui.ACCENT);
        t.setGravity(Gravity.CENTER);
        t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        t.setPadding(Ui.dp(c, 18), Ui.dp(c, 12), Ui.dp(c, 18), Ui.dp(c, 12));
        android.graphics.drawable.GradientDrawable g = Ui.round(Ui.ink(0.05f), Ui.dp(c, 22));
        g.setStroke(Math.max(1, Ui.dp(c, 1)), Ui.alpha(danger ? Ui.DANGER : Ui.ACCENT, 0.45f));
        t.setBackground(g);
        t.setOnClickListener(l);
        t.setContentDescription(s);
        Ui.pressScale(t, 0.97f);
        return t;
    }

    /** Wraps a view with the page's side margins (16 dp) for full-width buttons under cards. */
    public static View inset(Context c, View v) {
        LinearLayout w = Ui.vbox(c);
        w.setPadding(Ui.dp(c, 16), Ui.dp(c, 8), Ui.dp(c, 16), Ui.dp(c, 8));
        w.addView(v, Ui.lp(Ui.MATCH, Ui.WRAP));
        return w;
    }

    public static LinearLayout.LayoutParams top(Context c, int dp) {
        LinearLayout.LayoutParams l = Ui.lp(Ui.MATCH, Ui.WRAP);
        l.topMargin = Ui.dp(c, dp);
        return l;
    }

    /** Round icon button (core.AppIcons name) for the end of a row. */
    public static View iconButton(Context c, String icon, String desc, int color, View.OnClickListener l) {
        Ui.Icon ic = new Ui.Icon(c, icon, 20, color, false);
        ic.setContentDescription(desc);
        int p = Ui.dp(c, 9);
        ic.setPadding(p, p, p, p);
        ic.setLayoutParams(Ui.lp(Ui.dp(c, 38), Ui.dp(c, 38)));
        ic.setOnClickListener(l);
        Ui.pressable(ic, 0.9f);
        return ic;
    }

    /** A row: title (bold) + sub (n lines) + trailing views. */
    public static LinearLayout row(Context c, CharSequence title, float titleSp, CharSequence sub, int subLines, View... trailing) {
        LinearLayout r = Ui.hbox(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPaddingRelative(Ui.dp(c, 16), Ui.dp(c, 10), Ui.dp(c, 10), Ui.dp(c, 10));
        r.setMinimumHeight(Ui.dp(c, 56));
        LinearLayout tx = Ui.vbox(c);
        TextView t = Ui.text(c, title, titleSp, 600, Ui.TEXT);
        Ui.ellipsize(t, 1);
        tx.addView(t);
        if (sub != null && sub.length() > 0) {
            TextView s = Ui.text(c, sub, 13, 400, Ui.MUTED);
            s.setPadding(0, Ui.dp(c, 2), 0, 0);
            if (subLines > 0) Ui.ellipsize(s, subLines);
            tx.addView(s);
        }
        r.addView(tx, Ui.lp(0, Ui.WRAP, 1));
        for (View v : trailing) if (v != null) r.addView(v);
        return r;
    }

    /** Radio row with a numbered circle that turns into a check when selected (decoration lists). */
    public static LinearLayout radioRow(Context c, int number, CharSequence text, boolean selected, View.OnClickListener l) {
        LinearLayout r = Ui.hbox(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPaddingRelative(Ui.dp(c, 16), Ui.dp(c, 12), Ui.dp(c, 16), Ui.dp(c, 12));
        TextView n = Ui.text(c, selected ? "✓" : String.valueOf(number), 13, 600, selected ? Color.WHITE : Ui.MUTED);
        n.setGravity(Gravity.CENTER);
        n.setBackground(selected ? Ui.gradient(Ui.dp(c, 17)) : Ui.round(Ui.ink(0.08f), Ui.dp(c, 17)));
        r.addView(n, Ui.lp(Ui.dp(c, 34), Ui.dp(c, 34)));
        TextView t = Ui.text(c, text, 16, selected ? 600 : 400, Ui.TEXT);
        t.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        LinearLayout.LayoutParams tl = Ui.lp(0, Ui.WRAP, 1);
        tl.setMarginStart(Ui.dp(c, 14));
        r.addView(t, tl);
        r.setContentDescription(text);
        r.setOnClickListener(l);
        Ui.pressable(r, 0.99f);
        return r;
    }

    /** A dropdown row whose options can change while the page is open (e.g. models of the chosen provider).
     *  Call refresh() (returned in the view's tag) from Page.onChange to update value and subtitle. */
    public static View dynChoice(Activity a, String title, java.util.function.Supplier<String[]> labels, java.util.function.IntSupplier get,
                                 java.util.function.IntConsumer set, java.util.function.Supplier<String> sub, Runnable after) {
        LinearLayout r = Ui.hbox(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPaddingRelative(Ui.dp(a, 18), Ui.dp(a, 12), Ui.dp(a, 18), Ui.dp(a, 12));
        r.setMinimumHeight(Ui.dp(a, 58));
        LinearLayout tx = Ui.vbox(a);
        tx.addView(Ui.text(a, title, 15, 500, Ui.TEXT));
        TextView st = Ui.text(a, "", 12, 400, Ui.MUTED);
        st.setPadding(0, Ui.dp(a, 2), 0, 0);
        tx.addView(st);
        r.addView(tx, Ui.lp(0, Ui.WRAP, 1));
        TextView val = Ui.text(a, "", 13, 500, Ui.ACCENT);
        val.setMaxWidth(Ui.dp(a, 170));
        Ui.ellipsize(val, 1);
        LinearLayout.LayoutParams vl = Ui.lp(Ui.WRAP, Ui.WRAP);
        vl.setMarginStart(Ui.dp(a, 10));
        r.addView(val, vl);
        Ui.Icon arrow = new Ui.Icon(a, "chevron", 14, Ui.MUTED, false);
        arrow.setRotation(90);
        r.addView(arrow, Ui.lp(Ui.dp(a, 18), Ui.dp(a, 18)));
        Runnable refresh = () -> {
            String[] l = labels.get();
            int i = get.getAsInt();
            val.setText(i >= 0 && i < l.length ? l[i] : "");
            String s = sub == null ? null : sub.get();
            st.setText(s == null ? "" : s);
            st.setVisibility(s == null || s.isEmpty() ? View.GONE : View.VISIBLE);
        };
        r.setOnClickListener(v -> Sheets.pick(a, title, labels.get(), get.getAsInt(), i -> { set.accept(i); refresh.run(); if (after != null) after.run(); }));
        r.setContentDescription(title);
        Ui.pressable(r, 1f);
        r.setTag(refresh);
        refresh.run();
        return r;
    }

    public static View divider(Context c) { return Ui.divider(c); }

    public static void toast(Context c, String s) { Sheets.toast(c, s); }

    public static Activity act(Page p) { return p.act; }
}
