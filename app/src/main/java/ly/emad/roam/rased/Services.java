package ly.emad.roam.rased;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * خدمات ليبيانا والمدار بأكوادها، من مواقعهم الرسمية (libyana.ly و customercare.almadar.ly، 22 ديسمبر 2026).
 * كل خدمة: استعلام (يقرا بس) ولا فيه فلوس (يشترك، يحوّل، يفعّل، يغيّر). اللي فيه فلوس ما ينبعتش إلا بعد شاشة تأكيد.
 * الخانات: NUMBER رقم هاتف، AMOUNT_DH قيمة بالدينار تنبعت بالدرهم (×1000)، PRICE سعر باقة بالدينار، PIN رقم كرت.
 */
final class Services {
    private Services() { }

    static final int INQ = 0, MONEY = 1;
    static final int USSD = 0, CALL = 1, SMS = 2, CHARGE = 3;
    static final String[] GROUPS = {"استعلام", "نت وباقات", "رصيد وتحويل", "أوامر"};

    static final class Svc {
        final int op, group, kind, form;
        final String name, code, note;
        String smsTo = "", smsBody = "";

        Svc(int op, int group, String name, String code, int kind, int form, String note) {
            this.op = op; this.group = group; this.name = name; this.code = code; this.kind = kind; this.form = form; this.note = note == null ? "" : note;
        }

        boolean money() { return kind == MONEY; }

        /** الخانات اللي لازم تتعبى قبل ما ينبعت (بالترتيب اللي في الكود). */
        List<String> fields() {
            List<String> out = new ArrayList<>();
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("NUMBER|AMOUNT_DH|PRICE|PIN").matcher(code);
            while (m.find()) out.add(m.group());
            return out;
        }

        String key() { return op + ":" + code + ":" + name; }
    }

    private static final List<Svc> ALL = new ArrayList<>();

    private static Svc add(int op, int g, String name, String code, int kind, int form, String note) {
        Svc s = new Svc(op, g, name, code, kind, form, note);
        ALL.add(s);
        return s;
    }

