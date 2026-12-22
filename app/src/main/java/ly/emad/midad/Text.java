package ly.emad.midad;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** أدوات نص قابلة للاختبار: الاختصارات، رمز التحقق، الأرقام، والكلمة الحالية. */
public final class Text {
    private Text() { }

    static final String[][] DEFAULT_SHORTCUTS = {
            {"سع", "السلام عليكم ورحمة الله وبركاته"},
            {"وع", "وعليكم السلام ورحمة الله وبركاته"},
            {"ان", "إن شاء الله"},
            {"جز", "جزاك الله خيراً"},
            {"صلع", "صلى الله عليه وسلم"},
            {"مشكور", "مشكور، يعطيك العافية"},
            {"تحية", "تحية طيبة وبعد،"},
            {"brb", "be right back"},
    };

    /** إن كانت الكلمة الأخيرة اختصاراً يرجع العبارة، وإلا null. */
    public static String expand(Map<String, String> shortcuts, String word) {
        if (word == null || word.isEmpty()) return null;
        return shortcuts.get(word);
    }

    /** الكلمة قبل المؤشر (حروف عربية/لاتينية/أرقام فقط). */
    public static String currentWord(CharSequence before) {
        if (before == null) return "";
        int i = before.length();
        while (i > 0 && isWordChar(before.charAt(i - 1))) i--;
        return before.subSequence(i, before.length()).toString();
    }

    /** الكلمة السابقة للكلمة الحالية. */
    public static String previousWord(CharSequence before) {
        if (before == null) return null;
        String s = before.toString();
        int i = s.length();
        while (i > 0 && isWordChar(s.charAt(i - 1))) i--;
        while (i > 0 && !isWordChar(s.charAt(i - 1))) i--;
        int end = i;
        while (i > 0 && isWordChar(s.charAt(i - 1))) i--;
        return end > i ? s.substring(i, end) : null;
    }

    public static boolean isWordChar(char c) {
        return Character.isLetterOrDigit(c) || c == '\'' || (c >= '\u064B' && c <= '\u0652') || c == '\u0640';
    }

    public static boolean isArabic(String s) {
        for (int i = 0; i < s.length(); i++) { char c = s.charAt(i); if (c >= '\u0600' && c <= '\u06FF') return true; }
        return false;
    }

    public static String arabicDigits(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) b.append(c >= '0' && c <= '9' ? (char) ('٠' + (c - '0')) : c);
        return b.toString();
    }

    // رمز التحقق: نفس منطق «رسائلي»
    private static final Pattern CODE_WORD = Pattern.compile(
            "(رمز|الرمز|كود|الكود|التحقق|تحقق|التفعيل|كلمة المرور|لمرة واحدة|code|otp|passcode|verification|pin)", Pattern.CASE_INSENSITIVE);
    private static final Pattern DIGITS = Pattern.compile("(?<![\\d.,*#+\\-/:])(\\d{4,8})(?![\\d.,*#/:]\\d|\\d)");

    public static String otp(String body) {
        if (body == null) return null;
        StringBuilder n = new StringBuilder();
        for (char c : body.toCharArray()) n.append(c >= '٠' && c <= '٩' ? (char) ('0' + (c - '٠')) : c);
        String t = n.toString();
        Matcher kw = CODE_WORD.matcher(t);
        if (!kw.find()) return null;
        if (t.matches("(?s).*(خصم|إيداع|ايداع|راتب|debited|credited).*") && !t.matches("(?s).*(رمز التحقق|otp|verification code).*")) return null;
        String cleaned = t.replaceAll("\\d{1,4}[-/]\\d{1,2}[-/]\\d{1,4}", " ");
        String best = null; int bestDist = Integer.MAX_VALUE;
        Matcher m = DIGITS.matcher(cleaned);
        while (m.find()) {
            int d = Math.abs(m.start() - kw.start());
            if (d < bestDist) { bestDist = d; best = m.group(1); }
        }
        return best;
    }
}
