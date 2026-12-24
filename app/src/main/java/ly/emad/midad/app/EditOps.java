package ly.emad.midad.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import ly.emad.midad.kb.Cmd;
import ly.emad.midad.kb.Design;
import ly.emad.midad.kb.KeyDef;

/** The key editor's changes to a design, as pure functions (unit-tested). The canvas and the key panel call only these.
 *  Rules from the lead's decisions: the «أبج» key can't leave (delete / move off / change) the symbol pages and the number pad
 *  when it is that page's only one; a key has EITHER a long-press list (list + corner symbol) OR a long-press command. */
public final class EditOps {
    private EditOps() { }

    public static final float W_MIN = 0.5f, W_MAX = 4f, W_STEP = 0.25f;
    public static final float T_MIN = 0.6f, T_MAX = 2.0f, T_STEP = 0.1f;

    /** Pages that must always keep a «أبج» key. */
    public static boolean keepsLetters(String page) {
        return "sym1".equals(page) || "sym2".equals(page) || "sym3".equals(page) || "numpad".equals(page);
    }

    public static int count(Design d, String page, String cmd) {
        int n = 0;
        for (List<KeyDef> r : d.rows(page)) for (KeyDef k : r) if (cmd.equals(k.cmd)) n++;
        return n;
    }

    public static int keyCount(Design d, String page) {
        int n = 0;
        for (List<KeyDef> r : d.rows(page)) n += r.size();
        return n;
    }

    public static String pageOf(Design d, String id) {
        Object[] at = d.locate(id);
        return at == null ? null : (String) at[0];
    }

    /** Message when the key may not leave its page (it is the page's only «أبج»), else null. */
    public static String blockLeave(Design d, String id) {
        KeyDef k = d.find(id);
        String page = pageOf(d, id);
        if (k == null || page == null) return null;
        if (Cmd.LETTERS.equals(k.cmd) && keepsLetters(page) && count(d, page, Cmd.LETTERS) <= 1)
            return "يجب أن يبقى زر «أبج» في " + pageName(page) + " لتعود إلى الحروف";
        return null;
    }

    public static String pageName(String page) {
        for (int i = 0; i < Design.PAGES.length; i++) if (Design.PAGES[i].equals(page)) return Design.PAGE_NAMES[i];
        return page;
    }

    // ---------------------------------------------------------------- moving
    /**
     * Moves key id into (page, row) before the key that is at position index of that row when the moved key is not counted
     * (index = row size → at the end). Rows are counted as they are now (empty rows included).
     * Returns false when nothing changed or the move is not allowed (see {@link #blockLeave}).
     */
    public static boolean moveKey(Design d, String id, String page, int row, int index) {
        Object[] at = d.locate(id);
        if (at == null) return false;
        String sp = (String) at[0];
        int sr = (Integer) at[1], si = (Integer) at[2];
        if (!sp.equals(page) && blockLeave(d, id) != null) return false;
        List<List<KeyDef>> rows = d.rows(page);
        if (rows.isEmpty()) { d.addRow(page, 0); row = 0; }
        row = Math.max(0, Math.min(row, d.rows(page).size() - 1));
        int rowSize = d.rows(page).get(row).size() - (sp.equals(page) && sr == row ? 1 : 0);
        index = Math.max(0, Math.min(index, rowSize));
        if (sp.equals(page) && sr == row && index == si) return false;
        // not Design.move: its List.remove(Object) drops the FIRST empty row, which may be another (new, empty) row
        List<KeyDef> fr = d.rows(sp).get(sr);
        List<KeyDef> tr = d.rows(page).get(row);
        KeyDef k = fr.remove(si);
        tr.add(Math.min(index, tr.size()), k);
        if (fr.isEmpty()) removeRow(d.rows(sp), fr);
        return true;
    }

    /** Removes exactly this row (by identity; empty rows are all equal()). */
    static void removeRow(List<List<KeyDef>> rows, List<KeyDef> row) {
        for (int i = 0; i < rows.size(); i++) if (rows.get(i) == row) { rows.remove(i); return; }
    }

