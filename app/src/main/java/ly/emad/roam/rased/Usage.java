package ly.emad.roam.rased;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

/** صرف الإنترنت في اليوم من قراءات متتالية للإنترنت الباقي. الزيادة (شحن ولا باقة جديدة) ما تنحسبش صرف. */
final class Usage {
    private Usage() { }

    static final class Sample {
        final long at; final double mb;
        Sample(long at, double mb) { this.at = at; this.mb = mb; }
    }

    static long dayStart(long t, TimeZone tz) {
        Calendar c = Calendar.getInstance(tz);
        c.setTimeInMillis(t);
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** صرف آخر n أيام (آخر عنصر = اليوم) بالميقا. */
    static double[] daily(List<Sample> s, long now, int n, TimeZone tz) {
        double[] out = new double[n];
        long today = dayStart(now, tz);
        for (int i = 1; i < s.size(); i++) {
            Sample a = s.get(i - 1), b = s.get(i);
            double used = a.mb - b.mb;
            if (used <= 0) continue;
            long d = dayStart(b.at, tz);
            int idx = n - 1 - (int) Math.round((today - d) / 86_400_000.0);
            if (idx >= 0 && idx < n) out[idx] += used;
        }
        return out;
    }

    /** المتوسط على الأيام اللي فيها قراءات بس (ما نحسبوش أيام قبل ما يتنصب التطبيق). */
    static double average(List<Sample> s, long now, int n, TimeZone tz) {
        if (s.size() < 2) return 0;
        double[] d = daily(s, now, n, tz);
        long first = dayStart(s.get(0).at, tz);
        long today = dayStart(now, tz);
        int days = (int) Math.min(n, Math.round((today - first) / 86_400_000.0) + 1);
        double sum = 0;
        for (int i = n - days; i < n; i++) if (i >= 0) sum += d[i];
        return days <= 0 ? 0 : sum / days;
    }

    /** كم يوم يكفي الباقي على هالمعدل؛ null لو ما فيش معدل. */
    static Double daysLeft(double remainingMb, double avgPerDay) {
        if (avgPerDay <= 0.5) return null;
        return remainingMb / avgPerDay;
    }

    /** يزيد قراءة ويخلي آخر 120 بس، ويتجاهل نفس القيمة المكررة خلال ساعة. */
    static List<Sample> add(List<Sample> s, Sample x) {
        List<Sample> out = new ArrayList<>(s);
        if (!out.isEmpty()) {
            Sample last = out.get(out.size() - 1);
            if (Math.abs(last.mb - x.mb) < 0.01 && x.at - last.at < 3_600_000L) return out;
        }
        out.add(x);
        while (out.size() > 120) out.remove(0);
        return out;
    }
}
