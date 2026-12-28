package ly.emad.midad.clip;

import java.util.ArrayList;
import java.util.List;

/** 3.1.21 «دمج المنسوخات»: the copies he picks, in the order he picks them, as one text. Pure Java, unit-tested. */
public final class ClipMerge {
    public ClipMerge() { }

    /** {id, label}: what stands between two copies. */
    public static final String[][] SEPS = {{"line", "سطر"}, {"space", "مسافة"}, {"comma", "فاصلة"}};

    private final List<String> ids = new ArrayList<>();

    /** Picks the copy, or takes it out again; the ones after it move up by one. */
    public void toggle(String id) { if (!ids.remove(id)) ids.add(id); }

    /** 1, 2, 3… or 0 when it isn't picked. */
    public int place(String id) { return ids.indexOf(id) + 1; }

    public int count() { return ids.size(); }

    public List<String> ids() { return new ArrayList<>(ids); }

    public void clear() { ids.clear(); }

    /** Copies that left the clipboard meanwhile (deleted, expired) leave the choice too. */
    public void keepOnly(java.util.Collection<String> there) { ids.retainAll(there); }

    static String sep(String id, boolean oneLine) {
        return "space".equals(id) ? " " : "comma".equals(id) ? "، " : oneLine ? " " : "\n";
    }

    /** One text. In a field of one line, a new line becomes a space (such a field would drop it and glue the words). */
    public static String join(List<String> texts, String sepId, boolean oneLine) {
        StringBuilder b = new StringBuilder();
        for (String t : texts) {
            if (t == null) continue;
            int a = 0, e = t.length();
            while (a < e && (Character.isWhitespace(t.charAt(a)) || Character.isSpaceChar(t.charAt(a)))) a++;
            while (e > a && (Character.isWhitespace(t.charAt(e - 1)) || Character.isSpaceChar(t.charAt(e - 1)))) e--;
            if (e == a) continue;
            if (b.length() > 0) b.append(sep(sepId, oneLine));
            b.append(t, a, e);
        }
        return oneLine ? b.toString().replaceAll("[ \\t]*[\\r\\n]+[ \\t]*", " ") : b.toString();
    }
}
