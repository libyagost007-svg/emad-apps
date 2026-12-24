package ly.emad.subat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * «الأكثر استنزاف»: كل شي بنسبة مئوية من مجموع اللي نزل من البطارية، في ثلاث تبويبات
 * (التطبيقات / خدمات النظام / الاتصالات).
 * - التقدير (بلا تصحيح لاسلكي): من وقت الاستعمال والشاشة والبيانات والإشارة.
 * - القياس الدقيق: من «batterystats» في أندرويد (mAh حقيقية).
 * منطق خالص يُختبر على الحاسوب.
 */
final class Drain {
    private Drain() { }

    static final int APPS = 0, SYS = 1, NET = 2;

    static final class Row {
        final String key, name; final int tab; final double mah; final String detail;
        double pct;
        Row(String key, String name, int tab, double mah, String detail) {
            this.key = key; this.name = name; this.tab = tab; this.mah = Math.max(0, mah); this.detail = detail == null ? "" : detail;
        }
    }

    static final class Result {
        final List<Row> rows = new ArrayList<>();
        boolean precise;
        double total;
        List<Row> tab(int t) {
            List<Row> l = new ArrayList<>();
            for (Row r : rows) if (r.tab == t) l.add(r);
            return l;
        }
    }

    /** يحسب النسب ويرتّب كل تبويب من الأعلى للأقل، ويشيل اللي أقل من 0.05%. */
    static Result finish(Result r) {
        double t = 0;
        for (Row x : r.rows) t += x.mah;
        r.total = t;
        List<Row> keep = new ArrayList<>();
        for (Row x : r.rows) {
            x.pct = t <= 0 ? 0 : x.mah * 100.0 / t;
            if (x.pct >= 0.05) keep.add(x);
        }
        keep.sort((a, b) -> Double.compare(b.mah, a.mah));
        r.rows.clear();
        r.rows.addAll(keep);
        return r;
    }

    static String pct(double p) {
        if (p >= 10) return String.format(Locale.US, "%.0f%%", p);
        if (p >= 1) return String.format(Locale.US, "%.1f%%", p).replace(".0%", "%");
        return String.format(Locale.US, "%.1f%%", Math.max(0.1, p));
    }

    // ───────────── الخطوط: وقت الإشارة الضعيفة لكل خط ─────────────

    /** {label, totalMs, weakMs} لكل خط. */
    static final class Line {
        final String label; long totalMs, weakMs;
        Line(String label) { this.label = label; }
    }

    /**
     * من سجل تغيّر الإشارة: كل عنصر {t, subId, level}. المستوى 0 أو 1 = ضعيفة (أو بلا تغطية).
     */
    static Map<Integer, Line> lines(List<long[]> log, Map<Integer, String> labels, long t0, long t1) {
        Map<Integer, Line> out = new LinkedHashMap<>();
        Map<Integer, long[]> last = new HashMap<>(); // sub -> {t, level}
        List<long[]> s = new ArrayList<>(log);
        s.sort((a, b) -> Long.compare(a[0], b[0]));
        for (long[] e : s) {
            int sub = (int) e[1];
            long[] p = last.get(sub);
            if (p != null) add(out, labels, sub, p[0], e[0], p[1], t0, t1);
            last.put(sub, new long[]{e[0], e[2]});
        }
        for (Map.Entry<Integer, long[]> e : last.entrySet()) add(out, labels, e.getKey(), e.getValue()[0], t1, e.getValue()[1], t0, t1);
        return out;
    }

    private static void add(Map<Integer, Line> out, Map<Integer, String> labels, int sub, long a, long b, long level, long t0, long t1) {
        long x = Math.max(a, t0), y = Math.min(b, t1);
        if (y <= x) return;
        Line l = out.get(sub);
        if (l == null) { l = new Line(labels.containsKey(sub) ? labels.get(sub) : "الخط"); out.put(sub, l); }
        l.totalMs += y - x;
        if (level <= 1) l.weakMs += y - x;
    }

