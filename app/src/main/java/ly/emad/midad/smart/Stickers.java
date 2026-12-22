package ly.emad.midad.smart;

import android.content.ClipDescription;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.util.LruCache;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputContentInfo;
import android.widget.ImageView;

import org.json.JSONArray;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import ly.emad.midad.core.Host;
import ly.emad.midad.core.Prefs;

/** My stickers & GIFs (files/stickers), recents and favourites, and sending them with commitContent. */
public final class Stickers {
    private Stickers() { }
    static final LruCache<String, Bitmap> THUMBS = new LruCache<>(60);

    public static File dir(Context c) { return SmartProvider.stickersDir(c); }

    public static boolean isGif(File f) { return f.getName().endsWith(".gif"); }

    /** Everything the user made, newest first. */
    public static List<File> mine(Context c) {
        File[] fs = dir(c).listFiles((d, n) -> !n.startsWith("tmp_") && (n.endsWith(".webp") || n.endsWith(".gif") || n.endsWith(".png")));
        List<File> l = new ArrayList<>();
        if (fs != null) { Arrays.sort(fs, (a, b) -> Long.compare(b.lastModified(), a.lastModified())); l.addAll(Arrays.asList(fs)); }
        return l;
    }

    public static List<File> gifsMine(Context c) {
        List<File> l = new ArrayList<>();
        for (File f : mine(c)) if (isGif(f)) l.add(f);
        return l;
    }