    /** Moves the key into a new row under the last row of page. */
    public static boolean moveToNewRow(Design d, String id, String page) {
        Object[] at = d.locate(id);
        if (at == null) return false;
        if (!at[0].equals(page) && blockLeave(d, id) != null) return false;
        List<List<KeyDef>> rows = d.rows(page);
        // the only key of the last row: it is already alone at the bottom
        if (at[0].equals(page) && (Integer) at[1] == rows.size() - 1 && rows.get(rows.size() - 1).size() == 1) return false;
        int n = rows.size();
        List<KeyDef> nr = d.addRow(page, n);
        boolean ok = moveKey(d, id, page, n, 0);
        if (!ok) removeRow(rows, nr);
        return ok;
    }

    /** Moves the key to the end of the last row of another page. */
    public static boolean moveToPage(Design d, String id, String page) {
        String from = pageOf(d, id);
        if (from == null || from.equals(page)) return false;
        List<List<KeyDef>> rows = d.rows(page);
        int r = Math.max(0, rows.size() - 1);
        int idx = rows.isEmpty() ? 0 : rows.get(r).size();
        return moveKey(d, id, page, r, idx);
    }

    public static void removeEmptyRows(Design d, String page) {
        List<List<KeyDef>> rows = d.rows(page);
        for (int i = rows.size() - 1; i >= 0; i--) if (rows.get(i).isEmpty()) rows.remove(i);
    }

    // ---------------------------------------------------------------- adding / deleting
    /** Adds k (a new id is given) after key afterId, or at the end of the last row of page when afterId is null/unknown. */
    public static KeyDef addKeyAfter(Design d, String afterId, String page, KeyDef k) {
        k.id = d.newId();
        Object[] at = afterId == null ? null : d.locate(afterId);
        if (at != null) {
            d.rows((String) at[0]).get((Integer) at[1]).add((Integer) at[2] + 1, k);
            return k;
        }
        List<List<KeyDef>> rows = d.rows(page);
        if (rows.isEmpty()) rows.add(new ArrayList<>());
        rows.get(rows.size() - 1).add(k);
        return k;
    }

    /** A new text key (types text; the label is the text). */
    public static KeyDef textKey(String text) {
        KeyDef k = new KeyDef();
        k.out = text;
        return k;
    }

    /** A new command key (copy, paste, cut, select all, number pad, symbols, tashkeel …). */
    public static KeyDef cmdKey(String cmd) {
        KeyDef k = new KeyDef();
        k.cmd = cmd;
        if (Cmd.SPACE.equals(cmd)) k.w = 3f;
        return k;
    }

    /** Adds an empty row under row of page; returns its index (an empty row shows as a drop place in the editor). */
    public static int addRowBelow(Design d, String page, int row) {
        int at = Math.max(0, Math.min(row + 1, d.rows(page).size()));
        d.addRow(page, at);
        return at;
    }

    /** Deletes a key; returns a message when it is not allowed (the page's only «أبج»), else null. */
    public static String delete(Design d, String id) {
        String b = blockLeave(d, id);
        if (b != null) return b;
        Object[] at = d.locate(id);
        if (at == null) return null;
        List<KeyDef> r = d.rows((String) at[0]).get((Integer) at[1]);
        r.remove((int) (Integer) at[2]);
        if (r.isEmpty()) removeRow(d.rows((String) at[0]), r);
        return null;
    }

    // ---------------------------------------------------------------- key properties
    /** Tap command (null = the key types its text). Returns a message when not allowed. */
    public static String setTapCmd(Design d, KeyDef k, String cmd) {
        if (cmd != null && cmd.isEmpty()) cmd = null;
        if (eq(k.cmd, cmd)) return null;
        if (Cmd.LETTERS.equals(k.cmd)) {
            String b = blockLeave(d, k.id);
            if (b != null) return b;
        }
        if (cmd == null) {
            // back to a letter: the letter it had (kept while it was a command), else the default layout's letter for
            // this key, else what it showed
            String text = k.out != null && !k.out.isEmpty() ? k.out : defaultOut(k.id);
            if (text == null || text.isEmpty()) text = k.label != null && !k.label.isEmpty() ? k.label : Cmd.name(k.cmd);
            k.cmd = null;
            k.out = text;
            k.label = null;
        } else {
            // the letter stays stored in out, so «بدون» gives it back
            k.cmd = cmd;
            k.label = null;
        }
        return null;
    }

