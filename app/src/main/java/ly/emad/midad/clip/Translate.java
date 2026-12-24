package ly.emad.midad.clip;

import android.content.Context;

/** The floating button's translator. The only implementation is {@code clip.MlTranslate} (ML Kit), loaded by name so that
 *  everything else compiles without ML Kit on the classpath. */
public interface Translate {
    interface Cb {
        /** A line to show while working, e.g. «نحمّل الترجمة أول مرة…». Main thread. */
        void progress(String line);
        /** The translation. Main thread. */
        void ok(String text);
        /** A short Arabic message. Main thread. */
        void err(String msg);
        /** The languages it went with (ML Kit codes), before translating. Main thread. */
        default void langs(String from, String to) { }
    }

    /** The target he set: translate_dir; when absent, 3.1's translate_to, where "en" (its default) becomes "auto". */
    static String chosen(String dir, String oldTo) {
        if (dir != null && !dir.isEmpty()) return dir;
        return oldTo == null || oldTo.isEmpty() || "en".equals(oldTo) ? "auto" : oldTo;
    }

    static String target(ly.emad.midad.core.Prefs.Src s) {
        return s == null ? "auto" : chosen(s.s(ly.emad.midad.core.Prefs.TRANSLATE_DIR, null), s.s(ly.emad.midad.core.Prefs.TRANSLATE_TO, null));
    }

    /** The language to translate into, once the text's language (src) is known: «تلقائي» = Arabic → English, anything else →
     *  Arabic (his words «يتعرف على النص تلقائي»); a fixed language that the text is already in does the same instead of
     *  refusing. */
    static String pick(String to, String src) {
        if (to == null || "auto".equals(to) || to.equals(src)) return "ar".equals(src) ? "en" : "ar";
        return to;
    }

    /** 3.1.5 (the strip test typed «سلام» and got «مرحبا»): ML Kit often takes a short Arabic or Libyan word for Persian or
     *  Urdu, which share the letters, and «تلقائي» then translated Arabic into Arabic. Text in Arabic letters detected as one
     *  of those languages counts as Arabic unless it has a letter only that language uses (پ چ ژ گ ک ی for Persian,
     *  ٹ ڈ ڑ ں ے ھ for Urdu and the like). */
    static String arabicScript(String detected, String text) {
        if (detected == null || text == null) return detected;
        if (!("fa".equals(detected) || "ur".equals(detected) || "ps".equals(detected) || "sd".equals(detected)
                || "ku".equals(detected) || "ug".equals(detected))) return detected;
        boolean arabicLetters = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if ("پچژگکیٹڈڑںےھۀۃڤڨ".indexOf(ch) >= 0) return detected;
            if (ch >= '\u0621' && ch <= '\u064A') arabicLetters = true;
        }
        return arabicLetters ? "ar" : detected;
    }

    /** 3.1.6: about the size of one ML Kit language pack, in MB (each is about 30 MB on the phone). */
    int PACK_MB = 30;

    /** 3.1.6 (his picture: on-phone translation that downloads the language first and then finishes by itself): the line
     *  shown while packs download, or null when none is missing. English is built into ML Kit and never downloads. */
    static String downloadLine(java.util.List<String> missing) {
        if (missing == null) return null;
        java.util.List<String> names = new java.util.ArrayList<>();
        for (String m : missing) if (m != null && !"en".equals(m) && !names.contains(name(m))) names.add(name(m));
        if (names.isEmpty()) return null;
        String which = names.size() == 1 ? "حزمة " + names.get(0) : "حزمتي " + names.get(0) + " و" + names.get(1);
        return "جارٍ تنزيل " + which + " (نحو " + PACK_MB * names.size() + " ميغابايت) مرة واحدة، وتظهر الترجمة وحدها بعدها";
    }

    /** 3.1.6: the line on the translation page that lists the packs on the phone. */
    static String packsLine(java.util.List<String> codes) {
        if (codes == null) return "تعذّرت معرفة حزم اللغات الآن";
        java.util.List<String> names = new java.util.ArrayList<>();
        for (String c : codes) if (c != null && !"en".equals(c)) names.add(name(c));
        if (names.isEmpty()) return "لا توجد حزم منزّلة بعد. تُنزَّل حزمة كل لغة عند أول ترجمة إليها أو منها، نحو " + PACK_MB + " ميغابايت";
        return "على الهاتف: " + String.join("، ", names) + " (نحو " + PACK_MB * names.size()
                + " ميغابايت). الإنجليزية مدمجة. تعمل الترجمة بها دون إنترنت";
    }

    /** 3.1.6: the language packs on the phone (ML Kit codes), or null when it can't tell. Main thread. */
    default void downloaded(Context c, java.util.function.Consumer<java.util.List<String>> out) { out.accept(null); }

    /** Arabic name of a language code. */
    static String name(String code) {
        switch (code == null ? "" : code) {
            case "ar": return "العربية";
            case "en": return "الإنجليزية";
            case "fr": return "الفرنسية";
            case "it": return "الإيطالية";
            case "tr": return "التركية";
            case "de": return "الألمانية";
            case "es": return "الإسبانية";
            default: return code;
        }
    }

    /** Translates text into {@code to} ("auto", "en", "ar", "fr", "it", "tr"); the source language is detected. */
    void run(Context c, String text, String to, Cb cb);

    /** The ML Kit translator, or null when it isn't in the app. */
    static Translate get() {
        try {
            return (Translate) Class.forName("ly.emad.midad.clip.MlTranslate").getDeclaredConstructor().newInstance();
        } catch (Throwable t) {
            return null;
        }
    }
}