    /** مدة المكالمات من سجل {t, 1=بدأت / 0=انتهت}. */
    static long callMs(List<long[]> log, long t0, long t1) {
        long sum = 0, at = -1;
        List<long[]> s = new ArrayList<>(log);
        s.sort((a, b) -> Long.compare(a[0], b[0]));
        for (long[] e : s) {
            if (e[1] == 1 && at < 0) at = e[0];
            else if (e[1] == 0 && at >= 0) { sum += Math.max(0, Math.min(e[0], t1) - Math.max(at, t0)); at = -1; }
        }
        if (at >= 0) sum += Math.max(0, t1 - Math.max(at, t0));
        return sum;
    }

    // ───────────── التقدير بلا تصحيح لاسلكي ─────────────

    // تيار تقريبي (mA) لجوال حديث؛ المهم هنا النسبة بين البنود، مش الرقم نفسه
    static final double SCREEN_MA = 220, FG_MA = 70, BG_ON_MA = 22, BG_OFF_MA = 38, START_OFF_MAH = 0.25,
            IDLE_MA = 7, CELL_MA = 4, WEAK_EXTRA_MA = 22, CALL_MA = 190, MOBILE_MAH_PER_MB = 0.9, WIFI_MAH_PER_MB = 0.12,
            CPU_MA = 120;
    static final double H = 3_600_000.0;

    static final class In {
        Map<String, Meter.Stat> apps = new HashMap<>();
        long onMs, offMs, mobileBytes = -1, wifiBytes = -1, callMs;
        Map<Integer, Line> lines = new LinkedHashMap<>();
        /** نت كل تطبيق وهو في الخلفية {خط، واي فاي} بالبايت (من إحصائيات الشبكة، بدون ADB). */
        Map<String, long[]> bgBytes = new HashMap<>();
        /** تطبيقنا: وقت المعالج المقاس فعلًا (ms) من بداية العملية؛ -1 = ما فيش. */
        String ownPkg; long ownCpuMs = -1;
    }

    /**
     * كم يكلّف تطبيق في الخلفية فعلًا (mAh)، من إشارات تفرّق النايم من اللي يخدم:
     * مرات تشغيله والشاشة مطفأة (كل مرة يصحّي الجوال) والنت اللي سحبه وهو في الخلفية.
     * وجود «خدمة أمامية» طول اليوم ما يتحسبش: أغلب الوقت تكون نايمة، وسجل الاستخدام ما يفرّقش.
     */
/** أقل كلفة خلفية (mAh) نعتبر فيها التطبيق «يخدم» مش نايم: 4 تصحيات، أو ~1 ميجا خط، أو ~8 ميجا واي فاي. */
    static final double BUSY_MAH = 1.0;

    /** الأكثر شغل فعلي في الخلفية (تنازلي)، بدون تطبيقنا، واللي كلفته أقل من BUSY_MAH ما يدخلش. */
    static List<String> busyTop(Map<String, Meter.Stat> apps, Map<String, long[]> bytes, int n, String own) {
        java.util.Set<String> keys = new java.util.HashSet<>(apps.keySet());
        if (bytes != null) keys.addAll(bytes.keySet());
        keys.remove(own);
        List<String> l = new ArrayList<>();
        Map<String, Double> cost = new HashMap<>();
        for (String k : keys) {
            Meter.Stat s = apps.containsKey(k) ? apps.get(k) : new Meter.Stat();
            double c = bgCost(s, bytes == null ? null : bytes.get(k));
            if (c >= BUSY_MAH) { l.add(k); cost.put(k, c); }
        }
        l.sort((a, b) -> Double.compare(cost.get(b), cost.get(a)));
        return l.size() > n ? new ArrayList<>(l.subList(0, n)) : l;
    }

