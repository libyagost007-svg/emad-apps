package ly.emad.cards;

import java.util.ArrayList;
import java.util.List;

/**
 * المصارف وأوامرها. P = الرقم السري، V = قيمة الكرت.
 * لا تُضف أمرًا هنا إلا من مصدر رسمي: الرمز نفسه قد يعني شيئًا آخر في مصرف آخر
 * (مثلًا 33 في مصرف الأمان هو الدفع لتاجر، لا شراء كرت).
 */
final class Banks {

    static final int MADAR = 0;
    static final int LIBYANA = 1;
    static final int LTT = 2;
    static final String[] OPERATOR_LOGOS = {"op_madar", "op_libyana", "op_ltt"};
    static final String[] OPERATORS = {"المدار الجديد", "ليبيانا", "ليبيا للاتصالات"};
    private static final String[] OPERATORS_AR = {"المدار الجديد", "ليبيانا", "ليبيا للاتصالات"};
    private static final String[] OPERATORS_EN = {"Almadar", "Libyana", "LTT"};
    private static boolean english;

    static void useEnglish(boolean en) {
        english = en;
        System.arraycopy(en ? OPERATORS_EN : OPERATORS_AR, 0, OPERATORS, 0, OPERATORS.length);
    }

    private static final java.util.Map<String, String> EN = new java.util.HashMap<>();
    static {
        EN.put("jumhouria", "Jumhouria Bank");
        EN.put("ncb", "National Commercial Bank");
        EN.put("wahda", "Wahda Bank");
        EN.put("nab", "North Africa Bank");
        EN.put("bcd", "Bank of Commerce & Development");
        EN.put("sahara", "Sahara Bank");
        EN.put("nuran", "Nuran Bank");
        EN.put("aman", "Aman Bank");
        EN.put("seraj", "Al Seraj Islamic Bank");
        EN.put("yaqeen", "Yaqeen Bank");
        EN.put("waha", "Al Waha Bank");
        EN.put("lib", "Libyan Islamic Bank");
        EN.put("other", "Other bank");
    }

    /** الفئات الشائعة. المتاح فعلًا يحدده المصرف، ويمكن كتابة قيمة أخرى. */
    static final int[][] VALUES = {
            {5, 10, 20, 100},
            {5, 10, 30, 100},
            {5, 10, 20, 30, 100}};

    static final int READY = 0;     // الصيغة منشورة بوضوح
    static final int CHECK = 1;     // الرموز منشورة والصيغة تحتمل أكثر من قراءة
    static final int MISSING = 2;   // لا يوجد أمر شراء منشور، يُضاف يدويًا

    static final class Bank {
        final String id;
        final String name;
        final String number;
        final String[] commands; // بترتيب OPERATORS، وفارغ إن لم يُعرف
        final int state;

        Bank(String id, String nameAr, String number, int state, String... commands) {
            String name = english && EN.containsKey(id) ? EN.get(id) : nameAr;
            this.id = id;
            this.name = name;
            this.number = number;
            this.state = state;
            this.commands = commands;
        }
    }

    private static final String[] STAR = {"P*31*V", "P*32*V", "P*33*V"};
    private static final String[] NONE = {"", "", ""};

    private Banks() {}

    /** رقم مركز الاتصال الرسمي لكل مصرف (من موقع المصرف أو مصرف ليبيا المركزي). */
    static String callCenter(String bankId) {
        switch (bankId) {
            case "jumhouria": return "1500";
            case "ncb": return "1501";
            case "wahda": return "1535";
            case "nab": return "0912622431";
            case "bcd": return "1595";
            case "sahara": return "0213337182";
            case "nuran": return "0213351460";
            case "aman": return "0925982147";
            case "seraj": return "0912502716";
            case "yaqeen": return "0213660890";
            case "waha": return "0900501501";
            case "lib": return "1540";
            default: return null;
        }
    }

    /**
     * استعلامات الحساب لمنظومة مسارات (الرسائل: «الرقم السري*رقم الطلب»)،
     * حسب جداول masarat.ly لكل من: الوحدة موبايل، مصرفي بلس، موبي مال، موبي ناب.
     */
    static String[][] inquiries(String bankId) {
        switch (bankId) {
            case "wahda": case "jumhouria": case "ncb": case "nab": case "sahara": case "seraj":
                break;
            default:
                return new String[0][];
        }
        if (english) return new String[][]{
                {"Current balance", "3"},
                {"Statement — last 3 transactions", "2"},
                {"Last 3 debits", "5"},
                {"Last 3 credits", "6"},
                {"Last 3 debits (excluding card purchases)", "9"},
                {"Last salary since subscribing", "1"},
                {"Currency selling rates", "7"},
                {"Currency buying rates", "8"}};
        return new String[][]{
                {"رصيدك الحالي", "3"},
                {"كشف حساب بآخر ثلاث حركات", "2"},
                {"آخر ثلاث حركات خصم", "5"},
                {"آخر ثلاث حركات إضافة", "6"},
                {"آخر ثلاث حركات خصم بدون كروت الشحن", "9"},
                {"آخر مرتب في حسابك من تاريخ اشتراكك", "1"},
                {"أسعار بيع العملات", "7"},
                {"أسعار شراء العملات", "8"}};
    }

    static List<Bank> all() {
        List<Bank> b = new ArrayList<>();
        // masarat.ly و jbank.ly
        b.add(new Bank("jumhouria", "مصرف الجمهورية", "16016", READY, STAR));
        // masarat.ly و ncb.ly (الرقم القديم 16016 استُبدل)
        b.add(new Bank("ncb", "المصرف التجاري الوطني", "19019", READY, STAR));
        // masarat.ly
        b.add(new Bank("wahda", "مصرف الوحدة", "10110", READY, STAR));
        b.add(new Bank("nab", "مصرف شمال أفريقيا", "16016", READY, STAR));
        // bcd.ly: الرمز ثم الرقم السري ثم الفئة، دون مثال يوضح الفواصل
        b.add(new Bank("bcd", "مصرف التجارة والتنمية", "18787", CHECK, "30PV", "32PV", "34PV"));
        // الرقم منشور وأمر الشراء غير منشور
        b.add(new Bank("sahara", "مصرف الصحارى", "15005", MISSING, NONE));
        b.add(new Bank("nuran", "مصرف النوران", "20002", MISSING, NONE));
        b.add(new Bank("aman", "مصرف الأمان", "14000", MISSING, NONE));
        b.add(new Bank("seraj", "مصرف السراج الإسلامي", "33333", MISSING, NONE));
        b.add(new Bank("yaqeen", "مصرف اليقين", "19919", MISSING, NONE));
        b.add(new Bank("waha", "مصرف الواحة", "", MISSING, NONE));
        b.add(new Bank("lib", "المصرف الإسلامي الليبي", "", MISSING, NONE));
        b.add(new Bank("other", "مصرف آخر", "", MISSING, NONE));
        return b;
    }
}
