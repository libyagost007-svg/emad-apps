package ly.emad.midad.app;

import android.content.Context;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import ly.emad.midad.core.Prefs;

/** Typing languages: codes, names, alternative letter orders and the prefs langs / merged_langs / lang_layouts. Owner: app. */
public final class Langs {
    private Langs() { }

    public static final String[] CODES = {"ar", "en", "fr", "de", "tr", "es", "pt", "it", "ro", "sv", "hr", "id", "ms", "ku", "ckb", "fa", "ur", "bn", "ru", "my"};
    public static final String[] NAMES = {"العربية", "English", "Français", "Deutsch", "Türkçe", "Español", "Português", "Italiano", "Română", "Svenska",
            "Hrvatski", "Bahasa Indonesia", "Bahasa Melayu", "Kurdî (Kurmancî)", "کوردی (سۆرانی)", "فارسی", "اردو", "বাংলা", "Русский", "မြန်မာ"};
    /** Languages written with Latin letters. */
    static final Set<String> LATIN = new HashSet<>(Arrays.asList("en", "fr", "de", "tr", "es", "pt", "it", "ro", "sv", "hr", "id", "ms", "ku"));
    /** Languages that can be merged into one keyboard (as the original: every script but Arabic and Myanmar). */
    static final Set<String> MERGEABLE = new HashSet<>(Arrays.asList("en", "fr", "de", "tr", "es", "pt", "it", "ro", "sv", "hr", "id", "ms", "ku",
            "bn", "ru"));
    /** Name of each language's own letter order (shown under the language in «لغات الكتابة»). */
    static final String[] DEFAULT_LAYOUT_NAMES = {"العربي", "QWERTY", "AZERTY", "QWERTZ", "Q", "QWERTY", "QWERTY", "QWERTY", "QWERTY", "QWERTY",
            "QWERTZ", "QWERTY", "QWERTY", "QWERTY", "سۆرانی", "فارسی", "صوتی", "জাতীয়", "ЙЦУКЕН", "Myanmar3"};

    /** Letter orders per language: first entry = the language's default (stored as no entry in lang_layouts). */
    static final Map<String, String[][]> LAYOUTS = new LinkedHashMap<>();
    static {
        LAYOUTS.put("ar", new String[][]{{"", "العربي"}, {"iphone", "آيفون"}, {"microsoft", "مايكروسوفت"}, {"pc", "الكمبيوتر"}, {"arabic2", "العربية 2"}});
        LAYOUTS.put("en", new String[][]{{"", "QWERTY"}, {"azerty", "AZERTY"}, {"qwertz", "QWERTZ"}, {"colemak", "Colemak"}});
        LAYOUTS.put("fr", new String[][]{{"", "AZERTY"}, {"qwerty", "QWERTY"}});
        LAYOUTS.put("de", new String[][]{{"", "QWERTZ"}, {"qwerty", "QWERTY"}});
        LAYOUTS.put("tr", new String[][]{{"", "Q"}, {"f", "F"}});
        LAYOUTS.put("hr", new String[][]{{"", "QWERTZ"}, {"qwerty", "QWERTY"}});
    }

    public static String name(String code) {
        for (int i = 0; i < CODES.length; i++) if (CODES[i].equals(code)) return NAMES[i];
        return code;
    }

    static boolean known(String code) {
        for (String c : CODES) if (c.equals(code)) return true;
        return false;
    }

    /** Default list when the user never chose: the keyboard's own default (Arabic, the device language if supported, English). */
    static List<String> defaults() {
        try { return ly.emad.midad.kb.Langs.defaults(); }
        catch (Throwable e) {
            List<String> l = new ArrayList<>();
            l.add("ar"); l.add("en");
            return l;
        }
    }

    public static List<String> enabled(Context c) {
        String s = Prefs.s(c, "langs", null);
        List<String> l = new ArrayList<>();
        if (s != null) for (String x : s.split(",")) if (known(x.trim()) && !l.contains(x.trim())) l.add(x.trim());
        if (l.isEmpty()) {
            if (s == null) l.addAll(defaults());
            else l.add("ar");
        }
        return l;
    }

