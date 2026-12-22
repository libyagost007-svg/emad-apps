package ly.emad.midad.tools;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.core.Prefs;

/** Quick-actions row content: pref quick_row_items (comma list). */
final class QuickRow {
    private QuickRow() { }
    static final String DEFAULT = "copy,paste,select_all,cut,delete_all,undo,redo";

    static String[] items(Context c) {
        String s = Prefs.s(c, "quick_row_items", DEFAULT);
        if (s == null) s = DEFAULT;
        List<String> l = new ArrayList<>();
        for (String x : s.split(",")) if (!x.trim().isEmpty() && !x.trim().equals("t:quick_row")) l.add(x.trim());
        return l.toArray(new String[0]);
    }

    static void save(Context c, List<String> l) { Prefs.put(c, "quick_row_items", String.join(",", l)); }

    /** Everything that can go on the row: text actions, then tools as t:id. */
    static List<String> available() {
        List<String> l = new ArrayList<>();
        for (String id : Edit.QUICK_IDS) l.add(id);
        for (String id : Tools.IDS) if (!id.equals("quick_row")) l.add("t:" + id);
        return l;
    }
}
