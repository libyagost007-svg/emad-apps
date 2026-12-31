package ly.emad.rasaili;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * بحث ذكي: «خصم فوق 100 ديسمبر» أو «إيداع اكثر من 500» أو «تحت 50» أو نص عادي.
 * كود جافا خالص قابل للاختبار.
 */
final class SearchQuery {
    double min = Double.NaN, max = Double.NaN;
    int month = -1;      // 0..11
    int year = -1;
    int direction = 0;   // 1 إيداع، -1 خصم
    String text = "";

    private static final String[][] MONTHS = {
            {"يناير", "جانفي", "أي النار", "اي النار", "january", "jan"},
            {"فبراير", "فيفري", "النوار", "february", "feb"},
            {"مارس", "الربيع", "march", "mar"},
            {"أبريل", "ابريل", "إبريل", "الطير", "april", "apr"},
            {"مايو", "ماي", "الماء", "may"},
            {"يونيو", "جوان", "الصيف", "june", "jun"},
            {"يوليو", "جويلية", "ناصر", "july", "jul"},
            {"أغسطس", "اغسطس", "أوت", "هانيبال", "august", "aug"},
            {"سبتمبر", "الفاتح", "september", "sep"},
            {"أكتوبر", "اكتوبر", "التمور", "october", "oct"},
            {"نوفمبر", "الحرث", "november", "nov"},
            {"ديسمبر", "الكانون", "december", "dec"}};

    boolean isSmart() { return !Double.isNaN(min) || !Double.isNaN(max) || month >= 0 || direction != 0; }

    static SearchQuery parse(String raw) {
        SearchQuery q = new SearchQuery();
        String s = " " + Parse.norm(raw == null ? "" : raw).trim().toLowerCase(Locale.ROOT) + " ";
        // الشهور (الأطول أولاً حتى لا تبتلع «ماي» كلمة «مايو»)
        outer:
        for (int len = 3; len >= 1; len--) {
            for (int m = 0; m < 12; m++) for (String name : MONTHS[m]) {
                if (name.split(" ").length != len && !(len == 1 && name.split(" ").length == 1)) continue;
                String key = " " + name.toLowerCase(Locale.ROOT) + " ";
                int i = s.indexOf(key);
                if (i >= 0) { q.month = m; s = s.substring(0, i) + " " + s.substring(i + key.length()); break outer; }
            }
        }
        java.util.regex.Matcher y = java.util.regex.Pattern.compile(" (20\\d\\d) ").matcher(s);
        if (y.find()) { q.year = Integer.parseInt(y.group(1)); s = s.substring(0, y.start()) + " " + s.substring(y.end()); }
        String[][] gt = {{"اكثر من", "أكثر من", "فوق", "اكبر من", "أكبر من", "more than", "over", ">"}, {"اقل من", "أقل من", "تحت", "اصغر من", "أصغر من", "less than", "under", "<"}};
        for (int k = 0; k < 2; k++) for (String w : gt[k]) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(w) + "\\s*(\\d+(?:[.,]\\d+)?)").matcher(s);
            if (m.find()) {
                double v = Parse.num(m.group(1).replace(',', '.'));
                if (k == 0) q.min = v; else q.max = v;
                s = s.substring(0, m.start()) + " " + s.substring(m.end());
            }
        }
        String[] debit = {"خصم", "خصومات", "الخصومات", "سحب", "مصروف", "مصروفات"};
        String[] credit = {"إيداع", "ايداع", "ايداعات", "إيداعات", "الإيداعات", "راتب", "دخل"};
        List<String> rest = new ArrayList<>();
        for (String w : s.trim().split("\\s+")) {
            if (w.isEmpty()) continue;
            boolean used = false;
            for (String d : debit) if (w.equals(d)) { q.direction = -1; used = true; }
            for (String c : credit) if (w.equals(c)) { q.direction = 1; used = true; }
            if (!used) rest.add(w);
        }
        q.text = String.join(" ", rest);
        return q;
    }

    /** هل تطابق رسالة بهذا النص وهذا التاريخ؟ */
    boolean matches(String body, String sender, long date) {
        String name = (sender == null ? "" : sender).toLowerCase(Locale.ROOT);
        for (String w : words()) if (!name.contains(w) && !has(body, w)) return false;
        return rest(body, date);
    }

    /** كلمات النص العادي (بدون أي كلمة إذا كان البحث بالمبلغ أو التاريخ فقط). */
    String[] words() { return text.isEmpty() ? new String[0] : text.split(" "); }

    /** الشهر والسنة والمبلغ ونوع الحركة. */
    boolean rest(String body, long date) {
        if (month >= 0 || year >= 0) {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(date);
            if (month >= 0 && c.get(Calendar.MONTH) != month) return false;
            if (year >= 0 && c.get(Calendar.YEAR) != year) return false;
        }
        if (direction != 0 || !Double.isNaN(min) || !Double.isNaN(max)) {
            String t = Parse.norm(body);
            double a = Parse.amount(t);
            if (Double.isNaN(a)) return false;
            if (direction != 0 && Parse.direction(t) != direction) return false;
            if (!Double.isNaN(min) && a <= min) return false;
            if (!Double.isNaN(max) && a >= max) return false;
        }
        return true;
    }

    /**
     * نفس نتيجة Parse.norm(body).toLowerCase().contains(w) لكن بدون نسخ نص كل رسالة مع كل حرف.
     * w موحّدة وصغيرة من parse.
     */
    static boolean has(String body, String w) {
        if (body == null) return w.isEmpty();
        int n = body.length(), k = w.length();
        if (k == 0) return true;
        char w0 = w.charAt(0);
        for (int i = 0; i < n; i++) {
            char c = body.charAt(i);
            if (c == '\u0130' || c == '\u03A3') return Parse.norm(body).toLowerCase(Locale.ROOT).contains(w); // حروف يتغيّر طولها أو شكلها حسب مكانها
            if (low(c) != w0) continue;
            int j = i + 1, m = 1;
            while (m < k && j < n) {
                char d = body.charAt(j);
                if (d == '\u0130' || d == '\u03A3') return Parse.norm(body).toLowerCase(Locale.ROOT).contains(w);
                char e = low(d);
                if (e != 0 || d == 0) { if (e != w.charAt(m)) break; m++; }
                j++;
            }
            if (m == k) return true;
        }
        return false;
    }

    /** حرف واحد بعد Parse.norm والتصغير. 0 = حرف اتجاه يُحذف. */
    private static char low(char c) {
        if (c < 128) return c >= 'A' && c <= 'Z' ? (char) (c + 32) : c;
        if (c >= '\u0600' && c <= '\u06FF') {
            if (c >= '\u0660' && c <= '\u0669') return (char) ('0' + (c - '\u0660'));
            if (c >= '\u06F0' && c <= '\u06F9') return (char) ('0' + (c - '\u06F0'));
            if (c == '\u066B') return '.';
            if (c == '\u066C') return ',';
            if (c == '\u061C') return 0;
            return c;
        }
        if (c == '\u200F' || c == '\u200E') return 0;
        return Character.toLowerCase(c);
    }
}
