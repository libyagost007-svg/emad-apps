package ly.emad.sada;

/** أرقام ليبيا: 0912345678 و912345678 و+218912345678 و00218912345678 كلها نفس الرقم. */
public final class Phone {
    private Phone() {}

    static String digits(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (char ch : s.toCharArray()) {
            if (ch >= '0' && ch <= '9') b.append(ch);
            else if (ch >= '٠' && ch <= '٩') b.append((char) ('0' + (ch - '٠')));
            else if (ch >= '۰' && ch <= '۹') b.append((char) ('0' + (ch - '۰')));
        }
        return b.toString();
    }

    /** الرقم بدون كود الدولة وبدون الصفر الأول: 912345678. */
    static String key(String s) {
        String d = digits(s);
        if (d.startsWith("00218")) d = d.substring(5);
        else if (d.startsWith("218") && d.length() >= 11) d = d.substring(3);
        while (d.startsWith("0")) d = d.substring(1);
        return d;
    }

    /** الصيغة المحلية للعرض وأسماء الملفات: 0912345678. الأرقام الدولية الثانية تقعد كما هي. */
    static String local(String s) {
        if (s == null || s.trim().isEmpty()) return "";
        String raw = s.trim(), d = digits(raw);
        if (d.isEmpty()) return raw;
        boolean libya = d.startsWith("00218") || (d.startsWith("218") && d.length() >= 11) || (!raw.startsWith("+") && !d.startsWith("00"));
        if (!libya) return (raw.startsWith("+") ? "+" : "") + d;
        String k = key(d);
        return k.isEmpty() ? d : "0" + k;
    }

    /** كلام البحث شكله رقم؟ (أرقام مع مسافات أو + أو -) */
    static boolean looksLikeNumber(String q) {
        if (q == null) return false;
        String t = q.trim();
        if (t.isEmpty()) return false;
        int dg = 0;
        for (char ch : t.toCharArray()) {
            if (Character.isDigit(ch)) dg++;
            else if (ch != '+' && ch != ' ' && ch != '-' && ch != '(' && ch != ')') return false;
        }
        return dg >= 3;
    }

    /** يلقى الرقم المكتوب جوّا رقم التسجيل، بكود ليبيا ولا بدونه. */
    static boolean matches(String number, String query) {
        String qk = key(query), nk = key(number);
        if (qk.length() < 3 || nk.isEmpty()) return false;
        return nk.contains(qk);
    }
}
