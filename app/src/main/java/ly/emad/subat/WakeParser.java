package ly.emad.subat;

import java.util.HashMap;
import java.util.Map;

/**
 * «مين يصحّي الجوال»: يقرأ من «dumpsys batterystats --checkin» (منذ آخر شحن كامل):
 *  - wua: منبّهات توقظ الجوال من النوم (عددها لكل تطبيق)
 *  - wl : أقفال الإيقاظ الجزئية التي تبقي المعالج صاحيًا (مدتها وعددها)
 * منطق خالص يُختبر على الحاسوب.
 */
final class WakeParser {
    final Map<Integer, Integer> wakeups = new HashMap<>();
    final Map<Integer, Long> lockMs = new HashMap<>();
    final Map<Integer, Integer> lockCount = new HashMap<>();
    int lines;

    boolean feed(String line) {
        if (line == null) return true;
        lines++;
        if (!line.startsWith("9,")) return true;
        String[] f = line.split(",");
        if (f.length < 6 || !"l".equals(f[2])) return true;
        int uid;
        try { uid = Integer.parseInt(f[1]); } catch (NumberFormatException e) { return true; }
        if ("wua".equals(f[3])) {
            // 9,uid,l,wua,الاسم,العدد  (الاسم قد يحتوي فواصل، فالعدد آخر حقل)
            try { addI(wakeups, uid, Integer.parseInt(f[f.length - 1])); } catch (NumberFormatException ignored) { }
        } else if ("wl".equals(f[3])) {
            // 9,uid,l,wl,الاسم,وقت_كامل,f,عدد,وقت_جزئي,p,عدد,...
            for (int i = 5; i < f.length - 1; i++) {
                if ("p".equals(f[i]) && i >= 1) {
                    try {
                        long ms = Long.parseLong(f[i - 1]);
                        int n = Integer.parseInt(f[i + 1]);
                        Long o = lockMs.get(uid);
                        lockMs.put(uid, (o == null ? 0 : o) + ms);
                        addI(lockCount, uid, n);
                    } catch (NumberFormatException ignored) { }
                    break;
                }
            }
        }
        return true;
    }

    private static void addI(Map<Integer, Integer> m, int k, int v) {
        Integer o = m.get(k);
        m.put(k, (o == null ? 0 : o) + v);
    }

    static WakeParser parse(String all) {
        WakeParser p = new WakeParser();
        for (String l : all.split("\n")) p.feed(l);
        return p;
    }
}
