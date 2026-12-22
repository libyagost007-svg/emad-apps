package ly.emad.roam.rased;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * «كاشف الأكواد»: منطق بحت (بلا أندرويد) لخط من شركة جديدة.
 * - يعرف الدولة من رمز الشبكة (MCC).
 * - يقرا ملف أكوادنا (JSON) ونتيجة ويكي داتا (الموقع الرسمي للشركة).
 * - يلقط أكواد *...# من صفحات موقع الشركة مع الكلام اللي حواليها، ويعلّم كل كود: استعلام ولا فيه فلوس.
 * ما يطلب ولا كود: هذا كله قراية بس.
 */
final class Finder {
    private Finder() { }

    static final String INQ = "inq", MONEY = "money", UNKNOWN = "unknown";

    static final class Found {
        String code, label = "", kind = UNKNOWN, source = "";
        boolean picked;
        @Override public String toString() { return code + "|" + kind + "|" + label; }
    }

    // ------------------------------------------------------------------ الدولة
    private static final Map<String, String[]> MCC = new LinkedHashMap<>();
    static {
        MCC.put("606", new String[]{"ليبيا", "Libya", "ly"});
        MCC.put("602", new String[]{"مصر", "Egypt", "eg"});
        MCC.put("605", new String[]{"تونس", "Tunisia", "tn"});
        MCC.put("416", new String[]{"الأردن", "Jordan", "jo"});
        MCC.put("603", new String[]{"الجزائر", "Algeria", "dz"});
        MCC.put("604", new String[]{"المغرب", "Morocco", "ma"});
        MCC.put("420", new String[]{"السعودية", "Saudi Arabia", "sa"});
        MCC.put("424", new String[]{"الإمارات", "United Arab Emirates", "ae"});
        MCC.put("286", new String[]{"تركيا", "Turkey", "tr"});
        MCC.put("222", new String[]{"إيطاليا", "Italy", "it"});
        MCC.put("208", new String[]{"فرنسا", "France", "fr"});
        MCC.put("234", new String[]{"بريطانيا", "United Kingdom", "uk"});
        MCC.put("262", new String[]{"ألمانيا", "Germany", "de"});
        MCC.put("214", new String[]{"إسبانيا", "Spain", "es"});
        MCC.put("422", new String[]{"عُمان", "Oman", "om"});
        MCC.put("427", new String[]{"قطر", "Qatar", "qa"});
        MCC.put("634", new String[]{"السودان", "Sudan", "sd"});
        MCC.put("415", new String[]{"لبنان", "Lebanon", "lb"});
    }

    /** «تونس» من 605، ولا «رمز الدولة 999» لو ما نعرفوهاش. */
    static String countryAr(String mcc) {
        String[] c = MCC.get(mcc);
        return c != null ? c[0] : "رمز الدولة " + mcc;
    }

    static String countryEn(String mcc) {
        String[] c = MCC.get(mcc);
        return c != null ? c[1] : "";
    }

    static String tld(String mcc) {
        String[] c = MCC.get(mcc);
        return c != null ? c[2] : "";
    }

