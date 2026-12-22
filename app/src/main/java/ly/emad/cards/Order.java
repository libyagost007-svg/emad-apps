package ly.emad.cards;

/** بناء نص الرسالة والتحقق منه، منفصل عن أندرويد ليسهل اختباره. */
final class Order {

    private Order() {}

    static String digits(CharSequence s) {
        StringBuilder out = new StringBuilder();
        if (s == null) return "";
        for (int i = 0; i < s.length(); i++) {
            int d = Character.digit(s.charAt(i), 10);
            if (d >= 0) out.append(d);
        }
        return out.toString();
    }

    /** P و V مرة واحدة لكل منهما، والباقي أرقام ورموز فقط. */
    static boolean validCommand(String c) {
        return c.matches("[0-9*#PV ]{3,40}")
                && c.indexOf('P') >= 0 && c.indexOf('P') == c.lastIndexOf('P')
                && c.indexOf('V') >= 0 && c.indexOf('V') == c.lastIndexOf('V');
    }

    static boolean validNumber(String n) {
        return n.matches("[0-9]{3,6}");
    }

    static boolean validPin(String p) {
        return p.matches("[0-9]{4}");
    }

    static String build(String command, String pin, int value) {
        if (!validCommand(command) || !validPin(pin) || value <= 0) {
            throw new IllegalArgumentException("bad order");
        }
        StringBuilder out = new StringBuilder();
        for (char c : command.toCharArray()) {
            if (c == 'P') out.append(pin);
            else if (c == 'V') out.append(value);
            else out.append(c);
        }
        return out.toString();
    }

    /** للعرض على الشاشة: الرقم السري مخفي دائمًا. */
    static String preview(String command, int value) {
        return command.replace("P", "••••").replace("V", String.valueOf(value));
    }

    /** أطول سلسلة أرقام في رد المصرف (10+ خانات) هي رقم كرت الشحن، وإلا لا شيء. */
    private static final String[] CARD_WORDS = {
            "كرت", "بطاق", "سري", "رمز", "كود", "شحن", "تعبئ", "قسيم", "رصيد",
            "pin", "code", "voucher", "recharge", "card", "secret"};

    /** كلمات تخص الكرت نفسه (بدون «رصيد» و«سري» اللي تجي في ردود الاستعلام). */
    private static final String[] CARD_ONLY = {
            "كرت", "كروت", "بطاق", "شحن", "تعبئ", "قسيم", "voucher", "recharge", "card"};

    static boolean mentionsCard(String text) {
        if (text == null) return false;
        String low = text.toLowerCase();
        for (String k : CARD_ONLY) if (low.contains(k)) return true;
        return false;
    }

    /** رد فشل أو رفض من المصرف. */
    static boolean failure(String text) {
        return text != null && text.toLowerCase().matches(
                "(?s).*(عذر|فشل|خطأ|غير صحيح|غير كاف|غير مشترك|لا يمكن|مرفوض|error|fail|invalid).*");
    }

    /** رد المصرف يقول إن الرقم السري غلط. */
    static boolean wrongPin(String text) {
        if (text == null) return false;
        String low = text.toLowerCase();
        return low.matches("(?s).*((ال)?(رقم|رمز)\\s*(ال)?سري[^.\\n]{0,20}(غير صحيح|خاطئ|خطأ|خطا|غلط|غير مطابق)"
                + "|(خطأ|خطا|خاطئ)\\s*(في|ب)\\s*(ال)?(رقم|رمز)\\s*(ال)?سري"
                + "|(wrong|incorrect|invalid)\\s*(pin|password)|(pin|password)\\s*(is\\s*)?(wrong|incorrect|invalid)).*");
    }

