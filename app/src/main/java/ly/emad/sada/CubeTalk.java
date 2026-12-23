package ly.emad.sada;

import android.content.Context;

import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * ملفات كيوب: فيها حديث فعلاً ولا رنين بس (اتصلت وما ردّوش)؟
 * 1) سجل المكالمات: نفس الرقم وقريب من وقت الملف — مدة صفر = ما ردّوش، أكثر من صفر = تمت المكالمة.
 *    ومن نفس السطر ناخذوا الشريحة اللي طلعت منها المكالمة.
 * 2) ما لقيناهاش في السجل (قديمة أو مكالمة تطبيق): كاشف الكلام (Silero) على الصوت نفسه —
 *    النغمة والرنين والسكوت ما يحسبهمش كلام.
 * كل ملف ينفحص مرة وحدة بس في الخلفية، والنتيجة تنحفظ. الملفات ما تنمسحش أبداً، تنخفى من القائمة بس.
 */
public final class CubeTalk {
    private CubeTalk() {}

    static final long LONG_CALL_MS = 90_000;   // أطول من هكي أكيد مكالمة (الشبكة تقطع الرنين قبل الدقيقة ونص)
    static final int MIN_SPEECH_MS = 1500;       // أقل كلام يخلّي الملف «فيه حديث»
    static final float VAD_THRESHOLD = 0.5f;

    private static native long nVadInit(String path);
    private static native int nSpeechMs(long v, float[] pcm, int n, float thr);

    private static boolean loaded;
    static {
        try { System.loadLibrary("sadaasr"); loaded = true; } catch (Throwable t) { loaded = false; }
    }

    private static long vad;
    private static JSONObject mem;
    private static final java.util.concurrent.atomic.AtomicBoolean running = new java.util.concurrent.atomic.AtomicBoolean();

    private static File file(Context c) { return new File(c.getFilesDir(), "cube_talk.json"); }

    private static synchronized JSONObject root(Context c) {
        if (mem != null) return mem;
        try {
            File f = file(c);
            mem = f.exists() ? new JSONObject(Io.readText(f)) : new JSONObject();
        } catch (Exception e) { mem = new JSONObject(); }
        return mem;
    }

    private static synchronized void save(Context c) {
        try { Io.writeText(file(c), root(c).toString()); } catch (Exception ignore) {}
    }

    static String key(Rec r) { return r.file + "#" + r.sizeBytes; }

    static boolean wanted(Rec r) {
        return r.external && ("كيوب".equals(r.source) || "سامسونج".equals(r.source));
    }

    /** يحط النتائج المعروفة (فيه حديث/رنين، والشريحة). يرجع كم ملف ما انفحصش. */
    static synchronized int apply(Context c, List<Rec> list) {
        JSONObject o = root(c);
        int missing = 0;
        for (Rec r : list) {
            if (!wanted(r)) continue;
            String v = o.optString(key(r), null);
            if (v == null) { missing++; continue; }
            int bar = v.indexOf('|');
            String t = bar < 0 ? v : v.substring(0, bar);
            if ("كيوب".equals(r.source)) try { r.talk = Integer.parseInt(t); } catch (NumberFormatException ignore) {}
            if (bar >= 0 && bar + 1 < v.length()) r.sim = v.substring(bar + 1);
        }
        return missing;
    }

