package ly.emad.midad.clip;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;

import ly.emad.midad.core.Prefs;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.LruCache;
import android.util.Size;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import ly.emad.midad.kb.ClipFiles;

/** «وصور شاشة ملتقطة تظهر ف منسوخ»: the phone's recent screenshots (MediaStore, a relative path containing "Screenshots"),
 *  read with READ_MEDIA_IMAGES. Queries, thumbnails and copies run on a background thread; results come back on the main thread. */
public final class Screens {
    private Screens() { }

    /** At most this many screenshots show in the clipboard. */
    public static final int MAX = PicShelf.MAX;

    public static final class Shot {
        public final long id;
        public final Uri uri;
        public final String mime, name;
        public final long addedMs;

        Shot(long id, Uri uri, String mime, String name, long addedMs) {
            this.id = id;
            this.uri = uri;
            this.mime = mime;
            this.name = name;
            this.addedMs = addedMs;
        }
    }

    public interface Got<T> { void got(T t); }

    private static Handler io;
    private static final Handler main = new Handler(Looper.getMainLooper());
    // 3.1.13: kept by picture and size: the bar's small chip picture was cached by picture alone and then shown, blown up and
    // blurred, in the clipboard's bigger tile (his picture of the clipboard)
    private static final LruCache<String, Bitmap> thumbs = new LruCache<String, Bitmap>(12 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };

    private static String key(long id, int px) { return id + "@" + px; }

    private static synchronized Handler io() {
        if (io == null) {
            HandlerThread t = new HandlerThread("midad-shots");
            t.start();
            io = new Handler(t.getLooper());
        }
        return io;
    }

    /** True when the photo permission is granted (Android 13+: READ_MEDIA_IMAGES; Android 11–12: READ_EXTERNAL_STORAGE). */
    public static boolean allowed(Context c) {
        String p = Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_IMAGES : Manifest.permission.READ_EXTERNAL_STORAGE;
        return c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
    }

