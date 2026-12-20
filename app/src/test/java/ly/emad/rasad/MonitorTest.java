package ly.emad.rasad;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MonitorTest {
    private static final Monitor.Reg IN = Monitor.Reg.IN, OUT = Monitor.Reg.OUT, EMG = Monitor.Reg.EMERGENCY, OFF = Monitor.Reg.OFF;

    @Test public void shortBlinkIsIgnored() {
        Monitor m = new Monitor(10_000);
        assertEquals(Monitor.NONE, m.update(IN, 0));
        assertEquals(Monitor.NONE, m.update(OUT, 1_000));
        assertEquals(Monitor.NONE, m.tick(8_000));
        assertEquals(Monitor.NONE, m.update(IN, 9_000)); // رجعت قبل المهلة: لا ضياع ولا عودة
        assertFalse(m.isOut());
        assertEquals(Monitor.NONE, m.tick(30_000));
    }

    @Test public void lossAfterGraceThenRestore() {
        Monitor m = new Monitor(10_000);
        m.update(IN, 0);
        m.update(OUT, 5_000);
        assertEquals(Monitor.NONE, m.tick(14_999));
        assertEquals(Monitor.LOST, m.tick(15_000));
        assertEquals(Monitor.NONE, m.tick(16_000)); // يُعلن مرة واحدة فقط
        assertTrue(m.isLost());
        assertEquals(Monitor.RESTORED, m.update(IN, 65_000));
        assertEquals(5_000, m.lastLostAt());
        assertEquals(65_000, m.lastRestoredAt());
        assertFalse(m.isLost());
    }

    @Test public void repeatedOutUpdatesKeepOriginalStart() {
        Monitor m = new Monitor(10_000);
        m.update(OUT, 1_000);
        m.update(EMG, 4_000); // تغيّر من «لا خدمة» إلى «طوارئ فقط» لا يعيد العداد
        m.update(OUT, 7_000);
        assertEquals(1_000, m.outSince());
        assertEquals(Monitor.LOST, m.tick(11_000));
    }

    @Test public void emergencyOnlyCountsAsLoss() {
        Monitor m = new Monitor(0);
        assertEquals(Monitor.LOST, m.update(EMG, 100));
        assertTrue(m.emergency());
    }

    @Test public void lineTurnedOffIsNotALoss() {
        Monitor m = new Monitor(10_000);
        m.update(IN, 0);
        assertEquals(Monitor.NONE, m.update(OFF, 1_000)); // حارس التجوال أطفأ الخط
        assertEquals(Monitor.NONE, m.tick(60_000));
        assertFalse(m.isOut());
    }

    @Test public void turnedOffWhileLostCancelsWithoutRestoreSound() {
        Monitor m = new Monitor(0);
        assertEquals(Monitor.LOST, m.update(OUT, 0));
        assertEquals(Monitor.CANCELLED, m.update(OFF, 5_000));
        assertEquals(Monitor.NONE, m.update(IN, 9_000)); // تشغيله بعدين ليس «عودة»
    }

    @Test public void restoreWithoutLossIsSilent() {
        Monitor m = new Monitor(10_000);
        assertEquals(Monitor.NONE, m.update(IN, 0));
        assertEquals(Monitor.NONE, m.update(IN, 1_000));
    }

    @Test public void secondOutageWorks() {
        Monitor m = new Monitor(0);
        assertEquals(Monitor.LOST, m.update(OUT, 0));
        assertEquals(Monitor.RESTORED, m.update(IN, 10));
        assertEquals(Monitor.LOST, m.update(OUT, 20));
        assertEquals(Monitor.RESTORED, m.update(IN, 30));
    }
}
