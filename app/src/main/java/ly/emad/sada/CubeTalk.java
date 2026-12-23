package ly.emad.sada;

import android.content.Context;

import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * ملفات كيوب وسامسونج: نعرضوهم زي ما هم، بدون ما نفكوا أي ملف ولا نخبّوا أي شي.
 * الشي الوحيد اللي ناخذوه: الشريحة اللي طلعت منها المكالمة، من سجل المكالمات (نفس الرقم وقريب من وقت الملف).
 * هذا قراية سجل بس، ما فيهاش فك صوت، فما تاكلش بطارية. كل ملف ينفحص مرة وحدة والنتيجة تنحفظ.
 */
public final class CubeTalk {
    private CubeTalk() {}

    private static JSONObject mem;
    private static final java.util.concurrent.atomic.AtomicBoolean running = new java.util.concurrent.atomic.AtomicBoolean();

    private static File file(Context c) { return new File(c.getFilesDir(), "cube_sim.json"); }

    private static synchronized JSONObject root(Context c) {
        if (mem != null) return mem;
        try {
            File f = file(c);
            mem = f.exists() ? new JSONObject(Io.readText(f)) : new JSONObject();
        } catch (Exception e) { mem = new JSONObject(); }
        // ملف الفحص القديم (فيه رنين/كلام) ما عاد يلزمش
        try { new File(c.getFilesDir(), "cube_talk.json").delete(); } catch (Exception ignore) {}
        return mem;
    }

    private static synchronized void save(Context c) {
        try { Io.writeText(file(c), root(c).toString()); } catch (Exception ignore) {}
    }

    static String key(Rec r) { return r.file + "#" + r.sizeBytes; }

    static boolean wanted(Rec r) {
        return r.external && ("كيوب".equals(r.source) || "سامسونج".equals(r.source));
    }

    /** يحط الشريحة المعروفة. ما يخبّي حتى ملف (talk يقعد -1). يرجّع كم ملف ما انفحصش. */
    static synchronized int apply(Context c, List<Rec> list) {
        JSONObject o = root(c);
        int missing = 0;
        for (Rec r : list) {
            if (!wanted(r)) continue;
            r.talk = -1;
            if (!o.has(key(r))) { missing++; continue; }
            String v = o.optString(key(r), "");
            if (!v.isEmpty()) r.sim = v;
        }
        return missing;
    }

    /** الشريحة من سجل المكالمات للملفات الناقصة. قراية سجل بس، بدون فك أي ملف. */
    static int fill(Context c, List<Rec> list) {
        if (!running.compareAndSet(false, true)) return 0;
        int done = 0;
        long t0 = System.currentTimeMillis();
        try {
            List<Rec> todo = new ArrayList<>();
            synchronized (CubeTalk.class) {
                JSONObject o = root(c);
                for (Rec r : list) if (wanted(r) && !o.has(key(r))) todo.add(r);
            }
            if (todo.isEmpty()) return 0;
            CallIdx idx = CallIdx.load(c);
            for (Rec r : todo) {
                CallIdx.Hit h = idx.find(r.number, r.time);
                String sim = h != null && h.acc != null ? h.acc : "";
                if (!sim.isEmpty()) r.sim = sim;
                synchronized (CubeTalk.class) { try { root(c).put(key(r), sim); } catch (Exception ignore) {} }
                done++;
            }
            save(c);
            Diag.log(c, "كيوب", "الشريحة لـ" + done + " ملف من سجل المكالمات، بدون فك، في " + (System.currentTimeMillis() - t0) + " مل");
        } finally {
            running.set(false);
        }
        return done;
    }

    /** سجل المكالمات مقروي مرة وحدة للفحص كله. */
    static final class CallIdx {
        static final class Hit { long start; long durSec; String acc; String key; }
        final List<Hit> all = new ArrayList<>();

        static CallIdx load(Context c) {
            CallIdx x = new CallIdx();
            if (androidx.core.content.ContextCompat.checkSelfPermission(c, android.Manifest.permission.READ_CALL_LOG)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) return x;
            try (android.database.Cursor cur = c.getContentResolver().query(android.provider.CallLog.Calls.CONTENT_URI,
                    new String[]{android.provider.CallLog.Calls.NUMBER, android.provider.CallLog.Calls.DATE,
                            android.provider.CallLog.Calls.DURATION, android.provider.CallLog.Calls.PHONE_ACCOUNT_ID},
                    null, null, null)) {
                while (cur != null && cur.moveToNext()) {
                    Hit h = new Hit();
                    h.key = Phone.key(cur.getString(0));
                    h.start = cur.getLong(1);
                    h.durSec = cur.getLong(2);
                    h.acc = cur.getString(3);
                    if (!h.key.isEmpty()) x.all.add(h);
                }
            } catch (Throwable ignore) {}
            return x;
        }

        /** نفس الرقم، ووقت الملف (آخر التسجيل تقريباً) بين بداية المكالمة ونهايتها بهامش. */
        Hit find(String number, long fileTime) {
            String k = Phone.key(number);
            if (k.length() < 6 || fileTime <= 0) return null;
            Hit best = null; long bestDiff = Long.MAX_VALUE;
            for (Hit h : all) {
                if (!k.equals(h.key)) continue;
                long end = h.start + h.durSec * 1000L;
                if (fileTime < h.start - 60_000L || fileTime > end + 180_000L) continue;
                long diff = Math.abs(fileTime - end);
                if (diff < bestDiff) { bestDiff = diff; best = h; }
            }
            return best;
        }
    }
}
