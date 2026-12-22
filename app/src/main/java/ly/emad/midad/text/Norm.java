package ly.emad.midad.text;

import java.util.Locale;

/** Text normalisation for suggestions (pure Java, unit-tested).
 *  <ul>
 *  <li>{@link #norm}: harakat and tatweel removed, Latin lower-cased — the form words are stored and compared in.</li>
 *  <li>{@link #loose}: {@link #norm} plus hamza/alef forms → ا, ؤ → و, ئ/ى → ي, ة → ه — used for prefix search so «اسم» finds
 *      «إسم» and «مدرسه» finds «مدرسة».</li>
 *  <li>{@link #trigger}: for his phrase shortcuts: only tatweel removed and hamza/alef forms folded (plus Latin case).</li>
 *  </ul> */
public final class Norm {
    private Norm() { }

    static boolean isHaraka(char c) { return (c >= '\u064B' && c <= '\u065F') || c == '\u0670'; }

    public static String norm(CharSequence w) {
        if (w == null) return "";
        int n = w.length();
        StringBuilder b = null;
        for (int i = 0; i < n; i++) {
            char c = w.charAt(i);
            boolean drop = isHaraka(c) || c == '\u0640';
            boolean up = c >= 'A' && c <= 'Z';
            if ((drop || up || c > 0x7f && Character.isUpperCase(c)) && b == null) { b = new StringBuilder(n); b.append(w, 0, i); }
            if (b == null) continue;
            if (drop) continue;
            b.append(c);
        }
        String s = b == null ? w.toString() : b.toString();
        return b == null ? s : s.toLowerCase(Locale.ROOT);
    }

    /** Folds the hamza / alef / taa marbuta / alef maqsura forms of an already {@link #norm normed} string. */
    static String fold(String s) {
        char[] a = null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i), r = foldChar(c);
            if (r != c) { if (a == null) a = s.toCharArray(); a[i] = r; }
        }
        return a == null ? s : new String(a);
    }

    static char foldChar(char c) {
        switch (c) {
            case 'أ': case 'إ': case 'آ': case 'ٱ': return 'ا';
            case 'ؤ': return 'و';
            case 'ئ': case 'ى': return 'ي';
            case 'ة': return 'ه';
            default: return c;
        }
    }

    public static String loose(CharSequence w) { return fold(norm(w)); }

    /** Key for matching a typed word with a phrase shortcut: ignores tatweel and the hamza/alef forms only (and Latin case). */
    public static String trigger(CharSequence w) {
        if (w == null) return "";
        StringBuilder b = new StringBuilder(w.length());
        for (int i = 0; i < w.length(); i++) {
            char c = w.charAt(i);
            if (c == '\u0640') continue;
            switch (c) {
                case 'أ': case 'إ': case 'آ': case 'ٱ': c = 'ا'; break;
                case 'ؤ': c = 'و'; break;
                case 'ئ': case 'ى': c = 'ي'; break;
                default: break;
            }
            b.append(c);
        }
        return b.toString().trim().toLowerCase(Locale.ROOT);
    }

    // ---------------------------------------------------------------- scripts
    /** Arabic letters (no harakat, no digits). */
    public static boolean isArabicLetter(char c) { return (c >= '\u0621' && c <= '\u064A') || (c >= '\u0671' && c <= '\u06D3'); }

    public static boolean isLatinLetter(char c) { return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z'); }

    /** Arabic letters only (harakat and tatweel allowed), at least one letter. */
    public static boolean isArabicWord(CharSequence w) {
        if (w == null || w.length() == 0) return false;
        boolean any = false;
        for (int i = 0; i < w.length(); i++) {
            char c = w.charAt(i);
            if (isArabicLetter(c)) any = true;
            else if (!isHaraka(c) && c != '\u0640') return false;
        }
        return any;
    }

    /** English letters only. */
    public static boolean isLatinWord(CharSequence w) {
        if (w == null || w.length() == 0) return false;
        for (int i = 0; i < w.length(); i++) if (!isLatinLetter(w.charAt(i))) return false;
        return true;
    }

    /** True when the first letter of w is a Latin letter (the English list is used), false for anything else. */
    static boolean latinFirst(CharSequence w) {
        for (int i = 0; i < w.length(); i++) {
            char c = w.charAt(i);
            if (isLatinLetter(c)) return true;
            if (Character.isLetter(c)) return false;
        }
        return false;
    }

    /** A word worth learning: 2+ chars, letters of one script only (Arabic with harakat, or English with an apostrophe). */
    static boolean learnable(CharSequence w) {
        if (w == null) return false;
        String n = norm(w);
        if (n.length() < 2) return false;
        if (isArabicWord(n)) return true;
        boolean letter = false;
        for (int i = 0; i < n.length(); i++) {
            char c = n.charAt(i);
            if (c >= 'a' && c <= 'z') letter = true;
            else if (c != '\'' && c != '\u2019') return false;
        }
        return letter;
    }

    /** Gives word the capitalisation of typed (English): «Th» → «The», «TH» → «THE»; English «i» shows as «I». */
    static String matchCase(String typed, String word) {
        if (word == null || word.isEmpty() || !isLatinLetter(word.charAt(0))) return word;
        if ("i".equals(word)) return "I";
        if (typed == null || typed.isEmpty()) return word;
        int ups = 0, letters = 0;
        for (int i = 0; i < typed.length(); i++) {
            char c = typed.charAt(i);
            if (isLatinLetter(c)) { letters++; if (c <= 'Z') ups++; }
        }
        if (letters == 0 || ups == 0) return word;
        if (ups == letters && letters >= 2) return word.toUpperCase(Locale.ROOT);
        if (Character.isUpperCase(typed.charAt(0))) return Character.toUpperCase(word.charAt(0)) + word.substring(1);
        return word;
    }
}
