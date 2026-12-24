package ly.emad.munazzif;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** الإعدادات والنسخ الاحتياطية المحفوظة. */
final class Prefs {
    boolean landPairs = true, foreignCounts = true, copyPhoto = true;
    boolean google = true, samsung = true, device = true;
    private final SharedPreferences sp;

    Prefs(Context c) {
        sp = c.getSharedPreferences("munazzif", Context.MODE_PRIVATE);
        landPairs = sp.getBoolean("land", true);
        foreignCounts = sp.getBoolean("foreign", true);
        copyPhoto = sp.getBoolean("photo", true);
        google = sp.getBoolean("acc_google", true);
        samsung = sp.getBoolean("acc_samsung", true);
        device = sp.getBoolean("acc_device", true);
    }

    void save() {
        sp.edit().putBoolean("land", landPairs).putBoolean("foreign", foreignCounts).putBoolean("photo", copyPhoto)
                .putBoolean("acc_google", google).putBoolean("acc_samsung", samsung).putBoolean("acc_device", device).apply();
    }

    Plan.Settings settings() {
        Plan.Settings s = new Plan.Settings();
        s.landPairs = landPairs; s.foreignCounts = foreignCounts; s.copyPhoto = copyPhoto;
        return s;
    }

    JSONObject toJson() throws JSONException {
        return new JSONObject().put("land", landPairs).put("foreign", foreignCounts).put("photo", copyPhoto)
                .put("google", google).put("samsung", samsung).put("device", device);
    }

    void fromJson(JSONObject o) {
        if (o == null) return;
        landPairs = o.optBoolean("land", landPairs); foreignCounts = o.optBoolean("foreign", foreignCounts);
        copyPhoto = o.optBoolean("photo", copyPhoto); google = o.optBoolean("google", google);
        samsung = o.optBoolean("samsung", samsung); device = o.optBoolean("device", device);
    }

    JSONArray backups() {
        try { return new JSONArray(sp.getString("backups", "[]")); } catch (JSONException e) { return new JSONArray(); }
    }

    void addBackup(String name, String uri, int count, long at) {
        JSONArray a = backups();
        try { a.put(new JSONObject().put("name", name).put("uri", uri).put("count", count).put("at", at)); } catch (JSONException ignored) { }
        sp.edit().putString("backups", a.toString()).apply();
    }

    long lastScan() { return sp.getLong("last_scan", 0); }
    void lastScan(long t) { sp.edit().putLong("last_scan", t).apply(); }
}
