package ly.emad.rasaili;

import java.util.Calendar;

/**
 * تكرار الرسائل المجدولة: كل يوم، كل أسبوع، كل شهر، كل سنة، وكل سنة بالهجري.
 * الحساب هنا جافا خالص (قابل للاختبار)، والتقويم الهجري يجي من الخارج (أم القرى).
 */
final class Repeat {
    private Repeat() { }

    static final int ONCE = 0, DAILY = 1, WEEKLY = 2, MONTHLY = 3, YEARLY = 4, HIJRI = 5;
    static final String[] NAMES = {"مرة واحدة", "يومياً", "أسبوعياً", "شهرياً", "كل سنة", "كل سنة بالهجري"};
    static final String[] SHORT = {"مرة واحدة", "كل يوم", "كل أسبوع", "كل شهر", "كل سنة", "كل سنة هجرية"};
    static final String[] HIJRI_MONTHS = {"محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة",
            "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة"};

    /** التقويم الهجري: على الجهاز تقويم أم القرى من أندرويد، وفي الاختبار تقويم جافا. الشهر من 1 لين 12. */
    interface Hijri {
        int[] toHijri(int y, int m, int d);
        int[] toGregorian(int hy, int hm, int hd);
        int monthLength(int hy, int hm);
    }

    static String hijriLabel(int[] h) { return h[2] + " " + HIJRI_MONTHS[h[1] - 1] + " " + h[0]; }

    static String hijriDayMonth(int hm, int hd) { return hd + " " + HIJRI_MONTHS[hm - 1]; }

    /** «مرساة» التكرار: يوم الشهر للشهري، شهر×100+يوم للسنوي والهجري. */
    static int anchor(int repeat, long at, Hijri h) {
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(at);
        if (repeat == MONTHLY) return c.get(Calendar.DAY_OF_MONTH);
        if (repeat == YEARLY) return (c.get(Calendar.MONTH) + 1) * 100 + c.get(Calendar.DAY_OF_MONTH);
        if (repeat == HIJRI && h != null) {
            int[] x = h.toHijri(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
            return x[1] * 100 + x[2];
        }
        return -1;
    }

    /** الموعد الجاي بعد now، بنفس ساعة ودقيقة at. */
    static long next(long at, int repeat, int anchor, long now, Hijri h) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(at);
        int hour = cal.get(Calendar.HOUR_OF_DAY), min = cal.get(Calendar.MINUTE);
        if (repeat == HIJRI && h != null) {
            int[] cur = h.toHijri(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH));
            int hm = anchor > 0 ? anchor / 100 : cur[1], hd = anchor > 0 ? anchor % 100 : cur[2];
            int hy = cur[0];
            for (int k = 0; k < 400; k++) {
                hy++;
                long t = hijriAt(h, hy, hm, hd, hour, min);
                if (t > now) return t;
            }
            return at + 354L * 24 * 3600 * 1000;
        }
        int guard = 0;
        do {
            if (repeat == DAILY) cal.add(Calendar.DAY_OF_MONTH, 1);
            else if (repeat == WEEKLY) cal.add(Calendar.WEEK_OF_YEAR, 1);
            else if (repeat == YEARLY) {
                cal.set(Calendar.DAY_OF_MONTH, 1);
                cal.add(Calendar.YEAR, 1);
                int m = anchor > 0 ? anchor / 100 - 1 : cal.get(Calendar.MONTH), d = anchor > 0 ? anchor % 100 : 1;
                cal.set(Calendar.MONTH, m);
                cal.set(Calendar.DAY_OF_MONTH, Math.min(d, cal.getActualMaximum(Calendar.DAY_OF_MONTH)));
            } else { // شهرياً: نفس يوم الشهر، ولو الشهر أقصر آخر يوم فيه
                cal.set(Calendar.DAY_OF_MONTH, 1);
                cal.add(Calendar.MONTH, 1);
                int d = anchor > 0 ? anchor : 1;
                cal.set(Calendar.DAY_OF_MONTH, Math.min(d, cal.getActualMaximum(Calendar.DAY_OF_MONTH)));
            }
            cal.set(Calendar.HOUR_OF_DAY, hour); cal.set(Calendar.MINUTE, min); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0);
        } while (cal.getTimeInMillis() <= now && ++guard < 5000);
        return cal.getTimeInMillis();
    }

    /** يوم هجري معيّن بالساعة المطلوبة (لو الشهر 29 يوم واليوم 30، ناخذ آخر يوم). */
    static long hijriAt(Hijri h, int hy, int hm, int hd, int hour, int min) {
        int day = Math.min(hd, h.monthLength(hy, hm));
        int[] g = h.toGregorian(hy, hm, day);
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(g[0], g[1] - 1, g[2], hour, min, 0);
        return c.getTimeInMillis();
    }

    /** إشعار «تطلع بكرة»: الساعة 9 بالليل في اليوم اللي قبل الموعد. */
    static long eveOf(long at) {
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(at);
        c.add(Calendar.DAY_OF_MONTH, -1);
        c.set(Calendar.HOUR_OF_DAY, 21); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }
}
