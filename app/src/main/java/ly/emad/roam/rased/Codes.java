package ly.emad.roam.rased;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * أكواد ليبيانا والمدار، من مواقع الشركتين الرسمية (libyana.ly و almadar.ly و customercare.almadar.ly، 23 ديسمبر 2026)، وكلها تتعدل.
 * ليبيانا: الرصيد بالدينار ما عندهوش كود مباشر، فنقروه من قائمة *121# («1.الرصيد والصلاحية» في جوال عماد)؛ *222# الإنترنت الباقي وتاريخ الانتهاء؛
 *          *131# الدقايق والرسايل؛ الشحن «120 والرقم السري ثم اتصال» (مكالمة مش USSD).
 * المدار: *111# الرصيد (والبديل *140# ← الرصيد ← قيمة الرصيد)؛ الحصة الحالية قائمة *000# ← «0:الحصة الحالية»، والخيار ينكتب في نافذتها
 *         (*000*0# مكتوب في الموقع لكنه يفتح قائمة شراء الباقات في جوال حقيقي، 24 ديسمبر، فما نطلبوهش)؛ الشحن *112*الرقم السري#.
 * القوائم: سامسونج تفتحها في نافذتها، وحارس يقراها بإذن إمكانية الوصول ويختار خيار الاستعلام بس.
 */
final class Codes {
    private Codes() { }

    static final int LIBYANA = 0, MADAR = 1;
    static final String[] OP_NAME = {"ليبيانا", "المدار"};

    static final int BAL = 0, DATA = 1, MIN = 2, RECH = 3;
    static final String[] KIND_NAME = {"الرصيد", "الإنترنت المتبقي", "الدقائق والرسائل", "شحن ببطاقة"};

    static final String[][] DEFAULTS = {
            {"*121#", "*222#", "*131#", "120V"},
            {"*111#", "*000#", "", "*112*V#"},
    };

    /** لو الكود ما جابش الرقم: قائمة نمشوا فيها ونختاروا خيار الاستعلام. */
    static final String[][] MENU_FALLBACK = {
            {"*121#", "", "", ""},
            {"*140#", "", "", ""},
    };

    /** من وين جا كل كود أصلي، يبان جنبه في الإعدادات. */
    static final String[][] SOURCE = {
            {"موقع ليبيانا · قائمة الخدمات", "موقع ليبيانا · نت للكل", "موقع ليبيانا · قسطها", "موقع ليبيانا · 120 ثم اتصال"},
            {"موقع المدار · الاستعلام عن الرصيد", "موقع المدار · الحصة الحالية", "", "موقع المدار · تعبئة الرصيد"},
    };

    /** كل أكواد الشركة من موقعها الرسمي، للعرض في صفحة الأكواد. {الكود، شنو يدير، "$" لو فيه فلوس}. */
    static final String[][][] ALL = {
            {
                    {"*121#", "قائمة الخدمات: الرصيد والصلاحية، الإنترنت، خدمات أخرى", ""},
                    {"*222#", "الإنترنت المتبقي وتاريخ الانتهاء", ""},
                    {"*222*1#", "كل الباقات المشترك فيها", ""},
                    {"*222*4#", "باقات نت بلس وحصتها", ""},
                    {"*131#", "الدقائق والرسائل والرصيد الإضافي", ""},
                    {"*303#", "نقاطي", ""},
                    {"*444#", "باقات التجوال وحصتها", ""},
                    {"120 + الرقم السري", "شحن ببطاقة (مكالمة)", "$"},
                    {"*122*الرقم*القيمة#", "تحويل رصيد", "$"},
                    {"*121*1*6#", "سلفني", "$"},
                    {"*121*1*5#", "تمديد الصلاحية", "$"},
                    {"*505#", "ماتوقفش (باقات طوارئ)", "$"},
                    {"*555#", "الاشتراك في باقات الإنترنت", "$"},
                    {"*234#", "الاشتراك في نت بلس", "$"},
            },
            {
                    {"*111#", "الرصيد والدين", ""},
                    {"*000#", "قائمة الإنترنت: 0 الحصة الحالية", ""},
                    {"*999#", "قائمة العروض", ""},
                    {"*999*0#", "تفاصيل نت مايتمش", ""},
                    {"*140#", "الخدمة الذاتية: الرصيد، كلمني، حولي", ""},
                    {"*444#", "دعم 4G و5G وeSIM", ""},
                    {"*091#", "رسالة فيها كل الأكواد", ""},
                    {"*112*الرقم السري#", "شحن ببطاقة", "$"},
                    {"*140*5#", "رصيد في وقته (سلفة)", "$"},
                    {"*140*4*4#", "عبي لغيرك", "$"},
                    {"*001#", "حصتي معاك", "$"},
            },
    };

    /** كود قديم في حارس طلع غلط: *000*0# يفتح «الباقات الأساسية / باقات 5G» مش الحصة. */
    static final String OLD_MADAR_DATA = "*000*0#";

    /** قائمة خيارها ما يتطلبش متسلسل (*000*0#): ينكتب في نافذة الشركة المفتوحة بس. */
    static boolean windowOnly(String root) { return "*000#".equals(root); }

    /** «*000# › 0» للقوائم اللي خيارها ينكتب في نافذتها، و*121*1# للباقي. */
    static String path(String root, java.util.List<String> picks) {
        if (picks == null || picks.isEmpty()) return root;
        if (!windowOnly(root)) return Ussd.chained(root, picks);
        StringBuilder b = new StringBuilder(root);
        for (String p : picks) b.append(" › ").append(Ussd.num(p));
        return b.toString();
    }

    static String menuFallback(int op, int kind) {
        if (op < 0 || op > 1 || kind < 0 || kind > 3) return "";
        return MENU_FALLBACK[op][kind];
    }

    /** كود يتطلب بمكالمة (زي 120 والرقم السري متاع ليبيانا) مش USSD. */
    static boolean isCall(String code) {
        return code != null && code.matches("[0-9V]+");
    }

    static String def(int op, int kind) {
        if (op < 0 || op > 1 || kind < 0 || kind > 3) return "";
        return DEFAULTS[op][kind];
    }

    /** كود USSD: يبدأ بـ * ولا # وينتهي بـ #، ولا رقم مكالمة للشحن (120V). V (رقم الكرت) مرة وحدة في كود الشحن بس. */
    static boolean valid(String code, int kind) {
        if (code == null) return false;
        String c = code.trim();
        if (c.isEmpty()) return kind != RECH; // كود فاضي = ما نسألوش عن هالحاجة
        boolean ussd = c.matches("[*#][0-9*#V]*#");
        boolean call = kind == RECH && c.matches("[0-9]{2,6}V[0-9]*");
        if (!ussd && !call) return false;
        int v = c.length() - c.replace("V", "").length();
        return kind == RECH ? v == 1 : v == 0;
    }

    static String clean(String code) {
        if (code == null) return "";
        return Parser.digits(code).trim().toUpperCase(Locale.ROOT).replace(" ", "").replace("X", "V");
    }

    /** رقم الكرت: أرقام بس، من 10 لين 20 (ليبيانا والمدار 13). */
    static boolean validCard(String card) {
        return card != null && card.matches("\\d{10,20}");
    }

    static String build(String code, String card) {
        return code.replace("V", card);
    }

    /** يطلع رقم الكرت من نص الكاميرا: 13 رقم متتالية (ولو مفصولة بمسافات ولا شرطات). */
    static String cardFromText(String text) {
        if (text == null) return null;
        String t = Parser.digits(text)
                .replace('O', '0').replace('o', '0').replace('I', '1').replace('l', '1').replace('|', '1');
        Matcher m = Pattern.compile("\\d[\\d \\-]{8,30}\\d").matcher(t);
        String best = null;
        while (m.find()) {
            String d = m.group().replaceAll("[ \\-]", "");
            if (d.length() == 13) return d;
            if (d.length() >= 12 && d.length() <= 16 && best == null) best = d;
        }
        return best;
    }

    /** الشركة من رمز الشبكة (606-00 ليبيانا، 606-01 المدار) ولا من الاسم. -1 لو ما نعرفوش. */
    static int operatorOf(String mcc, String mnc, String name) {
        if ("606".equals(mcc) && mnc != null) {
            String n = mnc.replaceFirst("^0+(?=\\d)", "");
            if ("0".equals(n)) return LIBYANA;
            if ("1".equals(n)) return MADAR;
        }
        String s = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (s.contains("libyana") || s.contains("ليبيانا")) return LIBYANA;
        if (s.contains("madar") || s.contains("مدار")) return MADAR;
        return -1;
    }

    /** بادئة الرقم: 091/093 المدار، 092/094 ليبيانا. */
    static int operatorOfNumber(String number) {
        if (number == null) return -1;
        String d = number.replaceAll("\\D", "");
        if (d.startsWith("218")) d = "0" + d.substring(3);
        if (!d.startsWith("0") && d.length() == 9) d = "0" + d;
        if (d.startsWith("091") || d.startsWith("093")) return MADAR;
        if (d.startsWith("092") || d.startsWith("094")) return LIBYANA;
        return -1;
    }
}
