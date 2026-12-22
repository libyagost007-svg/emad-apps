package ly.emad.midad.kb;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import ly.emad.midad.core.Prefs;

/** Key designs: Arabic preset + per-key width scale / colour overrides, saved under names.
 *  Prefs: "key_design_preset" (original|iphone|microsoft|pc|arabic2), "key_design" (JSON of the active design),
 *  "key_designs" (JSON array of saved designs). Owner: kb. */
public final class Designs {
    private Designs() { }

    public static final String[] PRESETS = {"original", "iphone", "microsoft", "pc", "arabic2"};
    public static final String[] PRESET_NAMES = {"الترتيب الأصلي", "آيفون", "مايكروسوفت", "الكمبيوتر", "العربية 2"};

    public static final class Design {
        public String name = "";
        public String preset = "original";
        public final Map<String, Float> width = new HashMap<>();
        public final Map<String, Integer> color = new HashMap<>();

        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("name", name);
                o.put("preset", preset);
                JSONObject keys = new JSONObject();
                for (Map.Entry<String, Float> e : width.entrySet()) keys.put(e.getKey(), new JSONObject().put("w", (double) e.getValue()));
                for (Map.Entry<String, Integer> e : color.entrySet()) {
                    JSONObject k = keys.optJSONObject(e.getKey());
                    if (k == null) { k = new JSONObject(); keys.put(e.getKey(), k); }
                    k.put("c", (long) e.getValue());
                }
                o.put("keys", keys);
            } catch (Exception ignored) { }
            return o;
        }

        static Design fromJson(JSONObject o) {
            Design d = new Design();
            if (o == null) return d;
            d.name = o.optString("name", "");
            d.preset = o.optString("preset", "original");
            JSONObject keys = o.optJSONObject("keys");
            if (keys != null) for (Iterator<String> it = keys.keys(); it.hasNext(); ) {
                String id = it.next();
                JSONObject k = keys.optJSONObject(id);
                if (k == null) continue;
                if (k.has("w")) d.width.put(id, (float) k.optDouble("w", 1));
                if (k.has("c")) d.color.put(id, (int) k.optLong("c", 0));
            }
            return d;
        }

        public static Design fromJsonPublic(JSONObject o) { return fromJson(o); }

        public boolean isEmpty() { return width.isEmpty() && color.isEmpty(); }
    }

    public static Design current(Context c) {
        Design d;
        try { d = Design.fromJson(new JSONObject(Prefs.s(c, "key_design", "{}"))); } catch (Exception e) { d = new Design(); }
        d.preset = Prefs.s(c, "key_design_preset", d.preset == null ? "original" : d.preset);
        return d;
    }

    public static void save(Context c, Design d) {
        Prefs.put(c, "key_design", d.toJson().toString());
        Prefs.put(c, "key_design_preset", d.preset);
        Prefs.put(c, "key_design_edited", System.currentTimeMillis());
    }

    public static List<Design> saved(Context c) {
        List<Design> l = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(Prefs.s(c, "key_designs", "[]"));
            for (int i = 0; i < a.length(); i++) l.add(Design.fromJson(a.optJSONObject(i)));
        } catch (Exception ignored) { }
        return l;
    }

    public static void storeSaved(Context c, List<Design> l) {
        JSONArray a = new JSONArray();
        for (Design d : l) a.put(d.toJson());
        Prefs.put(c, "key_designs", a.toString());
    }

    /** Applies width scales and colours to a built layout. */
    public static void apply(KLayout l, Design d) {
        if (d == null || d.isEmpty()) return;
        for (KLayout.Row r : l.rows) for (Key k : r.keys) {
            if (k.id == null) continue;
            Float w = d.width.get(k.id);
            if (w != null && w > 0.2f && w < 4f) k.w *= w;
            Integer col = d.color.get(k.id);
            if (col != null) k.color = col;
        }
    }
}
