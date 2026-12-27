package ly.emad.midad.text;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;

/** What he taught the keyboard (pure Java; every method is synchronized, the saver serializes it on a background thread):
 *  <ul>
 *  <li>picks: a word he tapped in the bar, kept under its first two letters and under the longer prefix he had typed;</li>
 *  <li>user words: words he typed himself (space after them) or picked;</li>
 *  <li>pairs: the word that followed another one (next-word prediction);</li>
 *  <li>rejected: words whose autocorrect he undid before 3.1.16 — no correction is offered for them;</li>
 *  <li>doubt (3.1.16): words he left once that look like a slip of a common word; the second time they become his words.</li>
 *  </ul>
 *  Keys are {@link Norm#loose loose} forms; the shown word is the normed form he used last. Saved as learn.json. */
final class Learn {
    static final class W {
        String word;
        int count;
        long seq;
        W(String word, int count, long seq) { this.word = word; this.count = count; this.seq = seq; }
    }

    static final int MAX_USER = 4000, MAX_KEYS = 3000, MAX_PER_KEY = 12;

    private long seq;
    private final TreeMap<String, W> user = new TreeMap<>();
    private final HashMap<String, HashMap<String, W>> picks = new HashMap<>();
    private final HashMap<String, HashMap<String, W>> pairs = new HashMap<>();
    private final HashSet<String> rejected = new HashSet<>();
    static final int MAX_DOUBT = 300;
    private final java.util.LinkedHashSet<String> doubt = new java.util.LinkedHashSet<>();

    // ---------------------------------------------------------------- learning
    synchronized void typed(String normed) {
        String k = Norm.fold(normed);
        W w = user.get(k);
        if (w == null) user.put(k, new W(normed, 1, ++seq));
        else { w.word = normed; w.count++; w.seq = ++seq; }
        if (user.size() > MAX_USER + MAX_USER / 8) prune(user, MAX_USER);
    }

    /** Remembers word under each key (the first two letters, the longer typed prefix): more picks = stronger, newest wins ties. */
    synchronized void pick(List<String> keys, String normed) {
        String wk = Norm.fold(normed);
        for (String key : keys) {
            HashMap<String, W> m = picks.computeIfAbsent(key, x -> new HashMap<>());
            bump(m, wk, normed);
        }
        if (picks.size() > MAX_KEYS + MAX_KEYS / 8) pruneKeys(picks, MAX_KEYS);
    }

    synchronized void pair(String prevNormed, String normed) {
        HashMap<String, W> m = pairs.computeIfAbsent(Norm.fold(prevNormed), x -> new HashMap<>());
        bump(m, Norm.fold(normed), normed);
        if (pairs.size() > MAX_KEYS + MAX_KEYS / 8) pruneKeys(pairs, MAX_KEYS);
    }

    /** A word that looks like a slip was left as typed. True the first time (it waits), false the second (it is his word). */
    synchronized boolean firstDoubt(String loose) {
        if (doubt.remove(loose)) return false;
        doubt.add(loose);
        if (doubt.size() > MAX_DOUBT) { Iterator<String> it = doubt.iterator(); it.next(); it.remove(); }
        return true;
    }

    /** He took the right spelling instead: the slip isn't his word. */
    synchronized void undoubt(String loose) { doubt.remove(loose); }

    /** 3.1.3: he took a word out (long press in the bar): gone from his words, picks and pairs; it comes back only if he
     *  types it again. */
    synchronized void forget(String normed) {
        String k = Norm.fold(normed);
        user.remove(k);
        doubt.remove(k);
        for (HashMap<String, W> m : picks.values()) m.remove(k);
        picks.values().removeIf(HashMap::isEmpty);
        pairs.remove(k);
        for (HashMap<String, W> m : pairs.values()) m.remove(k);
        pairs.values().removeIf(HashMap::isEmpty);
    }

    /** 3.1.3 (his words «مجرد نكتب اول حرف يطلعلي الكلمة»): his own words starting with the loose prefix, from one letter,
     *  newest first, more uses first on a tie. */
    synchronized List<W> recent(String loose, int n) {
        List<W> out = new ArrayList<>();
        if (loose == null || loose.isEmpty()) return out;
        for (W w : user.subMap(loose, loose + '\uffff').values()) out.add(new W(w.word, w.count, w.seq));
        out.sort((a, b) -> a.seq != b.seq ? Long.compare(b.seq, a.seq) : Integer.compare(b.count, a.count));
        return out.size() > n ? new ArrayList<>(out.subList(0, n)) : out;
    }

