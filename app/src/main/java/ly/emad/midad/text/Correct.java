package ly.emad.midad.text;

import java.util.HashMap;
import java.util.Map;

/** Libyan-aware typo fix (pure Java). Only the dictionary side: the caller ({@link Engine}) has already ruled out his words, his
 *  shortcuts and rejected words. A word is changed only to a word one edit away (one letter changed, missing, extra, or two
 *  neighbours swapped) with the same first letter (or, for 4+ letters, the first letter on its neighbour key), clearly more common (×{@value #RATIO} the frequency of the known word it may be a form of,
 *  at least {@value #MIN_FREQ} (Arabic {@value #MIN_FREQ_AR}), and {@value #MARGIN}× likelier than any other candidate, 8× for
 *  words of 4 letters or less). Libyan words are never changed (the caller checks), and when a Libyan word is one
 *  of the candidates it counts ×1.5, so Libyan spelling never turns into Standard Arabic. */
final class Correct {
    private Correct() { }

    static final int RATIO = 50, MIN_FREQ = 1000, MIN_FREQ_AR = 2000;
    static final double LY_BONUS = 1.5;
    /** The fix must be this many times likelier than the next candidate (short words: more). */
    static final double MARGIN = 4, MARGIN_SHORT = 8;

    // keyboard neighbours (his layout for Arabic, QWERTY for English), on folded letters
    private static final String[] AR_ROWS = {"ضصقفغعهخحج", "شسيبلاتنمك", "ظطذدزروهث"};
    private static final String[] EN_ROWS = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
    private static final Map<Character, String> NEAR = new HashMap<>();
    static {
        rows(AR_ROWS);
        rows(EN_ROWS);
    }

    static String near(char c) { return NEAR.getOrDefault(c, ""); }

    /** True when a and b are on the same keyboard row. */
    static boolean sameRow(char a, char b) {
        for (String[] rows : new String[][]{AR_ROWS, EN_ROWS})
            for (String r : rows) if (r.indexOf(a) >= 0 && r.indexOf(b) >= 0) return true;
        return false;
    }

    private static void rows(String[] r) {
        for (int y = 0; y < r.length; y++) for (int x = 0; x < r[y].length(); x++) {
            StringBuilder b = new StringBuilder(NEAR.getOrDefault(r[y].charAt(x), ""));
            for (int dy = -1; dy <= 1; dy++) {
                int yy = y + dy;
                if (yy < 0 || yy >= r.length) continue;
                for (int dx = -1; dx <= 1; dx++) {
                    int xx = x + dx;
                    if ((dx == 0 && dy == 0) || xx < 0 || xx >= r[yy].length()) continue;
                    b.append(r[yy].charAt(xx));
                }
            }
            NEAR.put(r[y].charAt(x), b.toString());
        }
    }

    static final String AR_ABC = "ابتثجحخدذرزسشصضطظعغفقكلمنهويء";
    static final String EN_ABC = "abcdefghijklmnopqrstuvwxyz";

    private static final String[] AR_PRE = {"ولل", "وال", "بال", "فال", "كال", "لل", "وب", "وف", "ول", "وك", "و", "ب", "ف", "ل", "ك"};
    private static final String[] AR_SUF = {"هما", "كما", "ها", "هم", "هن", "كم", "كن", "نا", "ني", "تم", "تن", "وا", "ون", "ين", "ان",
            "ات", "ه", "ك", "ي", "ت", "و", "ا"};

    /** Frequency of a known (or Libyan, or his) word (loose) — 0 when unknown, {@link Integer#MAX_VALUE} for a word that must
     *  never be corrected. */
    interface Known { int freq(String loose); }

    /** Arabic: when the word (loose) reads as a known word with و/ب/ف/ل/ك/ال in front or a pronoun/verb ending after it (وقلتله,
     *  كتبتها, بالحوش), the frequency of that known word (the highest reading), else 0. A fix must then beat it ×{@value #RATIO}
     *  (مرحبت → مرحبا still happens; بالحوش never changes). */
    static int formFreq(String l, Known k) {
        int best = stem(l, k);
        for (String p : AR_PRE) {
            if (!l.startsWith(p) || l.length() - p.length() < 2) continue;
            String r = l.substring(p.length());
            best = Math.max(best, Math.max(k.freq(r), stem(r, k)));
            if (p.endsWith("لل")) best = Math.max(best, Math.max(k.freq("ال" + r), stem("ال" + r, k))); // للبيت = ل + البيت
        }
        return best;
    }

    private static int stem(String l, Known k) {
        int best = 0;
        for (String s : AR_SUF) {
            if (!l.endsWith(s) || l.length() - s.length() < 2) continue;
            best = Math.max(best, k.freq(l.substring(0, l.length() - s.length())));
        }
        return best;
    }

