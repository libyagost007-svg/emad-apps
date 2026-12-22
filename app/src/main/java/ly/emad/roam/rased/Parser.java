package ly.emad.roam.rased;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * يقرا ردود ليبيانا والمدار (USSD ولا رسايل) ويطلع منها: الرصيد بالدينار، الإنترنت الباقي والكلي،
 * الدقايق والرسايل، وتاريخ انتهاء الباقة. الشركات تبدّل صياغة ردودها، فالقراية بالوحدات والكلمات
 * (د.ل، GB، دقيقة، صالحة حتى…) مش بصيغة ثابتة.
 */
final class Parser {
    private Parser() { }

    static final class Reading {
        Double balance;          // دينار
        Double dataMb;           // الإنترنت الباقي بالميقا
        Double dataTotalMb;      // حجم الباقة كامل لو الرد ذكره
        Long minutes, sms;
        String expiry;           // yyyy-MM-dd
        boolean menu, error;

        boolean empty() {
            return balance == null && dataMb == null && minutes == null && sms == null && expiry == null;
        }

        /** يضيف اللي في r فوق اللي عندنا (الجديد يغلب). */
        void merge(Reading r) {
            if (r == null) return;
            if (r.balance != null) balance = r.balance;
            if (r.dataMb != null) { dataMb = r.dataMb; dataTotalMb = r.dataTotalMb != null ? r.dataTotalMb : dataTotalMb; }
            if (r.minutes != null) minutes = r.minutes;
            if (r.sms != null) sms = r.sms;
            if (r.expiry != null) expiry = r.expiry;
        }
    }

