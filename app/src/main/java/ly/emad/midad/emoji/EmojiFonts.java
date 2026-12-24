package ly.emad.midad.emoji;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Emoji styles ({@code emoji_style}): the phone's own emoji, or an open-licensed colour emoji font downloaded once (on first pick)
 *  from its official release into filesDir/emoji/, then loaded with Typeface.createFromFile. Only the keyboard's emoji panel draws
 *  with it; the text sent is normal emoji. The URLs are the ones 2.x used (theme/EmojiStyles.java). */
public final class EmojiFonts {
    private EmojiFonts() { }

    /** id, name shown, licence, size MB, url, minimum Android API (COLRv1 fonts need Android 13). */
    static final String[][] PACKS = {
            {"system", "رموز الهاتف التعبيرية", "", "0", "", "1"},
            {"noto", "Noto (جوجل)", "SIL OFL 1.1 — Google", "11",
                    "https://github.com/googlefonts/noto-emoji/raw/main/fonts/NotoColorEmoji.ttf", "30"},
            {"twemoji", "Twemoji", "CC BY 4.0 — Twitter, Mozilla", "1.5",
                    "https://github.com/mozilla/twemoji-colr/releases/latest/download/Twemoji.Mozilla.ttf", "33"},
            {"openmoji", "OpenMoji", "CC BY-SA 4.0 — HfG Schwäbisch Gmünd", "6",
                    "https://github.com/hfg-gmuend/openmoji/releases/latest/download/openmoji-font.zip", "33"},
            {"fluent", "Fluent (مايكروسوفت)", "MIT — Microsoft", "7",
                    "https://github.com/tetunori/fluent-emoji-webfont/releases/latest/download/FluentEmojiColor.ttf", "33"},
            {"blob", "Blob (فقاعات)", "Apache 2.0 — C1710", "10",
                    "https://github.com/C1710/blobmoji/releases/latest/download/Blobmoji.ttf", "30"},
    };

    /** The style ids, in the order to offer them. */
    public static final String[] STYLES = {"system", "noto", "twemoji", "openmoji", "fluent", "blob"};

    public interface Progress {
        /** percent 0..100 (-1 = unknown size); done = finished (err == null: ok). Main thread. */
        void on(int percent, boolean done, String err);
    }

    private static Handler main;

    private static synchronized Handler main() {
        if (main == null) main = new Handler(Looper.getMainLooper());
        return main;
    }
    private static final Map<String, List<Progress>> running = new HashMap<>();
    private static final Map<String, Integer> percent = new HashMap<>();
    private static final Map<String, Typeface> cache = new HashMap<>();

    static String[] pack(String style) {
        for (String[] p : PACKS) if (p[0].equals(style)) return p;
        return null;
    }

    public static String name(String style) { String[] p = pack(style); return p == null ? style : p[1]; }

    public static String license(String style) { String[] p = pack(style); return p == null ? "" : p[2]; }

    /** Download size in MB as shown text, e.g. "11". */
    public static String sizeMb(String style) { String[] p = pack(style); return p == null ? "0" : p[3]; }