    static {
        int L = Codes.LIBYANA, M = Codes.MADAR;
        // ---------------- ليبيانا
        add(L, 0, "الرصيد", "*121#", INQ, USSD, "قائمة الخدمات: اختار «استعلام عن الرصيد»");
        add(L, 0, "باقاتي وحصتها", "*222#", INQ, USSD, "قائمة: نت للكل، نت للصبح، اكسترا، لامحدودة");
        add(L, 0, "كل الباقات اللي مشترك فيها", "*222*1#", INQ, USSD, null);
        add(L, 0, "الدقايق والرسايل", "*131#", INQ, USSD, null);
        add(L, 0, "نقاطي", "*303#", INQ, USSD, "قائمة: رصيد النقاط، الباقات، الاستبدال");
        add(L, 0, "باقة ماكس", "*626#", INQ, USSD, null);
        add(L, 0, "حالة انتظار المكالمات", "*#43#", INQ, USSD, null);
        add(L, 0, "حالة تحويل المكالمات", "*#21#", INQ, USSD, null);
        add(L, 1, "اشتراك باقات النت", "*555#", MONEY, USSD, "نت للكل، لامحدودة، طلاب بلس، نتواصل، اكسترا");
        add(L, 1, "نت للصبح", "*555*2#", MONEY, USSD, "من 3 لين 10 الصبح");
        add(L, 1, "نت للكل اكسترا", "*555*4#", MONEY, USSD, "سوشيال وستريم، يحتاج باقة أساسية");
        add(L, 1, "الصدارة", "*555*5#", MONEY, USSD, null);
        add(L, 1, "اشتراك مباشر بسعر الباقة", "*777*PRICE#", MONEY, USSD, "اكتب سعر باقة نت للكل بالدينار");
        add(L, 1, "نت وديدة (هدية لرقم ثاني)", "*555*3#", MONEY, USSD, null);
        add(L, 1, "ماتوقفش (طوارئ)", "*505#", MONEY, USSD, "1، 2، 4 د.ل");
        add(L, 1, "نت بلس (المودم)", "*234#", MONEY, USSD, null);
        add(L, 1, "باقات نتواصل", "*121*2#", MONEY, USSD, null);
        add(L, 1, "التجوال الدولي", "*444#", MONEY, USSD, "اشتراك ولا استفسار عن الحصة");
        add(L, 2, "تعبئة كرت", "120PIN", MONEY, CHARGE, "120 والرقم السري ثم اتصال");
        add(L, 2, "تحويل رصيد", "*122*NUMBER*AMOUNT_DH#", MONEY, USSD, "من 1 لين 50 د.ل، والرسوم 50 درهم");
        add(L, 2, "سلفني", "*121*1*6#", MONEY, USSD, null);
        add(L, 2, "تمديد الصلاحية", "*121*1*5#", MONEY, USSD, "18 شهر 40، 24 شهر 50، 36 شهر 75 د.ل");
        add(L, 2, "كلمني", "*135*NUMBER#", MONEY, USSD, "يبعت للرقم رسالة يطلب يتصل بيك");
        add(L, 2, "خالص (عداد الكهرباء)", "*200#", MONEY, USSD, null);
        add(L, 3, "تفعيل VoLTE", "*121*3*5#", MONEY, USSD, null);
        add(L, 3, "تحويل كل المكالمات لرقم", "*21*NUMBER#", MONEY, USSD, null);
        add(L, 3, "إلغاء كل التحويلات", "##21#", MONEY, USSD, null);
        add(L, 3, "تشغيل انتظار المكالمات", "*43#", MONEY, USSD, null);
        add(L, 3, "إيقاف انتظار المكالمات", "#43#", MONEY, USSD, null);
        add(L, 3, "تنبيه المكالمات الفائتة", "*121*3*3#", MONEY, USSD, "0.050 د.ل للتفعيل");
        add(L, 3, "تحديث البيانات والرقم الوطني", "*700#", MONEY, USSD, null);
        add(L, 3, "خدمة الزبائن", "150", INQ, CALL, "مجاني");
        Svc ang = add(L, 3, "أنغامي يومي", "SMS", MONEY, SMS, "0.750 د.ل في اليوم");
        ang.smsTo = "10700"; ang.smsBody = "1";

        // ---------------- المدار
        add(M, 0, "الرصيد", "*111#", INQ, USSD, null);
        add(M, 0, "حصة النت", "*000*0#", INQ, USSD, null);
        add(M, 0, "خدمات النت", "*000#", INQ, USSD, "قائمة: فيها «الحصة الحالية» والاشتراكات");
        add(M, 0, "العروض الخاصة", "*999#", INQ, USSD, "قائمة فيها تفاصيل الباقة");
        add(M, 0, "حصتي معاك", "*001#", INQ, USSD, "قائمة");
        add(M, 0, "القائمة الرئيسية", "*140#", INQ, USSD, "الرصيد، المزيد…");
        add(M, 0, "الجيل الرابع", "*444#", INQ, USSD, null);
        add(M, 0, "قيمة الفاتورة", "*170#", INQ, USSD, null);
        add(M, 0, "كل الأكواد برسالة", "*091#", INQ, USSD, null);
        add(M, 1, "اشتراك باقات النت", "*000#", MONEY, USSD, "باقات، لامحدود 100 د.ل، نت في وقته 5 د.ل");
        add(M, 1, "إنترنت التجوال المحلي", "*606#", MONEY, USSD, null);
        add(M, 1, "الو ليبيا", "*777#", MONEY, USSD, "10 د.ل 7 أيام، 30 د.ل شهر");
        add(M, 1, "رنات", "*128#", MONEY, USSD, null);
        add(M, 1, "ريح بالك (منع المتصلين)", "*149#", MONEY, USSD, "شهر 5، 3 شهور 12 د.ل");
        add(M, 2, "تعبئة كرت", "*112*PIN#", MONEY, CHARGE, null);
        add(M, 2, "رصيد في وقته", "*140*5#", MONEY, USSD, "سلفة تنخصم مع أول تعبئة");
        add(M, 2, "عبي لغيرك وتحويل رصيد", "*140#", MONEY, USSD, "اختار «الرصيد»، أقصى تحويل 20 د.ل");
        add(M, 2, "الكروت المكشوطة", "*142#", MONEY, USSD, null);
        add(M, 2, "مني ليك (للفوترة)", "*313#", MONEY, USSD, null);
        add(M, 2, "سداد", "*666#", MONEY, USSD, null);
        add(M, 3, "تحويل المكالمات للبريد الصوتي", "*21*122#", MONEY, USSD, null);
        add(M, 3, "إلغاء تحويل المكالمات", "#21#", MONEY, USSD, null);
        add(M, 3, "تحويل كل المكالمات لرقم", "*21*NUMBER#", MONEY, USSD, null);
        add(M, 3, "فعّل شفرتك", "*180#", MONEY, USSD, "1 دينار");
        add(M, 3, "ربط الرقم الوطني", "*700#", MONEY, USSD, null);
        add(M, 3, "المدار سكور", "*888#", MONEY, USSD, null);
        add(M, 3, "بنك الدم", "*191#", MONEY, USSD, null);
        add(M, 3, "خدمة الزبائن", "1213", INQ, CALL, null);
        Svc mc = add(M, 3, "المكالمات الفائتة", "SMS", MONEY, SMS, "500 درهم في الأسبوع");
        mc.smsTo = "126"; mc.smsBody = "1";
    }

