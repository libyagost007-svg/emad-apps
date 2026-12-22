package ly.emad.amr;

import android.annotation.SuppressLint;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.SystemClock;

import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * الميكروفون مباشرة (بدون أي محرك): نسجّلوا من أول ضغطة لين الضغطة الثانية، والتسجيل كامل يمشي للمحرك الداخلي.
 * ما فيش «سكتّ فقفلت» ولا «ما تطابقش»: انت اللي تقرر وقتاش يخلص الكلام.
 */
final class Mic {
    interface Events {
        /** مستوى الصوت 0..1 (للحركة على الأيقونة). */
        void level(float v, boolean voice);
        /** وضع «جواب واحد»: تكلمت وسكتّ (نهاية الجواب). */
        void endOfSpeech();
    }

    // ---- للاختبار: تسجيلات صوتية حقيقية (16000 هرتز) تتغذى للميكروفون بنفس سرعة الكلام
    static final ConcurrentLinkedQueue<float[]> fakeClips = new ConcurrentLinkedQueue<>();
    static volatile boolean fake;
    /** للاختبار: التسجيل الحالي خلص يتغذى (الكلام كامل وصل للميكروفون). */
    static volatile boolean fakeDone;

    private final float[] buf = new float[Asr.RATE * 90]; // أقصى حد دقيقة ونص
    private int n;
    private volatile boolean running;
    private Thread th;
    private AudioRecord rec;
    private Events ev;
    private boolean endOnSilence;
    private boolean spoke;
    private long silentSince;
    private float floor = 0.004f;
    volatile float peak;
    volatile String error;

    @SuppressLint("MissingPermission")
    private int silenceMs = 900;
    /** بعد 4 ثواني كلام نستنوا وقفة 2.2 ثانية بدل 1.3 (تتنفس بين المهام). */
    static final int LONG_MS = 4000, LONG_SILENCE_MS = 2200;
    /** أقل مدة كلام قبل ما نعتبروا السكوت نهاية (باش «اممم» ما تنهيش الأمر). */
    private int minSpeechMs = 350;
    private long speechMs;

    boolean start(Events e, boolean endOnSilence) { return start(e, endOnSilence, 900); }

    boolean start(Events e, boolean endOnSilence, int silenceMs) {
        this.silenceMs = silenceMs; speechMs = 0;
        stop();
        ev = e; this.endOnSilence = endOnSilence; n = 0; spoke = false; silentSince = 0; peak = 0; error = null; floor = 0.004f;
        running = true;
        if (fake) {
            final float[] clip = fakeClips.poll();
            fakeDone = false;
            th = new Thread(() -> feedFake(clip), "mic-fake");
            th.start();
            return true;
        }
        int min = AudioRecord.getMinBufferSize(Asr.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT);
        AudioRecord r = null;
        for (int src : new int[]{MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC}) {
            try {
                r = new AudioRecord(src, Asr.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT, Math.max(min, Asr.RATE));
                if (r.getState() == AudioRecord.STATE_INITIALIZED) break;
                r.release(); r = null;
            } catch (RuntimeException ex) { r = null; error = String.valueOf(ex); }
        }
        if (r == null) { running = false; if (error == null) error = "الميكروفون ما اشتغلش"; return false; }
        rec = r;
        try { rec.startRecording(); } catch (RuntimeException ex) { error = String.valueOf(ex); running = false; rec.release(); rec = null; return false; }
        th = new Thread(this::loop, "mic");
        th.start();
        return true;
    }

    private void loop() {
        float[] chunk = new float[Vad.FRAME];
        while (running) {
            int r = rec.read(chunk, 0, chunk.length, AudioRecord.READ_BLOCKING);
            if (r <= 0) { if (r < 0) { error = "قراءة الميكروفون " + r; SystemClock.sleep(20); } continue; }
            push(chunk, r);
        }
    }

    private void feedFake(float[] clip) {
        float[] silence = new float[Vad.FRAME];
        // نفس الواقع: شوية سكوت قبل الكلام، والكلام بسرعته الطبيعية، وبعده سكوت لين توقف
        for (int k = 0; k < 10 && running; k++) { push(silence, silence.length); SystemClock.sleep(30); }
        if (clip != null) {
            for (int i = 0; i < clip.length && running; i += Vad.FRAME) {
                int m = Math.min(Vad.FRAME, clip.length - i);
                float[] c = new float[Vad.FRAME];
                System.arraycopy(clip, i, c, 0, m);
                push(c, Vad.FRAME);
                SystemClock.sleep(15); // ضعف سرعة الكلام: الاختبار أسرع وبنفس الترتيب
            }
        }
        fakeDone = true;
        while (running) { push(silence, silence.length); SystemClock.sleep(30); }
    }

    private void push(float[] c, int r) {
        synchronized (this) {
            int m = Math.min(r, buf.length - n);
            if (m > 0) { System.arraycopy(c, 0, buf, n, m); n += m; }
        }
        float v = Vad.rms(c, 0, r);
        if (v > peak) peak = v;
        if (!spoke) floor = Math.min(0.01f, floor * 0.95f + v * 0.05f); // مستوى الضجة قبل ما تتكلم
        boolean voice = v > Vad.threshold(floor);
        long now = SystemClock.uptimeMillis();
        if (voice && !spoke) android.util.Log.i("AmrMic", "speech start v=" + v + " floor=" + floor);
        if (voice) { spoke = true; silentSince = 0; speechMs += r * 1000L / Asr.RATE; }
        else if (spoke && silentSince == 0) silentSince = now;
        Events e = ev;
        if (e != null) e.level(Math.min(1f, v * 12f), voice);
        // كلام طويل (مهام كثيرة): الوقفة بين مهمة ومهمة أطول، ما نقطعوكش
        int need = speechMs > LONG_MS ? Math.max(silenceMs, LONG_SILENCE_MS) : silenceMs;
        if (endOnSilence && spoke && speechMs >= minSpeechMs && silentSince > 0 && now - silentSince > need && e != null) {
            android.util.Log.i("AmrMic", "end of speech after " + speechMs + "ms speech");
            endOnSilence = false;
            e.endOfSpeech();
        }
    }

    boolean spoke() { return spoke; }

    /** نوقفوا ونرجّعوا التسجيل كامل. */
    synchronized float[] take() {
        float[] out = new float[n];
        System.arraycopy(buf, 0, out, 0, n);
        return out;
    }

    void stop() {
        running = false;
        Thread t = th; th = null;
        AudioRecord r = rec; rec = null;
        if (r != null) { try { r.stop(); } catch (RuntimeException ignored) { } }
        if (t != null && t != Thread.currentThread()) { try { t.join(500); } catch (InterruptedException ignored) { } }
        if (r != null) r.release();
        ev = null;
    }
}
