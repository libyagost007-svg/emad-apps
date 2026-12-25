package ly.emad.midad.clip;

import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

import ly.emad.midad.core.Prefs;
import ly.emad.midad.kb.ClipFiles;

/** 3.1.9 his words «صورة منسوخة حتي هي تقعد ف ايقونة الشريط بعد التقاط شاشة وبمجرد نستعملها معش تقعد ف الحافظة»:
 *  the newest picture for the bar's chip and the clipboard — a picture copied in another app (taken from the clipboard into
 *  the keyboard's own folder at once, since the app's grant can end) or the newest screenshot (MediaStore, with the photo
 *  permission he gives in «الحافظة»). Once he sends one, every picture up to its time is «used»: it leaves the chip and the
 *  clipboard. Only our own copy is ever deleted; the screenshot stays in his gallery. */
public final class Pics {
    private Pics() { }

    public static final class Pic {
        public final String id;          // "c<time>" copied, "s<mediaId>" screenshot
        public final long time;
        public final String mime;
        public final File file;          // copied: our copy; screenshot: null until sent
        public final Screens.Shot shot;  // screenshot, else null

        Pic(String id, long time, String mime, File file, Screens.Shot shot) {
            this.id = id; this.time = time; this.mime = mime; this.file = file; this.shot = shot;
        }

        public boolean isShot() { return shot != null; }
    }

    private static final String P_FILE = "pic_copied_file", P_MIME = "pic_copied_mime", P_TIME = "pic_copied_time";
    private static final String P_USED = "pic_used_until";
    /** A copied picture bigger than this isn't kept (the bar shows text copies as before). */
    static final long MAX_BYTES = 25L * 1024 * 1024;

    private static Handler io;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static Screens.Shot newestShot;
    private static Runnable changed;
    private static ContentObserver watcher;
    private static Context watchCtx;
    private static final Runnable query = Pics::queryShot;
    private static Bitmap copiedThumb;
    private static String copiedThumbId;

    private static synchronized Handler io() {
        if (io == null) {
            HandlerThread t = new HandlerThread("midad-pics");
            t.start();
            io = new Handler(t.getLooper());
        }
        return io;
    }

    /** The keyboard's refresh, called on the main thread when the newest picture changes. */
    public static void onChange(Runnable r) { changed = r; }

    private static void tell() { Runnable r = changed; if (r != null) main.post(r); }

    // ------------------------------------------------------------------ copied pictures
    /** MidadIME's clipboard listener: a copied picture (image/* Uri). Copied off the main thread. */
    public static void copied(Context ctx, Uri uri, String mime, long stamp) {
        if (ctx == null || uri == null) return;
        Context c = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        final long t = stamp > 0 ? stamp : System.currentTimeMillis();
        final String m = mime == null || !mime.startsWith("image/") ? "image/png" : mime;
        io().post(() -> {
            File dir = ClipFiles.dir(c);
            File f = new File(dir, "pic_" + t + Screens.ext(m)), tmp = new File(dir, "pic_" + t + ".part");
            long n = 0;
            try (InputStream in = c.getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(tmp)) {
                if (in == null) return;
                byte[] b = new byte[64 * 1024];
                int k;
                while ((k = in.read(b)) > 0) { n += k; if (n > MAX_BYTES) break; out.write(b, 0, k); }
            } catch (Throwable e) { tmp.delete(); return; }
            if (n <= 0 || n > MAX_BYTES || !tmp.renameTo(f)) { tmp.delete(); return; }
            // one copied picture at a time: the one before it goes (our own copy only)
            File[] old = dir.listFiles((d, name) -> name.startsWith("pic_") && !name.equals(f.getName()));
            if (old != null) for (File o : old) o.delete();
            Prefs.get(c).edit().putString(P_FILE, f.getPath()).putString(P_MIME, m).putLong(P_TIME, t).apply();
            tell();
        });
    }

    static Pic copiedPic(Context c) {
        try {
            String p = Prefs.get(c).getString(P_FILE, null);
            if (p == null) return null;
            File f = new File(p);
            if (!f.isFile()) return null;
            long t = Prefs.get(c).getLong(P_TIME, 0);
            return new Pic("c" + t, t, Prefs.get(c).getString(P_MIME, "image/png"), f, null);
        } catch (Throwable t) { return null; }
    }

