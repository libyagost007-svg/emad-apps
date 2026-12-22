package ly.emad.midad.theme;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;

import java.io.File;

/** Builds a new theme from a picture («ثيم من صورة») or from a screenshot of any keyboard («ثيم من لقطة كيبورد»). */
final class ThemeMaker {
    private ThemeMaker() { }

    /** Theme coloured from a picture; the picture becomes its background. */
    static KTheme fromImage(Context c, Uri uri) {
        String id = "custom_" + System.currentTimeMillis();
        File f = Img.importImage(c, uri, new File(c.getFilesDir(), "theme/bg/" + id + ".jpg"));
        if (f == null) return null;
        Bitmap b = Img.load(f.getPath(), 640);
        if (b == null) return null;
        KTheme t = paletteFrom(b, Img.avgLum(b) < 0.45);
        t.id = id;
        t.name = "ثيم من صورة";
        t.bgImage = "file:" + f.getPath();
        t.bgDim = t.dark ? 20 : 0;
        boolean dark = t.dark;
        t.key = t.keyBottom = dark ? 0x40FFFFFF : 0xB3FFFFFF;
        t.keyFn = t.keyFnBottom = dark ? 0x2BFFFFFF : 0x80FFFFFF;
        t.keyPressed = dark ? 0x66FFFFFF : 0xE6FFFFFF;
        return t;
    }

    /** Colours re-taken from a picture (editor «ألوان من الصورة»). */
    static void recolour(KTheme t, Bitmap b, boolean dark) {
        KTheme n = paletteFrom(b, dark);
        t.bg = n.bg; t.key = t.keyBottom = n.key; t.keyFn = t.keyFnBottom = n.keyFn; t.keyPressed = n.keyPressed;
        t.text = n.text; t.textFn = n.textFn; t.hint = n.hint; t.accent = t.accentStart = t.accentDeep = t.selected = n.accent;
        t.accentText = n.accentText; t.preview = t.previewBottom = n.preview; t.previewText = n.previewText; t.toolbarIcon = n.toolbarIcon; t.dark = dark;
    }

    private static KTheme paletteFrom(Bitmap b, boolean dark) {
        int[] dom = Img.dominant(b, 6);
        int main = dom[0], acc = dom[0];
        float best = -1;
        for (int d : dom) {
            float[] hsv = new float[3];
            Color.colorToHSV(d, hsv);
            float score = hsv[1] * (0.4f + hsv[2]);
            if (score > best) { best = score; acc = d; }
        }
        KTheme t = new KTheme();
        t.ios = false;
        t.dark = dark;
        double[] l = Palette.lch(main);
        if (dark) {
            t.bg = Palette.fromLch(14, Math.min(l[1], 20), l[2]);
            t.key = Palette.fromLch(30, Math.min(l[1], 18), l[2]);
            t.keyFn = Palette.fromLch(22, Math.min(l[1], 18), l[2]);
            t.text = 0xFFF5F5F7; t.textFn = 0xFFE6E6EB; t.hint = 0xB3FFFFFF;
            t.keyPressed = Palette.fromLch(42, Math.min(l[1], 18), l[2]);
        } else {
            t.bg = Palette.fromLch(88, Math.min(l[1], 18), l[2]);
            t.key = 0xFFFFFFFF;
            t.keyFn = Palette.fromLch(78, Math.min(l[1], 20), l[2]);
            t.text = 0xFF1C1C1E; t.textFn = 0xFF1C1C1E; t.hint = 0x991C1C1E;
            t.keyPressed = Palette.fromLch(72, Math.min(l[1], 20), l[2]);
        }
        double[] la = Palette.lch(acc);
        t.accent = Palette.fromLch(dark ? Math.max(60, la[0]) : Math.min(55, la[0]), Math.max(30, la[1]), la[2]);
        t.accentText = Col.contrastText(t.accent);
        t.preview = t.key | 0xFF000000; t.previewText = t.text; t.toolbarIcon = t.text;
        Themes.finish(t);
        return t;
    }

    /** Reads a keyboard screenshot: background, key, letters and Enter colours from the lower part of the picture. */
    static KTheme fromScreenshot(Context c, Uri uri) {
        Bitmap full = Img.decode(c, uri, 1200);
        if (full == null) return null;
        int h = full.getHeight(), w = full.getWidth();
        int top = (int) (h * 0.6f);
        Bitmap kb = Bitmap.createBitmap(full, 0, top, w, h - top);
        int[] dom = Img.dominant(kb, 6);
        int bg = dom[0], key = dom[1];
        // the background is the colour along the very edges
        int edge = kb.getPixel(2, kb.getHeight() / 2);
        if (dist(edge, dom[1]) < dist(edge, dom[0])) { bg = dom[1]; key = dom[0]; }
        int text = Col.lum(key) > 0.4 ? 0xFF000000 : 0xFFFFFFFF;
        int acc = key;
        float best = -1;
        for (int d : dom) {
            float[] hsv = new float[3];
            Color.colorToHSV(d, hsv);
            if (hsv[1] * hsv[2] > best && d != bg) { best = hsv[1] * hsv[2]; acc = d; }
        }
        // darkest/brightest small population = letters
        for (int d : dom) if (dist(d, bg) > 120 && dist(d, key) > 120 && Math.abs(Col.lum(d) - Col.lum(key)) > 0.35) { text = d; break; }
        KTheme t = new KTheme();
        t.ios = false;
        t.id = "custom_" + System.currentTimeMillis();
        t.name = "ثيم من لقطة";
        t.bg = bg; t.key = key; t.keyFn = Col.lum(key) > 0.4 ? Col.darken(key, 0.18f) : Col.lighten(key, 0.12f);
        t.text = text; t.textFn = text; t.hint = Col.alpha(text, 0.6f);
        t.accent = acc; t.accentText = Col.contrastText(acc);
        t.keyPressed = Col.mix(key, text, 0.18f);
        t.dark = Col.lum(bg) < 0.35;
        t.preview = key; t.previewText = text; t.toolbarIcon = text;
        Themes.finish(t);
        return t;
    }

    private static int dist(int a, int b) {
        return Math.abs(((a >> 16) & 255) - ((b >> 16) & 255)) + Math.abs(((a >> 8) & 255) - ((b >> 8) & 255)) + Math.abs((a & 255) - (b & 255));
    }
}
