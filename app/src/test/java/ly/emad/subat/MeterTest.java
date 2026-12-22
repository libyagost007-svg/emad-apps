package ly.emad.subat;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class MeterTest {
    static final long M = 60_000;
    private static Meter.Ev ev(long min, int type, String pkg, String cls) { return new Meter.Ev(min * M, type, pkg, cls); }

    @Test public void backgroundWhileScreenOff() {
        List<Meter.Ev> l = new ArrayList<>();
        l.add(ev(0, Meter.SCREEN_ON, "android", null));
        l.add(ev(5, Meter.RESUMED, "com.a", "Main"));
        l.add(ev(10, Meter.PAUSED, "com.a", "Main"));
        l.add(ev(11, Meter.FGS_START, "com.a", "Sync"));
        l.add(ev(20, Meter.SCREEN_OFF, "android", null));
        l.add(ev(50, Meter.FGS_STOP, "com.a", "Sync"));
        l.add(ev(55, Meter.FGS_START, "com.b", "Loc"));
        Meter.Result r = Meter.compute(l, 0, 60 * M, false);
        Meter.Stat a = r.get("com.a"), b = r.get("com.b");
        assertEquals(5 * M, a.fgMs);
        assertEquals(9 * M, a.bgOnMs);
        assertEquals(30 * M, a.bgOffMs);
        assertEquals(1, a.starts);
        assertEquals(0, a.startsOff);
        assertEquals(5 * M, b.bgOffMs);
        assertEquals(1, b.startsOff);
        assertEquals(20 * M, r.onMs);
        assertEquals(40 * M, r.offMs);
        assertEquals("com.a", Meter.topOff(r, 5).get(0));
        assertEquals(2, Meter.topOff(r, 5).size());
    }

    @Test public void foregroundServiceWhileVisibleIsNotBackground() {
        List<Meter.Ev> l = new ArrayList<>();
        l.add(ev(0, Meter.RESUMED, "com.m", "Player"));
        l.add(ev(1, Meter.FGS_START, "com.m", "Music"));
        l.add(ev(10, Meter.PAUSED, "com.m", "Player"));
        Meter.Result r = Meter.compute(l, 0, 15 * M, true);
        assertEquals(10 * M, r.get("com.m").fgMs);
        assertEquals(5 * M, r.get("com.m").bgOnMs);
    }

    @Test public void stateBeforeWindowIsKnownButNotCounted() {
        List<Meter.Ev> l = new ArrayList<>();
        l.add(ev(0, Meter.SCREEN_OFF, "android", null));
        l.add(ev(10, Meter.FGS_START, "com.x", "S"));
        Meter.Result r = Meter.compute(l, 30 * M, 40 * M, true);
        assertEquals("يبدأ العد من بداية النافذة", 10 * M, r.get("com.x").bgOffMs);
        assertEquals("التشغيل قبل النافذة لا يُعد", 0, r.get("com.x").startsOff);
        assertEquals(10 * M, r.offMs);
    }

    @Test public void noScreenEventsUsesCurrentState() {
        List<Meter.Ev> l = new ArrayList<>();
        l.add(ev(1, Meter.FGS_START, "com.y", "S"));
        Meter.Result r = Meter.compute(l, 0, 3 * M, false);
        assertEquals(2 * M, r.get("com.y").bgOffMs);
        assertEquals(1, r.get("com.y").startsOff);
    }

    @Test public void emptyLogGivesEmptyResult() {
        Meter.Result r = Meter.compute(new ArrayList<>(), 0, M, true);
        assertTrue(r.apps.isEmpty());
        assertEquals(M, r.onMs);
    }
}
