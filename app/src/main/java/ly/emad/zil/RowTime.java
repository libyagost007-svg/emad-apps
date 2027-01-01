package ly.emad.zil;

import java.util.Calendar;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** وقت صف الأداة: «3:42 م» أو «أمس» أو تاريخ. من أول لحظة ممكنة إلى آخرها، مع دقته. منطق خالص. */
final class RowTime {
    static final int MINUTE = 1, DAY = 2, NONE = 3;
    static final long D = 86_400_000L;
    final int prec;
    final long from, to;

    private RowTime(int prec, long from, long to) { this.prec = prec; this.from = from; this.to = to; }

    boolean has(long ts) { return ts >= from && ts <= to; }

    /** القائمة الأحدث أولًا: وقت هذا الصف لا يتجاوز آخر وقت للصف الذي فوقه. */
    RowTime notAfter(long top) {
        if (prec == NONE || from <= top) return this;
        long days = (from - top + D - 1) / D;
        return new RowTime(prec, from - days * D, to - days * D);
    }

    private static final Pattern CLOCK = Pattern.compile("(\\d{1,2})[:.](\\d{2})\\s*([^\\d:]{0,8})"),
            CLOCK2 = Pattern.compile("([^\\d:.]{1,8}?)\\s*(\\d{1,2})[:.](\\d{2})"),
            DATE = Pattern.compile("(\\d{1,4})\\s*[/.\\-]\\s*(\\d{1,2})(?:\\s*[/.\\-]\\s*(\\d{1,4}))?");
    private static final String[][] WEEK = {{"الاحد", "الأحد", "sunday"}, {"الاثنين", "الإثنين", "monday"}, {"الثلاثاء", "tuesday"},
            {"الاربعاء", "الأربعاء", "wednesday"}, {"الخميس", "thursday"}, {"الجمعة", "friday"}, {"السبت", "saturday"}};

    static boolean looksLike(CharSequence s) { return s != null && s.length() < 24 && of(s, System.currentTimeMillis() + D, false).prec != NONE; }

    static RowTime of(CharSequence s, long now, boolean h24) {
        String t = Extract.normalize(Parse.plain(s)).trim();
        long today = dayStart(now);
        Matcher m = CLOCK.matcher(t);
        String mark = null;
        int h = -1, min = 0;
        if (m.matches()) { h = Integer.parseInt(m.group(1)); min = Integer.parseInt(m.group(2)); mark = m.group(3); }
        else if ((m = CLOCK2.matcher(t)).matches()) { mark = m.group(1); h = Integer.parseInt(m.group(2)); min = Integer.parseInt(m.group(3)); }
        if (h >= 0 && h < 24 && min < 60) {
            mark = mark.replaceAll("[\\s.]", "");
            boolean am = mark.equals("ص") || mark.startsWith("صباح") || mark.equals("am"), pm = mark.equals("م") || mark.startsWith("مساء") || mark.equals("pm");
            if (!am && !pm && !mark.isEmpty()) return new RowTime(NONE, now, now);
            if ((am || pm) && h <= 12) h = h % 12 + (pm ? 12 : 0);
            else if (!h24 && mark.isEmpty() && h >= 1 && h <= 12) {
                // بلا ص ولا م في هاتف بنظام 12 ساعة: الأقرب إلى الآن
                int late = h % 12 + 12;
                h = today + (late * 60L + min) * 60_000 <= now + 60_000 ? late : h % 12;
            }
            long a = today + (h * 60L + min) * 60_000;
            if (a > now + 120_000) a -= D; // «11:58 م» وقد انتصف الليل: هي الأمس
            return new RowTime(MINUTE, a, a + 59_999);
        }
        if (t.equals("أمس") || t.equals("الأمس") || t.equals("امس") || t.equals("yesterday")) return day(today - D);
        if (t.equals("اليوم") || t.equals("today")) return day(today);
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        for (int i = 0; i < 7; i++) for (String n : WEEK[i]) if (t.equals(Parse.plain(n))) {
            int back = (c.get(Calendar.DAY_OF_WEEK) - 1 - i + 7) % 7;
            return day(today - (back == 0 ? 7 : back) * D);
        }
        m = DATE.matcher(t);
        if (m.matches()) {
            int a = Integer.parseInt(m.group(1)), b = Integer.parseInt(m.group(2)), y = m.group(3) == null ? c.get(Calendar.YEAR) : Integer.parseInt(m.group(3)), day, mon;
            if (a > 31) { int x = a; day = y; mon = b; y = x; } // 2026/12/31
            else if (b > 12) { day = b; mon = a; } // 12/31/2026
            else { day = a; mon = b; }
            if (y < 100) y += 2000;
            if (day < 1 || day > 31 || mon < 1 || mon > 12 || y < 2009 || y > 2100) return new RowTime(NONE, now, now);
            c.clear(); c.set(y, mon - 1, day);
            long x = c.getTimeInMillis();
            if (x > now && m.group(3) == null) { c.set(y - 1, mon - 1, day); x = c.getTimeInMillis(); }
            if (x > now) return new RowTime(NONE, now, now);
            return day(x);
        }
        return new RowTime(NONE, now, now);
    }

    private static RowTime day(long start) { return new RowTime(DAY, start, start + D - 1); }

    static long dayStart(long ts) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ts);
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }
}
