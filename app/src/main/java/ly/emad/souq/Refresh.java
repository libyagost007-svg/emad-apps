package ly.emad.souq;

import android.content.Context;
import android.util.Log;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** يجيب الأسعار من كل المصادر الشغالة، يحسب الوسط، يحفظ التاريخ، وينبه لو لازم. */
final class Refresh {
    private Refresh() { }

    static final String TAG = "Souq";
    private static final Object LOCK = new Object();

    /** يقرا كل مصادر الويب الشغالة. يرجع عدد المصادر اللي نجحت. */
    static int fetchAll(Context c) {
        synchronized (LOCK) {
            final Context app = c.getApplicationContext();
            final long now = System.currentTimeMillis();
            List<Store.Source> on = new ArrayList<>();
            for (Store.Source s : Store.sources(app)) if (s.on) on.add(s);
            ExecutorService ex = Executors.newFixedThreadPool(4);
            final int[] ok = {0};
            for (Store.Source s : on) {
                final String id = s.id;
                if (!(id.equals("ean") || id.equals("wasat") || id.equals("cbl") || id.startsWith("tg:"))) continue;
                ex.submit(() -> {
                    try {
                        if (id.equals("ean")) Store.saveReading(app, Sources.ean(now), false);
                        else if (id.equals("cbl")) Store.saveReading(app, Sources.cbl(now), false);
                        else if (id.equals("wasat")) {
                            Agg.Reading[] r = Sources.wasat(now);
                            if (r[0] != null) Store.saveReading(app, r[0], false);
                            if (r[1] != null) Store.saveReading(app, r[1], false);
                        } else Store.saveReading(app, Sources.telegram(id.substring(3), now), false);
                        Store.saveStatus(app, id, "");
                        synchronized (ok) { ok[0]++; }
                    } catch (Exception e) {
                        Log.w(TAG, "source " + id + " failed: " + e);
                        Store.saveStatus(app, id, "ما قدرناش نقروه آخر مرة");
                    }
                });
            }
            // الجنيه الرسمي: نحسبه من السعر العالمي مرة كل 12 ساعة
            Agg.Reading fx = Store.reading(app, "fx");
            if (fx == null || now - fx.time > 12 * Agg.HOUR) {
                ex.submit(() -> {
                    Double r = Sources.usdToEgp();
                    if (r != null) {
                        Map<String, Double> m = new LinkedHashMap<>();
                        m.put("usd_egp", r);
                        Store.saveReading(app, new Agg.Reading("fx", now, m), false);
                    }
                });
            }
            ex.shutdown();
            try { ex.awaitTermination(60, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
            Store.putLong(app, "last_fetch", now);
            recompute(app);
            return ok[0];
        }
    }

    static boolean isOfficial(String id) { return id.equals("cbl") || id.equals("wasat_o"); }

    /** يحسب الأسعار المعروضة من القرايات المحفوظة، بدون إنترنت. */
    static void recompute(Context c) {
        long now = System.currentTimeMillis();
        Set<String> on = new HashSet<>();
        for (Store.Source s : Store.sources(c)) if (s.on) on.add(s.id);
        if (on.contains("wasat")) on.add("wasat_o");
        List<Agg.Reading> par = new ArrayList<>(), off = new ArrayList<>();
        Double usdEgp = null;
        for (Agg.Reading r : Store.readings(c)) {
            if (r.source.equals("fx")) { usdEgp = r.values.get("usd_egp"); continue; }
            if (!on.contains(r.source)) continue;
            if (isOfficial(r.source)) { if (now - r.time <= Agg.FRESH_OFFICIAL) off.add(r); }
            else par.add(r);
        }
        Map<String, Double> p = Agg.combine(par, now, Agg.FRESH_PARALLEL);
        // الرسمي: الأحدث أول، ونكمل الناقص من الثاني
        off.sort((a, b) -> Long.compare(b.time, a.time));
        Map<String, Double> o = new LinkedHashMap<>();
        for (Agg.Reading r : off) for (Map.Entry<String, Double> e : r.values.entrySet()) if (!o.containsKey(e.getKey())) o.put(e.getKey(), e.getValue());
        if (o.containsKey(Parser.USD) && usdEgp != null) o.put(Parser.EGP, o.get(Parser.USD) / usdEgp);
        int count = 0;
        for (Agg.Reading r : par) if (now - r.time <= Agg.FRESH_PARALLEL && r.values.containsKey(Parser.USD)) count++;
        Store.saveNow(c, p, o, count, now);
        if (!p.isEmpty() || !o.isEmpty()) {
            Map<String, Double> day = new LinkedHashMap<>(p);
            for (Map.Entry<String, Double> e : o.entrySet()) day.put("o_" + e.getKey(), e.getValue());
            Store.saveDay(c, now, day);
        }
        checkAlerts(c, p, o);
    }

    static void checkAlerts(Context c, Map<String, Double> p, Map<String, Double> o) {
        List<Agg.Rule> rules = Store.rules(c);
        Double gap = Agg.gapPercent(p.get(Parser.USD), o.get(Parser.USD));
        boolean changed = false;
        for (Agg.Rule r : rules) {
            Double v = "gap".equals(r.key) ? gap : p.get(r.key);
            boolean was = r.armed;
            if (Agg.check(r, v)) Notify.alert(c, r, v, p, gap);
            if (was != r.armed) changed = true;
        }
        if (changed) Store.saveRules(c, rules);
    }
}
