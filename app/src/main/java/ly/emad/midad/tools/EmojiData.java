package ly.emad.midad.tools;

import android.content.Context;
import android.graphics.Paint;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import ly.emad.midad.core.Prefs;

/** Emoji data: assets/tools/emoji.txt (built from Unicode emoji-test.txt), recents, counts, tones, the user's own page and search. */
final class EmojiData {
    private EmojiData() { }

    static final String[] CATS = {"recent", "smileys", "hearts", "people", "nature", "food", "activities", "travel", "objects", "symbols", "flags"};
    static final String[] CAT_NAMES = {"المستخدمة مؤخراً", "الوجوه والمشاعر", "القلوب والحب", "الأشخاص", "الحيوانات والطبيعة", "الطعام والشراب",
            "الأنشطة", "السفر والأماكن", "الأشياء", "الرموز", "الأعلام"};
    static final String HEARTS = "❤️ 🧡 💛 💚 💙 🩵 💜 🤎 🖤 🩶 🤍 🩷 ❤️‍🔥 ❤️‍🩹 💔 ❣️ 💕 💞 💓 💗 💖 💘 💝 💟 ♥️ 🫶 🥰 😍 😘 😻 💌 💋 💏 💑 🌹 💐 🫰 🤟";
    static final int MAX_RECENT = 128, MAX_MINE = 80;

    static final class E { String e, name; float ver; String[] tones; }

    private static Map<String, List<E>> byCat;
    private static Map<String, E> byEmoji;
    private static Map<String, List<String>> keywords; // normalised keyword -> emoji