    static void setEnabled(Context c, List<String> l) {
        Prefs.put(c, "langs", String.join(",", l));
        String cur = Prefs.s(c, "cur_lang", null);
        if (cur == null || !l.contains(cur)) Prefs.put(c, "cur_lang", l.get(0));
    }

    /** Writes the default list on first run, like the keyboard expects. */
    static void ensureDefaults(Context c) {
        if (Prefs.s(c, "langs", null) == null) setEnabled(c, defaults());
    }

    /** Portrait and landscape can have their own layouts («نفس التخطيط للعمودي والأفقي» off); the chips pick which one is edited. */
    static String layoutsKey(Context c) {
        boolean same = "same".equals(Prefs.s(c, "key_design_landscape", "same"));
        return !same && Prefs.b(c, "layout_edit_landscape", false) ? "lang_layouts_landscape" : "lang_layouts";
    }

    static Map<String, String> layouts(Context c) {
        Map<String, String> m = new LinkedHashMap<>();
        String key = layoutsKey(c);
        String v = Prefs.s(c, key, null);
        if (v == null) v = Prefs.s(c, "lang_layouts", "");
        for (String p : v.split(",")) {
            String[] kv = p.split("=");
            if (kv.length == 2 && !kv[0].isEmpty()) m.put(kv[0], kv[1]);
        }
        return m;
    }

    static void setLayout(Context c, String lang, String layout) {
        Map<String, String> m = layouts(c);
        if (layout == null || layout.isEmpty()) m.remove(lang); else m.put(lang, layout);
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : m.entrySet()) { if (sb.length() > 0) sb.append(','); sb.append(e.getKey()).append('=').append(e.getValue()); }
        Prefs.put(c, layoutsKey(c), sb.toString());
    }

    static String layoutName(Context c, String lang) {
        String[][] opts = LAYOUTS.get(lang);
        if (opts == null) {
            for (int i = 0; i < CODES.length; i++) if (CODES[i].equals(lang)) return DEFAULT_LAYOUT_NAMES[i];
            return null;
        }
        String cur = layouts(c).get(lang);
        for (String[] o : opts) if (o[0].equals(cur == null ? "" : cur)) return o[1];
        return opts[0][1];
    }

    static boolean hasDict(Context c, String lang) {
        try {
            String[] a = c.getAssets().list("");
            if (a != null) for (String s : a) if (s.equals("dict_" + lang + ".txt")) return true;
        } catch (Exception ignored) { }
        return false;
    }

    static Set<String> merged(Context c) {
        Set<String> s = Prefs.get(c).getStringSet("merged_langs", null);
        return s == null ? new HashSet<>() : new HashSet<>(s);
    }

    static int latinCount(Context c) {
        return mergeable(c).size();
    }

    /** Enabled languages that can be merged, in the order of «لغات الكتابة». */
    static List<String> mergeable(Context c) {
        List<String> l = new ArrayList<>();
        for (String x : enabled(c)) if (MERGEABLE.contains(x)) l.add(x);
        return l;
    }

    /** Keyboard hook («دمج اللغات»): with two or more merged languages enabled they are one keyboard, so the switch cycle keeps
     *  only the first of them (in the order of «لغات الكتابة»). Returns a new list. */
    public static List<String> cycle(Context c, List<String> enabled) {
        List<String> out = new ArrayList<>(enabled);
        try {
            Set<String> m = merged(c);
            List<String> on = new ArrayList<>();
            for (String x : enabled) if (m.contains(x) && MERGEABLE.contains(x)) on.add(x);
            if (on.size() < 2) return out;
            for (int i = 1; i < on.size(); i++) out.remove(on.get(i));
        } catch (Throwable ignored) { }
        return out.isEmpty() ? new ArrayList<>(enabled) : out;
    }

    /** The language the keyboard shows for cur: a merged language maps to the first merged one. */
    public static String head(Context c, List<String> enabled, String cur) {
        try {
            Set<String> m = merged(c);
            if (cur == null || !m.contains(cur)) return cur;
            List<String> on = new ArrayList<>();
            for (String x : enabled) if (m.contains(x) && MERGEABLE.contains(x)) on.add(x);
            return on.size() >= 2 && on.contains(cur) ? on.get(0) : cur;
        } catch (Throwable e) { return cur; }
    }
}
