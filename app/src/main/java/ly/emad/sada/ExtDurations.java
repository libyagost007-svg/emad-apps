package ly.emad.sada;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import org.json.JSONObject;

import java.io.File;
import java.util.List;

/**
 * مدة تسجيلات كيوب وسامسونج: نحسبوها مرة وحدة لكل ملف ونحفظوها، في الخلفية،
 * بدل ما نفتحوا 2500 ملف كل ما تنفتح الشاشة.
 */
public final class ExtDurations {
    private ExtDurations() {}

    private static JSONObject mem;

    private static File file(Context c) { return new File(c.getFilesDir(), "ext_durations.json"); }

    private static synchronized JSONObject root(Context c) {
        if (mem != null) return mem;
        try {
            File f = file(c);
            mem = f.exists() ? new JSONObject(Io.readText(f)) : new JSONObject();
        } catch (Exception e) { mem = new JSONObject(); }
        return mem;
    }

    static String key(Rec r) { return r.file + "#" + r.sizeBytes; }

    /** يحط المدد المعروفة. يرجع كم وحدة ناقصة. */
    static synchronized int apply(Context c, List<Rec> list) {
        JSONObject o = root(c);
        int missing = 0;
        for (Rec r : list) {
            if (!r.external) continue;
            long d = o.optLong(key(r), -1);
            if (d >= 0) r.durationMs = d; else missing++;
        }
        return missing;
    }

    /** يحسب الناقص لين الوقت يخلص. يرجع كم وحدة انحسبت. */
    static int fill(Context c, List<Rec> list, long budgetMs) {
        long end = System.currentTimeMillis() + budgetMs;
        int done = 0;
        for (Rec r : list) {
            if (!r.external || System.currentTimeMillis() > end) continue;
            synchronized (ExtDurations.class) { if (root(c).has(key(r))) continue; }
            long d = measure(c, r.file);
            synchronized (ExtDurations.class) {
                try { root(c).put(key(r), d); } catch (Exception ignore) {}
            }
            r.durationMs = d;
            done++;
            if (done % 100 == 0) save(c);
        }
        if (done > 0) save(c);
        return done;
    }

    private static synchronized void save(Context c) {
        try { Io.writeText(file(c), root(c).toString()); } catch (Exception ignore) {}
    }

    static long measure(Context c, String path) {
        MediaMetadataRetriever m = new MediaMetadataRetriever();
        try {
            if (path.startsWith("content://")) m.setDataSource(c, Uri.parse(path));
            else m.setDataSource(path);
            String d = m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            return d != null ? Long.parseLong(d) : 0;
        } catch (Exception e) {
            return 0;
        } finally {
            try { m.release(); } catch (Exception ignore) {}
        }
    }
}
