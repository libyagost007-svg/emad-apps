package ly.emad.retry;

/** الزمن بين محاولة وأخرى بالميلي ثانية: من عُشر الثانية إلى ساعة. جافا خالصة ليسهل اختبارها. */
final class Gap {
    private Gap() {}

    static final int MIN = 100, MAX = 3_600_000, DEF = 20_000;
    /** تحت هذا الزمن نراقب الشاشة بخطوات أقصر حتى لا يضيع الوقت المختار. */
    static final int FAST = 3000;

    /** القيمة الجديدة إن وُجدت، وإلا فالقديمة المحفوظة بالثواني كما هي (20 تبقى 20 ثانية). */
    static int stored(int ms, int oldSeconds) {
        return ms > 0 ? Math.max(MIN, Math.min(MAX, ms)) : Math.max(3, Math.min(3600, oldSeconds)) * 1000;
    }

    /** نص بالثواني («0.5» أو «٠٫٥» أو «0,5») إلى ميلي ثانية، أو -1 إن لم يكن رقمًا. */
    static int parse(CharSequence s) {
        StringBuilder b = new StringBuilder();
        boolean dot = false, digit = false;
        for (int i = 0; s != null && i < s.length(); i++) {
            char c = s.charAt(i);
            int d = Character.digit(c, 10);
            if (d >= 0) { b.append(d); digit = true; }
            else if ((c == '.' || c == ',' || c == '٫' || c == '،') && !dot) { b.append('.'); dot = true; }
            else if (!Character.isWhitespace(c)) return -1;
        }
        if (!digit || b.length() > 12) return -1;
        return (int) Math.min(Integer.MAX_VALUE, Math.round(Double.parseDouble(b.toString()) * 1000));
    }

    /** الرقم وحده بالثواني، بمنزلتين عشريتين على الأكثر. */
    static String num(long ms) {
        long h = Math.round(ms / 10.0);
        if (h % 100 == 0) return String.valueOf(h / 100);
        return h / 100 + "." + (h % 10 == 0 ? String.valueOf(h % 100 / 10) : (h % 100 < 10 ? "0" : "") + h % 100);
    }

    /** «0.5 ثانية»، «ثانية واحدة»، «ثانيتان»، «5 ثوانٍ»، «20 ثانية». */
    static String label(long ms) { return words(ms, "ثانيتان"); }

    /** بعد «كل»: «كل ثانيتين». */
    static String every(long ms) { return "كل " + (num(ms).equals("1") ? "ثانية" : words(ms, "ثانيتين")); }

    private static String words(long ms, String two) {
        String n = num(ms);
        if (n.equals("1")) return "ثانية واحدة";
        if (n.equals("2")) return two;
        if (n.indexOf('.') < 0 && n.length() <= 2) {
            int v = Integer.parseInt(n);
            if (v >= 3 && v <= 10) return v + " ثوانٍ";
        }
        return n + " ثانية";
    }

    /** الزمن الفعلي أطول من المختار فرقًا يستحق الذكر؟ */
    static boolean slower(long real, long chosen) { return real > chosen + Math.max(100, chosen * 15 / 100); }
}
