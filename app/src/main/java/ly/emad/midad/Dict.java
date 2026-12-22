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
    private String[] words = new String[0];
    private int[] freq = new int[0];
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
        d.words = new String[rows.size()];
        d.freq = new int[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            d.words[i] = rows.get(i)[0];
            try { d.freq[i] = (int) Math.min(Integer.MAX_VALUE, Long.parseLong(rows.get(i)[1].trim())); } catch (Exception e) { d.freq[i] = 1; }
        }
        return d;
    }

    public int size() { return words.length; }
    public String word(int i) { return words[i]; }
    public int freq(int i) { return freq[i]; }
    /** Index of the first word >= p. */
    public int lowerBound(String p) { return lower(p); }
    /** Number of dictionary words that start with p (cheap, two binary searches). */
    public int prefixCount(String p) { return lower(p + '\uffff') - lower(p); }
    public java.util.Set<Map.Entry<String, Integer>> userWords() { return user.entrySet(); }
    /** Frequency of an exact word (0 when unknown); learned words count high. */
    public int frequency(String w) {
        String n = norm(w);
        int k = Arrays.binarySearch(words, n);
        int f = k >= 0 ? freq[k] : 0;
        Integer u = user.get(n);
        if (u != null) f = Math.max(f, 50000 * u);
        return f;
    }

    public boolean contains(String w) { return Arrays.binarySearch(words, norm(w)) >= 0 || user.containsKey(norm(w)); }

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
        Map<String, Double> score = new HashMap<>();
        Map<String, Integer> after = prev == null ? null : next.get(norm(prev));
        if (p.isEmpty()) {
            // بدون بادئة: توقع الكلمة التالية فقط
            if (after != null) for (Map.Entry<String, Integer> e : after.entrySet()) score.put(e.getKey(), 1e9 * e.getValue());
            return top(score, n, null);
        }
        int lo = lower(p);
        int max = 0;
        for (int i = lo; i < words.length && words[i].startsWith(p) && max < 4000; i++, max++)
            score.merge(words[i], (double) freq[i], Math::max);
        // مطابقة بدون همزات (اسم/إسم)
        String lp = loose(p);
        {
            java.util.Set<String> vars = new java.util.LinkedHashSet<>(java.util.Arrays.asList(lp, lp.replaceFirst("^ا", "أ"), lp.replaceFirst("^ا", "إ"), lp.replaceFirst("^ا", "آ")));
            vars.remove(p);
            for (String v : vars) {
                int l2 = lower(v);
                int m2 = 0;
                for (int i = l2; i < words.length && words[i].startsWith(v) && m2 < 2000; i++, m2++) score.merge(words[i], freq[i] * 0.8, Math::max);
            }
        }
        for (Map.Entry<String, Integer> e : user.entrySet())
            if (e.getKey().startsWith(p) || loose(e.getKey()).startsWith(lp)) score.merge(e.getKey(), 5e5 * e.getValue(), Double::sum);
        if (after != null) for (Map.Entry<String, Integer> e : after.entrySet())
            if (e.getKey().startsWith(p)) score.merge(e.getKey(), 5e7 * e.getValue(), Double::sum);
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

    private int lower(String p) {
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
        for (String c : cands) {
            int k = Arrays.binarySearch(words, c);
            if (k >= 0 && freq[k] > bestF) { bestF = freq[k]; best = c; }
        }
        if (own > 0) return own < 300 && bestF >= 1500 && bestF > own * 40L ? best : null; // a rare spelling of a very common word («teh» → «the»)
        return bestF >= 1500 ? best : null;
    }

    void learn(String word, String prev) {
        String w = norm(word);
        if (w.length() < 2 || w.matches(".*\\d.*")) return;
        user.merge(w, 1, Integer::sum);
        if (prev != null && !prev.isEmpty()) next.computeIfAbsent(norm(prev), k -> new HashMap<>()).merge(w, 1, Integer::sum);
    }
}
