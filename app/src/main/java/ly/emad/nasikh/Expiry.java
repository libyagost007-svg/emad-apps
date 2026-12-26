package ly.emad.nasikh;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** «صلاحية وثائق»: يقرا نوع الوثيقة وتاريخ انتهائها من نصها (رخصة، جواز، تأمين، بطاقة…). */
public final class Expiry {
    private Expiry() {}

    /** أنواع الوثائق بالترتيب اللي يظهر في الشاشة. */
    public static final String[] KINDS = {"رخصة سيارة", "رخصة قيادة", "جواز سفر", "تأمين", "بطاقة شخصية", "أخرى"};
    public static final int OTHER = 5;
    /** الاسم اللي يظهر في القائمة لكل نوع (يتعدّل). */
    public static final String[] NAMES = {"رخصة السيارة", "رخصة القيادة", "جواز السفر", "التأمين", "البطاقة الشخصية", "وثيقة"};

    public static final class Found {
        public int kind = OTHER;
        /** اليوم من 1970 (epochDay)، أو Long.MIN_VALUE لو ما لقيناش تاريخ. */
        public long day = Long.MIN_VALUE;
        /** التاريخ جنبه كلمة «انتهاء» أو ما يشبهها. */
        public boolean sure;
        public String name = NAMES[OTHER];
        public final List<Long> all = new ArrayList<>();
    }

    private static final String[] EN_MONTHS = {"jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"};
    // يناير…، والشهور الليبية القديمة (أي النار، النوار…)
    private static final String[][] AR_MONTHS = {
        {"يناير", "اي النار", "النار", "كانون الثاني"}, {"فبراير", "النوار", "شباط"}, {"مارس", "الربيع", "اذار"}, {"ابريل", "الطير", "نيسان"},
        {"مايو", "الماء", "ايار"}, {"يونيو", "الصيف", "حزيران"}, {"يوليو", "ناصر", "تموز"}, {"اغسطس", "هانيبال", "اب"},
        {"سبتمبر", "الفاتح", "ايلول"}, {"اكتوبر", "التمور", "تشرين الاول"}, {"نوفمبر", "الحرث", "تشرين الثاني"}, {"ديسمبر", "الكانون", "كانون الاول"}};

    private static final Pattern DMY = Pattern.compile("(?<![0-9])([0-9]{1,2})\\s*[/\\\\.\\-]\\s*([0-9]{1,2})\\s*[/\\\\.\\-]\\s*([0-9]{4}|[0-9]{2})(?![0-9])");
    private static final Pattern YMD = Pattern.compile("(?<![0-9])([0-9]{4})\\s*[/\\\\.\\-]\\s*([0-9]{1,2})\\s*[/\\\\.\\-]\\s*([0-9]{1,2})(?![0-9])");
    private static final Pattern DMONY = Pattern.compile("(?<![0-9])([0-9]{1,2})\\s*[\\-/ .]?\\s*([a-z]{3,9})\\.?(?:\\s*/\\s*[a-z]{3,5}\\.?)?\\s*[\\-/ .,]?\\s*([0-9]{4}|[0-9]{2})(?![0-9])");
    private static final Pattern MRZ = Pattern.compile("[a-z0-9<]{9}[0-9][a-z<]{3}([0-9]{6})[0-9][mf<]([0-9]{6})");

    private static final Pattern EXP = Pattern.compile(".*(?:انتهاء|الانتهاء|انتهائ|تنتهي|ينتهي|نهايه الصلاحيه|صالح حتي|صالحه حتي|صالح الي|صالحه الي|صالح لغايه|صالحه لغايه|لغايه|ساريه حتي|ساري حتي|سريان حتي|صلاحيه|expiry|expiration|expires|expire|valid until|valid thru|valid through|valid to|\\bexp\\b|date of exp).*");
    private static final Pattern NOT_EXP = Pattern.compile(".*(?:اصدار|الاصدار|تحرير|الميلاد|ميلاد|مواليد|بدايه|\\bissue|issued|birth|\\bdob\\b|date of iss).*");
    private static final Pattern RANGE = Pattern.compile(".*(?:الي|حتي|لغايه|\\bto\\b|until|till).*");

    static int kindOf(String all) {
        if (all.contains("جواز") || all.contains("passport") || all.contains("p<")) return 2;
        if (all.contains("تامين") || all.contains("insurance")) return 3;
        if (all.contains("رخصه قياده") || all.contains("رخصه سياقه") || all.contains("قياده") || all.contains("driving") || all.contains("driver")) return 1;
        if (all.contains("رخصه سير") || all.contains("رخصه سياره") || all.contains("رخصه مركبه") || all.contains("تسيير") || all.contains("ملكيه") || all.contains("رخصه تسيير") || all.contains("vehicle") || all.contains("registration")) return 0;
        // العنوان ما انقراش: رقم اللوحة واسم المالك في رخصة السيارة
        if (all.contains("رقم اللوحه") || all.contains("اللوحه") && all.contains("المالك") || all.contains("plate")) return 0;
        if (all.contains("بطاقه شخصيه") || all.contains("البطاقه الشخصيه") || all.contains("الرقم الوطني") || all.contains("بطاقه هويه") || all.contains("identity") || all.contains("id card") || all.contains("national id")) return 4;
        return OTHER;
    }

