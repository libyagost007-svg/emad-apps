package ly.emad.subat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * حساب الاستهلاك بين لقطتين من إحصائيات البطارية (منطق خالص يُختبر على الحاسوب).
 * الإحصائيات تراكمية منذ آخر شحن كامل، فالفرق بين لقطتين = ما استهلكه كل تطبيق في تلك الفترة.
 */
final class Ledger {
    private Ledger() { }

    static double sum(Map<Integer, Double> m) {
        double t = 0;
        if (m != null) for (double v : m.values()) t += v;
        return t;
    }

    /**
     * الفرق لكل uid بين لقطتين. يرجع null إذا صُفّرت الإحصائيات بينهما (شحن كامل)،
     * لأن الفرق حينها لا معنى له وتصبح اللقطة الجديدة بداية جديدة.
     */
    static Map<Integer, Double> delta(Map<Integer, Double> prev, Map<Integer, Double> now) {
        if (prev == null || now == null) return null;
        if (sum(now) + 0.5 < sum(prev) * 0.95) return null;
        Map<Integer, Double> d = new HashMap<>();
        for (Map.Entry<Integer, Double> e : now.entrySet()) {
            Double p = prev.get(e.getKey());
            double v = e.getValue() - (p == null ? 0 : p);
            if (v > 0.0001) d.put(e.getKey(), v);
        }
        return d;
    }

    static void add(Map<Integer, Double> acc, Map<Integer, Double> d) {
        if (d == null) return;
        for (Map.Entry<Integer, Double> e : d.entrySet()) {
            Double o = acc.get(e.getKey());
            acc.put(e.getKey(), (o == null ? 0 : o) + e.getValue());
        }
    }

    /** أعلى n من حيث القيمة، تنازليًا. */
    static List<Integer> top(Map<Integer, Double> m, int n) {
        List<Map.Entry<Integer, Double>> l = new ArrayList<>(m.entrySet());
        l.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < l.size() && i < n; i++) out.add(l.get(i).getKey());
        return out;
    }

    /** معدّل الاستهلاك بالساعة. */
    static double perHour(double mah, long ms) {
        return ms < 60_000 ? 0 : mah * 3_600_000.0 / ms;
    }

    /** ترميز بسيط للحفظ: uid=قيمة;uid=قيمة */
    static String encode(Map<Integer, Double> m) {
        StringBuilder b = new StringBuilder();
        if (m != null) for (Map.Entry<Integer, Double> e : m.entrySet()) {
            if (b.length() > 0) b.append(';');
            b.append(e.getKey()).append('=').append(e.getValue());
        }
        return b.toString();
    }

    static Map<Integer, Double> decode(String s) {
        Map<Integer, Double> m = new HashMap<>();
        if (s == null || s.isEmpty()) return m;
        for (String p : s.split(";")) {
            int i = p.indexOf('=');
            if (i <= 0) continue;
            try { m.put(Integer.parseInt(p.substring(0, i)), Double.parseDouble(p.substring(i + 1))); }
            catch (NumberFormatException ignored) { }
        }
        return m;
    }
}