    /** وصف قصير لشغل الخلفية: «صحّى الجوال 6 مرات · نت 3.2 ميجا». */
    static String busyText(Meter.Stat s, long[] b) {
        List<String> d = new ArrayList<>();
        if (s.startsOff > 0) d.add("أيقظ الهاتف " + s.startsOff + " مرة");
        if (b != null && b[0] + b[1] >= 100_000) d.add("بيانات " + size(b[0] + b[1]));
        return String.join(" · ", d);
    }

        static double bgCost(Meter.Stat s, long[] bytes) {
        double mah = s.startsOff * START_OFF_MAH;
        if (bytes != null) mah += bytes[0] / 1e6 * MOBILE_MAH_PER_MB + bytes[1] / 1e6 * WIFI_MAH_PER_MB;
        return mah;
    }

    static Result estimate(In in, Function<String, String> label, Predicate<String> system) {
        Result r = new Result();
        long attMobile = 0, attWifi = 0;
        java.util.Set<String> keys = new java.util.LinkedHashSet<>(in.apps.keySet());
        keys.addAll(in.bgBytes.keySet());
        if (in.ownPkg != null && in.ownCpuMs > 0) keys.add(in.ownPkg);
        for (String k : keys) {
            Meter.Stat s = in.apps.containsKey(k) ? in.apps.get(k) : new Meter.Stat();
            long[] b = in.bgBytes.get(k);
            if (b != null) { attMobile += b[0]; attWifi += b[1]; }
            boolean own = k.equals(in.ownPkg) && in.ownCpuMs > 0;
            // قدامك يتحسب بوقت الشاشة؛ الخلفية بالإشارات الحقيقية بس (bgCost)، وتطبيقنا بمعالجه المقاس
            double mah = s.fgMs / H * FG_MA + bgCost(s, b) + (own ? in.ownCpuMs / H * CPU_MA : 0);
            if (mah <= 0) continue;
            List<String> d = new ArrayList<>();
            if (s.fgMs > 0) d.add("في الواجهة " + dur(s.fgMs));
            if (own) d.add("معالج مُقاس " + dur(in.ownCpuMs));
            if (s.startsOff > 0) d.add("أيقظ الهاتف " + s.startsOff + " مرة");
            if (b != null && b[0] + b[1] >= 100_000) d.add("بيانات في الخلفية " + size(b[0] + b[1]));
            if (s.bgMs() >= 60_000) d.add("موجود في الخلفية " + dur(s.bgMs()));
            r.rows.add(new Row(k, label.apply(k), system.test(k) ? SYS : APPS, mah, String.join(" · ", d)));
        }
        // النت اللي انحسب على التطبيقات ما ينحسبش مرة ثانية في «بيانات الخط» و«الواي فاي»
        if (in.mobileBytes > 0) in.mobileBytes = Math.max(0, in.mobileBytes - attMobile);
        if (in.wifiBytes > 0) in.wifiBytes = Math.max(0, in.wifiBytes - attWifi);
        if (in.onMs > 0) r.rows.add(new Row("screen", "الشاشة", SYS, in.onMs / H * SCREEN_MA, "مفتوحة " + dur(in.onMs)));
        if (in.offMs > 0) r.rows.add(new Row("idle", "الجهاز وهو خامل", SYS, in.offMs / H * IDLE_MA, "الشاشة مطفأة " + dur(in.offMs)));
        int n = 0;
        for (Map.Entry<Integer, Line> e : in.lines.entrySet()) {
            Line l = e.getValue();
            n++;
            double mah = l.totalMs / H * CELL_MA + l.weakMs / H * WEAK_EXTRA_MA;
            r.rows.add(new Row("line" + e.getKey(), l.label + ": انتظار الشبكة", NET, mah,
                    l.weakMs > 0 ? "إشارة ضعيفة " + dur(l.weakMs) : "إشارة جيدة"));
        }
        if (n == 0 && in.onMs + in.offMs > 0)
            r.rows.add(new Row("cell", "الخط: انتظار الشبكة", NET, (in.onMs + in.offMs) / H * CELL_MA, "اسمح بقراءة حالة الهاتف لتفصيل الخطين"));
        if (in.mobileBytes > 0) r.rows.add(new Row("mobile", "بيانات الخط", NET, in.mobileBytes / 1e6 * MOBILE_MAH_PER_MB, size(in.mobileBytes)));
        if (in.wifiBytes > 0) r.rows.add(new Row("wifi", "الواي فاي", NET, in.wifiBytes / 1e6 * WIFI_MAH_PER_MB, size(in.wifiBytes)));
        if (in.callMs > 0) r.rows.add(new Row("calls", "المكالمات", NET, in.callMs / H * CALL_MA, dur(in.callMs)));
        return finish(r);
    }

