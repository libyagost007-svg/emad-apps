package ly.emad.souq;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** كل بيانات التطبيق محفوظة على الجوال بس: المصادر، القرايات، التاريخ، والتنبيهات. */
final class Store {
    private Store() { }

    static final String T_WEB = "web", T_OFFICIAL = "official", T_TG = "tg", T_GROUP = "group", T_MANUAL = "manual";

    /** مصدر سعر. id: ean, wasat, cbl, tg:<handle>, grp:<pkg>|<title>, manual */
    static final class Source {
        String id, type, name, desc; boolean on;
        /** bgz أو tip أو "" (ليبيا عامة). cityUser=true لو عماد اختارها بيده. */
        String city = ""; boolean cityUser;
        Source(String id, String type, String name, String desc, boolean on) { this.id = id; this.type = type; this.name = name; this.desc = desc; this.on = on; }
        Source(String id, String type, String name, String desc, boolean on, String city) { this(id, type, name, desc, on); this.city = city == null ? "" : city; }
    }

    static final class Seen {
        String pkg, title; long time; String preview;
        String id() { return "grp:" + pkg + "|" + title; }
    }

    static final class Candidate {
        String handle, platform, title, desc; int score; boolean rejected; long found;
        String id() { return ("fb".equals(platform) ? "fb:" : "tg:") + handle; }
    }

    private static SharedPreferences p(Context c) { return c.getSharedPreferences("souq", Context.MODE_PRIVATE); }

    static synchronized JSONObject obj(Context c, String k) {
        try { return new JSONObject(p(c).getString(k, "{}")); } catch (JSONException e) { return new JSONObject(); }
    }

    static synchronized JSONArray arr(Context c, String k) {
        try { return new JSONArray(p(c).getString(k, "[]")); } catch (JSONException e) { return new JSONArray(); }
    }

    static synchronized void put(Context c, String k, Object json) { p(c).edit().putString(k, json.toString()).commit(); }

    static long getLong(Context c, String k, long d) { return p(c).getLong(k, d); }
    static void putLong(Context c, String k, long v) { p(c).edit().putLong(k, v).commit(); }
    static boolean getBool(Context c, String k, boolean d) { return p(c).getBoolean(k, d); }
    static void putBool(Context c, String k, boolean v) { p(c).edit().putBoolean(k, v).commit(); }

    static synchronized void reset(Context c) { p(c).edit().clear().commit(); }

    // ───────── المصادر ─────────

