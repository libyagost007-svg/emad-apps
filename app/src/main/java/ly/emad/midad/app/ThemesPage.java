package ly.emad.midad.app;

import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import ly.emad.midad.core.Prefs;
import ly.emad.midad.kb.Defaults;
import ly.emad.midad.kb.KeyboardView;
import ly.emad.midad.kb.Look;
import ly.emad.midad.theme.ThemeEntry;
import ly.emad.midad.theme.Themes;

/** «الثيمات»: all the 2.x themes (his words: «خذ الثيمات اللي في تطبيق كيبورد برو كلهن») in a gallery by category, «مِداد
 *  (الافتراضي)» first. A tap picks the theme in the draft: the dock shows it at once, «حفظ» keeps it. */
final class ThemesPage extends Page {
    static final int COLS = 2;
    private final Map<String, View> cards = new HashMap<>();
    private final Handler h = new Handler(Looper.getMainLooper());
    private LinearLayout col;
    private int cellW;

    ThemesPage(MainActivity a) { super(a); }

    @Override String id() { return "themes"; }

    @Override String title() { return "الثيمات"; }

    @Override View build() {
        col = column();
        int sw = c.getResources().getDisplayMetrics().widthPixels;
        cellW = (sw - Ui.dp(c, 14) * 2 - Ui.dp(c, 12) * (COLS - 1)) / COLS;
        // 3.1.4 his words «ديره ليا نظام ثيم نضغط يتعدل حجم الازرار وكل شي سميه ثيم تمام»: one tap gives the Tamam
        // keyboard's sizes and colours; his own key order, corner symbols, pins and sentences stay as they are
        col.addView(Ui.section(c, "تمام"));
        List<View> tm = new ArrayList<>();
        tm.add(cell(Look.TAMAM, "تمام", plainCard(Look.TAMAM)));
        col.addView(grid(tm));
        backRow = Ui.secondary(c, "رجّع شكلي قبل تمام", v -> {
            String prev = d.s(Prefs.TAMAM_PREV, "");
            d.put(Prefs.THEME, prev == null ? "" : prev);
            mark();
        });
        col.addView(backRow, Ui.lpm(Ui.WRAP, Ui.WRAP, c, 14, 0, 14, 8));
        col.addView(Ui.section(c, "الافتراضي"));
        List<View> first = new ArrayList<>();
        first.add(cell("", "مِداد (الافتراضي)", defaultCard()));
        col.addView(grid(first));
        // categories are added one by one after the page shows, so opening it stays smooth
        List<ThemeEntry> all;
        try { all = Themes.list(c); } catch (Throwable t) { all = new ArrayList<>(); }
        final List<ThemeEntry> entries = all;
        String[] cats = Themes.categories();
        int delay = 0;
        for (String cat : cats) {
            List<ThemeEntry> in = new ArrayList<>();
            for (ThemeEntry e : entries) if (cat.equals(e.category)) in.add(e);
            if (in.isEmpty()) continue;
            delay += 30;
            h.postDelayed(() -> addCategory(cat, in), delay);
        }
        listen(this::mark);
        return scroll(col);
    }

    private void addCategory(String cat, List<ThemeEntry> in) {
        if (col == null) return;
        col.addView(Ui.section(c, cat + " (" + in.size() + ")"));
        List<View> cells = new ArrayList<>();
        for (ThemeEntry e : in) cells.add(cell(e.id, e.name, Themes.preview(c, e.id)));
        col.addView(grid(cells));
        mark();
    }

    private View backRow;

    private View defaultCard() { return plainCard(""); }

