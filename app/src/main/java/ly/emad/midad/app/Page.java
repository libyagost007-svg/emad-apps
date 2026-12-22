package ly.emad.midad.app;

import android.app.Activity;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import ly.emad.midad.core.Prefs;

/** A settings page being built. Owner: app. Other areas build their pages only through these calls. Rows go inside cards
 *  that follow the app style; section() starts a new titled card group. All pref rows read/write core.Prefs.
 *  Extra calls (app area, usable by everyone): chips, chipsInt, chipsBool, chipsCustom, choiceCustom, toggleCustom,
 *  sliderCustom, info, when, enabledWhen, sub, value, testField, space, footer, searchField, changed. */
public class Page {
    public final Activity act;
    public final String id;

    /** The built page content (groups of header + cards + notes). */
    final LinearLayout content;
    private LinearLayout group, card;
    private View last;
    private String section = "";
    private final List<Object[]> visibleConds = new ArrayList<>(), enabledConds = new ArrayList<>();
    private final List<Runnable> refreshers = new ArrayList<>(), changeListeners = new ArrayList<>();
    final Set<String> owned = new LinkedHashSet<>();
    /** Search index rows: {title, subtitle, section}. */
    final List<String[]> index = new ArrayList<>();
    private TextView lastSub;
    private boolean refreshing;
    /** Set by the page host: rebuilds the whole page (for lists whose rows depend on other settings). */
    Runnable rebuilder;

    /** Rebuilds the whole page (keeps the scroll position); falls back to a refresh. */
    public void rebuild() {
        if (rebuilder != null) content.post(rebuilder); else changed();
    }

    public Page(Activity act, String id) {
        this.act = act;
        this.id = id;
        content = Ui.vbox(act);
        content.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        newGroup();
    }

    // ---------------- structure ----------------
    private void newGroup() {
        group = Ui.vbox(act);
        content.addView(group, Ui.lp(Ui.MATCH, Ui.WRAP));
        card = null;
    }

    public Page section(String title) {
        newGroup();
        section = title == null ? "" : title;
        if (title != null && !title.isEmpty()) group.addView(Ui.sectionHeader(act, title));
        last = group;
        return this;
    }

    private LinearLayout card() {
        if (card == null) {
            card = Ui.vbox(act);
            Ui.card(card, null);
            LinearLayout.LayoutParams l = Ui.lp(Ui.MATCH, Ui.WRAP);
            l.setMargins(Ui.dp(act, 16), Ui.dp(act, 6), Ui.dp(act, 16), Ui.dp(act, 6));
            group.addView(card, l);
        }
        return card;
    }

    /** Adds a row to the current card inside a slot (divider + row), so rows can hide with their divider. */
    private View addRow(View row) {
        LinearLayout c = card();
        LinearLayout slot = Ui.vbox(act);
        slot.addView(Ui.divider(act));
        slot.addView(row, Ui.lp(Ui.MATCH, Ui.WRAP));
        c.addView(slot, Ui.lp(Ui.MATCH, Ui.WRAP));
        fixDividers(c);
        last = slot;
        return row;
    }

    private void closeCard() { card = null; }

    private void record(String title, String sub) {
        if (title != null && !title.isEmpty()) index.add(new String[]{title, sub == null ? "" : sub, section});
    }

    // ---------------- row builders ----------------
    private LinearLayout rowBase(int padH, int padV) {
        LinearLayout r = Ui.hbox(act);
        r.setPaddingRelative(Ui.dp(act, padH), Ui.dp(act, padV), Ui.dp(act, padH), Ui.dp(act, padV));
        return r;
    }

    private LinearLayout texts(String title, String sub) {
        LinearLayout t = Ui.vbox(act);
        TextView tt = Ui.text(act, title, 15, 500, Ui.TEXT);
        t.addView(tt);
        TextView st = Ui.text(act, sub == null ? "" : sub, 12, 400, Ui.MUTED);
        st.setLineSpacing(Ui.dpf(act, 2), 1f);
        st.setPadding(0, Ui.dp(act, 2), 0, 0);
        st.setVisibility(sub == null || sub.isEmpty() ? View.GONE : View.VISIBLE);
        t.addView(st);
        lastSub = st;
        return t;
    }

    public Page toggle(String key, String title, String sub, boolean def) {
        owned.add(key);
        return toggleCustom(title, sub, () -> Prefs.b(act, key, def), v -> Prefs.put(act, key, v));
    }