    /** أرقام هندية/فارسية لإنجليزية، والفاصلة العشرية العربية لنقطة. */
    static String digits(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '\u0660' && c <= '\u0669') c = (char) ('0' + (c - '\u0660'));
            else if (c >= '\u06F0' && c <= '\u06F9') c = (char) ('0' + (c - '\u06F0'));
            else if (c == '\u066B') c = '.';
            else if (c == '\u066C') c = ',';
            else if (c == '\u200F' || c == '\u200E' || c == '\u061C' || c == '\u202A' || c == '\u202B' || c == '\u202C') continue;
            else if (c == '\u00A0') c = ' ';
            b.append(c);
        }
        return b.toString();
    }

    private static final String NUM = "(\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?|\\d+(?:[.,]\\d+)?)";
    private static final String CUR = "(?:د\\s*\\.?\\s*ل(?!\\p{L})|دينار|دنانير|LYD|L\\.?D(?!\\p{L})|dinars?(?!\\p{L})"
            // عملات الدول اللي يسافرلها: تونس، مصر، الأردن
            + "|TND|DT(?!\\p{L})|د\\s*\\.\\s*ت(?!\\p{L})|EGP|LE(?!\\p{L})|جنيه|ج\\s*\\.\\s*م(?!\\p{L})|JOD|JD(?!\\p{L})|د\\s*\\.\\s*أ(?!\\p{L}))";
    private static final String DATA_U = "(GB|G\\.B|Gb|gb|جيجا(?:بايت)?|جيقا|قيقا|غيغا(?:بايت)?|جيغا|MB|M\\.B|Mb|mb|ميجا(?:بايت)?|ميقا|ميغا(?:بايت)?|ميجابايت|KB|Kb|kb|كيلو(?:بايت)?|TB|تيرا)";
    private static final String MIN_U = "(?:دقيقة|دقائق|دقايق|دقيقه|min(?:ute)?s?\\b|MIN\\b|Min\\b)";
    private static final String SMS_U = "(?:رسالة|رسائل|رسايل|رساله|SMS|sms)";

    private static final Pattern P_CUR_AFTER = Pattern.compile(NUM + "\\s*" + CUR, Pattern.CASE_INSENSITIVE);
    private static final Pattern P_CUR_BEFORE = Pattern.compile("(?:LYD|LD)\\s*" + NUM, Pattern.CASE_INSENSITIVE);
    private static final Pattern P_BAL_KEY = Pattern.compile("(?:رصيد|balance|credit|crédit|solde)[^0-9\\n]{0,30}?" + NUM, Pattern.CASE_INSENSITIVE);
    private static final Pattern P_DATA = Pattern.compile(NUM + "\\s*" + DATA_U);
    private static final Pattern P_MIN = Pattern.compile(NUM + "\\s*" + MIN_U, Pattern.CASE_INSENSITIVE);
    private static final Pattern P_SMS = Pattern.compile(NUM + "\\s*" + SMS_U);
    private static final Pattern P_DMY = Pattern.compile("(?<![\\d])(\\d{1,2})[/\\-.](\\d{1,2})[/\\-.](\\d{4}|\\d{2})(?![\\d])");
    private static final Pattern P_YMD = Pattern.compile("(?<![\\d])(\\d{4})[/\\-.](\\d{1,2})[/\\-.](\\d{1,2})(?![\\d])");
    private static final Pattern P_MENU_LINE = Pattern.compile("(?m)^\\s*\\d{1,2}\\s*[.\\-)\\u066B:]\\s*\\S");
    private static final Pattern P_ERR = Pattern.compile("(خطأ|غير صحيح|غير صالح|فشل|تعذر|غير متاح|غير معروف|error|invalid|failed|unknown application|connection problem|MMI)", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_LEFT = Pattern.compile("(متبقي|المتبقي|متبقية|المتبقية|الباقي|باقي|يتبقى|remaining|left|available|المتاح|متاح)", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_EXP = Pattern.compile("(صالح|صالحة|صلاحية|الصلاحية|حتى|لغاية|ينتهي|تنتهي|انتهاء|تاريخ الانتهاء|expire|expiry|expires|valid|until|till)", Pattern.CASE_INSENSITIVE);

    static double num(String s) {
        s = s.trim();
        if (s.matches("\\d{1,3}(,\\d{3})+(\\.\\d+)?")) s = s.replace(",", "");
        else s = s.replace(',', '.');
        return Double.parseDouble(s);
    }

    static double toMb(double v, String unit) {
        String u = unit.toLowerCase(Locale.ROOT);
        if (u.startsWith("g") || u.contains("جيجا") || u.contains("جيقا") || u.contains("قيقا") || u.contains("غيغا") || u.contains("جيغا")) return v * 1024;
        if (u.startsWith("k") || u.contains("كيلو")) return v / 1024;
        if (u.startsWith("t") || u.contains("تيرا")) return v * 1024 * 1024;
        return v;
    }

    static Reading parse(String raw) {
        Reading r = new Reading();
        if (raw == null) return r;
        String t = digits(raw);
        if (t.trim().isEmpty()) return r;

        Matcher mm = P_MENU_LINE.matcher(t);
        int menuLines = 0;
        while (mm.find()) menuLines++;

        // الإنترنت: كل القيم مع وحداتها
        List<double[]> data = new ArrayList<>(); // {mb, start, end}
        Matcher md = P_DATA.matcher(t);
        while (md.find()) data.add(new double[]{toMb(num(md.group(1)), md.group(2)), md.start(), md.end()});
        if (!data.isEmpty()) pickData(t, data, r);

        // الرصيد: رقم جنبه عملة، ولا كلمة «رصيد» قبله ورقم مش متبوع بوحدة إنترنت/دقايق
        Double cur = pickCurrency(t);
        if (cur != null) r.balance = cur;
        else {
            Matcher mb = P_CUR_BEFORE.matcher(t);
            if (mb.find()) r.balance = num(mb.group(1));
            else {
                Matcher mk = P_BAL_KEY.matcher(t);
                while (mk.find()) {
                    String after = t.substring(mk.end(), Math.min(t.length(), mk.end() + 14));
                    if (after.matches("(?s)\\s*" + DATA_U + ".*") || after.matches("(?s)\\s*" + MIN_U + ".*")
                            || after.matches("(?s)\\s*" + SMS_U + ".*") || after.matches("(?s)\\s*[/\\-.]\\d.*")
                            || after.matches("(?s)\\s*%.*")) continue;
                    String before = t.substring(Math.max(0, mk.start(1) - 1), mk.start(1));
                    if (before.matches("[/\\-]")) continue;
                    r.balance = num(mk.group(1));
                    break;
                }
            }
        }

        Matcher mi = P_MIN.matcher(t);
        if (mi.find()) r.minutes = Math.round(num(mi.group(1)));
        Matcher ms = P_SMS.matcher(t);
        while (ms.find()) {
            String g = ms.group(1);
            // «رسالة» بعد رقم هاتف ولا كود مش عدد رسايل
            if (g.length() > 5) continue;
            r.sms = Math.round(num(g));
            break;
        }

        r.expiry = pickDate(t);
        r.menu = menuLines >= 2 && r.empty();
        r.error = r.empty() && !r.menu && P_ERR.matcher(t).find();
        return r;
    }

    private static final Pattern P_AMOUNT_KEY = Pattern.compile("(بقيمة|قيمة|القيمة|مبلغ|المبلغ|خصم|تم خصم|سعر|بسعر|تكلفة|amount|value|price|cost|charged|deducted)", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_BALANCE_WORD = Pattern.compile("(رصيد|balance|credit)", Pattern.CASE_INSENSITIVE);

    /** لو فيه أكثر من مبلغ بالدينار (قيمة الكرت والرصيد الجديد)، ناخذو اللي قبله كلمة «رصيد» ومش «بقيمة». */
    private static Double pickCurrency(String t) {
        Matcher mc = P_CUR_AFTER.matcher(t);
        List<int[]> pos = new ArrayList<>();
        List<Double> val = new ArrayList<>();
        while (mc.find()) { pos.add(new int[]{mc.start(1), mc.end()}); val.add(num(mc.group(1))); }
        if (val.isEmpty()) return null;
        if (val.size() == 1) return val.get(0);
        Double firstPlain = null;
        for (int i = 0; i < val.size(); i++) {
            int from = Math.max(i == 0 ? 0 : pos.get(i - 1)[1], pos.get(i)[0] - 30);
            String before = t.substring(from, pos.get(i)[0]);
            boolean amount = P_AMOUNT_KEY.matcher(before).find();
            if (!amount && P_BALANCE_WORD.matcher(before).find()) return val.get(i);
            if (!amount && firstPlain == null) firstPlain = val.get(i);
        }
        return firstPlain != null ? firstPlain : val.get(val.size() - 1);
    }

    private static void pickData(String t, List<double[]> data, Reading r) {
        // «7.4 GB من 20 GB» ولا «7.4/20 GB» ولا «of»
        for (int i = 0; i + 1 < data.size(); i++) {
            String between = t.substring((int) data.get(i)[2], (int) data.get(i + 1)[1]);
            if (between.matches("(?s)\\s*(من|of|/|out of)\\s*")) {
                r.dataMb = data.get(i)[0];
                r.dataTotalMb = data.get(i + 1)[0];
                return;
            }
        }
        Pattern slash = Pattern.compile(NUM + "\\s*/\\s*" + NUM + "\\s*" + DATA_U);
        Matcher sm = slash.matcher(t);
        if (sm.find()) {
            r.dataMb = toMb(num(sm.group(1)), sm.group(3));
            r.dataTotalMb = toMb(num(sm.group(2)), sm.group(3));
            return;
        }
        // الأقرب لكلمة «متبقي/باقي»
        Matcher ml = P_LEFT.matcher(t);
        double[] best = null;
        int bestDist = Integer.MAX_VALUE;
        while (ml.find()) {
            for (double[] d : data) {
                int dist = (int) Math.min(Math.abs(d[1] - ml.end()), Math.abs(ml.start() - d[2]));
                if (dist < bestDist) { bestDist = dist; best = d; }
            }
        }
        if (best != null && bestDist <= 40) { r.dataMb = best[0]; return; }
        if (data.size() == 1) { r.dataMb = data.get(0)[0]; return; }
        // أكثر من قيمة بلا دلالة: المجموع (باقات متعددة) ما نضمنوش، فناخذو الأولى
        r.dataMb = data.get(0)[0];
    }

    private static String pickDate(String t) {
        List<Object[]> found = new ArrayList<>(); // {iso, start}
        Matcher a = P_YMD.matcher(t);
        while (a.find()) {
            String iso = iso(Integer.parseInt(a.group(1)), Integer.parseInt(a.group(2)), Integer.parseInt(a.group(3)));
            if (iso != null) found.add(new Object[]{iso, a.start()});
        }
        Matcher b = P_DMY.matcher(t);
        while (b.find()) {
            // ما ناخذوش جزء من تاريخ سنة-شهر-يوم اللي لقيناه
            boolean inside = false;
            for (Object[] f : found) {
                int s = (Integer) f[1];
                if (b.start() >= s && b.start() < s + 10) inside = true;
            }
            if (inside) continue;
            int y = Integer.parseInt(b.group(3));
            if (y < 100) y += 2000;
            String iso = iso(y, Integer.parseInt(b.group(2)), Integer.parseInt(b.group(1)));
            if (iso != null) found.add(new Object[]{iso, b.start()});
        }
        if (found.isEmpty()) return null;
        Matcher k = P_EXP.matcher(t);
        Object[] best = null;
        int bestDist = Integer.MAX_VALUE;
        while (k.find()) {
            for (Object[] f : found) {
                int s = (Integer) f[1];
                if (s < k.end()) continue;
                int d = s - k.end();
                if (d < bestDist) { bestDist = d; best = f; }
            }
        }
        if (best != null && bestDist <= 60) return (String) best[0];
        return (String) found.get(found.size() - 1)[0];
    }

    private static String iso(int y, int m, int d) {
        if (y < 2000 || y > 2100 || m < 1 || m > 12 || d < 1 || d > 31) return null;
        return String.format(Locale.ROOT, "%04d-%02d-%02d", y, m, d);
    }

    /** نتيجة الشحن من الرد: true نجح، false فشل، null ما نعرفوش. */
    static Boolean rechargeOk(String raw) {
        if (raw == null) return null;
        String t = digits(raw).toLowerCase(Locale.ROOT);
        if (t.matches("(?s).*(غير صحيح|غير صالح|مستخدم|مستعمل|سبق|خطأ|فشل|مرفوض|تعذر|قائمة الحجز|invalid|used|failed|error|wrong|not valid).*")) return false;
        if (t.matches("(?s).*(تم|بنجاح|نجاح|تمت|اضافة|إضافة|شحن|تعبئة|success|successful|recharged|added|credited).*")) return true;
        return null;
    }
}
