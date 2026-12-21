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

    static final int ACCOUNT = 1, PHONE = 2, AMOUNT = 3, IBAN = 4;

    static final class Item {
        final int start, end, type; final String value;
        Item(int start, int end, int type, String value) { this.start = start; this.end = end; this.type = type; this.value = value; }
        String label() {
            switch (type) {
                case PHONE: return "رقم تلفون";
                case AMOUNT: return "مبلغ";
                case IBAN: return "رقم الآيبان";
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
        List<int[]> taken = new ArrayList<>();
        Matcher u = URL.matcher(text);
        while (u.find()) taken.add(new int[]{u.start(), u.end()});
        String card = Parse.cardCode(text);

        Matcher m = IBAN_P.matcher(text);
        while (m.find()) add(out, taken, m.start(), m.end(), IBAN, Parse.norm(m.group()).replace(" ", "").toUpperCase(Locale.ROOT));
        m = PHONE_P.matcher(text);
        while (m.find()) {
            String digits = Parse.norm(m.group(1)).replaceAll("[\\s-]", "");
            add(out, taken, m.start(1), m.end(1), PHONE, phone(digits));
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
        out.sort((a, b) -> Integer.compare(a.start, b.start));
        return out;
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