    // ---------------------------------------------------------------- name lists in prefs
    static List<File> list(Context c, String key) {
        List<File> l = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(Prefs.s(c, key, "[]"));
            for (int i = 0; i < a.length(); i++) { File f = new File(dir(c), a.getString(i)); if (f.exists()) l.add(f); }
        } catch (Exception ignored) { }
        return l;
    }

    static void putFirst(Context c, String key, File f, int max) {
        List<File> l = list(c, key);
        l.remove(f);
        l.add(0, f);
        JSONArray a = new JSONArray();
        for (int i = 0; i < Math.min(max, l.size()); i++) a.put(l.get(i).getName());
        Prefs.put(c, key, a.toString());
    }

    static void remove(Context c, String key, File f) {
        List<File> l = list(c, key);
        l.remove(f);
        JSONArray a = new JSONArray();
        for (File x : l) a.put(x.getName());
        Prefs.put(c, key, a.toString());
    }

    public static List<File> recents(Context c) { return list(c, "sticker_recents"); }
    public static void removeRecent(Context c, File f) { remove(c, "sticker_recents", f); }
    public static List<File> gifFavs(Context c) { return list(c, "gif_favs"); }
    public static boolean isFav(Context c, File f) { return gifFavs(c).contains(f); }
    public static void setFav(Context c, File f, boolean on) { if (on) putFirst(c, "gif_favs", f, 200); else remove(c, "gif_favs", f); }
    public static List<File> gifRecents(Context c) { return list(c, "gif_recents"); }
    public static void removeGifRecent(Context c, File f) { remove(c, "gif_recents", f); }

    public static void delete(Context c, File f) {
        remove(c, "sticker_recents", f);
        remove(c, "gif_favs", f);
        remove(c, "gif_recents", f);
        THUMBS.remove(f.getPath());
        f.delete();
    }

    public static File newFile(Context c, String ext) { return new File(dir(c), (ext.equals("gif") ? "g_" : "s_") + System.currentTimeMillis() + "." + ext); }

    // ---------------------------------------------------------------- sending
    static boolean accepts(String[] types, String mime) {
        if (types == null) return false;
        for (String t : types) if (ClipDescription.compareMimeTypes(mime, t)) return true;
        return false;
    }

    static boolean listed(String[] types, String exact) {
        if (types == null) return false;
        for (String t : types) if (t.equals(exact)) return true;
        return false;
    }

    /** Sends a sticker or GIF into the app. Returns false (and toasts) if the app can't take images here. */
    public static boolean send(Host h, File f) {
        Context c = h.ctx();
        EditorInfo ei = h.editor();
        InputConnection ic = h.ic();
        String[] types = ei == null ? null : ei.contentMimeTypes;
        File out = f;
        String mime;
        if (isGif(f)) {
            if (!accepts(types, "image/gif")) { h.toast("هذا التطبيق لا يدعم إرسال GIF"); return false; }
            mime = "image/gif";
        } else if (listed(types, "image/webp.wasticker")) mime = "image/webp.wasticker";
        else if (accepts(types, "image/webp")) mime = "image/webp";
        else if (accepts(types, "image/png")) {
            mime = "image/png";
            out = new File(dir(c), "tmp_send_" + (System.currentTimeMillis() % 4) + ".png");
            Bitmap b = BitmapFactory.decodeFile(f.getPath());
            if (b == null) return false;
            try (FileOutputStream o = new FileOutputStream(out)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); } catch (Exception e) { return false; }
        } else { h.toast("هذا التطبيق لا يدعم إرسال الملصقات"); return false; }
        if (ic == null) return false;
        Uri uri = SmartProvider.sticker(c, out);
        InputContentInfo info = new InputContentInfo(uri, new ClipDescription(f.getName(), new String[]{mime}), null);
        boolean ok;
        try { ok = ic.commitContent(info, InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null); } catch (Exception e) { ok = false; }
        if (!ok) { h.toast("هذا التطبيق لا يدعم إرسال الملصقات"); return false; }
        if (isGif(f)) { if (Prefs.b(c, "gif_history", true)) putFirst(c, "gif_recents", f, 60); }
        else putFirst(c, "sticker_recents", f, 40);
        return true;
    }

    // ---------------------------------------------------------------- thumbnails
    /** Loads a thumbnail (GIFs animate) into iv off the main thread. */
    public static void into(ImageView iv, File f, int px) {
        iv.setTag(f.getPath());
        Bitmap cached = isGif(f) ? null : THUMBS.get(f.getPath());
        if (cached != null) { iv.setImageBitmap(cached); return; }
        iv.setImageDrawable(null);
        Net.io(() -> {
            if (isGif(f)) {
                try {
                    Drawable d = ImageDecoder.decodeDrawable(ImageDecoder.createSource(f), (dec, info, src) -> {
                        int w = info.getSize().getWidth(), hgt = info.getSize().getHeight();
                        float s = Math.min(1f, px * 1.5f / Math.max(w, hgt));
                        dec.setTargetSize(Math.max(1, Math.round(w * s)), Math.max(1, Math.round(hgt * s)));
                    });
                    Net.ui(() -> {
                        if (!f.getPath().equals(iv.getTag())) return;
                        iv.setImageDrawable(d);
                        if (d instanceof AnimatedImageDrawable) ((AnimatedImageDrawable) d).start();
                    });
                } catch (Exception ignored) { }
                return;
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            int s = 1;
            while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= px) s *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = s;
            Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
            if (b == null) return;
            THUMBS.put(f.getPath(), b);
            Net.ui(() -> { if (f.getPath().equals(iv.getTag())) iv.setImageBitmap(b); });
        });
    }

    /** First frame of a GIF saved as a WebP sticker ("تحويل إلى ملصق"). */
    public static File gifToSticker(Context c, File gif) {
        try {
            Bitmap b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(gif), (dec, info, src) -> dec.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE));
            Bitmap out = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888);
            android.graphics.Canvas cv = new android.graphics.Canvas(out);
            float s = Math.min(512f / b.getWidth(), 512f / b.getHeight());
            float w = b.getWidth() * s, hh = b.getHeight() * s;
            cv.drawBitmap(b, null, new android.graphics.RectF((512 - w) / 2, (512 - hh) / 2, (512 + w) / 2, (512 + hh) / 2), new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG));
            File f = newFile(c, "webp");
            try (FileOutputStream o = new FileOutputStream(f)) { out.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, o); }
            return f;
        } catch (Exception e) { return null; }
    }
}
