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

    /**
     * Whisper large-v3-turbo (q8، قرابة 870 م.ب). قسناه على مكالمتين بلهجة بنغازي (أصوات ليبية، صوت خط وصوت واتساب،
     * ضجة وسكوت): غلط في 33-36% من الكلمات في الحالتين، مقابل 53-79% للصغير، والمتوسط كان متذبذب (27-58%).
     * وأسرع من المتوسط بفضل كاشف الكلام.
     */
    public static final String MODEL_URL = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-large-v3-turbo-q8_0.bin";
    public static final long MODEL_MIN_BYTES = 800L * 1024 * 1024;
    /** يوجّه المحرك لكلمات لهجة بنغازي (المنطقة الشرقية) وكلمات الشغل في المصرف. */
    static final String PROMPT = "مكالمة هاتفية باللهجة الليبية الشرقية من بنغازي. السلام عليكم، شن الأخبار، شن أحوالك، باهي، توا، هلبا، نبي، نبيك، زعما، لين توا، ما فيش، معليش، ساهل، غدوة، العشية، الحوش، قداش، كان فيه، يا راجل، المصرف، الفرع، الحوالة، المنظومة، السيولة، كشف الحساب، دينار. الرصيد، تعبئة الرصيد، اضغط واحد، اضغط اثنين، باقات الإنترنت، خدمة العملاء، المدار، ليبيانا، الكرت، الشريحة.";

    private static native long nInit(String path);
    private static native void nFree(long ctx);
    private static native byte[] nSegments(long ctx, float[] pcm, int n, String prompt, int threads, int audioCtx, boolean fallback, String vad);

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

    public static File modelFile(Context c) { return new File(c.getApplicationContext().getNoBackupFilesDir(), "asr-turbo.bin"); }

    /** النموذج الصغير القديم (0.90–0.94): نمسحوه بعد ما ينزل المتوسط حتى ما ياخذش مساحة. */
    static void dropOldModel(Context c) {
        for (String n : new String[]{"asr.bin", "asr-medium.bin"})
            try { new File(c.getApplicationContext().getNoBackupFilesDir(), n).delete(); } catch (Throwable ignore) {}
    }

    public static boolean modelReady(Context c) {
        File f = modelFile(c);
        return f.exists() && f.length() >= MODEL_MIN_BYTES;
    }

    /** ينزّل المحرك مرة وحدة (قرابة 870 م.ب). يرجع true لو جاهز. */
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
            if (tmp.length() < MODEL_MIN_BYTES || (total > 0 && tmp.length() != total)) { lastError = "الملف غير مكتمل"; tmp.delete(); return false; }
            if (!tmp.renameTo(f)) { lastError = "تعذّر حفظ المحرك"; return false; }
            dropOldModel(c);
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
            return miss.length() == 0 ? null : "معالج الهاتف ينقصه: " + miss.toString().trim();
        } catch (Throwable t) { return null; }
    }

    static synchronized boolean ready(Context c) {
        if (ctx != 0) return true;
        String cpu = cpuProblem();
        if (cpu != null) { lastError = cpu; Diag.log(c, "تفريغ", cpu); return false; }
        if (!libOk() || !modelReady(c)) return false;
        ctx = nInit(modelFile(c).getPath());
        if (ctx == 0) lastError = "تعذّر تحميل المحرك";
        return ctx != 0;
    }

    static int threads() {
        int n = Runtime.getRuntime().availableProcessors();
        return n <= 4 ? Math.max(1, n - 1) : Math.min(6, n - 2);
    }

    /** إعادة المحاولة بحرارة أعلى لما يتلخبط Whisper (أبطأ). يتحدد من قياس السرعة. */
    static boolean FALLBACK = true;

    /** نموذج كاشف الكلام الصغير (Silero، أقل من ميجا) مرفق مع التطبيق. */
    static String vadPath(Context c) {
        File f = new File(c.getApplicationContext().getNoBackupFilesDir(), "vad.bin");
        try {
            if (!f.exists() || f.length() < 100_000) {
                try (InputStream in = c.getAssets().open("vad.bin"); OutputStream out = new FileOutputStream(f)) {
                    byte[] b = new byte[1 << 16]; int r;
                    while ((r = in.read(b)) > 0) out.write(b, 0, r);
                }
            }
            return f.length() >= 100_000 ? f.getPath() : "";
        } catch (Exception e) { return ""; }
    }

    public interface Partial { void on(List<Seg> newSegs); }

    /** يحافظ على التوافق مع الاستدعاءات القديمة. */
    public static List<Seg> transcribe(Context c, float[] pcm16k, Progress cb) { return transcribe(c, pcm16k, cb, null); }

    /**
     * صوت 16 كيلوهرتز ← مقاطع بالتوقيت. يمشي بأجزاء 30 ثانية (نفس نافذة Whisper) عشان الكلام يطلع أول بأول،
     * والأجزاء الساكتة (ما فيهاش كلام) تتخطى بدون ما تاخذ وقت.
     */
    public static synchronized List<Seg> transcribe(Context c, float[] pcm16k, Progress cb, Partial part) {
        if (!ready(c)) return null;
        // السكوت الطويل (أكثر من ثانية ونص) يتقص لنص ثانية قبل التفريغ: المحرك كان يطيّح الجملة اللي بعد سكوت طويل.
        // وكاشف الكلام (VAD) مقفول: كان يقص مقاطع من الكلام نفسه (ثبت في المختبر: الغلط في الحروف 15-50% بيه، 7-8% بدونه).
        Squeeze sq = Squeeze.of(pcm16k);
        final float[] orig = pcm16k;
        pcm16k = sq.pcm;
        List<Seg> out = new ArrayList<>();
        final int chunk = 16000 * 30;
        long t = SystemClock.uptimeMillis();
        int skipped = 0;
        final String vad = "";
        for (int at = 0, n; at < pcm16k.length; at += n) {
            n = cutPoint(pcm16k, at, chunk);
            if (n < 16000 / 2) break;
            if (quiet(pcm16k, at, n)) { skipped++; if (cb != null) cb.on(at + n, pcm16k.length); continue; }
            float[] part0 = new float[Math.max(n, 16000)];
            System.arraycopy(pcm16k, at, part0, 0, n);
            // نافذة الترميز كاملة دايماً: محرك turbo لما تصغّرها في المقاطع القصيرة يطلع كلام بلغات ثانية (ثبت في اختبار المحاكي)
            int actx = 0;
            byte[] raw = nSegments(ctx, part0, part0.length, PROMPT, threads(), actx, FALLBACK, vad);
            long off = at * 1000L / 16000;
            List<Seg> got = new ArrayList<>();
            for (String line : new String(raw, StandardCharsets.UTF_8).split("\n")) {
                String[] x = line.split("\t", 3);
                if (x.length < 3) continue;
                String txt = clean(x[2]);
                if (txt.isEmpty()) continue;
                try {
                    got.add(new Seg(sq.orig(off + Long.parseLong(x[0]) * 10, true), sq.orig(off + Long.parseLong(x[1]) * 10, false), txt));
                } catch (NumberFormatException ignore) {}
            }
            got = dropRepeats(out, got);
            out.addAll(got);
            if (part != null && !got.isEmpty()) part.on(got);
            if (cb != null) cb.on(at + n, pcm16k.length);
        }
        android.util.Log.i("SadaAsr", "transcribed " + (orig.length / 16) + "ms audio (" + (pcm16k.length / 16) + "ms after squeezing silences) in " + (SystemClock.uptimeMillis() - t)
                + "ms, " + out.size() + " segments, skipped " + skipped + " quiet chunks, threads=" + threads());
        return out;
    }

    /**
     * نشيلوا الجمل المكررة: نفس الجملة ورا بعضها، أو جملة طلعت مرتين في آخر 6 مقاطع
     * (هذي علامة إن المحرك علّق في السكوت مش كلام حقيقي).
     */
    static List<Seg> dropRepeats(List<Seg> before, List<Seg> got) {
        List<Seg> keep = new ArrayList<>();
        List<String> recent = new ArrayList<>();
        for (int i = Math.max(0, before.size() - 6); i < before.size(); i++) recent.add(key(before.get(i).text));
        for (Seg s : got) {
            String k = key(s.text);
            if (k.isEmpty()) continue;
            int seen = 0;
            for (String r : recent) if (r.equals(k)) seen++;
            boolean sameAsLast = !recent.isEmpty() && recent.get(recent.size() - 1).equals(k);
            if (sameAsLast || seen >= 2) continue;
            keep.add(s);
            recent.add(k);
            if (recent.size() > 6) recent.remove(0);
        }
        return keep;
    }

    private static String key(String t) {
        return t == null ? "" : t.replaceAll("[\\p{P}\\s\u064B-\u0652]+", "");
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

    /** قص السكوت الطويل، مع خريطة ترجّع وقت كل جملة لمكانها في التسجيل الأصلي (المشغّل يقعد مضبوط). */
    static final class Squeeze {
        static final int FRAME = 320;                 // 20 مل
        static final float SILENT_RMS = 0.0056f;      // تقريباً -45 ديسيبل
        static final int LONG = 16000 * 3 / 2;        // ثانية ونص
        static final int KEEP = 16000 / 4;            // نخلّوا ربع ثانية من كل جهة
        float[] pcm;
        final List<long[]> map = new ArrayList<>();   // {بداية في المقصوص (مل), بداية في الأصل (مل)}

        static Squeeze of(float[] a) {
            Squeeze q = new Squeeze();
            int frames = a.length / FRAME;
            boolean[] sil = new boolean[frames];
            for (int f = 0; f < frames; f++) {
                double e = 0;
                for (int i = f * FRAME; i < (f + 1) * FRAME; i++) e += a[i] * a[i];
                sil[f] = Math.sqrt(e / FRAME) < SILENT_RMS;
            }
            float[] out = new float[a.length];
            int w = 0, src = 0;
            q.map.add(new long[]{0, 0});
            for (int f = 0; f < frames; ) {
                if (!sil[f]) { f++; continue; }
                int g = f; while (g < frames && sil[g]) g++;
                int s0 = f * FRAME, s1 = g * FRAME;
                if (s1 - s0 > LONG) {
                    int cutFrom = s0 + KEEP, cutTo = s1 - KEEP;
                    System.arraycopy(a, src, out, w, cutFrom - src); w += cutFrom - src; src = cutTo;
                    q.map.add(new long[]{w * 1000L / 16000, src * 1000L / 16000});
                }
                f = g;
            }
            System.arraycopy(a, src, out, w, a.length - src); w += a.length - src;
            q.pcm = w == a.length ? a : java.util.Arrays.copyOf(out, w);
            return q;
        }

        long orig(long ms) { return orig(ms, false); }

        /**
         * وقت في المقصوص ← وقت في الأصل. بداية جملة (start) تطيح في ربع الثانية الساكتة اللي قبل القصة
         * (المحرك يحط بداية الجملة بدري شوية) تنحسب من بعد القصة، لأن الكلام نفسه يبدأ بعدها.
         */
        long orig(long ms, boolean start) {
            long[] best = map.get(0);
            for (long[] m : map) {
                if (m[0] <= ms || (start && m[0] - ms <= KEEP * 1000L / 16000 + 50)) best = m; else break;
            }
            return best[1] + Math.max(0, ms - best[0]);
        }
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
        t = t.replaceAll("\\s+", " ").trim();
        return collapse(t);
    }

    /** كلمة أو عبارة قصيرة تتعاود 3 مرات ورا بعضها (علامة تعليق المحرك) = نخلّوها مرة وحدة. */
    static String collapse(String t) {
        String[] w = t.split(" ");
        if (w.length < 3) return t;
        List<String> out = new ArrayList<>();
        for (int i = 0; i < w.length; ) {
            boolean cut = false;
            for (int n = 1; n <= 4 && !cut; n++) {
                int reps = 1;
                while (i + (reps + 1) * n <= w.length && same(w, i, i + reps * n, n)) reps++;
                if (reps >= 3) {
                    for (int k = 0; k < n; k++) out.add(w[i + k]);
                    i += reps * n;
                    cut = true;
                }
            }
            if (!cut) out.add(w[i++]);
        }
        return String.join(" ", out);
    }

    private static boolean same(String[] w, int a, int b, int n) {
        for (int k = 0; k < n; k++) if (!w[a + k].replaceAll("[\\p{P}]", "").equals(w[b + k].replaceAll("[\\p{P}]", ""))) return false;
        return true;
    }
}
