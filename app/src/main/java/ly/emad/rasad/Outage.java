package ly.emad.rasad;

import java.util.ArrayList;
import java.util.List;

/** انقطاع واحد في السجل. يُحفظ سطرًا مفصولًا بعلامات جدولة. */
final class Outage {
    static final int NO_DBM = Integer.MIN_VALUE;
    static final String FIX_NONE = "", FIX_SELF = "self", FIX_AIRPLANE = "airplane", FIX_OFF = "off";

    String line = "";      // اسم الخط كما يظهر في الجوال
    long start;            // بداية الانقطاع الفعلية (قبل مهلة السماح)
    long end = -1;         // -1 = ما زال منقطعًا
    boolean screenOff;     // الشاشة كانت مطفأة لحظة الانقطاع
    boolean emergency;     // «مكالمات الطوارئ فقط»
    int dbm = NO_DBM;      // قوة الإشارة قبل الانقطاع
    String fix = FIX_NONE; // كيف رجعت: بنفسها، بوضع الطيران، أو انطفأ الخط
    int attempts;          // محاولات الإرجاع التلقائي

    boolean open() { return end < 0; }
    long duration(long now) { return (end < 0 ? now : end) - start; }

    String encode() {
        return clean(line) + "\t" + start + "\t" + end + "\t" + (screenOff ? 1 : 0) + "\t" + (emergency ? 1 : 0)
                + "\t" + (dbm == NO_DBM ? "" : String.valueOf(dbm)) + "\t" + clean(fix) + "\t" + attempts;
    }

    static Outage decode(String s) {
        if (s == null || s.isEmpty()) return null;
        String[] p = s.split("\t", -1);
        if (p.length < 7) return null;
        try {
            Outage o = new Outage();
            o.line = p[0];
            o.start = Long.parseLong(p[1]);
            o.end = Long.parseLong(p[2]);
            o.screenOff = "1".equals(p[3]);
            o.emergency = "1".equals(p[4]);
            o.dbm = p[5].isEmpty() ? NO_DBM : Integer.parseInt(p[5]);
            o.fix = p[6];
            o.attempts = p.length > 7 && !p[7].isEmpty() ? Integer.parseInt(p[7]) : 0;
            return o;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static String encodeAll(List<Outage> list) {
        StringBuilder sb = new StringBuilder();
        for (Outage o : list) sb.append(o.encode()).append('\n');
        return sb.toString();
    }

    static List<Outage> decodeAll(String text) {
        List<Outage> out = new ArrayList<>();
        if (text == null) return out;
        for (String l : text.split("\n")) {
            Outage o = decode(l);
            if (o != null) out.add(o);
        }
        return out;
    }

    private static String clean(String s) {
        return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ');
    }
}
