package ly.emad.roam;

import static org.junit.Assert.*;

import org.junit.Test;

public class PinLogicTest {
    static final long T = 10_000_000L;

    @Test public void ranksFromAndroidNumbers() {
        assertEquals(5, PinLogic.rank(20));
        assertEquals(4, PinLogic.rank(13));
        assertEquals(4, PinLogic.rank(19));
        assertEquals(3, PinLogic.rank(15));
        assertEquals(2, PinLogic.rank(2));
        assertEquals("مكالمات الواي فاي مش دليل", 0, PinLogic.rank(18));
        assertEquals(0, PinLogic.rank(0));
        for (String t : new String[]{"5G", "LTE", "3G", "2G"}) assertEquals(t, PinLogic.name(PinLogic.rankOf(t)));
    }

    @Test public void madar3GAlertsOnceAfterASecondLook() {
        PinLogic.State s = new PinLogic.State();
        assertEquals("النظرة الأولى ما تكفيش", PinLogic.NONE, PinLogic.step(s, "3G", 5, false, T));
        assertTrue(PinLogic.nextLook(s, T) >= PinLogic.SETTLE_MS);
        assertEquals(PinLogic.NONE, PinLogic.step(s, "3G", 4, false, T + 10_000));
        assertEquals(PinLogic.ALERT, PinLogic.step(s, "3G", 4, false, T + 20_050));
        assertEquals("بعد التنبيه ما فيش مؤقت", 0, PinLogic.nextLook(s, T + 20_050));
        for (int i = 1; i < 3000; i++) assertEquals(PinLogic.NONE, PinLogic.step(s, "3G", 5, false, T + 20_050 + i * 1000));
        assertEquals("رجع: الإشعار ينشال", PinLogic.BACK, PinLogic.step(s, "3G", 3, false, T + 4_000_000));
        assertEquals(PinLogic.NONE, PinLogic.step(s, "3G", 3, false, T + 4_001_000));
    }

    @Test public void shortHopIsNotAChange() {
        PinLogic.State s = new PinLogic.State();
        for (long t = 0; t < 600_000; t += 15_000) {
            assertEquals(PinLogic.NONE, PinLogic.step(s, "3G", 4, false, T + t));
            assertEquals(PinLogic.NONE, PinLogic.step(s, "3G", 3, false, T + t + 12_000));
        }
    }

    @Test public void libyana5GIsNeverGuessed() {
        assertFalse(PinLogic.visible("5G"));
        assertTrue(PinLogic.visible("3G") && PinLogic.visible("LTE"));
        assertFalse(PinLogic.visible(null));
        PinLogic.State s = new PinLogic.State();
        for (int r = 0; r <= 5; r++) for (long t = 0; t < 100_000; t += 1000) assertEquals(PinLogic.NONE, PinLogic.step(s, "5G", r, false, T + t));
    }

    @Test public void backAndForthStaysUnderTheHourlyLimit() {
        PinLogic.State s = new PinLogic.State();
        int alerts = 0;
        for (long t = 0; t < 59 * 60_000; t += 1000) {
            boolean up = (t / 60_000) % 2 == 0;
            if (PinLogic.step(s, "3G", up ? 5 : 3, false, T + t) == PinLogic.ALERT) alerts++;
        }
        assertEquals(PinLogic.MAX_ALERTS, alerts);
        PinLogic.step(s, "3G", 3, false, T + 61 * 60_000);
        PinLogic.step(s, "3G", 5, false, T + 62 * 60_000);
        assertEquals("ساعة جديدة", PinLogic.ALERT, PinLogic.step(s, "3G", 5, false, T + 63 * 60_000));
    }

    @Test public void callRoamingAndNoNetworkNeverAlert() {
        PinLogic.State s = new PinLogic.State();
        for (long t = 0; t < 200_000; t += 1000) {
            assertEquals("مكالمة ولا تجوال ولا عملية", PinLogic.NONE, PinLogic.step(s, "3G", 5, true, T + t));
            assertEquals("ما فيش شبكة ولا واي فاي", PinLogic.NONE, PinLogic.step(s, "3G", 0, false, T + 300_000 + t));
        }
        // المدة تنحسب من أول بعد المكالمة
        assertEquals(PinLogic.NONE, PinLogic.step(s, "3G", 5, false, T + 600_000));
    }

    @Test public void noTimerWhenNothingIsWrong() {
        PinLogic.State s = new PinLogic.State();
        PinLogic.step(s, "3G", 3, false, T);
        assertEquals(0, PinLogic.nextLook(s, T));
    }
}
