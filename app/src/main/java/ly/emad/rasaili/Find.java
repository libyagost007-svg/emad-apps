package ly.emad.rasaili;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * اللي ينضغط داخل الرسالة: رقم حساب، رقم تلفون، مبلغ — وروابط الخرائط.
 * المواقع على النص الأصلي نفسه (الأرقام العربية مقبولة). كود جافا خالص قابل للاختبار.
 */
final class Find {
    private Find() { }

    static final int ACCOUNT = 1, PHONE = 2, AMOUNT = 3, IBAN = 4, NUMBER = 5, DATE = 6, TIME = 7, CARD = 8, REF = 9, DIAL = 10;

    static final class Item {
        final int start, end, type; final String value;
        Item(int start, int end, int type, String value) { this.start = start; this.end = end; this.type = type; this.value = value; }
        String label() {
            switch (type) {
                case PHONE: return "رقم هاتف";
                case AMOUNT: return "مبلغ";
                case IBAN: return "رقم الآيبان";
                case NUMBER: return "الرقم";
                case DATE: return "التاريخ";
                case TIME: return "الوقت";
                case CARD: return "رقم الكرت";
                case REF: return "الرقم المرجعي";
                case DIAL: return "رمز الطلب";
                default: return "رقم حساب";
            }
        }
    }

    private static final String D = "[0-9\\u0660-\\u0669\\u06F0-\\u06F9]";
    private static final Pattern URL = Pattern.compile("(?i)\\b(?:https?://|www\\.)\\S+");
    private static final Pattern IBAN_P = Pattern.compile("(?i)\\bLY" + D + "{2}(?:\\s?" + D + "){21}(?!" + D + ")");
    private static final Pattern PHONE_P = Pattern.compile("(?<![" + "0-9\\u0660-\\u0669\\u06F0-\\u06F9+])((?:\\+|00)?(?:218)?[\\s-]?0?9[1-6](?:[\\s-]?" + D + "){7})(?!" + D + ")");
    /** رقم متصل من 10 لين 25 خانة، أو مجموعات من 4 أرقام بينها مسافة (1234 5678 9012). */
    private static final Pattern RUN = Pattern.compile("(?<!" + D + "|[*xX•])(" + D + "{10,25}|" + D + "{4}(?: " + D + "{4}){2,5}(?: " + D + "{1,4})?)(?!" + D + ")");
    private static final Pattern MONEY = Pattern.compile("(?i)(" + D + "{1,3}(?:[,٬]" + D + "{3})+(?:[.٫]" + D + "+)?|" + D + "+(?:[.٫]" + D + "+)?)\\s*(?:د\\.?\\s?ل|دينار|lyd|ld\\b)"
            + "|(?:lyd|د\\.ل)\\s*(" + D + "{1,3}(?:[,٬]" + D + "{3})+(?:[.٫]" + D + "+)?|" + D + "+(?:[.٫]" + D + "+)?)");

    static List<Item> items(String text) {
        List<Item> out = new ArrayList<>();
        if (text == null || text.isEmpty()) return out;
        known(text, out, new ArrayList<>());
        out.sort((a, b) -> Integer.compare(a.start, b.start));
        return out;
    }

