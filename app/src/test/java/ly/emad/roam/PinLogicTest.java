package ly.emad.roam;

import static org.junit.Assert.*;

import org.junit.Test;

public class PinLogicTest {
    static final long T = 10_000_000L;

    @Test public void onlyLteAnd5GCountAsChanged() {
        assertEquals("5G", PinLogic.tech(20));
        assertEquals("LTE", PinLogic.tech(13));
        assertEquals("LTE", PinLogic.tech(19));
        assertEquals("3G", PinLogic.tech(15));
        assertEquals("2G", PinLogic.tech(2));
        assertNull("مكالمات الواي فاي مش دليل", PinLogic.tech(18));
        assertNull(PinLogic.tech(0));
    }

    @Test public void oneAlertPerChange() {
        PinLogic.State s = new PinLogic.State();
        assertEquals("لحظة تنقل: نستنوا", PinLogic.NONE, PinLogic.step(s, PinLogic.NR, false, T));
        assertEquals(PinLogic.NONE, PinLogic.step(s, PinLogic.LTE, false, T + 5000));
        assertEquals(PinLogic.ALERT, PinLogic.step(s, PinLogic.LTE, false, T + 8000));
        for (int i = 1; i < 50; i++) assertEquals(PinLogic.NONE, PinLogic.step(s, PinLogic.NR, false, T + 8000 + i * 1000));
        // الروتين رجّعه: ما فيش تنبيه ثاني
        assertEquals(PinLogic.NONE, PinLogic.step(s, PinLogic.HSPAP, false, T + 59_000));
        assertEquals(PinLogic.NONE, PinLogic.step(s, PinLogic.HSPAP, false, T + 300_000));
        assertEquals(0, PinLogic.nextCheck(s, T + 300_000));
        // تبديل جديد: تنبيه جديد
        PinLogic.step(s, PinLogic.NR, false, T + 400_000);
        assertEquals(PinLogic.ALERT, PinLogic.step(s, PinLogic.NR, false, T + 408_000));
    }

    @Test public void retriesThreeTimesThenTellsOnceAndStops() {
        PinLogic.State s = new PinLogic.State();
        int alerts = 0, gave = 0;
        for (long t = 0; t < 50 * 60_000; t += 1000) {
            int r = PinLogic.step(s, PinLogic.NR, false, T + t);
            if (r == PinLogic.ALERT) alerts++;
            if (r == PinLogic.GIVE_UP) gave++;
        }
        assertEquals(3, alerts);
        assertEquals(1, gave);
    }

    @Test public void pingPongStaysUnderTheHourlyLimit() {
        // الروتين يرجّعه 3G وسامسونج يبدّله كل نص دقيقة: 3 تنبيهات في الساعة بس
        PinLogic.State s = new PinLogic.State();
        int alerts = 0, gave = 0;
        for (long t = 0; t < 55 * 60_000; t += 1000) {
            boolean up = (t / 30_000) % 2 == 0;
            int r = PinLogic.step(s, up ? PinLogic.NR : PinLogic.HSPAP, false, T + t);
            if (r == PinLogic.ALERT) alerts++;
            if (r == PinLogic.GIVE_UP) gave++;
        }
        assertEquals(3, alerts);
        assertEquals("نقولوله مرة وحدة", 1, gave);
        assertEquals("ساعة جديدة", PinLogic.NONE, PinLogic.step(s, PinLogic.NR, false, T + 61 * 60_000));
        assertEquals(PinLogic.ALERT, PinLogic.step(s, PinLogic.NR, false, T + 61 * 60_000 + 8000));
    }

    @Test public void callAirplaneAndNoNetworkNeverAlert() {
        PinLogic.State s = new PinLogic.State();
        for (long t = 0; t < 120_000; t += 1000) {
            assertEquals("مكالمة", PinLogic.NONE, PinLogic.step(s, PinLogic.LTE, true, T + t));
            assertEquals("ما فيش شبكة", PinLogic.NONE, PinLogic.step(s, 0, false, T + 200_000 + t));
            assertEquals("واي فاي", PinLogic.NONE, PinLogic.step(s, PinLogic.IWLAN, false, T + 400_000 + t));
        }
        assertEquals(0, s.tries);
    }

    @Test public void noTimerWhenNothingIsWrong() {
        PinLogic.State s = new PinLogic.State();
        PinLogic.step(s, PinLogic.HSPAP, false, T);
        assertEquals(0, PinLogic.nextCheck(s, T));
        PinLogic.step(s, PinLogic.NR, false, T);
        assertTrue(PinLogic.nextCheck(s, T) > 0);
    }
}
