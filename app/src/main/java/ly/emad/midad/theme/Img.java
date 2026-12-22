package ly.emad.midad.theme;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.Map;

/** Bitmap helpers: loading with a size cap, cheap blur, average luminance, palette sampling. */
public final class Img {
    private Img() { }
    private static final Map<String, Bitmap> CACHE = new HashMap<>();

    /** Loads a file (cached by path+mtime), scaled so the longer side is ≤ max. */
    public static synchronized Bitmap load(String path, int max) {
        File f = new File(path);
        if (!f.exists()) return null;
        String k = path + "|" + f.lastModified() + "|" + max;
        Bitmap b = CACHE.get(k);
        if (b != null) return b;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, o);
            int s = 1;
            while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= max) s *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = s;
            b = BitmapFactory.decodeFile(path, o);
            if (b == null) return null;
            if (Math.max(b.getWidth(), b.getHeight()) > max) {
                float sc = max / (float) Math.max(b.getWidth(), b.getHeight());
                b = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * sc)), Math.max(1, Math.round(b.getHeight() * sc)), true);
            }
            if (CACHE.size() > 8) CACHE.clear();
            CACHE.put(k, b);
            return b;
        } catch (Throwable e) { return null; }
    }

    /** Small blurred copy (box blur on a downscaled bitmap; drawn scaled up it looks like a soft blur). radius in source px of the small copy. */
    public static Bitmap blur(Bitmap src, int smallW, int radius) {
        if (src == null) return null;
        int w = Math.max(8, smallW), h = Math.max(8, Math.round(src.getHeight() * (w / (float) src.getWidth())));
        Bitmap b = Bitmap.createScaledBitmap(src, w, h, true).copy(Bitmap.Config.ARGB_8888, true);
        if (radius <= 0) return b;
        int[] px = new int[w * h], tmp = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        for (int pass = 0; pass < 3; pass++) {
            boxH(px, tmp, w, h, radius);
            boxV(tmp, px, w, h, radius);
        }
        b.setPixels(px, 0, w, 0, 0, w, h);
        return b;
    }

    private static void boxH(int[] in, int[] out, int w, int h, int r) {
        int div = 2 * r + 1;
        for (int y = 0; y < h; y++) {
            int a = 0, rr = 0, g = 0, bb = 0, row = y * w;
            for (int i = -r; i <= r; i++) { int c = in[row + Math.max(0, Math.min(w - 1, i))]; a += c >>> 24; rr += (c >> 16) & 255; g += (c >> 8) & 255; bb += c & 255; }
            for (int x = 0; x < w; x++) {
                out[row + x] = ((a / div) << 24) | ((rr / div) << 16) | ((g / div) << 8) | (bb / div);
                int c1 = in[row + Math.min(w - 1, x + r + 1)], c0 = in[row + Math.max(0, x - r)];
                a += (c1 >>> 24) - (c0 >>> 24); rr += ((c1 >> 16) & 255) - ((c0 >> 16) & 255); g += ((c1 >> 8) & 255) - ((c0 >> 8) & 255); bb += (c1 & 255) - (c0 & 255);
            }
        }
    }

    private static void boxV(int[] in, int[] out, int w, int h, int r) {
        int div = 2 * r + 1;
        for (int x = 0; x < w; x++) {
            int a = 0, rr = 0, g = 0, bb = 0;
            for (int i = -r; i <= r; i++) { int c = in[Math.max(0, Math.min(h - 1, i)) * w + x]; a += c >>> 24; rr += (c >> 16) & 255; g += (c >> 8) & 255; bb += c & 255; }
            for (int y = 0; y < h; y++) {
                out[y * w + x] = ((a / div) << 24) | ((rr / div) << 16) | ((g / div) << 8) | (bb / div);
                int c1 = in[Math.min(h - 1, y + r + 1) * w + x], c0 = in[Math.max(0, y - r) * w + x];
                a += (c1 >>> 24) - (c0 >>> 24); rr += ((c1 >> 16) & 255) - ((c0 >> 16) & 255); g += ((c1 >> 8) & 255) - ((c0 >> 8) & 255); bb += (c1 & 255) - (c0 & 255);
            }
        }
    }

    public static double avgLum(Bitmap b) {
        if (b == null) return 0.5;
        Bitmap s = Bitmap.createScaledBitmap(b, 24, 24, true);
        double sum = 0;
        for (int y = 0; y < 24; y++) for (int x = 0; x < 24; x++) sum += Col.lum(s.getPixel(x, y));
        return sum / 576;
    }

    /** Copies a picked image into the app's own storage, re-encoded as JPEG (max 1600 px). Returns the file or null. */
    public static File importImage(Context c, Uri uri, File dest) {
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            if (in == null) return null;
            Bitmap b = BitmapFactory.decodeStream(in);
            if (b == null) return null;
            int max = 1600;
            if (Math.max(b.getWidth(), b.getHeight()) > max) {
                float sc = max / (float) Math.max(b.getWidth(), b.getHeight());
                b = Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * sc), Math.round(b.getHeight() * sc), true);
            }
            File dir = dest.getParentFile();
            if (dir != null) dir.mkdirs();
            try (OutputStream out = new FileOutputStream(dest)) { b.compress(Bitmap.CompressFormat.JPEG, 88, out); }
            return dest;
        } catch (Throwable e) { return null; }
    }

    public static Bitmap decode(Context c, Uri uri, int max) {
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            Bitmap b = BitmapFactory.decodeStream(in);
            if (b == null) return null;
            if (Math.max(b.getWidth(), b.getHeight()) > max) {
                float sc = max / (float) Math.max(b.getWidth(), b.getHeight());
                b = Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * sc), Math.round(b.getHeight() * sc), true);
            }
            return b;
        } catch (Throwable e) { return null; }
    }

    /** Quantised colour histogram: returns colours sorted by frequency (5 bits per channel buckets, averaged). */
    public static int[] dominant(Bitmap b, int n) {
        Bitmap s = Bitmap.createScaledBitmap(b, 64, Math.max(8, Math.round(64f * b.getHeight() / b.getWidth())), true);
        int[] cnt = new int[32768];
        long[] sr = new long[32768], sg = new long[32768], sb = new long[32768];
        for (int y = 0; y < s.getHeight(); y++) for (int x = 0; x < s.getWidth(); x++) {
            int c = s.getPixel(x, y);
            int k = (((c >> 19) & 31) << 10) | (((c >> 11) & 31) << 5) | ((c >> 3) & 31);
            cnt[k]++; sr[k] += (c >> 16) & 255; sg[k] += (c >> 8) & 255; sb[k] += c & 255;
        }
        int[] out = new int[n];
        boolean[] used = new boolean[32768];
        for (int i = 0; i < n; i++) {
            int best = -1;
            for (int k = 0; k < 32768; k++) if (!used[k] && cnt[k] > 0 && (best < 0 || cnt[k] > cnt[best])) best = k;
            if (best < 0) { out[i] = i > 0 ? out[i - 1] : 0xFF808080; continue; }
            used[best] = true;
            // merge neighbours so near shades count as one
            for (int k = 0; k < 32768; k++) if (!used[k] && cnt[k] > 0 && close(k, best)) used[k] = true;
            out[i] = 0xFF000000 | ((int) (sr[best] / cnt[best]) << 16) | ((int) (sg[best] / cnt[best]) << 8) | (int) (sb[best] / cnt[best]);
        }
        return out;
    }

    private static boolean close(int a, int b) {
        return Math.abs(((a >> 10) & 31) - ((b >> 10) & 31)) <= 2 && Math.abs(((a >> 5) & 31) - ((b >> 5) & 31)) <= 2 && Math.abs((a & 31) - (b & 31)) <= 2;
    }

    public static Bitmap render(int w, int h, java.util.function.Consumer<Canvas> d) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        d.accept(new Canvas(b));
        return b;
    }

    static final Paint P = new Paint(Paint.FILTER_BITMAP_FLAG);
}