    private static void known(String text, List<Item> out, List<int[]> taken) {
        Matcher u = URL.matcher(text);
        while (u.find()) taken.add(new int[]{u.start(), u.end()});
        String card = Parse.cardCode(text);

        Matcher m = IBAN_P.matcher(text);
        while (m.find()) add(out, taken, m.start(), m.end(), IBAN, Parse.norm(m.group()).replace(" ", "").toUpperCase(Locale.ROOT));
        m = PHONE_P.matcher(text);
        while (m.find()) {
            String digits = Parse.norm(m.group(1)).replaceAll("[\\s-]", "");
            int s = m.start(1);
            while (s < m.end(1) && (Character.isWhitespace(text.charAt(s)) || text.charAt(s) == '-')) s++; // الخط تحت الرقم بس، من غير المسافة اللي قبله
            add(out, taken, s, m.end(1), PHONE, phone(digits));
        }
        m = RUN.matcher(text);
        while (m.find()) {
            String digits = Parse.norm(m.group(1)).replaceAll("[\\s-]", "");
            if (card != null && card.equals(digits)) continue; // كرت شحن: له زر «اشحن الكرت»
            if (digits.length() < 10) continue;
            add(out, taken, m.start(1), m.end(1), ACCOUNT, digits);
        }
        m = MONEY.matcher(text);
        while (m.find()) {
            int g = m.group(1) != null ? 1 : 2;
            String v = Parse.norm(m.group(g)).replace("٬", ",").replace("٫", ".").replace(",", "");
            add(out, taken, m.start(g), m.end(g), AMOUNT, v);
        }
    }

    // ---------------- 1.24: أي رقم ثاني في الرسالة ----------------
    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+");
    private static final Pattern USSD = Pattern.compile("[*#]+\\d+(?:[*#]+\\d+)*#");
    /** حروف لاتينية لازقة في أرقام: FT26365AB12. */
    private static final Pattern MIXED = Pattern.compile("(?<![A-Za-z0-9])(?=[A-Za-z0-9]*[A-Za-z]\\d)[A-Za-z0-9]+");
    /** كلمات تنكتب لازقة قبل الرقم وما هيش منه. */
    private static final Pattern WORD_BEFORE = Pattern.compile("(?i)(?:no|nr|num|number|id|ref|tel|mob|acc|acct|code|pin|otp|usd|eur|lyd|ld|tnd|egp|sar|aed)\\d+[a-z]*");
    private static final Pattern THOUSANDS = Pattern.compile("\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?");
    private static final Pattern DATE_P = Pattern.compile("(?:\\d{1,2}([-/.])\\d{1,2}\\1(?:\\d{4}|\\d{2})|\\d{4}([-/.])\\d{1,2}\\2\\d{1,2})");
    private static final Pattern TIME_P = Pattern.compile("(?:[01]?\\d|2[0-4]):[0-5]\\d(?::[0-5]\\d)?");
    /** «1-3100000»: ترقيم سطر وبعده الرقم، أو رقمين طوال بينهم شرطة. */
    private static final Pattern MARKER = Pattern.compile("(\\d{1,2})-(\\d{5,})"), TWO = Pattern.compile("(\\d{6,})[-/.](\\d{6,})"), DOT_MARKER = Pattern.compile("(\\d{1,2})\\.(\\d{6,})");