    /** What the key with this id types in the default layout, or null. */
    static String defaultOut(String id) {
        if (id == null) return null;
        try {
            ly.emad.midad.kb.Design def = ly.emad.midad.kb.Defaults.design();
            for (String pg : ly.emad.midad.kb.Design.PAGES)
                for (java.util.List<KeyDef> r : def.rows(pg))
                    for (KeyDef d : r) if (id.equals(d.id) && !d.isCmd() && d.out != null && !d.out.isEmpty()) return d.out;
        } catch (Throwable ignored) { }
        return null;
    }

    /** What the key types (text key: the label follows the text) or, for a command key, the name it shows ("" = its own). */
    public static void setText(KeyDef k, String text) {
        String t = text == null ? "" : text;
        if (k.isCmd()) k.label = t.trim().isEmpty() ? null : t;
        else if (!t.isEmpty()) { k.out = t; k.label = null; }
    }

    /** Long-press command (null = none). Setting one clears the long-press list and the corner symbol. */
    public static void setLongCmd(KeyDef k, String cmd) {
        if (cmd != null && cmd.isEmpty()) cmd = null;
        k.longCmd = cmd;
        if (cmd != null) { k.pops.clear(); k.hint = null; }
    }

    /** Adds a long-press choice at the end (no repeats); clears the long-press command. */
    public static boolean addPop(KeyDef k, String s) {
        if (s == null) return false;
        String t = s.trim();
        if (t.isEmpty() || k.pops.contains(t)) return false;
        k.pops.add(t);
        k.longCmd = null;
        return true;
    }

    /** dir -1 = earlier («طلّع»), +1 = later («نزّل»). */
    public static boolean movePop(KeyDef k, int i, int dir) {
        int j = i + dir;
        if (i < 0 || i >= k.pops.size() || j < 0 || j >= k.pops.size()) return false;
        String a = k.pops.get(i);
        k.pops.set(i, k.pops.get(j));
        k.pops.set(j, a);
        return true;
    }

    /** The long-press list as it shows (corner symbol first, then the list). */
    public static List<String> longList(KeyDef k) { return k.popChoices(true); }

    /** Moves item from → to in the list as it shows (3.1.1, dragged in the key card). The first item stays the corner symbol
     *  when the key has one, so the one moved to the front becomes the corner symbol. */
    public static boolean moveLong(KeyDef k, int from, int to) {
        List<String> l = longList(k);
        if (from < 0 || from >= l.size() || to < 0 || to >= l.size() || from == to) return false;
        l.add(to, l.remove(from));
        boolean hasHint = k.hint != null && !k.hint.isEmpty();
        k.pops.clear();
        if (hasHint) { k.hint = l.get(0); k.pops.addAll(l.subList(1, l.size())); }
        else k.pops.addAll(l);
        return true;
    }

    /** Removes item i of the list as it shows (the corner symbol when i = 0 and the key has one). */
    public static boolean removeLong(KeyDef k, int i) {
        boolean hasHint = k.hint != null && !k.hint.isEmpty();
        if (hasHint && i == 0) { k.hint = null; return true; }
        List<String> l = longList(k);
        if (i < 0 || i >= l.size()) return false;
        return k.pops.remove(l.get(i));
    }

    public static boolean removePop(KeyDef k, int i) {
        if (i < 0 || i >= k.pops.size()) return false;
        k.pops.remove(i);
        return true;
    }