    /** A look the keyboard draws itself: the default «مِداد» ("") or «تمام». */
    private View plainCard(String themeId) {
        Prefs.Src plain = new Prefs.Src() {
            @Override public String s(String k, String def) { return Prefs.THEME.equals(k) ? themeId : def; }
            @Override public int i(String k, int def) { return def; }
            @Override public boolean b(String k, boolean def) { return def; }
        };
        FrameLayout f = new FrameLayout(c) {
            @Override public void setSelected(boolean s) { super.setSelected(s); invalidate(); }
        };
        f.setBackground(Ui.round(new Look(c, plain).bg, Ui.dp(c, 14)));
        f.setClipToOutline(true);
        View kv = KeyboardView.preview(c, Defaults.design(), "ar", plain);
        f.addView(kv, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.CENTER));
        int h = Math.round(cellW / 1.3f);
        f.setMinimumHeight(h);
        f.setLayoutParams(new LinearLayout.LayoutParams(Ui.MATCH, h));
        return f;
    }

    private View cell(String id, String name, View card) {
        LinearLayout cell = Ui.vbox(c);
        FrameLayout frame = new FrameLayout(c);
        frame.setPadding(Ui.dp(c, 2), Ui.dp(c, 2), Ui.dp(c, 2), Ui.dp(c, 2));
        frame.addView(card, new FrameLayout.LayoutParams(Ui.MATCH, card.getLayoutParams() != null ? card.getLayoutParams().height : Ui.WRAP));
        cell.addView(frame, Ui.lp(Ui.MATCH, Ui.WRAP));
        TextView t = Ui.text(c, name, 13, 600, Ui.TEXT2);
        t.setGravity(Gravity.CENTER);
        t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        Ui.ellipsize(t, 1);
        cell.addView(t, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 6, 0, 0));
        cell.setContentDescription("ثيم " + name);
        cell.setOnClickListener(v -> {
            String cur = d.s(Prefs.THEME, "");
            // keep the look he had, for «رجّع شكلي قبل تمام»
            if (Look.TAMAM.equals(id) && !Look.TAMAM.equals(cur)) d.put(Prefs.TAMAM_PREV, cur == null ? "" : cur);
            d.put(Prefs.THEME, id);
            mark();
        });
        cell.setTag(card);
        cards.put(id, cell);
        return cell;
    }

    private View grid(List<View> cells) {
        LinearLayout g = Ui.vbox(c);
        for (int i = 0; i < cells.size(); i += COLS) {
            LinearLayout row = Ui.hbox(c);
            row.setGravity(Gravity.TOP);
            for (int j = 0; j < COLS; j++) {
                LinearLayout.LayoutParams p = Ui.lp(cellW, Ui.WRAP);
                if (j > 0) p.setMarginStart(Ui.dp(c, 12));
                if (i + j < cells.size()) row.addView(cells.get(i + j), p);
                else { View sp = new View(c); row.addView(sp, p); }
            }
            LinearLayout.LayoutParams rl = Ui.lp(Ui.MATCH, Ui.WRAP);
            rl.bottomMargin = Ui.dp(c, 12);
            g.addView(row, rl);
        }
        g.setLayoutParams(Ui.lpm(Ui.MATCH, Ui.WRAP, c, 14, 2, 14, 4));
        return g;
    }

    /** Gold outline on the theme in the draft. */
    private void mark() {
        String cur = d.s(Prefs.THEME, "");
        if (!cur.isEmpty() && !Look.TAMAM.equals(cur) && !Themes.exists(c, cur)) cur = "";
        if (backRow != null) backRow.setVisibility(Look.TAMAM.equals(cur) && d.s(Prefs.TAMAM_PREV, null) != null ? View.VISIBLE : View.GONE);
        for (Map.Entry<String, View> e : cards.entrySet()) {
            boolean on = e.getKey().equals(cur);
            View cell = e.getValue();
            cell.setSelected(on);
            Object card = cell.getTag();
            if (card instanceof View) {
                View cv = (View) card;
                cv.setSelected(on);
                // theme cards draw their own gold outline; the default card gets one from its frame
                View frame = (View) cv.getParent();
                if (frame != null && (e.getKey().isEmpty() || Look.TAMAM.equals(e.getKey()))) frame.setBackground(on ? Ui.outline(0, Ui.GOLD, Ui.dp(c, 2), Ui.dp(c, 16)) : null);
            }
        }
    }

    @Override void destroy() {
        h.removeCallbacksAndMessages(null);
        col = null;
        super.destroy();
    }
}
