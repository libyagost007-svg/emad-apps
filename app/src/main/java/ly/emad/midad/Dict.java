package ly.emad.midad;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * قاموس الاقتراحات: كلمات مرتبة أبجدياً مع تكرارها، بحث بالبادئة، وكلمات المستخدم وتتابعها (الكلمة التالية).
 * جافا خالصة قابلة للاختبار بدون أندرويد.
 */
public final class Dict {
    /** The searchable word list (bundled + dialect words that are switched on), swapped whole so readers never see a half-built list. */
    private static final class Arr {
        final String[] words; final int[] freq;
        Arr(String[] w, int[] f) { words = w; freq = f; }
    }
    private volatile Arr arr = new Arr(new String[0], new int[0]);
    /** The bundled list alone (dict_ar / dict_en), kept to rebuild arr when the dialect toggles change. */
    private Arr base = arr;
    /** Libyan dialect words (dict_ly.txt): word ← {frequency, regions}, regions EAST|WEST. */
    final Map<String, int[]> dialect = new HashMap<>();
    /** Dialect word pairs from the phrases of dict_ly.txt (يعطيك ← الصحة): prev ← (next ← {weight, regions}). */
    final Map<String, Map<String, int[]>> dialectNext = new HashMap<>();
    public static final int EAST = 1, WEST = 2;
    private int dialectMask;
    /** Words auto-correct never touches («كلمات ما يلمسهاش»), normalised. */
    final java.util.Set<String> keep = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    /** Learned picks: loose 2-letter (or longer typed) prefix ← (word ← times he picked it from the bar). */
    final Map<String, Map<String, Integer>> picks = new java.util.concurrent.ConcurrentHashMap<>();
    /** Pref prefix_learn: a picked word comes first next time for the same first letters. */
    volatile boolean pickFirst = true;
    /** كلمات تعلّمها من المستخدم: الكلمة ← عدد مرات الاستعمال. */
    final Map<String, Integer> user = new HashMap<>();
    /** الكلمة السابقة ← (الكلمة التالية ← العدد). */
    final Map<String, Map<String, Integer>> next = new HashMap<>();

