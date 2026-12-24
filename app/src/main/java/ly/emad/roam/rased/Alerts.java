package ly.emad.roam.rased;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** متى ننبهو: الرصيد تحت حد، الإنترنت تحت حد، الباقة قربت تخلص، الدقايق تحت حد. */
final class Alerts {
    private Alerts() { }

    static final class Limits {
        double balance = 5, dataMb = 1024; int days = 2; long minutes = 20;
    }

    static final class Alert {
        final String key, title, body;
        Alert(String key, String title, String body) { this.key = key; this.title = title; this.body = body; }
    }

    static String size(double mb) {
        if (mb >= 1024) return String.format(Locale.US, "%.1f", mb / 1024).replace(".0", "") + " جيجا";
        return Math.round(mb) + " ميجا";
    }

    static String money(double v) { return String.format(Locale.US, "%.3f", v); }

    /** كم يوم باقي لين تاريخ الانتهاء (اليوم نفسه = 0). */
    static Long daysTo(String iso, long now, TimeZone tz) {
        if (iso == null) return null;
        try {
            java.util.Calendar c = java.util.Calendar.getInstance(tz);
            String[] p = iso.split("-");
            c.clear();
            c.set(Integer.parseInt(p[0]), Integer.parseInt(p[1]) - 1, Integer.parseInt(p[2]));
            return Math.round((c.getTimeInMillis() - Usage.dayStart(now, tz)) / 86_400_000.0);
        } catch (RuntimeException e) { return null; }
    }

    static final String[] MONTHS = {"يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"};

    static String dayMonth(String iso) {
        try {
            String[] p = iso.split("-");
            return Integer.parseInt(p[2]) + " " + MONTHS[Integer.parseInt(p[1]) - 1];
        } catch (RuntimeException e) { return iso; }
    }

    /** «2 يناير»، ومعها السنة لو التاريخ بعيد (صلاحية الخط ممكن تكون بعد سنة). (من حارس 1.30) */
    static String dayMonthFar(String iso, long now) {
        Long d = daysTo(iso, now, TimeZone.getDefault());
        return dayMonth(iso) + (d != null && d > 300 ? " " + iso.substring(0, 4) : "");
    }

    static List<Alert> check(String line, Parser.Reading r, Limits l, double avgMbPerDay, long now, TimeZone tz) {
        return check(line, r, l, avgMbPerDay, now, tz, false);
    }

    /** noNet: الخط بلا باقة إنترنت، فالتاريخ صلاحية الخط مش الباقة. */
    static List<Alert> check(String line, Parser.Reading r, Limits l, double avgMbPerDay, long now, TimeZone tz, boolean noNet) {
        List<Alert> out = new ArrayList<>();
        String what = noNet ? "صلاحية الخط" : "الباقة";
        if (r == null) return out;
        if (r.balance != null && l.balance > 0 && r.balance < l.balance)
            out.add(new Alert("bal", "انخفض الرصيد في " + line, "المتبقي " + money(r.balance) + " د.ل، أقل من " + money(l.balance) + "."));
        if (r.dataMb != null && l.dataMb > 0 && r.dataMb < l.dataMb) {
            String b = "المتبقي " + size(r.dataMb) + " من باقتك";
            Double d = Usage.daysLeft(r.dataMb, avgMbPerDay);
            if (d != null && d < 1) b += "، وبمعدل استهلاكك اليوم لن تكفي يومًا";
            else if (d != null) b += "، وبمعدل استهلاكك تكفي قرابة " + Math.max(1, Math.round(d)) + " يوم";
            out.add(new Alert("data", "الإنترنت على وشك النفاد في " + line, b + "."));
        }
        Long days = daysTo(r.expiry, now, tz);
        if (days != null && l.days > 0 && days >= 0 && days <= l.days)
            out.add(new Alert("exp", "تنتهي " + what + " " + (days == 0 ? "اليوم" : days == 1 ? "غدًا" : "بعد " + days + " أيام") + " في " + line,
                    "تنتهي " + what + " يوم " + dayMonth(r.expiry) + (noNet ? "، فاشحن قبل ذلك." : "، جدّدها أو اشحن قبل ذلك.")));
        if (r.minutes != null && l.minutes > 0 && r.minutes < l.minutes)
            out.add(new Alert("min", "الدقائق على وشك النفاد في " + line, "المتبقي " + r.minutes + " دقيقة."));
        return out;
    }
}
