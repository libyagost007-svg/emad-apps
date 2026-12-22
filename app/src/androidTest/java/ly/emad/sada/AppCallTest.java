package ly.emad.sada;

import static org.junit.Assert.*;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** مكالمة تطبيق: الرنين يتقص من البداية، واللي ما تردّش ما تنحفظش. */
@RunWith(AndroidJUnit4.class)
public class AppCallTest {

    @Test public void answeredCallLosesTheRinging() throws Exception {
        Store st = new Store(Seed.app());
        long t = System.currentTimeMillis();
        Rec r = Seed.rec(st, Seed.tone(30_000, 24000), "مكالمة واتساب تجربة", null, "واتساب", false, t);
        long recStart = t;
        Rec x = AppCallWatch.finish(Seed.app(), st, r, recStart, true, recStart + 10_000);
        assertNotNull(x);
        long expect = 30_000 - (10_000 - 300);
        assertTrue("المدة " + x.durationMs + " والمتوقع " + expect, Math.abs(x.durationMs - expect) < 600);
        st.delete(x);
    }

    @Test public void unansweredCallIsNotKept() throws Exception {
        Store st = new Store(Seed.app());
        long t = System.currentTimeMillis();
        Rec r = Seed.rec(st, Seed.tone(12_000, 24000), "رنين بس تجربة", null, "واتساب", false, t);
        assertNull(AppCallWatch.finish(Seed.app(), st, r, t, true, 0));
        for (Rec y : st.all()) assertNotEquals("الرنين انحفظ", r.file, y.file);
        assertFalse("الملف لسه موجود", new java.io.File(r.file).exists());
    }

    @Test public void noSignalsKeepsWholeRecording() throws Exception {
        Store st = new Store(Seed.app());
        long t = System.currentTimeMillis();
        Rec r = Seed.rec(st, Seed.tone(9_000, 24000), "بدون إشارات تجربة", null, "واتساب", false, t);
        Rec x = AppCallWatch.finish(Seed.app(), st, r, t, false, 0);
        assertNotNull(x);
        assertTrue(Math.abs(x.durationMs - 9_000) < 300);
        st.delete(x);
    }
}