    /** يحوّل الأرقام العربية (٠١٢) إلى لاتينية ليسهل استخراجها. */
    private static String toAscii(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x0660 && c <= 0x0669) c = (char) ('0' + c - 0x0660);
            else if (c >= 0x06F0 && c <= 0x06F9) c = (char) ('0' + c - 0x06F0);
            b.append(c);
        }
        return b.toString();
    }

    /**
     * رقم كرت الشحن من رد المصرف، مهما اختلفت صيغته بين المصارف.
     * يفضّل السلسلة التي تلي كلمة مثل «رقم الكرت/الرمز السري/PIN»، وبطول 13‑16 خانة،
     * ويتجاهل الأرقام القصيرة كالمبلغ ورقم الخدمة.
     */
    static String cardCode(String reply) {
        if (reply == null) return null;
        String s = toAscii(reply);
        String low = s.toLowerCase();
        java.util.regex.Matcher m =
                java.util.regex.Pattern.compile("[0-9](?:[- ]?[0-9]){9,}").matcher(s);
        String best = null;
        int bestScore = -1;
        while (m.find()) {
            String d = m.group().replaceAll("[^0-9]", "");
            if (d.length() < 10) continue;
            String before = low.substring(Math.max(0, m.start() - 30), m.start());
            // أرقام الهواتف الليبية (مركز الخدمة في رسائل الخطأ) ورقم الحساب في إشعار الخصم أو الرصيد مش كروت
            if (phone(d)) continue;
            String near = low.substring(Math.max(0, m.start() - 14), m.start());
            if (near.contains("حساب") || near.contains("account") || near.contains("iban")
                    || near.contains("اتصل") || near.contains("هاتف") || near.contains("call")) continue;
            boolean keyword = false;
            for (String k : CARD_WORDS) if (before.contains(k)) { keyword = true; break; }
            int score = d.length();
            if (keyword) score += 100;
            if (d.length() >= 13 && d.length() <= 16) score += 20;
            if (d.length() == 14) score += 10;
            if (score > bestScore) { bestScore = score; best = d; }
        }
        return best;
    }

    /** رقم هاتف ليبي: 09x بعشر خانات، أو بمفتاح الدولة 218/00218، أو أرضي 02x بعشر خانات. */
    static boolean phone(String d) {
        if (d.startsWith("00218")) d = d.substring(2);
        if (d.startsWith("218") && (d.length() == 12 || d.length() == 11)) return true;
        return d.length() == 10 && (d.startsWith("09") || d.startsWith("02"));
    }

    /** تجميع الرقم كل أربع خانات ليسهل قراءته ونسخه. */
    static String grouped(String digits) {
        if (digits == null) return "";
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < digits.length(); i++) {
            if (i > 0 && i % 4 == 0) out.append(' ');
            out.append(digits.charAt(i));
        }
        return out.toString();
    }

    /** كود شحن الرصيد: كود USSD يبدأ بـ * وينتهي بـ #، وV اختياري مرة واحدة مكان رقم الكرت. */
    static boolean validRecharge(String c) {
        return c != null && c.matches("\\*[0-9*V]{2,22}#")
                && c.indexOf('V') == c.lastIndexOf('V');
    }

    /** التحقق من حقل رقمي بطول محدد (رقم العقد، الرقم الوطني، رقم الحساب). */
    static boolean validDigits(String s, int min, int max) {
        return s != null && s.matches("[0-9]{" + min + "," + max + "}");
    }

    private static final java.util.regex.Pattern PIN_PATTERN = java.util.regex.Pattern.compile(
            "(?:الرقم\\s*السري|رقمك\\s*السري|رقم\\s*سري|كلمة\\s*السر|كلمة\\s*المرور|"
                    + "الرمز\\s*السري|رمزك\\s*السري|رمز\\s*سري|رمز\\s*الدخول|"
                    + "pin|password|passcode|secret\\s*(?:code|number))"
                    + "(?:[^0-9\\n]{0,28}?)([0-9]{3,8})(?![0-9/:])",
            java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE);

    /**
     * يستخرج الرقم السري من رد المصرف (3–8 خانات) فقط عند وروده مباشرة بعد عبارة صريحة للرقم السري،
     * ويتجاهل رقم الخدمة وأرقام الهواتف والتواريخ ورسائل الخطأ.
     */
    static String pinCode(String reply, String serviceNumber) {
        if (reply == null) return null;
        String s = toAscii(reply);
        String svc = digits(serviceNumber);
        java.util.regex.Matcher m = PIN_PATTERN.matcher(s);
        while (m.find()) {
            String d = m.group(1);
            if (d == null || d.length() < 3 || d.length() > 8) continue;
            if (!svc.isEmpty() && d.equals(svc)) continue;
            if (d.startsWith("0900") || d.startsWith("091") || d.startsWith("092")
                    || d.startsWith("093") || d.startsWith("094")
                    || d.startsWith("021") || d.startsWith("218")) continue;
            String between = s.substring(m.start(), m.start(1)).toLowerCase();
            if (between.contains("غير صحيح") || between.contains("خاطئ")
                    || between.contains("خطأ") || between.contains("اتصل")
                    || between.contains("wrong") || between.contains("invalid")) continue;
            return d;
        }
        return null;
    }
}
