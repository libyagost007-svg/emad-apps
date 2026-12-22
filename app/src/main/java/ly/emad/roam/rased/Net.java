package ly.emad.roam.rased;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** قراية صفحة من النت (للكاشف بس). قراية فقط: GET بلا تسجيل دخول ولا نماذج. */
final class Net {
    private Net() { }

    /** للاختبار: ردود وهمية حسب بداية الرابط (null = ما فيش نت). */
    static volatile Map<String, String> fake;
    static final List<String> fetched = Collections.synchronizedList(new ArrayList<>());

    static final String CODES_URL = "https://raw.githubusercontent.com/libyagost007-svg/emad-apps/roam/codes/codes.json";
    static final int MAX_BYTES = 700_000;

    static String get(String url) {
        fetched.add(url);
        Map<String, String> f = fake;
        if (f != null) {
            String best = null, val = null;
            for (Map.Entry<String, String> e : f.entrySet())
                if (url.startsWith(e.getKey()) && (best == null || e.getKey().length() > best.length())) { best = e.getKey(); val = e.getValue(); }
            return val;
        }
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(10_000);
            c.setReadTimeout(12_000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) RoamGuard/1.22");
            c.setRequestProperty("Accept-Language", "ar,en;q=0.8,fr;q=0.6");
            int code = c.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null) return null;
                String next = Finder.absolute(url, loc);
                return next == null || next.equals(url) ? null : getOnce(next);
            }
            if (code != 200) return null;
            return read(c.getInputStream());
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String getOnce(String url) {
        HttpURLConnection c = null;
        try {
            fetched.add(url);
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(10_000);
            c.setReadTimeout(12_000);
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) RoamGuard/1.22");
            if (c.getResponseCode() != 200) return null;
            return read(c.getInputStream());
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String read(InputStream in) throws java.io.IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n, total = 0;
        while ((n = in.read(b)) > 0 && total < MAX_BYTES) { o.write(b, 0, n); total += n; }
        in.close();
        return new String(o.toByteArray(), StandardCharsets.UTF_8);
    }

    static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; }
    }

    static String wikidataSearch(String q) {
        return "https://www.wikidata.org/w/api.php?action=wbsearchentities&format=json&language=en&type=item&limit=7&search=" + enc(q);
    }

    static String wikidataEntities(List<String> ids) {
        return "https://www.wikidata.org/w/api.php?action=wbgetentities&format=json&props=claims%7Clabels&languages=en&ids=" + enc(String.join("|", ids));
    }

    /** تخزين بسيط لملف الأكواد آخر مرة نزل. */
    static final Map<String, String> cache = new ConcurrentHashMap<>();
}