    static List<Svc> of(int op, int group) {
        List<Svc> out = new ArrayList<>();
        for (Svc s : ALL) if (s.op == op && (group < 0 || s.group == group)) out.add(s);
        return out;
    }

    /** خدمة بالكود اللي انكتب (للكود المكتوب باليد). */
    static Svc byCode(int op, String code) {
        Svc inq = null;
        for (Svc s : ALL) if (s.op == op && s.code.equals(code)) { if (s.money()) return s; inq = s; }
        return inq;
    }

    // ------------------------------------------------------------------ الخانات
    static String fieldLabel(String f) {
        switch (f) {
            case "NUMBER": return "الرقم";
            case "AMOUNT_DH": return "القيمة بالدينار";
            case "PRICE": return "سعر الباقة بالدينار";
            case "PIN": return "الرقم السري للكرت";
            default: return f;
        }
    }

    /** null لو القيمة صحيحة، ولا سبب الرفض. */
    static String check(String f, String v) {
        String d = v == null ? "" : Parser.digits(v).replaceAll("[\\s\\-]", "");
        switch (f) {
            case "NUMBER":
                if (!d.matches("(\\+?218|00218)?0?9[1-5]\\d{7}")) return "اكتب رقم ليبي صحيح (09x و7 أرقام)";
                return null;
            case "AMOUNT_DH": {
                if (!d.matches("\\d+(\\.\\d{1,3})?")) return "اكتب القيمة بالدينار";
                double x = Double.parseDouble(d);
                if (x < 1 || x > 50) return "التحويل من 1 لين 50 د.ل";
                return null;
            }
            case "PRICE":
                return d.matches("\\d{1,3}") && Integer.parseInt(d) > 0 ? null : "اكتب سعر الباقة بالدينار";
            case "PIN":
                return d.matches("\\d{13}") ? null : "الرقم السري 13 رقم";
            default:
                return null;
        }
    }

    /** يعبّي الكود: الرقم بصيغة 09x، والقيمة بالدرهم. */
    static String fill(String code, Map<String, String> v) {
        String out = code;
        for (Map.Entry<String, String> e : v.entrySet()) {
            String d = Parser.digits(e.getValue()).replaceAll("[\\s\\-]", "");
            String put;
            switch (e.getKey()) {
                case "NUMBER": put = local(d); break;
                case "AMOUNT_DH": put = String.valueOf(Math.round(Double.parseDouble(d) * 1000)); break;
                default: put = d;
            }
            out = out.replace(e.getKey(), put);
        }
        return out;
    }

