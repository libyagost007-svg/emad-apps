package ly.emad.midad.text;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** One language's word list, read once and never changed (pure Java). Entries are sorted by their {@link Norm#loose loose} form so
 *  a prefix is two binary searches; a second sorted array finds an exact {@link Norm#norm normed} word.
 *  For Arabic it also holds the Libyan words of dict_ly.txt (region e = east, w = west, b = both) and the word pairs of its
 *  phrases (lines with a space) for next-word prediction. */
final class Lex {
    static final int EAST = 1, WEST = 2;
    /** reg bit: listed in dict_ly as a word of its own (not only inside a phrase). */
    static final int SOLO = 4;
    /** dict_ar frequencies at or above this are Libyan words that the 2.x list boosted, not ordinary Arabic words. */
    static final int BOOSTED = 150000;

    static final class Next {
        final String word;
        final int weight;
        final byte reg;
        Next(String word, int weight, byte reg) { this.word = word; this.weight = weight; this.reg = reg; }
    }

    final String[] key;   // loose form, sorted
    final String[] word;  // normed form (what is shown)
    final int[] gen;      // frequency in the general list (dict_ar / dict_en), 0 = not there
    final int[] ly;       // frequency in dict_ly, 0 = not Libyan
    final byte[] reg;     // Libyan regions (EAST|WEST, plus SOLO), 0 = not Libyan
    private final String[] exact;   // normed words, sorted
    private final int[] exactIdx;
    private final HashSet<String> lyLoose;           // loose forms of every Libyan word (phrases' words too)
    private final Map<String, Next[]> next, next2;   // loose prev → next words; "w1 w2" (loose) → next words

    static final Lex EMPTY = new Lex(new String[0], new String[0], new int[0], new int[0], new byte[0], new HashSet<>(),
            new HashMap<>(), new HashMap<>());

    private Lex(String[] key, String[] word, int[] gen, int[] ly, byte[] reg, HashSet<String> lyLoose,
                Map<String, Next[]> next, Map<String, Next[]> next2) {
        this.key = key; this.word = word; this.gen = gen; this.ly = ly; this.reg = reg;
        this.lyLoose = lyLoose; this.next = next; this.next2 = next2;
        Integer[] o = new Integer[word.length];
        for (int i = 0; i < o.length; i++) o[i] = i;
        Arrays.sort(o, (a, b) -> word[a].compareTo(word[b]));
        exact = new String[o.length];
        exactIdx = new int[o.length];
        for (int i = 0; i < o.length; i++) { exact[i] = word[o[i]]; exactIdx[i] = o[i]; }
    }

    int size() { return key.length; }

    // ---------------------------------------------------------------- short prefixes (1-2 letters cover thousands of words)
    static final int TOP = 24;
    private final java.util.concurrent.ConcurrentHashMap<String, int[]> tops = new java.util.concurrent.ConcurrentHashMap<>();

    /** The {@value #TOP} most common visible entries whose key starts with p (1-2 letters), for these Libyan switches; computed
     *  once per prefix and switches (for both switches on, all of them while the list loads). */
    int[] top(String p, int mask) {
        String ck = mask + p;
        int[] t = tops.get(ck);
        if (t == null) {
            t = scanTop(p, mask);
            tops.put(ck, t);
        }
        return t;
    }

    private int[] scanTop(String p, int mask) {
        int[] idx = new int[TOP];
        int[] fr = new int[TOP];
        int n = 0;
        for (int i = lower(p); i < key.length && key[i].startsWith(p); i++) {
            int f = freq(i, mask);
            if (f < 0 || (n == TOP && f <= fr[TOP - 1])) continue;
            int j = n < TOP ? n++ : TOP - 1;
            while (j > 0 && fr[j - 1] < f) { fr[j] = fr[j - 1]; idx[j] = idx[j - 1]; j--; }
            fr[j] = f; idx[j] = i;
        }
        return java.util.Arrays.copyOf(idx, n);
    }

    /** Fills the cache for every 1- and 2-letter prefix with both switches on (called on the loading thread). */
    void warm() {
        java.util.HashSet<String> ps = new java.util.HashSet<>();
        for (String k : key) {
            if (k.length() >= 1) ps.add(k.substring(0, 1));
            if (k.length() >= 2) ps.add(k.substring(0, 2));
        }
        for (String p : ps) top(p, EAST | WEST);
    }

    // ---------------------------------------------------------------- building
    private static final class B {
        final String w;
        int gen, ly;
        byte reg;
        B(String w) { this.w = w; }
    }

    private static final class NB { int weight; byte reg; }

    /** general = dict_ar.txt / dict_en.txt («word TAB freq»); lyR = dict_ly.txt or null. */
    static Lex build(Reader general, Reader lyR) throws IOException {
        HashMap<String, B> map = new HashMap<>(80000);
        if (general != null) try (BufferedReader br = new BufferedReader(general)) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.isEmpty() || line.charAt(0) == '#') continue;
                int t = line.indexOf('\t');
                if (t <= 0) continue;
                String w = Norm.norm(line.substring(0, t).trim());
                if (w.isEmpty() || w.indexOf(' ') >= 0) continue;
                int f = parse(line, t + 1, line.length());
                if (f <= 0) continue;
                B b = map.get(w);
                if (b == null) map.put(w, b = new B(w));
                b.gen = Math.max(b.gen, f);
            }
        }
        HashSet<String> lyLoose = new HashSet<>();
        HashMap<String, HashMap<String, NB>> nx = new HashMap<>(), nx2 = new HashMap<>();
        if (lyR != null) try (BufferedReader br = new BufferedReader(lyR)) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.isEmpty() || line.charAt(0) == '#') continue;
                String[] x = line.split("\t");
                if (x.length < 2) continue;
                int f = parse(x[1], 0, x[1].length());
                if (f <= 0) continue;
                String r = x.length > 2 ? x[2].trim() : "b";
                byte m = (byte) (r.startsWith("e") ? EAST : r.startsWith("w") ? WEST : EAST | WEST);
                String[] ws = Norm.norm(x[0].trim()).trim().split(" +");
                for (int i = 0; i < ws.length; i++) {
                    String w = ws[i];
                    if (w.isEmpty()) continue;
                    // a word met only inside phrases still counts as Libyan, a little lower than the phrase
                    int wf = ws.length == 1 ? f : Math.max(1, f / 3);
                    B b = map.get(w);
                    if (b == null) map.put(w, b = new B(w));
                    b.ly = Math.max(b.ly, wf);
                    b.reg |= m;
                    if (ws.length == 1) b.reg |= SOLO;
                    lyLoose.add(Norm.fold(w));
                    int wt = Math.max(1, f / 10000);
                    if (i > 0) addNext(nx, Norm.fold(ws[i - 1]), w, wt, m);
                    if (i > 1) addNext(nx2, Norm.fold(ws[i - 2]) + " " + Norm.fold(ws[i - 1]), w, wt, m);
                }
            }
        }
        B[] all = map.values().toArray(new B[0]);
        String[] keys = new String[all.length];
        Integer[] o = new Integer[all.length];
        for (int i = 0; i < all.length; i++) {
            String k = Norm.fold(all[i].w);
            keys[i] = k.equals(all[i].w) ? all[i].w : k;
            o[i] = i;
        }
        Arrays.sort(o, (a, b) -> {
            int c = keys[a].compareTo(keys[b]);
            return c != 0 ? c : all[a].w.compareTo(all[b].w);
        });
        int n = all.length;
        String[] key = new String[n], word = new String[n];
        int[] gen = new int[n], ly = new int[n];
        byte[] reg = new byte[n];
        for (int i = 0; i < n; i++) {
            B b = all[o[i]];
            key[i] = keys[o[i]]; word[i] = b.w; gen[i] = b.gen; ly[i] = b.ly; reg[i] = b.reg;
        }
        return new Lex(key, word, gen, ly, reg, lyLoose, freeze(nx), freeze(nx2));
    }

    private static int parse(String s, int from, int to) {
        long v = 0;
        boolean any = false;
        for (int i = from; i < to; i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') { v = v * 10 + (c - '0'); any = true; if (v > Integer.MAX_VALUE) return Integer.MAX_VALUE; }
            else if (any) break;
            else if (c != ' ') return 0;
        }
        return any ? (int) v : 0;
    }

    private static void addNext(HashMap<String, HashMap<String, NB>> m, String prev, String w, int wt, byte reg) {
        NB nb = m.computeIfAbsent(prev, k -> new HashMap<>()).computeIfAbsent(w, k -> new NB());
        nb.weight = Math.max(nb.weight, wt);
        nb.reg |= reg;
    }

    private static Map<String, Next[]> freeze(HashMap<String, HashMap<String, NB>> m) {
        HashMap<String, Next[]> out = new HashMap<>(m.size() * 2);
        for (Map.Entry<String, HashMap<String, NB>> e : m.entrySet()) {
            List<Next> l = new ArrayList<>();
            for (Map.Entry<String, NB> x : e.getValue().entrySet()) l.add(new Next(x.getKey(), x.getValue().weight, x.getValue().reg));
            l.sort((a, b) -> a.weight != b.weight ? Integer.compare(b.weight, a.weight) : a.word.compareTo(b.word));
            out.put(e.getKey(), l.toArray(new Next[0]));
        }
        return out;
    }

    // ---------------------------------------------------------------- lookups
    /** First index whose key is ≥ p. */
    int lower(String p) {
        int lo = 0, hi = key.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (key[mid].compareTo(p) < 0) lo = mid + 1; else hi = mid;
        }
        return lo;
    }

    /** True when some word starts with loose prefix p (p itself excluded when strict). */
    boolean hasPrefix(String p, boolean strict) {
        int i = lower(p);
        while (i < key.length && key[i].startsWith(p)) {
            if (!strict || key[i].length() > p.length()) return true;
            i++;
        }
        return false;
    }

    /** Index of the exact normed word, or -1. */
    int find(String normed) {
        int i = Arrays.binarySearch(exact, normed);
        return i >= 0 ? exactIdx[i] : -1;
    }

    /** True when a word with this loose form is in the list (any spelling of hamza / ة / ى). */
    boolean hasLoose(String loose) {
        int i = lower(loose);
        return i < key.length && key[i].equals(loose);
    }

    /** A Libyan word of dict_ly (any region, switched on or not; any hamza/ة/ى spelling). */
    boolean isLibyan(String loose) { return lyLoose.contains(loose); }

    /** The frequency suggestions use for entry i with the Libyan regions in mask switched on, or -1 when it is hidden.
     *  A Libyan word whose regions are all off is hidden, except a «b» (both) word that the general list also has, and an e/w word
     *  that the general list has as an ordinary word (below {@link #BOOSTED}: place names, plain Arabic). */
    int freq(int i, int mask) {
        int r = reg[i] & (EAST | WEST);
        if (r == 0) return gen[i];
        if ((r & mask) != 0) return Math.max(gen[i], ly[i]);
        if (gen[i] <= 0) return -1;
        if (r == (EAST | WEST)) return gen[i];
        return gen[i] < BOOSTED ? gen[i] : -1;
    }

    /** Frequency of a normed word for suggestions (0 = unknown or hidden). */
    int freqOf(String normed, int mask) {
        int i = find(normed);
        return i < 0 ? 0 : Math.max(0, freq(i, mask));
    }

    /** Libyan next words after prev (loose), or after "prev2 prev" when prev2 is given. */
    Next[] next(String prevLoose) { return next.get(prevLoose); }

    Next[] next2(String prev2Loose, String prevLoose) { return next2.get(prev2Loose + " " + prevLoose); }
}
