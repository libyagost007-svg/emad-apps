package ly.emad.sada;

import java.util.List;

/** قواعد التسجيل: الكل، أو أرقام/أسماء معيّنة بس، أو الكل إلا ناس معيّنين. منطق خالص (يُختبر بدون جهاز). */
public final class Rules {
    private Rules() {}

    public static final int ALL = 0, ONLY = 1, EXCEPT = 2;

    /** آخر 9 أرقام (يتجاهل +218 و 0 والمسافات). */
    public static String digits(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (char ch : s.toCharArray()) {
            if (ch >= '0' && ch <= '9') b.append(ch);
            else if (ch >= '٠' && ch <= '٩') b.append((char) ('0' + (ch - '٠')));
        }
        String d = b.toString();
        return d.length() > 9 ? d.substring(d.length() - 9) : d;
    }

    /** هل الشخص (رقم و/أو اسم) موجود في القائمة؟ */
    public static boolean listed(List<String> list, String number, String name) {
        String dn = digits(number);
        String nn = Transcripts.norm(name);
        for (String e : list) {
            if (e == null || e.trim().isEmpty()) continue;
            String de = digits(e);
            if (de.length() >= 3 && !dn.isEmpty() && de.equals(dn)) return true;
            String ne = Transcripts.norm(e);
            if (!ne.isEmpty() && de.length() < 3 && ne.equals(nn)) return true;
        }
        return false;
    }

    public static boolean shouldRecord(int mode, List<String> list, String number, String name) {
        if (mode == ONLY) return listed(list, number, name);
        if (mode == EXCEPT) return !listed(list, number, name);
        return true;
    }

    /** التنظيف التلقائي: يرجع التسجيلات القديمة اللي تنمسح (المفضلة ما تنمسحش أبداً). */
    public static <T> java.util.List<T> toClean(List<T> recs, long now, int days, java.util.function.Function<T, Long> time,
                                                  java.util.function.Function<T, Boolean> fav) {
        java.util.List<T> out = new java.util.ArrayList<>();
        if (days <= 0) return out;
        long cutoff = now - days * 86_400_000L;
        for (T r : recs) if (time.apply(r) < cutoff && !fav.apply(r)) out.add(r);
        return out;
    }
}
