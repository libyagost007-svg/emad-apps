package ly.emad.amr;

import android.content.Context;
import android.os.SystemClock;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * محرك الكلام الداخلي: نموذج Whisper عربي داخل التطبيق نفسه (whisper.cpp).
 * ما يعتمدش على محرك قوقل ولا سامسونج ولا النت: نفس النتيجة على أي تلفون.
 */
final class Asr {
    private Asr() {}

    static final String ASSET = "asr.bin";
    static final int RATE = 16000;

    private static native long nInit(String path);
    private static native void nFree(long ctx);
    private static native String nInfo();
    /** توقيت آخر فهم من المحرك نفسه: {encode, decode, batchd, prompt} بالملي ثانية. */
    private static native float[] nTimings(long ctx);
    static float[] timings() { return ctx == 0 ? null : nTimings(ctx); }
    /** للتجارب: عدد خيوط ثابت بدل الحساب التلقائي (0 = تلقائي). */
    static volatile int forceThreads;

    /** قدرات المعالج اللي يستعملها المحرك (للتقرير والاختبار). */
    static String info() { return libOk() ? nInfo() + " · threads " + threads() : "المكتبة مش محمّلة"; }
    private static native byte[] nFull(long ctx, float[] pcm, int n, String prompt, int threads, int beam, int audioCtx, int limitMs);

    private static boolean loaded;
    private static long ctx;
    static volatile String lastError;
    static volatile long loadMs, lastMs;

    static synchronized boolean libOk() {
        if (loaded) return true;
        try { System.loadLibrary("amrjni"); loaded = true; }
        catch (Throwable t) { lastError = "المكتبة: " + t; }
        return loaded;
    }

    /** النموذج موجود داخل التطبيق؟ */
    static boolean bundled(Context c) {
        try (InputStream in = c.getAssets().open(ASSET)) { return in.read() >= 0; } catch (Exception e) { return false; }
    }

    /** ننسخوا النموذج من داخل التطبيق لذاكرته مرة وحدة، ونحمّلوه في الذاكرة ويقعد جاهز. */
    static synchronized boolean ready(Context c) {
        if (ctx != 0) return true;
        if (!libOk()) return false;
        long t = SystemClock.uptimeMillis();
        try {
            File f = new File(c.getApplicationContext().getNoBackupFilesDir(), ASSET);
            long want = c.getAssets().openFd(ASSET).getLength();
            if (!f.exists() || f.length() != want) {
                File tmp = new File(f.getPath() + ".tmp");
                try (InputStream in = c.getAssets().open(ASSET); OutputStream out = new FileOutputStream(tmp)) {
                    byte[] b = new byte[1 << 20]; int r;
                    while ((r = in.read(b)) > 0) out.write(b, 0, r);
                }
                if (!tmp.renameTo(f)) { lastError = "ما قدرتش نجهز ملف النموذج"; return false; }
            }
            ctx = nInit(f.getPath());
            if (ctx == 0) { lastError = "النموذج ما تحمّلش"; return false; }
        } catch (Exception e) { lastError = "النموذج: " + e; return false; }
        loadMs = SystemClock.uptimeMillis() - t;
        return true;
    }

    /** نجهزوا المحرك في الخلفية (أول ما تضغط، وانت تتكلم). */
    static void warm(Context c) {
        final Context app = c.getApplicationContext();
        new Thread(() -> { try { ready(app); } catch (Throwable ignored) { } }, "asr-warm").start();
    }

    static int threads() {
        if (forceThreads > 0) return forceThreads;
        return threadsFor(Runtime.getRuntime().availableProcessors());
    }

    static int threadsFor(int n) {
        // خيوط المحرك تستنى بعضها بعد كل خطوة (دوران بدون راحة). لو خيط واحد ما لقاش نواة فاضية يتعطل الكل:
        // على المحاكي (4 أنوية) 4 خيوط والجهاز مشغول = 16–50 ثانية بدل 3، و6 خيوط = 100 ثانية.
        // 3.1 كانت تستعمل 6 من 8 على التلفون، وتسجيل الشاشة أو أي شغل ثاني يخليها تعلق. توا: النص بالكثير، ولين 4.
        return n <= 4 ? Math.max(1, n - 2) : Math.min(4, n / 2);
    }