    /** The correction of the normed word t in lex, or null. own = its own frequency (0 when unknown). */
    static String fix(Lex lex, String t, int mask, boolean arabic, int own) {
        String l = Norm.fold(t);
        int L = l.length();
        if (L < 3) return null;
        String abc = arabic ? AR_ABC : EN_ABC;
        char first = l.charAt(0);
        HashMap<String, double[]> sc = new HashMap<>();
        // two neighbours swapped (the first letter stays)
        for (int i = 1; i + 1 < L; i++)
            if (l.charAt(i) != l.charAt(i + 1)) cand(sc, l.substring(0, i) + l.charAt(i + 1) + l.charAt(i) + l.substring(i + 2), 1.0);
        for (int i = 1; i < L; i++) {
            char c = l.charAt(i);
            String near = NEAR.getOrDefault(c, "");
            for (int k = 0; k < abc.length(); k++) { // one letter changed
                char r = abc.charAt(k);
                if (r == c) continue;
                // the key beside it on the same row is likelier than one on the row above or below
                cand(sc, l.substring(0, i) + r + l.substring(i + 1),
                        near.indexOf(r) >= 0 ? (sameRow(c, r) ? 0.6 : 0.35) : L <= 4 ? 0.04 : 0.2);
            }
            // one extra letter (a doubled letter is the likeliest); a 3-letter word never shrinks to 2 (hte ≠ he)
            if (L > 3) cand(sc, l.substring(0, i) + l.substring(i + 1), l.charAt(i) == l.charAt(i - 1) ? 0.9 : 0.35);
        }
        if (L >= 4 || !arabic) for (int i = 1; i <= L; i++) for (int k = 0; k < abc.length(); k++) // one missing letter
            cand(sc, l.substring(0, i) + abc.charAt(k) + l.substring(i), 0.3);
        // the first letter hit on its neighbour key (his example «خارس» → «حارس»: خ and ح sit side by side), words of 4+ letters
        java.util.HashSet<String> firstNear = new java.util.HashSet<>();
        if (L >= 4) for (char r : NEAR.getOrDefault(first, "").toCharArray()) {
            if (r == first) continue;
            String k2 = r + l.substring(1);
            firstNear.add(k2);
            // the key beside it on the same row is the usual slip; a key on the row above or below much less so
            cand(sc, k2, sameRow(first, r) ? 0.5 : 0.2);
        }
        sc.remove(l);
        // score each candidate key with its most common visible spelling; Libyan words count a little more
        String best = null, nBest = null;
        double b1 = 0, b2 = 0, n1 = 0, n2 = 0, far = 0;
        int bestF = 0, nF = 0;
        for (Map.Entry<String, double[]> e : sc.entrySet()) {
            String key = e.getKey();
            if (Norm.foldChar(key.charAt(0)) != first && !firstNear.contains(key)) continue;
            int i = lex.lower(key);
            String word = null;
            int f = 0;
            boolean ly = false;
            for (; i < lex.size() && lex.key[i].equals(key); i++) {
                int fi = lex.freq(i, mask);
                if (fi > f) { f = fi; word = lex.word[i]; }
                if ((lex.reg[i] & Lex.SOLO) != 0 && fi > 0) ly = true;
            }
            if (word == null) continue;
            double w = e.getValue()[0];
            double s = f * w * (ly ? LY_BONUS : 1);
            if (s > b1) { b2 = b1; b1 = s; best = word; bestF = f; } else if (s > b2) b2 = s;
            // a slip on a neighbour key (same row) is the usual typo: those are ranked on their own too
            if (w >= 0.5) {
                if (s > n1) { n2 = n1; n1 = s; nBest = word; nF = f; } else if (s > n2) n2 = s;
            } else far = Math.max(far, s);
        }
        int minF = arabic ? MIN_FREQ_AR : MIN_FREQ;
        // his example «خارس» → «حارس»: خ and ح sit side by side, while «خارج» (more common) is a far key away. A neighbour-key fix
        // wins when it is clearly the best neighbour-key fix and not far behind every other kind of fix.
        if (nBest != null && nF >= minF && (long) nF >= (long) RATIO * own && n1 >= 2 * n2 && n1 >= 0.5 * far) return nBest;
        if (best == null) return null;
        if (bestF < minF || (long) bestF < (long) RATIO * own) return null;
        double margin = L <= 4 ? MARGIN_SHORT : MARGIN;
        if (b2 > 0 && b1 < margin * b2) return null; // two likely words: leave it to him
        return best;
    }

    private static void cand(HashMap<String, double[]> sc, String c, double w) {
        double[] v = sc.get(c);
        if (v == null) sc.put(c, new double[]{w});
        else if (w > v[0]) v[0] = w;
    }
}
