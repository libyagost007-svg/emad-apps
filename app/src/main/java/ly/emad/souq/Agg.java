package ly.emad.souq;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** الحسابات: الوسط بين المصادر، المصدر الشاذ، التنبيهات، ودرجة الثقة في مصدر جديد. */
final class Agg {
    private Agg() { }

    static final long HOUR = 3600_000L, DAY = 24 * HOUR;
    /** السعر الموازي يعتبر قديم بعد 36 ساعة، والرسمي بعد 10 أيام. */
    static final long FRESH_PARALLEL = 36 * HOUR, FRESH_OFFICIAL = 10 * DAY;

    /** قراية وحدة من مصدر: وقتها وأسعارها. */
    static final class Reading {
        final String source; final long time; final Map<String, Double> values;
        Reading(String source, long time, Map<String, Double> values) { this.source = source; this.time = time; this.values = values; }
    }

    static Double median(List<Double> v) {
        if (v == null || v.isEmpty()) return null;
        List<Double> s = new ArrayList<>(v);
        Collections.sort(s);
        int n = s.size();
        return n % 2 == 1 ? s.get(n / 2) : (s.get(n / 2 - 1) + s.get(n / 2)) / 2.0;
    }

    static double round(double v, int digits) {
        double p = Math.pow(10, digits);
        return Math.round(v * p) / p;
    }

    /** الفرق المسموح قبل ما نعلّم مصدر إنه بعيد عن الباقي: 0.15 للدولار، ونفس النسبة لغيره. */
    static double tolerance(String key, double ref) {
        return Math.max(0.0001, 0.15 * ref / 11.5);
    }

    /** الوسط لكل مفتاح من القرايات الطازة. */
    static Map<String, Double> combine(List<Reading> rs, long now, long fresh) {
        Map<String, List<Double>> by = new LinkedHashMap<>();
        for (Reading r : rs) {
            if (now - r.time > fresh) continue;
            for (Map.Entry<String, Double> e : r.values.entrySet())
                by.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(e.getValue());
        }
        Map<String, Double> out = new LinkedHashMap<>();
        for (Map.Entry<String, List<Double>> e : by.entrySet()) out.put(e.getKey(), median(e.getValue()));
        // لو ما فيش سعر صك عام، ناخذ وسط المصارف
        if (!out.containsKey(Parser.CHQ)) {
            List<Double> banks = new ArrayList<>();
            for (String b : Parser.BANKS) if (out.containsKey(b)) banks.add(out.get(b));
            if (!banks.isEmpty()) out.put(Parser.CHQ, median(banks));
        }
        return out;
    }

    /** المصادر اللي سعرها بعيد عن الوسط أكثر من الحد. */
    static List<String> outliers(List<Reading> rs, Map<String, Double> mid, String key, long now, long fresh) {
        List<String> out = new ArrayList<>();
        Double m = mid.get(key);
        if (m == null) return out;
        int count = 0;
        for (Reading r : rs) if (now - r.time <= fresh && r.values.containsKey(key)) count++;
        if (count < 3) return out;
        for (Reading r : rs) {
            if (now - r.time > fresh) continue;
            Double v = r.values.get(key);
            if (v != null && Math.abs(v - m) > tolerance(key, m)) out.add(r.source);
        }
        return out;
    }

    /** الفرق بين الموازي والرسمي كنسبة مئوية. */
    static Double gapPercent(Double parallel, Double official) {
        if (parallel == null || official == null || official <= 0) return null;
        return (parallel / official - 1) * 100.0;
    }

    // ───────── التنبيهات ─────────

    static final class Rule {
        final String id, key; final boolean above; double threshold; boolean enabled; boolean armed = true;
        Rule(String id, String key, boolean above, double threshold, boolean enabled) {
            this.id = id; this.key = key; this.above = above; this.threshold = threshold; this.enabled = enabled;
        }
        boolean satisfied(double v) { return above ? v >= threshold : v <= threshold; }
    }

