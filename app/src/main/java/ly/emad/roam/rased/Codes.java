package ly.emad.roam.rased;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * أكواد ليبيانا والمدار، من مواقع الشركتين الرسمية (libyana.ly و customercare.almadar.ly، 22 ديسمبر 2026)، وكلها تتعدل.
 * ليبيانا: الرصيد بالدينار ما عندهوش كود مباشر، فنقروه من قائمة *121#؛ *222# الإنترنت الباقي وتاريخ الانتهاء؛
 *          *131# الدقايق والرسايل؛ الشحن «120 والرقم السري ثم اتصال» (مكالمة مش USSD).
 * المدار: *111# الرصيد؛ *000*0# الحصة مباشرة، ولو ما ردّش قائمة *000# ← «الحصة الحالية»؛ الشحن *112*الرقم السري#.
 */
final class Codes {
    private Codes() { }

    static final int LIBYANA = 0, MADAR = 1;
    static final String[] OP_NAME = {"ليبيانا", "المدار"};

    static final int BAL = 0, DATA = 1, MIN = 2, RECH = 3;
    static final String[] KIND_NAME = {"الرصيد", "الإنترنت الباقي", "الدقايق والرسايل", "تعبئة بكرت"};

    static final String[][] DEFAULTS = {
            {"*121#", "*222#", "*131#", "120V"},
            {"*111#", "*000*0#", "", "*112*V#"},
    };

    /** لو الكود ما جابش الرقم: قائمة نمشوا فيها ونختاروا خيار الاستعلام. */
    static final String[][] MENU_FALLBACK = {
            {"*121#", "", "", ""},
            {"*140#", "*000#", "", ""},
    };

    /** من وين جا كل كود أصلي، يبان جنبه في الإعدادات. */
    static final String[][] SOURCE = {
            {"موقع ليبيانا · قائمة الخدمات", "موقع ليبيانا · نت للكل", "موقع ليبيانا · قسطها", "موقع ليبيانا · 120 ثم اتصال"},
            {"موقع المدار", "موقع المدار · الحصة الحالية", "", "موقع المدار"},
    };

    /** كل أكواد الشركة من موقعها الرسمي، للعرض في صفحة الأكواد. {الكود، شنو يدير، "$" لو فيه فلوس}. */
    static final String[][][] ALL = {
            {
                    {"*222#", "الإنترنت الباقي وتاريخ الانتهاء", ""},
                    {"*222*1#", "كل الباقات اللي مشترك فيها", ""},
                    {"*131#", "الدقايق والرسايل الباقية", ""},
                    {"*626#", "رصيد باقة ماكس", ""},
                    {"*444#", "باقات التجوال وحصتها", ""},
                    {"*121#", "قائمة الخدمات (منها الرصيد)", ""},
                    {"120 + الرقم السري", "تعبئة بكرت (مكالمة)", "$"},
                    {"*122*الرقم*القيمة#", "تحويل رصيد", "$"},
                    {"*121*1*6#", "سلفني", "$"},
                    {"*505#", "ماتوقفش (باقات طوارئ)", "$"},
                    {"*555#", "اشتراك باقات النت", "$"},
                    {"*234#", "اشتراك نت بلس", "$"},
                    {"*121*1*5#", "تمديد الصلاحية", "$"},
            },
            {
                    {"*111#", "الرصيد والدين", ""},
                    {"*000*0#", "الحصة مباشرة (يتجرب)", ""},
                    {"*000#", "قائمة الحصة الحالية", ""},
                    {"*999#", "العروض وتفاصيل الباقة", ""},
                    {"*001#", "حصتي معاك", ""},
                    {"*091#", "رسالة فيها كل الأكواد", ""},
                    {"*112*الرقم السري#", "تعبئة بكرت", "$"},
                    {"*140*5#", "رصيد في وقته (سلفة)", "$"},
                    {"*140#", "عبي لغيرك، تحويل، تمديد الصلاحية", "$"},
            },
    };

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
