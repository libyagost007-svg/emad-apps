package ly.emad.midad.kb;

/** Commands a key can run (tap or long press). Names are what keys.tsv shows for command keys. */
public final class Cmd {
    private Cmd() { }
    public static final String SHIFT = "k:shift";
    public static final String DELETE = "k:delete";
    public static final String ENTER = "k:enter";
    public static final String SPACE = "k:space";
    public static final String LANG = "k:lang";            // next language
    public static final String SYMBOLS = "k:symbols";      // symbol pages (sym1)
    public static final String NUMPAD = "k:numpad";        // 4×3 calculator number pad
    public static final String LETTERS = "k:letters";      // back to letters (the fixed «أبج» key)
    public static final String NEXT = "k:next";            // next symbol page
    public static final String PREV = "k:prev";            // previous symbol page
    public static final String EMOJI = "k:emoji";
    public static final String CLIPBOARD = "k:clipboard";
    public static final String TASHKEEL = "k:tashkeel";    // iPhone-style harakat key: tap = shadda, long press = all harakat
    public static final String TATWEEL = "k:tatweel";      // «ـ»: tap = one, held = keeps stretching until the finger lifts
    public static final String COPY = "k:copy";
    public static final String PASTE = "k:paste";
    public static final String CUT = "k:cut";
    public static final String SELECT_ALL = "k:select_all";
    public static final String SELECT_WORD = "k:select_word";
    // 3.1.6: the word around the cursor: copy or cut it whole, or put the cursor at its start, middle or end
    public static final String COPY_WORD = "k:copy_word";
    public static final String CUT_WORD = "k:cut_word";
    public static final String WORD_START = "k:word_start";
    public static final String WORD_MID = "k:word_mid";
    public static final String WORD_END = "k:word_end";
    public static final String TEXT_MENU = "k:text_menu";  // chooser: select all / select word / copy / cut / paste
    public static final String SETTINGS = "k:settings";
    public static final String TRANSLATE = "k:translate";  // the bar's 文A: translate the selection or the field (3.1.1)
    public static final String SCAN = "k:scan";            // the bar's [T]: text from a photo (3.1.1)
    public static final String MORE = "k:more";            // the bar's ⋯: the rest of the tools (3.1.1)

    /** Commands offered in the key editor, with their Arabic names (order = menu order). */
    public static final String[][] EDITABLE = {
            {COPY, "نسخ"}, {PASTE, "لصق"}, {CUT, "قص"}, {SELECT_ALL, "تحديد الكل"}, {SELECT_WORD, "تحديد كلمة"},
            {TEXT_MENU, "قائمة التحديد والنسخ"}, {TASHKEEL, "التشكيل"}, {TATWEEL, "المد"}, {NUMPAD, "لوحة الأرقام"}, {SYMBOLS, "الرموز"},
            {LETTERS, "الحروف"}, {LANG, "تبديل اللغة"}, {EMOJI, "الرموز التعبيرية"}, {CLIPBOARD, "الحافظة"}, {SETTINGS, "الإعدادات"},
            {TRANSLATE, "الترجمة"}, {SCAN, "استخراج النص"}, {MORE, "باقي الأدوات"},
            {SHIFT, "الأحرف الكبيرة"}, {DELETE, "حذف"}, {ENTER, "إدخال"}, {SPACE, "مسافة"},
            // 3.1.6: last, so the list a key's chooser already showed keeps its places
            {COPY_WORD, "نسخ الكلمة"}, {CUT_WORD, "قص الكلمة"}, {WORD_START, "أول الكلمة"}, {WORD_MID, "وسط الكلمة"},
            {WORD_END, "آخر الكلمة"}};

    /** True for a command the editor offers on a key (EDITABLE). */
    public static boolean editable(String cmd) {
        if (cmd == null) return false;
        for (String[] e : EDITABLE) if (e[0].equals(cmd)) return true;
        return false;
    }

    /** Arabic name of a command (keys.tsv name of a command key), or the command itself. */
    public static String name(String cmd) {
        if (cmd == null) return "";
        for (String[] e : EDITABLE) if (e[0].equals(cmd)) return e[1];
        if (NEXT.equals(cmd)) return "التالي";
        if (PREV.equals(cmd)) return "السابق";
        return cmd;
    }
}
