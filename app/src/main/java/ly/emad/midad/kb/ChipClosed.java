package ly.emad.midad.kb;

import android.content.Context;

import ly.emad.midad.core.Prefs;

/** 3.1.14 his rule «مقروض يظهر اخر نسخ منسوخ فقط ولما نستعمله يختفي لو ما استعملته نسكره يدوي»: the pill shows only the
 *  latest copy (text, picture or screenshot); once it is used, or closed with ×, nothing older takes its place. His recording: × on the bar's pill closed the copied text and the screenshot came back, × on that brought the text
 *  back. One closed id was kept, so closing one item opened the other. Now × closes the pill as a whole: every copy and
 *  picture up to the closed one's time stays out of the pill until something new is copied or a new screenshot is taken
 *  (a later time). The clipboard and «الصور» keep them. Kept in the settings file so it holds after the keyboard restarts. */
public final class ChipClosed {
    private ChipClosed() { }

    static final String KEY = "chip_closed_at";
    /** A mark this far ahead of the clock (the clock was set back) is dropped, so a copy made after that never hides. */
    static final long FUTURE_MS = 60_000L;

    /** True when an item of this time may show in the pill. */
    static boolean shows(long itemTime, long closedUntil) { return itemTime > closedUntil; }

    /** The mark after × on an item of time t (never moved back; a time ahead of the clock counts as now). */
    static long after(long closedUntil, long t, long now) {
        long c = Math.max(closedUntil, Math.min(t, now));
        return c;
    }

    /** The mark as kept, dropped when the clock went back past it. */
    static long sane(long closedUntil, long now) { return closedUntil > now + FUTURE_MS ? 0 : closedUntil; }

    public static long get(Context c) {
        try { return sane(Prefs.get(c).getLong(KEY, 0), System.currentTimeMillis()); } catch (Throwable t) { return 0; }
    }

    /** × or a use: the pill closes up to time t. */
    public static void close(Context c, long t) {
        try {
            long now = System.currentTimeMillis();
            Prefs.get(c).edit().putLong(KEY, after(get(c), t, now)).apply();   // a key the keyboard doesn't reload on
        } catch (Throwable ignored) { }
    }
}
