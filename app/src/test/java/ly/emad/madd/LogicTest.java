package ly.emad.madd;

import static org.junit.Assert.*;
import org.junit.Test;

public class LogicTest {
    static final int W = 1440, HOME = 112, BAR = 168; static final float D = 3.5f;

    @Test public void buttonsFullStartsAtTheVeryEdge() { for (int r = 0; r < 3; r++) for (int w = 0; w < 3; w++) assertEquals(0, Zone.of(false, true, P.CENTER, w, r, W, D, HOME, BAR).y); }
    @Test public void buttonsLightStartsAboveTheBar() { for (int r = 0; r < 3; r++) assertEquals(BAR, Zone.of(false, false, P.CENTER, 1, r, W, D, HOME, BAR).y); }
    @Test public void gesturesNeverTouchTheHomeArea() { for (int f = 0; f < 2; f++) for (int r = 0; r < 3; r++) for (int w = 0; w < 3; w++) assertTrue(Zone.of(true, f == 1, P.RIGHT, w, r, W, D, HOME, BAR).y > HOME); }
    @Test public void staysOnTheScreen() {
        for (int g = 0; g < 2; g++) for (int f = 0; f < 2; f++) for (int p = 0; p < 3; p++) for (int w = -1; w < 5; w++) for (int r = -1; r < 5; r++) for (int sw : new int[]{720, 1080, 1440, 3120}) {
            Zone z = Zone.of(g == 1, f == 1, p, w, r, sw, D, HOME, BAR);
            assertTrue(z.x >= 0 && z.x + z.w <= sw && z.w > 0 && z.h >= 9 * D);
        }
    }
    @Test public void sides() {
        assertEquals(0, Zone.of(true, true, P.LEFT, 1, 1, W, D, HOME, BAR).x);
        Zone r = Zone.of(true, true, P.RIGHT, 1, 1, W, D, HOME, BAR); assertEquals(W, r.x + r.w);
        Zone c = Zone.of(false, true, P.CENTER, 1, 1, W, D, HOME, BAR); assertEquals(W / 2f, c.x + c.w / 2f, 1);
    }
    @Test public void lightIsNeverTallerThanFull() { for (int g = 0; g < 2; g++) for (int r = 0; r < 3; r++) assertTrue(Zone.of(g == 1, false, 0, 1, r, W, D, HOME, BAR).h <= Zone.of(g == 1, true, 0, 1, r, W, D, HOME, BAR).h); }
    @Test public void defaultPlace() { assertEquals(P.CENTER, Zone.place(-1, false)); assertEquals(P.RIGHT, Zone.place(-1, true)); assertEquals(P.LEFT, Zone.place(P.LEFT, true)); }
    @Test public void brightnessRoundTrip() {
        for (int i = 1; i <= 255; i++) assertEquals(i, Ctl.toLevel(Ctl.toPart(i)));
        assertEquals(1, Ctl.toLevel(0)); assertEquals(255, Ctl.toLevel(1)); assertEquals(1, Ctl.toLevel(-3)); assertEquals(255, Ctl.toLevel(9));
        int last = 0; for (int i = 0; i <= 100; i++) { int v = Ctl.toLevel(i / 100f); assertTrue(v >= last); last = v; }
    }
    @Test public void ringerGoesRound() { int m = 2; m = Ctl.nextRinger(m, true); assertEquals(1, m); m = Ctl.nextRinger(m, true); assertEquals(0, m); m = Ctl.nextRinger(m, true); assertEquals(2, m); assertEquals(0, Ctl.nextRinger(2, false)); }
    @Test public void tilesAreKnownAndUnique() {
        java.util.Set<String> s = new java.util.HashSet<>(); for (Ctl.Item i : Ctl.ALL) assertTrue(s.add(i.id));
        String[] d = P.TILES.split(","); assertEquals(P.MAX_TILES, d.length); for (String x : d) assertTrue(s.contains(x));
        for (Ctl.Item i : Ctl.ALL) if (i.page) assertNotNull(i.action);
    }

    @Test public void namesOfSystemSwitches() {
        java.util.Set<String> n = new java.util.LinkedHashSet<>(); for (String x : Hand.known("plane")) n.add(Hand.clean(x));
        for (String y : new String[]{"وضع الطيران", "\u200Fوضع الطيران\u200F", "وضع الطيران, إيقاف, زر", "وضع الطيران،مشغّل", "Flight mode,Off,Button", "Airplane mode.", "AIRPLANE MODE", "وضع\u00A0الطيران"}) assertTrue(y, Hand.match(y, n));
        for (String x : new String[]{"وضع الطيران الآلي", "إيقاف وضع الطيران", "Airplane mode helper", "وضع", "", "واي فاي"}) assertFalse(x, Hand.match(x, n));
        n.clear(); for (String x : Hand.known("loc")) n.add(Hand.clean(x)); assertFalse(Hand.match("مشاركة الموقع", n)); assertFalse(Hand.match("خدمات الموقع", n)); assertTrue(Hand.match("الموقع", n));
        for (String id : Hand.IDS) { assertTrue(id, Hand.known(id).length > 0); assertTrue(id, Ctl.of(id).page); }
    }
}