    static final String PROMPT_CMD = "اتصل بعبد العظيم. ابعت لخالد على الواتس قوله نجي بعد شوية. افتح الواتساب. شغل الكشاف. ارسل.";
    /** نفس الجملة + تردد ومجاملات ليبية (يخلي المحرك يكتب «امم» و«طيب» لوحدهم مش ملصوقين بالفعل). */
    static final String PROMPT_LEAD = "امم، طيب، اسمع يا خوي. ";
    static final String PROMPT_TAIL = " طفي الواي فاي. دقلي على ماما لو سمحت.";

    /** جملة التوجيه للأوامر: الأساس + أسماء اللي تكلمهم أكثر (لو MODE يسمح). */
    static String promptFor(Context c) {
        String p = PROMPT_LEAD + PROMPT_CMD + PROMPT_TAIL;
        if (!PROMPT_NAMES) return p;
        try {
            String names = People.topNames(c, 16);
            if (!names.isEmpty()) p = p + " " + names + ".";
        } catch (RuntimeException ignored) { }
        return p;
    }

    /** المختبر يقرر: أسماء اللي تكلمهم في جملة التوجيه. */
    // المختبر: الأسماء في التوجيه زادت شوية (46% ← 49%) لكن خلت المحرك يسمع «عبودي» «عبد» ويتصل بغلط على المحاكي.
    // الاتصال بشخص غلط أخطر من «ما فهمتش»، فمطفية.
    static boolean PROMPT_NAMES = false;

    static final String PROMPT_ANSWER = "ارسل. لا. باهي. ابعت. نفذ.";

    /** أقصى وقت لفهم أمر، ولجواب قصير (بعده المحرك يتوقف والتطبيق يقولك عاود، ما يعلقش).
     *  شبكة أمان بس: على التلفون الأمر ياخذ ثانية أو ثنتين، لكن المحاكي البطيء ياخذ لين 10 ثواني وما نبوش نقطعوا فهم صحيح. */
    static final int LIMIT_MS = 25000, ANSWER_LIMIT_MS = 15000;
    /** للتجارب: حد وقت مختلف (0 = العادي). */
    static volatile int limitOverride;
    /** آخر فهم وقف لأن الوقت خلص. */
    static volatile boolean timedOut;
    /** توقيت آخر فهم بالتفصيل (للتقرير). */
    static volatile String lastTiming = "";

    static String hear(Context c, float[] pcm, int n, String prompt) { return hear(c, pcm, n, prompt, LIMIT_MS); }

    /** الشاشة تستنى المحرك بالكثير هذا (حده + وقت التحميل وخطوة ما تتقطعش)، وبعدين تقول عاود. */
    static long uiLimitMs() { return (limitOverride > 0 ? limitOverride : LIMIT_MS) + 5000L; }

