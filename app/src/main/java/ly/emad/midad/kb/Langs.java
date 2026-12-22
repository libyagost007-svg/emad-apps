package ly.emad.midad.kb;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import ly.emad.midad.core.Prefs;

/** Typing languages: codes, names, scripts and alternative layouts. Owner: kb. Pref "langs" (comma list), "cur_lang". */
public final class Langs {
    private Langs() { }

    public static final String[] CODES = {"ar", "en", "fr", "de", "tr", "es", "pt", "it", "ro", "sv", "hr", "id", "ms", "ku", "ckb", "fa", "ur", "bn", "ru", "my"};
    public static final String[] NAMES = {"العربية", "English", "Français", "Deutsch", "Türkçe", "Español", "Português", "Italiano", "Română", "Svenska",
            "Hrvatski", "Bahasa Indonesia", "Bahasa Melayu", "Kurdî", "کوردی", "فارسی", "اردو", "বাংলা", "Русский", "မြန်မာ"};

    public static String name(String code) {
        for (int i = 0; i < CODES.length; i++) if (CODES[i].equals(code)) return NAMES[i];
        return code;
    }

    public static boolean known(String code) { for (String c : CODES) if (c.equals(code)) return true; return false; }

    /** Arabic-script languages (no shift, Arabic keyboard rules). */
    public static boolean arabicScript(String code) { return "ar".equals(code) || "fa".equals(code) || "ur".equals(code) || "ckb".equals(code); }

    /** Own digits of a language, or null for western digits. */
    public static String digits(String code, boolean arDigits) {
        if ("fa".equals(code) || "ur".equals(code)) return "۱۲۳۴۵۶۷۸۹۰";
        if ("ckb".equals(code)) return "١٢٣٤٥٦٧٨٩٠";
        if ("ar".equals(code) && arDigits) return "١٢٣٤٥٦٧٨٩٠";
        return null;
    }

    /** Label of the key that returns from symbols to letters. */
    public static String lettersLabel(String code) {
        switch (code) {
            case "ar": return "أبج";
            case "fa": return "ابپ";
            case "ur": return "ابپ";
            case "ckb": return "ئابپ";
            case "ru": return "АБВ";
            case "bn": return "কখগ";
            case "my": return "ကခဂ";
            default: return "ABC";
        }
    }

    /** Alternative layouts per language: ids then Arabic labels. */
    public static String[][] layouts(String code) {
        switch (code) {
            case "ar": return new String[][]{{"", "iphone", "microsoft", "pc", "arabic2"}, {"تصميمك", "آيفون", "مايكروسوفت", "الكمبيوتر", "العربية 2"}};
            case "en": case "id": case "ms": case "pt": case "es": case "it": case "ro": case "sv": case "hr": case "tr": case "ku":
                return new String[][]{{"qwerty", "azerty", "qwertz", "colemak"}, {"QWERTY", "AZERTY", "QWERTZ", "Colemak"}};
            case "fr": return new String[][]{{"azerty", "qwerty"}, {"AZERTY", "QWERTY"}};
            case "de": return new String[][]{{"qwertz", "qwerty"}, {"QWERTZ", "QWERTY"}};
            default: return null;
        }
    }

    /** Default list (the same everywhere: kb, app, tools): Arabic first, then the device language when supported, then English. */
    public static List<String> defaults() {
        String dev = Locale.getDefault().getLanguage();
        if ("in".equals(dev)) dev = "id";
        if ("kmr".equals(dev)) dev = "ku";
        List<String> out = new ArrayList<>();
        out.add("ar");
        if (known(dev) && !out.contains(dev) && !"en".equals(dev)) out.add(dev);
        out.add("en");
        return out;
    }

    /** Enabled languages; writes the default list the first time. */
    public static List<String> enabled(Context c) {
        String s = Prefs.s(c, "langs", null);
        List<String> out = new ArrayList<>();
        if (s == null) {
            out.addAll(defaults());
            Prefs.put(c, "langs", join(out));
            if (Prefs.s(c, "cur_lang", null) == null) Prefs.put(c, "cur_lang", out.get(0));
            return out;
        }
        for (String p : s.split(",")) { p = p.trim(); if (known(p) && !out.contains(p)) out.add(p); }
        if (out.isEmpty()) { out.add("ar"); out.add("en"); }
        return out;
    }

    static String join(List<String> l) { StringBuilder b = new StringBuilder(); for (String x : l) { if (b.length() > 0) b.append(','); b.append(x); } return b.toString(); }

    /** Per-language layout choice from pref "lang_layouts" ("ar=iphone,en=azerty"). */
    public static String layoutFor(Context c, String code) {
        String s = Prefs.s(c, "lang_layouts", "");
        boolean land = c.getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        if (land && !"same".equals(Prefs.s(c, "key_design_landscape", "same"))) {
            // own landscape layouts (app: «نفس التخطيط للعمودي والأفقي» off)
            String ls = Prefs.s(c, "lang_layouts_landscape", null);
            if (ls != null) s = ls;
        }
        if (s != null) for (String p : s.split(",")) {
            int e = p.indexOf('=');
            if (e > 0 && p.substring(0, e).equals(code)) return p.substring(e + 1);
        }
        return "";
    }

    public static void setLayout(Context c, String code, String layout) {
        String s = Prefs.s(c, "lang_layouts", "");
        StringBuilder b = new StringBuilder();
        if (s != null) for (String p : s.split(",")) {
            int e = p.indexOf('=');
            if (e <= 0 || p.substring(0, e).equals(code)) continue;
            if (b.length() > 0) b.append(',');
            b.append(p);
        }
        if (layout != null && !layout.isEmpty()) { if (b.length() > 0) b.append(','); b.append(code).append('=').append(layout); }
        Prefs.put(c, "lang_layouts", b.toString());
    }
}
