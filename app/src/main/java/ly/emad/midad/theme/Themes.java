package ly.emad.midad.theme;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import ly.emad.midad.core.Prefs;

/** Built-in and custom themes: loading, day/night and clock resolution, palettes, user look prefs, gallery categories and search. */
public final class Themes {
    private Themes() { }

    public static final int AUTO = 0, DAY = 1, NIGHT = 2;
    private static List<JSONObject> raw;
    private static final Map<String, JSONObject> BY_ID = new LinkedHashMap<>();

    // ------------------------------------------------------------------ loading
    static synchronized List<JSONObject> raw(Context c) {
        if (raw != null) return raw;
        raw = new ArrayList<>();
        try (InputStream in = c.getAssets().open("themes/builtin.json")) {
            byte[] b = readAll(in);
            JSONArray a = new JSONArray(new String(b, StandardCharsets.UTF_8));
            for (int i = 0; i < a.length(); i++) { JSONObject o = a.getJSONObject(i); raw.add(o); BY_ID.put(o.getString("id"), o); }
        } catch (Exception ignored) { }
        return raw;
    }

    static byte[] readAll(InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        return bo.toByteArray();
    }

    private static boolean systemOnly(String id) {
        return id.equals("dynamic") || id.startsWith("material_light") || id.startsWith("material_dark") || id.startsWith("material_soft")
                || id.startsWith("material_vivid") || id.equals("material_glass");
    }

    /** Built-in themes in gallery order (hidden members and Android-12-only themes on older phones left out). Each entry is resolved
     *  for the current moment (auto themes show their current member's colours but keep their own id and name). */
    public static List<KTheme> builtins(Context c) {
        List<KTheme> out = new ArrayList<>();
        for (JSONObject o : raw(c)) {
            String id = o.optString("id");
            if (o.optBoolean("hidden")) continue;
            if (systemOnly(id) && Build.VERSION.SDK_INT < 31) continue;
            out.add(resolve(c, id, AUTO));
        }
        return out;
    }

    /** Every theme id a picker can offer: the built-ins in gallery order, then the user's own («ثيماتي»). */
    public static List<String> ids(Context c) {
        List<String> out = new ArrayList<>();
        for (JSONObject o : raw(c)) {
            String id = o.optString("id");
            if (id.isEmpty() || o.optBoolean("hidden")) continue;
            if (systemOnly(id) && Build.VERSION.SDK_INT < 31) continue;
            out.add(id);
        }
        for (KTheme t : customs(c)) if (t.id != null && !out.contains(t.id)) out.add(t.id);
        return out;
    }

    /** A theme by id resolved for now (colours only, no pictures loaded: cheap enough for a picker of every theme), or null. */
    public static KTheme byId(Context c, String id) {
        if (id == null || !exists(c, id)) return null;
        return resolve(c, id, AUTO);
    }

    public static boolean exists(Context c, String id) { raw(c); return BY_ID.containsKey(id) || custom(c, id) != null; }

    /** Resolves a theme id for day, night or now (AUTO). Never returns null (falls back to ios). */
    public static KTheme resolve(Context c, String id, int mode) {
        raw(c);
        if (id == null) id = "ios";
        boolean night = mode == NIGHT || (mode == AUTO && isNight(c));
        KTheme cu = custom(c, id);
        if (cu != null) {
            if (cu.nightColors != null && night) {
                KTheme n = cu.copy();
                n.apply(cu.nightColors.colorsJson());
                n.nightColors = cu.nightColors;
                return n;
            }
            return cu;
        }
        JSONObject o = BY_ID.get(id);
        if (o == null) return resolve(c, "ios", mode);
        KTheme t;
        if (o.has("autoDay") && o.has("autoNight")) {
            String target = night ? o.optString("autoNight") : o.optString("autoDay");
            if (target.equals(id)) t = KTheme.fromJson(o);
            else {
                t = resolve(c, target, mode == AUTO ? (night ? NIGHT : DAY) : mode);
                t.id = id;
                t.name = o.optString("name");
            }
            t.autoDay = o.optString("autoDay");
            t.autoNight = o.optString("autoNight");
        } else if (o.optBoolean("time")) {
            t = timeTheme(o, Calendar.getInstance().get(Calendar.HOUR_OF_DAY));
        } else if (o.optBoolean("palette")) {
            t = paletteTheme(c, id, night);
        } else {
            t = KTheme.fromJson(o);
        }
        t.section = o.optString("section", "basic");
        t.isNew = o.optBoolean("isNew");
        return t;
    }

