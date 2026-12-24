package ly.emad.roam;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * حالة مراقبة التغطية (رَصَد مدمج): تشغيل/إيقاف، طريقة التنبيه، وسجل الانقطاعات.
 * السجل يُحفظ محليًا؛ الأحدث أولًا، وبحدّ أقصى 200 حدثًا.
 */
public final class MonitorStore {
    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences("roam", Context.MODE_PRIVATE);
    }

    public static boolean enabled(Context c) { return p(c).getBoolean("mon_on", false); }

    public static void setEnabled(Context c, boolean on) { p(c).edit().putBoolean("mon_on", on).apply(); }

    // الصوت والاهتزاز منفصلان: يمكن إلغاء أيٍّ منهما وحده
    static boolean soundOn(Context c) { return p(c).getBoolean("mon_sound", true); }

    static void setSoundOn(Context c, boolean on) { p(c).edit().putBoolean("mon_sound", on).apply(); }

    static boolean vibrateOn(Context c) { return p(c).getBoolean("mon_vibrate", true); }

    static void setVibrateOn(Context c, boolean on) { p(c).edit().putBoolean("mon_vibrate", on).apply(); }

    /** حدث في السجل: اسم الخط، نوعه (loss/back)، وقته، ومدة الانقطاع بالثواني (للعودة فقط). */
    static final class Event {
        String line;
        boolean loss;
        long at;
        long durSec;

        Event() { }
        Event(String line, boolean loss, long at, long durSec) {
            this.line = line; this.loss = loss; this.at = at; this.durSec = durSec;
        }
    }

    static List<Event> log(Context c) {
        List<Event> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p(c).getString("mon_log", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Event e = new Event();
                e.line = o.optString("n", "");
                e.loss = o.optBoolean("l");
                e.at = o.optLong("t");
                e.durSec = o.optLong("d", 0);
                out.add(e);
            }
        } catch (Exception ignored) { }
        return out;
    }

    static void add(Context c, Event e) {
        List<Event> all = log(c);
        all.add(0, e); // الأحدث أولًا
        while (all.size() > 200) all.remove(all.size() - 1);
        save(c, all);
    }

    static void clear(Context c) { p(c).edit().remove("mon_log").apply(); }

    private static void save(Context c, List<Event> all) {
        JSONArray a = new JSONArray();
        try {
            for (Event e : all) {
                JSONObject o = new JSONObject();
                o.put("n", e.line); o.put("l", e.loss); o.put("t", e.at); o.put("d", e.durSec);
                a.put(o);
            }
        } catch (Exception ignored) { }
        p(c).edit().putString("mon_log", a.toString()).apply();
    }

    /** عدد انقطاعات آخر 24 ساعة. */
    public static int outagesToday(Context c) {
        long since = System.currentTimeMillis() - 24L * 3600 * 1000;
        int n = 0;
        for (Event e : log(c)) if (e.loss && e.at >= since) n++;
        return n;
    }
}
