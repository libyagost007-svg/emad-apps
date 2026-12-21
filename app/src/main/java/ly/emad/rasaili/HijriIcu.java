package ly.emad.rasaili;

import android.icu.util.IslamicCalendar;

import java.util.Calendar;
import java.util.GregorianCalendar;

/** التقويم الهجري على الجهاز: تقويم أم القرى من أندرويد (نفس اللي في السعودية). */
final class HijriIcu implements Repeat.Hijri {
    static final HijriIcu I = new HijriIcu();

    private static IslamicCalendar cal() {
        IslamicCalendar c = new IslamicCalendar();
        c.setCalculationType(IslamicCalendar.CalculationType.ISLAMIC_UMALQURA);
        return c;
    }

    @Override public synchronized int[] toHijri(int y, int m, int d) {
        GregorianCalendar g = new GregorianCalendar(y, m - 1, d, 12, 0, 0);
        IslamicCalendar c = cal();
        c.setTimeInMillis(g.getTimeInMillis());
        return new int[]{c.get(IslamicCalendar.YEAR), c.get(IslamicCalendar.MONTH) + 1, c.get(IslamicCalendar.DAY_OF_MONTH)};
    }

    @Override public synchronized int[] toGregorian(int hy, int hm, int hd) {
        IslamicCalendar c = cal();
        c.clear();
        c.set(IslamicCalendar.YEAR, hy);
        c.set(IslamicCalendar.MONTH, hm - 1);
        c.set(IslamicCalendar.DAY_OF_MONTH, hd);
        c.set(IslamicCalendar.HOUR_OF_DAY, 12);
        Calendar g = Calendar.getInstance();
        g.setTimeInMillis(c.getTimeInMillis());
        return new int[]{g.get(Calendar.YEAR), g.get(Calendar.MONTH) + 1, g.get(Calendar.DAY_OF_MONTH)};
    }

    @Override public synchronized int monthLength(int hy, int hm) {
        IslamicCalendar c = cal();
        c.clear();
        c.set(IslamicCalendar.YEAR, hy);
        c.set(IslamicCalendar.MONTH, hm - 1);
        c.set(IslamicCalendar.DAY_OF_MONTH, 1);
        return c.getActualMaximum(IslamicCalendar.DAY_OF_MONTH);
    }

    /** «1 شوال 1448» لتاريخ ميلادي. */
    static String label(long t) {
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(t);
        try { return Repeat.hijriLabel(I.toHijri(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))); }
        catch (Exception e) { return ""; }
    }
}