    public Page toggleCustom(String title, String sub, BooleanSupplier get, Consumer<Boolean> set) {
        record(title, sub);
        LinearLayout r = rowBase(18, 12);
        r.setMinimumHeight(Ui.dp(act, 58));
        r.addView(texts(title, sub), Ui.lp(0, Ui.WRAP, 1));
        Widgets.MSwitch sw = new Widgets.MSwitch(act, get.getAsBoolean());
        sw.setContentDescription(title);
        LinearLayout.LayoutParams sl = Ui.lp(Ui.WRAP, Ui.WRAP);
        sl.setMarginStart(Ui.dp(act, 12));
        r.addView(sw, sl);
        sw.setListener(v -> { set.accept(v); changed(); });
        r.setOnClickListener(v -> sw.toggle());
        Ui.pressable(r, 1f);
        r.setContentDescription(title);
        refreshers.add(() -> { boolean v = get.getAsBoolean(); if (v != sw.isChecked()) sw.set(v, true); });
        addRow(r);
        return this;
    }

    public Page slider(String key, String title, String sub, int min, int max, int def, String unit) {
        owned.add(key);
        return sliderCustom(title, sub, min, max, () -> Prefs.i(act, key, def), v -> Prefs.put(act, key, v), unit);
    }

    public Page sliderCustom(String title, String sub, int min, int max, IntSupplier get, IntConsumer set, String unit) {
        record(title, sub);
        LinearLayout box = Ui.vbox(act);
        box.setPaddingRelative(Ui.dp(act, 18), Ui.dp(act, 12), Ui.dp(act, 18), Ui.dp(act, 8));
        LinearLayout top = Ui.hbox(act);
        top.addView(texts(title, sub), Ui.lp(0, Ui.WRAP, 1));
        String u = unit == null ? "" : unit;
        TextView pill = Ui.pill(act, fmt(get.getAsInt(), u));
        top.addView(pill);
        box.addView(top, Ui.lp(Ui.MATCH, Ui.WRAP));
        Widgets.MSlider s = new Widgets.MSlider(act, min, max, get.getAsInt());
        s.setContentDescription(title);
        LinearLayout.LayoutParams sl = Ui.lp(Ui.MATCH, Ui.WRAP);
        sl.topMargin = Ui.dp(act, 4);
        sl.setMarginStart(-Ui.dp(act, 8));
        sl.setMarginEnd(-Ui.dp(act, 8));
        box.addView(s, sl);
        s.onChange = v -> pill.setText(fmt(v, u));
        s.onRelease = v -> { set.accept(v); changed(); };
        refreshers.add(() -> { int v = get.getAsInt(); if (v != s.getValue()) { s.setValue(v); pill.setText(fmt(v, u)); } });
        addRow(box);
        return this;
    }

    static String fmt(int v, String unit) {
        if (unit.isEmpty()) return String.valueOf(v);
        if (unit.equals("%")) return v + "%";
        return v + (unit.startsWith(" ") ? unit : " " + unit);
    }

    /** String pref chosen from a list (opens a sheet with radio rows). */
    public Page choice(String key, String title, String sub, String[] values, String[] labels, String def) {
        owned.add(key);
        return choiceCustom(title, sub, labels, () -> indexOf(values, Prefs.s(act, key, def)), i -> Prefs.put(act, key, values[i]));
    }

    /** Int pref chosen from a list. */
    public Page choiceInt(String key, String title, String sub, int[] values, String[] labels, int def) {
        owned.add(key);
        return choiceCustom(title, sub, labels, () -> indexOf(values, Prefs.i(act, key, def)), i -> Prefs.put(act, key, values[i]));
    }

    public Page choiceCustom(String title, String sub, String[] labels, IntSupplier get, IntConsumer set) {
        record(title, sub);
        LinearLayout r = rowBase(18, 12);
        r.setMinimumHeight(Ui.dp(act, 58));
        r.addView(texts(title, sub), Ui.lp(0, Ui.WRAP, 1));
        int cur = get.getAsInt();
        TextView val = Ui.text(act, cur >= 0 && cur < labels.length ? labels[cur] : "", 13, 500, Ui.ACCENT);
        val.setMaxWidth(Ui.dp(act, 160));
        Ui.ellipsize(val, 1);
        LinearLayout.LayoutParams vl = Ui.lp(Ui.WRAP, Ui.WRAP);
        vl.setMarginStart(Ui.dp(act, 10));
        r.addView(val, vl);
        Ui.Icon arrow = new Ui.Icon(act, "chevron", 14, Ui.MUTED, false);
        arrow.setRotation(90);
        LinearLayout.LayoutParams al = Ui.lp(Ui.dp(act, 18), Ui.dp(act, 18));
        al.setMarginStart(Ui.dp(act, 4));
        r.addView(arrow, al);
        Ui.pressable(r, 1f);
        r.setContentDescription(title);
        r.setOnClickListener(v -> Sheets.pick(act, title, labels, get.getAsInt(), i -> {
            set.accept(i);
            val.setText(labels[i]);
            changed();
        }));
        refreshers.add(() -> { int i = get.getAsInt(); val.setText(i >= 0 && i < labels.length ? labels[i] : ""); });
        addRow(r);
        return this;
    }

