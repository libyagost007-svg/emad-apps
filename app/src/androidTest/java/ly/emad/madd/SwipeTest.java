package ly.emad.madd;

import static ly.emad.madd.Kit.*;
import static org.junit.Assert.*;
import android.graphics.Point;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/** The swipe itself, in both modes and both ways of getting around. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class SwipeTest {
    @org.junit.Rule public org.junit.rules.Timeout limit = org.junit.rules.Timeout.seconds(300);     // says where it stood, too
    /** Opens by a drag and by a quick flick, follows the finger, comes back after a small pull, closes in four ways. */
    private void round(String n) {
        for (int ms : new int[]{120, 260, 700}) { up(330, ms); must(n + " opens in " + ms + " ms", 6000, () -> ui(() -> shade().open && shade().pos() == 1)); if (ms == 260) shot("open-" + n);
            log(API + " " + n + " swipe " + ms + " ms: first picture after " + ui(() -> shade().firstFrame) + " ms"); shut(); }
        up(75, 60); must(n + " quick short flick opens", 6000, () -> ui(() -> shade().open && shade().pos() == 1)); shut();
        up(60, 900); nap(600); assertFalse(n + " a slow small pull must fall back", ui(() -> shade().open)); gone("small pull");
        // closing: pull down, touch outside, back, down from the handle
        open(); Point s = screen(); int h = ui(() -> shade().panelHeight());
        swipe(s.x / 2, s.y - h + Math.round(40 * D), s.x / 2, s.y - Math.round(30 * D), 250); gone(n + " pull down");
        open(); sh("input tap " + s.x / 2 + " " + Math.max(20, (s.y - h) / 2)); gone(n + " touch outside");
        open(); sh("input keyevent 4"); gone(n + " back");
        assertTrue(n + " the app below stays: " + top(), top().contains("Other"));
        open(); swipe(s.x / 2, s.y - h + Math.round(60 * D), s.x / 2, s.y - h + Math.round(100 * D), 500); nap(500); assertTrue(n + " a small pull down must not close", ui(() -> shade().open && shade().pos() == 1)); shut();
    }

    @Test public void a_buttonsFull() {
        start(false, true); round("buttons-full");
        Point s = screen(); swipe(s.x / 2, s.y - 1, s.x / 2, s.y - Math.round(300 * D), 250); must("from the last pixel", 6000, () -> ui(() -> shade().open)); shut();
        // a touch low on the Home button still reaches it
        boolean home = false; for (int k = 0; k < 3 && !home; k++) { sh("input tap " + s.x / 2 + " " + (s.y - Math.round(6 * D))); home = until(4000, () -> !top().contains("Other")); if (!home) log("home button tap, try " + (k + 1)); } assertTrue("home button under the starting place " + state(), home); other();
    }
    @Test public void b_buttonsLight() { start(false, false); round("buttons-light");
        Point s = screen(); boolean home = false; for (int k = 0; k < 3 && !home; k++) { sh("input tap " + s.x / 2 + " " + (s.y - Math.round(20 * D))); home = until(4000, () -> !top().contains("Other")); } assertTrue("home button", home); other(); }
    @Test public void c_gesturesFull() {
        start(true, true); round("gestures-full");
        int[] f = from(); boolean got = false; for (int k = 0; k < 3 && !got; k++) { clearLog(); sh("input tap " + f[0] + " " + f[1]); got = until(5000, () -> heard().contains("T1")); if (!got) log("a tap was not handed on, try " + (k + 1)); } assertTrue("touch handed to the app below " + state(), got); String t = heard(); log("handed on: " + t.replace('\n', ' '));
        assertTrue("same spot " + t, t.contains("T0 " + f[0] + "," + f[1]) || t.contains("T0 " + (f[0]) + "," + (f[1] - 1)));
        clearLog(); swipe(f[0], f[1], f[0] + 1, f[1], 700); nap(900); String l = heard(); log("long press handed on: " + l.replace('\n', ' ')); assertTrue(l.contains("T0"));
        must("swipes again after a touch", 4000, () -> heard().contains("T1") && ui(() -> !dock().hidden() && !dock().passing)); nap(200); open(); shut();
    }
    @Test public void d_gesturesLight() { start(true, false); round("gestures-light"); }

    @Test public void e_homeStillWorks() {
        for (boolean m : new boolean[]{true, false}) { start(true, m); Point s = screen();
            for (int x : new int[]{s.x / 2, s.x - Math.round(30 * D)}) { boolean home = false; for (int k = 0; k < 3 && !home; k++) { swipe(x, s.y - Math.round(8 * D), x, s.y - Math.round(340 * D), 220); home = until(4000, () -> !top().contains("Other")); } assertTrue("home swipe goes home", home); assertFalse(ui(() -> shade().shown())); other(); } }
    }
    @Test public void f_sidesAndSizes() {
        start(false, true);
        for (int g = 0; g < 2; g++) { if (g == 1) { start(true, true); }
            for (int p : new int[]{P.RIGHT, P.LEFT, P.CENTER}) for (int w = 0; w < 3; w++) { int pp = p, ww = w; ui(() -> { P.set(C, "place", pp); P.set(C, "width", ww); P.set(C, "reach", ww); dock().place(); return 0; }); nap(350); open(); shut(); } }
    }
    @Test public void g_outsideTheZoneNothingHappens() {
        start(false, true); Point s = screen(); ui(() -> { P.set(C, "place", P.RIGHT); P.set(C, "width", 0); dock().place(); return 0; }); nap(400);
        swipe(Math.round(40 * D), s.y - Math.round(5 * D), Math.round(40 * D), s.y - Math.round(300 * D), 250); nap(600); assertFalse(ui(() -> shade().shown()));
        swipe(s.x / 2, s.y / 2, s.x / 2, s.y / 4, 250); nap(400); assertFalse(ui(() -> shade().shown()));
        int[] f = from(); swipe(f[0], f[1], f[0] - Math.round(200 * D), f[1], 250); nap(500); assertFalse("sideways", ui(() -> shade().shown())); open(); shut();
    }
    @Test public void h_manyTimes() {
        start(false, true); int w0 = roots().size(); long t = 0; int n = 30;
        for (int i = 0; i < n; i++) { up(300, 130); must("opens, round " + i, 3000, () -> ui(() -> shade().open && shade().pos() == 1)); t += ui(() -> shade().firstFrame); if (i % 2 == 0) sh("input keyevent 4"); else shut(); gone("round " + i); }
        assertEquals("windows left behind", w0, roots().size());
        log(API + " " + n + " openings, first picture after " + t / n + " ms on average"); String m = sh("dumpsys meminfo " + ME); for (String l : m.split("\n")) if (l.contains("TOTAL PSS")) log(API + " after " + n + " openings:" + l);
        assertTrue("slow: " + t / n, t / n < 400);
    }
    @Test public void i_navigationChangesLive() { start(false, true); open(); shut(); nav(true); must("new place", 5000, () -> ui(() -> dock().running() && dock().zone.y > 0)); nap(500); open(); shut(); nav(false); must("old place", 5000, () -> ui(() -> dock().running() && dock().zone.y == 0)); nap(500); open(); shut(); }
}