    private static int year(int y, int todayYear) {
        if (y >= 100) return y;
        int c = 2000 + y; return c > todayYear + 40 ? c - 100 : c;
    }

    private static long day(int y, int m, int d) {
        if (m < 1 || m > 12 || d < 1 || d > 31 || y < 1900 || y > 2200) return Long.MIN_VALUE;
        try { return LocalDate.of(y, m, d).toEpochDay(); } catch (Exception e) { return Long.MIN_VALUE; }
    }

    private static int month(String w) {
        for (int i = 0; i < 12; i++) if (w.startsWith(EN_MONTHS[i])) return i + 1;
        if (w.startsWith("janv")) return 1; if (w.startsWith("fev") || w.startsWith("fév")) return 2; if (w.startsWith("avr")) return 4; if (w.startsWith("mai")) return 5; if (w.startsWith("juin")) return 6; if (w.startsWith("juil")) return 7; if (w.startsWith("aou")) return 8;
        return 0;
    }

    /** كل التواريخ في السطر، بترتيب ظهورها. */
    static List<long[]> dates(String n, int todayYear) {
        List<long[]> out = new ArrayList<>(); // {day, position}
        boolean[] used = new boolean[n.length() + 1];
        Matcher m = YMD.matcher(n);
        while (m.find()) { long d = day(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3))); if (d != Long.MIN_VALUE) { out.add(new long[]{d, m.start()}); for (int i = m.start(); i < m.end(); i++) used[i] = true; } }
        m = DMY.matcher(n);
        while (m.find()) {
            if (used[m.start()]) continue;
            int a = Integer.parseInt(m.group(1)), b = Integer.parseInt(m.group(2)), y = year(Integer.parseInt(m.group(3)), todayYear);
            if (m.group(3).length() == 2 && (a > 31 || b > 12 && a > 12)) continue;
            long d = b > 12 && a <= 12 ? day(y, a, b) : day(y, b, a); // في ليبيا يوم/شهر/سنة، إلا لو الشهر واضح إنه الأول
            if (d != Long.MIN_VALUE) { out.add(new long[]{d, m.start()}); for (int i = m.start(); i < m.end(); i++) used[i] = true; }
        }
        m = DMONY.matcher(n);
        while (m.find()) {
            if (used[m.start()]) continue; int mo = month(m.group(2)); if (mo == 0) continue;
            long d = day(year(Integer.parseInt(m.group(3)), todayYear), mo, Integer.parseInt(m.group(1)));
            if (d != Long.MIN_VALUE) out.add(new long[]{d, m.start()});
        }
        // 14 يناير 2027
        for (int mo = 0; mo < 12; mo++) for (String w : AR_MONTHS[mo]) {
            Matcher a = Pattern.compile("(?<![0-9])([0-9]{1,2})\\s*(?:من\\s*)?(?:شهر\\s*)?" + Pattern.quote(w) + "\\s*(?:سنه|عام)?\\s*([0-9]{4})(?![0-9])").matcher(n);
            while (a.find()) { if (used[a.start()]) continue; long d = day(Integer.parseInt(a.group(2)), mo + 1, Integer.parseInt(a.group(1))); if (d != Long.MIN_VALUE) out.add(new long[]{d, a.start()}); }
        }
        out.sort((x, y) -> Long.compare(x[1], y[1]));
        return out;
    }

    public static Found read(List<String> raw, long today) {
        Found f = new Found(); int ty = LocalDate.ofEpochDay(today).getYear();
        List<String> ls = new ArrayList<>(); StringBuilder all = new StringBuilder();
        for (String r : raw) { String n = Namer.norm(r); ls.add(n); all.append(n).append('\n'); }
        f.kind = kindOf(all.toString());
        f.name = NAMES[f.kind];
        if (f.kind == 3 && all.toString().matches("(?s).*(?:سياره|مركبه|vehicle|\\bcar\\b|motor).*")) f.name = "تأمين السيارة";
        long best = Long.MIN_VALUE; int bestScore = Integer.MIN_VALUE;
        for (int i = 0; i < ls.size(); i++) {
            String n = ls.get(i);
            // جواز: سطر MRZ الثاني فيه تاريخ الانتهاء بعد الجنس
            Matcher z = MRZ.matcher(n.replace(" ", ""));
            if (z.find()) { String e = z.group(2); long d = day(year(Integer.parseInt(e.substring(0, 2)), ty), Integer.parseInt(e.substring(2, 4)), Integer.parseInt(e.substring(4, 6)));
                if (d != Long.MIN_VALUE) { f.all.add(d); int s = 150 + (d >= today ? 20 : 0); if (s > bestScore || s == bestScore && d > best) { bestScore = s; best = d; } } }
            List<long[]> ds = dates(n, ty); if (ds.isEmpty()) continue;
            boolean exp = EXP.matcher(n).matches(), not = NOT_EXP.matcher(n).matches();
            String prev = i > 0 ? ls.get(i - 1) : "", prev2 = i > 1 ? ls.get(i - 2) : "";
            boolean prevExp = !exp && i > 0 && dates(prev, ty).isEmpty() && EXP.matcher(prev).matches();
            boolean prevNot = i > 0 && dates(prev, ty).isEmpty() && NOT_EXP.matcher(prev).matches() && !EXP.matcher(prev).matches();
            boolean prev2Exp = !exp && !prevExp && i > 1 && dates(prev, ty).isEmpty() && dates(prev2, ty).isEmpty() && EXP.matcher(prev2).matches();
            for (int k = 0; k < ds.size(); k++) {
                long d = ds.get(k)[0]; f.all.add(d); int s = 0;
                if (exp) {
                    // «الإصدار 1-1-2025 الانتهاء 1-1-2027»: التاريخ اللي بعد كلمة الانتهاء
                    int at = Math.max(n.indexOf("انتهاء"), Math.max(n.indexOf("exp"), Math.max(n.indexOf("تنتهي"), Math.max(n.indexOf("حتي"), n.indexOf("valid")))));
                    s += 100; if (not && at >= 0) s += ds.get(k)[1] > at ? 30 : -60;
                } else if (prevExp) s += 70; else if (prev2Exp) s += 40;
                if (not && !exp) s -= 100;
                if (prevNot && !exp) s -= 50;
                // «من … إلى …»: آخر المدة هو الأبعد (السطر العربي ممكن ينقرا بالعكس)
                boolean range = RANGE.matcher(n).matches() || prev.matches(".*(?:(?:^|\\s)من|مده|المده|الفتره|period|from)\\s*[:.]?\\s*$") || n.matches(".*(?:مده|الفتره|period|from).*")
                        || ds.size() == 2 && n.replaceAll("[0-9/\\\\.\\-\\s]", "").isEmpty() && Math.abs(ds.get(0)[0] - ds.get(1)[0]) >= 25; // سطر فيه «تاريخ - تاريخ» بس
                if (ds.size() >= 2 && range) { long mx = Long.MIN_VALUE; for (long[] q : ds) mx = Math.max(mx, q[0]); s += d == mx ? 60 : -40; }
                if (d >= today) s += 20;
                if (s > bestScore || s == bestScore && d > best) { bestScore = s; best = d; }
            }
        }
        if (best != Long.MIN_VALUE) {
            // بلا أي كلمة: أبعد تاريخ في الوثيقة غالبا هو الانتهاء (الإصدار والميلاد قبله)
            if (bestScore < 40) { long far = Long.MIN_VALUE; for (long d : f.all) far = Math.max(far, d); best = far; }
            f.day = best; f.sure = bestScore >= 60;
        }
        return f;
    }

    public static String fmt(long day) { LocalDate d = LocalDate.ofEpochDay(day); return String.format(Locale.US, "%02d-%02d-%d", d.getDayOfMonth(), d.getMonthValue(), d.getYear()); }

    /** «باقي 23 يوم»، «باقي شهرين»، «انتهت من 5 أيام»… */
    public static String left(long day, long today) {
        long n = day - today;
        if (n == 0) return "تنتهي اليوم";
        if (n < 0) return "انتهت منذ " + days(-n);
        if (n <= 60) return "متبقٍ " + days(n);
        if (n < 365) { long m = Math.round(n / 30.4); return "متبقٍ " + months(m); }
        long y = n / 365, rem = Math.round((n - y * 365) / 30.4);
        if (rem >= 10) { y++; rem = 0; }
        String s = "متبقٍ " + (y == 1 ? "سنة" : y == 2 ? "سنتين" : y <= 10 ? y + " سنوات" : y + " سنة");
        if (rem >= 5) s += " ونصف";
        return s;
    }
    public static String days(long n) { return n == 1 ? "يوم" : n == 2 ? "يومين" : n <= 10 ? n + " أيام" : n + " يوم"; }
    public static String months(long n) { return n <= 1 ? "شهر" : n == 2 ? "شهرين" : n <= 10 ? n + " أشهر" : n + " شهر"; }
}
