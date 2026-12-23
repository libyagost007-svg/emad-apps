package ly.emad.roam;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** «باقتي»: اللي يتحفظ في الجوال — علامات خط البيانات، حدود كل خط، التنبيهات اللي انطلقت. */
final class BaqaStore {
    private BaqaStore() { }

    static SharedPreferences p(Context c) { return c.getSharedPreferences("baqa", Context.MODE_PRIVATE); }

    static void reset(Context c) { p(c).edit().clear().commit(); }

    // ===== علامات خط البيانات =====

    static synchronized List<BaqaLogic.Mark> marks(Context c) {
        List<BaqaLogic.Mark> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p(c).getString("marks", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONArray m = a.getJSONArray(i);
                out.add(new BaqaLogic.Mark(m.getLong(0), m.getInt(1)));
            }
        } catch (Exception ignored) { }
        return out;
    }

    /** يسجّل إن sub يحمل البيانات من وقت at (ولا شي لو هو نفسه آخر واحد). name: اسم الخط وقتها. */
    static synchronized void mark(Context c, int sub, String name, long at) {
        if (sub < 0) return;
        List<BaqaLogic.Mark> m = BaqaLogic.addMark(marks(c), at, sub, System.currentTimeMillis());
        JSONArray a = new JSONArray();
        for (BaqaLogic.Mark x : m) a.put(new JSONArray().put(x.at).put(x.sub));
        SharedPreferences.Editor e = p(c).edit().putString("marks", a.toString());
        if (name != null && !name.isEmpty()) e.putString("name." + sub, name);
        e.apply();
    }

    /** اسم الخط بآخر اسم عرفناه (لو الخط توا موقوف وما يطلعش في قائمة النظام). */
    static String name(Context c, int sub) { return p(c).getString("name." + sub, "خط " + sub); }

    static void setName(Context c, int sub, String name) {
        if (sub >= 0 && name != null && !name.isEmpty()) p(c).edit().putString("name." + sub, name).apply();
    }

    // ===== الحدود =====

    static BaqaLogic.Limit limit(Context c, int sub) {
        BaqaLogic.Limit l = new BaqaLogic.Limit();
        try {
            JSONObject o = new JSONObject(p(c).getString("lim." + sub, "{}"));
            l.day = o.optLong("d"); l.month = o.optLong("m"); l.roam = o.optLong("r");
            l.pct = o.optInt("p", 80); l.startDay = BaqaLogic.clampDay(o.optInt("s", 1)); l.roamOn = o.optBoolean("ro");
        } catch (Exception ignored) { }
        return l;
    }

    static void setLimit(Context c, int sub, BaqaLogic.Limit l) {
        try {
            JSONObject o = new JSONObject().put("d", l.day).put("m", l.month).put("r", l.roam).put("p", l.pct)
                    .put("s", BaqaLogic.clampDay(l.startDay)).put("ro", l.roamOn);
            p(c).edit().putString("lim." + sub, o.toString()).apply();
        } catch (Exception ignored) { }
    }

    /** كل الخطوط اللي عندها حد. */
    static Map<Integer, BaqaLogic.Limit> limits(Context c) {
        Map<Integer, BaqaLogic.Limit> out = new HashMap<>();
        for (String k : p(c).getAll().keySet()) {
            if (!k.startsWith("lim.")) continue;
            try {
                int s = Integer.parseInt(k.substring(4));
                BaqaLogic.Limit l = limit(c, s);
                if (l.any()) out.put(s, l);
            } catch (NumberFormatException ignored) { }
        }
        return out;
    }

    // ===== التنبيهات =====

    static Set<String> fired(Context c) { return new HashSet<>(p(c).getStringSet("fired", new HashSet<>())); }

    static void addFired(Context c, String key) {
        Set<String> s = fired(c);
        s.add(key);
        // نشيلوا مفاتيح الفترات اللي فاتت (أقدم من 70 يوم)
        long cut = System.currentTimeMillis() - BaqaLogic.KEEP_MS;
        Set<String> keep = new HashSet<>();
        for (String k : s) {
            String[] p = k.split(":");
            try { if (p.length == 4 && Long.parseLong(p[2]) < cut) continue; } catch (NumberFormatException ignored) { }
            keep.add(k);
        }
        p(c).edit().putStringSet("fired", keep).apply();
    }

    /** «زيد 500 ميقا لليوم»: زيادة على حد اليوم، لهاليوم بس. */
    static long extra(Context c, int sub, long dayStart) { return p(c).getLong("extra." + sub + "." + dayStart, 0); }

    static void addExtra(Context c, int sub, long dayStart, long bytes) {
        p(c).edit().putLong("extra." + sub + "." + dayStart, extra(c, sub, dayStart) + bytes).apply();
    }

    /** «خلّيه لبكرة»: ما نوريوش «وصل الحد» ولا ننبهوا لين بداية اليوم الجاي. */
    static boolean snoozed(Context c, int sub, long now) { return p(c).getLong("snooze." + sub, 0) > now; }

    static void snooze(Context c, int sub, long until) { p(c).edit().putLong("snooze." + sub, until).apply(); }

    // ===== اختيارات الشاشة =====

    static int period(Context c) { return p(c).getInt("period", 0); }          // 0 اليوم، 1 الأسبوع، 2 الشهر
    static void setPeriod(Context c, int v) { p(c).edit().putInt("period", v).apply(); }
}