    /** الصوت ← كلام. يرجع "" لو ما فيش كلام، وnull لو صار خطأ أو خلص الوقت (timedOut). */
    static synchronized String hear(Context c, float[] pcm, int n, String prompt, int limitMs) {
        int tid = android.os.Process.myTid(), oldPrio = 0;
        boolean prioSet = false;
        try {
            oldPrio = android.os.Process.getThreadPriority(tid);
            // خيوط المحرك ترث الأولوية: ما يقطعهاش النظام وسط الخطوة (المحاكي المشغول: 16 ثانية ← أقل من 4)
            try { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO); prioSet = true; }
            catch (RuntimeException e) {
                try { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DISPLAY); prioSet = true; } catch (RuntimeException ignored) { }
            }
            return hearIn(c, pcm, n, prompt, limitOverride > 0 ? limitOverride : limitMs);
        } finally {
            if (prioSet) try { android.os.Process.setThreadPriority(oldPrio); } catch (RuntimeException ignored) { }
        }
    }

    private static String hearIn(Context c, float[] pcm, int n, String prompt, int limitMs) {
        lastMs = 0; timedOut = false; lastTiming = ""; lastError = null;
        int[] cut = Vad.trim(pcm, n);
        if (cut == null) return "";
        if (!ready(c)) return null;
        float vr = Vad.voicedRatio(pcm, cut[0], cut[1]);
        lastVoiced = vr;
        if (vr < Vad.MIN_VOICED) {
            android.util.Log.i("AmrAsr", "no voice: " + ((cut[1] - cut[0]) / 16) + "ms, voiced " + vr + " ← ضجة، ما نعطوهاش للمحرك");
            return "";
        }
        long t = SystemClock.uptimeMillis();
        // كلام طويل (مهام كثيرة): نقطعوه عند الوقفات، كل قطعة لوحدها (نافذة المحرك 30 ثانية)
        java.util.List<int[]> parts = Vad.chunks(pcm, cut[0], cut[1], RATE * 95 / 10, RATE * 25);
        StringBuilder all = new StringBuilder();
        for (int[] pt : parts) {
            long left = limitMs - (SystemClock.uptimeMillis() - t);
            if (left <= 0) { timedOut = true; break; }
            int len = pt[1] - pt[0];
            float[] seg = new float[Math.max(len, RATE)]; // أقل من ثانية: نكمّلوها سكوت
            System.arraycopy(pcm, pt[0], seg, 0, len);
            // أوامر قصيرة: نافذة 10 ثواني بدل 30 (المختبر: أسرع وأدق)، والأطول بالنافذة الكاملة
            int ac = seg.length <= RATE * 95 / 10 ? 512 : 0;
            byte[] b = nFull(ctx, seg, seg.length, prompt, threads(), 1, ac, (int) left);
            String raw = new String(b, StandardCharsets.UTF_8);
            float[] tm = nTimings(ctx);
            if (tm != null && tm.length == 4) lastTiming = String.format(java.util.Locale.ROOT, "ترميز %.0fms · كلمة %.0fms · %d خيوط", tm[0], tm[1], threads());
            if (raw.startsWith("\u0002timeout")) { timedOut = true; break; }
            float[] conf = meta(raw);
            String piece = clean(stripMeta(raw));
            // المحرك نفسه مش متأكد إن فيه كلام: ضجة، ما نصدقوش اللي كتبه (ممكن يكون من جملة التوجيه)
            boolean noise = conf != null && (conf[0] > NO_SPEECH || conf[1] < MIN_P);
            android.util.Log.i("AmrAsr", "hear part " + (seg.length / 16) + "ms (ac " + ac + ") → «" + piece + "»"
                    + (conf != null ? String.format(java.util.Locale.ROOT, " nsp %.2f p %.2f", conf[0], conf[1]) : "") + (noise ? " ← ضجة، نتجاهله" : ""));
            lastConf = conf;
            if (noise) continue;
            if (!piece.isEmpty()) all.append(all.length() > 0 ? " " : "").append(piece);
        }
        lastMs = SystemClock.uptimeMillis() - t;
        if (timedOut) {
            lastError = "خلص الوقت (" + limitMs / 1000 + " ثواني) · " + lastTiming;
            android.util.Log.w("AmrAsr", "hear stopped after " + lastMs + "ms: " + lastError);
            return null;
        }
        android.util.Log.i("AmrAsr", "hear " + ((cut[1] - cut[0]) / 16) + "ms audio in " + parts.size() + " parts → " + lastMs + "ms (" + threads() + " threads, voiced " + vr + ")");
        return all.toString();
    }

    /** أكثر من هذا احتمال «ما فيش كلام»، أو أقل من هذا متوسط ثقة الكلمات: نعتبروه ضجة. */
    static final float NO_SPEECH = 0.6f, MIN_P = 0.30f;
    static volatile float[] lastConf;
    static volatile float lastVoiced = -1;

    /** {احتمال ما فيش كلام، متوسط ثقة الكلمات} من أول النص، أو null. */
    static float[] meta(String raw) {
        if (raw == null || raw.isEmpty() || raw.charAt(0) != '\u0001') return null;
        int e = raw.indexOf('\u0001', 1);
        if (e < 0) return null;
        String[] p = raw.substring(1, e).trim().split(" ");
        try { return new float[]{Float.parseFloat(p[0]), Float.parseFloat(p[1])}; } catch (RuntimeException x) { return null; }
    }

    static String stripMeta(String raw) {
        if (raw == null || raw.isEmpty() || raw.charAt(0) != '\u0001') return raw;
        int e = raw.indexOf('\u0001', 1);
        return e < 0 ? raw : raw.substring(e + 1);
    }

    /** نشيلوا التنقيط والجمل اللي يخترعها Whisper لما يكون فيه سكوت أو ضجة. */
    static String clean(String s) {
        if (s == null) return "";
        String t = s.replaceAll("\\[[^\\]]*\\]|\\([^)]*\\)|♪", " ");
        for (String junk : new String[]{"ترجمة نانسي قنقر", "نانسي قنقر", "اشتركوا في القناة", "اشترك في القناة", "شكرا للمشاهدة", "شكراً للمشاهدة",
                "شكرا على المشاهدة", "موسيقى", "تابعونا", "لا تنسوا الاشتراك", "Thank you", "thank you", "Subtitles by"}) t = t.replace(junk, " ");
        t = t.replaceAll("[.،,!؟?؛:«»\"…]", " ").replaceAll("\\s+", " ").trim();
        return t;
    }
}
