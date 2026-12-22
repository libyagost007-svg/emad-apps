package ly.emad.midad.core;

import android.content.Context;
import android.content.SharedPreferences;

/** One SharedPreferences file "settings" for everything. Keys and defaults follow docs/spec (original key names). */
public final class Prefs {
    private Prefs() { }
    public static SharedPreferences get(Context c) { return c.getApplicationContext().getSharedPreferences("settings", Context.MODE_PRIVATE); }
    public static boolean b(Context c, String k, boolean d) { return get(c).getBoolean(k, d); }
    public static int i(Context c, String k, int d) { try { return get(c).getInt(k, d); } catch (ClassCastException e) { return d; } }
    public static float f(Context c, String k, float d) { try { return get(c).getFloat(k, d); } catch (ClassCastException e) { return d; } }
    public static String s(Context c, String k, String d) { try { return get(c).getString(k, d); } catch (ClassCastException e) { return d; } }
    public static void put(Context c, String k, Object v) {
        SharedPreferences.Editor e = get(c).edit();
        if (v == null) e.remove(k);
        else if (v instanceof Boolean) e.putBoolean(k, (Boolean) v);
        else if (v instanceof Integer) e.putInt(k, (Integer) v);
        else if (v instanceof Float) e.putFloat(k, (Float) v);
        else if (v instanceof Long) e.putLong(k, (Long) v);
        else e.putString(k, String.valueOf(v));
        e.apply();
    }
    public static float dp(Context c, float v) { return v * c.getResources().getDisplayMetrics().density; }
}