    // ───────────── القياس الدقيق من batterystats ─────────────

    static final class Stats {
        double capacity, computed;
        /** مكوّن عام -> {الجهاز كله، منه للتطبيقات} */
        final Map<String, double[]> global = new LinkedHashMap<>();
        final List<Uid> uids = new ArrayList<>();
    }

    static final class Uid {
        final int uid; final double total; final Map<String, Double> parts = new HashMap<>();
        Uid(int uid, double total) { this.uid = uid; this.total = total; }
    }

    static final String CMD = "dumpsys batterystats --charged | sed -n '/Estimated power use/,/^  [A-Z][a-z]/p' | head -4000";

    private static final Pattern NUM = Pattern.compile("[-+]?\\d+(?:\\.\\d+)?(?:[eE][-+]?\\d+)?");
    private static final Pattern GLOBAL = Pattern.compile("^\\s+([A-Za-z_][A-Za-z0-9_ ]*?):\\s*(" + NUM.pattern() + ")(?:\\s+apps:\\s*(" + NUM.pattern() + "))?");
    private static final Pattern UID = Pattern.compile("^\\s*(?:UID|Uid)\\s+(\\S+?):\\s*(" + NUM.pattern() + ")");
    private static final Pattern PART = Pattern.compile("([A-Za-z_][A-Za-z0-9_]*)=(" + NUM.pattern() + ")");
    private static final Pattern CAP = Pattern.compile("Capacity:\\s*(" + NUM.pattern() + ").*?Computed drain:\\s*(" + NUM.pattern() + ")");

    static Stats parse(String dump) {
        Stats s = new Stats();
        if (dump == null) return s;
        boolean in = false, global = false, sub = false;
        Uid cur = null;
        for (String raw : dump.split("\n")) {
            String l = raw.replace("\r", "");
            if (l.contains("Estimated power use")) { in = true; continue; }
            if (!in) continue;
            Matcher m = CAP.matcher(l);
            if (m.find()) { s.capacity = d(m.group(1)); s.computed = d(m.group(2)); continue; }
            if (l.trim().equals("Global")) { global = true; sub = false; cur = null; continue; }
            if (l.trim().startsWith("(")) { sub = true; continue; } // تفصيل حسب الحالة: مكرر، نتجاهله
            m = UID.matcher(l);
            if (m.find()) {
                global = false;
                int u = uid(m.group(1));
                cur = new Uid(u, d(m.group(2)));
                s.uids.add(cur);
                parts(cur, l.substring(m.end()));
                continue;
            }
            if (cur != null && l.startsWith("    ") && l.contains("=")) { parts(cur, l); continue; }
            if (global && !sub) {
                m = GLOBAL.matcher(l);
                if (m.find()) {
                    String name = m.group(1).trim().toLowerCase(Locale.US).replace(' ', '_');
                    if (!s.global.containsKey(name))
                        s.global.put(name, new double[]{d(m.group(2)), m.group(3) == null ? 0 : d(m.group(3))});
                }
            }
            // الصيغة القديمة (أندرويد 11 وما قبل): «Screen: 12.3» و«Cell standby: 4»
            if (!global && cur == null) {
                m = GLOBAL.matcher(l);
                if (m.find()) {
                    String name = m.group(1).trim().toLowerCase(Locale.US);
                    String k = name.equals("screen") ? "screen" : name.equals("cell standby") ? "cell_standby" : name.equals("phone calls") ? "phone"
                            : name.equals("wifi") ? "wifi" : name.equals("idle") ? "idle" : name.equals("bluetooth") ? "bluetooth" : null;
                    if (k != null && !s.global.containsKey(k)) s.global.put(k, new double[]{d(m.group(2)), 0});
                }
            }
        }
        return s;
    }

