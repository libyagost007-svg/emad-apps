package ly.emad.subat;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

public class HealthTest {
    static Health.Session charge(int from, int to, long uahFrom, long uahTo, int temp, int bootStart, int bootEnd) {
        Health.Session s = Health.sample(null, from, uahFrom, 300, bootStart);
        s = Health.sample(s, (from + to) / 2, (uahFrom + uahTo) / 2, temp, bootStart);
        return Health.sample(s, to, uahTo, 300, bootEnd);
    }

    @Test public void learnsCapacityFromCharge() {
        // 30% ← 85%: دخل 2,585 mAh → السعة 4,700
        double[] f = Health.finish(charge(30, 85, 1_410_000, 3_995_000, 320, 5, 5), 5000);
        assertEquals(Health.OK, (int) f[0]);
        assertEquals(4700, f[1], 1);
        assertEquals(94, Health.percent(f[1], 5000));
    }

    @Test public void shortChargeIgnored() {
        assertEquals(Health.SHORT, (int) Health.finish(charge(60, 75, 3_000_000, 3_700_000, 300, 1, 1), 5000)[0]);
    }

    @Test public void hotChargeIgnored() {
        assertEquals(Health.HOT, (int) Health.finish(charge(20, 90, 1_000_000, 4_300_000, 450, 1, 1), 5000)[0]);
    }

    @Test public void rebootMidChargeIgnored() {
        assertEquals(Health.BROKEN, (int) Health.finish(charge(20, 90, 1_000_000, 4_300_000, 300, 1, 2), 5000)[0]);
    }

    @Test public void noChargeCounterIgnored() {
        Health.Session s = Health.sample(null, 20, Long.MIN_VALUE, 300, 1);
        s = Health.sample(s, 90, Long.MIN_VALUE, 300, 1);
        assertEquals(Health.BROKEN, (int) Health.finish(s, 5000)[0]);
    }

    @Test public void oddReadingIgnored() {
        // عدّاد بوحدات غلط: يطلع 47,000 mAh
        assertEquals(Health.ODD, (int) Health.finish(charge(30, 85, 14_100_000, 39_950_000, 300, 1, 1), 5000)[0]);
    }

    @Test public void batteryProtectionAt85StillCounts() {
        assertEquals(Health.OK, (int) Health.finish(charge(40, 85, 2_000_000, 4_250_000, 300, 1, 1), 5000)[0]);
    }

    @Test public void medianOfLastFiveIgnoresOneOdd() {
        List<Double> h = new ArrayList<>();
        for (double v : new double[]{4100, 4700, 4720, 4680, 4710, 3000}) h = Health.add(h, v);
        assertEquals(5, h.size());
        assertEquals(4700, Health.median(h), 0.1);   // 4100 طاح، و3000 الشاذة ما جبدتش الرقم
    }

    @Test public void percentCappedAt100AndVerdicts() {
        assertEquals(100, Health.percent(5200, 5000));
        assertEquals(-1, Health.percent(4000, -1));
        assertEquals("حالتها ممتازة", Health.verdict(94));
        assertEquals("حالتها جيدة", Health.verdict(85));
        assertEquals("بدأت تضعف", Health.verdict(74));
        assertEquals("تحتاج إلى استبدال قريبًا", Health.verdict(60));
    }

    @Test public void sessionSurvivesSaveLoad() {
        Health.Session s = charge(30, 85, 1_410_000, 3_995_000, 320, 5, 5);
        Health.Session t = Health.Session.load(s.save());
        assertEquals(s.save(), t.save());
        assertEquals(Arrays.asList(4700.0, 4650.5), Health.parseList(Health.list(Arrays.asList(4700.0, 4650.5))));
    }

    @Test public void samsungDumpFields() {
        int[] v = Health.fromDump("Current Battery Service state:\n  AC powered: false\n  level: 81\n  mSavedBatteryAsoc: 93\n  mSavedBatteryUsage: 31200\n  battery_cycle: 287\n");
        assertEquals(93, v[0]);
        assertEquals(287, v[1]);
        int[] w = Health.fromDump("Current Battery Service state:\n  level: 50\n  temperature: 250\n");
        assertEquals(-1, w[0]);
        assertEquals(-1, w[1]);
        assertEquals(-1, Health.fromDump("  mSavedBatteryAsoc: 7\n")[0]); // رقم ما يعقلش
    }
}
