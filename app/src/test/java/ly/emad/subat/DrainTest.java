package ly.emad.subat;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

public class DrainTest {
    static final long M = 60_000, HR = 60 * M;

    static final String DUMP = String.join("\n",
            "  Estimated power use (mAh):",
            "    Capacity: 5000, Computed drain: 1000, actual drain: 950-1050",
            "    Global",
            "      screen: 300 apps: 300 duration: 3h 0m",
            "      cpu: 250 apps: 200 duration: 5h",
            "      mobile_radio: 120 apps: 50 duration: 9h",
            "      wifi: 40 apps: 30",
            "      phone: 20 apps: 0",
            "      idle: 30 apps: 0",
            "      (on battery, screen on)",
            "      screen: 999 apps: 999",
            "  UID u0a120: 300 fg: 10 (1m) bg: 20 (2m) fgs: 0 cached: 0",
            "      screen=150 cpu=100 mobile_radio=30 wifi=20",
            "  UID 1000: 100",
            "      cpu=100",
            "  UID u0a5: 60 ( cpu=40 mobile_radio=20 )",
            "");

    static Drain.Names names() {
        return uid -> uid == 10120 ? new String[]{"واتساب", "0"} : uid == 10005 ? new String[]{"خدمات Google Play", "1"} : null;
    }

    static Drain.Row row(Drain.Result r, String key) {
        for (Drain.Row x : r.rows) if (x.key.equals(key)) return x;
        fail("ما فيش سطر " + key + " في " + keys(r));
        return null;
    }

    static List<String> keys(Drain.Result r) { List<String> l = new ArrayList<>(); for (Drain.Row x : r.rows) l.add(x.key); return l; }

    @Test public void parsesGlobalOnceAndUidParts() {
        Drain.Stats s = Drain.parse(DUMP);
        assertEquals(5000, s.capacity, 0.01);
        assertEquals(300, s.global.get("screen")[0], 0.01);   // مش 999 من التفصيل
        assertEquals(50, s.global.get("mobile_radio")[1], 0.01);
        assertEquals(3, s.uids.size());
        assertEquals(10120, s.uids.get(0).uid);
        assertEquals(150, s.uids.get(0).parts.get("screen"), 0.01);
        assertEquals(20, s.uids.get(2).parts.get("mobile_radio"), 0.01);
    }

    @Test public void preciseRowsLikeSamsungPage() {
        Drain.Result r = Drain.precise(Drain.parse(DUMP), names(), new LinkedHashMap<>());
        assertEquals(800, r.total, 0.01);
        assertEquals(100, row(r, "uid10120").mah, 0.01);            // 300 - شاشة 150 - بيانات 30 - واي فاي 20
        assertEquals(Drain.APPS, row(r, "uid10120").tab);
        assertEquals(Drain.SYS, row(r, "uid1000").tab);
        assertEquals("نظام أندرويد", row(r, "uid1000").name);
        assertEquals(Drain.SYS, row(r, "uid10005").tab);             // خدمات جوجل بلاي في النظام
        assertEquals(40, row(r, "uid10005").mah, 0.01);
        assertEquals(37.5, row(r, "screen").pct, 0.01);
        assertEquals(70, row(r, "cell").mah, 0.01);                  // انتظار الشبكة = 120 - 50
        assertEquals(Drain.NET, row(r, "cell").tab);
        assertEquals(50, row(r, "mobile").mah, 0.01);
        assertEquals(40, row(r, "wifi").mah, 0.01);
        assertEquals(20, row(r, "calls").mah, 0.01);
        assertEquals(50, row(r, "hw").mah, 0.01);
        double sum = 0;
        for (Drain.Row x : r.rows) sum += x.pct;
        assertEquals(100, sum, 0.01);
        for (int t = 0; t < 3; t++) {
            List<Drain.Row> l = r.tab(t);
            for (int i = 1; i < l.size(); i++) assertTrue(l.get(i - 1).pct >= l.get(i).pct);
        }
        assertTrue(row(r, "uid10120").detail.contains("mAh"));
    }

    @Test public void standbySplitAcrossTwoLinesByWeakSignal() {
        Map<Integer, Drain.Line> lines = new LinkedHashMap<>();
        Drain.Line a = new Drain.Line("الخط 1"); a.totalMs = 10 * HR; a.weakMs = 0;
        Drain.Line b = new Drain.Line("الخط 2 (تجوال)"); b.totalMs = 10 * HR; b.weakMs = 5 * HR;
        lines.put(1, a); lines.put(2, b);
        Drain.Result r = Drain.precise(Drain.parse(DUMP), names(), lines);
        double l1 = row(r, "line1").mah, l2 = row(r, "line2").mah;
        assertEquals(70, l1 + l2, 0.01);
        assertTrue(l2 > l1 * 2);
        assertTrue(row(r, "line2").name.startsWith("الخط 2"));
    }