    /** False when this Android can't draw the style's font (COLRv1 fonts need Android 13+). */
    public static boolean supported(String style) {
        String[] p = pack(style);
        return p != null && Build.VERSION.SDK_INT >= Integer.parseInt(p[5]);
    }

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), "emoji");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static File file(Context c, String style) { return new File(dir(c), style + ".ttf"); }

    public static boolean downloaded(Context c, String style) {
        if ("system".equals(style)) return true;
        File f = file(c, style);
        return f.isFile() && f.length() > 10_000;
    }

    public static synchronized boolean downloading(String style) { return running.containsKey(style); }

    /** Last known percent of a running download (-1 unknown). */
    public static synchronized int percent(String style) { Integer p = percent.get(style); return p == null ? -1 : p; }

    /** SPEC: the style's typeface, or null = the phone's own emoji (system, unknown, unsupported, not downloaded yet or broken). */
    public static synchronized Typeface typeface(Context c, String style) {
        if (style == null || "system".equals(style) || pack(style) == null || !supported(style) || !downloaded(c, style)) return null;
        if (cache.containsKey(style)) return cache.get(style);
        Typeface t = null;
        try { t = Typeface.createFromFile(file(c, style)); } catch (Throwable ignored) { }
        if (t == Typeface.DEFAULT) t = null;
        cache.put(style, t);
        return t;
    }

    /** SPEC: downloads the style once (no-op when already there); done runs on the main thread when finished (ok or not). */
    public static void download(Context c, String style, Runnable done) {
        download(c, style, (pc, fin, err) -> { if (fin && done != null) done.run(); });
    }

    /** Downloads the style with progress. Several callers for the same style share one download. */
    public static void download(Context ctx, String style, Progress p) {
        final Context c = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        String[] pk = pack(style);
        if (pk == null || "system".equals(style) || !supported(style)) {
            main().post(() -> p.on(100, true, pk == null ? "شكل غير معروف" : "system".equals(style) ? null : "يتطلب أندرويد 13 أو أحدث"));
            return;
        }
        if (downloaded(c, style)) { main().post(() -> p.on(100, true, null)); return; }
        synchronized (EmojiFonts.class) {
            List<Progress> l = running.get(style);
            if (l != null) { l.add(p); return; }
            l = new ArrayList<>();
            l.add(p);
            running.put(style, l);
            percent.put(style, 0);
        }
        new Thread(() -> {
            String err = fetch(pk[4], file(c, style), dir(c), style);
            if (err == null) {
                // check it really is a font this phone can load
                try {
                    Typeface t = Typeface.createFromFile(file(c, style));
                    // a file Android can't read as a font gives Typeface.DEFAULT
                    if (t == null || t == Typeface.DEFAULT) err = "الملف ليس خطًا";
                } catch (Throwable e) { err = "الملف ليس خطًا"; }
                if (err != null) file(c, style).delete();
            }
            final String fe = err;
            synchronized (EmojiFonts.class) { cache.remove(style); }
            main().post(() -> finish(style, fe));
        }, "midad-emoji-font").start();
    }

    private static void report(String style, int pc) {
        main().post(() -> {
            List<Progress> l;
            synchronized (EmojiFonts.class) {
                if (!running.containsKey(style)) return;
                percent.put(style, pc);
                l = new ArrayList<>(running.get(style));
            }
            for (Progress p : l) try { p.on(pc, false, null); } catch (Throwable ignored) { }
        });
    }

    private static void finish(String style, String err) {
        List<Progress> l;
        synchronized (EmojiFonts.class) {
            l = running.remove(style);
            percent.remove(style);
        }
        if (l != null) for (Progress p : l) try { p.on(100, true, err); } catch (Throwable ignored) { }
    }

    /** Downloads url into dest (a .zip is unpacked: its colour .ttf is kept). Returns null or a short Arabic error. */
    private static String fetch(String url, File dest, File dir, String style) {
        boolean zip = url.endsWith(".zip");
        File tmp = new File(dir, style + (zip ? ".zip.part" : ".ttf.part"));
        try {
            HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
            con.setConnectTimeout(15000);
            con.setReadTimeout(30000);
            con.setInstanceFollowRedirects(true);
            int code = con.getResponseCode();
            if (code / 100 != 2) { con.disconnect(); return "فشل التنزيل (" + code + ")"; }
            long len = con.getContentLengthLong(), got = 0;
            try (InputStream in = con.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[32768];
                int n, last = -2;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    got += n;
                    int pc = len > 0 ? (int) Math.min(99, got * 100 / len) : -1;
                    if (pc != last) { last = pc; report(style, pc); }
                }
            } finally {
                con.disconnect();
            }
            if (zip) {
                String e = unzipFont(tmp, dest);
                tmp.delete();
                return e;
            }
            if (!tmp.renameTo(dest)) { tmp.delete(); return "تعذّر حفظ الخط"; }
            return null;
        } catch (Throwable e) {
            tmp.delete();
            return "تأكد من الاتصال بالإنترنت وحاول مرة أخرى";
        }
    }

    /** The colour .ttf inside the zip (a name with "colr" or "color" is preferred). */
    static String unzipFont(File zip, File dest) {
        File part = new File(dest.getPath() + ".part");
        try (ZipInputStream z = new ZipInputStream(new FileInputStream(zip))) {
            ZipEntry e;
            boolean any = false;
            while ((e = z.getNextEntry()) != null) {
                String n = e.getName().toLowerCase(Locale.ROOT);
                if (e.isDirectory() || !n.endsWith(".ttf")) continue;
                boolean good = n.contains("colr") || n.contains("color");
                if (any && !good) continue;
                try (OutputStream out = new FileOutputStream(part)) {
                    byte[] buf = new byte[32768];
                    int k;
                    while ((k = z.read(buf)) > 0) out.write(buf, 0, k);
                }
                any = true;
                if (good) break;
            }
            if (!any) return "لم يُعثر على خط في الملف";
            if (!part.renameTo(dest)) { part.delete(); return "تعذّر حفظ الخط"; }
            return null;
        } catch (Throwable ex) {
            part.delete();
            return "الملف تالف";
        }
    }
}
