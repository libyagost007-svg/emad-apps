package ly.emad.souq;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * يلقط الأسعار من أي نص عربي: جدول موقع، خبر، منشور قناة، أو رسالة قروب.
 * ما يعتمدش على شكل صفحة معينة، فلو الموقع غيّر تصميمه يظل يقرا الأرقام.
 */
final class Parser {
    private Parser() { }

    // مفاتيح الأسعار
    static final String BUY = "usd_buy", SELL = "usd_sell";
    static final String USD = "usd", CHQ = "chq", EUR = "eur", GBP = "gbp", EGP = "egp", TND = "tnd", TRY = "try";
    static final String JUM = "chq_jum", WAH = "chq_wah", TAN = "chq_tan", NCB = "chq_ncb", TAD = "chq_tad";
    /** المصارف اللي اختارها عماد لسعر الصك، بالترتيب. */
    static final String[] BANKS = {JUM, WAH, TAN, NCB};
    static final String[] BANK_NAMES = {"مصرف الجمهورية", "مصرف الوحدة", "مصرف التنمية", "التجاري الوطني"};
    static final String[] OTHER = {EUR, GBP, EGP, TND};

    private static final int K_USD = 1, K_CHQ = 2, K_CASH = 3, K_EUR = 4, K_GBP = 5, K_EGP = 6, K_TND = 7, K_TRY = 8,
            K_JUM = 10, K_WAH = 11, K_TAN = 12, K_NCB = 13, K_TAD = 14;

    /** الكلمات بعد التطبيع (أ→ا، ة→ه، ى→ي). الأطول أول. */
    private static final Object[][] KEYS = {
            {"التجاره والتنميه", K_TAD}, {"التجاره و التنميه", K_TAD},
            {"التجاري الوطني", K_NCB}, {"المصرف التجاري", K_NCB}, {"التجاري", K_NCB},
            {"الجمهوريه", K_JUM}, {"جمهوريه", K_JUM},
            {"الوحده", K_WAH}, {"وحده", K_WAH},
            {"التنميه", K_TAN}, {"تنميه", K_TAN},
            {"جنيه مصري", K_EGP}, {"الجنيه المصري", K_EGP}, {"المصري", K_EGP},
            {"جنيه استرليني", K_GBP}, {"الاسترليني", K_GBP}, {"استرليني", K_GBP}, {"باوند", K_GBP}, {"الباوند", K_GBP},
            {"الصكوك", K_CHQ}, {"صكوك", K_CHQ}, {"الصك", K_CHQ}, {"صك", K_CHQ}, {"شيكات", K_CHQ}, {"شيك", K_CHQ},
            {"كاش", K_CASH}, {"نقدي", K_CASH}, {"نقدا", K_CASH}, {"الكاش", K_CASH},
            {"الدولار", K_USD}, {"دولار", K_USD}, {"usd", K_USD},
            {"اليورو", K_EUR}, {"يورو", K_EUR}, {"eur", K_EUR},
            {"التونسي", K_TND}, {"تونسي", K_TND},
            {"التركيه", K_TRY}, {"تركيه", K_TRY}, {"التركي", K_TRY},
    };

    /** عملات تشبه الكلمات فوق لكن مش هي، نمسحها قبل القراية. */
    private static final String[] MASK = {
            "الدولار الكندي", "دولار كندي", "الدولار الاسترالي", "دولار استرالي", "الدولار السنغافوري",
            "الدولار النيوزلندي", "دولار هونج كونج", "دولار هونغ كونغ", "الجنيه السوداني",
            "الدينار البحريني", "الدينار الكويتي", "الدينار الاردني", "الدينار العراقي", "الدينار الجزائري",
    };

    private static final Pattern NUM = Pattern.compile("(?<![\\d.,])(\\d{1,3})(?:[.,](\\d{1,4}))?(?![\\d])");
    private static final Pattern DINAR_AFTER = Pattern.compile("^\\s*(دينار|د\\s?\\.?\\s?ل|ل\\.?\\s?د|lyd)");

