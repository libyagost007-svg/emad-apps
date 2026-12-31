package ly.emad.rasaili;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * رصيد الخط وباقاته من رسائل ليبيانا والمدار: الرصيد، الإنترنت المتبقي، الدقائق، وتاريخ الانتهاء.
 * الصيغ تختلف، فالقراءة مرنة: كلمات «متبقي/من/باقة/صالحة حتى/تنتهي بعد». كود جافا خالص قابل للاختبار.
 */
final class LineParse {
    private LineParse() { }

    static final int DATA = 1, MIN = 2, SMS = 3, OTHER = 0;

    static final class Bundle {
        int kind; double left = Double.NaN, total = Double.NaN; long expiry = -1; long at;
        /** الإنترنت بالميجا داخلياً. */
        Bundle copy() { Bundle b = new Bundle(); b.kind = kind; b.left = left; b.total = total; b.expiry = expiry; b.at = at; return b; }
        boolean hasAmount() { return !Double.isNaN(left) || !Double.isNaN(total); }
    }

    static final class Info {
        double balance = Double.NaN; long expiry = -1, balanceExpiry = -1, balanceAt = -1; final List<Bundle> bundles = new ArrayList<>();
        boolean empty() { return Double.isNaN(balance) && bundles.isEmpty() && expiry < 0; }
    }