    /**
     * يرجع true لو لازم ينبه الآن. ينبه مرة وحدة لما الشرط يتحقق، وما يرجعش ينبه
     * إلا لما السعر يرجع للجهة الثانية من الحد (مع هامش صغير عشان التذبذب).
     */
    static boolean check(Rule r, Double v) {
        if (v == null || !r.enabled) return false;
        if (r.satisfied(v)) {
            if (r.armed) { r.armed = false; return true; }
            return false;
        }
        double margin = Math.abs(r.threshold) * 0.003;
        boolean clear = r.above ? v < r.threshold - margin : v > r.threshold + margin;
        if (clear) r.armed = true;
        return false;
    }

    // ───────── درجة الثقة في مصدر جديد ─────────

    static final class Score {
        int total, libya, close, regular, extra; boolean rejected; String reason = "";
        int postsWithRate; double perDay; Double usd; boolean cheque, benghazi;
    }

    /**
     * يحكم على قناة من آخر منشوراتها: هل ليبية؟ هل سعرها قريب من باقي المصادر؟
     * هل تنشر بانتظام؟ وهل تذكر بنغازي والصك؟
     */
    static Score score(List<Html.Post> posts, Double consensusUsd, long now) {
        Score s = new Score();
        if (posts == null || posts.isEmpty()) { s.rejected = true; s.reason = "ما فيهاش منشورات تنقرا"; return s; }
        int libya = 0, foreign = 0;
        List<Double> usd = new ArrayList<>();
        long first = Long.MAX_VALUE, last = 0;
        for (Html.Post p : posts) {
            int li = Parser.libyaHits(p.text), fo = Parser.foreignHits(p.text);
            libya += li; foreign += fo;
            Map<String, Double> v = Parser.parse(p.text);
            if (!v.isEmpty() && fo == 0) {
                s.postsWithRate++;
                if (v.containsKey(Parser.USD)) usd.add(v.get(Parser.USD));
                if (p.time > 0) { first = Math.min(first, p.time); last = Math.max(last, p.time); }
            }
            if (Parser.mentions(p.text, "صك") || Parser.mentions(p.text, "صكوك")) s.cheque = true;
            if (Parser.mentions(p.text, "بنغازي")) s.benghazi = true;
        }
        if (foreign > libya) { s.rejected = true; s.reason = "أسعارها لبلاد ثانية مش ليبيا"; return s; }
        if (usd.isEmpty()) { s.rejected = true; s.reason = "ما لقيناش فيها سعر دولار"; return s; }
        s.usd = median(usd);
        s.libya = Math.min(35, libya * 6);
        if (consensusUsd != null) {
            double d = Math.abs(s.usd - consensusUsd);
            s.close = d <= 0.06 ? 35 : d <= 0.15 ? 26 : d <= 0.35 ? 12 : 0;
            if (d > 1.2) { s.rejected = true; s.reason = "سعرها بعيد واجد عن باقي المصادر"; }
        } else {
            s.close = s.usd >= 7 && s.usd <= 20 ? 20 : 0;
        }
        double spanDays = last > first ? Math.max(1.0, (last - first) / (double) DAY) : 1.0;
        s.perDay = s.postsWithRate / spanDays;
        s.regular = s.perDay >= 3 ? 20 : s.perDay >= 1 ? 15 : s.perDay >= 0.5 ? 10 : 4;
        if (last > 0 && now - last > 3 * DAY) s.regular = Math.max(0, s.regular - 15);
        s.extra = (s.cheque ? 5 : 0) + (s.benghazi ? 5 : 0);
        s.total = Math.min(100, s.libya + s.close + s.regular + s.extra);
        if (!s.rejected && s.total < 40) { s.rejected = true; s.reason = "درجتها قليلة"; }
        return s;
    }

    /** وصف قصير للمصدر المقترح. */
    static String describe(Score s) {
        if (s.rejected) return "مرفوضة: " + s.reason;
        String freq;
        if (s.perDay >= 1.5) freq = "ينشر " + Math.round(s.perDay) + " مرات في اليوم";
        else if (s.perDay >= 0.9) freq = "ينشر مرة في اليوم";
        else if (s.perDay >= 0.45) freq = "ينشر مرة كل يومين";
        else freq = "ينشر قليل";
        return freq + " · " + (s.cheque ? "كاش وصك" : "كاش بس");
    }
}
