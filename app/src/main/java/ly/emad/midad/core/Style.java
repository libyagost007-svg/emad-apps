package ly.emad.midad.core;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Typeface;
import android.graphics.fonts.Font;
import android.graphics.fonts.FontFamily;
import android.graphics.fonts.FontStyle;

import java.util.HashMap;
import java.util.Map;

/** مِداد's colour and font (3.1.1, his asks «نبيك ديما تعتمد اللون الأزرق … نفس اللي في آيفون» and «خط ايفون القديم ios 7 وضيف خط
 *  اريل وتجوال»). One accent for the settings app and the keyboard's own look; one font for both. Themes keep their own colours. */
public final class Style {
    private Style() { }

    /** Accent choices: hex, name. The first in {@link #DEFAULT_ACCENT}. */
    public static final String[][] BLUES = {
            {"0A84FF", "أزرق آيفون (غامق)"}, {"007AFF", "أزرق آيفون (فاتح)"}, {"3478F6", "أزرق لوحة المفاتيح"}, {"409CFF", "أفتح قليلًا"}};
    public static final String DEFAULT_ACCENT = "0A84FF";

    /** Font choices: id, name. */
    public static final String[][] FONTS = {{"ios", "آيفون القديم"}, {"arial", "آريل"}, {"tajawal", "تجوال"}, {"phone", "خط الهاتف"}};
    public static final String DEFAULT_FONT = "ios";

    public static int accent(Prefs.Src s) { return parse(s == null ? DEFAULT_ACCENT : s.s(Prefs.ACCENT, DEFAULT_ACCENT)); }

    public static int parse(String hex) {
        for (String[] b : BLUES) if (b[0].equalsIgnoreCase(hex)) return 0xFF000000 | Integer.parseInt(b[0], 16);
        return 0xFF000000 | Integer.parseInt(DEFAULT_ACCENT, 16);
    }

    public static String fontId(Prefs.Src s) {
        String id = s == null ? DEFAULT_FONT : s.s(Prefs.FONT, DEFAULT_FONT);
        for (String[] f : FONTS) if (f[0].equals(id)) return id;
        return DEFAULT_FONT;
    }

    /** Files per font: {Latin family files by weight, Arabic family files by weight}; null = none. */
    private static String[][] files(String id) {
        switch (id) {
            case "ios": return new String[][]{{"arimo_400:400", "arimo_600:600"}, {"nsa_300:300", "nsa_400:400", "nsa_600:600"}};
            case "arial": return new String[][]{{"arimo_400:400", "arimo_600:600"}, {"naskh_400:400", "naskh_600:600"}};
            case "tajawal": return new String[][]{{"tajawal_400:400", "tajawal_500:500", "tajawal_700:700"}};
            default: return null;
        }
    }

    /** True for the bundled fonts: lines keep the Latin face's height (see Ui.fontTree). */
    public static boolean compact(String id) { return files(id) != null; }

    /** iOS 7 drew thin letters: the old-iPhone font asks one step lighter for plain text. */
    private static int weightFor(String id, int w) { return "ios".equals(id) && w <= 400 ? Math.min(w, 300) : w; }

    private static final Map<String, Typeface> cache = new HashMap<>();

    /** The typeface for id at weight (100..900); the phone's own for «خط التليفون» or when the files can't be read. Letters a
     *  font lacks (emoji, rare symbols) fall back to the phone's fonts, never an empty box. */
    public static synchronized Typeface typeface(Context c, String id, int weight) {
        String key = id + "/" + weight;
        Typeface t = cache.get(key);
        if (t != null) return t;
        String[][] fam = files(id);
        if (fam != null) {
            try {
                AssetManager am = c.getApplicationContext().getAssets();
                Typeface.CustomFallbackBuilder b = null;
                for (String[] files : fam) {
                    FontFamily.Builder fb = null;
                    for (String f : files) {
                        String[] p = f.split(":");
                        Font font = new Font.Builder(am, "fonts/" + p[0] + ".ttf").setWeight(Integer.parseInt(p[1])).build();
                        if (fb == null) fb = new FontFamily.Builder(font); else fb.addFont(font);
                    }
                    if (b == null) b = new Typeface.CustomFallbackBuilder(fb.build()); else b.addCustomFallback(fb.build());
                }
                t = b.setSystemFallback("sans-serif").setStyle(new FontStyle(weightFor(id, weight), FontStyle.FONT_SLANT_UPRIGHT)).build();
            } catch (Throwable e) { t = null; }
        }
        // «خط التليفون»: the very same faces 3.1 drew with (Paint's default), not a rebuilt copy
        if (t == null) t = weight >= 600 ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
        cache.put(key, t);
        return t;
    }

    /** Puts plain/bold on every text inside v (bold where the text asked for 600+). Text with no letter or digit (emoji tabs,
     *  icons) keeps its own font, so a chosen emoji style still draws. */
    public static void fontTree(android.view.View v, Typeface plain, Typeface bold) {
        if (v instanceof android.widget.TextView) {
            android.widget.TextView t = (android.widget.TextView) v;
            if (hasLetter(t.getText())) {
                Typeface cur = t.getTypeface();
                boolean b = cur != null && (cur.getWeight() >= 600 || cur.isBold());
                Typeface want = b ? bold : plain;
                if (cur != want) {
                    t.setTypeface(want);
                    t.setFallbackLineSpacing(want == Typeface.DEFAULT || want == Typeface.DEFAULT_BOLD);
                }
            }
        }
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) fontTree(g.getChildAt(i), plain, bold);
        }
    }

    /** The keyboard's panels: the phone's own font at each text's weight, as 3.1 drew them (Typeface.create(DEFAULT, w)). */
    public static void phoneTree(android.view.View v) {
        if (v instanceof android.widget.TextView) {
            android.widget.TextView t = (android.widget.TextView) v;
            if (hasLetter(t.getText())) {
                Typeface cur = t.getTypeface();
                int w = cur == null ? 400 : (cur.isBold() ? Math.max(700, cur.getWeight()) : cur.getWeight());
                Typeface want = Typeface.create(Typeface.DEFAULT, w, false);
                if (cur != want) t.setTypeface(want);
                t.setFallbackLineSpacing(true);
            }
        }
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) phoneTree(g.getChildAt(i));
        }
    }

    static boolean hasLetter(CharSequence s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) if (Character.isLetterOrDigit(s.charAt(i))) return true;
        return false;
    }
}