    private static final String NUM = "(\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?|\\d+(?:\\.\\d+)?)";
    private static final Pattern MONEY_BAL = Pattern.compile(
            "(?:رصيدك الأساسي|رصيدك الاساسي|رصيدك الحالي|الرصيد الحالي|رصيدك الرئيسي|الرصيد الأساسي|الرصيد الاساسي|رصيد حسابك|رصيدك|الرصيد|balance)"
                    + "(?:\\s*(?:هو|هي|:|=|الآن|الان|المتاح|المتبقي|الحالي|الأساسي|الاساسي))*\\s*:?\\s*" + NUM + "\\s*(د\\.?\\s?ل|دينار|lyd|ld)?",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DATA_AMT = Pattern.compile(NUM + "\\s*(جيجابايت|جيجا بايت|جيجا|غيغابايت|غيغا|قيقا|ميجابايت|ميجا بايت|ميجا|ميغابايت|ميغا|ميقا|gb|mb)(?![a-z])",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern MIN_AMT = Pattern.compile(NUM + "\\s*(دقيقة|دقائق|دقايق|min|mins|minutes)", Pattern.CASE_INSENSITIVE);
    private static final Pattern SMS_AMT = Pattern.compile(NUM + "\\s*(رسالة|رسائل|sms)", Pattern.CASE_INSENSITIVE);
    private static final Pattern LEFT_WORD = Pattern.compile("(متبقي|المتبقي|متبقية|المتبقية|متبقى|باقي|الباقي|تبقى|يتبقى|رصيدك من|رصيد الباقة|رصيد باقتك|remaining|left)", Pattern.CASE_INSENSITIVE);
    private static final Pattern FRESH = Pattern.compile("(تم الاشتراك|تم اشتراكك|تم تفعيل|تم تجديد|تم شراء|subscribed|activated|renewed)", Pattern.CASE_INSENSITIVE);
    private static final Pattern EXP_WORD = Pattern.compile("(صالح|صالحة|صلاحية|تنتهي|ينتهي|انتهاء|الانتهاء|حتى|لغاية|الى غاية|إلى غاية|حتي|expire|expires|expiry|valid)", Pattern.CASE_INSENSITIVE);
    private static final Pattern DATE = Pattern.compile("(?<!\\d)(\\d{4})[/\\-.](\\d{1,2})[/\\-.](\\d{1,2})(?!\\d)|(?<!\\d)(\\d{1,2})[/\\-.](\\d{1,2})[/\\-.](\\d{4}|\\d{2})(?![\\d/])");
    private static final Pattern REL = Pattern.compile("(?:تنتهي|ينتهي|تنتهى|صالحة|صالح|متبقي على انتهائها|انتهاء)[^\\d]{0,20}?(?:بعد|خلال|لمدة)\\s*(\\d+)\\s*(يوم|ايام|أيام|يوما|يوماً)");
    private static final String[] AR_MONTHS = {"يناير", "فبراير", "مارس", "ابريل", "إبريل", "أبريل", "مايو", "يونيو", "يوليو", "اغسطس", "أغسطس", "سبتمبر", "اكتوبر", "أكتوبر", "نوفمبر", "ديسمبر"};
    private static final int[] AR_MONTH_NUM = {1, 2, 3, 4, 4, 4, 5, 6, 7, 8, 8, 9, 10, 10, 11, 12};

    static Info parse(String body, long at) {
        Info info = new Info();
        String t = Parse.norm(body).replace('\n', ' ');
        String low = t.toLowerCase(Locale.ROOT);

        // الرصيد بالدينار: «رصيدك … 12.350 د.ل»، ومش رقم بعده ميجا أو دقيقة
        Matcher mb = MONEY_BAL.matcher(t);
        while (mb.find()) {
            String after = low.substring(mb.end(), Math.min(low.length(), mb.end() + 12));
            if (mb.group(2) == null && after.matches("^\\s*(جيجا|ميجا|ميغا|غيغا|قيقا|ميقا|gb|mb|g\\b|m\\b|دقيق|دقائق|رسال|sms).*")) continue;
            info.balance = Parse.num(mb.group(1));
        }

        long exp = expiry(t, at);
        info.expiry = exp;
        boolean fresh = FRESH.matcher(t).find();
        addBundles(info, t, DATA_AMT, DATA, fresh, exp, at);
        addBundles(info, t, MIN_AMT, MIN, fresh, exp, at);
        if (info.bundles.isEmpty() || Pattern.compile("(?:رسالة|رسائل|sms).{0,4}(?:متبقي|المتبقي)|(?:متبقي|المتبقي).{0,15}(?:رسالة|رسائل)").matcher(low).find())
            addBundles(info, t, SMS_AMT, SMS, fresh, exp, at);
        if (info.bundles.isEmpty() && exp > 0 && low.matches("(?s).*(باق|bundle|package).*")) {
            Bundle b = new Bundle(); b.kind = OTHER; b.expiry = exp; b.at = at; info.bundles.add(b);
        }
        return info;
    }

    private static void addBundles(Info info, String t, Pattern p, int kind, boolean fresh, long exp, long at) {
        Matcher m = p.matcher(t);
        List<double[]> vals = new ArrayList<>(); List<Integer> pos = new ArrayList<>();
        while (m.find()) {
            double v = Parse.num(m.group(1));
            if (Double.isNaN(v)) continue;
            if (kind == DATA) {
                String u = m.group(2).toLowerCase(Locale.ROOT);
                boolean gb = u.startsWith("ج") || u.startsWith("غ") || u.startsWith("ق") || u.startsWith("g");
                v = gb ? v * 1024 : v;
            }
            vals.add(new double[]{v}); pos.add(m.start());
        }
        if (vals.isEmpty()) return;
        Bundle b = new Bundle(); b.kind = kind; b.expiry = exp; b.at = at;
        // «X من Y» أو «X من أصل Y»: متبقي X من Y
        if (vals.size() >= 2) {
            int a = pos.get(0), c = pos.get(1);
            String between = t.substring(a, c);
            if (between.matches("(?s).*\\s(من|من أصل|من اصل|of|/)\\s*$") || between.matches("(?s).*\\d\\s*(?:\\p{L}+)?\\s*(من|من أصل|من اصل|of)\\s*")) {
                b.left = vals.get(0)[0]; b.total = vals.get(1)[0];
                info.bundles.add(b);
                return;
            }
        }
        // «متبقي 45 دقيقة من 300»: الرقم بعد «من» بدون وحدة = نفس الوحدة
        Matcher of = Pattern.compile("^\\s*(?:من أصل|من اصل|من|of|/)\\s*" + NUM + "(?!\\s*(?:د\\.?\\s?ل|دينار))").matcher(t.substring(mEnd(p, t, pos.get(0))));
        if (of.find()) {
            double tot = Parse.num(of.group(1));
            if (kind == DATA && unitIsGb(p, t, pos.get(0))) tot *= 1024;
            if (!Double.isNaN(tot) && tot >= vals.get(0)[0]) { b.left = vals.get(0)[0]; b.total = tot; info.bundles.add(b); return; }
        }
        int first = pos.get(0);
        String before = t.substring(Math.max(0, first - 30), first);
        if (LEFT_WORD.matcher(before).find() || LEFT_WORD.matcher(t.substring(first, Math.min(t.length(), first + 40))).find()) b.left = vals.get(0)[0];
        else if (fresh) { b.total = vals.get(0)[0]; b.left = b.total; }
        else b.left = vals.get(0)[0];
        if (vals.size() >= 2 && Double.isNaN(b.total) && vals.get(1)[0] > b.left) b.total = vals.get(1)[0];
        info.bundles.add(b);
    }

    private static int mEnd(Pattern p, String t, int start) {
        Matcher m = p.matcher(t);
        return m.find(start) ? m.end() : start;
    }

    private static boolean unitIsGb(Pattern p, String t, int start) {
        Matcher m = p.matcher(t);
        if (!m.find(start)) return false;
        String u = m.group(2).toLowerCase(Locale.ROOT);
        return u.startsWith("ج") || u.startsWith("غ") || u.startsWith("ق") || u.startsWith("g");
    }

    /** تاريخ انتهاء الباقة أو الرصيد: تاريخ بعد «صالحة حتى/تنتهي»، أو «تنتهي بعد N أيام». -1 لو ما فيش. */
    static long expiry(String t, long at) {
        Matcher r = REL.matcher(t);
        if (r.find()) return endOfDay(at + Long.parseLong(r.group(1)) * 24 * 3600 * 1000L);
        if (t.matches("(?s).*(تنتهي|ينتهي|تنتهى)\\s*(اليوم|الليلة).*")) return endOfDay(at);
        if (t.matches("(?s).*(تنتهي|ينتهي|تنتهى)\\s*(غدا|غداً|غدًا|بكرة|بكره|غدوة).*")) return endOfDay(at + 24 * 3600 * 1000L);
        Matcher w = EXP_WORD.matcher(t);
        while (w.find()) {
            String after = t.substring(w.end(), Math.min(t.length(), w.end() + 40));
            long d = firstDate(after);
            if (d > 0) return d;
        }
        return -1;
    }

    private static long firstDate(String s) {
        Matcher d = DATE.matcher(s);
        if (d.find()) {
            int y, mo, da;
            if (d.group(1) != null) { y = Integer.parseInt(d.group(1)); mo = Integer.parseInt(d.group(2)); da = Integer.parseInt(d.group(3)); }
            else { da = Integer.parseInt(d.group(4)); mo = Integer.parseInt(d.group(5)); y = Integer.parseInt(d.group(6)); if (y < 100) y += 2000; }
            if (mo >= 1 && mo <= 12 && da >= 1 && da <= 31) return endOfDay(date(y, mo, da));
        }
        for (int i = 0; i < AR_MONTHS.length; i++) {
            Matcher m = Pattern.compile("(\\d{1,2})\\s*" + AR_MONTHS[i] + "(?:\\s*(\\d{4}))?").matcher(s);
            if (m.find()) {
                Calendar now = Calendar.getInstance();
                int y = m.group(2) != null ? Integer.parseInt(m.group(2)) : now.get(Calendar.YEAR);
                return endOfDay(date(y, AR_MONTH_NUM[i], Integer.parseInt(m.group(1))));
            }
        }
        return -1;
    }

    private static long date(int y, int m, int d) {
        Calendar c = Calendar.getInstance(); c.clear(); c.set(y, m - 1, d, 12, 0, 0); return c.getTimeInMillis();
    }

    static long endOfDay(long t) {
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(t);
        c.set(Calendar.HOUR_OF_DAY, 23); c.set(Calendar.MINUTE, 59); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    // ---------------- حالة الخط من كل رسائله ----------------

    /** آخر حالة: الرصيد من أحدث رسالة فيها رصيد، وأحدث باقة من كل نوع. الرسائل من الأحدث للأقدم. */
    static Info latest(List<String> bodies, List<Long> dates) {
        return latest(bodies.size(), dates::get, i -> parse(bodies.get(i), dates.get(i)), i -> may(bodies.get(i)));
    }

    private static final int MAY_BALANCE = 16, MAY_EXPIRY = 1 << OTHER;
    private static final String[][] WORDS = {{"باق", "bundle", "package"}, {"جيجا", "غيغا", "قيقا", "ميجا", "ميغا", "ميقا", "gb", "mb"}, {"دقيقة", "دقائق", "دقايق", "min"}, {"رسالة", "رسائل", "sms"}, {"رصيد", "balance"}};

    /** ماذا يمكن أن تحمل الرسالة (بالكلمات فقط): بدون كلمة «جيجا» مثلاً لا تكون فيها باقة إنترنت. */
    static int may(String body) {
        String low = Parse.norm(body).toLowerCase(Locale.ROOT);
        int m = 0;
        for (int k = 0; k < WORDS.length; k++) for (String w : WORDS[k]) if (low.contains(w)) { m |= 1 << k; break; }
        return m;
    }

    /** نفس الحساب من رسائل مقروءة من قبل، ولا تُقرأ رسالة لا تضيف شيئاً لما وُجد. لا يغيّر شيئاً في القراءات نفسها. */
    static Info latest(int n, java.util.function.IntToLongFunction date, java.util.function.IntFunction<Info> read, java.util.function.IntUnaryOperator may) {
        Info out = new Info();
        boolean[] haveKind = new boolean[4];
        long onlyExpiry = -1, onlyExpiryAt = -1;
        for (int i = 0; i < n; i++) {
            int m = may.applyAsInt(i), need = (Double.isNaN(out.balance) ? MAY_BALANCE : 0) | (onlyExpiry < 0 ? MAY_EXPIRY : 0);
            for (int k = DATA; k <= SMS; k++) if (!haveKind[k]) need |= 1 << k;
            if ((m & need) == 0) continue;
            long at = date.applyAsLong(i);
            Info x = read.apply(i);
            if (Double.isNaN(out.balance) && !Double.isNaN(x.balance)) {
                out.balance = x.balance; out.balanceAt = at;
                if (x.bundles.isEmpty() && x.expiry > 0) out.balanceExpiry = x.expiry;
            }
            for (Bundle b : x.bundles) {
                if (b.kind == OTHER) { // «باقتك تنتهي بعد 3 أيام» بدون كمية
                    if (onlyExpiry < 0) { onlyExpiry = b.expiry; onlyExpiryAt = at; }
                    continue;
                }
                if (haveKind[b.kind]) continue;
                haveKind[b.kind] = true;
                out.bundles.add(b.copy());
            }
        }
        if (onlyExpiry > 0) {
            boolean applied = false;
            for (Bundle b : out.bundles) if (b.expiry < 0 && onlyExpiryAt >= b.at) { b.expiry = onlyExpiry; applied = true; break; }
            if (!applied && out.bundles.isEmpty()) { Bundle b = new Bundle(); b.kind = OTHER; b.expiry = onlyExpiry; b.at = onlyExpiryAt; out.bundles.add(b); }
        }
        out.bundles.sort((a, b) -> Integer.compare(a.kind == OTHER ? 9 : a.kind, b.kind == OTHER ? 9 : b.kind));
        for (Bundle b : out.bundles) if (b.expiry > 0 && (out.expiry < 0 || b.expiry < out.expiry)) out.expiry = b.expiry;
        return out;
    }

    /** «4.2 جيجا» أو «512 ميجا» أو «45 دقيقة». */
    static String amount(Bundle b, double v) {
        if (Double.isNaN(v)) return "";
        if (b.kind == DATA) {
            if (v >= 1024) return trim(v / 1024) + " جيجا";
            return trim(v) + " ميجا";
        }
        if (b.kind == MIN) return trim(v) + (v == 1 ? " دقيقة" : v <= 10 && v > 2 ? " دقائق" : " دقيقة");
        if (b.kind == SMS) return trim(v) + " رسالة";
        return trim(v);
    }

    static String trim(double v) {
        if (Math.abs(v - Math.round(v)) < 0.05) return String.valueOf(Math.round(v));
        return String.format(Locale.US, "%.1f", v);
    }

    static String kindName(int kind) {
        switch (kind) {
            case DATA: return "باقة الإنترنت";
            case MIN: return "باقة الدقائق";
            case SMS: return "باقة الرسائل";
            default: return "الباقة";
        }
    }
}