    /** Opens the app's own screen in the phone settings (Permissions → Photos). A keyboard can't show the permission dialog. */
    public static void openPermission(Context c) {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.getPackageName(), null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        } catch (Throwable ignored) { }
    }

    /** Recent screenshots, newest first, no older than keepMs (Long.MAX_VALUE = any age), at most {@link #MAX}. */
    public static void recent(Context ctx, long keepMs, Got<List<Shot>> done) {
        Context c = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        io().post(() -> {
            List<Shot> l = query(c, keepMs);
            main.post(() -> done.got(l));
        });
    }

    static List<Shot> query(Context c, long keepMs) {
        List<Shot> out = new ArrayList<>();
        if (!allowed(c)) return out;
        Uri base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        String[] proj = {MediaStore.Images.Media._ID, MediaStore.Images.Media.MIME_TYPE, MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.DATE_ADDED};
        StringBuilder sel = new StringBuilder(MediaStore.Images.Media.RELATIVE_PATH + " LIKE ? AND " + MediaStore.Images.Media.IS_PENDING + "=0");
        List<String> args = new ArrayList<>(Arrays.asList("%Screenshots%"));
        if (keepMs != Long.MAX_VALUE) {
            sel.append(" AND ").append(MediaStore.Images.Media.DATE_ADDED).append(">=?");
            args.add(String.valueOf((System.currentTimeMillis() - keepMs) / 1000));
        }
        try (Cursor cur = c.getContentResolver().query(base, proj, sel.toString(), args.toArray(new String[0]),
                MediaStore.Images.Media.DATE_ADDED + " DESC")) {
            if (cur == null) return out;
            while (cur.moveToNext() && out.size() < MAX) {
                long id = cur.getLong(0);
                String mime = cur.getString(1);
                if (mime == null || !mime.startsWith("image/")) mime = "image/png";
                out.add(new Shot(id, ContentUris.withAppendedId(base, id), mime, cur.getString(2), cur.getLong(3) * 1000));
            }
        } catch (Throwable ignored) { }
        return out;
    }

    /** A cached thumbnail of this size, or null (then call {@link #thumb}). */
    public static Bitmap cached(Shot s, int px) { return thumbs.get(key(s.id, px)); }

    /** Loads a thumbnail (about px wide) off the main thread. */
    public static void thumb(Context ctx, Shot s, int px, Got<Bitmap> done) {
        Bitmap b = thumbs.get(key(s.id, px));
        if (b != null) { done.got(b); return; }
        ContentResolver cr = ctx.getContentResolver();
        io().post(() -> {
            Bitmap t = null;
            try { t = cr.loadThumbnail(s.uri, new Size(px, px * 3), null); } catch (Throwable ignored) { }
            if (t != null) thumbs.put(key(s.id, px), t);
            final Bitmap ft = t;
            main.post(() -> done.got(ft));
        });
    }

    /** Copies the screenshot into the keyboard's own image folder (served by {@link ClipFiles}) off the main thread;
     *  done gets the file, or null when it couldn't be read. */
    public static void file(Context ctx, Shot s, Got<File> done) {
        Context c = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        io().post(() -> {
            File f = copy(c, s);
            main.post(() -> done.got(f));
        });
    }

    static File copy(Context c, Shot s) {
        File dir = ClipFiles.dir(c);
        File f = new File(dir, "shot_" + s.id + ext(s.mime));
        if (f.isFile() && f.length() > 0) return f;
        File tmp = new File(dir, "shot_" + s.id + ".part");
        try (InputStream in = c.getContentResolver().openInputStream(s.uri); OutputStream out = new FileOutputStream(tmp)) {
            if (in == null) return null;
            byte[] b = new byte[64 * 1024];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
        } catch (Throwable e) {
            tmp.delete();
            return null;
        }
        if (!tmp.renameTo(f)) { tmp.delete(); return null; }
        trim(dir);
        return f;
    }

    /** 3.1.13: our copy of a screenshot that left «الصور» goes too (the picture in his gallery stays). */
    static void dropCopy(Context c, long id) {
        File[] fs = ClipFiles.dir(c).listFiles((d, n) -> n.startsWith("shot_" + id + "."));
        if (fs != null) for (File f : fs) f.delete();
    }

    /** 3.1.13: recent screenshots (younger than keepMs) and the pinned ones (any age, while they are in the gallery). */
    public static void forShelf(Context ctx, long keepMs, java.util.Set<String> pinnedIds, Got<List<Shot>> done) {
        Context c = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        io().post(() -> {
            List<Shot> l = query(c, keepMs);
            List<Long> want = new ArrayList<>();
            for (String id : pinnedIds) if (id.startsWith("s")) try { want.add(Long.parseLong(id.substring(1))); } catch (Throwable ignored) { }
            for (Shot s : l) want.remove(s.id);
            if (!want.isEmpty()) l.addAll(byIds(c, want));
            main.post(() -> done.got(l));
        });
    }

    static List<Shot> byIds(Context c, List<Long> ids) {
        List<Shot> out = new ArrayList<>();
        if (!allowed(c) || ids.isEmpty()) return out;
        Uri base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        String[] proj = {MediaStore.Images.Media._ID, MediaStore.Images.Media.MIME_TYPE, MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.DATE_ADDED};
        StringBuilder in = new StringBuilder();
        String[] args = new String[ids.size()];
        for (int i = 0; i < ids.size(); i++) { in.append(i == 0 ? "?" : ",?"); args[i] = String.valueOf(ids.get(i)); }
        try (Cursor cur = c.getContentResolver().query(base, proj, MediaStore.Images.Media._ID + " IN (" + in + ")", args, null)) {
            if (cur == null) return out;
            while (cur.moveToNext()) {
                long id = cur.getLong(0);
                String mime = cur.getString(1);
                if (mime == null || !mime.startsWith("image/")) mime = "image/png";
                out.add(new Shot(id, ContentUris.withAppendedId(base, id), mime, cur.getString(2), cur.getLong(3) * 1000));
            }
        } catch (Throwable ignored) { }
        return out;
    }

    /** Keeps only the newest {@link #MAX} screenshot copies. */
    static void trim(File dir) {
        File[] fs = dir.listFiles((d, n) -> n.startsWith("shot_"));
        if (fs == null || fs.length <= MAX) return;
        Arrays.sort(fs, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        for (int i = MAX; i < fs.length; i++) fs[i].delete();
    }

    static String ext(String mime) {
        String m = mime == null ? "" : mime.toLowerCase(Locale.ROOT);
        if (m.contains("jpeg") || m.contains("jpg")) return ".jpg";
        if (m.contains("webp")) return ".webp";
        if (m.contains("gif")) return ".gif";
        return ".png";
    }

    // ------------------------------------------------------------------ used screenshot
    private static final String USED = "clip_used_shot";

    /** He sent this screenshot from the clipboard: it stops showing there (the picture stays in the gallery). */
    public static void markUsed(Context c, Shot s) {
        if (c == null || s == null) return;
        try { Prefs.get(c).edit().putLong(USED, s.id).apply(); } catch (Throwable ignored) { }
    }

    public static boolean used(Context c, Shot s) {
        if (c == null || s == null) return false;
        // 3.1.9: a picture sent from the bar's chip counts too (everything up to its time)
        try { return Prefs.get(c).getLong(USED, -1) == s.id || s.addedMs <= Pics.usedUntil(c); } catch (Throwable t) { return false; }
    }
}
