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
                        } else {
                            Store.saveReading(app, Sources.telegram(id.substring(3), now), false);
                            String city = Parser.cityOf(String.valueOf(Sources.lastTitle.get()));
                            if (city != null) Store.setCity(app, id, city, false);
                        }
                        Store.saveStatus(app, id, "");
                        synchronized (ok) { ok[0]++; }
                    } catch (Exception e) {
                        Log.w(TAG, "source " + id + " failed: " + e);
                        Store.saveStatus(app, id, "ما قدرناش نقروه آخر مرة");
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

    /** يحسب الأسعار المعروضة من القرايات المحفوظة، بدون إنترنت: لكل مدينة لحالها، والمصادر العامة تكمّل الناقص. */
    static void recompute(Context c) {
        long now = System.currentTimeMillis();
        Map<String, String> city = new java.util.HashMap<>();
        Set<String> on = new HashSet<>();
        for (Store.Source s : Store.sources(c)) if (s.on) { on.add(s.id); city.put(s.id, s.city); }
        if (on.contains("wasat")) { on.add("wasat_o"); city.put("wasat_o", ""); }
        List<Agg.Reading> bz = new ArrayList<>(), tp = new ArrayList<>(), gen = new ArrayList<>(), off = new ArrayList<>();
        for (Agg.Reading r : Store.readings(c)) {
            if (!on.contains(r.source)) continue;
            if (isOfficial(r.source)) { if (now - r.time <= Agg.FRESH_OFFICIAL) off.add(r); continue; }
            String sc = city.get(r.source);
            Map<String, Double> b = new LinkedHashMap<>(), t = new LinkedHashMap<>(), g = new LinkedHashMap<>();
            for (Map.Entry<String, Double> e : r.values.entrySet()) {
                String k = e.getKey();
                if (k.startsWith(Parser.BGZ + ".")) b.put(k.substring(4), e.getValue());
                else if (k.startsWith(Parser.TIP + ".")) t.put(k.substring(4), e.getValue());
                else if (Parser.BGZ.equals(sc)) b.putIfAbsent(k, e.getValue());
                else if (Parser.TIP.equals(sc)) t.putIfAbsent(k, e.getValue());
                else g.put(k, e.getValue());
            }
            if (!b.isEmpty()) bz.add(new Agg.Reading(r.source, r.time, b));
            if (!t.isEmpty()) tp.add(new Agg.Reading(r.source, r.time, t));
            if (!g.isEmpty()) gen.add(new Agg.Reading(r.source, r.time, g));
        }
        Map<String, Double> pb = Agg.combine(bz, now, Agg.FRESH_PARALLEL), pt = Agg.combine(tp, now, Agg.FRESH_PARALLEL), pg = Agg.combine(gen, now, Agg.FRESH_PARALLEL);
        Set<String> gb = new HashSet<>(), gt = new HashSet<>();
        for (Map.Entry<String, Double> e : pg.entrySet()) {
            if (!pb.containsKey(e.getKey())) { pb.put(e.getKey(), e.getValue()); gb.add(e.getKey()); }
            if (!pt.containsKey(e.getKey())) { pt.put(e.getKey(), e.getValue()); gt.add(e.getKey()); }
        }
        // الرسمي: الأحدث أول، ونكمل الناقص من الثاني
        off.sort((a, b) -> Long.compare(b.time, a.time));
        Map<String, Double> o = new LinkedHashMap<>();
        for (Agg.Reading r : off) for (Map.Entry<String, Double> e : r.values.entrySet()) if (!o.containsKey(e.getKey())) o.put(e.getKey(), e.getValue());
        int count = 0;
        for (List<Agg.Reading> l : java.util.Arrays.asList(bz, tp, gen))
            for (Agg.Reading r : l) if (now - r.time <= Agg.FRESH_PARALLEL && r.values.containsKey(Parser.USD)) count++;
        // لو ما فيش سعر جديد لمدينة، نعرضوا آخر سعر معروف ونقولوا إنه قديم
        boolean oldB = false, oldT = false;
        Map<String, Double> fb = new LinkedHashMap<>(pb), ft = new LinkedHashMap<>(pt); // الجديد بس، للتاريخ والتنبيهات
        if (!pb.containsKey(Parser.USD)) { Agg.Reading r = newest(bz, gen); if (r != null) { pb.putAll(r.values); oldB = true; } }
        if (!pt.containsKey(Parser.USD)) { Agg.Reading r = newest(tp, gen); if (r != null) { pt.putAll(r.values); oldT = true; } }
        Store.saveNow(c, pb, pt, o, gb, gt, count, now);
        Agg.Reading ib = newest(bz, gen), it = newest(tp, gen);
        if (ib != null) Store.saveCityInfo(c, Parser.BGZ, ib.time, sourceName(c, ib.source), oldB || now - ib.time > STALE);
        if (it != null) Store.saveCityInfo(c, Parser.TIP, it.time, sourceName(c, it.source), oldT || now - it.time > STALE);
        if (!fb.isEmpty() || !ft.isEmpty() || !o.isEmpty()) {
            Map<String, Double> day = new LinkedHashMap<>(fb);
            for (Map.Entry<String, Double> e : ft.entrySet()) if (e.getKey().equals(Parser.USD) || e.getKey().startsWith("chq")) day.put(Parser.TIP + "." + e.getKey(), e.getValue());
            for (Map.Entry<String, Double> e : o.entrySet()) day.put("o_" + e.getKey(), e.getValue());
            Store.saveDay(c, now, day);
        }
        checkAlerts(c, fb, ft, o);
    }

    /** بعد كم ساعة نقولوا على السعر قديم. */
    static final long STALE = 12 * Agg.HOUR;

    /** أحدث قراية فيها سعر دولار للمدينة، ولو ما فيش، من المصادر العامة. */
    static Agg.Reading newest(List<Agg.Reading> city, List<Agg.Reading> general) {
        Agg.Reading best = null;
        for (Agg.Reading r : city) if (r.values.containsKey(Parser.USD) && (best == null || r.time > best.time)) best = r;
        if (best != null) return best;
        for (Agg.Reading r : general) if (r.values.containsKey(Parser.USD) && (best == null || r.time > best.time)) best = r;
        return best;
    }

    static String sourceName(Context c, String id) {
        Store.Source s = Store.source(c, id);
        if (s == null) return id;
        if (s.id.startsWith("tg:")) return "@" + s.id.substring(3);
        return s.name;
    }

    static void checkAlerts(Context c, Map<String, Double> p, Map<String, Double> pt, Map<String, Double> o) {
        List<Agg.Rule> rules = Store.rules(c);
        Double gap = Agg.gapPercent(p.get(Parser.USD), o.get(Parser.USD));
        boolean changed = false;
        for (Agg.Rule r : rules) {
            boolean tip = r.key.startsWith(Parser.TIP + ".");
            String k = tip ? r.key.substring(4) : r.key;
            Map<String, Double> src = tip ? pt : p;
            Double v = "gap".equals(k) ? Agg.gapPercent(src.get(Parser.USD), o.get(Parser.USD)) : src.get(k);
            boolean was = r.armed;
            if (Agg.check(r, v)) Notify.alert(c, r, v, src, tip ? Agg.gapPercent(src.get(Parser.USD), o.get(Parser.USD)) : gap);
            if (was != r.armed) changed = true;
        }
        if (changed) Store.saveRules(c, rules);
    }
}
