package ly.emad.roam.rased;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * قوائم USSD (زي *121# متاع ليبيانا و*000# متاع المدار): نقروا خياراتها ونختاروا خيار الاستعلام بس،
 * ونطلبوه بالكود المتسلسل (*121# ثم الخيار 2 = *121*2#)، نفس طريقة الشركتين في أكوادهم (*121*1*6# ، *140*5#).
 * أي خيار فيه فلوس ولا تغيير (شحن، تحويل، سلفة، اشتراك، تفعيل، تمديد…) ما ينختارش أبدًا.
 */
final class Menu {
    private Menu() { }

    static final int MAX_DEPTH = 3;

    static final class Opt {
        final int n; final String label;
        Opt(int n, String label) { this.n = n; this.label = label; }
        @Override public String toString() { return n + "|" + label; }
    }

    private static final Pattern LINE = Pattern.compile("(?m)^\\s*(\\d{1,2})\\s*[.\\-)\\u066B:]\\s*(\\S.*)$");

    /** خيارات القائمة: «1. الرصيد» ولا «1- الرصيد» ولا «1) الرصيد» (والأرقام العربية تتحول قبل). */
    static List<Opt> options(String text) {
        List<Opt> out = new ArrayList<>();
        if (text == null) return out;
        Matcher m = LINE.matcher(Parser.digits(text));
        while (m.find()) {
            try { out.add(new Opt(Integer.parseInt(m.group(1)), m.group(2).trim())); } catch (NumberFormatException ignored) { }
        }
        return out;
    }

    /** كلمات أي خيار فيه فلوس ولا يغيّر حاجة في الخط. */
    private static final String[] BLOCK = {
            "شحن", "تعبئة", "تعبيه", "عبي", "عبّي", "تحويل", "حول", "حوّل", "سلف", "سلفة", "سلفني", "في وقته",
            "اشتراك", "اشترك", "تفعيل", "فعّل ", "إيقاف", "ايقاف", "الغاء", "إلغاء", "شراء", "اشتري", "شري",
            "تمديد", "مدد", "هدية", "اهدي", "أهدي", "لغيرك", "تبرع", "طوارئ", "ماتوقفش", "سداد", "دفع", "ادفع",
            "تغيير", "غير ", "ترقية", "ترقيه", "تجديد", "جدد", "طلب", "اطلب", "حجز", "كلمني", "رنات", "نغمة",
            "recharge", "top up", "topup", "transfer", "subscribe", "activate", "buy", "loan", "renew", "upgrade", "cancel"};

    /** خيارات ما فيها رقم نبوه أبدًا: اللغة، الرجوع، القائمة الرئيسية. */
    private static final String[] NEVER = {"اللغة", "لغة", "language", "langue", "رجوع", "عودة", "ارجع", "back", "previous",
            "القائمة الرئيسية", "الرئيسية", "main menu", "خروج", "exit", "المزيد", "more", "next", "التالي"};

    static boolean never(String label) {
        String s = label.toLowerCase(java.util.Locale.ROOT);
        for (String b : NEVER) if (s.contains(b)) return true;
        return false;
    }

    static boolean blocked(String label) {
        String s = label.toLowerCase(java.util.Locale.ROOT);
        for (String b : BLOCK) if (s.contains(b)) return true;
        return false;
    }

    /** نقاط الخيار حسب اللي نبوه (الرصيد ولا الإنترنت). صفر = ما يناسبش. */
    static int score(String label, int kind) {
        if (blocked(label) || never(label)) return 0;
        String s = label.toLowerCase(java.util.Locale.ROOT);
        int p = 0;
        // ليبيانا *131#: «1.استفسار 2.اللغة»
        if (s.contains("استعلام") || s.contains("استفسار") || s.contains("inquiry") || s.contains("enquiry") || s.contains("check")) p += 2;
        if (kind == Codes.BAL) {
            if (s.contains("رصيد") || s.contains("balance") || s.contains("credit")) p += 3;
            if (s.contains("قيمة")) p += 2;
        } else if (kind == Codes.DATA) {
            if (s.contains("الحصة") || s.contains("حصتي") || s.contains("حصة") || s.contains("حصتك") || s.contains("حصص")) p += 4;
            if (s.contains("رصيد الانترنت") || s.contains("رصيد الإنترنت") || s.contains("رصيد النت") || s.contains("رصيد الباقة")) p += 3;
            if (s.contains("المتبقي") || s.contains("الباقي") || s.contains("المتبقية")) p += 2;
            if (s.contains("باقتي") || s.contains("باقاتي") || s.contains("باقتك") || s.contains("باقاتك") || s.contains("الحالية")) p += 2;
            if (s.contains("متبقي") || s.contains("remaining") || s.contains("quota") || s.contains("usage")) p += 2;
            if (s.contains("انترنت") || s.contains("إنترنت") || s.contains("internet") || s.contains("data")) p += 1;
        } else if (kind == Codes.MIN) {
            if (s.contains("دقائق") || s.contains("دقايق") || s.contains("رسائل") || s.contains("مكالمات")) p += 3;
        }
        return p;
    }

    /** الخيار اللي نطلبوه، ولا null لو ما فيش خيار استعلام مناسب. رقمه ممكن يكون 0 (المدار *000#: «0:الحصة الحالية»). */
    static Opt best(List<Opt> opts, int kind) {
        Opt best = null;
        int bestScore = 0;
        for (Opt o : opts) {
            int sc = score(o.label, kind);
            if (sc > bestScore) { bestScore = sc; best = o; }
        }
        return best;
    }

    /** رقم الخيار اللي نطلبوه، ولا -1 لو ما فيش خيار استعلام مناسب (0 خيار عادي). */
    static int pick(List<Opt> opts, int kind) {
        Opt o = best(opts, kind);
        return o == null ? -1 : o.n;
    }

    /** خيارات قائمة «للاستفسار عن…» اللي نسألوا عليها: كلها إلا الرجوع واللغة وأمثالهم. */
    static List<Opt> inquiries(String text) {
        List<Opt> out = new ArrayList<>();
        for (Opt o : options(text)) if (!never(o.label)) out.add(o);
        return out;
    }

    /** *121# + 2 = *121*2# ، *140*4# + 2 = *140*4*2#. */
    static String chain(String code, int n) {
        if (code == null || !code.endsWith("#") || code.length() < 2) return null;
        return code.substring(0, code.length() - 1) + "*" + n + "#";
    }

    /** أسماء الخيارات للعرض لو ما لقيناش خيار مناسب. */
    static String labels(List<Opt> opts) {
        StringBuilder b = new StringBuilder();
        for (Opt o : opts) { if (b.length() > 0) b.append("، "); b.append(o.n).append(" ").append(o.label); }
        return b.toString();
    }
}
