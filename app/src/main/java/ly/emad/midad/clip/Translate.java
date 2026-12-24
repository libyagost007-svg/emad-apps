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