    /**
     * كل رقم في الرسالة. search = البحث داخل المحادثة: كل رقم مهما كان قصير، والتاريخ والوقت كاملين.
     * غير البحث: الأرقام من 4 خانات، من غير التواريخ والأوقات والسنين، باش رسائل المصارف ما تتعبّاش خطوط.
     * buttons = الرسالة تحتها أزرار (رمز التحقق والكرت)، فما نكرروهاش في العرض العادي.
     */
    static List<Item> all(String text, boolean search, boolean buttons) {
        List<Item> out = new ArrayList<>();
        if (text == null || text.isEmpty()) return out;
        String t = digits(text);
        List<int[]> taken = new ArrayList<>();
        Matcher m = EMAIL.matcher(t);
        while (m.find()) taken.add(new int[]{m.start(), m.end()});
        if (search) {
            m = URL.matcher(t);
            while (m.find()) taken.add(new int[]{m.start(), m.end()});
            m = USSD.matcher(t);
            while (m.find()) add(out, taken, m.start(), m.end(), DIAL, m.group());
        }
        known(t, out, taken); // بأرقام لاتينية: الهاتف المكتوب ٠٩١… يتعرف عليه كهاتف
        String card = Parse.cardCode(text), otp = Parse.otp(text);
        boolean[] used = new boolean[t.length()];
        for (int[] x : taken) for (int i = Math.max(0, x[0]); i < Math.min(t.length(), x[1]); i++) used[i] = true;
        List<Item> more = new ArrayList<>();
        if (card != null) { // رقم الكرت ممكن يكون مجموعات بينها مسافات أو شرطات
            Matcher c = Pattern.compile("(?<!\\d)" + card.replaceAll("(?<=\\d)(?=\\d)", "[ -]?") + "(?!\\d)").matcher(t);
            while (c.find()) put(more, used, c.start(), c.end(), CARD, card);
        }
        m = MIXED.matcher(t);
        while (m.find()) {
            String g = m.group();
            if (count(g) >= 4 && !WORD_BEFORE.matcher(g).matches()) put(more, used, m.start(), m.end(), REF, g);
        }
        // أرقام بينها فاصل واحد من غير مسافة: 12/01/2027، 10:30، 2026-118، 1,250.500
        for (int i = 0; i < t.length(); ) {
            if (!num(t, i)) { i++; continue; }
            int s = i;
            while (num(t, i) || i + 1 < t.length() && "-/.,:".indexOf(t.charAt(i)) >= 0 && num(t, i + 1)) i++;
            if (i < t.length() && (t.charAt(i) == '\uFE0F' || t.charAt(i) == '\u20E3')) continue; // رمز تعبيري فيه رقم
            split(more, used, t, s, i);
        }
        for (Item i : more) {
            boolean shownBelow = buttons && (i.type == CARD || otp != null && otp.equals(i.value.replaceAll("\\D", "")));
            if (search || !shownBelow && i.type != DATE && i.type != TIME && count(i.value) >= 4 && !i.value.matches("(?:19|20)\\d{2}")
                    && (i.start == 0 || "*#xX•".indexOf(t.charAt(i.start - 1)) < 0)) out.add(i);
        }
        out.sort((a, b) -> Integer.compare(a.start, b.start));
        return out;
    }

    /** يقسم المجموعة لأرقامها: التاريخ والوقت ورقم القضية يقعدوا كاملين، والفاصلة بين رقمين تفصلهم. */
    private static void split(List<Item> out, boolean[] used, String t, int s, int e) {
        String g = t.substring(s, e);
        boolean free = true;
        for (int i = s; i < e && free; i++) if (used[i]) free = false;
        int at = -1; // مكان الفاصل اللي نقسم عنده
        if (first(g, "-/.,:") < 0) { put(out, used, s, e, NUMBER, g); return; }
        if (!free || g.length() > 40) { each(out, used, t, s, e, "-/.,:"); return; }
        if (DATE_P.matcher(g).matches()) { put(out, used, s, e, DATE, g); return; }
        else if (TIME_P.matcher(g).matches()) { put(out, used, s, e, TIME, g); return; }
        else if (THOUSANDS.matcher(g).matches()) { put(out, used, s, e, NUMBER, g.replace(",", "")); return; }
        else if (g.indexOf(',') >= 0) { each(out, used, t, s, e, ","); return; } // قائمة: كل رقم بروحه
        else if (g.indexOf(':') >= 0) at = g.indexOf('-') >= 0 ? g.lastIndexOf('-') : g.indexOf(':'); // 10:30-12:45
        else if (MARKER.matcher(g).matches() || TWO.matcher(g).matches()) at = first(g, "-/.");
        else if (DOT_MARKER.matcher(g).matches() && (s == 0 || t.charAt(s - 1) == '\n')) at = g.indexOf('.');
        if (at < 0) { put(out, used, s, e, NUMBER, g); return; }
        split(out, used, t, s, s + at);
        split(out, used, t, s + at + 1, e);
    }

    private static void each(List<Item> out, boolean[] used, String t, int s, int e, String seps) {
        for (int a = s, b = s; b <= e; b++) if (b == e || seps.indexOf(t.charAt(b)) >= 0) { split(out, used, t, a, b); a = b + 1; }
    }

    private static boolean num(String t, int i) { return i < t.length() && t.charAt(i) >= '0' && t.charAt(i) <= '9'; }

