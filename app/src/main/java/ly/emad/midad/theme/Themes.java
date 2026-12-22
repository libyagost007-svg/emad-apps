package ly.emad.midad.theme;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;
import android.view.View;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** The built-in keyboard themes (all the themes of 2.x, assets/themes/builtin.json) for the app and the keyboard.
 *  Setting {@code Prefs.THEME} ("theme"): a theme id from {@link #list}, or "" = the default «مِداد» look (no theme).
 *  Themes are loaded lazily (the JSON is read on the first call) and resolved for this moment: automatic themes give their
 *  day or night member (phone's dark mode), «حسب الوقت» themes the period of the day, Material themes the wallpaper colours,
 *  «لون التطبيق» themes the colour of the app being typed in. */
public final class Themes {
    private Themes() { }

    private static List<JSONObject> raw;
    private static Map<String, JSONObject> byId;
    private static List<ThemeEntry> entries;

    private static synchronized void ensure(Context c) {
        if (raw != null) return;
        List<JSONObject> l;
        try (InputStream in = c.getApplicationContext().getAssets().open("themes/builtin.json")) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            l = ThemeBook.parse(new String(bo.toByteArray(), StandardCharsets.UTF_8));
        } catch (Exception e) {
            l = new ArrayList<>();
        }
        byId = ThemeBook.index(l);
        raw = l;
    }

    /** Every built-in theme in gallery order: id, Arabic name, category (hidden day/night members left out; the Material You
     *  themes that need Android 12 colours only on Android 12+). */
    public static synchronized List<ThemeEntry> list(Context c) {
        ensure(c);
        if (entries != null) return entries;
        List<ThemeEntry> out = new ArrayList<>();
        for (JSONObject o : raw) {
            String id = o.optString("id");
            if (id.isEmpty() || o.optBoolean("hidden")) continue;
            if (ThemeBook.systemOnly(id) && Build.VERSION.SDK_INT < 31) continue;
            out.add(ThemeBook.entry(byId, o));
        }
        entries = Collections.unmodifiableList(out);
        return entries;
    }

    /** Gallery categories in display order. */
    public static String[] categories() { return ThemeBook.CATEGORIES.clone(); }

    /** A small premium card drawing of the theme (a mini keyboard on the theme's background; automatic themes show a day half
     *  and a night half) for a gallery grid. Width comes from the parent, height = width / 1.3; it is drawn on a background
     *  thread into a cached bitmap (a soft placeholder shows until then). {@code setSelected(true)} draws a gold outline. */
    public static View preview(Context c, String id) { return new ThemePreview(c, id); }

    /** True when id names a built-in theme. */
    public static boolean exists(Context c, String id) { ensure(c); return id != null && byId.containsKey(id); }

    /** Arabic name of a theme ("" when unknown). */
    public static String name(Context c, String id) {
        ensure(c);
        JSONObject o = id == null ? null : byId.get(id);
        return o == null ? "" : o.optString("name", id);
    }

    /** True for themes that follow the phone's day/night. */
    public static boolean isAutoId(Context c, String id) { ensure(c); JSONObject o = id == null ? null : byId.get(id); return o != null && ThemeBook.isAuto(o); }

    // ================================================================== resolving for now
    /** Night by the phone's dark mode (3.0 has no theme schedule). */
    public static boolean isNight(Context c) {
        int m = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    /** Package of the app being typed in («لون التطبيق» themes); the keyboard sets it when a field starts. */
    public static volatile String targetPackage;

    /** The theme resolved for this moment, or null when id is "" or unknown (= the default «مِداد» look). */
    public static KTheme resolve(Context c, String id) {
        if (id == null || id.isEmpty() || !exists(c, id)) return null;
        return resolveFor(c, id, isNight(c));
    }

    /** Like {@link #resolve} for day (night = false) or night. */
    public static KTheme resolveFor(Context c, String id, boolean night) {
        if (id == null || id.isEmpty() || !exists(c, id)) return null;
        return ThemeBook.build(byId, id, night, Calendar.getInstance().get(Calendar.HOUR_OF_DAY), palettes(c.getApplicationContext()));
    }

    private static ThemeBook.Palettes palettes(Context app) {
        return new ThemeBook.Palettes() {
            @Override public Palette system() { return SystemPalette.system(app); }
            @Override public Palette app() {
                int seed = SystemPalette.appSeed(app, targetPackage);
                return seed != 0 ? Palette.fromSeed(seed) : SystemPalette.system(app);
            }
        };
    }

    /** What makes resolve() give another result: id, day/night, period of the day, app («لون التطبيق»). */
    public static String stateKey(Context c, String id) {
        if (id == null || id.isEmpty()) return "";
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return id + "|" + isNight(c) + "|" + ThemeBook.period(hour) + "|" + (id.startsWith("app_color") ? targetPackage : "");
    }
}
