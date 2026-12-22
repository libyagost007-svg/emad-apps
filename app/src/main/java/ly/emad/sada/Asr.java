package ly.emad.sada;

import android.content.Context;
import android.os.SystemClock;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * تفريغ المكالمات لنص داخل التلفون (whisper.cpp، نفس محرك «أمر»): بدون نت بعد تنزيل المحرك مرة وحدة.
 * يرجع مقاطع بالتوقيت عشان البحث يوديك للحظة اللي انقالت فيها الكلمة.
 */
public final class Asr {
    private Asr() {}

    /** نموذج Whisper الصغير المضغوط: نفس اللي مختبر في «أمر» للهجة الليبية. */
    public static final String MODEL_URL = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small-q8_0.bin";
    public static final long MODEL_MIN_BYTES = 200L * 1024 * 1024;
    static final String PROMPT = "مكالمة هاتفية باللهجة الليبية. السلام عليكم، كيف حالك، باهي، توا، الحوالة، المصرف.";

    private static native long nInit(String path);
    private static native void nFree(long ctx);
    private static native byte[] nSegments(long ctx, float[] pcm, int n, String prompt, int threads, int audioCtx, boolean fallback);

    private static boolean loaded;
    private static long ctx;
    public static volatile String lastError;

    /** مقطع كلام بالتوقيت (مل ثانية). */
    public static final class Seg {
        public final long t0, t1;
        public final String text;
        public Seg(long t0, long t1, String text) { this.t0 = t0; this.t1 = t1; this.text = text; }
    }

    public interface Progress { void on(long done, long total); }

    static synchronized boolean libOk() {
        if (loaded) return true;
        try { System.loadLibrary("sadaasr"); loaded = true; }
        catch (Throwable t) { lastError = "المكتبة: " + t; }
        return loaded;
    }

    public static File modelFile(Context c) { return new File(c.getApplicationContext().getNoBackupFilesDir(), "asr.bin"); }

    public static boolean modelReady(Context c) {
        File f = modelFile(c);
        return f.exists() && f.length() >= MODEL_MIN_BYTES;
    }

    /** ينزّل المحرك مرة وحدة (قرابة 250 م.ب). يرجع true لو جاهز. */
    public static boolean download(Context c, Progress cb) {
        if (modelReady(c)) return true;
        File f = modelFile(c);
        File tmp = new File(f.getPath() + ".part");
        HttpURLConnection con = null;
        try {
            String url = MODEL_URL;
            for (int hop = 0; hop < 6; hop++) { // تحويلات huggingface
                con = (HttpURLConnection) new URL(url).openConnection();
                con.setInstanceFollowRedirects(false);
                con.setConnectTimeout(20000);
                con.setReadTimeout(60000);
                int code = con.getResponseCode();
                if (code >= 300 && code < 400) {
                    String loc = con.getHeaderField("Location");
                    con.disconnect();
                    if (loc == null) break;
                    url = new URL(new URL(url), loc).toString();
                    continue;
                }
                break;
            }
            if (con == null || con.getResponseCode() != 200) { lastError = "تعذّر التنزيل: " + (con == null ? "-" : con.getResponseCode()); return false; }
            long total = con.getContentLengthLong();
            long done = 0;
            try (InputStream in = con.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
                byte[] b = new byte[1 << 16]; int r; long last = 0;
                while ((r = in.read(b)) > 0) {
                    out.write(b, 0, r);
                    done += r;
                    if (cb != null && done - last > (1 << 20)) { cb.on(done, total); last = done; }
                }
            }
            if (tmp.length() < MODEL_MIN_BYTES || (total > 0 && tmp.length() != total)) { lastError = "الملف ناقص"; tmp.delete(); return false; }
            if (!tmp.renameTo(f)) { lastError = "ما قدرتش نحفظ المحرك"; return false; }
            if (cb != null) cb.on(f.length(), f.length());
            return true;
        } catch (Exception e) {
            lastError = "التنزيل: " + e.getMessage();
            return false;
        } finally {
            if (con != null) con.disconnect();
        }
    }

    /** المحرك مبني لمعالجات ARM فيها dotprod و fp16 و i8mm (زي سنابدراقون 8 إيليت). نتأكدوا قبل التشغيل بدل ما يقفل التطبيق. */
    static String cpuProblem() {
        try {
            String abi = android.os.Build.SUPPORTED_ABIS.length > 0 ? android.os.Build.SUPPORTED_ABIS[0] : "";
            if (!abi.startsWith("arm64")) return null;
            String info = new String(java.nio.file.Files.readAllBytes(new File("/proc/cpuinfo").toPath()));
            StringBuilder miss = new StringBuilder();
            for (String f : new String[]{"asimddp", "fphp", "i8mm"}) if (!info.contains(" " + f)) miss.append(f).append(' ');
            return miss.length() == 0 ? null : "معالج الجوال ناقصه: " + miss.toString().trim();
        } catch (Throwable t) { return null; }
    }

