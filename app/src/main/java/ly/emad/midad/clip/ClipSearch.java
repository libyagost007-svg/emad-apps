package ly.emad.midad.clip;

import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.text.Norm;

/** 3.1.21 «بحث في الحافظة»: finds a copy by the start of a word or a number. Pure Java, unit-tested.
 *  Hamza forms, ة/ه, ى/ي, harakat, tatweel, capital letters and Arabic digits don't matter; a number is found however it was
 *  written («091 234-5678», «+218 91…», «٠٩١…»). A copy with every word at the start of a word comes first, newest first. */
public final class ClipSearch {
    private ClipSearch() { }

    public static final class Hit {
        public final ClipRules.Item item;
        /** Where the first word was found in the copy (for the row: it starts near it, and shows it in colour). */
        public final int from, to;
        final int rank;
        Hit(ClipRules.Item item, int from, int to, int rank) { this.item = item; this.from = from; this.to = to; this.rank = rank; }
    }

    static final int SCAN = 20_000;

    /** A text folded for comparing, and where each folded letter stands in the original. */
    static final class Folded {
        final StringBuilder s = new StringBuilder();
        int[] at = new int[64];
        void add(char c, int i) {
            if (s.length() == at.length) at = java.util.Arrays.copyOf(at, at.length * 2);
            at[s.length()] = i;
            s.append(c);
        }
    }

    static Folded fold(String t) {
        Folded f = new Folded();
        int n = Math.min(t.length(), SCAN);
        for (int i = 0; i < n; i++) {
            char c = t.charAt(i);
            if (c >= '٠' && c <= '٩') c = (char) ('0' + c - '٠');
            else if (c >= '۰' && c <= '۹') c = (char) ('0' + c - '۰');
            else if (Character.isWhitespace(c) || Character.isSpaceChar(c)) c = ' ';
            else if (Character.getType(c) == Character.FORMAT) continue;
            else {
                String x = Norm.loose(String.valueOf(c));
                if (x.isEmpty()) continue;
                c = x.charAt(0);
            }
            f.add(c, i);
        }
        return f;
    }

    /** The copies that hold every word of q, best first. An empty q gives them all, newest first. */
    static List<Hit> find(List<ClipRules.Item> items, String q) { return find(items, q, new java.util.HashMap<>()); }

    /** folded = kept by the caller while the search is open, so each copy is read once and not again with every letter. */
    public static List<Hit> find(List<ClipRules.Item> items, String q, java.util.Map<String, Object> folded) {
        List<Hit> out = new ArrayList<>();
        String fq = fold(q == null ? "" : q).s.toString().trim();
        String num = number(fq);
        String[] words = fq.isEmpty() ? new String[0] : fq.split(" +");
        for (ClipRules.Item it : items) {
            if (words.length == 0) { out.add(new Hit(it, 0, 0, 0)); continue; }
            Hit h = hit(it, (Folded) folded.computeIfAbsent(it.id, k -> fold(it.text)), words, num);
            if (h != null) out.add(h);
        }
        out.sort((a, b) -> a.rank != b.rank ? a.rank - b.rank : Long.compare(b.item.time, a.item.time));
        return out;
    }

    private static Hit hit(ClipRules.Item it, Folded f, String[] words, String num) {
        if (num != null) {
            int[] r = digits(f, num);
            if (r != null) return new Hit(it, f.at[r[0]], f.at[r[1]] + 1, r[2]);
        }
        int from = -1, to = -1, rank = 0;
        for (String w : words) {
            int[] r = word(f.s, w);
            if (r == null) return null;
            if (from < 0) { from = f.at[r[0]]; to = f.at[r[0] + w.length() - 1] + 1; }
            rank = Math.max(rank, r[1]);
        }
        return new Hit(it, from, to, rank);
    }

    /** {place, 0 at a word's start | 1 inside a word} */
    private static int[] word(CharSequence s, String w) {
        String t = s.toString();
        int inside = -1;
        for (int i = t.indexOf(w); i >= 0; i = t.indexOf(w, i + 1)) {
            if (i == 0 || !Character.isLetterOrDigit(t.charAt(i - 1))) return new int[]{i, 0};
            if (inside < 0) inside = i;
        }
        return inside < 0 ? null : new int[]{inside, 1};
    }

    /** q as digits only when he typed a number («091 234», «+21891»), else null. */
    static String number(String q) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < q.length(); i++) {
            char c = q.charAt(i);
            if (c >= '0' && c <= '9') b.append(c);
            else if (" -+().".indexOf(c) < 0) return null;
        }
        return b.length() == 0 ? null : home(b.toString());
    }

    /** A Libyan number as it is dialled at home, so «091», «+21891» and «0021891» all find each other. */
    private static String home(String d) {
        if (d.startsWith("00218")) d = d.substring(2);
        return d.startsWith("218") && d.length() > 3 && d.charAt(3) != '0' ? "0" + d.substring(3) : d;
    }

    /** {first, last, rank} of the digits in f, or null. */
    private static int[] digits(Folded f, String q) {
        CharSequence s = f.s;
        int n = s.length();
        int[] inside = null;
        for (int i = 0; i < n; ) {
            if (!digit(s.charAt(i))) { i++; continue; }
            StringBuilder run = new StringBuilder();
            List<Integer> at = new ArrayList<>();
            int j = i;
            while (j < n) {
                char c = s.charAt(j);
                if (digit(c)) { run.append(c); at.add(j); j++; }
                else if (" -().".indexOf(c) >= 0 && j + 1 < n && (digit(s.charAt(j + 1)) || j + 2 < n && " -()".indexOf(s.charAt(j + 1)) >= 0 && digit(s.charAt(j + 2)))) j++;
                else break;
            }
            String d = run.toString(), h = home(d);
            int cut = d.length() - (h.length() - (h.equals(d) ? 0 : 1));   // digits of the code before the home form's own
            int k = h.indexOf(q);
            if (k == 0) return new int[]{h.equals(d) ? at.get(0) : at.get(0), at.get(Math.min(at.size() - 1, (h.equals(d) ? 0 : cut - 1) + q.length() - 1)), 0};
            // a group's own start counts as a start too («5678» in «091 234 5678»)
            int r = d.indexOf(q);
            if (r >= 0) {
                int[] got = {at.get(r), at.get(r + q.length() - 1), r == 0 || at.get(r) - at.get(r - 1) > 1 ? 0 : 1};
                if (got[2] == 0) return got;
                if (inside == null) inside = got;
            } else if (k > 0 && inside == null) inside = new int[]{at.get(0), at.get(at.size() - 1), 1};
            i = Math.max(j, i + 1);
        }
        return inside;
    }

    private static boolean digit(char c) { return c >= '0' && c <= '9'; }

    /** One line of the copy for its row: from its start, or from just before what was found when that lies further in.
     *  {text, from, to} with the found part's place in it. */
    public static Object[] line(String text, int from, int to) {
        int st = 0;
        if (from > 26) {
            st = from - 14;
            while (st < from && !Character.isWhitespace(text.charAt(st))) st++;
            while (st < from && Character.isWhitespace(text.charAt(st))) st++;
        }
        int en = Math.min(text.length(), Math.max(to, st) + 160);
        StringBuilder b = new StringBuilder(st > 0 ? "… " : "");
        int off = b.length() - st;
        for (int i = st; i < en; i++) { char c = text.charAt(i); b.append(c == '\n' || c == '\r' || c == '\t' ? ' ' : c); }
        return new Object[]{b.toString(), from + off, Math.min(to, en) + off};
    }
}
