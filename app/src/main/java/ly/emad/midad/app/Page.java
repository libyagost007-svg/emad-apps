package ly.emad.midad.app;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.List;

/** One settings page. Every page edits only the shared {@link Draft}; the live dock and the top bar follow it. */
abstract class Page {
    final MainActivity a;
    final Context c;
    final Draft d;
    private final List<Runnable> listeners = new ArrayList<>();

    Page(MainActivity a) {
        this.a = a;
        this.c = a;
        this.d = a.draft;
    }

    abstract String id();

    abstract String title();

    /** The page's body (fills the space between the top bar and the dock). */
    abstract View build();

    void onResume() { }

    /** 3.1.3 (his words «زر التراجع نبيه فوق»): a page with ↶ / ↷ in the top bar. */
    boolean hasUndo() { return false; }
    boolean canUndo() { return false; }
    boolean canRedo() { return false; }
    void undoStep() { }

    /** The docked test keyboard was folded (true) or opened (false). */
    void dockFolded(boolean folded) { }

    /** The phone keyboard came up (true) or went down (false) for a field of this page. */
    void imeUp(boolean up) { }
    void redoStep() { }

    /** Back pressed while this page is open: true = handled here. */
    boolean onBack() { return false; }

    void destroy() {
        for (Runnable r : listeners) d.unlisten(r);
        listeners.clear();
    }

    /** Runs r on every draft change while the page is open. */
    void listen(Runnable r) {
        listeners.add(r);
        d.listen(r);
    }

    // ---------------------------------------------------------------- helpers
    ScrollView scroll(View content) {
        ScrollView s = new ScrollView(c);
        s.setFillViewport(true);
        s.setClipToPadding(false);
        s.setVerticalScrollBarEnabled(false);
        s.addView(content, new ScrollView.LayoutParams(Ui.MATCH, Ui.WRAP));
        return s;
    }

    LinearLayout column() {
        LinearLayout l = Ui.vbox(c);
        l.setPadding(0, Ui.dp(c, 4), 0, Ui.dp(c, 24));
        return l;
    }

    /** A card of rows separated by hairlines, with side margins. */
    LinearLayout group(View... rows) {
        LinearLayout g = Ui.vbox(c);
        Ui.card(g);
        g.setPadding(0, Ui.dp(c, 4), 0, Ui.dp(c, 4));
        for (int i = 0; i < rows.length; i++) {
            if (rows[i] == null) continue;
            if (g.getChildCount() > 0) g.addView(Ui.divider(c));
            g.addView(rows[i]);
        }
        g.setLayoutParams(Ui.lpm(Ui.MATCH, Ui.WRAP, c, 14, 4, 14, 6));
        return g;
    }

    View sw(String key, boolean def, String title, String sub) {
        return Ui.switchRow(c, title, sub, d.b(key, def), v -> d.put(key, v));
    }

    View slider(String key, int def, int min, int max, int step, String unit, String title, String sub) {
        return Ui.sliderRow(c, title, sub, min, max, step, d.i(key, def), unit, v -> d.put(key, v));
    }

    View choice(String key, String def, String title, String sub, String[][] opts) {
        return Ui.choiceRow(c, title, sub, opts, d.s(key, def), v -> d.put(key, v));
    }

    View noteBox(String s) {
        View n = Ui.note(c, s);
        n.setPadding(Ui.dp(c, 24), Ui.dp(c, 6), Ui.dp(c, 24), Ui.dp(c, 6));
        return n;
    }
}
