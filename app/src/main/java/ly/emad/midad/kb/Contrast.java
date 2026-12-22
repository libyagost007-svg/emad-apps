package ly.emad.midad.kb;

/** WCAG contrast helpers (suggestion_contrast). Owner: kb. */
final class Contrast {
    private Contrast() { }

    static double lum(int c) {
        double r = ch((c >> 16) & 255), g = ch((c >> 8) & 255), b = ch(c & 255);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double ch(int v) { double s = v / 255.0; return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4); }

    static double ratio(int a, int b) { double la = lum(a), lb = lum(b); return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05); }

    /** Mixes fg toward black or white until it reaches the ratio against bg. */
    static int ensure(int fg, int bg, double target) {
        if (ratio(fg, bg) >= target) return fg;
        int toward = lum(bg) > 0.4 ? 0xFF000000 : 0xFFFFFFFF;
        for (int i = 1; i <= 20; i++) {
            int m = KeyView.mix(fg, toward, i / 20f);
            if (ratio(m, bg) >= target) return m;
        }
        return toward;
    }
}