    // ------------------------------------------------------------------ screenshots
    private static boolean shotsOn(Context c, Prefs.Src s) {
        return s != null && s.b(Prefs.CLIP_SCREENS, true) && Screens.allowed(c);
    }

    /** While the keyboard shows: look now, and on each new picture in MediaStore (only then; nothing runs while hidden). */
    public static void watch(Context ctx, Prefs.Src s) {
        Context c = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        if (!shotsOn(c, s)) { unwatch(); if (newestShot != null) { newestShot = null; tell(); } return; }
        watchCtx = c;
        main.removeCallbacks(query);
        main.post(query);
        if (watcher != null) return;
        watcher = new ContentObserver(main) {
            @Override public void onChange(boolean self) {
                main.removeCallbacks(query);
                main.postDelayed(query, 700);   // a screenshot writes several times while it is saved
            }
        };
        try { c.getContentResolver().registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, watcher); }
        catch (Throwable t) { watcher = null; }
    }

    public static void unwatch() {
        main.removeCallbacks(query);
        if (watcher != null && watchCtx != null) try { watchCtx.getContentResolver().unregisterContentObserver(watcher); } catch (Throwable ignored) { }
        watcher = null;
    }

    private static void queryShot() {
        Context c = watchCtx;
        if (c == null) return;
        Screens.recent(c, ClipStore.keep(Prefs.real(c)), l -> {
            Screens.Shot s = l == null || l.isEmpty() ? null : l.get(0);
            long was = newestShot == null ? -1 : newestShot.id, now = s == null ? -1 : s.id;
            newestShot = s;
            if (was != now) tell();
        });
    }

    // ------------------------------------------------------------------ the newest one
    /** The newest picture he hasn't sent yet, or null. */
    public static Pic newest(Context c, Prefs.Src s) {
        long used = usedUntil(c);
        Pic best = null;
        Pic cp = copiedPic(c);
        if (cp != null && cp.time > used) best = cp;
        Screens.Shot sh = shotsOn(c, s) ? newestShot : null;
        if (sh != null && sh.addedMs > used && !Screens.used(c, sh) && (best == null || sh.addedMs > best.time))
            best = new Pic("s" + sh.id, sh.addedMs, sh.mime, null, sh);
        return best;
    }

    /** He sent p: it, and every picture before it, leaves the chip and the clipboard. */
    public static void markUsed(Context c, Pic p) {
        if (c == null || p == null) return;
        try { Prefs.get(c).edit().putLong(P_USED, Math.max(usedUntil(c), p.time)).apply(); } catch (Throwable ignored) { }
        if (p.shot != null) Screens.markUsed(c, p.shot);
        tell();
    }

    public static long usedUntil(Context c) {
        try { return Prefs.get(c).getLong(P_USED, 0); } catch (Throwable t) { return 0; }
    }

    /** The file to send: a copied picture's own file, or a screenshot copied into our folder (off the main thread). */
    public static void file(Context c, Pic p, Screens.Got<File> done) {
        if (p.file != null) { done.got(p.file); return; }
        Screens.file(c, p.shot, done);
    }

    /** A small picture for the chip, or null for now (then the keyboard is told when it is ready). */
    public static Bitmap thumb(Context c, Pic p, int px) {
        if (p.shot != null) {
            Bitmap b = Screens.cached(p.shot);
            if (b == null) Screens.thumb(c, p.shot, px, bm -> { if (bm != null) tell(); });
            return b;
        }
        if (p.id.equals(copiedThumbId)) return copiedThumb;
        final String id = p.id;
        final File f = p.file;
        io().post(() -> {
            Bitmap b = null;
            try {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(f.getPath(), o);
                int s = 1;
                while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= px) s *= 2;
                BitmapFactory.Options o2 = new BitmapFactory.Options();
                o2.inSampleSize = s;
                b = BitmapFactory.decodeFile(f.getPath(), o2);
            } catch (Throwable ignored) { }
            final Bitmap fb = b;
            main.post(() -> { copiedThumbId = id; copiedThumb = fb; if (fb != null) tell(); });
        });
        return null;
    }

    /** For the tests: the newest screenshot seen (id) or -1. */
    public static long newestShotId() { return newestShot == null ? -1 : newestShot.id; }
}
