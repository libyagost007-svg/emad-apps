package ly.emad.madd;

import static ly.emad.madd.ControlTest.A;
import static ly.emad.madd.ControlTest.all;
import static ly.emad.madd.Kit.*;
import static org.junit.Assert.*;
import org.junit.After;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/** Airplane mode and its sisters with one tap: the full mode presses the system's own switch. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class HandTest {
    @org.junit.Rule public org.junit.rules.Timeout limit = org.junit.rules.Timeout.seconds(300);
    @org.junit.Before public void look() { Hand.debug = true; }
    static boolean plane() { return sh("settings get global airplane_mode_on").trim().equals("1"); }
    static boolean real(String id) { return ui(() -> shade().ctl.real(id)); }
    static void ways() { ui(() -> { for (String s : Hand.IDS) P.way(C, s, 0); return 0; }); }
    static boolean busy() { return ui(() -> FullService.me != null && FullService.me.hand.busy()); }
    static String win() { StringBuilder b = new StringBuilder(); for (android.view.accessibility.AccessibilityWindowInfo w : U.getWindows()) b.append(w.getType()).append(':').append(w.getTitle()).append(' '); return b.toString(); }
    static void tiles(String s) { sh("settings put secure sysui_qs_tiles " + s); nap(2500); }
    static final String QS = "internet,bt,airplane,flashlight,dnd,rotation,battery,location,hotspot";

    @After public void tidy() { sh("cmd connectivity airplane-mode disable"); sh("cmd location set-location-enabled true"); nap(500); }

    /** Pressed on the shade: the state changes, the shade stays, the system's panel is gone again. */
    private void press(String id, boolean stays) {
        boolean was = real(id); open(); long t = android.os.SystemClock.uptimeMillis(); tile(id);
        boolean y = until(24000, () -> real(id) != was); long ms = android.os.SystemClock.uptimeMillis() - t; until(6000, () -> !busy());
        String tr = Hand.trace; log(API + " " + id + " " + was + ">" + !was + " in " + ms + " ms |" + tr); if (!y) shot("FAIL-hand-" + id);
        assertTrue(id + " did not change: " + tr + " | " + state(), y);
        if (stays) { nap(900); assertTrue("the shade stays: " + tr, ui(() -> shade().open)); must("its button says so", 4000, () -> ui(() -> shade().tile(id).on()) == !was); if (!was) shot("hand-" + id); }
        else gone("page way");
        must("nothing of the system is left open", 6000, () -> top().contains("Other") && !sh("dumpsys statusbar").contains("mExpandedVisible=true"));
        assertEquals("still " + !was, !was, real(id));
    }

    @Test public void a_planeFromThePanel() {
        start(false, true); all("wifi,plane,loc"); tiles(QS); ways();
        press("plane", true); assertTrue(plane()); assertTrue(Hand.trace, Hand.trace.contains("panel") && !Hand.trace.contains("page")); press("plane", true); assertFalse(plane()); shut();
        for (int i = 0; i < 4; i++) press("plane", true); shut(); assertFalse(plane());
        // with Wi-Fi off too, the Internet tile says "Airplane mode" under its own name: not that one
        press("plane", true); sh("svc wifi disable"); nap(3000); press("plane", true); assertFalse("the right tile at once: " + Hand.trace, Hand.trace.contains("lost") || Hand.trace.contains("page")); sh("svc wifi enable"); shut(); assertFalse(plane());
        must("looks at the screen no more", 3000, () -> ui(() -> { android.accessibilityservice.AccessibilityServiceInfo n = FullService.me.getServiceInfo(); return n.eventTypes == 0 && (n.flags & android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS) == 0; }));
    }

    /** The tile is not in the phone's own quick panel: its page. Where Android hides that switch from such services, the page is left for him and says so. */
    @Test public void b_planeByItsPage() {
        start(true, true); all("wifi,plane,loc"); ways(); ui(() -> { P.way(C, "plane", Hand.PAGE); return 0; });
        boolean hidden = false; open(); tile("plane"); boolean y = until(24000, () -> plane()); until(9000, () -> !busy());
        android.view.accessibility.AccessibilityNodeInfo r = U.getRootInActiveWindow(); if (!y && android.os.Build.VERSION.SDK_INT >= 34 && r != null) hidden = sensitive(r);
        log(API + " plane by its page: " + y + ", hidden from services: " + hidden + " |" + Hand.trace + " | " + top()); shot("plane-page");
        if (!y) { assertTrue("not pressed though it could be seen", hidden); assertTrue("page left open", top().contains("settings")); assertEquals("tries the panel first next time", 0, (int) ui(() -> P.way(C, "plane"))); }
        else { must("back to the app", 6000, () -> top().contains("Other")); }
        sh("cmd connectivity airplane-mode disable"); other(); ways(); open(); shut();
    }
    private static boolean sensitive(android.view.accessibility.AccessibilityNodeInfo n) { if (n == null) return false; if (n.isAccessibilityDataSensitive() && (String.valueOf(n.getText()) + n.getContentDescription()).matches("(?s).*(Airplane mode|وضع الطيران).*")) return true; for (int i = 0; i < n.getChildCount(); i++) if (sensitive(n.getChild(i))) return true; return false; }

    @Test public void c_sisters() {
        start(false, true); all("data,hot,loc,saver,nfc,plane"); tiles(QS); ways(); StringBuilder no = new StringBuilder();
        for (String id : new String[]{"loc", "saver", "data", "hot", "nfc"}) {
            if (!ui(() -> shade().ctl.has(Ctl.of(id)))) { log(API + " " + id + ": not on this emulator"); continue; }
            if (id.equals("saver")) { sh("cmd battery unplug"); sh("cmd battery set level 40"); nap(800); }
            boolean was = real(id);
            for (int i = 0; i < 2; i++) { boolean b = real(id); other(); open(); tile(id); boolean y = until(17000, () -> real(id) != b); until(8000, () -> !busy()); log(API + " " + id + " " + b + ">" + !b + " " + (y ? "ok" : "NOT") + " |" + Hand.trace + " | " + top()); if (!y) { shot("sister-" + id); no.append(id).append(' '); sh("input keyevent 4"); break; } nap(500); }
            if (id.equals("saver")) sh("cmd battery reset"); shut();
        }
        log(API + " sisters that need his hand here: " + no); assertFalse("location at least: " + no, no.toString().contains("loc"));
    }

    @Test public void d_notFoundLeavesThePage() {
        start(false, true); boolean was = plane(); String[] r = {null};
        ui(() -> { FullService.me.hand.run(new Ctl.Item("zzz", "شيء", R.drawable.i_plane, true, false, android.provider.Settings.ACTION_AIRPLANE_MODE_SETTINGS), true, () -> false, null, (ok, left) -> r[0] = ok + " " + left); return 0; });
        must("says it failed", 25000, () -> r[0] != null); assertEquals("false 2", r[0]); nap(800); assertTrue("the page is there for him: " + top(), top().contains("settings")); assertEquals(was, plane()); shot("left-open"); log("not found |" + Hand.trace); other();
    }

    @Test public void e_duringACall() {
        start(false, true); all("wifi,plane"); tiles(QS); other("call"); must("a call", 5000, () -> A.getMode() == 3); try {
            open(); tile("plane"); nap(3000); assertFalse("asks first", plane()); assertFalse(busy()); shot("call-asks"); nap(2500);
            tile("plane"); nap(700); tile("plane"); must("on after the second press", 16000, () -> plane()); until(6000, () -> !busy());
            tile("plane"); boolean off = until(20000, () -> !plane()); assertTrue("off needs no question: " + Hand.trace, off); until(6000, () -> !busy()); shut(); } finally { other("hang"); }
    }

    @Test public void f_lockedDoesNothing() {
        sh("locksettings set-pin 1111"); try { start(false, true); all("wifi,plane"); ui(() -> { P.set(C, "lock", true); return 0; }); sh("input keyevent 223"); nap(1500); sh("input keyevent 224"); must("locked", 6000, () -> ui(() -> dock().locked && !dock().hidden())); nap(2500); open(); tile("plane"); nap(2500); assertFalse(plane()); assertFalse(busy()); assertTrue(ui(() -> dock().locked)); shut(); } finally { CaseTest.start0(); sh("locksettings clear --old 1111"); }
    }

    @Test public void g_lightModeOpensThePage() {
        start(false, false); all("wifi,plane"); open(); assertTrue(ui(() -> shade().tile("plane").getContentDescription().toString().contains("يفتح صفحة"))); tile("plane"); must("the page", 8000, () -> top().contains("settings")); nap(500); shot("light-plane"); assertFalse(plane()); other();
    }

    @Test public void i_screenOffOnTheWay() {
        start(false, true); ui(() -> { FullService.me.hand.run(new Ctl.Item("zzz", "شيء", R.drawable.i_plane, true, false, android.provider.Settings.ACTION_AIRPLANE_MODE_SETTINGS), true, () -> false, null, (ok, left) -> { }); return 0; });
        nap(700); sh("input keyevent 223"); must("stops", 6000, () -> !busy()); nap(5000); sh("input keyevent 224"); sh("wm dismiss-keyguard"); nap(1000); assertFalse("no page opened behind a dark screen: " + top() + Hand.trace, top().contains("settings")); other(); open(); shut();
    }

    @Test public void h_twoPressesAtOnce() {
        start(false, true); all("wifi,plane"); tiles(QS); open(); tile("plane"); tile("plane"); tile("plane"); must("on", 16000, () -> plane()); until(6000, () -> !busy()); nap(2500); assertTrue("one change only", plane()); shut();
    }
}
