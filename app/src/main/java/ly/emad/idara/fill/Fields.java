package ly.emad.idara.fill;

import java.util.Locale;

/**
 * منطق خالص: خانة في تطبيق آخر، هل هي رقم هاتف أم كلمة مرور أم لا هذا ولا ذاك؟
 * الترتيب: ما يقوله التطبيق عن خانته (autofillHints ونوع الكتابة وصفحة الويب)، ثم اسمها وتلميحها، ثم الكلام المكتوب فوقها.
 */
public final class Fields {
    public static final int NONE = 0, PHONE = 1, PASSWORD = 2, UNKNOWN = 3;

    // قيم android.text.InputType (ثابتة)، مكتوبة هنا حتى تعمل الاختبارات بلا أندرويد
    static final int CLASS_MASK = 0xf, VAR_MASK = 0xff0, TEXT = 1, NUMBER = 2, PHONE_CLASS = 3;

    private Fields() { }

    /** ما نعرفه عن خانة واحدة. */
    public static final class F {
        public String[] hints;            // autofillHints
        public String id = "", hint = "", desc = "", label = "";
        public String htmlType = "", htmlName = "", htmlAuto = "";
        public int inputType, maxLen = -1;
        public boolean withPassword;      // في الصفحة نفسها خانة كلمة مرور
    }

    private static final String[] PHONE_W = {"phone", "mobile", "msisdn", "cellular", "tel", "gsm",
            "هاتف", "الجوال", "جوالك", "موبايل", "المحمول", "النقال", "نقال"};
    private static final String[] PASS_W = {"password", "passwd", "passcode", "pwd", "كلمة المرور", "كلمة السر", "كلمه المرور", "كلمه السر",
            "كلمة مرور", "كلمة سر", "الرقم السري", "رقم سري", "الرمز السري", "باسورد"};
    /** رمز يصل مرة واحدة أو بيانات بطاقة: لا نعرض عليها شيئًا أبدًا. */
    private static final String[] NEVER_W = {"otp", "one-time", "onetime", "one time", "verification", "sms code", "smscode", "2fa", "totp", "captcha",
            "cvv", "cvc", "card number", "cardnumber", "iban", "pin code", "رمز التحقق", "رمز التأكيد", "رمز التفعيل", "كود التحقق", "كود التفعيل",
            "رقم البطاقة", "رقم الحساب", "رقم الكرت", "ايبان", "آيبان", "المبلغ", "رقم وطني", "الرقم الوطني"};
    private static final String[] USER_W = {"username", "user name", "user_name", "userid", "user_id", "login", "اسم المستخدم", "المستخدم"};
    private static final String[] MAIL_W = {"email", "e-mail", "بريد"};

    public static int kind(F f) {
        // 1) ما يصرّح به التطبيق
        if (f.hints != null) for (String h : f.hints) {
            String x = low(h);
            if (x.contains("otp") || x.contains("creditcard") || x.equals("2faappotpcode")) return NONE;
            if (x.equals("newpassword") || x.equals("new-password")) return NONE;      // كلمة جديدة تختارها أنت
            if (x.contains("password")) return PASSWORD;
            if (x.startsWith("phone") || x.startsWith("tel")) return PHONE;
        }
        String auto = low(f.htmlAuto), ht = low(f.htmlType);
        if (auto.contains("one-time") || auto.startsWith("cc-") || auto.equals("new-password")) return NONE;
        if (auto.contains("current-password")) return PASSWORD;
        if (auto.contains("tel")) return PHONE;

        String own = low(join(f.id.replace('_', ' '), f.id, f.hint, f.desc, f.htmlName));
        String near = low(f.label);
        if (any(own, NEVER_W)) return NONE;
        boolean passType = isPassword(f.inputType) || ht.equals("password");
        if (passType) return own.trim().isEmpty() && any(near, NEVER_W) ? NONE : PASSWORD;
        if (any(own, PASS_W)) return PASSWORD;                                         // العين مفتوحة: النوع صار عاديًا
        if (ht.equals("tel")) return PHONE;
        int cls = f.inputType & CLASS_MASK;
        if (any(own, PHONE_W)) return cls == 0 || cls == TEXT || cls == NUMBER || cls == PHONE_CLASS ? PHONE : NONE;
        if (cls == PHONE_CLASS) return PHONE;
        // 2) الخانة لا تقول شيئًا عن نفسها: الكلام المكتوب فوقها
        if (!any(own, MAIL_W) && !any(near, NEVER_W)) {
            if (any(near, PASS_W) && !any(own, USER_W)) return PASSWORD;
            if (any(near, PHONE_W)) return PHONE;
        }
        // 3) اسم مستخدم بجانب كلمة مرور: كثير من التطبيقات يدخل فيها رقم الهاتف
        if (f.withPassword) {
            boolean user = any(own, USER_W) || any(near, USER_W);
            if (f.hints != null) for (String h : f.hints) if (low(h).equals("username")) user = true;
            if (user && !(any(own, MAIL_W) && !any(own, PHONE_W))) return PHONE;
        }
        // لا كلام مفهوم عنها (أحيانًا يخفيه أندرويد عنا): لا نخمّن، والقرار للخدمة هل تعرض «اختر» أم تسكت
        return low(join(f.hint, f.desc, f.htmlName)).trim().isEmpty() && near.trim().isEmpty() ? UNKNOWN : NONE;
    }

