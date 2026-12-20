package ly.emad.midad;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** تخطيطات الحروف. كل مفتاح: نص الإدخال، والعرض النسبي، ونوعه. */
final class Layouts {
    private Layouts() { }

    static final int CHAR = 0, SHIFT = 1, DEL = 2, ENTER = 3, SPACE = 4, LANG = 5, SYM = 6, ABC = 7, EMOJI = 8, SYM2 = 9, COMMA = 10, PERIOD = 11;

    static final class Key {
        final String text; final float width; final int type; String label;
        Key(String text, float width, int type) { this.text = text; this.width = width; this.type = type; this.label = text; }
        Key label(String l) { label = l; return this; }
    }

    static Key k(String t) { return new Key(t, 1f, CHAR); }

    static List<Key> row(String chars) {
        List<Key> r = new ArrayList<>();
        for (int i = 0; i < chars.length(); ) {
            int cp = chars.codePointAt(i);
            r.add(k(new String(Character.toChars(cp))));
            i += Character.charCount(cp);
        }
        return r;
    }

    static List<Key> numberRow(boolean arabicDigits) {
        return row(arabicDigits ? "١٢٣٤٥٦٧٨٩٠" : "1234567890");
    }

    /** العربي: نفس ترتيب كيبورد سامسونق وجوجل. */
    static List<List<Key>> arabic() {
        List<List<Key>> rows = new ArrayList<>();
        rows.add(row("ضصثقفغعهخحج"));
        rows.add(row("شسيبلاتنمكط"));
        List<Key> r3 = row("ذءؤرىةوزظد");
        r3.add(new Key("", 1.4f, DEL).label("⌫"));
        rows.add(r3);
        rows.add(bottom(true));
        return rows;
    }

    /** العربي بتخطيط آيفون: الدال والذال في الصف الأول والثاني. */
    static List<List<Key>> arabicIphone() {
        List<List<Key>> rows = new ArrayList<>();
        rows.add(row("ضصقفغعهخحجد"));
        rows.add(row("شسيبلاتنمكط"));
        List<Key> r3 = row("ئءؤرىةوزظذث");
        r3.add(new Key("", 1.4f, DEL).label("⌫"));
        rows.add(r3);
        rows.add(bottom(true));
        return rows;
    }

    static List<List<Key>> english() {
        List<List<Key>> rows = new ArrayList<>();
        rows.add(row("qwertyuiop"));
        List<Key> r2 = row("asdfghjkl");
        rows.add(r2);
        List<Key> r3 = new ArrayList<>();
        r3.add(new Key("", 1.5f, SHIFT).label("⇧"));
        r3.addAll(row("zxcvbnm"));
        r3.add(new Key("", 1.5f, DEL).label("⌫"));
        rows.add(r3);
        rows.add(bottom(false));
        return rows;
    }

    static List<List<Key>> symbols(boolean arabic, boolean arabicDigits) {
        List<List<Key>> rows = new ArrayList<>();
        rows.add(numberRow(arabicDigits));
        rows.add(row(arabic ? "@#$_&-+()/" : "@#$_&-+()/"));
        List<Key> r3 = new ArrayList<>();
        r3.add(new Key("", 1.5f, SYM2).label("=\\<"));
        r3.addAll(row(arabic ? "*\"':؛!؟" : "*\"':;!?"));
        r3.add(new Key("", 1.5f, DEL).label("⌫"));
        rows.add(r3);
        rows.add(bottom(arabic, true));
        return rows;
    }

    static List<List<Key>> symbols2(boolean arabic) {
        List<List<Key>> rows = new ArrayList<>();
        rows.add(row("~`|•√π÷×¶∆"));
        rows.add(row("£€¥^°={}\\%"));
        List<Key> r3 = new ArrayList<>();
        r3.add(new Key("", 1.5f, SYM).label("?123"));
        r3.addAll(row("©®™✓[]<>"));
        r3.add(new Key("", 1.5f, DEL).label("⌫"));
        rows.add(r3);
        rows.add(bottom(arabic, true));
        return rows;
    }

    static List<Key> bottom(boolean arabic) { return bottom(arabic, false); }

    static List<Key> bottom(boolean arabic, boolean inSymbols) {
        List<Key> r = new ArrayList<>();
        r.add(inSymbols ? new Key("", 1.5f, ABC).label(arabic ? "أبج" : "ABC") : new Key("", 1.5f, SYM).label("?123"));
        r.add(new Key(arabic ? "،" : ",", 1f, COMMA));
        r.add(new Key("", 1f, LANG).label("🌐"));
        r.add(new Key(" ", 4.3f, SPACE).label(arabic ? "العربية" : "English"));
        r.add(new Key(".", 1f, PERIOD));
        r.add(new Key("\n", 1.7f, ENTER).label("⏎"));
        return r;
    }

    /** الأحرف عند الضغط المطوّل. */
    static final Map<String, String> MORE = new HashMap<>();
    static {
        String[][] m = {
                {"ا", "أإآٱء"}, {"ي", "ىئ"}, {"ى", "ئي"}, {"ه", "ة"}, {"و", "ؤ"}, {"ك", "گ"}, {"ف", "ڤ"}, {"ج", "چ"}, {"ب", "پ"},
                {"ض", "١"}, {"ص", "٢"}, {"ث", "٣"}, {"ق", "٤"}, {"ف", "٥ڤ"}, {"غ", "٦"}, {"ع", "٧"}, {"خ", "٩"}, {"ح", "٠"},
                {"ل", "لا لأ لإ لآ"}, {"ت", "ة"},
                {"q", "1"}, {"w", "2"}, {"e", "3éèêë"}, {"r", "4"}, {"t", "5"}, {"y", "6"}, {"u", "7úüû"}, {"i", "8íïî"}, {"o", "9óöô"}, {"p", "0"},
                {"a", "àáâäæ"}, {"s", "ß$"}, {"c", "ç"}, {"n", "ñ"},
                {".", ".,?!:;-"}, {"،", "،؛؟!:.-"}, {",", ",;:'\""},
                {"$", "€£¥₺"}, {"-", "–—_"}, {"?", "¿"}, {"!", "¡"}, {"%", "‰"}};
        for (String[] e : m) MORE.put(e[0], e[1]);
        // الهاء في الصف الأول تحمل رقم ٨
        MORE.put("ه", "ة٨");
    }

    /** يحوّل نص الضغط المطوّل إلى قائمة (مسافة تفصل عناصر متعددة الأحرف). */
    static List<String> more(String key) {
        String s = MORE.get(key);
        List<String> out = new ArrayList<>();
        if (s == null) return out;
        if (s.contains(" ")) { for (String p : s.split(" ")) if (!p.isEmpty()) out.add(p); return out; }
        for (int i = 0; i < s.length(); ) { int cp = s.codePointAt(i); out.add(new String(Character.toChars(cp))); i += Character.charCount(cp); }
        return out;
    }
}
