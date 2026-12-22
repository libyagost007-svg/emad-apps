package ly.emad.souq;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** قراية كل مصدر من مصادر الويب. */
final class Sources {
    private Sources() { }

    static final String EAN_URL = "https://www.eanlibya.com/exchangerate/";
    static final String WASAT_TAG = "https://alwasat.ly/news/tags?tag=" + enc("أسعار الصرف");
    static final String CBL_URL = "https://cbl.gov.ly/currency-exchange-rates/";

    static String enc(String s) {
        try { return URLEncoder.encode(s, StandardCharsets.UTF_8.name()); } catch (Exception e) { return s; }
    }

    /** عين ليبيا: جدول السوق الموازي. */
    static Agg.Reading ean(long now) throws IOException {
        String text = Html.text(Net.get(EAN_URL));
        int i = Parser.norm(text).indexOf(Parser.norm("السوق الموازي"));
        String part = i >= 0 ? text.substring(i) : text;
        Map<String, Double> v = Parser.parse(part);
        if (!v.containsKey(Parser.USD)) throw new IOException("ما لقيناش سعر الدولار في الصفحة");
        long t = Parser.date(part, 12);
        return new Agg.Reading("ean", t > 0 && t <= now + Agg.HOUR ? t : now, v);
    }

    /** بوابة الوسط: آخر خبر للموازي وآخر خبر للرسمي. يرجع [موازي، رسمي]، وأي واحد ممكن يكون null. */
    static Agg.Reading[] wasat(long now) throws IOException {
        String tag = Net.get(WASAT_TAG);
        Agg.Reading par = null, off = null;
        String pu = Html.wasatLatest(tag, "الموازية");
        if (pu != null) par = wasatArticle(pu, "wasat", false, now);
        String ou = Html.wasatLatest(tag, "الرسمية");
        if (ou != null) off = wasatArticle(ou, "wasat_o", true, now);
        if (par == null && off == null) throw new IOException("ما لقيناش خبر الأسعار");
        return new Agg.Reading[]{par, off};
    }

    private static Agg.Reading wasatArticle(String url, String id, boolean official, long now) {
        try {
            String text = Html.text(Net.get(url));
            int i = Parser.norm(text).indexOf(Parser.norm("أسعار صرف العملات"));
            String part = i >= 0 ? text.substring(i, Math.min(text.length(), i + 3000)) : text;
            Map<String, Double> v = Parser.parse(part, official);
            if (!v.containsKey(Parser.USD)) return null;
            long t = Parser.date(part, official ? 11 : 15);
            return new Agg.Reading(id, t > 0 && t <= now + Agg.HOUR ? t : now, v);
        } catch (IOException e) { return null; }
    }

    /** مصرف ليبيا المركزي: جدول أسعار الصرف الرسمية، بتاريخ الجدول نفسه. */
    static Agg.Reading cbl(long now) throws IOException {
        String text = Html.text(Net.get(CBL_URL));
        Map<String, Double> v = Parser.parse(text, true);
        if (!v.containsKey(Parser.USD)) throw new IOException("ما لقيناش سعر الدولار الرسمي");
        long t = Parser.date(text, 10);
        return new Agg.Reading("cbl", t > 0 && t <= now + Agg.HOUR ? t : now, v);
    }

    /** المنشورات اللي ناخذ منها سعر: آخر منشور فيه سعر، واللي قبله بثلاث ساعات بالكثير. */
    static final long POST_WINDOW = 3 * Agg.HOUR;

    static boolean isDollarKey(String k) {
        int d = k.indexOf('.');
        String b = d >= 0 && (k.startsWith(Parser.BGZ + ".") || k.startsWith(Parser.TIP + ".")) ? k.substring(d + 1) : k;
        if (b.startsWith("usd") || b.startsWith("chq")) return true;
        for (String x : Parser.BANKS) if (x.equals(b)) return true;
        return false;
    }

    static boolean dollarKeys(Map<String, Double> m) {
        for (String k : m.keySet()) if (isDollarKey(k)) return true;
        return false;
    }

    /** اسم آخر قناة تيليجرام انقرت، عشان نعرف مدينتها. */
    static final ThreadLocal<String> lastTitle = new ThreadLocal<>();

    /** قناة تيليجرام عامة: آخر سعر لكل عملة (ولكل مدينة) من منشورات آخر 36 ساعة. */
    static Agg.Reading telegram(String handle, long now) throws IOException {
        String html = Net.get("https://t.me/s/" + handle);
        lastTitle.set(Html.telegramTitle(html));
        List<Html.Post> posts = Html.telegramPosts(html);
        if (posts.isEmpty()) throw new IOException("القناة ما فيهاش منشورات عامة");
        Agg.Reading r = fromPosts("tg:" + handle, posts, now);
        if (r == null) throw new IOException("ما فيش سعر جديد في القناة");
        return r;
    }

    /** آخر منشور فيه سعر، واللي قبله في نفس الثلاث ساعات يكملوا الناقص. ما ناخذوش من منشور قديم. */
    static Agg.Reading fromPosts(String id, List<Html.Post> posts, long now) {
        Map<String, Double> v = new LinkedHashMap<>();
        long newest = 0;
        for (int i = posts.size() - 1; i >= 0; i--) {
            Html.Post p = posts.get(i);
            if (p.time > 0 && now - p.time > Agg.FRESH_PARALLEL) break;
            // الدولار والصك: من آخر منشور واللي قبله بثلاث ساعات بس، ما نخلطوش سعر قديم مع الجديد.
            // العملات الثانية (الجنيه، التونسي…) القناة تنشرها في منشورات غير، فناخذوها من آخر منشور فيه سعرها.
            boolean inWindow = newest == 0 || p.time == 0 || newest - p.time <= POST_WINDOW;
            if (Parser.foreignHits(p.text) > 0) continue;
            Map<String, Double> pv = Parser.parseCities(p.text);
            if (pv.isEmpty()) continue;
            if (newest == 0 && dollarKeys(pv)) newest = p.time > 0 ? p.time : now;
            for (Map.Entry<String, Double> e : pv.entrySet()) {
                if (v.containsKey(e.getKey())) continue;
                if (!inWindow && isDollarKey(e.getKey())) continue;
                v.put(e.getKey(), e.getValue());
            }
        }
        if (newest == 0) return null; // ما فيش منشور فيه سعر دولار
        if (v.isEmpty()) return null;
        return new Agg.Reading(id, newest, v);
    }
}
