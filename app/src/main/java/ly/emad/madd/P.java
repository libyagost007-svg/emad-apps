package ly.emad.madd;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** إعدادات التطبيق. كلها داخل الهاتف. */
final class P {
    static final int CENTER = 0, RIGHT = 1, LEFT = 2;
    static final String TILES = "wifi,bt,torch,dnd,ring,data,hot,plane,loc,rot";
    static final int MAX_TILES = 10, MAX_APPS = 5;

    private P() { }

    static SharedPreferences sp(Context c) { return c.getApplicationContext().getSharedPreferences("madd", Context.MODE_PRIVATE); }

    /** المفتاح الرئيسي. */
    static boolean on(Context c) { return sp(c).getBoolean("on", false); }
    static void on(Context c, boolean v) { sp(c).edit().putBoolean("on", v).apply(); }
    /** إيقاف مؤقت من الإشعار. */
    static boolean paused(Context c) { return sp(c).getBoolean("paused", false); }
    static void paused(Context c, boolean v) { sp(c).edit().putBoolean("paused", v).apply(); }

    static int place(Context c) { return sp(c).getInt("place", -1); }
    static int width(Context c) { return sp(c).getInt("width", 1); }
    static int reach(Context c) { return sp(c).getInt("reach", 1); }
    static boolean line(Context c) { return sp(c).getBoolean("line", true); }
    static boolean haptic(Context c) { return sp(c).getBoolean("haptic", true); }
    /** الطريق الذي نجح مع زر من أزرار النظام: ‎1 لوحة، ‎2 صفحة، ‎0 لم يُعرف. */
    static int way(Context c, String id) { return sp(c).getInt("way_" + id, 0); }
    static void way(Context c, String id, int v) { if (way(c, id) != v) sp(c).edit().putInt("way_" + id, v).apply(); }
    static boolean lock(Context c) { return sp(c).getBoolean("lock", false); }
    static boolean full(Context c) { return sp(c).getBoolean("full", false); }
    static void set(Context c, String k, boolean v) { sp(c).edit().putBoolean(k, v).apply(); }
    static void set(Context c, String k, int v) { sp(c).edit().putInt(k, v).apply(); }

    static List<String> list(Context c, String k, String def) {
        String s = sp(c).getString(k, def);
        return s.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(s.split(",")));
    }
    static void list(Context c, String k, List<String> v) { sp(c).edit().putString(k, String.join(",", v)).apply(); }
    static List<String> tiles(Context c) {
        List<String> r = new ArrayList<>();
        for (String s : list(c, "tiles", TILES)) if (Ctl.of(s) != null && !r.contains(s) && r.size() < MAX_TILES) r.add(s);
        return r;
    }

    static Set<String> skip(Context c) { return new HashSet<>(sp(c).getStringSet("skip", new HashSet<>())); }
    static void skip(Context c, Set<String> v) { sp(c).edit().putStringSet("skip", new HashSet<>(v)).apply(); }
}