    /** يوحّد الحروف والأرقام: أرقام عربية→إنجليزية، أ/إ/آ→ا، ة→ه، ى→ي، ويشيل التشكيل والتطويل. */
    static String norm(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '\u0660' && c <= '\u0669') c = (char) ('0' + (c - '\u0660'));
            else if (c >= '\u06F0' && c <= '\u06F9') c = (char) ('0' + (c - '\u06F0'));
            else if (c == '\u066B') c = '.';
            else if (c == '\u066C') c = ',';
            else if (c == 'أ' || c == 'إ' || c == 'آ' || c == 'ٱ') c = 'ا';
            else if (c == 'ة') c = 'ه';
            else if (c == 'ى') c = 'ي';
            else if (c == 'ـ' || (c >= '\u064B' && c <= '\u0652') || c == '\u0670') continue;
            else if (c == '\u200F' || c == '\u200E' || c == '\u202A' || c == '\u202B' || c == '\u202C'
                    || c == '\u2066' || c == '\u2067' || c == '\u2068' || c == '\u2069' || c == '\u00A0') c = ' ';
            b.append(Character.toLowerCase(c));
        }
        return b.toString();
    }

    static double[] range(String key, boolean official) {
        if (official) {
            switch (key) {
                case USD: return new double[]{3, 12};
                case EUR: return new double[]{3, 14};
                case GBP: return new double[]{4, 16};
                case TND: return new double[]{0.8, 4.5};
                case EGP: return new double[]{0.03, 0.6};
                case TRY: return new double[]{0.03, 1};
                default: return new double[]{3, 12};
            }
        }
        switch (key) {
            case EUR: return new double[]{5, 30};
            case GBP: return new double[]{6, 35};
            case EGP: return new double[]{0.05, 0.8};
            case TND: return new double[]{1, 9};
            case TRY: return new double[]{0.05, 1.5};
            default: return new double[]{5, 25}; // الدولار كاش وصك وكل المصارف
        }
    }

    private static final class Hit { final int start, end, kind; Hit(int s, int e, int k) { start = s; end = e; kind = k; } }

    /** يقرا النص ويرجع أول سعر لكل مفتاح. official=true يستعمل حدود السعر الرسمي. */
    /** «دينار ليبي = 4.70 جنيه مصري»: كم وحدة من العملة في الدينار، فالسعر بالدينار هو المقلوب. */
    private static final Pattern PER_LYD = Pattern.compile("دينار[\\s.]*ليبي\\s*[=:]?\\s*(\\d{1,3}(?:[.,]\\d{1,4})?)\\s*(جنيه[\\s.]*مصري|جنيه|دينار[\\s.]*تونسي|ليره[\\s.]*تركي[ه]?|ليره)");

    static Map<String, Double> parse(String text, boolean official) {
        String t = norm(text);
        Map<String, Double> inv = new LinkedHashMap<>();
        Matcher pm = PER_LYD.matcher(t);
        StringBuilder masked = new StringBuilder(t);
        while (pm.find()) {
            double x = Double.parseDouble(pm.group(1).replace(',', '.'));
            String cur = pm.group(2), key = cur.startsWith("جنيه") ? EGP : cur.contains("تونس") ? TND : TRY;
            if (x > 0) {
                double v = 1.0 / x;
                double[] r = range(key, official);
                if (v >= r[0] && v <= r[1] && !inv.containsKey(key)) inv.put(key, v);
            }
            for (int j = pm.start(); j < pm.end(); j++) masked.setCharAt(j, '#'); // ما يتقراش مرة ثانية بالغلط
        }
        t = masked.toString();
        for (String m : MASK) {
            String nm = norm(m);
            int i;
            while ((i = t.indexOf(nm)) >= 0) {
                // في الجداول نمسح السطر كله، عشان «دولار واحد» متاع الكندي ما يتحسبش أمريكي
                int nl = t.indexOf('\n', i);
                int end = nl >= 0 && nl - i <= 200 ? nl : i + nm.length();
                StringBuilder mask = new StringBuilder();
                for (int j = i; j < end; j++) mask.append('#');
                t = t.substring(0, i) + mask + t.substring(end);
            }
        }
        List<Hit> hits = new ArrayList<>();
        boolean[] used = new boolean[t.length()];
        for (Object[] k : KEYS) {
            String w = (String) k[0];
            int from = 0, i;
            while ((i = t.indexOf(w, from)) >= 0) {
                boolean free = true;
                for (int j = i; j < i + w.length(); j++) if (used[j]) { free = false; break; }
                if (free) {
                    for (int j = i; j < i + w.length(); j++) used[j] = true;
                    hits.add(new Hit(i, i + w.length(), (Integer) k[1]));
                }
                from = i + 1;
            }
        }
        Collections.sort(hits, (a, b) -> Integer.compare(a.start, b.start));
        boolean cheque = false;
        for (Hit h : hits) if (h.kind == K_CHQ) { cheque = true; break; }
        // أسماء المصارف تعني شي بس لو النص يحكي على الصك، وإلا نشيلها («الوحدة: دولار واحد» في جدول المركزي)
        if (!cheque || official) hits.removeIf(h -> h.kind >= K_JUM);

        Map<String, Double> out = new LinkedHashMap<>();
        boolean dollarCtx = false;
        for (int n = 0; n < hits.size(); n++) {
            Hit h = hits.get(n);
            int end = n + 1 < hits.size() ? hits.get(n + 1).start : t.length();
            end = Math.min(end, h.end + 90);
            String seg = h.end < end ? t.substring(h.end, end) : "";
            String key;
            switch (h.kind) {
                case K_USD: key = USD; dollarCtx = true; break;
                case K_CASH: key = USD; break;
                case K_CHQ: key = CHQ; break;
                case K_EUR: key = EUR; dollarCtx = false; break;
                case K_GBP: key = GBP; dollarCtx = false; break;
                case K_EGP: key = EGP; dollarCtx = false; break;
                case K_TND: key = TND; dollarCtx = false; break;
                case K_TRY: key = TRY; dollarCtx = false; break;
                case K_JUM: key = cheque ? JUM : null; break;
                case K_WAH: key = cheque ? WAH : null; break;
                case K_TAN: key = cheque ? TAN : null; break;
                case K_NCB: key = cheque ? NCB : null; break;
                case K_TAD: key = cheque ? TAD : null; break;
                default: key = null;
            }
            if (key == null || official && key.startsWith("chq")) continue;
            if (h.kind == K_CASH && !dollarCtx && out.containsKey(USD)) continue;
            Double v = firstNumber(seg, key, official);
            if (v == null) continue;
            if (!out.containsKey(key)) out.put(key, v);
        }
        for (Map.Entry<String, Double> e : inv.entrySet()) out.put(e.getKey(), e.getValue());
        // سعر الشراء والبيع للدولار لو المنشور يذكرهم
        if (!official && t.contains("دولار")) {
            String[][] bs = {{"شراء", BUY}, {"بيع", SELL}};
            for (String[] b : bs) {
                int i = t.indexOf(b[0]);
                while (i >= 0 && !out.containsKey(b[1])) {
                    Double v = firstNumber(t.substring(i + b[0].length(), Math.min(t.length(), i + b[0].length() + 30)), USD, false);
                    if (v != null) out.put(b[1], v);
                    i = t.indexOf(b[0], i + 1);
                }
            }
        }
        return out;
    }

    static Map<String, Double> parse(String text) { return parse(text, false); }

    /** أول رقم مقبول في المقطع: فيه فاصلة عشرية، أو وراه «دينار/د.ل»، وداخل حدود العملة. */
    static Double firstNumber(String seg, String key, boolean official) {
        double[] r = range(key, official);
        Matcher m = NUM.matcher(seg);
        while (m.find()) {
            String ip = m.group(1), fp = m.group(2);
            String rest = seg.substring(m.end());
            boolean dinar = DINAR_AFTER.matcher(rest).find();
            // تاريخ أو ساعة (17 ديسمبر، 15:47، 2026-12-21) مش سعر
            if (fp == null && !dinar) continue;
            if (rest.startsWith(":") || rest.startsWith("/") || rest.startsWith("-")) continue;
            int s = m.start();
            if (s > 0 && (seg.charAt(s - 1) == ':' || seg.charAt(s - 1) == '/' || seg.charAt(s - 1) == '-') && fp != null && fp.length() == 2 && !dinar) continue;
            double v = Double.parseDouble(ip + (fp == null ? "" : "." + fp));
            if (key.equals(EGP) && v >= 5 && v <= 60 && !official) v = v / 100.0; // «لكل 100 جنيه»
            if (v >= r[0] && v <= r[1]) return v;
        }
        return null;
    }

    // ───────── هل النص ليبي؟ ─────────

    private static final String[] LIBYA = {"ليبيا", "ليبي", "بنغازي", "طرابلس", "مصراته", "سبها", "الدينار", "دينار", "د.ل", "المشير", "فينيسيا", "الفندق البلدي", "المركزي"};
    private static final String[] FOREIGN = {"العراق", "عراقي", "بغداد", "البصره", "اربيل", "النجف", "كربلاء", "السليمانيه",
            "سوريا", "السوري", "دمشق", "حلب", "لبنان", "اللبنانيه", "بيروت", "اليمن", "صنعاء", "عدن", "السودان", "الخرطوم",
            "في مصر", "بمصر", "القاهره", "البنك الاهلي المصري", "الجزائر", "الجزائري", "المغرب", "الدرهم", "تونس العاصمه", "الاردن", "عمان الاردن", "الريال اليمني", "ليره سوريه", "ليره لبنانيه"};

    static int libyaHits(String text) {
        String t = norm(text);
        int n = 0;
        for (String w : LIBYA) if (t.contains(norm(w))) n++;
        return n;
    }

    static int foreignHits(String text) {
        String t = norm(text);
        int n = 0;
        for (String w : FOREIGN) if (t.contains(norm(w))) n++;
        return n;
    }

    static boolean mentions(String text, String word) { return norm(text).contains(norm(word)); }
    // ───────── التواريخ المكتوبة بالعربي ─────────

    private static final String[] MONTHS = {"يناير", "فبراير", "مارس", "ابريل", "مايو", "يونيو", "يوليو", "اغسطس", "سبتمبر", "اكتوبر", "نوفمبر", "ديسمبر"};
    private static final String[] MONTHS2 = {"كانون الثاني", "شباط", "اذار", "نيسان", "ايار", "حزيران", "تموز", "اب", "ايلول", "تشرين الاول", "تشرين الثاني", "كانون الاول"};
    private static final Pattern AR_DATE = Pattern.compile("(\\d{1,2})\\s+([\\u0621-\\u064A ]{2,14}?)\\s+(\\d{4})(?:\\s*[-–،,]?\\s*(\\d{1,2}):(\\d{2}))?");
    private static final Pattern ISO_DATE = Pattern.compile("(\\d{4})-(\\d{2})-(\\d{2})");

    /** يقرا أول تاريخ في النص («21 ديسمبر 2026 - 15:47» أو «2026-11-03») بتوقيت ليبيا. يرجع 0 لو ما لقاش. */
    static long date(String text, int defaultHour) {
        String t = norm(text);
        Matcher m = AR_DATE.matcher(t);
        while (m.find()) {
            String name = m.group(2).trim();
            int month = -1;
            for (int i = 0; i < 12; i++) if (name.equals(norm(MONTHS[i])) || name.equals(norm(MONTHS2[i]))) { month = i + 1; break; }
            if (month < 0) continue;
            int day = Integer.parseInt(m.group(1)), year = Integer.parseInt(m.group(3));
            int hh = m.group(4) != null ? Integer.parseInt(m.group(4)) : defaultHour, mm = m.group(5) != null ? Integer.parseInt(m.group(5)) : 0;
            try {
                return java.time.ZonedDateTime.of(year, month, day, hh, mm, 0, 0, java.time.ZoneId.of("Africa/Tripoli")).toInstant().toEpochMilli();
            } catch (RuntimeException e) { return 0; }
        }
        m = ISO_DATE.matcher(t);
        if (m.find()) {
            try {
                return java.time.ZonedDateTime.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)),
                        defaultHour, 0, 0, 0, java.time.ZoneId.of("Africa/Tripoli")).toInstant().toEpochMilli();
            } catch (RuntimeException e) { return 0; }
        }
        return 0;
    }
    // ───────── المدينة: بنغازي ولا سوق المشير في طرابلس ─────────

    static final String BGZ = "bgz", TIP = "tip";
    private static final String[] BGZ_WORDS = {"بنغازي", "فينيسيا", "فينسيا"};
    private static final String[] TIP_WORDS = {"طرابلس", "المشير"};

    static String cityName(String city) { return BGZ.equals(city) ? "بنغازي" : TIP.equals(city) ? "المشير" : "ليبيا عامة"; }

    /** المدينة اللي يحكي عليها النص (اسم قناة أو قروب). null لو ما فيش أو فيه الثنتين. */
    static String cityOf(String text) {
        String t = norm(text);
        boolean b = false, p = false;
        for (String w : BGZ_WORDS) if (t.contains(norm(w))) b = true;
        for (String w : TIP_WORDS) if (t.contains(norm(w))) p = true;
        return b == p ? null : b ? BGZ : TIP;
    }

    /**
     * يقرا منشور ممكن يكون فيه سعر بنغازي وسعر المشير مع بعض.
     * الجزء اللي بعد اسم المدينة يتحسب ليها (مفاتيح مثل bgz.usd و tip.chq)،
     * والجزء اللي ما فيهوش مدينة يرجع بمفاتيح عادية.
     */
    static Map<String, Double> parseCities(String text) {
        String t = norm(text);
        List<int[]> marks = new ArrayList<>(); // {مكان، 0=بنغازي 1=المشير}
        for (String w : BGZ_WORDS) { String nw = norm(w); int i = -1; while ((i = t.indexOf(nw, i + 1)) >= 0) marks.add(new int[]{i, 0}); }
        for (String w : TIP_WORDS) { String nw = norm(w); int i = -1; while ((i = t.indexOf(nw, i + 1)) >= 0) marks.add(new int[]{i, 1}); }
        if (marks.isEmpty()) return parse(text);
        Collections.sort(marks, (a, b) -> Integer.compare(a[0], b[0]));
        Map<String, Double> out = new LinkedHashMap<>();
        boolean both = false;
        for (int[] m : marks) if (m[1] != marks.get(0)[1]) { both = true; break; }
        if (!both) {
            String city = marks.get(0)[1] == 0 ? BGZ : TIP;
            for (Map.Entry<String, Double> e : parse(text).entrySet()) out.put(city + "." + e.getKey(), e.getValue());
            return out;
        }
        // قبل أول مدينة: عام
        for (Map.Entry<String, Double> e : parse(t.substring(0, marks.get(0)[0])).entrySet()) out.put(e.getKey(), e.getValue());
        int i = 0;
        while (i < marks.size()) {
            int kind = marks.get(i)[1], start = marks.get(i)[0], j = i + 1;
            while (j < marks.size() && marks.get(j)[1] == kind) j++;
            int end = j < marks.size() ? marks.get(j)[0] : t.length();
            String city = kind == 0 ? BGZ : TIP;
            for (Map.Entry<String, Double> e : parse(t.substring(start, end)).entrySet()) {
                String k = city + "." + e.getKey();
                if (!out.containsKey(k)) out.put(k, e.getValue());
            }
            i = j;
        }
        return out;
    }
}
