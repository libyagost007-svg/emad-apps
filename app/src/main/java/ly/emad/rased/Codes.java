package ly.emad.rased;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * أكواد ليبيانا والمدار. الأصلية من مواقع الشركتين الرسمية (ديسمبر 2026)، وكلها تتعدل من الإعدادات.
 * ليبيانا: *121# الباقات، *222# الإنترنت الباقي، *131# الدقايق والرسايل، الشحن *120*الكرت# (120 + الرقم السري).
 * المدار: *111# الرصيد، الشحن *112*الرقم السري#.
 */
final class Codes {
    private Codes() { }

    static final int LIBYANA = 0, MADAR = 1;
    static final String[] OP_NAME = {"ليبيانا", "المدار"};

    static final int BAL = 0, DATA = 1, MIN = 2, RECH = 3;
    static final String[] KIND_NAME = {"الرصيد والباقات", "الإنترنت الباقي", "الدقايق والرسايل", "تعبئة بكرت"};

    static final String[][] DEFAULTS = {
            {"*121#", "*222#", "*131#", "*120*V#"},
            {"*111#", "", "", "*112*V#"},
    };

    /** من وين جا كل كود أصلي، يبان جنبه في الإعدادات. */
    static final String[][] SOURCE = {
            {"موقع ليبيانا", "موقع ليبيانا", "موقع ليبيانا · قسطها", "موقع ليبيانا"},
            {"موقع المدار", "", "", "موقع المدار"},
    };

    static String def(int op, int kind) {
        if (op < 0 || op > 1 || kind < 0 || kind > 3) return "";
        return DEFAULTS[op][kind];
    }

    /** كود USSD: يبدأ بـ * ولا # وينتهي بـ #، وV (رقم الكرت) مرة وحدة في كود الشحن بس. */
    static boolean valid(String code, int kind) {
        if (code == null) return false;
        String c = code.trim();
        if (c.isEmpty()) return kind != RECH; // كود فاضي = ما نسألوش عن هالحاجة
        if (!c.matches("[*#][0-9*#V]*#")) return false;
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
