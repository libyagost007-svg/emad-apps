package ly.emad.midad.smart;

/** Translation languages (codes as used by Google and ML Kit) with Arabic names. */
public final class Langs {
    private Langs() { }
    public static final String[] CODES = {
            "ar", "en", "fr", "es", "de", "tr", "it", "pt", "ru", "zh", "ja", "ko", "hi", "ur", "fa", "id", "ms", "bn",
            "nl", "sv", "no", "da", "fi", "pl", "cs", "sk", "uk", "ro", "hu", "el", "bg", "hr", "sl", "lt", "lv", "et",
            "he", "th", "vi", "tl", "sw", "af", "sq", "be", "ca", "cy", "eo", "ga", "gl", "gu", "is", "ka", "kn", "mk",
            "mr", "mt", "ta", "te"};
    public static final String[] NAMES = {
            "العربية", "الإنجليزية", "الفرنسية", "الإسبانية", "الألمانية", "التركية", "الإيطالية", "البرتغالية", "الروسية", "الصينية",
            "اليابانية", "الكورية", "الهندية", "الأردية", "الفارسية", "الإندونيسية", "الملايوية", "البنغالية", "الهولندية", "السويدية",
            "النرويجية", "الدنماركية", "الفنلندية", "البولندية", "التشيكية", "السلوفاكية", "الأوكرانية", "الرومانية", "المجرية", "اليونانية",
            "البلغارية", "الكرواتية", "السلوفينية", "الليتوانية", "اللاتفية", "الإستونية", "العبرية", "التايلاندية", "الفيتنامية", "الفلبينية",
            "السواحيلية", "الأفريكانية", "الألبانية", "البيلاروسية", "الكتالونية", "الويلزية", "الإسبرانتو", "الأيرلندية", "الجاليكية", "الغوجاراتية",
            "الآيسلندية", "الجورجية", "الكنادية", "المقدونية", "الماراثية", "المالطية", "التاميلية", "التيلوغوية"};
    /** English names, used inside prompts. */
    public static final String[] EN = {
            "Arabic", "English", "French", "Spanish", "German", "Turkish", "Italian", "Portuguese", "Russian", "Chinese", "Japanese", "Korean",
            "Hindi", "Urdu", "Persian", "Indonesian", "Malay", "Bengali", "Dutch", "Swedish", "Norwegian", "Danish", "Finnish", "Polish", "Czech",
            "Slovak", "Ukrainian", "Romanian", "Hungarian", "Greek", "Bulgarian", "Croatian", "Slovenian", "Lithuanian", "Latvian", "Estonian",
            "Hebrew", "Thai", "Vietnamese", "Filipino", "Swahili", "Afrikaans", "Albanian", "Belarusian", "Catalan", "Welsh", "Esperanto", "Irish",
            "Galician", "Gujarati", "Icelandic", "Georgian", "Kannada", "Macedonian", "Marathi", "Maltese", "Tamil", "Telugu"};

    public static int index(String code) {
        if (code == null) return -1;
        String c = norm(code);
        for (int i = 0; i < CODES.length; i++) if (CODES[i].equals(c)) return i;
        return -1;
    }

    /** "zh-CN" → "zh", "iw" → "he", "fil" → "tl". */
    public static String norm(String code) {
        if (code == null) return "";
        String c = code.toLowerCase(java.util.Locale.ROOT);
        int dash = c.indexOf('-');
        if (dash < 0) dash = c.indexOf('_');
        if (dash > 0) c = c.substring(0, dash);
        if (c.equals("iw")) return "he";
        if (c.equals("fil")) return "tl";
        if (c.equals("nb") || c.equals("nn")) return "no";
        if (c.equals("in")) return "id";
        return c;
    }

    public static String name(String code) {
        if ("auto".equals(code)) return "تلقائي";
        int i = index(code);
        return i < 0 ? code : NAMES[i];
    }

    public static String en(String code) {
        int i = index(code);
        return i < 0 ? code : EN[i];
    }
}
