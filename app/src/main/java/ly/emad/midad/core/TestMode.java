package ly.emad.midad.core;

import android.content.Context;
import android.os.SystemClock;
import android.provider.Settings;

/**
 * The emulator tests read the keyboard's state from files and the log. On his phone nothing reads them, so they are written
 * only when the test run turned them on («adb shell settings put global midad_test 1», set by .github/smoke.sh).
 * Saves the work on every key press (his rule: «اي تحديث ينزل … يعمل باقل طاقة ممكنة بدون مايتاثر علي جودة تشغيل تطبيق»).
 */
public final class TestMode {
    private TestMode() { }

    private static boolean on;
    private static long readAt = -1;

    /** Checked at most every 3 seconds: one small settings read, no file or log work when off. */
    public static boolean on(Context c) {
        long now = SystemClock.uptimeMillis();
        if (readAt >= 0 && now - readAt < 3000) return on;
        readAt = now;
        try {
            on = "1".equals(Settings.Global.getString(c.getContentResolver(), "midad_test"));
        } catch (Throwable t) {
            on = false;
        }
        return on;
    }

    /** Test mode only: a «midad_<name>» global setting set to 1 (for the comparison runs that switch one part off). */
    public static boolean flag(Context c, String name) {
        try {
            return on(c) && "1".equals(Settings.Global.getString(c.getContentResolver(), "midad_" + name));
        } catch (Throwable t) { return false; }
    }
}
