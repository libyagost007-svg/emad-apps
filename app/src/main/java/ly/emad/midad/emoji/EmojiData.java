package ly.emad.midad.emoji;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The emoji list: assets/tools/emoji.txt (built from Unicode emoji-test.txt 16.0). Android-free, tested on the JVM.
 *  Format: one emoji per line, tab separated: {@code category \t emoji \t english name \t emoji version \t skin-tone variants}
 *  (the last column is space separated and may be empty). Lines starting with # are comments. */
public final class EmojiData {
    private EmojiData() { }

    public static final String RECENT = "recent";
    /** His favourites (long-press an emoji: «زيده للمفضلة»), the first tab. */
    public static final String FAV = "fav";
    /** Tab icon per category (unknown categories get •). */
    static final String[][] ICONS = {{FAV, "⭐"}, {RECENT, "🕘"}, {"smileys", "😀"}, {"people", "👋"}, {"nature", "🐻"}, {"food", "🍔"},
            {"travel", "🚗"}, {"activities", "⚽"}, {"objects", "💡"}, {"symbols", "🔣"}, {"flags", "🏁"}};
    /** Arabic names (content descriptions). */
    static final String[][] NAMES = {{FAV, "المفضلة"}, {RECENT, "المستخدمة مؤخرًا"}, {"smileys", "الوجوه"}, {"people", "الناس"}, {"nature", "الطبيعة"},
            {"food", "الأكل"}, {"travel", "السفر والأماكن"}, {"activities", "الأنشطة"}, {"objects", "الأشياء"}, {"symbols", "الرموز"},
            {"flags", "الأعلام"}};
    public static final int MAX_RECENT = 40;

    public static final class E {
        public final String cat, ch, name;
        public final float ver;
        public final List<String> tones;

        E(String cat, String ch, String name, float ver, List<String> tones) {
            this.cat = cat;
            this.ch = ch;
            this.name = name;
            this.ver = ver;
            this.tones = tones;
        }
    }

    /** Categories in file order → their emoji in file order. Emoji newer than maxVer (the phone or font can't draw them) are left
     *  out; a category left empty is dropped. Broken lines are skipped. */
    public static Map<String, List<E>> parse(Reader in, float maxVer) throws IOException {
        Map<String, List<E>> out = new LinkedHashMap<>();
        BufferedReader r = in instanceof BufferedReader ? (BufferedReader) in : new BufferedReader(in);
        String line;
        while ((line = r.readLine()) != null) {
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] p = line.split("\t", -1);
            if (p.length < 4 || p[0].isEmpty() || p[1].isEmpty()) continue;
            float v;
            try { v = Float.parseFloat(p[3].trim()); } catch (NumberFormatException e) { continue; }
            if (v > maxVer) continue;
            List<String> tones = Collections.emptyList();
            if (p.length > 4 && !p[4].trim().isEmpty()) {
                tones = new ArrayList<>();
                for (String t : p[4].trim().split(" +")) if (!t.isEmpty()) tones.add(t);
            }
            List<E> l = out.get(p[0]);
            if (l == null) { l = new ArrayList<>(); out.put(p[0], l); }
            l.add(new E(p[0], p[1], p[2], v, tones));
        }
        return out;
    }

    public static String icon(String cat) { return lookup(ICONS, cat, "•"); }

    public static String name(String cat) { return lookup(NAMES, cat, cat); }

    private static String lookup(String[][] t, String k, String d) {
        for (String[] x : t) if (x[0].equals(k)) return x[1];
        return d;
    }

    // ------------------------------------------------------------------ recents (filesDir/emoji_recent.txt, space separated)
    public static List<String> parseRecents(String s) {
        List<String> l = new ArrayList<>();
        if (s == null) return l;
        for (String x : s.trim().split("\\s+")) if (!x.isEmpty() && !l.contains(x) && l.size() < MAX_RECENT) l.add(x);
        return l;
    }

    public static String joinRecents(List<String> l) { return String.join(" ", l); }

    /** Moves e to the front (no duplicates, at most {@link #MAX_RECENT}). */
    public static void push(List<String> recents, String e) {
        if (e == null || e.trim().isEmpty() || e.contains(" ")) return;
        recents.remove(e);
        recents.add(0, e);
        while (recents.size() > MAX_RECENT) recents.remove(recents.size() - 1);
    }
}