    /** True if the theme changes between day and night (gallery split preview). */
    public static boolean isAutoId(Context c, String id) {
        raw(c);
        JSONObject o = BY_ID.get(id);
        if (o == null) { KTheme cu = custom(c, id); return cu != null && cu.nightColors != null; }
        if (o.has("autoDay")) return true;
        if (o.optBoolean("palette")) return !id.endsWith("_light") && !id.endsWith("_dark");
        return false;
    }

    public static boolean isTimeId(Context c, String id) { raw(c); JSONObject o = BY_ID.get(id); return o != null && o.optBoolean("time"); }

    // ------------------------------------------------------------------ time themes (§1.4)
    public static final String[] PERIODS = {"MORNING", "NOON", "AFTERNOON", "EVENING", "NIGHT"};
    public static int period(int hour) {
        if (hour >= 5 && hour < 11) return 0;
        if (hour >= 11 && hour < 15) return 1;
        if (hour >= 15 && hour < 18) return 2;
        if (hour >= 18 && hour < 21) return 3;
        return 4;
    }

    static KTheme timeTheme(JSONObject o, int hour) {
        JSONArray ps = o.optJSONArray("periods");
        JSONObject p = ps == null ? new JSONObject() : ps.optJSONObject(Math.min(ps.length() - 1, period(hour)));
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

    // ------------------------------------------------------------------ palette themes (§1.5)
    static KTheme paletteTheme(Context c, String id, boolean night) {
        boolean glassV = id.endsWith("_glass");
        String base = glassV ? id.substring(0, id.length() - 6) : id;
        if (base.equals("material")) base = "material_auto";
        boolean dark = night;
        if (base.endsWith("_light")) { dark = false; base = base.substring(0, base.length() - 6); }
        else if (base.endsWith("_dark")) { dark = true; base = base.substring(0, base.length() - 5); }
        KTheme t = new KTheme();
        t.ios = false;
        t.id = id;
        t.name = nameOf(c, id);
        t.dark = dark;
        if (base.equals("app_color") || base.equals("app_color_expressive")) {
            int seed = Palette.appSeed(c, KTheme.targetPackage);
            Palette p = seed != 0 ? Palette.fromSeed(seed) : Palette.system(c);
            if (base.equals("app_color")) appColor(t, p, dark); else expressive(t, p, dark);
        } else if (base.equals("material_expressive")) {
            expressive(t, Palette.system(c), dark);
        } else if (base.equals("dynamic")) {
            Palette p = Palette.system(c);
            if (dark) { t.bg = p.N(10); t.key = p.N(20); t.keyFn = p.NV(20); t.keyPressed = p.N(40); t.text = p.N(95); t.textFn = p.NV(90); t.accent = p.P(80); t.accentText = p.P(20); t.hint = p.NV(60); t.preview = p.N(30); t.previewText = p.N(99); t.toolbarIcon = p.NV(80); }
            else { t.bg = p.N(90); t.key = p.N(99); t.keyFn = p.S(90); t.keyPressed = p.N(80); t.text = p.N(10); t.textFn = p.S(20); t.accent = p.P(40); t.accentText = p.P(100); t.hint = p.NV(50); t.preview = p.N(99); t.previewText = p.N(10); t.toolbarIcon = p.NV(30); }
            t.radiusPct = -1;
        } else {
            // material_auto / material / material_soft / material_vivid (system accent 1/2/3)
            int a = base.contains("soft") ? 1 : base.contains("vivid") ? 2 : 0;
            Palette p = Palette.system(c);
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

    public static String nameOf(Context c, String id) {
        raw(c);
        JSONObject o = BY_ID.get(id);
        if (o != null) return o.optString("name", id);
        KTheme cu = custom(c, id);
        return cu != null ? cu.name : id;
    }

    // ------------------------------------------------------------------ night schedule (§2.7)
    public static boolean isNight(Context c) {
        if (Prefs.b(c, "theme_schedule_enabled", false)) {
            int s = Prefs.i(c, "theme_night_start", 1320), e = Prefs.i(c, "theme_night_end", 420);
            if (s < 0 || s >= 1440) s = 1320;
            if (e < 0 || e >= 1440) e = 420;
            Calendar k = Calendar.getInstance();
            int now = k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE);
            return s > e ? (now >= s || now < e) : (now >= s && now < e);
        }
        int m = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    // ------------------------------------------------------------------ current theme
    private static KTheme cached;
    private static String cachedKey;
    private static int prefsVersion;
    private static SharedPreferences.OnSharedPreferenceChangeListener listener;

    static synchronized void invalidate() { prefsVersion++; cached = null; }

    public static synchronized KTheme current(Context c) {
        if (listener == null) {
            listener = (sp, k) -> { synchronized (Themes.class) { prefsVersion++; } };
            Prefs.get(c).registerOnSharedPreferenceChangeListener(listener);
        }
        String id = Prefs.s(c, "theme", "ios");
        if (id == null || id.isEmpty() || !exists(c, id)) id = "ios";
        if (ly.emad.midad.app.Staging.isStaged(c)) { // app hook: unsaved (staged) settings never enter the shared cache
            final String sid = id;
            return ly.emad.midad.app.Staging.cached("theme|" + id + "|" + isNight(c) + "|" + prefsVersion, () -> { KTheme t = resolve(c, sid, AUTO); decorate(c, t); return t; });
        }
        boolean night = isNight(c);
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String k = id + "|" + night + "|" + (isTimeId(c, id) ? period(hour) : 0) + "|" + (id.startsWith("app_color") ? KTheme.targetPackage : "") + "|" + prefsVersion;
        if (cached != null && k.equals(cachedKey)) return cached;
        KTheme t = resolve(c, id, AUTO);
        decorate(c, t);
        cached = t;
        cachedKey = k;
        return t;
    }

    /** Applies the user's look prefs (shape, glass, image, fonts, press light) onto t. Used by the keyboard and by every preview. */
    public static void decorate(Context c, KTheme t) { decorate(c, t, true); }

    /** userImage = false for previews that must show the theme without the user's own picture. */
    public static void decorate(Context c, KTheme t, boolean userImage) {
        SharedPreferences p = Prefs.get(c);
        t.keyBorders = gb(p, "key_borders", true);
        t.roundCustom = gb(p, "key_round_custom", true);
        t.keyRound = gi(p, "key_round", 50);
        t.squircle = gb(p, "key_squircle", true);
        t.userOutline = gb(p, "key_outline", false);
        t.userOutlineW = gi(p, "key_outline_w", 1);
        t.user3d = gb(p, "key_3d", false);
        t.userDepth = gi(p, "key_depth", 2);
        t.transparency = gi(p, "key_transparency", 0);
        t.glassKeys = gb(p, "glass_keys", false);
        t.glassKeysEdge = gi(p, "glass_keys_edge", 0x99FFFFFF);
        t.glassKeysSheen = gi(p, "glass_keys_sheen", 0x38FFFFFF);
        t.glassBlur = gb(p, "glass_blur", true);
        t.glassTint = gi(p, "glass_tint", 14);
        t.seeThrough = Build.VERSION.SDK_INT >= 31 && gb(p, "blur_behind", false);
        t.behindBlur = gi(p, "behind_blur", 30);
        t.bgOpacity = gi(p, "bg_opacity", 55);
        t.behindKeyOpacity = gi(p, "behind_key_opacity", 100);
        t.userBgDim = gi(p, "bg_dim", 35);
        t.bgContrast = gb(p, "bg_contrast", true);
        t.pressLight = gi(p, "press_light", 0);
        t.pressSpread = gi(p, "press_spread", 2);
        t.pressStrength = gi(p, "press_strength", 70);
        t.pressAll = gb(p, "press_all", false);
        t.pressRainbow = gb(p, "press_rainbow", false);
        t.keyAura = gb(p, "key_aura", false);
        t.pressShapes = gi(p, "press_shapes", 0);
        // fonts
        boolean linked = gb(p, "font_linked", true);
        String ar = gs(p, "font_ar", "system"), la = linked ? ar : gs(p, "font_latin", "app");
        if (t.font != null) { ar = t.font; la = t.font; }
        t.arFont = Fonts.get(c, ar, false);
        t.enFont = Fonts.get(c, la, false);
        t.boldFont = Fonts.get(c, ar, true);
        // backgrounds
        t.bgBitmap = null; t.bgBlurred = null; t.userImage = false;
        if (t.bgImage != null) {
            if (t.bgImage.startsWith("gen:")) t.bgBitmap = Scenes.gen(t.bgImage);
            else if (t.bgImage.startsWith("file:")) t.bgBitmap = Img.load(t.bgImage.substring(5), 1280);
            if (t.bgBitmap != null && t.bgBlur > 0) t.bgBitmap = blurCached(t.bgBitmap, t.bgBlur);
        } else if (userImage && t.bgScene == 0 && gb(p, "bg_image", false)) {
            Bitmap b = Img.load(userBgFile(c).getPath(), 1280);
            if (b != null) {
                t.bgBitmap = b;
                t.userImage = true;
                if (t.glassBlur) t.bgBlurred = blurCached(b, 6);
                if (t.bgContrast) {
                    boolean light = Img.avgLum(b) > 0.45;
                    if (light) { t.key = t.keyBottom = 0xB3FFFFFF; t.keyFn = t.keyFnBottom = 0x80FFFFFF; t.text = t.textFn = 0xFF1C1C1E; t.hint = 0x991C1C1E; t.keyPressed = 0xE6FFFFFF; }
                    else { t.key = t.keyBottom = 0x40FFFFFF; t.keyFn = t.keyFnBottom = 0x2EFFFFFF; t.text = t.textFn = 0xFFFFFFFF; t.hint = 0xB3FFFFFF; t.keyPressed = 0x66FFFFFF; }
                    t.toolbarIcon = t.text;
                }
            }
        }
    }

    private static final Map<Bitmap, Bitmap> BLUR = new HashMap<>();
    private static synchronized Bitmap blurCached(Bitmap b, int radius) {
        Bitmap k = BLUR.get(b);
        if (k == null) {
            if (BLUR.size() > 6) BLUR.clear();
            k = Img.blur(b, 180, Math.max(1, radius / 2 + 2));
            BLUR.put(b, k);
        }
        return k;
    }

    public static File userBgFile(Context c) { return new File(c.getFilesDir(), "theme/kb_bg.jpg"); }

    static boolean gb(SharedPreferences p, String k, boolean d) { try { return p.getBoolean(k, d); } catch (ClassCastException e) { return d; } }
    static int gi(SharedPreferences p, String k, int d) { try { return p.getInt(k, d); } catch (ClassCastException e) { return d; } }
    static String gs(SharedPreferences p, String k, String d) { try { String s = p.getString(k, d); return s == null ? d : s; } catch (ClassCastException e) { return d; } }

    // ------------------------------------------------------------------ custom themes («ثيماتي»)
    private static List<KTheme> customs;

    public static synchronized List<KTheme> customs(Context c) {
        if (customs != null) return customs;
        customs = new ArrayList<>();
        try {
            File f = new File(c.getFilesDir(), "theme/custom_themes.json");
            if (f.exists()) {
                byte[] b;
                try (InputStream in = new java.io.FileInputStream(f)) { b = readAll(in); }
                JSONArray a = new JSONArray(new String(b, StandardCharsets.UTF_8));
                for (int i = 0; i < a.length(); i++) customs.add(KTheme.fromJson(a.getJSONObject(i)));
            }
        } catch (Exception ignored) { }
        return customs;
    }

    public static synchronized KTheme custom(Context c, String id) {
        if (id == null || !id.startsWith("custom_")) return null;
        for (KTheme t : customs(c)) if (t.id.equals(id)) { KTheme k = t.copy(); k.custom = true; return k; }
        return null;
    }

    public static synchronized void saveCustom(Context c, KTheme t) {
        if (!t.id.startsWith("custom_")) t.id = "custom_" + System.currentTimeMillis();
        t.custom = true;
        List<KTheme> l = customs(c);
        boolean found = false;
        for (int i = 0; i < l.size(); i++) if (l.get(i).id.equals(t.id)) { l.set(i, t.copy()); found = true; }
        if (!found) l.add(0, t.copy());
        writeCustoms(c);
        invalidate();
    }

    public static synchronized void deleteCustom(Context c, String id) {
        List<KTheme> l = customs(c);
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).id.equals(id)) {
            KTheme t = l.remove(i);
            if (t.bgImage != null && t.bgImage.startsWith("file:") && t.bgImage.contains("/theme/bg/")) new File(t.bgImage.substring(5)).delete();
        }
        writeCustoms(c);
        if (id.equals(Prefs.s(c, "theme", "ios"))) Prefs.put(c, "theme", "ios");
        invalidate();
    }

    private static void writeCustoms(Context c) {
        try {
            JSONArray a = new JSONArray();
            for (KTheme t : customs) a.put(t.toJson());
            File f = new File(c.getFilesDir(), "theme/custom_themes.json");
            File d = f.getParentFile();
            if (d != null) d.mkdirs();
            try (OutputStream out = new FileOutputStream(f)) { out.write(a.toString().getBytes(StandardCharsets.UTF_8)); }
        } catch (Exception ignored) { }
    }

    // ------------------------------------------------------------------ gallery categories (§1.10)
    public static final String[] CHIPS = {"الكل", "جديدة", "للبنات", "وردي", "بنفسجي", "أزرق", "أخضر", "تركواز", "أحمر", "برتقالي", "أصفر", "بني",
            "أبيض", "رمادي", "أسود", "حسب الوقت", "ماتيريال", "ملوّنة", "داكنة", "فاتحة", "متحركة", "زجاجية", "برو", "ثيماتي"};
    public static final int[] CHIP_DOTS = {0, 0, 0, 0xFFEC4899, 0xFF8B5CF6, 0xFF3B82F6, 0xFF22C55E, 0xFF14B8A6, 0xFFEF4444, 0xFFF97316, 0xFFEAB308, 0xFF8B5A2B,
            0xFFFFFFFF, 0xFF9CA3AF, 0xFF111111, 0, 0, 0, 0, 0, 0, 0, 0, 0};
    private static final Set<String> GIRLS = new java.util.HashSet<>(java.util.Arrays.asList("blush", "blush_day", "blush_night", "checker_pink",
            "crystal_rose", "aura_rose", "lavender", "marshmallow", "pastel_clouds", "rows_pastel"));

    public static Set<String> chips(KTheme t) {
        Set<String> s = new LinkedHashSet<>();
        s.add("الكل");
        if (t.id.startsWith("r_") || t.isNew) s.add("جديدة");
        if (GIRLS.contains(t.id) || "RIBBON".equals(t.contour) || "PLUSH".equals(t.contour) || "CAT_STICKER".equals(t.contour) || "PUPPY_COOKIE".equals(t.contour)) s.add("للبنات");
        List<Integer> cols = new ArrayList<>();
        cols.add(t.bg); cols.add(t.key); cols.add(t.keyBottom); cols.add(t.accent); cols.add(t.keyAlt);
        for (int v : t.rowKeys) cols.add(v);
        for (int v : cols) if (Col.a(v) > 0) s.add(Col.family(v));
        if (t.id.startsWith("time_")) s.add("حسب الوقت");
        if (t.id.equals("dynamic") || t.id.startsWith("material_") || t.id.startsWith("app_color")) s.add("ماتيريال");
        if (t.keyAlt != 0 || t.rowKeys.length > 0) s.add("ملوّنة");
        s.add(t.dark ? "داكنة" : "فاتحة");
        if (t.id.startsWith("live")) s.add("متحركة");
        if (t.glass || t.glassEdge != 0 || t.glassSheen != 0) s.add("زجاجية");
        if (t.isPro()) s.add("برو");
        if (t.id.startsWith("custom_")) s.add("ثيماتي");
        return s;
    }

    /** Arabic/Latin search normalisation (§1.10). */
    public static String norm(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (char ch : s.toLowerCase(Locale.ROOT).toCharArray()) {
            if ((ch >= 0x064B && ch <= 0x065F) || ch == 0x0670 || ch == 0x0640) continue;
            switch (ch) {
                case 'أ': case 'إ': case 'آ': case 'ٱ': ch = 'ا'; break;
                case 'ة': ch = 'ه'; break;
                case 'ى': case 'ئ': ch = 'ي'; break;
                case 'ؤ': ch = 'و'; break;
                case '_': ch = ' '; break;
            }
            b.append(ch);
        }
        return b.toString();
    }

    public static String haystack(KTheme t) {
        StringBuilder h = new StringBuilder();
        h.append(t.name).append(' ').append(t.id.replace('_', ' ')).append(' ').append(Shapes.name(t.contour)).append(' ');
        for (String s : chips(t)) h.append(s).append(' ');
        if (t.keyAlt != 0) h.append("مربعات مشكل ملون شطرنج checkered chess colorful ");
        if (t.rowKeys.length > 0) h.append("سطور مخطط ملون قوس قزح rows striped colorful rainbow ");
        if (chips(t).contains("للبنات")) h.append("للبنات بناتي girls cute ");
        h.append(t.dark ? "داكن ليلي غامق dark night " : "فاتح نهاري light day ");
        if (t.id.startsWith("time_")) h.append("وقت متغير صباح ظهر عصر مساء ليل time day changing ");
        if (t.id.equals("dynamic") || t.id.startsWith("material")) h.append("ماتيريال ماتريال متريال اندرويد خلفيه material you android wallpaper ");
        if (t.nightColors != null || t.isAuto()) h.append("نهار ليل تلقائي day night auto ");
        if (t.glass) h.append("زجاج زجاجي شفاف glass liquid ");
        if (t.glassEdge != 0 || t.glassSheen != 0) h.append("زجاج زجاجي كريستال لمعان لامع حواف glass crystal shine ");
        if (t.reflectedGradient) h.append("تدرج منعكس انعكاس حواف reflected reverse gradient reflective ");
        if (t.bgScene != 0) h.append("متحرك فيديو live video animated ");
        if (t.bgImage != null) h.append("صوره خلفيه image photo ");
        if (!t.keyPics.isEmpty()) h.append("صور على الازرار بنترست بنترستي ملصقات نجوم قلوب aesthetic pinterest collage stickers stars hearts key pictures ");
        if (t.ios) h.append("ايفون iphone ios apple ");
        if (t.sketch) h.append("قلم رصاص رسم مرسوم كرتون ورق sketch pencil drawn drawing hand doodle paper cartoon ");
        if (t.softHighlight != 0) h.append("وهج بروز بارز ظلال ظل مجسم raised relief soft shadow matte ");
        if (t.expressive) h.append("اكسبريسف اكسبرسف expressive material 3 m3 android 16 google pixel shapes morph ");
        if (t.id.startsWith("app_color")) h.append("لون التطبيق متغير app color adaptive match changing whatsapp telegram youtube ");
        if (t.isPro()) h.append("برو pro ");
        if (t.custom) h.append("ثيماتي mine ");
        return norm(h.toString());
    }

    public static boolean matches(KTheme t, String query) {
        String q = norm(query).trim();
        if (q.isEmpty()) return true;
        String h = haystack(t);
        for (String w : q.split("\\s+")) if (!h.contains(w)) return false;
        return true;
    }

    // ------------------------------------------------------------------ apply flow (§2.5)
    // ----------------------------------------------------------------- per-language sizes (lang_delete_gaps / lang_text_scales: "ar=15,en=10")
    /** Parses a "code=value,code=value" map pref. */
    public static java.util.Map<String, Integer> langMap(Context c, String key) {
        java.util.Map<String, Integer> m = new java.util.LinkedHashMap<>();
        String s = Prefs.s(c, key, "");
        if (s == null || s.isEmpty()) return m;
        for (String part : s.split(",")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            try { m.put(part.substring(0, eq).trim(), Integer.parseInt(part.substring(eq + 1).trim())); } catch (NumberFormatException ignored) { }
        }
        return m;
    }

    public static void putLang(Context c, String key, String lang, int v) {
        java.util.Map<String, Integer> m = langMap(c, key);
        m.put(lang, v);
        StringBuilder b = new StringBuilder();
        for (java.util.Map.Entry<String, Integer> e : m.entrySet()) { if (b.length() > 0) b.append(','); b.append(e.getKey()).append('=').append(e.getValue()); }
        Prefs.put(c, key, b.toString());
    }

    /** Delete key gap (0..50 %) for a language: «مسافة خاصة لكل لغة» or the shared delete_gap. */
    public static int deleteGap(Context c, String lang) {
        int def = Prefs.i(c, "delete_gap", 15);
        if (!Prefs.b(c, "lang_delete_gap", false) || lang == null) return def;
        Integer v = langMap(c, "lang_delete_gaps").get(lang);
        return v == null ? def : Math.max(0, Math.min(50, v));
    }

    /** Letter size (60..170 %) for a language: «حجم خاص لكل لغة» or the shared size (def). */
    public static int textScale(Context c, String lang, int def) {
        if (!Prefs.b(c, "lang_text_scale", false) || lang == null) return def;
        Integer v = langMap(c, "lang_text_scales").get(lang);
        return v == null ? def : Math.max(60, Math.min(170, v));
    }

    public static final String[] CUSTOMISATION_KEYS = {"key_borders", "key_round_custom", "key_round", "key_squircle", "key_outline", "key_outline_w",
            "key_3d", "key_depth", "key_transparency", "glass_keys", "glass_keys_edge", "glass_keys_sheen", "key_gap_x", "small_delete", "delete_gap",
            "lang_delete_gap", "height", "landscape_height", "key_row_gap", "key_top_gap", "key_bottom_gap", "side_padding", "kb_corners", "big_letters",
            "press_light", "key_aura", "press_all", "press_spread", "press_strength", "press_rainbow", "press_shapes", "press_motion", "glass_blur",
            "glass_tint", "behind_glass", "blur_behind", "behind_blur", "bg_opacity", "behind_key_opacity", "text_scale"};

    /** Applies theme t. parts: 1 colours, 2 layout, 4 customisation. */
    public static void apply(Context c, KTheme t, int parts) {
        History.beforeChange(c);
        SharedPreferences.Editor e = Prefs.get(c).edit();
        if ((parts & 1) != 0) {
            e.putString("theme", t.id);
            e.putBoolean("key_borders", true);
            e.putBoolean("key_3d", false);
            String seen = Prefs.s(c, "seen_new_themes", "");
            if (!(("," + seen + ",").contains("," + t.id + ","))) e.putString("seen_new_themes", seen.isEmpty() ? t.id : seen + "," + t.id);
            if (t.symbolHints) e.putBoolean("symbol_hints", true);
        }
        if ((parts & 2) != 0) {
            e.remove("lang_layouts");
            e.remove("lang_layouts_landscape");
            e.remove("key_design");
            e.putBoolean("ios_layout", t.iosLayout);
            if (t.design != null) e.putString("theme_design", t.design); else e.remove("theme_design");
        }
        if ((parts & 4) != 0) {
            for (String k : CUSTOMISATION_KEYS) e.remove(k);
            if (t.ios) {
                e.putString("font_ar", "ayman");
                e.putString("font_latin", "ayman");
                if (Build.VERSION.SDK_INT >= 31) e.putBoolean("blur_behind", true);
            }
        }
        if (t.spreadLight && (parts & 5) != 0) {
            if (Prefs.i(c, "press_light", 0) == 0 || (parts & 4) != 0) e.putInt("press_light", 3);
            e.putBoolean("key_aura", true);
        }
        e.putLong("theme_edited", System.currentTimeMillis());
        e.putInt("apply_parts", parts);
        e.apply();
        invalidate();
    }

    // ------------------------------------------------------------------ .kbtheme files and text links
    public static String toFileJson(Context c, KTheme t) {
        try {
            JSONObject o = t.toJson();
            o.put("format", "midad-kbtheme");
            o.put("version", 1);
            if (t.bgImage != null && t.bgImage.startsWith("file:")) {
                File f = new File(t.bgImage.substring(5));
                if (f.exists() && f.length() < 3_000_000) {
                    byte[] b;
                    try (InputStream in = new java.io.FileInputStream(f)) { b = readAll(in); }
                    o.put("bgImageData", android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP));
                }
                o.remove("bgImage");
            }
            return o.toString(1);
        } catch (Exception e) { return "{}"; }
    }

