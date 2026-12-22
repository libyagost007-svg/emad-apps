package ly.emad.midad.theme;

import android.graphics.Color;

/** Small colour helpers (ARGB ints). */
public final class Col {
    private Col() { }
    public static int a(int c) { return c >>> 24; }
    public static int alpha(int c, float f) { int a = Math.round(a(c) * Math.max(0f, Math.min(1f, f))); return (c & 0xFFFFFF) | (a << 24); }
    public static int withA(int c, int a) { return (c & 0xFFFFFF) | (Math.max(0, Math.min(255, a)) << 24); }
    public static int mix(int c1, int c2, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int a = Math.round(a(c1) + (a(c2) - a(c1)) * t);
        int r = Math.round(((c1 >> 16) & 255) + (((c2 >> 16) & 255) - ((c1 >> 16) & 255)) * t);
        int g = Math.round(((c1 >> 8) & 255) + (((c2 >> 8) & 255) - ((c1 >> 8) & 255)) * t);
        int b = Math.round((c1 & 255) + ((c2 & 255) - (c1 & 255)) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
    /** Mix the colour part only, keep c1's alpha. */
    public static int mixRgb(int c1, int c2, float t) { return withA(mix(c1, c2 | 0xFF000000, t), a(c1)); }
    public static int lighten(int c, float f) { return mixRgb(c, 0xFFFFFFFF, f); }
    public static int darken(int c, float f) { return mixRgb(c, 0xFF000000, f); }
    private static double lin(int v) { double x = v / 255.0; return x <= 0.04045 ? x / 12.92 : Math.pow((x + 0.055) / 1.055, 2.4); }
    public static double lum(int c) { return 0.2126 * lin((c >> 16) & 255) + 0.7152 * lin((c >> 8) & 255) + 0.0722 * lin(c & 255); }
    /** Colour drawn over bg (alpha composited). */
    public static int over(int top, int bg) { return withA(mix(bg | 0xFF000000, top | 0xFF000000, a(top) / 255f), 255); }
    public static int contrastText(int bg) { return lum(bg) > 0.45 ? 0xFF1C1C1E : 0xFFFFFFFF; }
    public static int hsv(float h, float s, float v) { return Color.HSVToColor(new float[]{((h % 360) + 360) % 360, s, v}); }
    public static String hex(int c) { return String.format("#%08X", c); }
    public static int parse(Object o, int def) {
        if (o == null) return def;
        if (o instanceof Number) return ((Number) o).intValue();
        String s = o.toString().trim();
        if (s.isEmpty() || s.equals("null")) return def;
        try {
            if (s.startsWith("#")) {
                long v = Long.parseLong(s.substring(1), 16);
                if (s.length() == 7) v |= 0xFF000000L;
                return (int) v;
            }
            return (int) Long.parseLong(s);
        } catch (Exception e) { return def; }
    }
    /** Colour family used by the gallery chips (spec §1.10). */
    public static String family(int c) {
        float[] hsv = new float[3];
        Color.colorToHSV(c | 0xFF000000, hsv);
        double L = lum(c);
        if (hsv[1] < 0.18f) return L < 0.06 ? "أسود" : (L > 0.75 ? "أبيض" : "رمادي");
        float h = hsv[0];
        if (h < 15 || h >= 345) return "أحمر";
        if (h < 45) return L < 0.2 ? "بني" : "برتقالي";
        if (h < 70) return "أصفر";
        if (h < 165) return "أخضر";
        if (h < 200) return "تركواز";
        if (h < 250) return "أزرق";
        if (h < 290) return "بنفسجي";
        return "وردي";
    }
}
