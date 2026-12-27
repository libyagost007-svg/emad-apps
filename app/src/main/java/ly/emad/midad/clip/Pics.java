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
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
            // 3.1.13: copied pictures stay in «الصور» for the time he chose; a new copy is when the old ones are sorted out
            Prefs.get(c).edit().putString(P_FILE, f.getPath()).putString(P_MIME, m).putLong(P_TIME, t).apply();
            prune(c, null);
            tell();
        });
    }

    /** The newest copied picture we still keep, or null. */
    static Pic copiedPic(Context c) {
        List<Pic> l = copiedPics(c);
        return l.isEmpty() ? null : l.get(0);
    }

    /** Our copies of pictures copied in other apps (pic_<time>.<ext>), newest first. */
    static List<Pic> copiedPics(Context c) {
        List<Pic> out = new ArrayList<>();
        try {
            File[] fs = ClipFiles.dir(c).listFiles((d, n) -> n.startsWith("pic_") && !n.endsWith(".part"));
            if (fs == null) return out;
            for (File f : fs) {
                String n = f.getName();
                int dot = n.lastIndexOf('.');
                long t;
                try { t = Long.parseLong(n.substring(4, dot > 4 ? dot : n.length())); } catch (Throwable e) { continue; }
                String ext = dot > 0 ? n.substring(dot + 1).toLowerCase(java.util.Locale.ROOT) : "png";
                String mime = ext.equals("jpg") ? "image/jpeg" : "image/" + ext;
                out.add(new Pic("c" + t, t, mime, f, null));
            }
        } catch (Throwable ignored) { }
        out.sort((a, b) -> Long.compare(b.time, a.time));
        return out;
    }

    // ------------------------------------------------------------------ 3.1.13 the «الصور» tab
    private static final String P_PINS = "pic_pins", P_USED_IDS = "pic_used_ids", P_SEEN = "pic_seen";

    public static long keepMs(Context c) {
        try { return PicShelf.keepMs(Prefs.get(c).getString(Prefs.PIC_KEEP, PicShelf.DEFAULT_KEEP)); } catch (Throwable t) { return PicShelf.keepMs(null); }
    }

    static Set<String> set(Context c, String key) {
        try { return new HashSet<>(Prefs.get(c).getStringSet(key, Collections.emptySet())); } catch (Throwable t) { return new HashSet<>(); }
    }

    public static boolean pinned(Context c, String id) { return set(c, P_PINS).contains(id); }

    /** Pins or unpins a picture (a pinned one stays whatever the time, and after it is sent). */
    public static void togglePin(Context c, String id) {
        Set<String> p = set(c, P_PINS);
        if (!p.remove(id)) p.add(id);
        try { Prefs.get(c).edit().putStringSet(P_PINS, p).apply(); } catch (Throwable ignored) { }
    }

    static Set<String> usedIds(Context c) {
        Set<String> u = set(c, P_USED_IDS);
        try { long s = Prefs.get(c).getLong("clip_used_shot", -1); if (s >= 0) u.add("s" + s); } catch (Throwable ignored) { }
        return u;
    }

    static Map<String, Long> seen(Context c) {
        Map<String, Long> m = new HashMap<>();
        try {
            org.json.JSONObject o = new org.json.JSONObject(Prefs.get(c).getString(P_SEEN, "{}"));
            for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) { String k = it.next(); m.put(k, o.getLong(k)); }
        } catch (Throwable ignored) { }
        return m;
    }

    /** What «الصور» shows now: pictures and the time left of each unpinned one. */
    public static final class Shelf {
        public final List<Pic> pics = new ArrayList<>();
        public final Map<String, Long> left = new HashMap<>();
    }

    /** Sorts the copied pictures and the screenshots given (may be null: copied ones only) by his keep time, his pins and what
     *  he sent; deletes our own copies of what is gone (never a picture in his gallery). Runs where it is called. */
    public static Shelf prune(Context c, List<Screens.Shot> shots) {
        Shelf out = new Shelf();
        if (c == null) return out;
        Map<String, Pic> byId = new HashMap<>();
        List<PicShelf.Entry> entries = new ArrayList<>();
        for (Pic p : copiedPics(c)) { byId.put(p.id, p); entries.add(new PicShelf.Entry(p.id, p.time)); }
        if (shots != null) for (Screens.Shot sh : shots) {
            Pic p = new Pic("s" + sh.id, sh.addedMs, sh.mime, null, sh);
            if (byId.put(p.id, p) == null) entries.add(new PicShelf.Entry(p.id, p.time));
        }
        Set<String> pins = set(c, P_PINS);
        PicShelf.Sorted s = PicShelf.sort(entries, System.currentTimeMillis(), keepMs(c), pins, usedIds(c), seen(c));
        for (PicShelf.Entry e : s.show) out.pics.add(byId.get(e.id));
        out.left.putAll(s.left);
        for (PicShelf.Entry e : s.gone) {
            Pic p = byId.get(e.id);
            if (p == null) continue;
            if (p.file != null) p.file.delete();
            if (p.shot != null) Screens.dropCopy(c, p.shot.id);
        }
        try {
            // pins and «sent» marks only for pictures that still exist (a screenshot deleted from the gallery leaves them)
            Set<String> live = new HashSet<>(byId.keySet());
            android.content.SharedPreferences.Editor ed = Prefs.get(c).edit();
            ed.putString(P_SEEN, new org.json.JSONObject(new HashMap<String, Object>(s.seen)).toString());
            if (shots != null) {
                Set<String> keepPins = new HashSet<>();
                for (String id : pins) if (live.contains(id)) keepPins.add(id);
                if (!keepPins.equals(pins)) ed.putStringSet(P_PINS, keepPins);
                Set<String> used = set(c, P_USED_IDS), keepUsed = new HashSet<>();
                for (String id : used) if (live.contains(id)) keepUsed.add(id);
                if (!keepUsed.equals(used)) ed.putStringSet(P_USED_IDS, keepUsed);
            }
            ed.apply();
        } catch (Throwable ignored) { }
        return out;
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
    /** The newest picture he hasn't sent yet, still inside his keep time (3.1.13), or null. */
    public static Pic newest(Context c, Prefs.Src s) {
        long used = usedUntil(c), now = System.currentTimeMillis(), keep = keepMs(c);
        Set<String> sent = usedIds(c);
        Pic best = null;
        Pic cp = copiedPic(c);
        if (cp != null && cp.time > used && !sent.contains(cp.id) && fresh(cp.time, now, keep)) best = cp;
        Screens.Shot sh = shotsOn(c, s) ? newestShot : null;
        if (sh != null && sh.addedMs > used && !Screens.used(c, sh) && !sent.contains("s" + sh.id) && fresh(sh.addedMs, now, keep)
                && (best == null || sh.addedMs > best.time))
            best = new Pic("s" + sh.id, sh.addedMs, sh.mime, null, sh);
        return best;
    }

    /** Younger than the keep time (a picture dated ahead of the clock counts as new). */
    static boolean fresh(long t, long now, long keep) { return t > now || now - t < keep; }

    /** He sent p: it, and every picture before it, leaves the chip and the clipboard. */
    public static void markUsed(Context c, Pic p) {
        if (c == null || p == null) return;
        try {
            Set<String> u = set(c, P_USED_IDS);
            u.add(p.id);
            Prefs.get(c).edit().putLong(P_USED, Math.max(usedUntil(c), p.time)).putStringSet(P_USED_IDS, u).apply();
            ly.emad.midad.kb.ChipClosed.close(c, p.time);   // 3.1.14: once used, nothing older takes its place in the pill
        } catch (Throwable ignored) { }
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
            Bitmap b = Screens.cached(p.shot, px);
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

    private static final android.util.LruCache<String, Bitmap> tileThumbs = new android.util.LruCache<String, Bitmap>(12 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };

    /** 3.1.13: a picture for a tile of «الصور», about px wide (the tile's own pixels), off the main thread. */
    public static void tileThumb(Context c, Pic p, int px, Screens.Got<Bitmap> done) {
        if (p.shot != null) { Screens.thumb(c, p.shot, px, done); return; }
        final String key = p.id + "@" + px;
        Bitmap hit = tileThumbs.get(key);
        if (hit != null) { done.got(hit); return; }
        final File f = p.file;
        io().post(() -> {
            Bitmap b = null;
            try {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(f.getPath(), o);
                int sm = 1;
                while (Math.min(o.outWidth, o.outHeight) / (sm * 2) >= px) sm *= 2;
                BitmapFactory.Options o2 = new BitmapFactory.Options();
                o2.inSampleSize = sm;
                b = BitmapFactory.decodeFile(f.getPath(), o2);
            } catch (Throwable ignored) { }
            if (b != null) tileThumbs.put(key, b);
            final Bitmap fb = b;
            main.post(() -> done.got(fb));
        });
    }

    /** For the tests: the newest screenshot seen (id) or -1. */
    public static long newestShotId() { return newestShot == null ? -1 : newestShot.id; }
}