    private static int first(String g, String seps) {
        for (int i = 0; i < g.length(); i++) if (seps.indexOf(g.charAt(i)) >= 0) return i;
        return -1;
    }

    private static void put(List<Item> out, boolean[] used, int s, int e, int type, String value) {
        for (int i = s; i < e; i++) if (used[i]) return;
        for (int i = s; i < e; i++) used[i] = true;
        out.add(new Item(s, e, type, value));
    }

    private static int count(String s) { int n = 0; for (int i = 0; i < s.length(); i++) if (s.charAt(i) >= '0' && s.charAt(i) <= '9') n++; return n; }

    /** نفس النص بأرقام لاتينية، وكل حرف في مكانه (عكس Parse.norm اللي يشيل علامات الاتجاه). */
    private static String digits(String s) {
        char[] c = s.toCharArray();
        for (int i = 0; i < c.length; i++) {
            if (c[i] >= '\u0660' && c[i] <= '\u0669') c[i] = (char) ('0' + (c[i] - '\u0660'));
            else if (c[i] >= '\u06F0' && c[i] <= '\u06F9') c[i] = (char) ('0' + (c[i] - '\u06F0'));
            else if (c[i] == '\u066B') c[i] = '.';
            else if (c[i] == '\u066C') c[i] = ',';
        }
        return new String(c);
    }

    private static void add(List<Item> out, List<int[]> taken, int s, int e, int type, String value) {
        for (int[] t : taken) if (s < t[1] && e > t[0]) return;
        taken.add(new int[]{s, e});
        out.add(new Item(s, e, type, value));
    }

    /** رقم ليبي بصيغة 09xxxxxxxx، وغيره كما هو. */
    static String phone(String digits) {
        String d = digits;
        if (d.startsWith("+218")) d = "0" + d.substring(4);
        else if (d.startsWith("00218")) d = "0" + d.substring(5);
        else if (d.startsWith("218") && d.length() == 12) d = "0" + d.substring(3);
        if (d.matches("9[1-6]\\d{7}")) d = "0" + d;
        return d;
    }

    // ---------------- روابط الخرائط ----------------
    private static final String NUMF = "(-?\\d{1,3}\\.\\d+)";
    private static final Pattern[] LOC = {
            Pattern.compile("(?i)(?:maps\\.google\\.[a-z.]+|google\\.[a-z.]+/maps)[^\\s]*?[?&](?:q|query|ll|daddr|destination)=(?:loc:)?" + NUMF + "(?:,|%2C)\\s*" + NUMF),
            Pattern.compile("(?i)google\\.[a-z.]+/maps[^\\s]*?@" + NUMF + "," + NUMF),
            Pattern.compile("(?i)\\bgeo:" + NUMF + "," + NUMF),
            Pattern.compile("(?i)openstreetmap\\.org/[^\\s]*?mlat=" + NUMF + "&(?:amp;)?mlon=" + NUMF),
            Pattern.compile("(?i)openstreetmap\\.org/[^\\s]*?#map=\\d+/" + NUMF + "/" + NUMF),
    };

    /** {خط العرض، خط الطول} من رابط خرائط داخل النص، أو null. */
    static double[] location(String text) {
        if (text == null) return null;
        for (Pattern p : LOC) {
            Matcher m = p.matcher(text);
            if (m.find()) {
                try {
                    double lat = Double.parseDouble(m.group(1)), lng = Double.parseDouble(m.group(2));
                    if (Math.abs(lat) <= 90 && Math.abs(lng) <= 180 && !(lat == 0 && lng == 0)) return new double[]{lat, lng};
                } catch (Exception ignored) { }
            }
        }
        return null;
    }

    static String mapsLink(double lat, double lng) {
        return String.format(Locale.US, "https://maps.google.com/?q=%.5f,%.5f", lat, lng);
    }

    static String locationMessage(double lat, double lng) { return "موقعي: " + mapsLink(lat, lng); }
}