    /** Segmented chips bound to a string pref. */
    public Page chips(String key, String title, String sub, String[] values, String[] labels, String def) {
        owned.add(key);
        return chipsCustom(title, sub, labels, () -> indexOf(values, Prefs.s(act, key, def)), i -> Prefs.put(act, key, values[i]));
    }

    public Page chipsInt(String key, String title, String sub, int[] values, String[] labels, int def) {
        owned.add(key);
        return chipsCustom(title, sub, labels, () -> indexOf(values, Prefs.i(act, key, def)), i -> Prefs.put(act, key, values[i]));
    }

    /** Two chips bound to a boolean pref: first label = false, second = true. */
    public Page chipsBool(String key, String title, String sub, String falseLabel, String trueLabel, boolean def) {
        owned.add(key);
        return chipsCustom(title, sub, new String[]{falseLabel, trueLabel}, () -> Prefs.b(act, key, def) ? 1 : 0, i -> Prefs.put(act, key, i == 1));
    }

    public Page chipsCustom(String title, String sub, String[] labels, IntSupplier get, IntConsumer set) {
        record(title, sub);
        LinearLayout box = Ui.vbox(act);
        box.setPaddingRelative(Ui.dp(act, 18), Ui.dp(act, 12), Ui.dp(act, 18), Ui.dp(act, 14));
        if (title != null && !title.isEmpty()) box.addView(texts(title, sub), Ui.lp(Ui.MATCH, Ui.WRAP));
        Widgets.Segmented s = new Widgets.Segmented(act, labels, get.getAsInt());
        s.setContentDescription(title);
        LinearLayout.LayoutParams sl = Ui.lp(Ui.MATCH, Ui.WRAP);
        sl.topMargin = Ui.dp(act, title == null || title.isEmpty() ? 0 : 12);
        box.addView(s, sl);
        s.setListener(i -> { set.accept(i); changed(); });
        refreshers.add(() -> { int i = get.getAsInt(); if (i != s.selected) s.select(i, true, false); });
        addRow(box);
        return this;
    }

    /** Navigation row with an icon bubble (icon = core.AppIcons name) and chevron. */
    public Page nav(String title, String sub, String icon, Runnable onClick) {
        record(title, sub);
        addRow(navRow(title, sub, icon, onClick));
        return this;
    }

    View navRow(String title, String sub, String icon, Runnable onClick) {
        LinearLayout r = rowBase(16, 12);
        r.setMinimumHeight(Ui.dp(act, 66));
        if (icon != null) {
            Ui.Bubble b = new Ui.Bubble(act, icon);
            LinearLayout.LayoutParams bl = Ui.lp(Ui.dp(act, 40), Ui.dp(act, 40));
            bl.setMarginEnd(Ui.dp(act, 14));
            r.addView(b, bl);
        }
        r.addView(texts(title, sub), Ui.lp(0, Ui.WRAP, 1));
        TextView val = Ui.text(act, "", 13, 500, Ui.ACCENT);
        val.setMaxWidth(Ui.dp(act, 150));
        Ui.ellipsize(val, 1);
        val.setVisibility(View.GONE);
        val.setTag("value");
        r.addView(val);
        Ui.Icon ch = new Ui.Icon(act, "chevron", 18, Ui.MUTED, true);
        LinearLayout.LayoutParams cl = Ui.lp(Ui.dp(act, 22), Ui.dp(act, 22));
        cl.setMarginStart(Ui.dp(act, 6));
        r.addView(ch, cl);
        Ui.pressable(r, 0.98f);
        r.setContentDescription(title);
        r.setOnClickListener(v -> { if (onClick != null) onClick.run(); });
        return r;
    }

    /** Navigation row that opens another registered page. */
    public Page link(String title, String sub, String icon, String pageId) {
        return nav(title, sub, icon, () -> Pages.open(act, pageId));
    }

    public Page button(String title, Runnable onClick) {
        record(title, null);
        closeCard();
        TextView b = Ui.primary(act, title, v -> onClick.run());
        LinearLayout.LayoutParams l = Ui.lp(Ui.MATCH, Ui.WRAP);
        l.setMargins(Ui.dp(act, 16), Ui.dp(act, 8), Ui.dp(act, 16), Ui.dp(act, 8));
        group.addView(b, l);
        last = b;
        return this;
    }