    /** Parses a .kbtheme JSON (ours) into a new custom theme (saved). Returns null if it is not a theme. */
    public static KTheme fromFileJson(Context c, String json) {
        try {
            JSONObject o = new JSONObject(json.trim());
            if (!o.has("background") || !o.has("key")) return null;
            KTheme t = KTheme.fromJson(o);
            t.id = "custom_" + System.currentTimeMillis();
            t.hidden = false; t.autoDay = null; t.autoNight = null;
            if (t.bgImage != null && !t.bgImage.startsWith("gen:")) t.bgImage = null;
            String data = o.optString("bgImageData", null);
            if (data != null && !data.isEmpty()) {
                File f = new File(c.getFilesDir(), "theme/bg/" + t.id + ".jpg");
                File d = f.getParentFile();
                if (d != null) d.mkdirs();
                try (OutputStream out = new FileOutputStream(f)) { out.write(android.util.Base64.decode(data, 0)); }
                t.bgImage = "file:" + f.getPath();
            }
            if (t.name == null || t.name.isEmpty()) t.name = "ثيم مستورد";
            saveCustom(c, t);
            return t;
        } catch (Exception e) { return null; }
    }

    public static final String LINK_PREFIX = "midad-theme:";

    /** A self-contained text link (no server): prefix + base64 of the theme JSON without picture. */
    public static String toLink(KTheme t) {
        JSONObject o = t.toJson();
        o.remove("bgImage");
        byte[] b = o.toString().getBytes(StandardCharsets.UTF_8);
        return LINK_PREFIX + android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP | android.util.Base64.URL_SAFE);
    }

    public static KTheme fromLink(Context c, String link) {
        if (link == null) return null;
        String s = link.trim();
        int i = s.indexOf(LINK_PREFIX);
        if (i < 0) return null;
        s = s.substring(i + LINK_PREFIX.length()).split("\\s")[0];
        try {
            String json = new String(android.util.Base64.decode(s, android.util.Base64.NO_WRAP | android.util.Base64.URL_SAFE), StandardCharsets.UTF_8);
            return fromFileJson(c, json);
        } catch (Exception e) { return null; }
    }

    static Map<String, Object> dummy() { return new HashMap<>(); }
}