    private void bump(HashMap<String, W> m, String k, String normed) {
        W w = m.get(k);
        if (w == null) m.put(k, new W(normed, 1, ++seq));
        else { w.word = normed; w.count++; w.seq = ++seq; }
        if (m.size() > MAX_PER_KEY) prune(m, MAX_PER_KEY);
    }

    /** Keeps the n strongest (count, then newest). */
    private static void prune(Map<String, W> m, int n) {
        List<Map.Entry<String, W>> l = new ArrayList<>(m.entrySet());
        l.sort((a, b) -> stronger(b.getValue(), a.getValue()));
        for (int i = n; i < l.size(); i++) m.remove(l.get(i).getKey());
    }

    /** Keeps the n keys used most recently. */
    private static void pruneKeys(HashMap<String, HashMap<String, W>> m, int n) {
        List<Map.Entry<String, HashMap<String, W>>> l = new ArrayList<>(m.entrySet());
        l.sort((a, b) -> Long.compare(newest(b.getValue()), newest(a.getValue())));
        for (int i = n; i < l.size(); i++) m.remove(l.get(i).getKey());
    }

    private static long newest(Map<String, W> m) {
        long s = 0;
        for (W w : m.values()) s = Math.max(s, w.seq);
        return s;
    }

    /** &gt; 0 when a is stronger than b: more uses, then the newer. */
    static int stronger(W a, W b) { return a.count != b.count ? Integer.compare(a.count, b.count) : Long.compare(a.seq, b.seq); }

    // ---------------------------------------------------------------- reading
    synchronized boolean isUserWord(String loose) { return user.containsKey(loose); }

    synchronized boolean isRejected(String loose) { return rejected.contains(loose); }

    synchronized boolean hasUserPrefix(String loose) {
        SortedMap<String, W> m = user.subMap(loose, loose + '\uffff');
        for (String k : m.keySet()) if (k.length() > loose.length()) return true;
        return false;
    }

    /** True when he picked this word (loose) for any prefix. */
    synchronized boolean isPicked(String loose) {
        if (loose.length() < 2) return false;
        HashMap<String, W> m = picks.get(loose.substring(0, 2));
        return m != null && m.containsKey(loose);
    }

    /** Words he picked before whose loose form starts with the typed loose prefix (2+ letters), strongest first: picks under
     *  the first two letters count once, picks under this exact longer prefix twice; the newest pick wins ties. */
    synchronized List<String> picksFor(String loose) {
        List<String> out = new ArrayList<>();
        if (loose.length() < 2) return out;
        HashMap<String, W> m2 = picks.get(loose.substring(0, 2));
        HashMap<String, W> mL = loose.length() > 2 ? picks.get(loose) : null;
        if (m2 == null && mL == null) return out;
        HashMap<String, W> sum = new HashMap<>();
        if (m2 != null) for (Map.Entry<String, W> e : m2.entrySet()) {
            if (!e.getKey().startsWith(loose)) continue;
            W w = e.getValue();
            sum.put(e.getKey(), new W(w.word, w.count, w.seq));
        }
        if (mL != null) for (Map.Entry<String, W> e : mL.entrySet()) {
            if (!e.getKey().startsWith(loose)) continue;
            W w = e.getValue(), s = sum.get(e.getKey());
            if (s == null) sum.put(e.getKey(), new W(w.word, 2 * w.count, w.seq));
            else { s.count += 2 * w.count; s.seq = Math.max(s.seq, w.seq); }
        }
        List<W> l = new ArrayList<>(sum.values());
        l.sort((a, b) -> stronger(b, a));
        for (W w : l) out.add(w.word);
        return out;
    }

    /** User words starting with the loose prefix: {normed word, count} (at most limit). */
    synchronized List<W> userWords(String loose, int limit) {
        List<W> out = new ArrayList<>();
        for (W w : user.subMap(loose, loose + '\uffff').values()) {
            out.add(new W(w.word, w.count, w.seq));
            if (out.size() >= limit) break;
        }
        return out;
    }