    static String local(String d) {
        if (d.startsWith("+")) d = d.substring(1);
        if (d.startsWith("00218")) d = d.substring(5);
        if (d.startsWith("218")) d = d.substring(3);
        if (!d.startsWith("0")) d = "0" + d;
        return d;
    }

    /** كود مكتوب باليد: USSD بس (* ولا # في الأول، # في الآخر). */
    static boolean validTyped(String code) {
        if (code == null) return false;
        String c = Parser.digits(code).trim();
        return c.matches("[*#]{1,2}[0-9*#]*\\d[0-9*]*#");
    }

    // ------------------------------------------------------------------ الجلسة
    private static final String[] MONEY_CUE = {"د.ل", "دينار", "درهم", "LYD", "تأكيد", "للتأكيد", "اشتراك", "اشترك", "تفعيل",
            "تحويل", "شراء", "خصم", "سيتم", "بسعر", "بقيمة", "سعر", "تجديد", "إلغاء الاشتراك", "confirm", "subscribe", "price"};

    /** الرد فيه سعر ولا طلب تأكيد ولا اشتراك؟ */
    static boolean moneyCue(String reply) {
        if (reply == null) return false;
        String s = Parser.digits(reply).toLowerCase(Locale.ROOT);
        for (String w : MONEY_CUE) if (s.contains(w.toLowerCase(Locale.ROOT))) return true;
        return false;
    }

    /** قائمة للاستفسار بس (زي *222#: «للاستفسار عن: 1.نت للكل…»)، ولا خيار فيها فيه فلوس. */
    static boolean inquiryMenu(String reply) {
        if (reply == null) return false;
        String s = Parser.digits(reply);
        List<Menu.Opt> opts = Menu.options(s);
        if (opts.size() < 2) return false;
        String head = s.split("\n")[0];
        boolean ask = head.contains("استفسار") || head.contains("استعلام") || head.contains("للاستعلام") || head.toLowerCase(Locale.ROOT).contains("inquiry");
        if (!ask) return false;
        for (Menu.Opt o : opts) if (Menu.blocked(o.label)) return false;
        return !moneyCue(s.replace(head, ""));
    }

    /**
     * يلزم شاشة تأكيد قبل ما نبعتوا هالخطوة؟
     * firstStep: أول كود في الجلسة. label: اسم الخيار المختار (لو فيه). reply: رد الشركة اللي اخترنا منه.
     */
    static boolean needsConfirm(Svc svc, boolean firstStep, String label, String reply) {
        if (svc == null) return true;                                   // كود مش معروف عندنا
        if (svc.money()) return true;
        if (firstStep) return false;
        if (label != null && Menu.blocked(label)) return true;
        return moneyCue(reply) && !inquiryMenu(reply);
    }

    /** السعر كما قالته الشركة («10 د.ل»)، ولا null. */
    static String priceIn(String text) {
        if (text == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*(د\\s*\\.?\\s*ل|دينار|درهم|LYD)").matcher(Parser.digits(text));
        return m.find() ? m.group(1) + " " + m.group(2) : null;
    }

    /** باقة مش مشترك فيها: «لا يوجد لديك اشتراك»، «غير مشترك»… */
    static boolean notSubscribed(String reply) {
        if (reply == null) return true;
        String s = Parser.digits(reply);
        return s.matches("(?s).*(لا يوجد|لايوجد|غير مشترك|لست مشترك|ليس لديك|لا تملك|ما عندك|not subscribed|no active|no bundle).*");
    }

    /** باقة لامحدودة مشترك فيها (ما فيها ميقات). */
    static boolean unlimited(String label, String reply) {
        String s = (label + " " + (reply == null ? "" : reply)).toLowerCase(Locale.ROOT);
        return s.contains("لامحدود") || s.contains("لا محدود") || s.contains("غير محدود") || s.contains("unlimited");
    }
}
