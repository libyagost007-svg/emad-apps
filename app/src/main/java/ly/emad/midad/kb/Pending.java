package ly.emad.midad.kb;

import android.os.SystemClock;

/** Text a screen of the app (text from a photo) hands back to the keyboard: typed into the field when the keyboard comes back
 *  to it, if that happens within two minutes. */
public final class Pending {
    private Pending() { }

    private static String text;
    private static long at;

    public static synchronized void set(String t) { text = t; at = SystemClock.uptimeMillis(); }

    static synchronized String take() {
        String t = text;
        text = null;
        if (t == null || SystemClock.uptimeMillis() - at > 120_000L) return null;
        return t;
    }
}
