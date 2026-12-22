package ly.emad.midad.theme;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.Map;

import ly.emad.midad.core.Prefs;

/** «ثيمتي»: undo/redo history of the whole look (spec themes §2.6), stored in look_history.json (undo max 30). */
public final class History {
    private History() { }

    /** Every pref that belongs to the look: theme, appearance, customisation, layout, schedule, suggestion colours, fonts. */
    public static final String[] LOOK_KEYS = {"theme", "bg_image", "bg_dim", "bg_contrast", "glass_blur", "glass_tint", "behind_glass", "blur_behind",
            "behind_blur", "bg_opacity", "behind_key_opacity", "popup_blur", "blur_radius", "key_borders", "key_round_custom", "key_round", "key_squircle",
            "key_outline", "key_outline_w", "small_delete", "key_gap_x", "key_transparency", "glass_keys", "glass_keys_edge", "glass_keys_sheen", "delete_gap",
            "lang_delete_gap", "lang_delete_gaps", "key_3d", "key_depth", "big_letters", "show_hints", "letter_digits", "symbol_hints", "height", "landscape_height",
            "landscape_apart", "key_row_gap", "key_top_gap", "key_bottom_gap", "bottom_gap", "side_padding", "hide_key_side", "kb_corners", "number_row",
            "split_keyboard", "toolbar_size", "new_kb_icons", "toolbar_borders", "toolbar_shape", "font_linked", "font_ar", "font_latin", "text_scale",
            "lang_text_scale", "lang_text_scales", "theme_schedule_enabled", "theme_night_start", "theme_night_end", "suggestion_color", "suggestion_highlight_color",
            "suggestion_text_scale", "suggestion_contrast", "lang_layouts", "ios_layout", "theme_design", "press_light", "key_aura", "press_all",
            "press_spread", "press_strength", "press_rainbow"};
    private static final int MAX = 30;

    private static JSONObject state;
    private static boolean restoring, burst;
    private static SharedPreferences.OnSharedPreferenceChangeListener listener;
    private static final Handler H = new Handler(Looper.getMainLooper());

    private static boolean isLook(String k) {
        if (k == null) return false;
        for (String s : LOOK_KEYS) if (s.equals(k)) return true;
        return k.startsWith("text_scale_") || k.startsWith("delete_gap_");
    }

    /** Starts watching look prefs: any change pushes the previous look onto «تراجع». Call once in the app process. */
    public static synchronized void watch(Context c) {
        if (listener != null) return;
        final Context app = c.getApplicationContext();
        load(app);
        listener = (sp, k) -> {
            if (restoring || !isLook(k)) return;
            beforeChange(app);
        };
        Prefs.get(app).registerOnSharedPreferenceChangeListener(listener);
    }

    /** Pushes the last settled look onto the undo stack once per burst of changes. */
    public static synchronized void beforeChange(Context c) {
        load(c);
        if (restoring) return;
        if (!burst) {
            burst = true;
            JSONObject cur = state.optJSONObject("current");
            if (cur == null) cur = snapshot(c);
            JSONArray undo = state.optJSONArray("undo");
            if (undo == null) undo = new JSONArray();
            if (undo.length() == 0 || !undo.optJSONObject(undo.length() - 1).toString().equals(cur.toString())) undo.put(cur);
            while (undo.length() > MAX) undo.remove(0);
            put("undo", undo);
            put("redo", new JSONArray());
            // a community look the user edits stops being "installed"
            put("installed", new JSONArray());
        }
        H.removeCallbacks(SETTLE);
        SETTLE_CTX = c.getApplicationContext();
        H.postDelayed(SETTLE, 700);
    }

    private static Context SETTLE_CTX;
    private static final Runnable SETTLE = () -> {
        synchronized (History.class) {
            burst = false;
            if (SETTLE_CTX != null) { put("current", snapshot(SETTLE_CTX)); save(SETTLE_CTX); }
        }
    };