    static synchronized void load(Context c) {
        if (byCat != null) return;
        Map<String, List<E>> cats = new LinkedHashMap<>();
        Map<String, E> all = new HashMap<>();
        float maxVer = maxSupportedVersion();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getAssets().open("tools/emoji.txt"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] p = line.split("\t", -1);
                if (p.length < 4) continue;
                E e = new E();
                e.e = p[1]; e.name = p[2];
                try { e.ver = Float.parseFloat(p[3]); } catch (NumberFormatException x) { e.ver = 0; }
                if (e.ver > maxVer) continue;
                e.tones = p.length > 4 && !p[4].isEmpty() ? p[4].split(" ") : null;
                List<E> l = cats.get(p[0]);
                if (l == null) { l = new ArrayList<>(); cats.put(p[0], l); }
                l.add(e);
                all.put(e.e, e);
                if (e.tones != null) for (String tt : e.tones) all.put(tt, e);
            }
        } catch (Exception ignored) { }
        byCat = cats; byEmoji = all;
    }

    /** Highest emoji version the phone's font draws (checks one sample emoji per version). */
    private static float maxSupportedVersion() {
        Paint p = new Paint();
        String[][] probe = {{"16.0", "🫩"}, {"15.1", "🙂‍↔️"}, {"15.0", "🫨"}, {"14.0", "🫠"}, {"13.1", "😮‍💨"}, {"13.0", "🥲"}};
        for (String[] s : probe) if (p.hasGlyph(s[1])) return Float.parseFloat(s[0]);
        return 12.1f;
    }

    static List<String> category(Context c, String cat) {
        load(c);
        if ("recent".equals(cat)) return recents(c);
        if ("mine".equals(cat)) return mine(c);
        if ("hearts".equals(cat)) return Arrays.asList(HEARTS.split(" "));
        List<E> l = byCat.get(cat);
        List<String> out = new ArrayList<>();
        if (l != null) for (E e : l) out.add(e.e);
        return out;
    }

    static String[] tones(Context c, String emoji) {
        load(c);
        E e = byEmoji.get(emoji);
        return e == null ? null : e.tones;
    }

    static String base(Context c, String emoji) {
        load(c);
        E e = byEmoji.get(emoji);
        return e == null ? emoji : e.e;
    }

    /** The emoji as shown in the grid: with the tone the user chose last for it. */
    static String withTone(Context c, String emoji) {
        String t = Prefs.s(c, "tone_" + emoji, null);
        return t != null ? t : emoji;
    }

    static void setTone(Context c, String base, String toned) {
        Prefs.put(c, "tone_" + base, toned.equals(base) ? null : toned);
    }

    // --------------------------------------------------------------- recents / counts
    static List<String> recents(Context c) {
        String s = Prefs.s(c, "recent_emoji", "");
        List<String> l = new ArrayList<>();
        if (s != null && !s.isEmpty()) for (String x : s.split(" ")) if (!x.isEmpty()) l.add(x);
        return l;
    }

    static Map<String, Integer> counts(Context c) {
        Map<String, Integer> m = new LinkedHashMap<>();
        String s = Prefs.s(c, "emoji_counts", "");
        if (s != null && !s.isEmpty()) for (String x : s.split(" ")) {
            int k = x.lastIndexOf(':');
            if (k <= 0) continue;
            try { m.put(x.substring(0, k), Integer.parseInt(x.substring(k + 1))); } catch (NumberFormatException ignored) { }
        }
        return m;
    }

    static synchronized void record(Context c, String emoji) {
        if (emoji == null || emoji.isEmpty() || emoji.contains(" ")) return;
        List<String> r = recents(c);
        r.remove(emoji);
        r.add(0, emoji);
        while (r.size() > MAX_RECENT) r.remove(r.size() - 1);
        Prefs.put(c, "recent_emoji", String.join(" ", r));
        Map<String, Integer> m = counts(c);
        m.put(emoji, (m.containsKey(emoji) ? m.get(emoji) : 0) + 1);
        if (m.size() > 300) { // keep the 300 most used
            List<Map.Entry<String, Integer>> es = new ArrayList<>(m.entrySet());
            es.sort((a, b) -> b.getValue() - a.getValue());
            m.clear();
            for (int i = 0; i < 300; i++) m.put(es.get(i).getKey(), es.get(i).getValue());
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : m.entrySet()) { if (sb.length() > 0) sb.append(' '); sb.append(e.getKey()).append(':').append(e.getValue()); }
        Prefs.put(c, "emoji_counts", sb.toString());
    }

    static List<String> mostUsed(Context c, int n) {
        List<Map.Entry<String, Integer>> es = new ArrayList<>(counts(c).entrySet());
        es.sort((a, b) -> b.getValue() - a.getValue());
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Integer> e : es) { if (out.size() >= n) break; out.add(e.getKey()); }
        for (String s : recents(c)) { if (out.size() >= n) break; if (!out.contains(s)) out.add(s); }
        for (String s : "😂 ❤️ 😍 👍 🙏 😭 🥰 😘 🌹 🔥 👌 😊".split(" ")) { if (out.size() >= n) break; if (!out.contains(s)) out.add(s); }
        return out;
    }

    // --------------------------------------------------------------- my page
    static List<String> mine(Context c) {
        String s = Prefs.s(c, "my_emoji", "");
        List<String> l = new ArrayList<>();
        if (s != null && !s.isEmpty()) for (String x : s.split(" ")) if (!x.isEmpty()) l.add(x);
        return l;
    }

    static void setMine(Context c, List<String> l) { Prefs.put(c, "my_emoji", String.join(" ", l)); }

    static String mineName(Context c) {
        String n = Prefs.s(c, "my_emoji_name", "");
        return n == null || n.isEmpty() ? "صفحتي" : n;
    }

    static List<String> topRow(Context c, int n) {
        int mode = Prefs.i(c, "top_emoji_mode", 0);
        List<String> mine = new ArrayList<>(mine(c));
        String custom = Prefs.s(c, "top_emoji_custom", "");
        if (custom != null && !custom.isEmpty()) { mine.clear(); mine.addAll(Arrays.asList(custom.trim().split(" +"))); }
        if (mode == 1 && !mine.isEmpty()) {
            List<String> out = new ArrayList<>(mine.subList(0, Math.min(n, mine.size())));
            for (String s : mostUsed(c, n)) { if (out.size() >= n) break; if (!out.contains(s)) out.add(s); }
            return out;
        }
        if (mode == 2 && !mine.isEmpty()) {
            int half = n / 2;
            Set<String> out = new LinkedHashSet<>(mine.subList(0, Math.min(half, mine.size())));
            for (String s : mostUsed(c, n * 2)) { if (out.size() >= n) break; out.add(s); }
            return new ArrayList<>(out);
        }
        return mostUsed(c, n);
    }

    // --------------------------------------------------------------- search
    static String norm(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch >= 0x064B && ch <= 0x065F || ch == 0x0640 || ch == 0x0670) continue;
            switch (ch) {
                case 'أ': case 'إ': case 'آ': case 'ٱ': ch = 'ا'; break;
                case 'ة': ch = 'ه'; break;
                case 'ى': ch = 'ي'; break;
                case 'ؤ': ch = 'و'; break;
                case 'ئ': ch = 'ي'; break;
                default: break;
            }
            b.append(Character.toLowerCase(ch));
        }
        return b.toString().trim();
    }

    private static final String[] PRE = {"وال", "فال", "بال", "كال", "لل", "ال", "و", "ف", "ب", "ل", "ك"};
    private static final String[] SUF = {"كما", "هما", "كم", "كن", "هم", "هن", "نا", "ها", "ك", "ه", "ي", "ات", "ين", "ون"};

    static String stem(String w) {
        String s = w;
        for (int round = 0; round < 2; round++)
            for (String p : PRE) if (s.startsWith(p) && s.length() - p.length() >= 2) { s = s.substring(p.length()); break; }
        for (String p : SUF) if (s.endsWith(p) && s.length() - p.length() >= 2) { s = s.substring(0, s.length() - p.length()); break; }
        return s;
    }

    private static synchronized void loadKeywords(Context c) {
        if (keywords != null) return;
        Map<String, List<String>> m = new HashMap<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getAssets().open("tools/emoji_kw.txt"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                int bar = line.indexOf('|');
                if (bar < 0) continue;
                List<String> em = Arrays.asList(line.substring(bar + 1).trim().split(" +"));
                for (String k : line.substring(0, bar).split(",")) {
                    String n = norm(k);
                    if (n.isEmpty()) continue;
                    List<String> l = m.get(n);
                    if (l == null) m.put(n, new ArrayList<>(em));
                    else for (String e : em) if (!l.contains(e)) l.add(e);
                }
            }
        } catch (Exception ignored) { }
        keywords = m;
    }

    static List<String> search(Context c, String query) {
        load(c); loadKeywords(c);
        String q = norm(query);
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (q.isEmpty()) return new ArrayList<>();
        // 1) Arabic / English keyword map: exact, stem, then prefix
        String st = stem(q);
        List<String> exact = keywords.get(q);
        if (exact != null) out.addAll(exact);
        List<String> ex2 = keywords.get(st);
        if (ex2 != null) out.addAll(ex2);
        if (q.length() >= 2) for (Map.Entry<String, List<String>> e : keywords.entrySet())
            if (e.getKey().startsWith(q) || (st.length() >= 2 && e.getKey().startsWith(st)) || (q.length() >= 3 && e.getKey().contains(" ") && e.getKey().contains(q)))
                out.addAll(e.getValue());
        // 2) English names from the Unicode data
        String[] words = q.toLowerCase(Locale.ROOT).split("\\s+");
        boolean latin = q.matches(".*[a-z].*");
        if (latin) for (List<E> l : byCat.values()) for (E e : l) {
            String n = e.name.toLowerCase(Locale.ROOT);
            boolean all = true;
            for (String w : words) if (!(n.startsWith(w) || n.contains(" " + w) || n.contains(":" + w) || n.contains("-" + w))) { all = false; break; }
            if (all) out.add(e.e);
            if (out.size() > 120) break;
        }
        List<String> res = new ArrayList<>();
        for (String s : out) res.add(withTone(c, s));
        return res;
    }

    static List<String> emptyList() { return Collections.emptyList(); }

    /** True when s holds only emoji (and spaces). */
    static boolean isEmojiOnly(String s) {
        boolean any = false;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isWhitespace(cp) || cp == 0x200D || cp == 0xFE0F || cp >= 0x1F3FB && cp <= 0x1F3FF || cp >= 0xE0020 && cp <= 0xE007F) continue;
            boolean emoji = cp >= 0x1F000 && cp <= 0x1FAFF || cp >= 0x2600 && cp <= 0x27BF || cp >= 0x2B00 && cp <= 0x2BFF || cp >= 0x2190 && cp <= 0x21FF
                    || cp == 0x00A9 || cp == 0x00AE || cp >= 0x2100 && cp <= 0x214F || cp >= 0x2300 && cp <= 0x23FF || cp >= 0x25A0 && cp <= 0x25FF || cp == 0x3030 || cp == 0x303D;
            if (!emoji) return false;
            any = true;
        }
        return any;
    }

    /** Splits a run of emoji into grapheme clusters. */
    static List<String> splitEmoji(String s) {
        List<String> out = new ArrayList<>();
        android.icu.text.BreakIterator bi = android.icu.text.BreakIterator.getCharacterInstance();
        bi.setText(s);
        int st = bi.first();
        for (int en = bi.next(); en != android.icu.text.BreakIterator.DONE; st = en, en = bi.next()) {
            String g = s.substring(st, en).trim();
            if (!g.isEmpty()) out.add(g);
        }
        return out;
    }
}
