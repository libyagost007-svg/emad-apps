package ly.emad.midad.theme;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.os.Build;

import java.util.HashMap;
import java.util.Map;

/** Android side of {@link Palette}: the wallpaper (Material You) palette and an installed app's brand colour. */
final class SystemPalette {
    private SystemPalette() { }

    /** Wallpaper palette on Android 12+, else generated from #6750A4. */
    private static Palette sysCache;
    private static long sysAt;

    static synchronized Palette system(Context c) {
        long now = android.os.SystemClock.uptimeMillis();
        if (sysCache != null && now - sysAt < 3000) return sysCache;
        sysCache = systemNow(c);
        sysAt = now;
        return sysCache;
    }

    private static Palette systemNow(Context c) {
        if (Build.VERSION.SDK_INT < 31) return Palette.fromSeed(0xFF6750A4);
        try {
            Resources r = c.getResources();
            int[][] ids = sysIds();
            int[][] v = new int[5][13];
            for (int i = 0; i < 5; i++) for (int j = 0; j < 13; j++) v[i][j] = r.getColor(ids[i][j], null);
            Palette p = new Palette(v);
            double[] l = Palette.lch(v[0][6]);
            p.setPrimary(l[2], Math.max(36, l[1]));
            return p;
        } catch (Throwable e) { return Palette.fromSeed(0xFF6750A4); }
    }

    @SuppressWarnings("InlinedApi")
    private static int[][] sysIds() {
        return new int[][]{
                {android.R.color.system_accent1_0, android.R.color.system_accent1_10, android.R.color.system_accent1_50, android.R.color.system_accent1_100,
                        android.R.color.system_accent1_200, android.R.color.system_accent1_300, android.R.color.system_accent1_400, android.R.color.system_accent1_500,
                        android.R.color.system_accent1_600, android.R.color.system_accent1_700, android.R.color.system_accent1_800, android.R.color.system_accent1_900,
                        android.R.color.system_accent1_1000},
                {android.R.color.system_accent2_0, android.R.color.system_accent2_10, android.R.color.system_accent2_50, android.R.color.system_accent2_100,
                        android.R.color.system_accent2_200, android.R.color.system_accent2_300, android.R.color.system_accent2_400, android.R.color.system_accent2_500,
                        android.R.color.system_accent2_600, android.R.color.system_accent2_700, android.R.color.system_accent2_800, android.R.color.system_accent2_900,
                        android.R.color.system_accent2_1000},
                {android.R.color.system_accent3_0, android.R.color.system_accent3_10, android.R.color.system_accent3_50, android.R.color.system_accent3_100,
                        android.R.color.system_accent3_200, android.R.color.system_accent3_300, android.R.color.system_accent3_400, android.R.color.system_accent3_500,
                        android.R.color.system_accent3_600, android.R.color.system_accent3_700, android.R.color.system_accent3_800, android.R.color.system_accent3_900,
                        android.R.color.system_accent3_1000},
                {android.R.color.system_neutral1_0, android.R.color.system_neutral1_10, android.R.color.system_neutral1_50, android.R.color.system_neutral1_100,
                        android.R.color.system_neutral1_200, android.R.color.system_neutral1_300, android.R.color.system_neutral1_400, android.R.color.system_neutral1_500,
                        android.R.color.system_neutral1_600, android.R.color.system_neutral1_700, android.R.color.system_neutral1_800, android.R.color.system_neutral1_900,
                        android.R.color.system_neutral1_1000},
                {android.R.color.system_neutral2_0, android.R.color.system_neutral2_10, android.R.color.system_neutral2_50, android.R.color.system_neutral2_100,
                        android.R.color.system_neutral2_200, android.R.color.system_neutral2_300, android.R.color.system_neutral2_400, android.R.color.system_neutral2_500,
                        android.R.color.system_neutral2_600, android.R.color.system_neutral2_700, android.R.color.system_neutral2_800, android.R.color.system_neutral2_900,
                        android.R.color.system_neutral2_1000}};
    }

    // ---------- target app brand colour ----------
    private static final Map<String, Integer> APP_SEED = new HashMap<>();

    /** Brand colour of an installed app (its theme colorPrimary, else colorAccent / statusBarColor); 0 when unknown. */
    static synchronized int appSeed(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return 0;
        Integer v = APP_SEED.get(pkg);
        if (v != null) return v;
        int col = 0;
        try {
            Context o = c.createPackageContext(pkg, Context.CONTEXT_IGNORE_SECURITY);
            ApplicationInfo ai = c.getPackageManager().getApplicationInfo(pkg, 0);
            if (ai.theme != 0) {
                o.setTheme(ai.theme);
                TypedArray a = o.getTheme().obtainStyledAttributes(new int[]{android.R.attr.colorPrimary, android.R.attr.colorAccent, android.R.attr.statusBarColor});
                for (int i = 0; i < 3 && col == 0; i++) {
                    int x = a.getColor(i, 0);
                    double[] l = Palette.lch(x);
                    if (Col.a(x) > 200 && l[1] > 12) col = x | 0xFF000000;
                }
                a.recycle();
            }
        } catch (Throwable ignored) { }
        APP_SEED.put(pkg, col);
        return col;
    }
}
