package ly.emad.rasad;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class LogicTest {
    private static final long H = 3_600_000L, DAY = 24 * H;

    private static Outage o(String line, long start, long end, boolean screenOff, int dbm) {
        Outage x = new Outage();
        x.line = line; x.start = start; x.end = end; x.screenOff = screenOff; x.dbm = dbm;
        x.fix = Outage.FIX_SELF;
        return x;
    }

    @Test public void outageRoundTrip() {
        Outage a = o("ALMADAR\t0916", 1000, 61000, true, -117);
        a.emergency = true; a.fix = Outage.FIX_AIRPLANE; a.attempts = 2;
        Outage b = Outage.decode(a.encode());
        assertNotNull(b);
        assertEquals("ALMADAR 0916", b.line); // علامة الجدولة لا تكسر السطر
        assertEquals(1000, b.start);
        assertEquals(61000, b.end);
        assertTrue(b.screenOff);
        assertTrue(b.emergency);
        assertEquals(-117, b.dbm);
        assertEquals(Outage.FIX_AIRPLANE, b.fix);
        assertEquals(2, b.attempts);
    }

    @Test public void openOutageAndMissingDbm() {
        Outage a = o("ليبيانا", 5, -1, false, Outage.NO_DBM);
        Outage b = Outage.decode(a.encode());
        assertTrue(b.open());
        assertEquals(Outage.NO_DBM, b.dbm);
        assertEquals(95, b.duration(100));
    }

    @Test public void badLinesAreSkipped() {
        assertNull(Outage.decode("garbage"));
        List<Outage> l = Outage.decodeAll(o("A", 1, 2, false, -90).encode() + "\nnot\ta\tnumber\tx\ty\tz\tw\n\n");
        assertEquals(1, l.size());
    }

    @Test public void notEnoughData() {
        List<Outage> l = new ArrayList<>();
        l.add(o("A", 10, 20, false, -90));
        assertEquals(Diagnosis.Kind.NOT_ENOUGH, Diagnosis.of(l, DAY, 7 * DAY).kind);
        assertEquals(Diagnosis.Kind.NONE, Diagnosis.of(new ArrayList<>(), DAY, 7 * DAY).kind);
    }

    @Test public void oneLineDominates() {
        List<Outage> l = new ArrayList<>();
        for (int i = 0; i < 6; i++) l.add(o("eSIM 2", i * H, i * H + 60000, i % 2 == 0, -95));
        l.add(o("MADAR", 7 * H, 7 * H + 30000, false, -95));
        Diagnosis d = Diagnosis.of(l, DAY, 7 * DAY);
        assertEquals(Diagnosis.Kind.ONE_LINE, d.kind);
        assertTrue(d.title.contains("eSIM 2"));
    }

    @Test public void screenOffPattern() {
        List<Outage> l = new ArrayList<>();
        for (int i = 0; i < 4; i++) l.add(o(i % 2 == 0 ? "A" : "B", i * H, i * H + 1000, true, -95));
        assertEquals(Diagnosis.Kind.SCREEN_OFF, Diagnosis.of(l, DAY, 7 * DAY).kind);
    }

    @Test public void weakVersusSuddenDrop() {
        List<Outage> weak = new ArrayList<>(), strong = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            weak.add(o(i % 2 == 0 ? "A" : "B", i * H, i * H + 1000, false, -120));
            strong.add(o(i % 2 == 0 ? "A" : "B", i * H, i * H + 1000, false, -88));
        }
        assertEquals(Diagnosis.Kind.WEAK_SIGNAL, Diagnosis.of(weak, DAY, 7 * DAY).kind);
        assertEquals(Diagnosis.Kind.SUDDEN_DROP, Diagnosis.of(strong, DAY, 7 * DAY).kind);
    }

    @Test public void oldAndTurnedOffEntriesIgnored() {
        List<Outage> l = new ArrayList<>();
        l.add(o("A", 0, 10, false, -90));              // أقدم من النافذة
        Outage off = o("A", 9 * DAY, 9 * DAY + 5, false, -90);
        off.fix = Outage.FIX_OFF;                        // الخط أُطفئ: ليس انقطاعًا
        l.add(off);
        assertEquals(0, Diagnosis.of(l, 10 * DAY, 7 * DAY).total);
    }

    @Test public void durationText() {
        assertEquals("٤٥ ث", Diagnosis.dur(45_000));
        assertEquals("٣ د ١٠ ث", Diagnosis.dur(190_000));
        assertEquals("٢ د", Diagnosis.dur(120_000));
        assertEquals("١ س ٥ د", Diagnosis.dur(3_900_000));
    }

    @Test public void lossFallsRestoreRises() {
        short[] loss = Tones.loss(), rest = Tones.restore();
        double l1 = Tones.freqAt(loss, 0.03, 0.1), l3 = Tones.freqAt(loss, 0.40 + 0.03, 0.1);
        double r1 = Tones.freqAt(rest, 0.02, 0.08), r4 = Tones.freqAt(rest, 0.39 + 0.02, 0.08);
        assertTrue("الضياع يهبط: " + l1 + " -> " + l3, l1 > l3 * 1.6);
        assertTrue("العودة تصعد: " + r1 + " -> " + r4, r4 > r1 * 1.6);
        assertEquals(880, l1, 40);
        assertEquals(523, r1, 30);
    }

    @Test public void tonesAreAudibleAndClipFree() {
        for (short[] p : new short[][]{Tones.loss(), Tones.restore()}) {
            int peak = 0;
            for (short s : p) peak = Math.max(peak, Math.abs(s));
            assertTrue(peak > 15000);
            assertTrue(peak <= 32767);
            assertTrue(p.length > Tones.RATE / 2);
        }
    }
}
