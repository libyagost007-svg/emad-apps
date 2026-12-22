package ly.emad.midad.theme;

/** Tonal palettes for the Material / app-colour / expressive themes. Tones are built in CIE LCh (our approximation
 *  of Material tones); {@link SystemPalette} gives the wallpaper palette on Android 12+. Pure Java (JVM-tested). */
public final class Palette {
    /** Key palettes: 0 primary, 1 secondary, 2 tertiary, 3 neutral, 4 neutral-variant. */
    private final double[] hue = new double[5], chroma = new double[5];
    private final int[][] sys;   // system shades [palette][13] or null
    private static final int[] SHADES = {0, 10, 50, 100, 200, 300, 400, 500, 600, 700, 800, 900, 1000};

    Palette(int[][] sys) { this.sys = sys; }

    void setPrimary(double h, double c) { hue[0] = h; chroma[0] = c; }

    public static Palette fromSeed(int seed) {
        double[] lch = lch(seed);
        Palette p = new Palette(null);
        p.hue[0] = lch[2]; p.chroma[0] = Math.max(36, Math.min(64, lch[1]));
        p.hue[1] = lch[2]; p.chroma[1] = 16;
        p.hue[2] = (lch[2] + 60) % 360; p.chroma[2] = 24;
        p.hue[3] = lch[2]; p.chroma[3] = 6;
        p.hue[4] = lch[2]; p.chroma[4] = 8;
        return p;
    }

    /** Colour of palette pal (0 P, 1 S, 2 T, 3 N, 4 NV) at tone 0..100. */
    public int tone(int pal, int t) {
        if (sys != null) {
            int shade = t >= 100 ? 0 : t == 99 ? 10 : t == 95 ? 50 : (100 - t) * 10;
            for (int j = 0; j < SHADES.length; j++) if (SHADES[j] == shade) return sys[pal][j];
            // between system shades: interpolate
            for (int j = 0; j < SHADES.length - 1; j++)
                if (shade > SHADES[j] && shade < SHADES[j + 1])
                    return Col.mix(sys[pal][j], sys[pal][j + 1], (shade - SHADES[j]) / (float) (SHADES[j + 1] - SHADES[j]));
        }
        return fromLch(t, chroma[pal], hue[pal]);
    }
    public int P(int t) { return tone(0, t); }
    public int S(int t) { return tone(1, t); }
    public int T(int t) { return tone(2, t); }
    public int N(int t) { return tone(3, t); }
    public int NV(int t) { return tone(4, t); }

    // ---------- colour science (CIE Lab, D65) ----------
    private static double toLin(int v) { double x = v / 255.0; return x <= 0.04045 ? x / 12.92 : Math.pow((x + 0.055) / 1.055, 2.4); }
    private static double fromLin(double x) { return x <= 0.0031308 ? 12.92 * x : 1.055 * Math.pow(x, 1 / 2.4) - 0.055; }
    private static double f(double t) { return t > 216.0 / 24389 ? Math.cbrt(t) : (24389.0 / 27 * t + 16) / 116; }
    private static double fi(double t) { double t3 = t * t * t; return t3 > 216.0 / 24389 ? t3 : (116 * t - 16) / (24389.0 / 27); }

    public static double[] lch(int c) {
        double r = toLin((c >> 16) & 255), g = toLin((c >> 8) & 255), b = toLin(c & 255);
        double x = (0.4124 * r + 0.3576 * g + 0.1805 * b) / 0.95047, y = 0.2126 * r + 0.7152 * g + 0.0722 * b, z = (0.0193 * r + 0.1192 * g + 0.9505 * b) / 1.08883;
        double L = 116 * f(y) - 16, A = 500 * (f(x) - f(y)), B = 200 * (f(y) - f(z));
        double C = Math.hypot(A, B), H = Math.toDegrees(Math.atan2(B, A));
        if (H < 0) H += 360;
        return new double[]{L, C, H};
    }

    public static int fromLch(double L, double C, double H) {
        if (L <= 0) return 0xFF000000;
        if (L >= 100) return 0xFFFFFFFF;
        double lo = 0, hi = C;
        int best = rgb(L, 0, H, null);
        if (inGamut(L, C, H)) return rgb(L, C, H, null);
        for (int i = 0; i < 18; i++) {
            double mid = (lo + hi) / 2;
            if (inGamut(L, mid, H)) { lo = mid; best = rgb(L, mid, H, null); } else hi = mid;
        }
        return best;
    }

    private static boolean inGamut(double L, double C, double H) {
        double[] v = new double[3]; // local: palettes are also built on the preview worker thread
        rgb(L, C, H, v);
        return v[0] >= -0.0005 && v[0] <= 1.0005 && v[1] >= -0.0005 && v[1] <= 1.0005 && v[2] >= -0.0005 && v[2] <= 1.0005;
    }

    private static int rgb(double L, double C, double H, double[] out) {
        double a = C * Math.cos(Math.toRadians(H)), b = C * Math.sin(Math.toRadians(H));
        double fy = (L + 16) / 116, fx = fy + a / 500, fz = fy - b / 200;
        double x = fi(fx) * 0.95047, y = L > 8 ? fy * fy * fy : L / (24389.0 / 27), z = fi(fz) * 1.08883;
        double r = 3.2406 * x - 1.5372 * y - 0.4986 * z, g = -0.9689 * x + 1.8758 * y + 0.0415 * z, bl = 0.0557 * x - 0.2040 * y + 1.0570 * z;
        double R = fromLin(r), G = fromLin(g), B = fromLin(bl);
        if (out != null) { out[0] = R; out[1] = G; out[2] = B; return 0; }
        return 0xFF000000 | (clamp(R) << 16) | (clamp(G) << 8) | clamp(B);
    }
    private static int clamp(double v) { return (int) Math.round(Math.max(0, Math.min(1, v)) * 255); }

}
