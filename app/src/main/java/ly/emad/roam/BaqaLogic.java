package ly.emad.roam;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

/**
 * «باقتي»: الحسابات اللي ما تحتاجش أندرويد (تنختبر على الكمبيوتر مباشرة).
 *
 * أندرويد ما يعطيش تطبيق عادي صرف كل شريحة بروحها (يبي رقم IMSI، وهذا إذن نظام).
 * النت يمشي على خط واحد في نفس الوقت، فنسجّلوا «وقتاش كل خط كان يحمل البيانات» (علامات)،
 * ونقسموا صرف البيانات الكلي على الفترات اللي بين العلامات.
 */
final class BaqaLogic {
    private BaqaLogic() { }

    static final long KB = 1024, MB = KB * 1024, GB = MB * 1024;
    static final long DAY = 86_400_000L;
    /** نحتفظوا بالعلامات 70 يوم (أطول شهر + أسبوع)، ونخلّوا آخر علامة قبلهم باش نعرفوا شن كان قبل. */
    static final long KEEP_MS = 70 * DAY;

    /** من هالوقت، خط البيانات هو sub. */
    static final class Mark {
        final long at; final int sub;
        Mark(long at, int sub) { this.at = at; this.sub = sub; }
    }

    /** فترة [start, end) كان فيها خط البيانات sub. estimated = قبل أول علامة (ما نعرفوش بالضبط). */
    static final class Seg {
        final long start, end; final int sub; final boolean estimated;
        Seg(long start, long end, int sub, boolean estimated) { this.start = start; this.end = end; this.sub = sub; this.estimated = estimated; }
    }

    /** يزيد علامة لو خط البيانات تبدّل (نفس الخط = ما يتغيرش شي)، ويشيل القديم. */
    static List<Mark> addMark(List<Mark> in, long at, int sub, long now) {
        List<Mark> out = new ArrayList<>(in);
        if (sub < 0) return out;
        if (!out.isEmpty()) {
            Mark last = out.get(out.size() - 1);
            if (last.sub == sub) return trim(out, now);
            if (at < last.at) at = last.at;   // الساعة رجعت لورا: ما نخربوش الترتيب
        }
        out.add(new Mark(at, sub));
        return trim(out, now);
    }

    static List<Mark> trim(List<Mark> in, long now) {
        long cut = now - KEEP_MS;
        int first = 0;
        for (int i = 0; i < in.size(); i++) if (in.get(i).at <= cut) first = i;
        return new ArrayList<>(in.subList(first, in.size()));
    }

    /** يقسم [from, to) على الخطوط حسب العلامات. قبل أول علامة: نحسبوها على أول خط عرفناه (تقدير). */
    static List<Seg> segments(List<Mark> marks, long from, long to) {
        List<Seg> out = new ArrayList<>();
        if (to <= from || marks.isEmpty()) return out;
        Mark first = marks.get(0);
        if (from < first.at) out.add(new Seg(from, Math.min(to, first.at), first.sub, true));
        for (int i = 0; i < marks.size(); i++) {
            Mark m = marks.get(i);
            long s = Math.max(from, m.at);
            long e = i + 1 < marks.size() ? Math.min(to, marks.get(i + 1).at) : to;
            if (e > s) {
                Seg last = out.isEmpty() ? null : out.get(out.size() - 1);
                if (last != null && last.sub == m.sub && last.end == s && !last.estimated) out.set(out.size() - 1, new Seg(last.start, e, m.sub, false));
                else out.add(new Seg(s, e, m.sub, false));
            }
        }
        return out;
    }

    /** خط البيانات وقت t (‎-1 لو ما نعرفوش). */
    static int subAt(List<Mark> marks, long t) {
        int s = -1;
        for (Mark m : marks) { if (m.at <= t) s = m.sub; else break; }
        if (s < 0 && !marks.isEmpty()) s = marks.get(0).sub;
        return s;
    }

    /** الخط اللي قبل sub (آخر خط غيره حمل البيانات)، باش نقترحوه لما يوصل الحد. */
    static int previousOther(List<Mark> marks, int sub) {
        for (int i = marks.size() - 1; i >= 0; i--) if (marks.get(i).sub != sub) return marks.get(i).sub;
        return -1;
    }

    // ===== الفترات =====