    public static Dict load(Reader r) throws IOException {
        Dict d = new Dict();
        List<String[]> rows = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(r)) {
            String line;
            while ((line = br.readLine()) != null) {
                int t = line.indexOf('\t');
                if (t <= 0) continue;
                if (line.indexOf('\u0640') >= 0) continue; // tatweel variants are noise
                rows.add(new String[]{line.substring(0, t), line.substring(t + 1)});
            }
        }
        rows.sort(Comparator.comparing(a -> a[0]));
        String[] words = new String[rows.size()];
        int[] freq = new int[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            words[i] = rows.get(i)[0];
            try { freq[i] = (int) Math.min(Integer.MAX_VALUE, Long.parseLong(rows.get(i)[1].trim())); } catch (Exception e) { freq[i] = 1; }
        }
        d.arr = d.base = new Arr(words, freq);
        return d;
    }

    // ---------------------------------------------------------------- Libyan dialect words
    /**
     * Reads dict_ly.txt: «word TAB frequency TAB e|w|b» (e = east/Benghazi, w = west/Tripoli, b = both); a «word» with spaces is a
     * common phrase: its words are added and each word pair is remembered for next-word prediction. Lines starting with # are notes.
     * Call {@link #setDialects} after it to put the words into the search list.
     */
    public void loadDialect(Reader r) throws IOException {
        try (BufferedReader br = new BufferedReader(r)) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.isEmpty() || line.charAt(0) == '#') continue;
                String[] x = line.split("\t");
                if (x.length < 2) continue;
                int f;
                try { f = Integer.parseInt(x[1].trim()); } catch (NumberFormatException e) { continue; }
                String reg = x.length > 2 ? x[2].trim() : "b";
                int m = reg.startsWith("e") ? EAST : reg.startsWith("w") ? WEST : EAST | WEST;
                String[] ws = norm(x[0].trim()).split(" +");
                for (int i = 0; i < ws.length; i++) {
                    String w = ws[i];
                    if (w.isEmpty()) continue;
                    // a word met only inside phrases still counts, a little less than the phrase
                    int wf = ws.length == 1 ? f : f / 3;
                    int[] cur = dialect.get(w);
                    if (cur == null) dialect.put(w, new int[]{wf, m});
                    else { cur[0] = Math.max(cur[0], wf); cur[1] |= m; }
                    if (i > 0) {
                        Map<String, int[]> nx = dialectNext.computeIfAbsent(ws[i - 1], k -> new HashMap<>());
                        int[] c = nx.get(w);
                        int wt = Math.max(1, f / 10000);
                        if (c == null) nx.put(w, new int[]{wt, m});
                        else { c[0] = Math.max(c[0], wt); c[1] |= m; }
                    }
                }
            }
        }
    }

    /** Puts the dialect words of the chosen regions (EAST, WEST or both) into the search list; 0 leaves the bundled list alone. */
    public synchronized void setDialects(int mask) {
        dialectMask = mask;
        Arr b = base;
        java.util.TreeMap<String, Integer> add = new java.util.TreeMap<>();
        for (Map.Entry<String, int[]> e : dialect.entrySet()) if ((e.getValue()[1] & mask) != 0) add.put(e.getKey(), e.getValue()[0]);
        if (add.isEmpty()) { arr = b; return; }
        String[] w = new String[b.words.length + add.size()];
        int[] f = new int[w.length];
        int i = 0, n = 0;
        java.util.Iterator<Map.Entry<String, Integer>> it = add.entrySet().iterator();
        Map.Entry<String, Integer> e = it.hasNext() ? it.next() : null;
        while (i < b.words.length || e != null) {
            int c = e == null ? -1 : i >= b.words.length ? 1 : b.words[i].compareTo(e.getKey());
            if (c < 0) { w[n] = b.words[i]; f[n++] = b.freq[i++]; }
            else if (c > 0) { w[n] = e.getKey(); f[n++] = e.getValue(); e = it.hasNext() ? it.next() : null; }
            else { w[n] = b.words[i]; f[n++] = Math.max(b.freq[i++], e.getValue()); e = it.hasNext() ? it.next() : null; }
        }
        arr = new Arr(Arrays.copyOf(w, n), Arrays.copyOf(f, n));
    }

    public int dialectMask() { return dialectMask; }

    /** True for a Libyan word of the list (any region, switched on or not). */
    public boolean isDialect(String w) { return dialect.containsKey(norm(w)); }

    /**
     * Words auto-correct must leave as typed: Libyan words (any region), words he learned or added, and «كلمات ما يلمسهاش».
     * Never turns a dialect word into Standard Arabic.
     */
    public boolean keepAsTyped(String w) {
        String n = norm(w);
        return dialect.containsKey(n) || user.containsKey(n) || keep.contains(n) || keep.contains(loose(n));
    }

    public void setKeep(java.util.Collection<String> ws) {
        synchronized (keep) {
            keep.clear();
            for (String w : ws) { String n = norm(w.trim()); if (!n.isEmpty()) keep.add(n); }
        }
    }

    // ---------------------------------------------------------------- learning picks from the first letters
    /** Keys a pick is stored under: the word's first two letters, and the longer prefix he had typed (loose spelling). */
    public static List<String> pickKeys(String typed, String word) {
        List<String> l = new ArrayList<>();
        String w = loose(word), t = loose(typed == null ? "" : typed);
        if (w.length() < 3) return l; // a two-letter word already shows first for its two letters
        l.add(w.substring(0, 2));
        if (t.length() > 2 && t.length() < w.length() && w.startsWith(t)) l.add(t);
        return l;
    }

    /** He tapped word in the bar while typed was being written. */
    public void pick(String typed, String word) {
        String w = norm(word);
        for (String k : pickKeys(typed, word)) picks.computeIfAbsent(k, x -> new java.util.concurrent.ConcurrentHashMap<>()).merge(w, 1, Integer::sum);
    }

    /** Forgets every pick of word; true when there was one. */
    public boolean unpick(String word) {
        String w = norm(word);
        boolean any = false;
        for (Map<String, Integer> m : picks.values()) any |= m.remove(w) != null;
        return any;
    }

    /** How many times word was picked for the prefix (0 = never), for tests and the bar. */
    public int picked(String prefix, String word) {
        String p = loose(prefix), w = norm(word);
        int n = 0;
        if (p.length() >= 2) {
            Map<String, Integer> m = picks.get(p.substring(0, 2));
            if (m != null && m.containsKey(w) && loose(w).startsWith(p)) n += m.get(w);
            if (p.length() > 2) { m = picks.get(p); if (m != null && m.containsKey(w)) n += m.get(w); }
        }
        return n;
    }

    public int size() { return arr.words.length; }
    public String word(int i) { return arr.words[i]; }
    public int freq(int i) { return arr.freq[i]; }
    /** Index of the first word >= p. */
    public int lowerBound(String p) { return lower(p); }
    /** Number of dictionary words that start with p (cheap, two binary searches). */
    public int prefixCount(String p) { return lower(p + '\uffff') - lower(p); }
    public java.util.Set<Map.Entry<String, Integer>> userWords() { return user.entrySet(); }
    /** Frequency of an exact word (0 when unknown); learned words count high. */
    public int frequency(String w) {
        String n = norm(w);
        Arr a = arr;
        int k = Arrays.binarySearch(a.words, n);
        int f = k >= 0 ? a.freq[k] : 0;
        Integer u = user.get(n);
        if (u != null) f = Math.max(f, 50000 * u);
        return f;
    }

    public boolean contains(String w) { return Arrays.binarySearch(arr.words, norm(w)) >= 0 || user.containsKey(norm(w)); }

    /** توحيد بسيط: أحرف صغيرة للإنجليزي، وإزالة التشكيل والتطويل للعربي. */
    public static String norm(String w) {
        if (w == null) return "";
        StringBuilder b = new StringBuilder(w.length());
        for (int i = 0; i < w.length(); i++) {
            char c = w.charAt(i);
            if ((c >= '\u064B' && c <= '\u0652') || c == '\u0640') continue;
            b.append(c);
        }
        return b.toString().toLowerCase(Locale.ROOT);
    }

    /** يحذف الهمزات حتى «اسم» تطابق «إسم» عند البحث. */
    public static String loose(String w) {
        return norm(w).replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا').replace('ى', 'ي').replace('ة', 'ه');
    }

    /** أفضل n اقتراحات للبادئة، مع أولوية لكلمات المستخدم والكلمة التالية بعد prev. */
    public List<String> suggest(String prefix, String prev, int n) {
        String p = norm(prefix);
        Arr a = arr;
        String[] words = a.words;
        int[] freq = a.freq;
        Map<String, Double> score = new HashMap<>();
        Map<String, Integer> after = prev == null ? null : next.get(norm(prev));
        Map<String, int[]> lyAfter = prev == null || dialectMask == 0 ? null : dialectNext.get(norm(prev));
        if (p.isEmpty()) {
            // بدون بادئة: توقع الكلمة التالية فقط
            if (after != null) for (Map.Entry<String, Integer> e : after.entrySet()) score.put(e.getKey(), 1e9 * e.getValue());
            if (lyAfter != null) for (Map.Entry<String, int[]> e : lyAfter.entrySet())
                if ((e.getValue()[1] & dialectMask) != 0) score.merge(e.getKey(), 1e8 * e.getValue()[0], Double::sum);
            return top(score, n, null);
        }
        int lo = lower(words, p);
        int max = 0;
        for (int i = lo; i < words.length && words[i].startsWith(p) && max < 4000; i++, max++)
            score.merge(words[i], (double) freq[i], Math::max);
        // مطابقة بدون همزات (اسم/إسم)
        String lp = loose(p);
        {
            java.util.Set<String> vars = new java.util.LinkedHashSet<>(java.util.Arrays.asList(lp, lp.replaceFirst("^ا", "أ"), lp.replaceFirst("^ا", "إ"), lp.replaceFirst("^ا", "آ")));
            vars.remove(p);
            for (String v : vars) {
                int l2 = lower(words, v);
                int m2 = 0;
                for (int i = l2; i < words.length && words[i].startsWith(v) && m2 < 2000; i++, m2++) score.merge(words[i], freq[i] * 0.8, Math::max);
            }
        }
        for (Map.Entry<String, Integer> e : user.entrySet())
            if (e.getKey().startsWith(p) || loose(e.getKey()).startsWith(lp)) score.merge(e.getKey(), 5e5 * e.getValue(), Double::sum);
        if (after != null) for (Map.Entry<String, Integer> e : after.entrySet())
            if (e.getKey().startsWith(p)) score.merge(e.getKey(), 5e7 * e.getValue(), Double::sum);
        if (lyAfter != null) for (Map.Entry<String, int[]> e : lyAfter.entrySet())
            if ((e.getValue()[1] & dialectMask) != 0 && e.getKey().startsWith(p)) score.merge(e.getKey(), 2e6 * e.getValue()[0], Double::sum);
        // what he picked before for these first letters comes first, the more picks the stronger
        if (pickFirst && lp.length() >= 2) {
            Map<String, Integer> m2 = picks.get(lp.substring(0, 2));
            if (m2 != null) for (Map.Entry<String, Integer> e : m2.entrySet())
                if (loose(e.getKey()).startsWith(lp)) score.merge(e.getKey(), 1e12 * (1 + e.getValue()), Double::sum);
            Map<String, Integer> mp = lp.length() > 2 ? picks.get(lp) : null;
            if (mp != null) for (Map.Entry<String, Integer> e : mp.entrySet())
                if (loose(e.getKey()).startsWith(lp)) score.merge(e.getKey(), 2e12 * (1 + e.getValue()), Double::sum);
        }
        return top(score, n, p);
    }

    private static List<String> top(Map<String, Double> score, int n, String typed) {
        List<Map.Entry<String, Double>> l = new ArrayList<>(score.entrySet());
        l.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Double> e : l) {
            if (out.size() >= n) break;
            out.add(e.getKey());
        }
        return out;
    }

    private int lower(String p) { return lower(arr.words, p); }

    private static int lower(String[] words, String p) {
        int lo = 0, hi = words.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (words[mid].compareTo(p) < 0) lo = mid + 1; else hi = mid;
        }
        return lo;
    }

    /** تصحيح إنجليزي محافظ: كلمة غير معروفة بحرف واحد مختلف عن كلمة شائعة جداً. */
    public String correction(String typed) {
        String t = norm(typed);
        if (t.length() < 3 || !t.matches("[a-z']+") || user.containsKey(t)) return null;
        int own = contains(t) ? frequency(t) : 0;
        String best = null; int bestF = 0;
        char[] abc = "abcdefghijklmnopqrstuvwxyz".toCharArray();
        List<String> cands = new ArrayList<>();
        for (int i = 0; i < t.length(); i++) {
            cands.add(t.substring(0, i) + t.substring(i + 1)); // حذف
            for (char c : abc) cands.add(t.substring(0, i) + c + t.substring(i + 1)); // استبدال
            if (i + 1 < t.length()) cands.add(t.substring(0, i) + t.charAt(i + 1) + t.charAt(i) + t.substring(i + 2)); // تبديل
        }
        for (int i = 0; i <= t.length(); i++) for (char c : abc) cands.add(t.substring(0, i) + c + t.substring(i)); // إضافة
        Arr a = arr;
        for (String c : cands) {
            int k = Arrays.binarySearch(a.words, c);
            if (k >= 0 && a.freq[k] > bestF) { bestF = a.freq[k]; best = c; }
        }
        if (own > 0) return own < 300 && bestF >= 1500 && bestF > own * 40L ? best : null; // a rare spelling of a very common word («teh» → «the»)
        return bestF >= 1500 ? best : null;
    }

    // ---------------------------------------------------------------- Arabic typo fix
    /** Rows of the Arabic layouts we ship (Gboard / Samsung and the classic PC order), for «a neighbouring key was hit». */
    private static final String[] AR_ROWS = {
            "ضصقفغعهخحج", "شسيبلاتنمك", "ظطذدزروةث",          // Gboard order (his screenshot)
            "ضصثقفغعهخحجد", "شسيبلاتنمكط", "ئءؤرلىةوزظ",       // classic PC order
    };
    private static final Map<Character, String> NEAR = new HashMap<>();
    static {
        for (int r = 0; r < AR_ROWS.length; r++) {
            String row = AR_ROWS[r];
            String below = (r % 3) < 2 ? AR_ROWS[r + 1] : null, above = (r % 3) > 0 ? AR_ROWS[r - 1] : null;
            for (int i = 0; i < row.length(); i++) {
                StringBuilder b = new StringBuilder(NEAR.getOrDefault(row.charAt(i), ""));
                if (i > 0) b.append(row.charAt(i - 1));
                if (i + 1 < row.length()) b.append(row.charAt(i + 1));
                for (String o : new String[]{below, above}) if (o != null) for (int j = Math.max(0, i - 1); j <= Math.min(o.length() - 1, i + 1); j++) b.append(o.charAt(j));
                NEAR.put(row.charAt(i), b.toString());
            }
        }
    }
    private static final String AR_LETTERS = "ابتثجحخدذرزسشصضطظعغفقكلمنهويىةءأإآؤئ";

    static boolean arabicWord(String t) {
        for (int i = 0; i < t.length(); i++) if (AR_LETTERS.indexOf(t.charAt(i)) < 0) return false;
        return !t.isEmpty();
    }

    /**
     * Arabic typo fix for auto-correct: one swapped pair (صرا → صار), one neighbouring key (للفرغ → للفرع), one extra or one missing
     * letter, towards a clearly more common word. Never touches a Libyan word, a learned or added word, or «كلمات ما يلمسهاش».
     * Returns null when unsure. «لل/ال/و/ب/ف» in front are kept and the rest is checked as «ال…».
     */
    public String correctionAr(String typed) {
        String t = norm(typed);
        if (t.length() < 3 || !arabicWord(t) || contains(t) || keepAsTyped(t)) return null;
        // «و / ب / ف / لل» in front of a known word is a right word (وقلتله stays وقلتله)
        for (String pre : new String[]{"و", "ب", "ف", "ل", "لل", "ول", "وب", "وال", "بال", "فال"}) {
            if (!t.startsWith(pre) || t.length() - pre.length() < 2) continue;
            String r = t.substring(pre.length());
            if (contains(r) || keepAsTyped(r) || (pre.endsWith("ال") && (contains("ال" + r) || keepAsTyped("ال" + r)))) return null;
        }
        if (t.startsWith("لل") && (contains("ال" + t.substring(2)) || keepAsTyped("ال" + t.substring(2)))) return null;
        // only the hamza / taa / alef maqsura differ from a known word: that is the hamza checker's job, not a typo (نبى, الصحه)
        for (String v : spellings(t)) if (contains(v) || keepAsTyped(v)) return null;
        String c = fixAr(t);
        if (c != null) return c;
        // clitics: للفرغ → (الفرغ → الفرع) → للفرع ; والفرغ → والفرع
        if (t.startsWith("لل") && t.length() > 4) {
            String r = "ال" + t.substring(2);
            if (!contains(r) && !keepAsTyped(r)) { String f = fixAr(r); if (f != null && f.startsWith("ال")) return "لل" + f.substring(2); }
        }
        for (String pre : new String[]{"وال", "بال", "فال", "كال", "و", "ب", "ف"}) {
            if (!t.startsWith(pre) || t.length() - pre.length() < 3) continue;
            String r = pre.length() == 3 ? t.substring(1) : t.substring(pre.length());
            String f = fixAr(r);
            if (f != null) return t.substring(0, pre.length() == 3 ? 1 : pre.length()) + f;
        }
        return null;
    }

    /** The same word with ى/ي, ه/ة at the end and ا/أ/إ/آ at the start swapped. */
    static java.util.Set<String> spellings(String t) {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        out.add(t);
        int L = t.length();
        char last = t.charAt(L - 1);
        String body = t.substring(0, L - 1);
        if (last == 'ى') out.add(body + 'ي');
        if (last == 'ي') out.add(body + 'ى');
        if (last == 'ه') out.add(body + 'ة');
        if (last == 'ة') out.add(body + 'ه');
        for (String w : new ArrayList<>(out)) {
            char f = w.charAt(0);
            if ("اأإآ".indexOf(f) >= 0) for (char r : "اأإآ".toCharArray()) out.add(r + w.substring(1));
            if (w.startsWith("ال") && w.length() > 2 && "اأإآ".indexOf(w.charAt(2)) >= 0)
                for (char r : "اأإآ".toCharArray()) out.add("ال" + r + w.substring(3));
        }
        out.remove(t);
        return out;
    }

    private String fixAr(String t) {
        Arr a = arr;
        Map<String, Double> sc = new HashMap<>();
        int L = t.length();
        for (int i = 0; i + 1 < L; i++) // swapped pair
            if (t.charAt(i) != t.charAt(i + 1)) cand(a, sc, t.substring(0, i) + t.charAt(i + 1) + t.charAt(i) + t.substring(i + 2), 1.0);
        for (int i = 0; i < L; i++) {
            String near = NEAR.getOrDefault(t.charAt(i), "");
            for (int k = 0; k < near.length(); k++) cand(a, sc, t.substring(0, i) + near.charAt(k) + t.substring(i + 1), 0.45); // neighbour key (a swapped pair is the likelier slip)
            if (L > 3 && !(i == 0 && "وبفل".indexOf(t.charAt(0)) >= 0))
                cand(a, sc, t.substring(0, i) + t.substring(i + 1), i > 0 && t.charAt(i) == t.charAt(i - 1) ? 0.9 : 0.4); // extra letter
        }
        if (L >= 4) for (int i = 1; i < L; i++) for (int k = 0; k < AR_LETTERS.length(); k++) // missing letter (not at the start)
            cand(a, sc, t.substring(0, i) + AR_LETTERS.charAt(k) + t.substring(i), 0.3);
        String best = null, second = null; double b1 = 0, b2 = 0;
        for (Map.Entry<String, Double> e : sc.entrySet()) {
            double v = e.getValue();
            if (v > b1) { second = best; b2 = b1; best = e.getKey(); b1 = v; }
            else if (v > b2) { second = e.getKey(); b2 = v; }
        }
        if (best == null || b1 < 300) return null;
        if (second != null && b1 < b2 * 2.0) return null; // two likely words: leave it to him
        if (best.endsWith("ه") && t.endsWith("ة")) return null; // never «ة» → «ه»
        String taa = best.endsWith("ه") ? best.substring(0, best.length() - 1) + "ة" : null;
        if (taa != null && Arrays.binarySearch(a.words, taa) >= 0) return taa; // المشكلع → المشكلة, not المشكله
        return best;
    }

    private static void cand(Arr a, Map<String, Double> sc, String c, double w) {
        int k = Arrays.binarySearch(a.words, c);
        if (k >= 0) sc.merge(c, a.freq[k] * w, Math::max);
    }

    void learn(String word, String prev) {
        String w = norm(word);
        if (w.length() < 2 || w.matches(".*\\d.*")) return;
        user.merge(w, 1, Integer::sum);
        if (prev != null && !prev.isEmpty()) next.computeIfAbsent(norm(prev), k -> new HashMap<>()).merge(w, 1, Integer::sum);
    }
}