    @Test public void realEmulatorFormatAndroid16() {
        String d = String.join("\n",
                "  Estimated power use (mAh):",
                "    Capacity: 1000, Computed drain: 0, actual drain: 0",
                "    Global",
                "    cpu: 0.00489 apps: 0.00481 duration: 2m 55s 961ms ",
                "    sensors: 0.445 apps: 0.445",
                "    GPU: 0.000333 apps: 0",
                "      (on battery, screen on)",
                "      cpu: 0.00489 apps: 0.00481 duration: 2m 55s 961ms ",
                "  UID u0a147: 0.446 fg: 0.00186 (733ms) bg: 0.313 (2m 1s 261ms) fgs: 0.121 (47s 840ms) cached: 0.00956 (3s 771ms)");
        Drain.Stats s = Drain.parse(d);
        assertEquals(3, s.global.size());
        assertEquals(1, s.uids.size());
        assertEquals(10147, s.uids.get(0).uid);
        Drain.Result r = Drain.precise(s, u -> new String[]{"تطبيق", "0"}, new HashMap<>());
        assertFalse(r.rows.isEmpty());
        assertEquals(Drain.APPS, r.rows.get(0).tab);
    }

    @Test public void uidNames() {
        assertEquals(10147, Drain.uid("u0a147"));
        assertEquals(1010005, Drain.uid("u10a5"));
        assertEquals(1000, Drain.uid("1000"));
        assertEquals(99003, Drain.uid("u0i3"));
        assertEquals(-1, Drain.uid("x"));
        assertEquals("نظام أندرويد", Drain.systemName(1000));
    }

    @Test public void estimateSumsTo100AndSplitsTabs() {
        Drain.In in = new Drain.In();
        Meter.Stat wa = new Meter.Stat(); wa.fgMs = HR; wa.bgOffMs = 2 * HR; wa.startsOff = 10;
        Meter.Stat gms = new Meter.Stat(); gms.bgOffMs = 3 * HR;
        in.apps.put("com.whatsapp", wa);
        in.apps.put("com.google.android.gms", gms);
        in.onMs = 3 * HR; in.offMs = 21 * HR;
        in.mobileBytes = 300_000_000L; in.wifiBytes = 1_200_000_000L; in.callMs = 30 * M;
        Drain.Line l = new Drain.Line("الخط 2"); l.totalMs = 24 * HR; l.weakMs = 3 * HR;
        in.lines.put(2, l);
        Drain.Result r = Drain.estimate(in, p -> p, p -> p.equals("com.google.android.gms"));
        double sum = 0;
        for (Drain.Row x : r.rows) sum += x.pct;
        assertEquals(100, sum, 0.01);
        assertEquals(Drain.APPS, row(r, "com.whatsapp").tab);
        assertEquals(Drain.SYS, row(r, "com.google.android.gms").tab);
        assertEquals(Drain.SYS, row(r, "screen").tab);
        assertEquals(Drain.NET, row(r, "line2").tab);
        assertEquals(Drain.NET, row(r, "mobile").tab);
        assertEquals(Drain.NET, row(r, "wifi").tab);
        assertEquals(Drain.NET, row(r, "calls").tab);
        assertTrue(row(r, "line2").detail.contains("ضعيفة"));
        assertFalse(r.precise);
        assertEquals("الشاشة", r.rows.get(0).name);  // الشاشة الأعلى هنا
    }

    @Test public void signalLogToWeakTime() {
        List<long[]> log = new ArrayList<>();
        log.add(new long[]{0, 1, 4});
        log.add(new long[]{2 * HR, 1, 1});   // ضعيفة ساعة
        log.add(new long[]{3 * HR, 1, 3});
        log.add(new long[]{0, 2, 0});        // الخط 2 بلا تغطية طول الوقت
        Map<Integer, String> labels = new HashMap<>();
        labels.put(1, "الخط 1"); labels.put(2, "الخط 2");
        Map<Integer, Drain.Line> m = Drain.lines(log, labels, 0, 4 * HR);
        assertEquals(4 * HR, m.get(1).totalMs);
        assertEquals(HR, m.get(1).weakMs);
        assertEquals(4 * HR, m.get(2).weakMs);
        assertEquals("الخط 2", m.get(2).label);
    }

    @Test public void callDuration() {
        List<long[]> log = new ArrayList<>();
        log.add(new long[]{10 * M, 1}); log.add(new long[]{15 * M, 0});
        log.add(new long[]{50 * M, 1});
        assertEquals(15 * M, Drain.callMs(log, 0, 60 * M));
    }

    @Test public void percentText() {
        assertEquals("38%", Drain.pct(37.5));
        assertEquals("4.2%", Drain.pct(4.24));
        assertEquals("0.1%", Drain.pct(0.06));
    }
}
