package ly.emad.midad.text;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** His own phrase shortcuts (setting «phrases»: JSON array of {"k": shortcut, "v": phrase}). When the setting is missing the list is
 *  exactly his example «الس» → «السلام عليكم ورحمة الله وبركاته»; there are no other built-in shortcuts. The typed word matches a
 *  shortcut ignoring tatweel and the hamza/alef forms only (and English case). Parsed once per distinct setting value. */
final class Phrases {
    static final String DEFAULT_KEY = "الس";
    static final String DEFAULT_PHRASE = "السلام عليكم ورحمة الله وبركاته";

    private static final class P {
        final String key, phrase;
        P(String key, String phrase) { this.key = key; this.phrase = phrase; }
    }

    private boolean cached;
    private String lastRaw;
    private List<P> list = Collections.emptyList();

    private synchronized List<P> list(String raw) {
        if (cached && Objects.equals(raw, lastRaw)) return list;
        list = parse(raw);
        lastRaw = raw;
        cached = true;
        return list;
    }

    static List<P> parse(String raw) {
        List<P> out = new ArrayList<>();
        if (raw == null) {
            out.add(new P(Norm.trigger(DEFAULT_KEY), DEFAULT_PHRASE));
            return out;
        }
        try {
            JSONArray a = new JSONArray(raw);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                String k = Norm.trigger(o.optString("k", ""));
                String v = o.optString("v", "").trim();
                if (k.isEmpty() || v.isEmpty()) continue;
                out.add(new P(k, v));
            }
        } catch (Exception e) {
            // a broken value: behave as if it was never set
            out.clear();
            out.add(new P(Norm.trigger(DEFAULT_KEY), DEFAULT_PHRASE));
        }
        return out;
    }

    private boolean fCached;
    private String fRaw;
    private Follow fWords = new Follow();

    /** 3.1.15: his saved phrases as sentences he wrote (also those with no shortcut), so their next word shows from the first use. */
    synchronized Follow follow(String raw) {
        if (fCached && Objects.equals(raw, fRaw)) return fWords;
        Follow f = new Follow();
        List<String> all = new ArrayList<>();
        if (raw == null) all.add(DEFAULT_PHRASE);
        else try {
            JSONArray a = new JSONArray(raw);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null) all.add(o.optString("v", ""));
            }
        } catch (Exception e) { all.add(DEFAULT_PHRASE); }
        for (String v : all) for (String line : v.split("[\\n.!?؟…؛;]+")) {
            Tokens t = Tokens.of(line, 2000);
            for (int i = 1; i < t.size(); i++) if (t.isWord(i)) f.learn(t.keys, i, t.words.get(i));
        }
        fWords = f;
        fRaw = raw;
        fCached = true;
        return f;
    }

    /** The phrases whose shortcut equals the typed word, in his order (no repeats). */
    List<String> match(String raw, String typed) {
        List<String> out = new ArrayList<>(2);
        if (typed == null || typed.isEmpty()) return out;
        String t = Norm.trigger(typed);
        if (t.isEmpty()) return out;
        for (P p : list(raw)) if (p.key.equals(t) && !out.contains(p.phrase)) out.add(p.phrase);
        return out;
    }

    boolean isTrigger(String raw, String typed) {
        if (typed == null || typed.isEmpty()) return false;
        String t = Norm.trigger(typed);
        for (P p : list(raw)) if (p.key.equals(t)) return true;
        return false;
    }
}
