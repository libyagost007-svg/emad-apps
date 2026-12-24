package ly.emad.subat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * «صحة البطارية»: منطق خالص يُختبر على الحاسوب.
 * التقدير يتعلّم من الشحنات: كم دخل شحن (عدّاد الشحن بالـ µAh) بين نسبتين، ومنه السعة الكاملة الحقيقية.
 */
final class Health {
    private Health() { }

    static final int MIN_SPAN = 20;          // أقل فرق نسبة يُحسب
    static final int MAX_TEMP_TENTHS = 400;  // 40° (أندرويد يعطي الحرارة بعُشر الدرجة)
    static final int KEEP = 5;               // آخر 5 شحنات

    /** شحنة جارية. */
    static final class Session {
        int startLevel = -1, endLevel = -1, boot = -1, maxTemp;
        long startUah = Long.MIN_VALUE, endUah = Long.MIN_VALUE;
        boolean broken;

        String save() {
            return startLevel + "," + endLevel + "," + boot + "," + maxTemp + "," + startUah + "," + endUah + "," + (broken ? 1 : 0);
        }

        static Session load(String s) {
            if (s == null || s.isEmpty()) return null;
            try {
                String[] p = s.split(",");
                Session x = new Session();
                x.startLevel = Integer.parseInt(p[0]); x.endLevel = Integer.parseInt(p[1]); x.boot = Integer.parseInt(p[2]);
                x.maxTemp = Integer.parseInt(p[3]); x.startUah = Long.parseLong(p[4]); x.endUah = Long.parseLong(p[5]);
                x.broken = "1".equals(p[6]);
                return x;
            } catch (RuntimeException e) { return null; }
        }
    }

    /** يحدّث الشحنة بقراءة جديدة وهي على الشاحن. */
    static Session sample(Session s, int level, long uah, int tempTenths, int boot) {
        if (s == null) {
            s = new Session();
            s.startLevel = level; s.startUah = uah; s.boot = boot; s.maxTemp = tempTenths;
        }
        if (boot != s.boot) s.broken = true;          // الجوال طفى ورجع وسط الشحن
        if (uah == Long.MIN_VALUE || uah <= 0) s.broken = true; // ما فيش عدّاد شحن
        s.maxTemp = Math.max(s.maxTemp, tempTenths);
        s.endLevel = level; s.endUah = uah;
        return s;
    }

    static final int OK = 0, SHORT = 1, HOT = 2, BROKEN = 3, ODD = 4;

    /** يرجّع {الحالة، السعة بالـ mAh} لشحنة انتهت. */
    static double[] finish(Session s, int designMah) {
        if (s == null) return new double[]{BROKEN, 0};
        if (s.broken) return new double[]{BROKEN, 0};
        int span = s.endLevel - s.startLevel;
        if (span < MIN_SPAN) return new double[]{SHORT, 0};
        if (s.maxTemp > MAX_TEMP_TENTHS) return new double[]{HOT, 0};
        double mah = (s.endUah - s.startUah) / 1000.0 / (span / 100.0);
        if (designMah > 0 && (mah < designMah * 0.5 || mah > designMah * 1.15)) return new double[]{ODD, mah};
        return new double[]{OK, mah};
    }

    /** يضيف نتيجة ويقعّد آخر 5 بس. */
    static List<Double> add(List<Double> history, double mah) {
        List<Double> l = new ArrayList<>(history);
        l.add(mah);
        while (l.size() > KEEP) l.remove(0);
        return l;
    }

    static double median(List<Double> l) {
        if (l.isEmpty()) return 0;
        List<Double> s = new ArrayList<>(l);
        Collections.sort(s);
        int n = s.size();
        return n % 2 == 1 ? s.get(n / 2) : (s.get(n / 2 - 1) + s.get(n / 2)) / 2;
    }

    static int percent(double mah, int designMah) {
        if (mah <= 0 || designMah <= 0) return -1;
        return (int) Math.min(100, Math.round(mah * 100.0 / designMah));
    }

    static String verdict(int pct) {
        if (pct < 0) return "";
        if (pct >= 90) return "حالتها ممتازة";
        if (pct >= 80) return "حالتها جيدة";
        if (pct >= 70) return "بدأت تضعف";
        return "تحتاج إلى استبدال قريبًا";
    }

    static String list(List<Double> l) {
        StringBuilder b = new StringBuilder();
        for (double d : l) { if (b.length() > 0) b.append(';'); b.append(String.format(Locale.US, "%.1f", d)); }
        return b.toString();
    }

    static List<Double> parseList(String s) {
        List<Double> l = new ArrayList<>();
        if (s == null || s.isEmpty()) return l;
        for (String p : s.split(";")) try { l.add(Double.parseDouble(p)); } catch (RuntimeException ignored) { }
        return l;
    }

    /** قراءة نظام صحيحة؟ (أندرويد يرجّع أرقام سالبة أو صفر لو ما يدعمهاش). */
    static boolean validSoh(int v) { return v >= 40 && v <= 120; }

    // ───────────── قراءات إضافية من «dumpsys battery» (سامسونج تزيد حقول خاصة بيها أحيانًا) ─────────────
    private static final Pattern SOH = Pattern.compile("(?i)(asoc|state_of_health|stateofhealth|battery_?soh|\\bsoh)\\b[^:=\\n]*[:=]\\s*(\\d{2,3})");
    private static final Pattern CYC = Pattern.compile("(?i)(cycle_?count|battery_?cycles?|\\bcycles?)\\b[^:=\\n]*[:=]\\s*(\\d{1,5})");

    /** {صحة، دورات} أو -1 لو مش موجود. */
    static int[] fromDump(String dump) {
        int soh = -1, cyc = -1;
        if (dump != null) {
            Matcher m = SOH.matcher(dump);
            while (m.find()) { int v = Integer.parseInt(m.group(2)); if (validSoh(v)) { soh = v; break; } }
            m = CYC.matcher(dump);
            while (m.find()) { int v = Integer.parseInt(m.group(2)); if (v >= 0 && v < 20000) { cyc = v; break; } }
        }
        return new int[]{soh, cyc};
    }
}
