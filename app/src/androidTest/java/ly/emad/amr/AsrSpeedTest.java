package ly.emad.amr;

import android.os.Process;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.Assert.assertTrue;

/** قياس فقط: سرعة المحرك حسب عدد الخيوط، والجهاز مشغول ولا لا، وأولوية الخيط. */
@RunWith(AndroidJUnit4.class)
public class AsrSpeedTest {
    static volatile boolean stop;
    static final android.content.Context C = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().getTargetContext();

    static List<Thread> load(int n) {
        stop = false;
        List<Thread> ts = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Thread t = new Thread(() -> { double x = 1; while (!stop) { for (int k = 0; k < 100000; k++) x = Math.sin(x) + 1.0001; } }, "busy" + i);
            t.start(); ts.add(t);
        }
        return ts;
    }

    static void unload(List<Thread> ts) throws InterruptedException { stop = true; for (Thread t : ts) t.join(); }

    static String run(float[] pcm, int threads, int busy, int prio) throws Exception {
        Asr.forceThreads = threads;
        List<Thread> ts = load(busy);
        final long[] ms = new long[1]; final String[] out = new String[1];
        Thread w = new Thread(() -> {
            if (prio != 0) Process.setThreadPriority(prio);
            long t = SystemClock.uptimeMillis();
            out[0] = Asr.hear(C, pcm, pcm.length, Asr.promptFor(C));
            ms[0] = SystemClock.uptimeMillis() - t;
        }, "asr");
        w.start(); w.join(120000);
        unload(ts);
        float[] tm = Asr.timings();
        String line = String.format(Locale.ROOT, "SPEED threads=%d busy=%d prio=%d → %dms (encode %.0f · token %.1f · prompt %.0f) «%s»",
                threads, busy, prio, ms[0], tm == null ? -1f : tm[0], tm == null ? -1f : tm[1], tm == null ? -1f : tm[3], out[0]);
        Log.i("AmrVoice", line);
        return line;
    }

    @Test public void speed() throws Exception {
        assertTrue(Asr.ready(C));
        Log.i("AmrVoice", "SPEED cores=" + Runtime.getRuntime().availableProcessors() + " · " + Asr.info());
        float[] a = VoiceTest.wav("c01__ly-omar__clean");
        float[] b = VoiceTest.wav("c03__ly-omar__clean");
        run(a, 2, 0, 0); // تسخين
        for (int busy : new int[]{0, 2, 3}) for (int th : new int[]{1, 2, 3, 4, 6}) run(a, th, busy, 0);
        for (int th : new int[]{2, 4}) run(a, th, 3, Process.THREAD_PRIORITY_DISPLAY);
        for (int th : new int[]{2, 4}) run(a, th, 3, Process.THREAD_PRIORITY_URGENT_AUDIO);
        run(b, 2, 0, 0); run(b, 4, 2, 0); run(b, 2, 2, 0);
        Asr.forceThreads = 0;
    }
}
