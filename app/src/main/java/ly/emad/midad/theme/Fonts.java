package ly.emad.midad.theme;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;

/** Keyboard fonts: system faces, free fonts downloaded on request from the Google Fonts GitHub repository (SIL OFL 1.1), and
 *  fonts imported by the user from a file. Nothing is downloaded unless the user taps «تحميل». */
public final class Fonts {
    private Fonts() { }

    /** Downloadable free fonts: id, label, file url, licence url. All are under the SIL Open Font License 1.1. */
    public static final String[][] FREE = {
            {"dl:tajawal", "تجوّل (Tajawal)", "https://raw.githubusercontent.com/google/fonts/main/ofl/tajawal/Tajawal-Medium.ttf", "https://raw.githubusercontent.com/google/fonts/main/ofl/tajawal/OFL.txt"},
            {"dl:cairo", "القاهرة (Cairo)", "https://raw.githubusercontent.com/google/fonts/main/ofl/cairo/Cairo%5Bslnt%2Cwght%5D.ttf", "https://raw.githubusercontent.com/google/fonts/main/ofl/cairo/OFL.txt"},
            {"dl:plex", "آي بي إم بلكس (IBM Plex Sans Arabic)", "https://raw.githubusercontent.com/google/fonts/main/ofl/ibmplexsansarabic/IBMPlexSansArabic-Regular.ttf", "https://raw.githubusercontent.com/google/fonts/main/ofl/ibmplexsansarabic/OFL.txt"},
            {"dl:naskh", "نوتو نسخ (Noto Naskh Arabic)", "https://raw.githubusercontent.com/google/fonts/main/ofl/notonaskharabic/NotoNaskhArabic%5Bwght%5D.ttf", "https://raw.githubusercontent.com/google/fonts/main/ofl/notonaskharabic/OFL.txt"},
    };

    private static final Map<String, Typeface> CACHE = new HashMap<>();

    public static File dir(Context c) { File d = new File(c.getFilesDir(), "fonts"); d.mkdirs(); return d; }
    public static File fileFor(Context c, String id) {
        if (id.startsWith("dl:")) return new File(dir(c), id.substring(3) + ".ttf");
        if (id.startsWith("file:")) return new File(dir(c), id.substring(5));
        return null;
    }
    public static boolean available(Context c, String id) {
        if (id == null) return false;
        if (id.startsWith("dl:") || id.startsWith("file:")) { File f = fileFor(c, id); return f != null && f.exists() && f.length() > 1000; }
        return true;
    }

    /** Typeface for a font id: system, bold, app («خط الكيبورد»), ayman («خط إيفون»), dl:x, file:name. */
    public static synchronized Typeface get(Context c, String id, boolean bold) {
        if (id == null) id = "system";
        String k = id + (bold ? "|b" : "");
        Typeface t = CACHE.get(k);
        if (t != null) return t;
        switch (id) {
            case "system": t = bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT; break;
            case "bold": t = Typeface.DEFAULT_BOLD; break;
            case "app":
                // «خط الكيبورد»: a downloaded Tajawal if present, else the system sans in medium weight
                t = available(c, "dl:tajawal") ? fromFile(fileFor(c, "dl:tajawal")) : Typeface.create("sans-serif-medium", Typeface.NORMAL);
                if (bold) t = Typeface.create(t, Typeface.BOLD);
                break;
            case "ayman":
                // «خط إيفون»: closest open look is IBM Plex Sans Arabic (when downloaded), else the system sans
                t = available(c, "dl:plex") ? fromFile(fileFor(c, "dl:plex")) : Typeface.create("sans-serif", Typeface.NORMAL);
                if (bold) t = Typeface.create(t, Typeface.BOLD);
                break;
            default:
                t = available(c, id) ? fromFile(fileFor(c, id)) : null;
                if (t == null) t = bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
                else if (bold) t = Typeface.create(t, Typeface.BOLD);
        }
        if (t == null) t = Typeface.DEFAULT;
        CACHE.put(k, t);
        return t;
    }

    private static Typeface fromFile(File f) {
        try { return Typeface.createFromFile(f); } catch (Throwable e) { return null; }
    }

    public static synchronized void clearCache() { CACHE.clear(); }

    public static String label(Context c, String id) {
        if (id == null || "system".equals(id)) return "خط النظام";
        if ("app".equals(id)) return "خط الكيبورد";
        if ("ayman".equals(id)) return "خط إيفون";
        if ("bold".equals(id)) return "خط النظام العريض";
        for (String[] f : FREE) if (f[0].equals(id)) return f[1];
        if (id.startsWith("file:")) { String n = id.substring(5); int d = n.lastIndexOf('.'); return d > 0 ? n.substring(0, d) : n; }
        return id;
    }

    public interface Progress { void on(int percent, boolean done, String error); }

    /** Downloads url into dest on a worker thread; progress is reported on the main thread. */
    public static void download(String url, File dest, Progress p) {
        Handler h = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            File tmp = new File(dest.getPath() + ".part");
            try {
                HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
                con.setConnectTimeout(15000);
                con.setReadTimeout(30000);
                con.setInstanceFollowRedirects(true);
                int code = con.getResponseCode();
                if (code / 100 != 2) throw new Exception("HTTP " + code);
                long len = con.getContentLengthLong(), got = 0;
                File dir = dest.getParentFile();
                if (dir != null) dir.mkdirs();
                try (InputStream in = con.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
                    byte[] buf = new byte[32768];
                    int n, last = -1;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        got += n;
                        int pc = len > 0 ? (int) (got * 100 / len) : -1;
                        if (pc != last) { last = pc; final int fp = pc; h.post(() -> p.on(fp, false, null)); }
                    }
                }
                if (!tmp.renameTo(dest)) throw new Exception("rename");
                h.post(() -> p.on(100, true, null));
            } catch (Throwable e) {
                tmp.delete();
                final String m = e.getMessage();
                h.post(() -> p.on(0, true, m == null ? "خطأ" : m));
            }
        }).start();
    }
}
