package ly.emad.midad.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import ly.emad.midad.core.Prefs;

/** Saved settings: named full copies of every settings key (Keys.ALL, the design included; the name in use itself is the
 *  setting {@code profile}). Stored as filesDir/profiles.json:
 *  {"v":1,"saved_once":bool,"profiles":[{"name":"إعداداتي","values":{key:value,…}},…]}. Pure Java (unit-tested). */
public final class Profiles {
    public static final String FILE = "profiles.json";
    public static final int MAX_NAME = 30;

    public static final class Profile {
        public String name;
        /** Every key with a value (missing = default); never the key {@code profile}. */
        public final Map<String, Object> values = new LinkedHashMap<>();
        public Profile(String name) { this.name = name; }
    }

    public final List<Profile> list = new ArrayList<>();
    /** False until the first «حفظ» ever: that save goes straight to the profile in use without asking. */
    public boolean savedOnce;

    public Profile find(String name) {
        if (name == null) return null;
        for (Profile p : list) if (p.name.equals(name)) return p;
        return null;
    }

    /** Copies every known key of values into a profile's values (without {@code profile}). */
    public static void fill(Profile p, Map<String, Object> values) {
        p.values.clear();
        for (String k : Keys.ALL.keySet()) {
            if (Prefs.PROFILE.equals(k)) continue;
            Object v = values == null ? null : Keys.coerce(k, values.get(k));
            if (v != null) p.values.put(k, v);
        }
    }

    /** A name problem in Arabic, or null when the name is fine. except = a name that may be reused (renaming to itself). */
    public String nameError(String name, String except) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) return "اكتب اسم";
        if (n.length() > MAX_NAME) return "الاسم طويل (" + MAX_NAME + " حرفًا على الأكثر)";
        if (find(n) != null && !n.equals(except)) return "توجد إعدادات بالاسم نفسه";
        return null;
    }

    // ---------------------------------------------------------------- JSON
    public String toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("v", 1);
            o.put("saved_once", savedOnce);
            JSONArray a = new JSONArray();
            for (Profile p : list) {
                JSONObject po = new JSONObject();
                po.put("name", p.name);
                JSONObject vs = new JSONObject();
                for (Map.Entry<String, Object> e : p.values.entrySet()) vs.put(e.getKey(), e.getValue());
                po.put("values", vs);
                a.put(po);
            }
            o.put("profiles", a);
        } catch (Exception ignored) { }
        return o.toString();
    }

    /** Parses profiles.json; null or broken text = no profiles yet. */
    public static Profiles parse(String json) {
        Profiles ps = new Profiles();
        if (json == null || json.trim().isEmpty()) return ps;
        try {
            JSONObject o = new JSONObject(json);
            ps.savedOnce = o.optBoolean("saved_once", false);
            JSONArray a = o.optJSONArray("profiles");
            if (a != null) for (int i = 0; i < a.length(); i++) {
                JSONObject po = a.optJSONObject(i);
                if (po == null) continue;
                String name = po.optString("name", "").trim();
                if (name.isEmpty() || ps.find(name) != null) continue;
                Profile p = new Profile(name);
                JSONObject vs = po.optJSONObject("values");
                if (vs != null) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    for (Iterator<String> it = vs.keys(); it.hasNext(); ) {
                        String k = it.next();
                        m.put(k, vs.opt(k));
                    }
                    fill(p, m);
                }
                ps.list.add(p);
            }
        } catch (Exception e) {
            return new Profiles();
        }
        return ps;
    }
}
