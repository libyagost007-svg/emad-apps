package ly.emad.amr;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** آخر شخص تكلمنا عليه (لـ«قوله» و«رد عليه»)، وسجل الأوامر. */
final class Memory {
    private Memory() {}

    static volatile String lastPerson, lastNumber;
    static volatile long lastPersonAt;

    static void person(String name, String number) {
        lastPerson = name; lastNumber = number; lastPersonAt = System.currentTimeMillis();
    }

    static final class Entry {
        long at; String said, did, trail; boolean ok;
    }

    static void log(Context c, String said, String did, boolean ok) { log(c, said, did, ok, null); }

    static synchronized void log(Context c, String said, String did, boolean ok, String trail) {
        try {
            JSONArray a = new JSONArray(Prefs.of(c).getString("log", "[]"));
            JSONObject o = new JSONObject();
            o.put("at", System.currentTimeMillis()); o.put("said", said); o.put("did", did); o.put("ok", ok);
            if (trail != null) o.put("trail", trail);
            JSONArray b = new JSONArray();
            b.put(o);
            for (int i = 0; i < a.length() && i < 49; i++) b.put(a.get(i));
            Prefs.of(c).edit().putString("log", b.toString()).apply();
        } catch (Exception ignored) { }
    }

    static List<Entry> log(Context c) {
        List<Entry> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(Prefs.of(c).getString("log", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Entry e = new Entry();
                e.at = o.optLong("at"); e.said = o.optString("said"); e.did = o.optString("did"); e.ok = o.optBoolean("ok"); e.trail = o.optString("trail", null);
                out.add(e);
            }
        } catch (Exception ignored) { }
        return out;
    }
}