    // ------------------------------------------------------------------ ملف الأكواد
    /** ملف أكوادنا: {"operators":{"605-03":{"name":..,"site":..,"codes":[{"code","label","kind"}]}}}. */
    static List<Found> fromCodesFile(String json, String mccmnc) {
        List<Found> out = new ArrayList<>();
        try {
            JSONObject op = new JSONObject(json).getJSONObject("operators").optJSONObject(mccmnc);
            if (op == null) return out;
            JSONArray a = op.optJSONArray("codes");
            if (a == null) return out;
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Found f = new Found();
                f.code = normalize(o.getString("code"));
                if (f.code == null) continue;
                f.label = o.optString("label", "");
                String k = o.optString("kind", "");
                f.kind = MONEY.equals(k) ? MONEY : INQ.equals(k) ? INQ : classify(f.label);
                f.source = "file";
                f.picked = INQ.equals(f.kind);
                out.add(f);
            }
        } catch (Exception ignored) { }
        return out;
    }

    static String siteFromCodesFile(String json, String mccmnc) {
        try {
            JSONObject op = new JSONObject(json).getJSONObject("operators").optJSONObject(mccmnc);
            return op == null ? null : emptyToNull(op.optString("site", ""));
        } catch (Exception e) { return null; }
    }

    // ------------------------------------------------------------------ ويكي داتا
    /** أرقام الكيانات من نتيجة wbsearchentities. */
    static List<String> wikidataIds(String json) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONObject(json).getJSONArray("search");
            for (int i = 0; i < a.length(); i++) out.add(a.getJSONObject(i).getString("id"));
        } catch (Exception ignored) { }
        return out;
    }

    /**
     * يختار الموقع الرسمي (P856) من نتيجة wbgetentities: الأفضل اللي اسمه فيه اسم الشركة وموقعه بنطاق الدولة.
     * يرجع null لو ما فيش ولا كيان عنده موقع.
     */
    static String pickSite(String json, String carrier, String mcc) {
        String best = null;
        int bestScore = -1;
        String name = carrier == null ? "" : carrier.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9\\u0600-\\u06ff]", "");
        String tl = tld(mcc);
        String countryEn = countryEn(mcc).toLowerCase(Locale.ROOT);
        try {
            JSONObject ents = new JSONObject(json).getJSONObject("entities");
            for (java.util.Iterator<String> it = ents.keys(); it.hasNext(); ) {
                JSONObject e = ents.getJSONObject(it.next());
                JSONObject claims = e.optJSONObject("claims");
                if (claims == null) continue;
                JSONArray p856 = claims.optJSONArray("P856");
                if (p856 == null || p856.length() == 0) continue;
                String url = null;
                try { url = p856.getJSONObject(0).getJSONObject("mainsnak").getJSONObject("datavalue").getString("value"); } catch (Exception ignored) { }
                if (url == null || !url.startsWith("http")) continue;
                String host = host(url);
                String label = "";
                try { label = e.getJSONObject("labels").getJSONObject("en").getString("value").toLowerCase(Locale.ROOT); } catch (Exception ignored) { }
                int sc = 1;
                String hostFlat = host.replaceAll("[^a-z0-9]", "");
                if (!name.isEmpty() && (hostFlat.contains(name) || label.replaceAll("[^a-z0-9]", "").contains(name))) sc += 3;
                if (!tl.isEmpty() && (host.endsWith("." + tl) || host.contains("." + tl + "."))) sc += 3;
                if (!countryEn.isEmpty() && label.contains(countryEn)) sc += 2;
                if (sc > bestScore) { bestScore = sc; best = url; }
            }
        } catch (Exception ignored) { }
        return best;
    }

    // ------------------------------------------------------------------ صفحات الموقع
    private static final Pattern TAGS = Pattern.compile("(?is)<(script|style|noscript)[^>]*>.*?</\\1>");
    private static final Pattern BR = Pattern.compile("(?i)<\\s*(br|/p|/li|/tr|/h[1-6]|/div|/td|li|tr|p)\\b[^>]*>");
    private static final Pattern TAG = Pattern.compile("<[^>]+>");
    private static final Pattern HREF = Pattern.compile("(?is)<a\\b[^>]*href\\s*=\\s*[\"']([^\"'#]+)[\"'][^>]*>(.*?)</a>");

    /** نص الصفحة سطر سطر (بلا وسوم ولا سكربت). */
    static String text(String html) {
        if (html == null) return "";
        String t = TAGS.matcher(html).replaceAll(" ");
        t = BR.matcher(t).replaceAll("\n");
        t = TAG.matcher(t).replaceAll(" ");
        t = t.replace("&nbsp;", " ").replace("&amp;", "&").replace("&#42;", "*").replace("&#35;", "#")
                .replace("&ast;", "*").replace("&num;", "#").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"");
        t = Parser.digits(t);
        return t.replaceAll("[ \\t\\u00A0]+", " ").replaceAll(" *\\n[ \\n]*", "\n").trim();
    }

    /** كود عادي *121*1# ، ولا بخانة للرقم السري (*858*الرقم السري# ، *858*PIN#). */
    private static final Pattern CODE = Pattern.compile(
            "(?<![\\w*#])([*#]{1,2}\\d{1,4}(?:\\*(?:\\d{1,20}|[A-Za-z\\u0600-\\u06ff][A-Za-z\\u0600-\\u06ff ]{0,24}))*#)(?![\\w*#])");
    /** مقلوب (مواقع تكتبه من اليمين): #121* ، #6*1*121*. */
    private static final Pattern REV = Pattern.compile("(?<![\\w*#])(#(?:\\d{1,20}\\*)*\\d{1,4}\\*)(?![\\w*#])");

    /** «#6*1*121*» → «*121*1*6#». يرجع الكود كما هو لو مش مقلوب، ولا null لو مش كود. */
    static String normalize(String raw) {
        if (raw == null) return null;
        String c = Parser.digits(raw).replace(" ", "").trim();
        // خانة الرقم السري بأي كلام (رقم الكرت، PIN، code) تصير PIN
        c = c.replaceAll("\\*[A-Za-z\\u0600-\\u06ff]+(?=[*#])", "*PIN");
        if (c.matches("#(\\d+\\*)+")) {
            String[] parts = c.substring(1, c.length() - 1).split("\\*");
            StringBuilder b = new StringBuilder("*");
            for (int i = parts.length - 1; i >= 0; i--) { b.append(parts[i]); if (i > 0) b.append('*'); }
            return b.append('#').toString();
        }
        if (c.matches("\\*{1,2}\\d{1,4}(\\*[^*#]+)*#") || c.matches("#\\d{1,4}#")) return c;
        return null;
    }

    /** الكود بخانة الرقم السري → V (زي أكواد ليبيانا والمدار): *858*PIN# → *858*V#. */
    static String pinToV(String code) {
        if (code == null) return null;
        return code.replaceAll("\\*[A-Za-z\\u0600-\\u06ff][A-Za-z\\u0600-\\u06ff ]*(?=[*#])", "*V");
    }

    static boolean hasPinSlot(String code) {
        return code != null && pinToV(code).contains("V");
    }

    /** يلقط كل الأكواد من نص صفحة، وكل كود بالكلام اللي في سطره (ولا السطر اللي قبله). */
    static List<Found> extract(String pageText, String source) {
        Map<String, Found> out = new LinkedHashMap<>();
        if (pageText == null) return new ArrayList<>();
        String[] lines = pageText.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String ln = lines[i];
            List<String[]> hits = new ArrayList<>();
            Matcher m = CODE.matcher(ln);
            while (m.find()) hits.add(new String[]{m.group(1), String.valueOf(m.start()), String.valueOf(m.end())});
            Matcher r = REV.matcher(ln);
            while (r.find()) hits.add(new String[]{r.group(1), String.valueOf(r.start()), String.valueOf(r.end())});
            for (String[] h : hits) {
                String code = normalize(h[0]);
                if (code == null || code.length() < 4) continue;
                String label = (ln.substring(0, Integer.parseInt(h[1])) + " " + ln.substring(Integer.parseInt(h[2]))).trim();
                label = label.replaceAll("[*#]+\\d*[*#\\d]*", " ").replaceAll("\\s+", " ").trim();
                if (label.length() < 3 && i > 0) label = lines[i - 1].trim();
                if (label.length() > 60) label = label.substring(0, 60).trim() + "…";
                Found f = out.get(code);
                if (f == null) {
                    f = new Found();
                    f.code = code; f.label = label; f.source = source;
                    out.put(code, f);
                } else if (f.label.length() < 3 && label.length() >= 3) f.label = label;
            }
        }
        List<Found> list = new ArrayList<>(out.values());
        for (Found f : list) {
            f.kind = hasPinSlot(f.code) ? MONEY : classify(f.label);
            f.picked = INQ.equals(f.kind);
        }
        return list;
    }

    private static final String[] MONEY_W = {
            "شحن", "تعبئة", "تعبيه", "عبي", "اشتراك", "اشترك", "تفعيل", "فعّل", "تحويل", "حول", "سلف", "شراء", "اشتري",
            "تمديد", "تجديد", "إلغاء", "الغاء", "دفع", "سداد", "هدية", "اهدي", "باقة جديدة",
            "recharge", "rechar", "top up", "top-up", "topup", "subscribe", "subscription", "activate", "activation",
            "transfer", "loan", "borrow", "buy", "purchase", "renew", "cancel", "pay",
            "abonn", "activer", "transf", "avance", "achat", "acheter", "souscri", "renouvel", "désactiv", "desactiv", "payer"};
    private static final String[] INQ_W = {
            "رصيد", "استعلام", "الاستعلام", "متبقي", "المتبقي", "الباقي", "حصة", "الحصة", "معرفة", "اعرف", "تفاصيل",
            "balance", "check", "remaining", "inquiry", "enquiry", "consult", "know your", "usage",
            "solde", "consulter", "consultation", "restant", "connaître", "connaitre", "vérifier", "verifier"};

    /** استعلام ولا فيه فلوس ولا مش واضح. كلمات الفلوس تغلب. */
    static String classify(String label) {
        String s = label == null ? "" : label.toLowerCase(Locale.ROOT);
        for (String w : MONEY_W) if (s.contains(w)) return MONEY;
        for (String w : INQ_W) if (s.contains(w)) return INQ;
        return UNKNOWN;
    }

    /** أي زر في «رصيد» يناسب الكود: الرصيد، الإنترنت، الدقايق، التعبئة. -1 لو ما يناسبش. */
    static int buttonKind(Found f) {
        String s = f.label.toLowerCase(Locale.ROOT);
        if (MONEY.equals(f.kind)) {
            boolean rech = hasPinSlot(f.code) || s.contains("شحن") || s.contains("تعبئة") || s.contains("recharge") || s.contains("rechar") || s.contains("carte") || s.contains("card") || s.contains("كرت") || s.contains("كارت");
            return rech && hasPinSlot(f.code) ? Codes.RECH : -1;
        }
        if (!INQ.equals(f.kind)) return -1;
        if (s.contains("انترنت") || s.contains("إنترنت") || s.contains("نت ") || s.endsWith("نت") || s.contains("internet") || s.contains("data")
                || s.contains("حصة") || s.contains("الحصة") || s.contains("forfait") || s.contains("go ") || s.contains(" mb") || s.contains(" gb") || s.contains("ميقا") || s.contains("قيقا")) return Codes.DATA;
        if (s.contains("دقائق") || s.contains("دقايق") || s.contains("دقيقة") || s.contains("minutes") || s.contains("appels") || s.contains("مكالمات") || s.contains("sms") || s.contains("رسائل")) return Codes.MIN;
        if (s.contains("رصيد") || s.contains("balance") || s.contains("solde") || s.contains("credit") || s.contains("crédit")) return Codes.BAL;
        return -1;
    }

    // ------------------------------------------------------------------ الروابط
    private static final String[] LINK_W = {"ussd", "code", "codes", "service", "services", "balance", "solde", "recharge", "help", "faq",
            "aide", "assistance", "support", "self", "prepaid", "prépayé", "prepaye", "mobile", "offre", "offers",
            "رصيد", "أكواد", "اكواد", "الأكواد", "خدمات", "الخدمات", "مساعدة", "شحن", "باقات", "الدعم"};

    /** روابط داخل نفس الموقع وفيها كلمة تخص الأكواد ولا الرصيد، الأهم أول. */
    static List<String> links(String html, String pageUrl, int max) {
        List<String> out = new ArrayList<>();
        if (html == null) return out;
        String h0 = host(pageUrl);
        Matcher m = HREF.matcher(html);
        List<String[]> scored = new ArrayList<>();
        while (m.find()) {
            String href = m.group(1).trim(), txt = TAG.matcher(m.group(2)).replaceAll(" ").toLowerCase(Locale.ROOT);
            String abs = absolute(pageUrl, href);
            if (abs == null || !sameSite(h0, host(abs))) continue;
            String l = (abs + " " + txt).toLowerCase(Locale.ROOT);
            int sc = 0;
            for (String w : LINK_W) if (l.contains(w)) sc++;
            String al = abs.toLowerCase(Locale.ROOT);
            if (sc == 0 || al.endsWith(".pdf") || al.endsWith(".jpg") || al.endsWith(".png") || al.endsWith(".zip")) continue;
            scored.add(new String[]{abs, String.valueOf(sc)});
        }
        scored.sort((a, b) -> Integer.parseInt(b[1]) - Integer.parseInt(a[1]));
        for (String[] s : scored) {
            if (!out.contains(s[0])) out.add(s[0]);
            if (out.size() >= max) break;
        }
        return out;
    }

    static String host(String url) {
        try { return new java.net.URL(url).getHost().toLowerCase(Locale.ROOT); } catch (Exception e) { return ""; }
    }

    static boolean sameSite(String a, String b) {
        if (a.isEmpty() || b.isEmpty()) return false;
        String ra = a.replaceFirst("^www\\.", ""), rb = b.replaceFirst("^www\\.", "");
        return ra.equals(rb) || rb.endsWith("." + ra) || ra.endsWith("." + rb);
    }

    static String absolute(String base, String href) {
        try {
            if (href.startsWith("javascript:") || href.startsWith("mailto:") || href.startsWith("tel:")) return null;
            java.net.URL u = new java.net.URL(new java.net.URL(base), href);
            if (!"http".equals(u.getProtocol()) && !"https".equals(u.getProtocol())) return null;
            String s = u.toString();
            int q = s.indexOf('#');
            return q > 0 ? s.substring(0, q) : s;
        } catch (Exception e) { return null; }
    }

    private static String emptyToNull(String s) { return s == null || s.isEmpty() ? null : s; }
}