    static synchronized boolean ready(Context c) {
        if (ctx != 0) return true;
        String cpu = cpuProblem();
        if (cpu != null) { lastError = cpu; Diag.log(c, "تفريغ", cpu); return false; }
        if (!libOk() || !modelReady(c)) return false;
        ctx = nInit(modelFile(c).getPath());
        if (ctx == 0) lastError = "المحرك ما تحمّلش";
        return ctx != 0;
    }

    static int threads() {
        int n = Runtime.getRuntime().availableProcessors();
        return n <= 4 ? Math.max(1, n - 1) : Math.min(6, n - 2);
    }

    /** إعادة المحاولة بحرارة أعلى لما يتلخبط Whisper (أبطأ). يتحدد من قياس السرعة. */
    static boolean FALLBACK = false;

    public interface Partial { void on(List<Seg> newSegs); }

    /** يحافظ على التوافق مع الاستدعاءات القديمة. */
    public static List<Seg> transcribe(Context c, float[] pcm16k, Progress cb) { return transcribe(c, pcm16k, cb, null); }

    /**
     * صوت 16 كيلوهرتز ← مقاطع بالتوقيت. يمشي بأجزاء 30 ثانية (نفس نافذة Whisper) عشان الكلام يطلع أول بأول،
     * والأجزاء الساكتة (ما فيهاش كلام) تتخطى بدون ما تاخذ وقت.
     */
    public static synchronized List<Seg> transcribe(Context c, float[] pcm16k, Progress cb, Partial part) {
        if (!ready(c)) return null;
        List<Seg> out = new ArrayList<>();
        final int chunk = 16000 * 30;
        long t = SystemClock.uptimeMillis();
        int skipped = 0;
        for (int at = 0, n; at < pcm16k.length; at += n) {
            n = cutPoint(pcm16k, at, chunk);
            if (n < 16000 / 2) break;
            if (quiet(pcm16k, at, n)) { skipped++; if (cb != null) cb.on(at + n, pcm16k.length); continue; }
            float[] part0 = new float[Math.max(n, 16000)];
            System.arraycopy(pcm16k, at, part0, 0, n);
            // الأجزاء القصيرة: نافذة ترميز أصغر = أسرع بكثير (1500 = 30 ث كاملة)
            int actx = n >= 16000 * 20 ? 0 : Math.min(1500, (int) (n / 16000.0 * 50) + 128);
            byte[] raw = nSegments(ctx, part0, part0.length, PROMPT, threads(), actx, FALLBACK);
            long off = at * 1000L / 16000;
            List<Seg> got = new ArrayList<>();
            for (String line : new String(raw, StandardCharsets.UTF_8).split("\n")) {
                String[] x = line.split("\t", 3);
                if (x.length < 3) continue;
                String txt = clean(x[2]);
                if (txt.isEmpty()) continue;
                try {
                    got.add(new Seg(off + Long.parseLong(x[0]) * 10, off + Long.parseLong(x[1]) * 10, txt));
                } catch (NumberFormatException ignore) {}
            }
            out.addAll(got);
            if (part != null && !got.isEmpty()) part.on(got);
            if (cb != null) cb.on(at + n, pcm16k.length);
        }
        android.util.Log.i("SadaAsr", "transcribed " + (pcm16k.length / 16) + "ms audio in " + (SystemClock.uptimeMillis() - t)
                + "ms, " + out.size() + " segments, skipped " + skipped + " quiet chunks, threads=" + threads());
        return out;
    }

    /** نهاية الجزء عند أهدأ لحظة في آخر 4 ثواني من النافذة (حتى ما تنقسمش كلمة بين جزئين). */
    static int cutPoint(float[] a, int at, int chunk) {
        int left = a.length - at;
        if (left <= chunk) return left;
        int win = 1600, from = at + chunk - 16000 * 4, best = at + chunk;
        double bestE = Double.MAX_VALUE;
        for (int s = from; s + win <= at + chunk; s += win / 2) {
            double e = 0;
            for (int i = s; i < s + win; i += 2) e += a[i] * a[i];
            if (e < bestE) { bestE = e; best = s + win / 2; }
        }
        return best - at;
    }

    /** جزء ساكت: أعلى صوت فيه أقل من ~1% من الأقصى. */
    static boolean quiet(float[] a, int at, int n) {
        float pk = 0;
        for (int i = at; i < at + n; i += 4) { float v = Math.abs(a[i]); if (v > pk) pk = v; }
        return pk < 0.004f;
    }

    /** نشيلوا الجمل اللي يخترعها Whisper في السكوت والضجة. */
    static String clean(String s) {
        if (s == null) return "";
        String t = s.replaceAll("\\[[^\\]]*\\]|\\([^)]*\\)|♪", " ");
        for (String junk : new String[]{"ترجمة نانسي قنقر", "نانسي قنقر", "اشتركوا في القناة", "اشترك في القناة", "شكرا للمشاهدة", "شكراً للمشاهدة",
                "شكرا على المشاهدة", "موسيقى", "تابعونا", "لا تنسوا الاشتراك", "Thank you", "thank you", "Subtitles by"}) t = t.replace(junk, " ");
        return t.replaceAll("\\s+", " ").trim();
    }
}