    /** فحص الناقص (الأحدث أولاً) لين الوقت يخلص. progress ينادى كل شوية حتى القائمة تتحدّث. */
    static int fill(Context c, List<Rec> list, long budgetMs, Runnable progress) {
        if (!running.compareAndSet(false, true)) return 0;
        int done = 0, rings = 0; boolean stopped = false;
        long t0 = System.currentTimeMillis(), lastPost = t0;
        try {
            List<Rec> todo = new ArrayList<>();
            synchronized (CubeTalk.class) {
                JSONObject o = root(c);
                for (Rec r : list) if (wanted(r) && !o.has(key(r))) todo.add(r);
            }
            if (todo.isEmpty()) return 0;
            java.util.Collections.sort(todo, (a, b) -> Long.compare(b.time, a.time));
            CallIdx idx = CallIdx.load(c);
            // 1) الرخيص: سجل المكالمات والمدة بس، بدون فك أي ملف. 2) الغالي (فك وتحليل): بس وصدى قدامك ولا الجوال على الشاحن
            List<Rec> heavy = new ArrayList<>();
            for (Rec r : todo) {
                if (System.currentTimeMillis() - r.time < 30_000) continue; // لسه يتكتب
                int t = cheap(c, r, idx);
                if (t < 0) { heavy.add(r); continue; }
                if ("كيوب".equals(r.source)) { r.talk = t; if (t == 0) rings++; }
                synchronized (CubeTalk.class) {
                    try { root(c).put(key(r), t + "|" + (r.sim == null ? "" : r.sim)); } catch (Exception ignore) {}
                }
                done++;
                if (done % 100 == 0) save(c);
            }
            int light = done;
            for (Rec r : heavy) {
                if (System.currentTimeMillis() - t0 > budgetMs) break;
                if (!allowHeavy(c)) { stopped = true; break; }
                int t = classify(c, r, idx);
                if ("كيوب".equals(r.source)) { r.talk = t; if (t == 0) rings++; }
                synchronized (CubeTalk.class) {
                    try { root(c).put(key(r), t + "|" + (r.sim == null ? "" : r.sim)); } catch (Exception ignore) {}
                }
                done++;
                if (done % 25 == 0) save(c);
                if (progress != null && System.currentTimeMillis() - lastPost > 1500) { lastPost = System.currentTimeMillis(); progress.run(); }
            }
            if (done > 0) {
                save(c);
                Diag.log(c, "كيوب", "فحصت " + done + " ملف (" + (done - light) + " منهم بالتحليل): " + rings + " منهم رنين بس (انخفوا)، في " + (System.currentTimeMillis() - t0) + " مل" + (stopped ? "، ووقفت لين ترجع لصدى ولا تحط الشاحن" : ""));
                if (progress != null) progress.run();
            }
        } finally {
            running.set(false);
        }
        return done;
    }

    /** صدى قدامك على الشاشة؟ (يتحط من MainActivity) */
    static volatile boolean onScreen;

    /** الفك والتحليل يخدموا بس وصدى قدامك ولا الجوال على الشاحن: ما ياكلوش بطارية وأنت مسكّره. */
    static boolean allowHeavy(Context c) {
        if (onScreen) return true;
        try {
            android.content.Intent b = c.registerReceiver(null, new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED));
            int plug = b == null ? 0 : b.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0);
            return plug != 0;
        } catch (Throwable t) { return false; }
    }

    /** بدون فك: من سجل المكالمات ولا من المدة. -1 لو يحتاج تحليل الصوت. */
    static int cheap(Context c, Rec r, CallIdx idx) {
        CallIdx.Hit h = idx.find(r.number, r.time);
        if (h != null) {
            if (h.acc != null && !h.acc.isEmpty()) r.sim = h.acc;
            return h.durSec > 0 ? 1 : 0;
        }
        if (!"كيوب".equals(r.source)) return 1;
        long d = r.durationMs > 0 ? r.durationMs : ExtDurations.measure(c, r.file);
        if (d > LONG_CALL_MS) return 1;
        return -1;
    }

    /** 1 فيه حديث، 0 رنين بس. لو ما قدرناش نعرفوا نعتبروه فيه حديث (يقعد ظاهر). */
    static int classify(Context c, Rec r, CallIdx idx) {
        CallIdx.Hit h = idx.find(r.number, r.time);
        if (h != null) {
            if (h.acc != null && !h.acc.isEmpty()) r.sim = h.acc;
            return h.durSec > 0 ? 1 : 0;
        }
        if (!"كيوب".equals(r.source)) return 1;
        long d = r.durationMs > 0 ? r.durationMs : ExtDurations.measure(c, r.file);
        if (d > LONG_CALL_MS) return 1;
        int ms = speechMs(c, r.file);
        if (ms < 0) return 1;
        return ms >= MIN_SPEECH_MS ? 1 : 0;
    }

    /** كم ملي ثانية كلام في الملف (أول دقيقتين ونص)، أو -1 لو ما قدرناش. */
    static int speechMs(Context c, String path) {
        if (!loaded) return -1;
        try {
            synchronized (CubeTalk.class) {
                if (vad == 0) {
                    String p = Asr.vadPath(c);
                    if (p.isEmpty()) return -1;
                    vad = nVadInit(p);
                    if (vad == 0) return -1;
                }
            }
            AudioEdit.Pcm pcm = AudioEdit.resample(AudioEdit.decode(c, path, LONG_CALL_MS), 16000);
            int n = Math.min(pcm.s.length, (int) (16000L * LONG_CALL_MS / 1000));
            if (n < 1600) return 0;
            float[] f = new float[n];
            for (int i = 0; i < n; i++) f[i] = pcm.s[i] / 32768f;
            synchronized (CubeTalk.class) { return nSpeechMs(vad, f, n, VAD_THRESHOLD); }
        } catch (Throwable t) {
            return -1;
        }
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
