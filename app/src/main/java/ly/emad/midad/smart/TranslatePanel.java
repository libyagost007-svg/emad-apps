package ly.emad.midad.smart;

import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.core.Host;
import ly.emad.midad.core.Prefs;
import ly.emad.midad.theme.KTheme;

/** Translation panel: [from ▾] ⇄ [to ▾], a box the keys type into, the live translation, and field actions. */
public class TranslatePanel extends FrameLayout implements TypeSink.Target {
    final Host h;
    final KTheme t;
    final Context c;
    final StringBuilder input = new StringBuilder();
    String result = "", detected;
    /** What we last put into the app field while typing live (replaced on the next change). */
    String committedLive;
    TextView fromChip, toChip, box, out, status;
    /** «اقتراحات أثناء الترجمة»: word suggestions for the word being typed in the box, under it. */
    LinearLayout sugRow;
    View main;
    int seq;
    List<String> ready;

    final Runnable debounce = this::run;

    public TranslatePanel(Host h) {
        super(h.ctx());
        this.h = h;
        this.c = h.ctx();
        this.t = h.theme();
        setLayoutDirection(LAYOUT_DIRECTION_RTL);
        showMain();
        MlBridge ml = Ml.get();
        if (ml != null) ml.translateModels(c, new MlBridge.Cb<List<String>>() {
            @Override public void ok(List<String> v) { ready = v; }
            @Override public void err(String msg) { }
        });
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); TypeSink.set(this); }
    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); TypeSink.clear(this); Net.cancel(debounce); }

    String from() { return Prefs.s(c, "tr_from", "auto"); }
    String to() { return Prefs.s(c, "tr_to", "en"); }

    void showMain() {
        removeAllViews();
        int p = PanelUi.dp(c, 10);
        LinearLayout col = PanelUi.col(c);
        col.setPadding(p, PanelUi.dp(c, 6), p, PanelUi.dp(c, 6));

        LinearLayout langs = PanelUi.row(c);
        fromChip = PanelUi.chip(c, t, fromLabel(), false, v -> showLangs(true));
        toChip = PanelUi.chip(c, t, Langs.name(to()) + "  ▾", false, v -> showLangs(false));
        View swap = PanelUi.iconButton(c, t, "sync", false, v -> swap());
        langs.addView(fromChip, PanelUi.lpw(1));
        langs.addView(swap, PanelUi.margins(PanelUi.lp(PanelUi.dp(c, 40), PanelUi.dp(c, 40)), c, 8, 0, 8, 0));
        langs.addView(toChip, PanelUi.lpw(1));
        col.addView(langs);

        box = PanelUi.text(c, t, "", 15.5f, t.text, false);
        box.setHint("اكتب هنا للترجمة إلى الحقل…");
        box.setHintTextColor(t.hint);
        box.setPadding(PanelUi.dp(c, 14), PanelUi.dp(c, 10), PanelUi.dp(c, 14), PanelUi.dp(c, 10));
        box.setMinHeight(PanelUi.dp(c, 48));
        box.setMaxLines(3);
        box.setBackground(PanelUi.round(c, t.key, PanelUi.a(t.accent, 0.55f), 14));
        box.setOnClickListener(v -> { String clip = SmartBus.clip(c); if (input.length() == 0 && !clip.isEmpty()) { input.append(clip); changed(); } });
        col.addView(box, PanelUi.margins(PanelUi.lp(-1, -2), c, 0, 8, 0, 0));
        sugRow = PanelUi.row(c);
        sugRow.setVisibility(GONE);
        col.addView(sugRow, PanelUi.margins(PanelUi.lp(-1, PanelUi.dp(c, 34)), c, 0, 6, 0, 0));

        LinearLayout res = PanelUi.col(c);
        res.setBackground(PanelUi.card(c, t));
        res.setPadding(PanelUi.dp(c, 14), PanelUi.dp(c, 8), PanelUi.dp(c, 14), PanelUi.dp(c, 8));
        out = PanelUi.text(c, t, result, 15.5f, t.accent, false);
        out.setTextIsSelectable(false);
        res.addView(out);
        status = PanelUi.text(c, t, "", 11.5f, t.hint, false);
        res.addView(status);
        col.addView(PanelUi.vscroll(c, res), PanelUi.margins(new LinearLayout.LayoutParams(-1, 0, 1), c, 0, 8, 0, 0));

        LinearLayout acts = PanelUi.row(c);
        acts.addView(PanelUi.button(c, t, "ترجمة نص الحقل", false, v -> translateField()), PanelUi.lpw(1.4f));
        acts.addView(PanelUi.button(c, t, "إدراج", true, v -> insert()), PanelUi.margins(PanelUi.lpw(1), c, 6, 0, 6, 0));
        acts.addView(PanelUi.iconButton(c, t, "copy", false, v -> { if (!result.isEmpty()) { SmartBus.copy(c, "ترجمة", result, false); h.toast("نُسخت الترجمة"); } }),
                PanelUi.margins(PanelUi.lp(PanelUi.dp(c, 40), PanelUi.dp(c, 40)), c, 0, 0, 6, 0));
        acts.addView(PanelUi.iconButton(c, t, "keyboard", false, v -> h.closePanel()), PanelUi.lp(PanelUi.dp(c, 40), PanelUi.dp(c, 40)));
        col.addView(acts, PanelUi.margins(PanelUi.lp(-1, -2), c, 0, 8, 0, 0));
        main = col;
        addView(col, new LayoutParams(-1, -1));
        refreshBox();
        if (h.incognito()) status.setText("وضع التخفي: الترجمة على جهازك فقط");
    }

    String fromLabel() {
        String f = from();
        if ("auto".equals(f)) return "تلقائي" + (detected != null ? " · " + Langs.name(detected) : "") + "  ▾";
        return Langs.name(f) + "  ▾";
    }

    void swap() {
        String f = from(), to = to();
        String nf = "auto".equals(f) ? (detected != null ? detected : "ar") : f;
        Prefs.put(c, "tr_from", to);
        Prefs.put(c, "tr_to", nf);
        if (!result.isEmpty() && input.length() > 0) { String r = result; input.setLength(0); input.append(r); result = ""; }
        fromChip.setText(fromLabel());
        toChip.setText(Langs.name(to()) + "  ▾");
        refreshBox();
        schedule(0);
    }

    void refreshBox() {
        box.setText(input.length() == 0 ? "" : input + "▏");
        out.setText(result);
        suggest();
    }

    /** Up to three completions of the last word in the box (the keyboard's dictionary of that script); tap one to take it. */
    void suggest() {
        if (sugRow == null) return;
        sugRow.removeAllViews();
        String in = input.toString();
        int st = in.length();
        while (st > 0 && Character.isLetter(in.charAt(st - 1))) st--;
        String word = in.substring(st);
        if (!Prefs.b(c, "translate_suggest", true) || word.isEmpty() || h.incognito()) { sugRow.setVisibility(GONE); return; }
        List<String> l;
        try {
            ly.emad.midad.Dict d = ly.emad.midad.Store.dict(c, PanelUi.hasArabic(word));
            String prev = null;
            String head = in.substring(0, st).trim();
            int sp = head.lastIndexOf(' ');
            if (!head.isEmpty()) prev = sp >= 0 ? head.substring(sp + 1) : head;
            l = d == null ? null : d.suggest(word, prev, 3);
        } catch (Throwable e) { l = null; }
        if (l == null || l.isEmpty()) { sugRow.setVisibility(GONE); return; }
        final int start = st;
        for (String w : l) {
            TextView chip = PanelUi.chip(c, t, w, w.equals(word), v -> {
                input.setLength(start);
                input.append(w).append(' ');
                changed();
            });
            sugRow.addView(chip, PanelUi.margins(PanelUi.lpw(1), c, 3, 0, 3, 0));
        }
        sugRow.setVisibility(VISIBLE);
    }

    void changed() {
        refreshBox();
        schedule(450);
    }

    void schedule(long ms) {
        Net.cancel(debounce);
        if (input.toString().trim().isEmpty()) { result = ""; out.setText(""); status.setText(""); removeLive(); return; }
        Net.uiLater(debounce, ms);
    }

    void run() {
        final int my = ++seq;
        final String text = input.toString();
        status.setText("جارٍ الترجمة…");
        Translator.translate(c, text, from(), to(), true, h.incognito(), new Translator.Done() {
            @Override public void ok(String r, String engine, String det, String note) {
                if (my != seq) return;
                result = r;
                if (det != null) { detected = Langs.norm(det); fromChip.setText(fromLabel()); }
                out.setText(r);
                status.setText(note == null ? "" : note);
                live(r);
            }
            @Override public void err(String msg) { if (my == seq) status.setText(msg); }
        });
    }

    /** Puts the live translation into the field, replacing what we put there last time. */
    void live(String r) {
        if (h.ic() == null) return;
        h.ic().beginBatchEdit();
        if (committedLive != null) {
            String before = h.textBefore(committedLive.length());
            if (committedLive.equals(before)) h.ic().deleteSurroundingText(committedLive.length(), 0);
        }
        h.ic().commitText(r, 1);
        h.ic().endBatchEdit();
        committedLive = r;
    }

    void removeLive() {
        if (committedLive == null || h.ic() == null) return;
        String before = h.textBefore(committedLive.length());
        if (committedLive.equals(before)) h.ic().deleteSurroundingText(committedLive.length(), 0);
        committedLive = null;
    }

    void translateField() {
        final String text = SmartBus.selectionOrField(h);
        if (text.trim().isEmpty()) { h.toast("لا يوجد نص في الحقل"); return; }
        status.setText("جارٍ الترجمة…");
        final int my = ++seq;
        Translator.translate(c, text, from(), to(), true, h.incognito(), new Translator.Done() {
            @Override public void ok(String r, String engine, String det, String note) {
                if (my != seq) return;
                if (det != null) { detected = Langs.norm(det); fromChip.setText(fromLabel()); }
                result = r;
                out.setText(r);
                status.setText(note == null ? "" : note);
                committedLive = null;
                SmartBus.replaceSelectionOrField(h, r);
            }
            @Override public void err(String msg) { if (my == seq) status.setText(msg); }
        });
    }

    void insert() {
        if (result.isEmpty()) { h.toast("اكتب نصاً أولاً"); return; }
        if (committedLive == null && h.ic() != null) h.ic().commitText(result, 1);
        committedLive = null;
        input.setLength(0);
        result = "";
        refreshBox();
        status.setText("");
    }

    // ---------------------------------------------------------------- TypeSink
    @Override public void type(CharSequence s) { input.append(s); changed(); }
    @Override public void delete() {
        if (input.length() == 0) return;
        input.deleteCharAt(input.length() - 1);
        changed();
    }
    @Override public boolean enter() {
        if (input.length() == 0) return false;
        Net.cancel(debounce);
        if (committedLive == null && !result.isEmpty() && h.ic() != null) h.ic().commitText(result, 1);
        committedLive = null;
        input.setLength(0);
        result = "";
        refreshBox();
        status.setText("");
        return true;
    }

    // ---------------------------------------------------------------- language picker (TRANSLATE_LANGS)
    void showLangs(boolean source) {
        removeAllViews();
        LinearLayout col = PanelUi.col(c);
        col.setPadding(PanelUi.dp(c, 10), PanelUi.dp(c, 6), PanelUi.dp(c, 10), PanelUi.dp(c, 6));
        LinearLayout head = PanelUi.row(c);
        head.addView(PanelUi.iconButton(c, t, "back", false, v -> showMain()), PanelUi.lp(PanelUi.dp(c, 36), PanelUi.dp(c, 36)));
        TextView ht = PanelUi.text(c, t, source ? "ترجم من" : "ترجم إلى", 15, t.text, true);
        ht.setPadding(PanelUi.dp(c, 10), 0, 0, 0);
        head.addView(ht);
        col.addView(head);
        GridLayout g = new GridLayout(c);
        g.setColumnCount(3);
        String cur = source ? from() : to();
        List<String> codes = new ArrayList<>();
        if (source) codes.add("auto");
        for (String s : Langs.CODES) codes.add(s);
        int gap = PanelUi.dp(c, 3);
        for (String code : codes) {
            boolean on = code.equals(cur);
            LinearLayout cell = PanelUi.col(c);
            cell.setGravity(Gravity.CENTER);
            cell.setPadding(PanelUi.dp(c, 6), PanelUi.dp(c, 7), PanelUi.dp(c, 6), PanelUi.dp(c, 7));
            cell.setBackground(PanelUi.round(c, on ? t.accent : t.key, 12));
            String name = code.equals("auto") ? "كشف اللغة تلقائياً" : Langs.name(code);
            cell.addView(PanelUi.text(c, t, name, 13.5f, on ? t.accentText : t.text, on));
            if (!code.equals("auto") && ready != null) {
                boolean ok = code.equals("en") || ready.contains(code);
                TextView st = PanelUi.text(c, t, ok ? "✓ جاهزة" : "يحتاج تنزيل", 10.5f, on ? PanelUi.a(t.accentText, 0.8f) : t.hint, false);
                cell.addView(st);
            }
            cell.setOnClickListener(v -> {
                Prefs.put(c, source ? "tr_from" : "tr_to", code);
                showMain();
                schedule(0);
            });
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            lp.width = 0;
            lp.setMargins(gap, gap, gap, gap);
            g.addView(cell, lp);
        }
        col.addView(PanelUi.vscroll(c, g), PanelUi.margins(new LinearLayout.LayoutParams(-1, 0, 1), c, 0, 6, 0, 0));
        addView(col, new LayoutParams(-1, -1));
        setBackgroundColor(Color.TRANSPARENT);
    }
}
