package ly.emad.subat;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * يقرأ تقدير استهلاك كل تطبيق (mAh) من مخرجات «dumpsys batterystats».
 * يفهم الصيغة النصية (قسم Estimated power use) وصيغة --checkin (أسطر pwi).
 * منطق خالص بدون أندرويد حتى يُختبر على الحاسوب.
 */
final class BatteryParser {
    private static final Pattern UID_LINE =
            Pattern.compile("^\\s*uid\\s+(u(\\d+)a(\\d+)|\\d+)\\s*:\\s*([0-9]+(?:\\.[0-9]+)?)", Pattern.CASE_INSENSITIVE);
    private static final Pattern CAPACITY =
            Pattern.compile("capacity:\\s*([0-9]+(?:\\.[0-9]+)?)", Pattern.CASE_INSENSITIVE);

    /** الاستهلاك لكل uid (بالـ mAh). */
    final Map<Integer, Double> byUid = new HashMap<>();
    double capacity;

    boolean sawSection;
    int lines;
    private boolean inSection;
    private int sectionIndent = -1;

    /** يحوّل u0a245 أو 10245 إلى رقم uid. */
    static int uidOf(String token) {
        Matcher m = Pattern.compile("u(\\d+)a(\\d+)", Pattern.CASE_INSENSITIVE).matcher(token);
        if (m.matches()) return Integer.parseInt(m.group(1)) * 100000 + 10000 + Integer.parseInt(m.group(2));
        return Integer.parseInt(token);
    }

    private static int indent(String s) {
        int i = 0;
        while (i < s.length() && (s.charAt(i) == ' ' || s.charAt(i) == '\t')) i++;
        return i;
    }

    /** يُغذّى سطرًا سطرًا. يرجع false حين ينتهي القسم المطلوب ولا حاجة لمزيد. */
    boolean feed(String line) {
        if (line == null) return true;
        lines++;
        // صيغة checkin: 9,0,l,pwi,uid,10245,45.2,...
        if (line.indexOf(",pwi,uid,") > 0) {
            String[] f = line.split(",");
            if (f.length > 6 && "pwi".equals(f[3]) && "uid".equals(f[4])) {
                try { add(Integer.parseInt(f[5]), Double.parseDouble(f[6])); } catch (NumberFormatException ignored) { }
            }
            return true;
        }
        if (line.indexOf(",pws,") > 0) {
            String[] f = line.split(",");
            if (f.length > 4 && "pws".equals(f[3])) {
                try { capacity = Double.parseDouble(f[4]); } catch (NumberFormatException ignored) { }
            }
            return true;
        }
        String low = line.toLowerCase();
        if (!inSection) {
            if (low.contains("estimated power use")) {
                inSection = true;
                sawSection = true;
                sectionIndent = indent(line);
            }
            return true;
        }
        if (line.trim().isEmpty()) return true;
        if (indent(line) <= sectionIndent) { inSection = false; return !byUid.isEmpty() ? false : true; }
        if (capacity == 0) {
            Matcher c = CAPACITY.matcher(line);
            if (c.find()) { capacity = Double.parseDouble(c.group(1)); return true; }
        }
        Matcher m = UID_LINE.matcher(line);
        if (m.find()) {
            try { add(uidOf(m.group(1)), Double.parseDouble(m.group(4))); } catch (NumberFormatException ignored) { }
        }
        return true;
    }

    private void add(int uid, double mah) {
        Double old = byUid.get(uid);
        byUid.put(uid, old == null ? mah : old + mah);
    }

    double total() {
        double t = 0;
        for (double v : byUid.values()) t += v;
        return t;
    }

    static BatteryParser parse(String all) {
        BatteryParser p = new BatteryParser();
        for (String l : all.split("\n")) if (!p.feed(l)) break;
        return p;
    }
}
