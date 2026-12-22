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
    /** Languages written with Latin letters (can be merged). */
    static final Set<String> LATIN = new HashSet<>(Arrays.asList("en", "fr", "de", "tr", "es", "pt", "it", "ro", "sv", "hr", "id", "ms", "ku"));

    /** Letter orders per language: first entry = the language's default (stored as no entry in lang_layouts). */
    static final Map<String, String[][]> LAYOUTS = new LinkedHashMap<>();
    static {
        LAYOUTS.put("ar", new String[][]{{"", "الترتيب الأصلي"}, {"iphone", "آيفون"}, {"microsoft", "مايكروسوفت"}, {"pc", "الكمبيوتر"}, {"arabic2", "العربية 2"}});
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
        if (opts == null) return null;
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
        int n = 0;
        for (String l : enabled(c)) if (LATIN.contains(l)) n++;
        return n;
    }
}
