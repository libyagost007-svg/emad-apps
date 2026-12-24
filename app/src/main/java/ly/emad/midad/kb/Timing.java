package ly.emad.midad.kb;

import java.util.LinkedHashMap;
import java.util.Map;

/** Test mode only: the longest time each keyboard step took on the main thread, for the test lines. Off, it costs one boolean. */
public final class Timing {
    public static volatile boolean on;
    private static final Map<String, long[]> max = new LinkedHashMap<>();

    private Timing() { }

    public static long start() { return on ? android.os.SystemClock.uptimeMillis() : 0; }

    public static void end(String step, long t0) {
        if (!on || t0 == 0) return;
        long ms = android.os.SystemClock.uptimeMillis() - t0;
        synchronized (max) {
            long[] m = max.get(step);
            if (m == null) max.put(step, new long[]{ms, 1});
            else { if (ms > m[0]) m[0] = ms; m[1]++; }
        }
    }

    /** «step:max_ms/count» for steps that ever took 20 ms or more. */
    public static String line() {
        StringBuilder s = new StringBuilder();
        synchronized (max) {
            for (Map.Entry<String, long[]> e : max.entrySet()) {
                if (e.getValue()[0] < 20) continue;
                if (s.length() > 0) s.append(' ');
                s.append(e.getKey()).append(':').append(e.getValue()[0]).append('/').append(e.getValue()[1]);
            }
        }
        return s.length() == 0 ? "-" : s.toString();
    }
}
