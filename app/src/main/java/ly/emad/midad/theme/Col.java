package ly.emad.midad.theme;

/** Colour helpers on ARGB ints. Pure Java (no Android calls): the JVM tests use it. */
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
    /** Relative luminance (WCAG) of the colour part. */
    public static double lum(int c) { return 0.2126 * lin((c >> 16) & 255) + 0.7152 * lin((c >> 8) & 255) + 0.0722 * lin(c & 255); }

    /** Colour top drawn over an opaque bg (alpha composited); the result is opaque. */
    public static int over(int top, int bg) { return withA(mix(bg | 0xFF000000, top | 0xFF000000, a(top) / 255f), 255); }

    /** WCAG contrast ratio of two colours (alpha ignored: composite first with {@link #over}). 1..21. */
    public static double contrast(int c1, int c2) {
        double l1 = lum(c1), l2 = lum(c2);
        return (Math.max(l1, l2) + 0.05) / (Math.min(l1, l2) + 0.05);
    }

    /** Dark or white text for a background. */
    public static int contrastText(int bg) { return lum(bg) > 0.4 ? 0xFF1C1C1E : 0xFFFFFFFF; }

    /**
     * Text colour fg made readable on the opaque colour bg: unchanged when the contrast is already at least min; otherwise moved
     * toward black or white (whichever gives more contrast) just far enough to reach min (the corrected colour is opaque).
     */
    public static int readable(int fg, int bg, double min) {
        bg |= 0xFF000000;
        int opaque = over(fg, bg);
        if (contrast(opaque, bg) >= min) return fg;
        int end = contrast(0xFF000000, bg) >= contrast(0xFFFFFFFF, bg) ? 0xFF000000 : 0xFFFFFFFF;
        int base = fg | 0xFF000000;
        float lo = 0f, hi = 1f;
        for (int i = 0; i < 16; i++) {
            float m = (lo + hi) / 2f;
            if (contrast(mix(base, end, m), bg) >= min) hi = m; else lo = m;
        }
        return withA(mix(base, end, hi), 255);
    }

    /** HSV (h in degrees, s and v 0..1) to an opaque colour; pure Java. */
    public static int hsv(float h, float s, float v) {
        h = ((h % 360f) + 360f) % 360f;
        float c = v * s, x = c * (1 - Math.abs((h / 60f) % 2 - 1)), m = v - c;
        float r, g, b;
        if (h < 60) { r = c; g = x; b = 0; } else if (h < 120) { r = x; g = c; b = 0; } else if (h < 180) { r = 0; g = c; b = x; }
        else if (h < 240) { r = 0; g = x; b = c; } else if (h < 300) { r = x; g = 0; b = c; } else { r = c; g = 0; b = x; }
        return 0xFF000000 | (Math.round((r + m) * 255) << 16) | (Math.round((g + m) * 255) << 8) | Math.round((b + m) * 255);
    }

    public static String hex(int c) { return String.format("#%08X", c); }

    /** "#RRGGBB", "#AARRGGBB", a number, or def. */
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
}