    static long dayStart(long t, TimeZone tz) {
        Calendar c = Calendar.getInstance(tz);
        c.setTimeInMillis(t);
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    static long nextDay(long t, TimeZone tz) {
        Calendar c = Calendar.getInstance(tz);
        c.setTimeInMillis(dayStart(t, tz));
        c.add(Calendar.DAY_OF_MONTH, 1);
        return c.getTimeInMillis();
    }

    /** آخر 7 أيام (اليوم + 6 قبله). */
    static long weekStart(long t, TimeZone tz) {
        Calendar c = Calendar.getInstance(tz);
        c.setTimeInMillis(dayStart(t, tz));
        c.add(Calendar.DAY_OF_MONTH, -6);
        return c.getTimeInMillis();
    }

    static int clampDay(int d) { return Math.max(1, Math.min(28, d)); }

    /** بداية الشهر حسب اليوم اللي يختاره (1 لين 28). */
    static long monthStart(long t, int startDay, TimeZone tz) {
        startDay = clampDay(startDay);
        Calendar c = Calendar.getInstance(tz);
        c.setTimeInMillis(dayStart(t, tz));
        if (c.get(Calendar.DAY_OF_MONTH) < startDay) c.add(Calendar.MONTH, -1);
        c.set(Calendar.DAY_OF_MONTH, startDay);
        return c.getTimeInMillis();
    }

    static long nextMonth(long t, int startDay, TimeZone tz) {
        Calendar c = Calendar.getInstance(tz);
        c.setTimeInMillis(monthStart(t, startDay, tz));
        c.add(Calendar.MONTH, 1);
        return c.getTimeInMillis();
    }

    // ===== الحدود والتنبيه =====

    /** حدود خط واحد (بالبايت؛ 0 = بلا حد). */
    static final class Limit {
        long day, month, roam;
        int pct = 80, startDay = 1;
        boolean roamOn;
        boolean any() { return day > 0 || month > 0 || (roamOn && roam > 0); }
    }

    static final int D = 'd', M = 'm', R = 'r';

    /** مفتاح التنبيه: نوعه، الخط، بداية فترته، ومستواه. نفس المفتاح ما ينطلقش مرتين. */
    static String key(int kind, int sub, long periodStart, int level) {
        return (char) kind + ":" + sub + ":" + periodStart + ":" + level;
    }

    /**
     * أي تنبيهات لازم تنطلق توا. يرجع المستويات (pct ثم 100) اللي وصلها وما انطلقتش في هالفترة.
     * لو وصل 100 من أول مرة، ينطلق 100 بس (ما فيش داعي لتنبيه 80 بعده).
     */
    static List<Integer> due(int kind, int sub, long periodStart, long used, long limit, int pct, Set<String> fired) {
        List<Integer> out = new ArrayList<>();
        if (limit <= 0) return out;
        boolean full = used >= limit;
        boolean warn = used >= limit * (long) pct / 100;
        if (full) {
            if (!fired.contains(key(kind, sub, periodStart, 100))) out.add(100);
        } else if (warn && !fired.contains(key(kind, sub, periodStart, pct))) out.add(pct);
        return out;
    }

    /** كل قد إيش نشيكوا: ساعة، وربع ساعة لو خط عدّى نسبة التنبيه وما وصلش الحد. */
    static long nextCheckMs(boolean nearAny) { return nearAny ? 15 * 60_000L : 60 * 60_000L; }

    static boolean near(long used, long limit, int pct) {
        return limit > 0 && used >= limit * (long) pct / 100 && used < limit;
    }

    // ===== العرض =====

    /** «1.42 جيجا»، «190 ميقا»، «850 كيلو». */
    static String fmt(long b) {
        if (b < 0) b = 0;
        if (b >= GB) {
            double g = b / (double) GB;
            return (g >= 100 ? String.format(Locale.US, "%.0f", g) : g >= 10 ? String.format(Locale.US, "%.1f", g) : String.format(Locale.US, "%.2f", g)) + " جيجا";
        }
        if (b >= MB) return String.format(Locale.US, "%.0f", b / (double) MB) + " ميقا";
        if (b >= KB) return String.format(Locale.US, "%.0f", b / (double) KB) + " كيلو";
        return b + " بايت";
    }

    /** خطوات الحدود اللي يختار منها (0 = بلا حد). */
    static final long[] DAY_STEPS = {0, 100 * MB, 250 * MB, 500 * MB, GB, GB * 3 / 2, 2 * GB, 3 * GB, 4 * GB, 5 * GB, 7 * GB, 10 * GB};
    static final long[] MONTH_STEPS = {0, GB, 2 * GB, 3 * GB, 5 * GB, 7 * GB, 10 * GB, 15 * GB, 20 * GB, 25 * GB, 30 * GB, 40 * GB, 50 * GB, 75 * GB, 100 * GB};

    static long step(long[] steps, long cur, int dir) {
        int i = 0;
        for (int k = 0; k < steps.length; k++) if (steps[k] <= cur) i = k;
        i = Math.max(0, Math.min(steps.length - 1, i + dir));
        return steps[i];
    }

    static String limitText(long b) { return b <= 0 ? "بلا حد" : fmt(b); }

    static int percent(long used, long limit) {
        if (limit <= 0) return 0;
        return (int) Math.min(999, Math.round(used * 100.0 / limit));
    }
}