    public Page danger(String title, Runnable onClick) {
        record(title, null);
        LinearLayout r = rowBase(18, 14);
        r.setMinimumHeight(Ui.dp(act, 56));
        TextView t = Ui.text(act, title, 15, 600, Ui.DANGER);
        r.addView(t, Ui.lp(0, Ui.WRAP, 1));
        Ui.Icon ic = new Ui.Icon(act, "trash", 20, Ui.DANGER, false);
        r.addView(ic, Ui.lp(Ui.dp(act, 24), Ui.dp(act, 24)));
        Ui.pressable(r, 0.98f);
        r.setContentDescription(title);
        r.setOnClickListener(v -> onClick.run());
        addRow(r);
        return this;
    }

    public Page note(String text) {
        closeCard();
        TextView t = Ui.note(act, text);
        group.addView(t, Ui.lp(Ui.MATCH, Ui.WRAP));
        last = t;
        lastSub = t;
        return this;
    }

    /** Note text inside the current card (between rows), like the original's in-card notes. */
    public Page cardNote(String text) {
        TextView t = Ui.text(act, text == null ? "" : text, 12, 400, Ui.MUTED);
        t.setLineSpacing(Ui.dpf(act, 3), 1f);
        t.setPadding(Ui.dp(act, 18), Ui.dp(act, 10), Ui.dp(act, 18), Ui.dp(act, 10));
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        addRow(t);
        lastSub = t;
        return this;
    }

    /** Centred text button inside the current card (color 0 = accent), like the original's in-card actions. */
    public Page textAction(String title, int color, Runnable onClick) {
        record(title, null);
        TextView b = Ui.textButton(act, title, color == 0 ? Ui.ACCENT : color, v -> onClick.run());
        b.setGravity(Gravity.CENTER);
        b.setContentDescription(title);
        b.setMinHeight(Ui.dp(act, 52));
        addRow(b);
        return this;
    }

    /** Custom view placed inside the current card. */
    public Page view(View v) {
        if (v.getParent() != null) ((ViewGroup) v.getParent()).removeView(v);
        addRow(v);
        return this;
    }

    /** Custom view placed full width outside cards. */
    public Page fullView(View v) {
        if (v.getParent() != null) ((ViewGroup) v.getParent()).removeView(v);
        closeCard();
        group.addView(v, Ui.lp(Ui.MATCH, Ui.WRAP));
        last = v;
        return this;
    }

    public Page space(int dp) {
        closeCard();
        View v = new View(act);
        group.addView(v, Ui.lp(Ui.MATCH, Ui.dp(act, dp)));
        return this;
    }

    /** A test field (contentDescription «خانة التجربة») to try the keyboard on this page. */
    public Page testField(String hint) {
        closeCard();
        EditText e = Sheets.field(act, hint, null, false);
        e.setContentDescription("خانة التجربة");
        e.setBackground(null);
        e.setPadding(Ui.dp(act, 18), Ui.dp(act, 14), Ui.dp(act, 18), Ui.dp(act, 14));
        e.setSingleLine(false);
        e.setMaxLines(4);
        addRow(e);
        closeCard();
        return this;
    }

    /** Called when a pref on this page changes (live previews). */
    public Page onChange(Runnable r) { changeListeners.add(r); return this; }

    /** Settings keys owned by this page, for the page menu (copy/paste/reset page). */
    public Page owns(String... keys) { for (String k : keys) owned.add(k); return this; }

    /** Shows the last row (or the whole last section, when called right after section()) only while cond is true. */
    public Page when(BooleanSupplier cond) {
        if (last != null) visibleConds.add(new Object[]{last, cond});
        applyConds(false);
        return this;
    }

    /** Enables the last row only while cond is true (40 % alpha when disabled). */
    public Page enabledWhen(BooleanSupplier cond) {
        if (last != null) enabledConds.add(new Object[]{last, cond});
        applyConds(false);
        return this;
    }

    /** Dynamic subtitle (or note text) for the last row. */
    public Page sub(Supplier<String> s) {
        final TextView t = lastSub;
        if (t == null) return this;
        Runnable r = () -> { String v = s.get(); t.setText(v == null ? "" : v); t.setVisibility(v == null || v.isEmpty() ? View.GONE : View.VISIBLE); };
        r.run();
        refreshers.add(r);
        return this;
    }

