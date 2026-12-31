package ly.emad.rasaili;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** قراءة محتوى الرسائل: الفئة، رمز التحقق، المبالغ، الرصيد، كروت الشحن. كود جافا خالص قابل للاختبار. */
final class Parse {
    private Parse() { }

    static final int OTHER = 0, PERSON = 1, BANK = 2, CODE = 3, TELECOM = 4, PROMO = 5;
    static final String[] CAT_NAMES = {"أخرى", "الأشخاص", "المصارف", "الأكواد", "الشركات", "العروض"};

    /** الأرقام العربية والفارسية إلى أرقام لاتينية، وفاصلة الآلاف العربية. */
    static String norm(String s) {
        if (s == null) return "";
        int k = 0, len = s.length();
        while (k < len && !odd(s.charAt(k))) k++;
        if (k == len) return s; // أغلب الرسائل ما فيها شيء يتغير
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '\u0660' && c <= '\u0669') c = (char) ('0' + (c - '\u0660'));
            else if (c >= '\u06F0' && c <= '\u06F9') c = (char) ('0' + (c - '\u06F0'));
            else if (c == '\u066B') c = '.';
            else if (c == '\u066C') c = ',';
            else if (c == '\u200F' || c == '\u200E' || c == '\u061C') continue;
            b.append(c);
        }
        return b.toString();
    }

    private static boolean odd(char c) {
        return c >= '\u0660' && c <= '\u066C' && (c <= '\u0669' || c >= '\u066B') || c >= '\u06F0' && c <= '\u06F9'
                || c == '\u200F' || c == '\u200E' || c == '\u061C';
    }

    /** النص فيه واحدة من الكلمات (نفس «(?s).*(أ|ب|ج).*» وأسرع منه بكثير). */
    private static boolean has(String t, String[] words) {
        for (String w : words) if (t.contains(w)) return true;
        return false;
    }

    private static final String[] BANK_SENDERS = {"bank", "مصرف", "wahda", "waha", "jumhouria", "jumhuria", "sahara", "tadamon",
            "atib", "nab", "yaqeen", "aman", "lcb", "bcd", "nuran", "andalus", "mediterranean", "assaray", "alwafa", "ubci", "ncb", "myBank", "moamalat", "tadawul", "edfali", "sadad", "mobicash", "cbl"};
    private static final String[] TELECOM_SENDERS = {"libyana", "ليبيانا", "almadar", "madar", "المدار", "ltt", "lttnet", "libyatelecom", "hatif", "aljeel", "10110", "151", "111", "1515"};

    private static boolean containsAny(String hay, String[] needles) {
        String h = hay.toLowerCase(Locale.ROOT);
        for (String n : needles) if (h.contains(n.toLowerCase(Locale.ROOT))) return true;
        return false;
    }

    static boolean isPhoneNumber(String addr) {
        if (addr == null) return false;
        String a = norm(addr).replaceAll("[\\s\\-()]", "");
        return a.matches("\\+?\\d{9,15}");
    }

    /** المرسل: صفاته محسوبة مرة واحدة لكل اسم أو رقم، لا لكل رسالة. */
    static final class Sender { boolean phone, bankName, bankSender, telSender; }

    private static final java.util.concurrent.ConcurrentHashMap<String, Sender> SENDERS = new java.util.concurrent.ConcurrentHashMap<>();

    static Sender sender(String address) {
        String a = address == null ? "" : address;
        Sender s = SENDERS.get(a);
        if (s != null) return s;
        s = new Sender();
        s.phone = isPhoneNumber(a);
        s.bankName = bankName(a);
        s.bankSender = containsAny(a, BANK_SENDERS);
        s.telSender = containsAny(a, TELECOM_SENDERS);
        if (SENDERS.size() > 20000) SENDERS.clear();
        SENDERS.put(a, s);
        return s;
    }

    // ---------------- رمز التحقق ----------------
    private static final Pattern CODE_WORD = Pattern.compile(
            "(رمز|الرمز|كود|الكود|التحقق|تحقق|التفعيل|كلمة المرور|كلمة السر|لمرة واحدة|code|otp|passcode|verification|pin|password)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DIGITS = Pattern.compile("(?<![\\d.,*#+\\-/:])(\\d{4,8})(?![\\d.,*#/:]\\d|\\d)");
    private static final Pattern DATE_LIKE = Pattern.compile("\\d{1,4}[-/]\\d{1,2}[-/]\\d{1,4}");

    private static final String[] OTP_NOT = {"خصم", "إيداع", "ايداع", "راتب", "debited", "credited"};
    private static final String[] OTP_SURE = {"رمز التحقق", "كود التحقق", "otp", "verification code"};

    /** يرجع رمز التحقق إن كانت الرسالة رسالة رمز، وإلا null. */
    static String otp(String body) {
        String t = norm(body);
        Matcher kw = CODE_WORD.matcher(t);
        if (!kw.find()) return null;
        // لا نعتبر رسائل الخصم والإيداع رموزًا حتى لو احتوت كلمة "رمز"
        if (has(t, OTP_NOT) && !has(t, OTP_SURE)) return null;
        String cleaned = DATE_LIKE.matcher(t).replaceAll(" ");
        int kwPos = kw.start();
        String best = nearest(cleaned, kwPos);
        // ما لقيناش رمز عادي: نجربو الصيغ اللي فيها شرطة أو مسافة (G-123456، FB-12345، 123-456، 123 456)
        if (best == null) best = nearest(SPLIT_CODE.matcher(PREFIX_CODE.matcher(cleaned).replaceAll("$1 ")).replaceAll("$1$2"), kwPos);
        return best;
    }

    /** Google وFacebook: G-123456 وFB-12345. */
    private static final Pattern PREFIX_CODE = Pattern.compile("(?<![A-Za-z0-9])(G|FB)-(?=\\d{4,8}(?!\\d))");
    /** واتساب وإنستغرام: 123-456 و123 456 (مجموعتين بس، مش رقم تلفون ولا مبلغ). */
    private static final Pattern SPLIT_CODE = Pattern.compile(
            "(?<![\\d\\-.,/:])(?<!\\d[ \\-])(\\d{3})[ \\-](\\d{3})(?!\\d)(?![\\-.,/:]\\d)(?![ \\-]\\d)");

    /** أقرب رقم من 4 إلى 8 خانات لكلمة الرمز. */
    private static String nearest(String cleaned, int kwPos) {
        String best = null; int bestDist = Integer.MAX_VALUE;
        Matcher m = DIGITS.matcher(cleaned);
        while (m.find()) {
            String d = m.group(1);
            if (d.length() == 4 && (d.startsWith("19") || d.startsWith("20")) && cleaned.substring(Math.max(0, m.start() - 6), m.start()).matches("(?s).*(عام|سنة|year).*")) continue;
            int dist = Math.abs(m.start() - kwPos);
            if (dist < bestDist) { bestDist = dist; best = d; }
        }
        return best;
    }

    // ---------------- المبالغ ----------------
    private static final Pattern AMOUNT = Pattern.compile("(\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?|\\d+(?:\\.\\d+)?)\\s*(?:د\\.?\\s?ل|دينار|lyd|ld)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern BALANCE = Pattern.compile(
            "(?:رصيدك الحالي|رصيدكم الحالي|الرصيد الحالي|رصيدك الأساسي|رصيدك الاساسي|الرصيد المتاح|رصيدك|رصيدكم|الرصيد|balance|available)[^\\d]{0,25}?(\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?|\\d+(?:\\.\\d+)?)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CURRENCY_AMOUNT = Pattern.compile(
            "(\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?|\\d+(?:\\.\\d+)?)\\s*(?:د\\.?\\s?ل|دينار|lyd|ld)|(?:lyd|د\\.ل)\\s*(\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?|\\d+(?:\\.\\d+)?)",
            Pattern.CASE_INSENSITIVE);

    static double num(String s) {
        try { return Double.parseDouble(s.replace(",", "")); } catch (Exception e) { return Double.NaN; }
    }

    static double balance(String body) {
        Matcher m = BALANCE.matcher(norm(body));
        double last = Double.NaN;
        while (m.find()) last = num(m.group(1));
        return last;
    }

    private static final String[] CREDIT = {"إيداع", "ايداع", "أودع", "اودع", "راتب", "تحويل وارد", "استلام", "credited", "deposit", "received", "إضافة", "اضافة"};
    private static final String[] DEBIT = {"خصم", "سحب", "شراء", "دفع", "سداد", "تحويل صادر", "تم تحويل", "debited", "withdraw", "purchase", "payment"};

    /** نوع الحركة: 1 إيداع، -1 خصم، 0 غير معروف. */
    static int direction(String body) {
        String t = norm(body).toLowerCase(Locale.ROOT);
        boolean credit = has(t, CREDIT), debit = has(t, DEBIT);
        if (credit && !debit) return 1;
        if (debit && !credit) return -1;
        if (debit) return t.indexOf("خصم") >= 0 || t.contains("debited") ? -1 : 1;
        return 0;
    }

    /**
     * ملخص الحسابات: المصروف بس للرسائل اللي فيها «لصالح» (طلب عماد)، والدخل زي ما هو.
     * 1 دخل، -1 مصروف، 0 ما تنحسبش.
     */
    static int summaryDirection(String body) {
        String t = norm(body);
        if (t.contains("لصالح")) return -1;
        return direction(body) > 0 ? 1 : 0;
    }

    // ---------------- الجهة والراتب ----------------
    private static final String[] PAYEE_STOP = {" رصيد", " الرصيد", " بتاريخ", " تاريخ", " بمبلغ", " بقيمة", " المبلغ", " مبلغ", " بتوقيت",
            " الساعة", " رقم المرجع", " مرجع", " المرجع", " ref", " بالرقم", " يوم ", " في يوم", " عبر ", " من حساب", " من خلال", " للمزيد",
            " شكرا", " شكراً", " مع تحيات", " http", " على الرقم", "\n"};

    private static final Pattern PAYEE_LEAD = Pattern.compile("^[\\s:：\\-–ـ/]+"), PAYEE_END = Pattern.compile("[،,؛;]|\\.(?=\\s|$)"),
            SPACES = Pattern.compile("\\s+"), PAYEE_TAIL = Pattern.compile("[\\s.:،,\\-]+$");

    /** الجهة اللي بعد «لصالح» في رسالة المصرف: «شركة ليبيانا». null لو ما فيش. */
    static String payee(String body) {
        String t = norm(body);
        int i = t.indexOf("لصالح");
        if (i < 0) return null;
        String s = t.substring(i + 5).replace('\r', '\n');
        s = PAYEE_LEAD.matcher(s).replaceFirst("");
        int cut = s.length();
        String low = s.toLowerCase(Locale.ROOT);
        for (String stop : PAYEE_STOP) {
            int k = low.indexOf(stop);
            if (k >= 0 && k < cut) cut = k;
        }
        // نقطة أو فاصلة آخر الجملة (مش نقطة «ش.م.ل» ولا «د.ل»)
        Matcher end = PAYEE_END.matcher(s);
        while (end.find()) {
            if (end.start() >= cut) break;
            if (s.charAt(end.start()) == '.') {
                int w = end.start() - 1;
                while (w >= 0 && s.charAt(w) != ' ' && s.charAt(w) != '.') w--;
                if (end.start() - w - 1 <= 1) continue; // حرف واحد قبل النقطة: اختصار
            }
            cut = end.start();
            break;
        }
        s = SPACES.matcher(s.substring(0, cut).trim()).replaceAll(" ");
        s = PAYEE_TAIL.matcher(s).replaceAll("").trim();
        if (s.length() > 48) s = s.substring(0, 48).trim();
        return s.isEmpty() ? null : s;
    }

    static final String[] SALARY_WORDS = {"راتب", "مرتب", "رواتب", "مرتبات"};

    /** إيداع راتب: إيداع وفيه كلمة من كلمات الراتب (راتبك، مرتب شهر…). */
    static boolean isSalary(String body, String[] words) {
        return direction(body) > 0 && hasWord(body, words);
    }

    /** فيه كلمة من كلمات الراتب. */
    static boolean hasWord(String body, String[] words) {
        String t = ArSearch.key(body);
        for (String w : words == null || words.length == 0 ? SALARY_WORDS : words) {
            String k = ArSearch.key(w);
            if (!k.isEmpty() && t.contains(k)) return true;
        }
        return false;
    }

    private static final Pattern PLAIN_AMOUNT = Pattern.compile("(?:خصم|إيداع|ايداع|المبلغ|مبلغ|بقيمة|قيمة)[^\\d]{0,12}(\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?|\\d+\\.\\d+|\\d+)");

    /** مبلغ الحركة (أول مبلغ بعملة وليس هو الرصيد). */
    static double amount(String body) {
        String t = norm(body);
        double bal = balance(t);
        Matcher m = CURRENCY_AMOUNT.matcher(t);
        while (m.find()) {
            double v = num(m.group(1) != null ? m.group(1) : m.group(2));
            if (Double.isNaN(v)) continue;
            int s = m.start();
            String before = t.substring(Math.max(0, s - 25), s);
            if (v == bal && (before.contains("رصيد") || before.contains("balance"))) continue;
            return v;
        }
        // بدون عملة: رقم عشري بعد كلمة خصم/إيداع/مبلغ
        Matcher k = PLAIN_AMOUNT.matcher(t);
        if (k.find()) return num(k.group(1));
        return Double.NaN;
    }

    // ---------------- كروت الشحن ----------------
    static final String[] OPERATORS = {"المدار", "ليبيانا", "ليبيا للاتصالات"};
    private static final String[] RECHARGE = {"*112*V#", "*120*V#", "*116*V#"};
    private static final Pattern CARD = Pattern.compile("(?<!\\d)(\\d{12,16})(?!\\d)");

    /** يرجع رقم الكرت إن كانت الرسالة تحمل كرت شحن. */
    static String cardCode(String body) {
        String t = norm(body);
        if (!t.matches("(?s).*(كرت|الكرت|بطاقة الشحن|كارت|رقم الشحن|رقم البطاقة|كود الشحن|voucher|recharge|pin).*")) return null;
        Matcher m = CARD.matcher(t.replaceAll("(?<=\\d)[ -](?=\\d)", ""));
        return m.find() ? m.group(1) : null;
    }

    /** 0 المدار، 1 ليبيانا، 2 LTT، -1 غير معروف. */
    static int operator(String body) {
        String t = norm(body).toLowerCase(Locale.ROOT);
        if (t.contains("ليبيانا") || t.contains("libyana")) return 1;
        if (t.contains("المدار") || t.contains("مدار") || t.contains("madar")) return 0;
        if (t.contains("ليبيا للاتصالات") || t.contains("ltt") || t.contains("هاتف ليبيا")) return 2;
        return -1;
    }

    static String rechargeUssd(int op, String card) {
        if (op < 0 || op > 2 || card == null) return null;
        return RECHARGE[op].replace("V", card);
    }

    // ---------------- الفئة ----------------
    private static final Pattern PROMO_WORDS = Pattern.compile(
            "(عرض|عروض|استمتع|اشترك الآن|اشترك الان|شاركنا|تقييم|قيم تجربتك|جائزة|اربح|سحب على|مجانا|مجاناً|مجانًا|تخفيض|خصم \\d+%|\\d+%|promo|offer|win|زيارتك|لزيارتك|المعرض|تهنئ|يسعدنا|ندعوك)",
            Pattern.CASE_INSENSITIVE);

    /** مصارف تبعت باسمها من غير كلمة bank (WAHDA، NCB، AMAN…): الاسم وحده، أو قبله al، أو بعده لاحقة معروفة. */
    private static final String[] BANK_NAMES = {"wahda", "waha", "jumhouria", "jumhuria", "sahara", "tadamon", "atib", "nab", "yaqeen",
            "aman", "lcb", "bcd", "nuran", "andalus", "mediterranean", "assaray", "wafa", "ubci", "ncb", "cbl"};
    private static final String[] NAME_TAILS = {"", "sms", "alert", "alerts", "otp", "info", "ly", "libya", "online", "notify",
            "mobile", "digital", "card", "cards"};

    /**
     * المرسل مصرف: اسمه فيه كلمة bank، أو هو اسم مصرف معروف (WAHDA، Wahda-SMS، AlWaha، NCB…).
     * محادثته في «المصارف» دائمًا، حتى لو آخر رسالة منه رمز تحقق أو كان محفوظًا في الأسماء.
     * اسم فيه كلمة زيادة (WahaOil، Alnaba) ما يتحسبش.
     */
    static boolean bankName(String address) {
        if (address == null) return false;
        String a = address.toLowerCase(Locale.ROOT);
        if (a.contains("bank")) return true;
        String n = a.replaceAll("[^a-z0-9]", "");
        if (n.isEmpty()) return false;
        for (String b : BANK_NAMES)
            for (String tail : NAME_TAILS)
                if (n.equals(b + tail) || n.equals("al" + b + tail)) return true;
        return false;
    }

    /** حركة مصرفية تنحسب في الملخص والتنبيهات: من فئة المصارف وما هيش رمز تحقق. */
    static boolean bankTx(String address, String body, boolean knownContact) {
        return category(address, body, knownContact) == BANK && otp(body) == null;
    }

    private static final String[] MONEY_WORDS = {"خصم", "إيداع", "ايداع", "حساب", "رصيد", "حوالة", "تحويل", "بطاقة", "debited", "credited", "account"};
    private static final String[] TOPUP_WORDS = {"تم تعبئة", "تمت تعبئة", "رصيدك الأساسي", "رصيدك الاساسي", "تنتهي"};
    private static final String[] TEL_WORDS = {"باقة", "باقتك", "ميجابايت", "جيجابايت", "تم تعبئة", "رصيدك الأساسي", "رصيدك الاساسي", "مكالمة فائتة", "دقائق"};

    static int category(String address, String body, boolean knownContact) { return category(sender(address), norm(body), knownContact); }

    /** t: النص بعد norm. */
    private static int category(Sender s, String t, boolean knownContact) {
        if (s.bankName) return BANK;
        if (otp(t) != null) return CODE;
        if (knownContact) return PERSON;
        if (s.bankSender) return BANK;
        if (!s.telSender && !s.phone && has(t, MONEY_WORDS) && CURRENCY_AMOUNT.matcher(t).find()) return BANK;
        if (!s.phone && PROMO_WORDS.matcher(t).find() && !has(t, TOPUP_WORDS)) return PROMO;
        if (s.telSender || has(t, TEL_WORDS)) {
            if (s.phone && t.contains("لديك مكالمة فائتة")) return PERSON;
            return TELECOM;
        }
        return s.phone ? PERSON : OTHER;
    }

    /**
     * لفهرس الرسائل: BANK حركة مصرفية (bankTx)، وTELECOM رسالة شركة، وOTHER غيرهم.
     * اسم جهة الاتصال لا يغيّر النتيجة: الأسماء للأرقام فقط، والرقم العادي ليس مصرفاً، ورصيد الخطوط لا ينظر للأسماء.
     */
    static int kind(String address, String body) {
        Sender s = sender(address);
        String t = norm(body);
        if (s.phone && !s.telSender && !s.bankName && !s.bankSender && !has(t, TEL_WORDS)) return OTHER; // رسائل الأشخاص: بدون أي بحث آخر
        int k = category(s, t, false);
        if (k == BANK) return otp(t) == null ? BANK : OTHER;
        return k == TELECOM ? TELECOM : OTHER;
    }

    /** اسم البنك أو الشركة الظاهر في بطاقات الأرصدة. */
    static String shortSender(String address) { return address == null ? "" : address.trim(); }
}
