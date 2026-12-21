package ly.emad.zil;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;

/**
 * يحفظ نسخة من صور وفيديوهات وصوتيات ومستندات واتساب أول ما تتنزل، فلو المرسل حذفها تبقى عندك.
 * يحتاج إذن «الوصول لكل الملفات». يشتغل بس لو التنزيل التلقائي في واتساب شغّال.
 */
final class Saver {
    private static Handler worker;

    private Saver() {}

    private static synchronized Handler worker() {
        if (worker == null) {
            HandlerThread t = new HandlerThread("zil-saver");
            t.start();
            worker = new Handler(t.getLooper());
        }
        return worker;
    }

    static void scanSoon(Context c, long delayMs) {
        Context app = c.getApplicationContext();
        worker().postDelayed(() -> {
            try { scan(app); } catch (RuntimeException e) { Log.w("Zil", "scan", e); }
        }, delayMs);
    }

    static boolean allowed() { return Environment.isExternalStorageManager(); }

    /** مجلدات الوسائط لواتساب وواتساب أعمال. */
    static File[] roots() {
        File base = Environment.getExternalStorageDirectory();
        return new File[]{
                new File(base, "Android/media/" + Listener.WA + "/WhatsApp/Media"),
                new File(base, "Android/media/" + Listener.WB + "/WhatsApp Business/Media"),
                new File(base, "WhatsApp/Media"),
        };
    }

    /** يرجع عدد الملفات الجديدة اللي انحفظت. */
    static synchronized int scan(Context c) {
        if (!allowed()) return 0;
        SharedPreferences p = c.getSharedPreferences("zil", Context.MODE_PRIVATE);
        long since = p.getLong("mediaSince", 0);
        if (since == 0) {
            // أول مرة: ما ننسخوش كل تاريخ واتساب، بس آخر يوم
            since = System.currentTimeMillis() - 86_400_000L;
            p.edit().putLong("mediaSince", since).apply();
        }
        long maxVideo = p.getInt("maxVideoMb", 50) * 1024L * 1024L;
        boolean videos = p.getBoolean("saveVideo", true);
        int saved = 0;
        for (File root : roots()) {
            File[] dirs = root.listFiles();
            if (dirs == null) continue;
            String pkg = root.getPath().contains(Listener.WB) ? Listener.WB : Listener.WA;
            for (File d : dirs) {
                String kind = kindOfDir(d.getName());
                if (kind == null || (!videos && Parse.VIDEO.equals(kind))) continue;
                saved += walk(c, d, kind, pkg, since, maxVideo, 0);
            }
        }
        if (saved > 0) c.sendBroadcast(new android.content.Intent(Main.CHANGED).setPackage(c.getPackageName()));
        return saved;
    }

    static String kindOfDir(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.startsWith(".")) return null; // .Statuses والمخفي
        if (n.contains("voice notes")) return Parse.VOICE;
        if (n.contains("images")) return Parse.IMAGE;
        if (n.contains("video notes") || n.contains("video")) return Parse.VIDEO;
        if (n.contains("documents")) return Parse.DOC;
        if (n.contains("audio")) return Parse.VOICE;
        return null;
    }

    private static int walk(Context c, File dir, String kind, String pkg, long since, long maxVideo, int depth) {
        File[] files = dir.listFiles();
        if (files == null || depth > 2) return 0;
        int n = 0;
        for (File f : files) {
            if (f.isDirectory()) {
                String name = f.getName();
                // اللي أرسلته أنت، والخاص، والمخفي: ما يلزمش
                if (name.equals("Sent") || name.equals("Private") || name.startsWith(".")) continue;
                if (f.lastModified() < since - 7 * 86_400_000L) continue;
                n += walk(c, f, kind, pkg, since, maxVideo, depth + 1);
                continue;
            }
            if (f.getName().startsWith(".") || f.getName().endsWith(".nomedia")) continue;
            if (f.lastModified() < since || f.length() == 0) continue;
            if (Parse.VIDEO.equals(kind) && f.length() > maxVideo) continue;
            if (System.currentTimeMillis() - f.lastModified() < 1500) continue; // لسه يتنزل
            Db db = Db.get(c);
            if (db.hasSource(f.getAbsolutePath())) continue;
            File out = new File(new File(c.getFilesDir(), "media/" + kind), f.getName());
            out.getParentFile().mkdirs();
            if (out.exists()) out = new File(out.getParentFile(), f.lastModified() + "_" + f.getName());
            try {
                copy(f, out);
                out.setLastModified(f.lastModified());
                if (db.addMedia(out.getAbsolutePath(), f.getAbsolutePath(), kind, pkg, f.lastModified(), f.length())) n++;
            } catch (IOException e) {
                Log.w("Zil", "copy " + f, e);
                out.delete();
            }
        }
        return n;
    }

    static void copy(File from, File to) throws IOException {
        try (InputStream in = new FileInputStream(from); OutputStream out = new FileOutputStream(to)) {
            byte[] buf = new byte[64 * 1024];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
        }
    }
}