    /** Dynamic value text at the trailing side of the last nav row. */
    public Page value(Supplier<String> s) {
        if (last == null) return this;
        final TextView t = last.findViewWithTag("value");
        if (t == null) return this;
        Runnable r = () -> { String v = s.get(); t.setText(v == null ? "" : v); t.setVisibility(v == null || v.isEmpty() ? View.GONE : View.VISIBLE); };
        r.run();
        refreshers.add(r);
        return this;
    }

    /** Notifies the page that something changed (runs onChange listeners and refreshes conditions and values). */
    public void changed() {
        for (Runnable r : new ArrayList<>(changeListeners)) {
            try { r.run(); } catch (Throwable ignored) { }
        }
        refresh();
    }

    void refresh() {
        if (refreshing) return;
        refreshing = true;
        try {
            for (Runnable r : new ArrayList<>(refreshers)) {
                try { r.run(); } catch (Throwable ignored) { }
            }
            applyConds(true);
        } finally {
            refreshing = false;
        }
    }

    private void applyConds(boolean animate) {
        for (Object[] o : visibleConds) {
            View v = (View) o[0];
            boolean show;
            try { show = ((BooleanSupplier) o[1]).getAsBoolean(); } catch (Throwable e) { show = true; }
            int want = show ? View.VISIBLE : View.GONE;
            if (v.getVisibility() != want) {
                v.setVisibility(want);
                if (show && animate) { v.setAlpha(0f); v.animate().alpha(1f).setDuration(220).start(); }
            }
        }
        for (Object[] o : enabledConds) {
            View v = (View) o[0];
            boolean en;
            try { en = ((BooleanSupplier) o[1]).getAsBoolean(); } catch (Throwable e) { en = true; }
            setEnabledDeep(v, en);
            v.setAlpha(en ? 1f : 0.4f);
        }
        for (int i = 0; i < content.getChildCount(); i++) {
            View g = content.getChildAt(i);
            if (!(g instanceof LinearLayout)) continue;
            LinearLayout grp = (LinearLayout) g;
            for (int j = 0; j < grp.getChildCount(); j++) {
                View c = grp.getChildAt(j);
                if (c instanceof LinearLayout && c.getBackground() instanceof Ui.CardDrawable) fixDividers((LinearLayout) c);
            }
        }
    }

    private static void setEnabledDeep(View v, boolean en) {
        v.setEnabled(en);
        if (v instanceof Widgets.MSwitch || v instanceof Widgets.MSlider || v instanceof Widgets.Segmented) v.setAlpha(1f);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) setEnabledDeep(g.getChildAt(i), en);
        }
    }

    /** Divider only before visible rows that follow another visible row; a card with no visible row is hidden. */
    private static void fixDividers(LinearLayout card) {
        boolean seen = false;
        for (int k = 0; k < card.getChildCount(); k++) {
            View slot = card.getChildAt(k);
            if (!(slot instanceof LinearLayout) || ((LinearLayout) slot).getChildCount() < 2) {
                if (slot.getVisibility() == View.VISIBLE) seen = true;
                continue;
            }
            View div = ((LinearLayout) slot).getChildAt(0);
            boolean vis = slot.getVisibility() == View.VISIBLE;
            div.setVisibility(vis && seen ? View.VISIBLE : View.GONE);
            if (vis) seen = true;
        }
        card.setVisibility(seen ? View.VISIBLE : View.GONE);
    }

    // ---------------- helpers ----------------
    static int indexOf(String[] a, String v) {
        for (int i = 0; i < a.length; i++) if (a[i].equals(v)) return i;
        return 0;
    }

    static int indexOf(int[] a, int v) {
        for (int i = 0; i < a.length; i++) if (a[i] == v) return i;
        return 0;
    }

    /** Search field in app style that reports each change. */
    public EditText searchField(String hint, Consumer<String> onText) {
        EditText e = Sheets.field(act, hint, null, false);
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { if (onText != null) onText.accept(s.toString()); }
        });
        return e;
    }

    /** Title-only row (no control), used for info lines inside cards. */
    public Page info(String title, String sub) {
        record(title, sub);
        LinearLayout r = rowBase(18, 12);
        r.setMinimumHeight(Ui.dp(act, 54));
        r.addView(texts(title, sub), Ui.lp(0, Ui.WRAP, 1));
        addRow(r);
        return this;
    }

    /** Small centred footer text. */
    public Page footer(String text) {
        closeCard();
        TextView t = Ui.text(act, text, 12, 400, Ui.MUTED);
        t.setGravity(Gravity.CENTER);
        t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        t.setPadding(Ui.dp(act, 20), Ui.dp(act, 18), Ui.dp(act, 20), Ui.dp(act, 8));
        group.addView(t, Ui.lp(Ui.MATCH, Ui.WRAP));
        last = t;
        return this;
    }
}