    /** Words that followed prev (loose), strongest first. */
    synchronized List<W> after(String prevLoose) {
        List<W> out = new ArrayList<>();
        HashMap<String, W> m = pairs.get(prevLoose);
        if (m == null) return out;
        for (W w : m.values()) out.add(new W(w.word, w.count, w.seq));
        out.sort((a, b) -> stronger(b, a));
        return out;
    }

    // ---------------------------------------------------------------- learn.json
    synchronized String toJson() {
        try {
            JSONObject o = new JSONObject();
            o.put("v", 1);
            o.put("seq", seq);
            JSONArray u = new JSONArray();
            for (W w : user.values()) u.put(row(w));
            o.put("user", u);
            o.put("picks", group(picks));
            o.put("pairs", group(pairs));
            JSONArray r = new JSONArray();
            for (String s : rejected) r.put(s);
            o.put("rejected", r);
            JSONArray d = new JSONArray();
            for (String s : doubt) d.put(s);
            o.put("doubt", d);
            return o.toString();
        } catch (Exception e) {
            return "{}";
        }
    }

    private static JSONArray row(W w) {
        JSONArray a = new JSONArray();
        a.put(w.word); a.put(w.count); a.put(w.seq);
        return a;
    }

    private static JSONObject group(HashMap<String, HashMap<String, W>> m) throws Exception {
        JSONObject o = new JSONObject();
        for (Map.Entry<String, HashMap<String, W>> e : m.entrySet()) {
            JSONArray a = new JSONArray();
            for (W w : e.getValue().values()) a.put(row(w));
            o.put(e.getKey(), a);
        }
        return o;
    }

    /** Adds what learn.json holds (used once at start; anything learned meanwhile is kept and counted on top). */
    synchronized void load(String json) {
        if (json == null || json.trim().isEmpty()) return;
        JSONObject o;
        try { o = new JSONObject(json); } catch (Exception e) { return; }
        long base = o.optLong("seq", 0);
        // what was learned before the file was read is newer than anything in it
        for (W w : user.values()) w.seq += base;
        for (HashMap<String, W> m : picks.values()) for (W w : m.values()) w.seq += base;
        for (HashMap<String, W> m : pairs.values()) for (W w : m.values()) w.seq += base;
        seq += base;
        JSONArray u = o.optJSONArray("user");
        if (u != null) for (int i = 0; i < u.length(); i++) {
            W w = parseRow(u.optJSONArray(i));
            if (w != null) merge(user, Norm.fold(w.word), w);
        }
        loadGroup(o.optJSONObject("picks"), picks);
        loadGroup(o.optJSONObject("pairs"), pairs);
        JSONArray r = o.optJSONArray("rejected");
        if (r != null) for (int i = 0; i < r.length(); i++) { String s = r.optString(i, ""); if (!s.isEmpty()) rejected.add(s); }
        JSONArray d = o.optJSONArray("doubt");
        if (d != null) for (int i = 0; i < d.length() && doubt.size() < MAX_DOUBT; i++) { String s = d.optString(i, ""); if (!s.isEmpty()) doubt.add(s); }
    }

    private static void loadGroup(JSONObject g, HashMap<String, HashMap<String, W>> into) {
        if (g == null) return;
        for (Iterator<String> it = g.keys(); it.hasNext(); ) {
            String k = it.next();
            JSONArray a = g.optJSONArray(k);
            if (a == null) continue;
            HashMap<String, W> m = into.computeIfAbsent(k, x -> new HashMap<>());
            for (int i = 0; i < a.length(); i++) {
                W w = parseRow(a.optJSONArray(i));
                if (w != null) merge(m, Norm.fold(w.word), w);
            }
        }
    }

    private static void merge(Map<String, W> m, String k, W w) {
        W cur = m.get(k);
        if (cur == null) m.put(k, w);
        else { cur.count += w.count; if (w.seq > cur.seq) { cur.seq = w.seq; } }
    }

    private static W parseRow(JSONArray a) {
        if (a == null || a.length() < 3) return null;
        String word = Norm.norm(a.optString(0, ""));
        if (word.isEmpty()) return null;
        return new W(word, Math.max(1, a.optInt(1, 1)), Math.max(0, a.optLong(2, 0)));
    }

    /** 3.1.15 «مسح ما تعلّمه». */
    synchronized void clear() { user.clear(); picks.clear(); pairs.clear(); rejected.clear(); doubt.clear(); }

    synchronized void clearPairs() { pairs.clear(); }

    synchronized int userCount() { return user.size(); }
}