    public static synchronized boolean canUndo(Context c) { load(c); JSONArray a = state.optJSONArray("undo"); return a != null && a.length() > 0; }
    public static synchronized boolean canRedo(Context c) { load(c); JSONArray a = state.optJSONArray("redo"); return a != null && a.length() > 0; }
    public static synchronized boolean hasMine(Context c) { load(c); return state.optJSONObject("mine") != null; }

    public static synchronized void undo(Context c) { move(c, "undo", "redo"); }
    public static synchronized void redo(Context c) { move(c, "redo", "undo"); }

    private static void move(Context c, String from, String to) {
        load(c);
        JSONArray a = state.optJSONArray(from), b = state.optJSONArray(to);
        if (a == null || a.length() == 0) return;
        if (b == null) b = new JSONArray();
        H.removeCallbacks(SETTLE);
        burst = false;
        JSONObject target = a.optJSONObject(a.length() - 1);
        a.remove(a.length() - 1);
        b.put(snapshot(c));
        while (b.length() > MAX) b.remove(0);
        put(from, a); put(to, b);
        restore(c, target);
        put("current", target);
        save(c);
    }

    /** Back to the look saved before the last community theme. */
    public static synchronized void restoreMine(Context c) {
        load(c);
        JSONObject m = state.optJSONObject("mine");
        if (m == null) return;
        beforeChange(c);
        H.removeCallbacks(SETTLE);
        burst = false;
        restore(c, m);
        put("current", m);
        save(c);
    }

    /** Remembers the look before applying a community theme (no community server in this build; kept for completeness). */
    public static synchronized void rememberMine(Context c, String installedId) {
        load(c);
        put("mine", snapshot(c));
        JSONArray inst = state.optJSONArray("installed");
        if (inst == null) inst = new JSONArray();
        inst.put(installedId);
        put("installed", inst);
        save(c);
    }

    public static JSONObject snapshot(Context c) {
        JSONObject o = new JSONObject();
        Map<String, ?> all = Prefs.get(c).getAll();
        try {
            for (Map.Entry<String, ?> e : all.entrySet()) {
                if (!isLook(e.getKey())) continue;
                Object v = e.getValue();
                String t = v instanceof Boolean ? "b" : v instanceof Integer ? "i" : v instanceof Float ? "f" : v instanceof Long ? "l" : "s";
                o.put(t + ":" + e.getKey(), v instanceof Float ? ((Float) v).doubleValue() : v);
            }
        } catch (Exception ignored) { }
        return o;
    }

    public static void restore(Context c, JSONObject snap) {
        restoring = true;
        try {
            SharedPreferences.Editor e = Prefs.get(c).edit();
            for (String k : Prefs.get(c).getAll().keySet()) if (isLook(k)) e.remove(k);
            for (Iterator<String> it = snap.keys(); it.hasNext(); ) {
                String tk = it.next();
                int i = tk.indexOf(':');
                if (i < 0) continue;
                String t = tk.substring(0, i), k = tk.substring(i + 1);
                switch (t) {
                    case "b": e.putBoolean(k, snap.optBoolean(tk)); break;
                    case "i": e.putInt(k, snap.optInt(tk)); break;
                    case "f": e.putFloat(k, (float) snap.optDouble(tk)); break;
                    case "l": e.putLong(k, snap.optLong(tk)); break;
                    default: e.putString(k, snap.optString(tk));
                }
            }
            e.commit();
        } finally { restoring = false; }
        Themes.invalidate();
    }

    private static File file(Context c) { return new File(c.getFilesDir(), "look_history.json"); }

    private static void load(Context c) {
        if (state != null) return;
        state = new JSONObject();
        try {
            File f = file(c);
            if (f.exists()) {
                byte[] b;
                try (InputStream in = new FileInputStream(f)) { b = Themes.readAll(in); }
                state = new JSONObject(new String(b, StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) { state = new JSONObject(); }
        if (state.optJSONObject("current") == null) put("current", snapshot(c));
    }

    private static void put(String k, Object v) { try { state.put(k, v); } catch (Exception ignored) { } }

    private static void save(Context c) {
        try (OutputStream out = new FileOutputStream(file(c))) { out.write(state.toString().getBytes(StandardCharsets.UTF_8)); } catch (Exception ignored) { }
    }
}
