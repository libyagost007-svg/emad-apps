package ly.emad.midad.clip;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

/** His own sentences for the clipboard's «جمل مزخرفة» and «حب» tabs (3.1.1, Keyboard Pro's tabs). They start empty: Keyboard
 *  Pro's own ready-made sentences are not copied. Kept in their own file so the keyboard and the settings both see a change at
 *  once (not part of the saved settings profiles). */
public final class ClipTabs {
    private ClipTabs() { }

    public static final String DECO = "deco", LOVE = "love";
    static final String FILE = "midad_tabs";

    private static SharedPreferences sp(Context c) { return c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE); }

    public static List<String> list(Context c, String tab) { return parse(sp(c).getString(tab, null)); }

    static List<String> parse(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        try {
            JSONArray a = new JSONArray(raw);
            for (int i = 0; i < a.length(); i++) { String t = a.optString(i, "").trim(); if (!t.isEmpty() && !out.contains(t)) out.add(t); }
        } catch (Exception ignored) { }
        return out;
    }

    static String json(List<String> l) {
        JSONArray a = new JSONArray();
        for (String t : l) a.put(t);
        return a.toString();
    }

    /** Adds t at the top of the tab (moved there when already in it). False for empty text. */
    public static boolean add(Context c, String tab, String t) {
        if (t == null || t.trim().isEmpty()) return false;
        List<String> l = list(c, tab);
        l.remove(t.trim());
        l.add(0, t.trim());
        sp(c).edit().putString(tab, json(l)).apply();
        return true;
    }

    public static void remove(Context c, String tab, String t) {
        List<String> l = list(c, tab);
        if (l.remove(t)) sp(c).edit().putString(tab, json(l)).apply();
    }

    // ------------------------------------------------------------------ lock
    /** Opened with fingerprint or the phone's lock until this time (uptime ms); the lock itself is the setting clip_lock. */
    private static long openUntil;

    public static synchronized void unlocked() { openUntil = android.os.SystemClock.uptimeMillis() + 5 * 60_000L; }

    public static synchronized void relock() { openUntil = 0; }

    public static synchronized boolean isOpen() { return android.os.SystemClock.uptimeMillis() < openUntil; }

    /** True while the lock is on and not opened. */
    public static boolean locked(Context c) {
        return ly.emad.midad.core.Prefs.b(c, ly.emad.midad.core.Prefs.CLIP_LOCK, false) && !isOpen();
    }
}
