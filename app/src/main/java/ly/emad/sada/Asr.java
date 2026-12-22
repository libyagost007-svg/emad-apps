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
    private static native byte[] nSegments(long ctx, float[] pcm, int n, String prompt, int threads);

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

    static synchronized boolean ready(Context c) {
        if (ctx != 0) return true;
        if (!libOk() || !modelReady(c)) return false;
        ctx = nInit(modelFile(c).getPath());
        if (ctx == 0) lastError = "المحرك ما تحمّلش";
        return ctx != 0;
    }

    static int threads() {
        int n = Runtime.getRuntime().availableProcessors();
        return n <= 4 ? Math.max(1, n - 1) : Math.min(6, n - 2);
    }

    /** صوت 16 كيلوهرتز ← مقاطع بالتوقيت. يقسم المكالمة الطويلة لأجزاء دقيقتين. */
    public static synchronized List<Seg> transcribe(Context c, float[] pcm16k, Progress cb) {
        if (!ready(c)) return null;
        List<Seg> out = new ArrayList<>();
        final int chunk = 16000 * 120;
        long t = SystemClock.uptimeMillis();
        for (int at = 0; at < pcm16k.length; at += chunk) {
            int n = Math.min(chunk, pcm16k.length - at);
            if (n < 16000 / 2) break;
            float[] part = new float[Math.max(n, 16000)];
            System.arraycopy(pcm16k, at, part, 0, n);
            byte[] raw = nSegments(ctx, part, part.length, PROMPT, threads());
            long off = at * 1000L / 16000;
            for (String line : new String(raw, StandardCharsets.UTF_8).split("\n")) {
                String[] x = line.split("\t", 3);
                if (x.length < 3) continue;
                String txt = clean(x[2]);
                if (txt.isEmpty()) continue;
                try {
                    out.add(new Seg(off + Long.parseLong(x[0]) * 10, off + Long.parseLong(x[1]) * 10, txt));
                } catch (NumberFormatException ignore) {}
            }
            if (cb != null) cb.on(at + n, pcm16k.length);
        }
        android.util.Log.i("SadaAsr", "transcribed " + (pcm16k.length / 16) + "ms audio in " + (SystemClock.uptimeMillis() - t) + "ms, " + out.size() + " segments");
        return out;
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