    /** نوع الكتابة كلمة مرور (نص أو أرقام أو ويب أو ظاهرة). */
    static boolean isPassword(int t) {
        int cls = t & CLASS_MASK, v = t & VAR_MASK;
        if (cls == TEXT) return v == 0x80 || v == 0x90 || v == 0xe0;
        return cls == NUMBER && v == 0x10;
    }

    /** الرقم كما تقبله الخانة: خانة من 9 أرقام (قبلها ‎+218) تأخذ الرقم بلا الصفر الأول، وخانة طويلة عن رقم دولي تأخذه كما كتبته. */
    public static String forField(String number, int maxLen, String around) {
        String n = digits(number);
        String local = local(n);
        if (local == null) return n;
        String a = low(around).replace(" ", "");
        if (maxLen == 9) return local.substring(1);
        if (maxLen < 0 && (a.startsWith("+218") || a.startsWith("00218")) && a.length() > 5) return "+218" + local.substring(1);
        return maxLen > 0 && n.length() > maxLen && local.length() <= maxLen ? local : n;
    }

    /**
     * متى يبقى الرقم في القائمة والخانة فيها كتابة: وأنت تكتب أوله، أو والخانة فيها رقم كامل من قبل («تذكرني») وتريد تبديله.
     */
    public static String stays(String value) {
        StringBuilder a = new StringBuilder(), z = new StringBuilder();
        for (int i = 0; i < value.length(); i++) { a.append('(').append(value.charAt(i) == '+' ? "\\+" : value.substring(i, i + 1)); z.append(")?"); }
        return a.toString() + z + "|[+0-9 ()-]{9,}";
    }

    /** رقم ليبي بأي صيغة ← 09XXXXXXXX، وغيره null. */
    public static String local(String n) {
        String d = digits(n);
        if (d.startsWith("+218")) d = "0" + d.substring(4);
        else if (d.startsWith("00218")) d = "0" + d.substring(5);
        else if (d.startsWith("218") && d.length() == 12) d = "0" + d.substring(3);
        else if (d.length() == 9 && d.startsWith("9")) d = "0" + d;
        return d.length() == 10 && d.startsWith("09") ? d : null;
    }

    /** أرقام فقط (مع + في الأول)، والأرقام العربية ٠-٩ تصير 0-9. */
    public static String digits(String s) {
        StringBuilder b = new StringBuilder();
        if (s != null) for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '+' && b.length() == 0) b.append(c);
            else if (c >= '0' && c <= '9') b.append(c);
            else if (c >= '\u0660' && c <= '\u0669') b.append((char) ('0' + c - '\u0660'));
            else if (c >= '\u06F0' && c <= '\u06F9') b.append((char) ('0' + c - '\u06F0'));
        }
        return b.toString();
    }

    /** رقم يصلح للحفظ. */
    public static boolean validPhone(String s) { int n = digits(s).replace("+", "").length(); return n >= 6 && n <= 15; }

    private static boolean any(String s, String[] w) { for (String x : w) if (s.contains(x)) return true; return false; }
    private static String low(String s) { return s == null ? "" : s.toLowerCase(Locale.ROOT); }
    private static String join(String... s) { StringBuilder b = new StringBuilder(); for (String x : s) if (x != null && !x.isEmpty()) b.append(x).append(' '); return b.toString(); }
}
