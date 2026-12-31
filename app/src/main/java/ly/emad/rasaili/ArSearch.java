package ly.emad.rasaili;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * بحث عربي مرن: «اسامة» يلقى «أسامة»، و«حساب» يلقى «حسابك»، بدون تشكيل ولا تطويل.
 * يرجع مواقع النتائج في النص الأصلي باش نلوّنها. كود جافا خالص قابل للاختبار.
 */
final class ArSearch {
    private ArSearch() { }

    /** النص بعد التوحيد، ومع كل حرف موقعه في النص الأصلي. */
    static final class N {
        final String s; final int[] map;
        N(String s, int[] map) { this.s = s; this.map = map; }
    }

    static boolean isMark(char c) {
        return (c >= '\u064B' && c <= '\u065F') || c == '\u0670' || c == '\u0640' // تشكيل وتطويل
                || c == '\u200F' || c == '\u200E' || c == '\u061C' || c == '\u200C' || c == '\u200D';
    }

    static char fold(char c) {
        switch (c) {
            case 'أ': case 'إ': case 'آ': case 'ٱ': return 'ا';
            case 'ة': return 'ه';
            case 'ى': return 'ي';
            case 'ؤ': return 'و';
            case 'ئ': return 'ي';
            case 'ک': return 'ك';
            case 'ی': return 'ي';
        }
        if (c >= '\u0660' && c <= '\u0669') return (char) ('0' + (c - '\u0660'));
        if (c >= '\u06F0' && c <= '\u06F9') return (char) ('0' + (c - '\u06F0'));
        return Character.toLowerCase(c);
    }

    static N norm(String text) {
        if (text == null) text = "";
        StringBuilder b = new StringBuilder(text.length());
        int[] map = new int[text.length()];
        int n = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (isMark(c)) continue;
            b.append(fold(c));
            map[n++] = i;
        }
        int[] m = new int[n];
        System.arraycopy(map, 0, m, 0, n);
        return new N(b.toString(), m);
    }

    private static final java.util.regex.Pattern SPACES = java.util.regex.Pattern.compile("\\s+");

    /** توحيد للمقارنة فقط (أسماء الجهات، الحسابات، الكلمات). */
    static String key(String text) {
        return SPACES.matcher(norm(text).s).replaceAll(" ").trim().toLowerCase(Locale.ROOT);
    }

    /** مواقع كل نتيجة في النص الأصلي: [البداية، النهاية). */
    static List<int[]> find(String text, String query) {
        List<int[]> out = new ArrayList<>();
        String q = key(query);
        if (q.isEmpty() || text == null) return out;
        N n = norm(text);
        int from = 0;
        while (true) {
            int i = n.s.indexOf(q, from);
            if (i < 0) break;
            int end = n.map[i + q.length() - 1] + 1;
            out.add(new int[]{n.map[i], end});
            from = i + q.length();
        }
        return out;
    }

    static boolean contains(String text, String query) { return !find(text, query).isEmpty(); }
}
