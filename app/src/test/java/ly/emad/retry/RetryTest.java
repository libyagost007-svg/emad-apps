package ly.emad.retry;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** حلقة المحاولة على شاشة وهمية: تضغط عند الانشغال، وتتوقف عند القبول أو الحد أو الإيقاف. */
public class RetryTest {
    /** شاشة وهمية: تعرض رسالة الانشغال حتى عدد معين من الضغطات ثم نصًا آخر. */
    static final class Fake implements Retry.Screen {
        long t; int presses; final int busyUntil; final String after; boolean hide;
        Fake(int busyUntil, String after) { this.busyUntil = busyUntil; this.after = after; }
        @Override public Retry.Found look() {
            Retry.Found f = new Retry.Found();
            if (hide) { f.nodes = 1; return f; }
            f.nodes = 10;
            if (presses < busyUntil) { f.busy = true; f.button = "btn"; f.text.append("السائقين مشغولين | إعادة المحاولة"); }
            else f.text.append(after);
            return f;
        }
        @Override public void press(Object b, boolean tap) { presses++; }
        @Override public void idle(long ms) { t += ms; }
        @Override public long now() { return t; }
    }

    @Test public void pressesUntilAccepted() throws Exception {
        Fake f = new Fake(3, "تم قبول الطلب | جاري التحضير");
        Retry r = new Retry();
        String[] out = r.loop(f, true, MainActivity.ACCEPT, 5000, 60 * 60_000L, 0);
        assertEquals("accepted", out[0]);
        assertEquals(3, f.presses);
        assertEquals(3, r.count);
    }

    @Test public void stopsAtTriesLimit() throws Exception {
        Fake f = new Fake(1000, "");
        String[] out = new Retry().loop(f, true, MainActivity.ACCEPT, 3000, 60 * 60_000L, 4);
        assertEquals("limit", out[0]);
        assertEquals(4, f.presses);
    }

    @Test public void stopsAtTimeout() throws Exception {
        Fake f = new Fake(1000, "");
        String[] out = new Retry().loop(f, true, MainActivity.ACCEPT, 20_000, 90_000L, 0);
        assertEquals("timeout", out[0]);
        assertTrue(f.presses >= 3);
    }

    @Test public void hiddenAppPausesInsteadOfFailing() throws Exception {
        Fake f = new Fake(1000, "");
        f.hide = true;
        Retry r = new Retry();
        String[] out = r.loop(f, true, MainActivity.ACCEPT, 3000, 60_000L, 0);
        assertEquals("timeout", out[0]);
        assertEquals(0, f.presses);
    }

    @Test public void errorScreenIsStuck() throws Exception {
        Fake f = new Fake(2, "تعذر إرسال الطلب");
        String[] out = new Retry().loop(f, true, MainActivity.ACCEPT, 3000, 60 * 60_000L, 0);
        assertEquals("stuck", out[0]);
    }

    @Test public void prestoWordsClassified() {
        assertEquals(Logic.CONFIRMED, Logic.screen("تم قبول الطلب", MainActivity.ACCEPT));
        assertEquals(Logic.UNKNOWN, Logic.screen("سيتم قبول الطلب قريبًا", "تم قبول"));
        assertTrue(Logic.isButton("إعادة المحاولة", MainActivity.BUTTON));
    }
}