    private static void parts(Uid u, String s) {
        Matcher p = PART.matcher(s);
        while (p.find()) {
            String k = p.group(1).toLowerCase(Locale.US);
            if (!u.parts.containsKey(k)) u.parts.put(k, d(p.group(2)));
        }
    }

    private static double d(String s) { try { return Double.parseDouble(s); } catch (RuntimeException e) { return 0; } }

    /** «u0a147» -> 10147، «u10a5» -> 1010005، «1000» -> 1000، معزولة «u0i3» -> 99000+3. */
    static int uid(String s) {
        try {
            if (s.matches("\\d+")) return Integer.parseInt(s);
            Matcher m = Pattern.compile("u(\\d+)a(\\d+)").matcher(s);
            if (m.matches()) return Integer.parseInt(m.group(1)) * 100000 + 10000 + Integer.parseInt(m.group(2));
            m = Pattern.compile("u(\\d+)(?:ai|i)(\\d+)").matcher(s);
            if (m.matches()) return Integer.parseInt(m.group(1)) * 100000 + 99000 + Integer.parseInt(m.group(2));
        } catch (RuntimeException ignored) { }
        return -1;
    }

    /** أسماء معرّفات النظام المعروفة. */
    static String systemName(int uid) {
        switch (uid % 100000) {
            case 0: return "نواة أندرويد";
            case 1000: return "نظام أندرويد";
            case 1001: return "خدمات الهاتف والخطوط";
            case 1002: return "البلوتوث";
            case 1010: return "خدمة الواي فاي";
            case 1013: return "الوسائط";
            case 1021: return "تحديد الموقع (GPS)";
            case 1027: return "NFC";
            case 1041: return "الصوت";
            case 1047: return "الكاميرا";
            case 1068: return "الشبكة";
            default: return (uid % 100000) >= 99000 ? "عمليات مؤقتة للتطبيقات" : "خدمة نظام " + uid;
        }
    }

    /** وصف تطبيق/خدمة لمعرّف: {الاسم، نظام؟ "1":"0"}. */
    interface Names { String[] of(int uid); }

    private static final String[] RADIO = {"screen", "mobile_radio", "wifi", "bluetooth", "phone"};

