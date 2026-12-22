package ly.emad.midad.theme;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The pure part of the theme book (no Android calls, JVM-tested): parsing builtin.json, gallery entries and categories, and
 *  resolving a theme id for day/night, the hour of the day and a palette. {@link Themes} is the Android side. */
public final class ThemeBook {
    private ThemeBook() { }

    /** Gallery categories in display order. */
    public static final String[] CATEGORIES = {"تلقائية نهار وليل", "حسب الوقت", "ماتيريال", "متحركة", "زجاجية", "أشكال", "ملوّنة", "فاتحة", "داكنة"};

    /** Parses the builtin.json text into theme records (gallery order). */
    public static List<JSONObject> parse(String json) throws Exception {
        JSONArray a = new JSONArray(json);
        List<JSONObject> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) out.add(a.getJSONObject(i));
        return out;
    }

    public static Map<String, JSONObject> index(List<JSONObject> list) {
        Map<String, JSONObject> m = new LinkedHashMap<>();
        for (JSONObject o : list) m.put(o.optString("id"), o);
        return m;
    }

    /** Material You themes that need Android 12 system colours. */
    static boolean systemOnly(String id) {
        return id.equals("dynamic") || id.startsWith("material_light") || id.startsWith("material_dark") || id.startsWith("material_soft")
                || id.startsWith("material_vivid") || id.equals("material_glass");
    }

    /** Builds the gallery entry of a record (pure). */
    public static ThemeEntry entry(Map<String, JSONObject> all, JSONObject o) {
        String id = o.optString("id");
        KTheme t = build(all, id, false, 12, TEST_PALETTES);
        boolean auto = isAuto(o);
        List<String> tags = new ArrayList<>();
        if (auto) tags.add(CATEGORIES[0]);
        if (o.optBoolean("time")) tags.add(CATEGORIES[1]);
        if (o.optBoolean("palette")) tags.add(CATEGORIES[2]);
        if (t.animatedBackground() || t.rgb > 0) tags.add(CATEGORIES[3]);
        if (t.glass || t.glassEdge != 0 || t.glassSheen != 0) tags.add(CATEGORIES[4]);
        if (!"ROUNDED".equals(t.contour) || !t.keyPics.isEmpty() || t.sketch || t.bgImage != null) tags.add(CATEGORIES[5]);
        if (t.rowKeys.length > 0 || t.keyAlt != 0) tags.add(CATEGORIES[6]);
        if (!auto && !o.optBoolean("time")) tags.add(t.dark ? CATEGORIES[8] : CATEGORIES[7]);
        String cat = tags.isEmpty() ? CATEGORIES[7] : tags.get(0);
        return new ThemeEntry(id, o.optString("name", id), cat, auto, tags);
    }

    static boolean isAuto(JSONObject o) {
        if (o.has("autoDay") && o.has("autoNight")) return true;
        String id = o.optString("id");
        return o.optBoolean("palette") && !id.endsWith("_light") && !id.endsWith("_dark");
    }

    /** Where the palette themes take their colours from. */
    public interface Palettes {
        Palette system();
        Palette app();
    }

    /** A fixed palette (the Material default seed) for previews' categories and the JVM tests. */
    public static final Palettes TEST_PALETTES = new Palettes() {
        @Override public Palette system() { return Palette.fromSeed(0xFF6750A4); }
        @Override public Palette app() { return Palette.fromSeed(0xFF25D366); }
    };

    /** Resolves a theme (pure): auto themes give their day or night member (keeping their own id and name). Unknown id → null. */
    public static KTheme build(Map<String, JSONObject> all, String id, boolean night, int hour, Palettes pal) {
        return build(all, id, night, hour, pal, 0);
    }

    private static KTheme build(Map<String, JSONObject> all, String id, boolean night, int hour, Palettes pal, int depth) {
        JSONObject o = id == null ? null : all.get(id);
        if (o == null || depth > 4) return null;
        KTheme t;
        if (o.has("autoDay") && o.has("autoNight")) {
            String target = night ? o.optString("autoNight") : o.optString("autoDay");
            KTheme m = target.equals(id) ? null : build(all, target, night, hour, pal, depth + 1);
            if (m == null) t = KTheme.fromJson(o);
            else { t = m; t.id = id; t.name = o.optString("name"); }
            t.autoDay = o.optString("autoDay");
            t.autoNight = o.optString("autoNight");
        } else if (o.optBoolean("time")) {
            t = timeTheme(o, hour);
        } else if (o.optBoolean("palette")) {
            t = paletteTheme(o, night, pal);
        } else {
            t = KTheme.fromJson(o);
        }
        t.section = o.optString("section", "basic");
        t.isNew = o.optBoolean("isNew");
        t.hidden = o.optBoolean("hidden");
        return t;
    }

    // ---- time themes
    public static int period(int hour) {
        if (hour >= 5 && hour < 11) return 0;
        if (hour >= 11 && hour < 15) return 1;
        if (hour >= 15 && hour < 18) return 2;
        if (hour >= 18 && hour < 21) return 3;
        return 4;
    }

    static KTheme timeTheme(JSONObject o, int hour) {
        JSONArray ps = o.optJSONArray("periods");
        JSONObject p = ps == null || ps.length() == 0 ? new JSONObject() : ps.optJSONObject(Math.min(ps.length() - 1, period(hour)));
        KTheme t = new KTheme();
        t.id = o.optString("id"); t.name = o.optString("name");
        t.ios = false;
        t.bg = Col.parse(p.opt("background"), t.bg);
        t.key = Col.parse(p.opt("key"), t.key);
        t.keyFn = Col.parse(p.opt("keyFn"), t.keyFn);
        t.text = Col.parse(p.opt("text"), t.text);
        t.accent = Col.parse(p.opt("accent"), t.accent);
        t.dark = p.optBoolean("isDark");
        t.keyPressed = Col.parse(p.opt("keyPressed"), Col.mix(t.key, t.accent, 0.35f));
        t.hint = Col.parse(p.opt("hint"), Col.mix(t.text, t.key, 0.45f));
        t.accentText = Col.parse(p.opt("accentText"), Col.lum(t.accent) > 0.5 ? 0xFF1C1C1E : 0xFFFFFFFF);
        t.textFn = t.text;
        t.preview = t.key; t.previewText = t.text; t.toolbarIcon = t.text;
        t.radiusPct = o.optInt("radiusPct", 24);
        finish(t);
        return t;
    }

    static void finish(KTheme t) {
        t.keyBottom = t.key; t.keyFnBottom = t.keyFn; t.accentStart = t.accent; t.accentDeep = t.accent; t.selected = t.accent; t.previewBottom = t.preview;
    }

    // ---- palette themes (Material You, app colour, expressive)
    static KTheme paletteTheme(JSONObject o, boolean night, Palettes pal) {
        String id = o.optString("id");
        boolean glassV = id.endsWith("_glass");
        String base = glassV ? id.substring(0, id.length() - 6) : id;
        if (base.equals("material")) base = "material_auto";
        boolean dark = night;
        if (base.endsWith("_light")) { dark = false; base = base.substring(0, base.length() - 6); }
        else if (base.endsWith("_dark")) { dark = true; base = base.substring(0, base.length() - 5); }
        KTheme t = new KTheme();
        t.ios = false;
        t.id = id;
        t.name = o.optString("name", id);
        t.dark = dark;
        if (base.equals("app_color") || base.equals("app_color_expressive")) {
            Palette p = pal.app();
            if (base.equals("app_color")) appColor(t, p, dark); else expressive(t, p, dark);
        } else if (base.equals("material_expressive")) {
            expressive(t, pal.system(), dark);
        } else if (base.equals("dynamic")) {
            Palette p = pal.system();
            if (dark) { t.bg = p.N(10); t.key = p.N(20); t.keyFn = p.NV(20); t.keyPressed = p.N(40); t.text = p.N(95); t.textFn = p.NV(90); t.accent = p.P(80); t.accentText = p.P(20); t.hint = p.NV(60); t.preview = p.N(30); t.previewText = p.N(99); t.toolbarIcon = p.NV(80); }
            else { t.bg = p.N(90); t.key = p.N(99); t.keyFn = p.S(90); t.keyPressed = p.N(80); t.text = p.N(10); t.textFn = p.S(20); t.accent = p.P(40); t.accentText = p.P(100); t.hint = p.NV(50); t.preview = p.N(99); t.previewText = p.N(10); t.toolbarIcon = p.NV(30); }
            t.radiusPct = -1;
        } else {
            int a = base.contains("soft") ? 1 : base.contains("vivid") ? 2 : 0;
            Palette p = pal.system();
            if (dark) { t.bg = p.N(10); t.key = p.N(20); t.keyFn = p.tone(a, 20); t.keyPressed = p.tone(a, 30); t.text = p.N(95); t.textFn = p.tone(a, 90); t.accent = p.tone(a, 80); t.accentText = p.tone(a, 20); t.hint = p.NV(60); t.preview = p.N(30); t.previewText = p.N(99); t.toolbarIcon = p.tone(a, 80); }
            else { t.bg = p.tone(a, 90); t.key = p.N(99); t.keyFn = p.tone(a, 80); t.keyPressed = p.tone(a, 70); t.text = p.N(10); t.textFn = p.tone(a, 20); t.accent = p.tone(a, 40); t.accentText = p.tone(a, 100); t.hint = p.NV(50); t.preview = p.N(99); t.previewText = p.N(10); t.toolbarIcon = p.tone(a, 30); }
            t.radiusPct = 28;
        }
        finish(t);
        if (glassV) {
            t.glassEdge = dark ? Col.alpha(Col.mix(0xFFFFFFFF, t.accent, 0.3f), 0.55f) : Col.alpha(t.accent, 0.5f);
            t.glassSheen = dark ? 0x33FFFFFF : Col.alpha(t.accent, 0.16f);
        }
        return t;
    }

    private static void appColor(KTheme t, Palette p, boolean dark) {
        if (dark) { t.bg = p.N(10); t.key = p.N(20); t.keyFn = p.P(20); t.keyPressed = p.P(30); t.text = p.N(95); t.textFn = p.P(90); t.accent = p.P(80); t.accentText = p.P(20); t.hint = p.NV(60); t.preview = p.N(30); t.previewText = p.N(99); t.toolbarIcon = p.P(80); }
        else { t.bg = p.P(90); t.key = p.N(99); t.keyFn = p.P(80); t.keyPressed = p.P(70); t.text = p.N(10); t.textFn = p.P(20); t.accent = p.P(40); t.accentText = p.P(100); t.hint = p.NV(50); t.preview = p.N(99); t.previewText = p.N(10); t.toolbarIcon = p.P(30); }
        t.radiusPct = 28;
    }

    private static void expressive(KTheme t, Palette p, boolean dark) {
        if (dark) {
            t.bg = p.N(10); t.key = p.N(20); t.keyFn = p.S(30); t.keyPressed = p.P(30); t.text = p.N(95); t.textFn = p.S(90); t.accent = p.P(80); t.accentText = p.P(20);
            t.hint = p.NV(60); t.preview = p.N(30); t.previewText = p.N(99); t.toolbarIcon = p.NV(80);
            t.shiftKey = p.P(30); t.shiftText = p.P(90); t.deleteKey = p.T(30); t.deleteText = p.T(90); t.modeKey = p.S(30); t.modeText = p.S(90);
        } else {
            t.bg = p.N(95); t.key = p.N(99); t.keyFn = p.S(90); t.keyPressed = p.P(80); t.text = p.N(10); t.textFn = p.S(10); t.accent = p.P(40); t.accentText = p.P(100);
            t.hint = p.NV(50); t.preview = p.N(99); t.previewText = p.N(10); t.toolbarIcon = p.NV(30);
            t.shiftKey = p.P(90); t.shiftText = p.P(10); t.deleteKey = p.T(90); t.deleteText = p.T(10); t.modeKey = p.S(90); t.modeText = p.S(10);
        }
        t.radiusPct = 38;
        t.expressive = true;
    }

}