    /** Corner symbol ("" = none); a symbol is part of the long-press list, so it clears the long-press command. */
    public static void setHint(KeyDef k, String h) {
        String t = h == null ? "" : h.trim();
        k.hint = t.isEmpty() ? null : t;
        if (k.hint != null) k.longCmd = null;
    }

    /** Width one step smaller (dir -1) or larger (+1): 0.25 unit steps, 0.5..4 (a wider key, like the space, can only shrink). */
    public static float widthStep(float w, int dir) {
        float n = Math.round((w + dir * W_STEP) * 4f) / 4f;
        if (dir > 0 && n > W_MAX + 1e-4f) return w;
        if (dir < 0 && n < W_MIN - 1e-4f) return w;
        return n;
    }

    /** Text size one step smaller or larger: 0.1 steps, 0.6..2.0. */
    public static float textStep(float ts, int dir) {
        float n = Math.round((ts + dir * T_STEP) * 10f) / 10f;
        if (n > T_MAX + 1e-4f || n < T_MIN - 1e-4f) return ts;
        return n;
    }

    public static String fmt(float v) {
        String s = String.format(Locale.ROOT, "%.2f", v);
        while (s.endsWith("0")) s = s.substring(0, s.length() - 1);
        if (s.endsWith(".")) s = s.substring(0, s.length() - 1);
        return s;
    }

    // ---------------------------------------------------------------- warnings
    /** Letter pages left without delete, enter or space (a warning, not a block). */
    public static List<String> warnings(Design d) {
        List<String> w = new ArrayList<>();
        String[][] need = {{Cmd.DELETE, "حذف"}, {Cmd.ENTER, "إدخال"}, {Cmd.SPACE, "مسافة"}};
        for (String page : new String[]{"ar", "en"}) {
            List<String> miss = new ArrayList<>();
            for (String[] n : need) if (count(d, page, n[0]) == 0) miss.add(n[1]);
            if (!miss.isEmpty())
                w.add("صفحة " + pageName(page) + " لا تحتوي على زر " + String.join(" أو ", miss));
        }
        // a letter of the default layout that is gone, or a letter on two keys (his cases «شلت حرف» / «نفس الحرف في زرين»)
        for (String page : new String[]{"ar", "en"}) {
            java.util.LinkedHashMap<String, Integer> have = new java.util.LinkedHashMap<>();
            for (List<KeyDef> r : d.rows(page)) for (KeyDef k : r)
                if (!k.isCmd() && k.out != null && isLetter(k.out)) have.merge(k.out.toLowerCase(java.util.Locale.ROOT), 1, Integer::sum);
            List<String> gone = new ArrayList<>();
            for (List<KeyDef> r : ly.emad.midad.kb.Defaults.design().rows(page)) for (KeyDef k : r)
                if (!k.isCmd() && k.out != null && isLetter(k.out) && !have.containsKey(k.out.toLowerCase(java.util.Locale.ROOT))) gone.add(k.out);
            if (gone.size() == 1) w.add("الحرف " + gone.get(0) + " غير موجود في لوحة المفاتيح");
            else if (!gone.isEmpty()) w.add("الحروف " + String.join(" ", gone) + " غير موجودة في لوحة المفاتيح");
            for (java.util.Map.Entry<String, Integer> e : have.entrySet())
                if (e.getValue() > 1) w.add(e.getKey() + " مكرر " + (e.getValue() == 2 ? "مرتين" : e.getValue() + " مرات"));
        }
        return w;
    }

    /** One letter (Arabic or Latin), as the default letter keys have. */
    static boolean isLetter(String s) {
        return s != null && s.codePointCount(0, s.length()) == 1 && Character.isLetter(s.codePointAt(0));
    }

    /** «رجّع الزر للأصل»: the key takes back what it had in the default layout (same id), staying where it is now.
     *  Returns false for a key that is not in the default layout (one he added). */
    public static boolean resetKey(KeyDef k) {
        if (k == null) return false;
        KeyDef o = ly.emad.midad.kb.Defaults.design().find(k.id);
        if (o == null) return false;
        k.out = o.out; k.cmd = o.cmd; k.label = o.label; k.hint = o.hint;
        k.pops.clear(); k.pops.addAll(o.pops);
        k.longCmd = o.longCmd; k.w = o.w; k.h = o.h; k.ts = o.ts; k.bg = o.bg; k.fg = o.fg; k.hintShow = o.hintShow;
        return true;
    }