    static Result precise(Stats s, Names names, Map<Integer, Line> lines) {
        Result r = new Result();
        r.precise = true;
        double[] screen = s.global.get("screen"), radio = s.global.get("mobile_radio"), wifi = s.global.get("wifi"),
                phone = s.global.get("phone"), idle = s.global.get("idle"), bt = s.global.get("bluetooth"), cell = s.global.get("cell_standby");
        // حصة كل مكوّن من أرقام التطبيقات، نشيلها من التطبيق ونعرضها في مكانها (الشاشة/الاتصالات) زي صفحة سامسونج
        double sumUid = 0;
        for (Uid u : s.uids) sumUid += u.total;
        Map<String, Double> appsPart = new HashMap<>();
        for (String k : RADIO) { double[] g = s.global.get(k); appsPart.put(k, g == null ? 0 : g[1]); }
        Map<Integer, double[]> merged = new LinkedHashMap<>(); // uid -> {mah}
        for (Uid u : s.uids) {
            double v = u.total;
            for (String k : RADIO) {
                Double p = u.parts.get(k);
                if (p != null) v -= p;
                else if (u.parts.isEmpty() && sumUid > 0) v -= appsPart.get(k) * (u.total / sumUid); // بلا تفصيل: نشيل حصته بالتناسب
            }
            double[] m = merged.get(u.uid);
            if (m == null) merged.put(u.uid, new double[]{Math.max(0, v)}); else m[0] += Math.max(0, v);
        }
        for (Map.Entry<Integer, double[]> e : merged.entrySet()) {
            int u = e.getKey();
            String[] n = u % 100000 < 10000 || u % 100000 >= 99000 ? new String[]{systemName(u), "1"} : names.of(u);
            if (n == null) n = new String[]{"تطبيق " + u, "0"};
            r.rows.add(new Row("uid" + u, n[0], "1".equals(n[1]) ? SYS : APPS, e.getValue()[0], ""));
        }
        if (screen != null) r.rows.add(new Row("screen", "الشاشة", SYS, screen[0], mah(screen[0])));
        if (idle != null) r.rows.add(new Row("idle", "الجهاز وهو خامل", SYS, idle[0], mah(idle[0])));
        // باقي مكوّنات الجهاز اللي ما تخص حتى تطبيق
        double rest = 0;
        for (Map.Entry<String, double[]> e : s.global.entrySet()) {
            String k = e.getKey();
            if (k.equals("screen") || k.equals("idle") || k.equals("mobile_radio") || k.equals("wifi") || k.equals("phone")
                    || k.equals("bluetooth") || k.equals("cell_standby")) continue;
            rest += Math.max(0, e.getValue()[0] - e.getValue()[1]);
        }
        if (rest > 0) r.rows.add(new Row("hw", "مكوّنات الجهاز (معالج، حساسات…)", SYS, rest, mah(rest)));
        double standby = cell != null ? cell[0] : radio == null ? 0 : radio[0] - radio[1];
        if (standby > 0) {
            double w = 0;
            for (Line l : lines.values()) w += l.totalMs + 4.0 * l.weakMs;
            if (lines.size() >= 2 && w > 0) {
                for (Map.Entry<Integer, Line> e : lines.entrySet()) {
                    Line l = e.getValue();
                    double part = standby * (l.totalMs + 4.0 * l.weakMs) / w;
                    r.rows.add(new Row("line" + e.getKey(), l.label + ": انتظار الشبكة", NET, part,
                            mah(part) + (l.weakMs > 0 ? " · إشارة ضعيفة " + dur(l.weakMs) : "") + " · التقسيم بين الخطين حسب الإشارة"));
                }
            } else r.rows.add(new Row("cell", "الخط: انتظار الشبكة", NET, standby, mah(standby)));
        }
        if (radio != null && radio[1] > 0) r.rows.add(new Row("mobile", "بيانات الخط", NET, radio[1], mah(radio[1])));
        if (wifi != null) r.rows.add(new Row("wifi", "الواي فاي", NET, wifi[0], mah(wifi[0])));
        if (phone != null) r.rows.add(new Row("calls", "المكالمات", NET, phone[0], mah(phone[0])));
        if (bt != null) r.rows.add(new Row("bt", "البلوتوث", NET, bt[0], mah(bt[0])));
        finish(r);
        return withMah(r);
    }

    private static Result withMah(Result r) {
        List<Row> l = new ArrayList<>();
        for (Row x : r.rows) {
            Row y = x.detail.isEmpty() ? new Row(x.key, x.name, x.tab, x.mah, mah(x.mah)) : x;
            y.pct = x.pct;
            l.add(y);
        }
        r.rows.clear();
        r.rows.addAll(l);
        return r;
    }

    static String mah(double v) {
        return v >= 10 ? String.format(Locale.US, "%.0f mAh", v) : String.format(Locale.US, "%.1f mAh", v);
    }

    static String dur(long ms) {
        long m = ms / 60_000;
        if (m < 1) return "أقل من دقيقة";
        if (m < 60) return m + " د";
        long h = m / 60;
        return m % 60 == 0 ? h + " س" : h + " س " + (m % 60) + " د";
    }

    static String size(long b) {
        double mb = b / 1e6;
        return mb >= 1000 ? String.format(Locale.US, "%.1f جيجا", mb / 1000) : String.format(Locale.US, "%.0f ميجا", Math.max(1, mb));
    }
}