    static synchronized List<Source> sources(Context c) {
        JSONArray a = arr(c, "sources");
        List<Source> out = new ArrayList<>();
        if (a.length() == 0) {
            out.add(lydollar());
            out.add(new Source("ean", T_WEB, "عين ليبيا", "موقع عام · مطفي، مصادرك هي الأساس", false));
            out.add(new Source("wasat", T_WEB, "بوابة الوسط", "موقع عام · مطفي، مصادرك هي الأساس", false));
            out.add(new Source("cbl", T_OFFICIAL, "مصرف ليبيا المركزي", "السعر الرسمي", true));
            out.add(new Source("manual", T_MANUAL, "سعر من السوق", "تدخله انت لما تسمع سعر", true));
            saveSources(c, out);
            putBool(c, "v12_sources", true);
            return out;
        }
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            Source s = new Source(o.optString("id"), o.optString("type"), o.optString("name"), o.optString("desc"), o.optBoolean("on", true), o.optString("city", ""));
            s.cityUser = o.optBoolean("cu", false);
            out.add(s);
        }
        if (!getBool(c, "v12_sources", false)) {
            // 1.2: مصادر عماد هي الأساس. قناة المشير تولي مصدر طرابلس، والمواقع العامة تنطفي
            boolean has = false;
            for (Source s : out) {
                if (s.id.equals("tg:lydollar")) { has = true; s.on = true; s.city = Parser.TIP; s.cityUser = true; }
                if (s.id.equals("ean") || s.id.equals("wasat")) { s.on = false; s.desc = "موقع عام · مطفي، مصادرك هي الأساس"; }
            }
            if (!has) out.add(0, lydollar());
            saveSources(c, out);
            putBool(c, "v12_sources", true);
        }
        return out;
    }

    static Source lydollar() {
        Source s = new Source("tg:lydollar", T_TG, "أسعار الدولار · سوق المشير", "قناة تيليجرام @lydollar", true, Parser.TIP);
        s.cityUser = true;
        return s;
    }

    static synchronized void saveSources(Context c, List<Source> l) {
        JSONArray a = new JSONArray();
        try {
            for (Source s : l) a.put(new JSONObject().put("id", s.id).put("type", s.type).put("name", s.name).put("desc", s.desc).put("on", s.on)
                    .put("city", s.city).put("cu", s.cityUser));
        } catch (JSONException ignored) { }
        put(c, "sources", a);
    }

    static synchronized Source source(Context c, String id) {
        for (Source s : sources(c)) if (s.id.equals(id)) return s;
        return null;
    }

    static synchronized void addSource(Context c, Source s) {
        List<Source> l = sources(c);
        for (Source x : l) if (x.id.equals(s.id)) { x.on = true; saveSources(c, l); return; }
        int at = l.size();
        for (int i = 0; i < l.size(); i++) if (T_MANUAL.equals(l.get(i).type)) { at = i; break; }
        l.add(at, s);
        saveSources(c, l);
    }

    static synchronized void setOn(Context c, String id, boolean on) {
        List<Source> l = sources(c);
        for (Source s : l) if (s.id.equals(id)) s.on = on;
        saveSources(c, l);
    }

    static synchronized void setCity(Context c, String id, String city, boolean byUser) {
        List<Source> l = sources(c);
        for (Source s : l) if (s.id.equals(id) && (byUser || !s.cityUser)) { s.city = city == null ? "" : city; if (byUser) s.cityUser = true; }
        saveSources(c, l);
    }

    static synchronized void removeSource(Context c, String id) {
        List<Source> l = sources(c);
        l.removeIf(s -> s.id.equals(id));
        saveSources(c, l);
        JSONObject r = obj(c, "readings");
        r.remove(id);
        put(c, "readings", r);
    }

    // ───────── القرايات ─────────

    static synchronized void saveReading(Context c, Agg.Reading r, boolean merge) {
        JSONObject all = obj(c, "readings");
        try {
            JSONObject v = new JSONObject();
            if (merge) {
                JSONObject old = all.optJSONObject(r.source);
                if (old != null && r.time - old.optLong("t") < 12 * Agg.HOUR && old.optJSONObject("v") != null) v = old.getJSONObject("v");
            }
            for (Map.Entry<String, Double> e : r.values.entrySet()) v.put(e.getKey(), e.getValue());
            all.put(r.source, new JSONObject().put("t", r.time).put("v", v));
        } catch (JSONException ignored) { }
        put(c, "readings", all);
    }

    static synchronized void saveStatus(Context c, String id, String status) {
        JSONObject s = obj(c, "status");
        try { s.put(id, status); } catch (JSONException ignored) { }
        put(c, "status", s);
    }

    static String status(Context c, String id) { return obj(c, "status").optString(id, ""); }

    static synchronized List<Agg.Reading> readings(Context c) {
        JSONObject all = obj(c, "readings");
        List<Agg.Reading> out = new ArrayList<>();
        Iterator<String> it = all.keys();
        while (it.hasNext()) {
            String id = it.next();
            JSONObject o = all.optJSONObject(id);
            if (o == null) continue;
            JSONObject v = o.optJSONObject("v");
            Map<String, Double> m = new LinkedHashMap<>();
            if (v != null) {
                Iterator<String> ks = v.keys();
                while (ks.hasNext()) { String k = ks.next(); m.put(k, v.optDouble(k)); }
            }
            out.add(new Agg.Reading(id, o.optLong("t"), m));
        }
        return out;
    }

    static Agg.Reading reading(Context c, String id) {
        for (Agg.Reading r : readings(c)) if (r.source.equals(id)) return r;
        return null;
    }

    // ───────── آخر نتيجة محسوبة ─────────

    static synchronized void saveNow(Context c, Map<String, Double> parallel, Map<String, Double> official, int count, long time) {
        saveNow(c, parallel, new LinkedHashMap<>(), official, new java.util.HashSet<>(), new java.util.HashSet<>(), count, time);
    }

    /** بنغازي (p) والمشير (pt) والرسمي (o)، والمفاتيح اللي جات من مصادر عامة مش خاصة بالمدينة. */
    static synchronized void saveNow(Context c, Map<String, Double> bgz, Map<String, Double> tip, Map<String, Double> official,
                                     java.util.Set<String> bgzGeneral, java.util.Set<String> tipGeneral, int count, long time) {
        try {
            JSONObject o = new JSONObject();
            JSONObject a = new JSONObject(), t = new JSONObject(), b = new JSONObject();
            for (Map.Entry<String, Double> e : bgz.entrySet()) a.put(e.getKey(), e.getValue());
            for (Map.Entry<String, Double> e : tip.entrySet()) t.put(e.getKey(), e.getValue());
            for (Map.Entry<String, Double> e : official.entrySet()) b.put(e.getKey(), e.getValue());
            o.put("p", a).put("pt", t).put("o", b).put("n", count).put("t", time)
                    .put("gb", new JSONArray(bgzGeneral)).put("gt", new JSONArray(tipGeneral));
            put(c, "now", o);
        } catch (JSONException ignored) { }
    }

    /** وقت ومصدر سعر الدولار لكل مدينة، وهل هو سعر قديم (آخر سعر معروف). */
    static synchronized void saveCityInfo(Context c, String city, long time, String source, boolean old) {
        try {
            JSONObject o = obj(c, "now");
            o.put("i_" + city, new JSONObject().put("t", time).put("s", source).put("old", old));
            put(c, "now", o);
        } catch (JSONException ignored) { }
    }

    static long cityTime(Context c, String city) { JSONObject i = obj(c, "now").optJSONObject("i_" + city); return i == null ? 0 : i.optLong("t"); }
    static String citySource(Context c, String city) { JSONObject i = obj(c, "now").optJSONObject("i_" + city); return i == null ? "" : i.optString("s"); }
    static boolean cityOld(Context c, String city) { JSONObject i = obj(c, "now").optJSONObject("i_" + city); return i != null && i.optBoolean("old"); }

    static Map<String, Double> nowParallel(Context c) { return map(obj(c, "now").optJSONObject("p")); }
    static Map<String, Double> nowOfficial(Context c) { return map(obj(c, "now").optJSONObject("o")); }
    static Map<String, Double> nowTripoli(Context c) { return map(obj(c, "now").optJSONObject("pt")); }
    static Map<String, Double> nowCity(Context c, String city) { return Parser.TIP.equals(city) ? nowTripoli(c) : nowParallel(c); }

    /** هل سعر المدينة لهالمفتاح جاي من مصدر عام (ليبيا كلها) مش من مصدر خاص بيها؟ */
    static boolean fromGeneral(Context c, String city, String key) {
        JSONArray a = obj(c, "now").optJSONArray(Parser.TIP.equals(city) ? "gt" : "gb");
        if (a == null) return false;
        for (int i = 0; i < a.length(); i++) if (key.equals(a.optString(i))) return true;
        return false;
    }
    static int nowCount(Context c) { return obj(c, "now").optInt("n"); }
    static long nowTime(Context c) { return obj(c, "now").optLong("t"); }

    static Map<String, Double> map(JSONObject o) {
        Map<String, Double> m = new LinkedHashMap<>();
        if (o == null) return m;
        Iterator<String> ks = o.keys();
        while (ks.hasNext()) { String k = ks.next(); m.put(k, o.optDouble(k)); }
        return m;
    }

    // ───────── التاريخ اليومي ─────────

    static String day(long t) { return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(t)); }

    static synchronized void saveDay(Context c, long t, Map<String, Double> values) {
        JSONObject h = obj(c, "hist");
        try {
            JSONObject d = h.optJSONObject(day(t));
            if (d == null) d = new JSONObject();
            for (Map.Entry<String, Double> e : values.entrySet()) d.put(e.getKey(), e.getValue());
            h.put(day(t), d);
            // نخلي آخر 400 يوم
            TreeMap<String, Boolean> keys = new TreeMap<>();
            Iterator<String> it = h.keys();
            while (it.hasNext()) keys.put(it.next(), true);
            while (keys.size() > 400) { String k = keys.firstKey(); keys.remove(k); h.remove(k); }
        } catch (JSONException ignored) { }
        put(c, "hist", h);
    }

    /** التاريخ مرتب من الأقدم للأحدث: يوم → أسعار. */
    static synchronized TreeMap<String, Map<String, Double>> history(Context c) {
        JSONObject h = obj(c, "hist");
        TreeMap<String, Map<String, Double>> out = new TreeMap<>();
        Iterator<String> it = h.keys();
        while (it.hasNext()) { String k = it.next(); out.put(k, map(h.optJSONObject(k))); }
        return out;
    }

    // ───────── التنبيهات ─────────

    static synchronized List<Agg.Rule> rules(Context c) {
        JSONArray a = arr(c, "rules");
        List<Agg.Rule> out = new ArrayList<>();
        if (a.length() == 0) {
            out.add(new Agg.Rule("cash_up", Parser.USD, true, 12.00, true));
            out.add(new Agg.Rule("cash_down", Parser.USD, false, 11.00, true));
            out.add(new Agg.Rule("gap_up", "gap", true, 80, true));
            out.add(new Agg.Rule("chq_up", Parser.CHQ, true, 12.20, false));
            saveRules(c, out);
            return out;
        }
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            Agg.Rule r = new Agg.Rule(o.optString("id"), o.optString("key"), o.optBoolean("above"), o.optDouble("thr"), o.optBoolean("on"));
            r.armed = o.optBoolean("armed", true);
            out.add(r);
        }
        return out;
    }

    static synchronized void saveRules(Context c, List<Agg.Rule> l) {
        JSONArray a = new JSONArray();
        try {
            for (Agg.Rule r : l) a.put(new JSONObject().put("id", r.id).put("key", r.key).put("above", r.above)
                    .put("thr", r.threshold).put("on", r.enabled).put("armed", r.armed));
        } catch (JSONException ignored) { }
        put(c, "rules", a);
    }

    // ───────── القروبات اللي شافها في الإشعارات ─────────

    static synchronized List<Seen> seen(Context c) {
        JSONArray a = arr(c, "seen");
        List<Seen> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            Seen s = new Seen();
            s.pkg = o.optString("pkg"); s.title = o.optString("title"); s.time = o.optLong("t"); s.preview = o.optString("pv");
            out.add(s);
        }
        return out;
    }

    static synchronized void addSeen(Context c, String pkg, String title, long time, String preview) {
        List<Seen> l = seen(c);
        l.removeIf(s -> s.pkg.equals(pkg) && s.title.equals(title));
        Seen s = new Seen();
        s.pkg = pkg; s.title = title; s.time = time; s.preview = preview;
        l.add(0, s);
        while (l.size() > 30) l.remove(l.size() - 1);
        JSONArray a = new JSONArray();
        try {
            for (Seen x : l) a.put(new JSONObject().put("pkg", x.pkg).put("title", x.title).put("t", x.time).put("pv", x.preview));
        } catch (JSONException ignored) { }
        put(c, "seen", a);
    }

    // ───────── المصادر المقترحة ─────────

    static synchronized List<Candidate> candidates(Context c) {
        JSONArray a = arr(c, "cands");
        List<Candidate> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            Candidate k = new Candidate();
            k.handle = o.optString("h"); k.platform = o.optString("p"); k.title = o.optString("ti"); k.desc = o.optString("d");
            k.score = o.optInt("s"); k.rejected = o.optBoolean("r"); k.found = o.optLong("f");
            out.add(k);
        }
        return out;
    }

    static synchronized void saveCandidates(Context c, List<Candidate> l) {
        JSONArray a = new JSONArray();
        try {
            for (Candidate k : l) a.put(new JSONObject().put("h", k.handle).put("p", k.platform).put("ti", k.title).put("d", k.desc)
                    .put("s", k.score).put("r", k.rejected).put("f", k.found));
        } catch (JSONException ignored) { }
        put(c, "cands", a);
    }

    static int interval(Context c) { return p(c).getInt("interval", 30); }
    static void setInterval(Context c, int m) { p(c).edit().putInt("interval", m).commit(); }
}