    /** True when the key is in the default layout (so it has an original to go back to). */
    public static boolean hasOriginal(String id) {
        try { return ly.emad.midad.kb.Defaults.design().find(id) != null; } catch (Throwable t) { return false; }
    }

    /** The line that says what a key does: «يكتب ت · مطوّل: تحديد الكل». */
    public static String summary(KeyDef k) {
        StringBuilder b = new StringBuilder();
        if (k.isCmd()) b.append("الأمر: ").append(Cmd.name(k.cmd));
        else b.append("يكتب ").append(k.out == null ? "" : k.out);
        b.append(" · مطوّل: ");
        if (k.longCmd != null && !k.longCmd.isEmpty()) b.append(Cmd.name(k.longCmd));
        else if (Cmd.TASHKEEL.equals(k.cmd)) b.append("الحركات");
        else {
            List<String> l = k.popChoices(true);
            if (l.isEmpty()) b.append("لا شيء");
            else b.append(String.join(" ", l.size() > 4 ? l.subList(0, 4) : l)).append(l.size() > 4 ? " …" : "");
        }
        return b.toString();
    }

    /** What the long press of k shows, all of it in order: «يطلع: { ى ئ», «يدير: تحديد الكل», or «ما يطلع شي». */
    public static String longShows(KeyDef k) {
        if (k.longCmd != null && !k.longCmd.isEmpty()) return "ينفّذ: " + Cmd.name(k.longCmd);
        List<String> l = new ArrayList<>();
        if (Cmd.TASHKEEL.equals(k.cmd)) for (String h : new String[]{"ّ", "َ", "ُ", "ِ", "ْ", "ً", "ٌ", "ٍ"}) l.add(h);
        for (String p : k.popChoices(true)) if (!l.contains(p)) l.add(p);
        if (l.isEmpty()) {
            if (Cmd.SPACE.equals(k.cmd)) return "العدسة (تحرك المؤشر)";
            if (Cmd.DELETE.equals(k.cmd)) return "يحذف باستمرار";
            if (Cmd.TATWEEL.equals(k.cmd)) return "يمدّ ما دمت ضاغطًا";
            return "لا يظهر شيء";
        }
        return "يظهر: " + String.join("  ", l);
    }

    /** Undo for the key editor: the design as it was before each change, at most {@link #MAX} steps. Pure (unit-tested). */
    public static final class History {
        public static final int MAX = 30;
        private final java.util.ArrayDeque<String> back = new java.util.ArrayDeque<>();
        private String now;

        public History(String start) { now = start; }

        private final java.util.ArrayDeque<String> fwd = new java.util.ArrayDeque<>();

        /** The design changed to json: the old one goes on the stack (nothing when it did not really change); a new change
         *  ends what ↷ could bring back. */
        public void changed(String json) {
            if (json == null || json.equals(now)) return;
            if (now != null) back.push(now);
            while (back.size() > MAX) back.removeLast();
            fwd.clear();
            now = json;
        }

        public boolean canUndo() { return !back.isEmpty(); }

        public boolean canRedo() { return !fwd.isEmpty(); }

        /** 3.1.3: ↷ brings back the step ↶ took (and that becomes the current one), or null. */
        public String redo() {
            if (fwd.isEmpty()) return null;
            if (now != null) back.push(now);
            now = fwd.pop();
            return now;
        }

        public int size() { return back.size(); }

        /** The design one step back (and that becomes the current one), or null. */
        public String undo() {
            if (back.isEmpty()) return null;
            if (now != null) fwd.push(now);
            now = back.pop();
            return now;
        }
    }

    static boolean eq(String a, String b) { return a == null ? b == null : a.equals(b); }
}
