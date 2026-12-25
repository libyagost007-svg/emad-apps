package ly.emad.madd;

import static ly.emad.madd.Kit.*;
import static org.junit.Assert.*;
import android.graphics.Point;
import android.provider.Settings;
import org.junit.After;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/** «ماذا يحدث لو…», one by one. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class CaseTest {
    @org.junit.Rule public org.junit.rules.Timeout limit = org.junit.rules.Timeout.seconds(300);     // says where it stood, too
    @After public void tidy() { sh("settings put system user_rotation 0"); sh("settings put system font_scale 1.0"); sh("wm density reset"); sh("wm size reset"); D = C.getResources().getDisplayMetrics().density; }
    static android.view.View root() { return ui(() -> shade().view()); }

    @Test public void a_keyboard() {
        for (boolean m : new boolean[]{true, false}) { start(true, m); other("ime"); must("keyboard seen", 6000, () -> ui(() -> dock().keyboard)); must("hidden over the keys", 2000, () -> ui(() -> dock().hidden())); shot("keyboard-" + m);
            int[] f = from(); swipe(f[0], f[1], f[0], f[1] - Math.round(200 * D), 250); nap(500); assertFalse(ui(() -> shade().shown())); other(); must("back after the keyboard", 5000, () -> !ui(() -> dock().hidden())); open(); shut(); }
        start(false, true); other("ime"); must("keyboard seen", 6000, () -> ui(() -> dock().keyboard)); assertFalse("edge stays with buttons", ui(() -> dock().hidden())); open(); shut(); other();
    }
    @Test public void b_fullScreen() {
        for (boolean g : new boolean[]{false, true}) for (boolean m : new boolean[]{true, false}) {
            start(g, m); other("full"); must("full screen seen", 6000, () -> ui(() -> dock().immersive)); must("hidden", 2000, () -> ui(() -> dock().hidden())); int[] f = from(); up(300, 250); nap(600); assertFalse(ui(() -> shade().shown())); nap(1500);
            ui(() -> { P.set(C, "full", true); dock().place(); return 0; }); nap(5000); must("still full screen", 5000, () -> ui(() -> dock().immersive)); nap(300); up(330, 250); must("opens when allowed", 6000, () -> ui(() -> shade().open)); shot("fullscreen-" + g + "-" + m); shut(); other(); must("seen again", 6000, () -> !ui(() -> dock().hidden())); }
    }
    @Test public void c_landscape() {
        for (boolean g : new boolean[]{false, true}) { start(g, true); sh("settings put system accelerometer_rotation 0"); sh("settings put system user_rotation 1"); must("turned", 6000, () -> screen().x > screen().y); nap(1800); up(230, 260); must("opens on its side", 6000, () -> ui(() -> shade().open && shade().pos() == 1)); nap(300); shot("landscape-" + g); fits(root(), "landscape"); shut();
            sh("settings put system user_rotation 0"); must("turned back", 6000, () -> screen().y > screen().x); nap(1500); open(); fits(root(), "portrait again");
            // turning while it is open
            sh("settings put system user_rotation 1"); must("turned", 6000, () -> screen().x > screen().y); gone("turning closes it"); sh("settings put system user_rotation 0"); nap(1500); }
    }
    @Test public void d_lockScreen() {
        sh("locksettings set-pin 1111"); sh("settings put secure lock_screen_lock_after_timeout 0");
        try {
            start(false, true); sh("input keyevent 223"); nap(1200); sh("input keyevent 224"); must("locked", 5000, () -> ui(() -> dock().locked)); nap(700); assertTrue(ui(() -> dock().hidden())); up(300, 250); nap(700); assertFalse(ui(() -> shade().shown()));
            sh("input keyevent 223"); nap(900); ui(() -> { P.set(C, "lock", true); return 0; }); sh("input keyevent 224"); must("allowed on the lock screen", 5000, () -> ui(() -> dock().locked && !dock().hidden())); nap(2500); up(330, 260); must("opens over the lock", 6000, () -> ui(() -> shade().open && shade().pos() == 1)); nap(300); shot("lockscreen");
            int r = ControlTest.sys("accelerometer_rotation"); tile("rot"); must("a direct button works", 2500, () -> ControlTest.sys("accelerometer_rotation") == 1 - r); tile("rot"); nap(400); tile("plane"); nap(1200); assertTrue("no page over the lock", ui(() -> dock().locked)); assertFalse(top(), top().contains("settings"));
            ui(() -> { shade().turnPage(1); return 0; }); nap(500); assertNotNull(find(root(), "الإشعارات مخفية")); shut();
            start0(); start(false, false); sh("input keyevent 223"); nap(1000); sh("input keyevent 224"); must("light mode is off on the lock screen", 6000, () -> ui(() -> dock().hidden())); nap(1500); assertTrue("and stays off", ui(() -> dock().hidden())); start0(); must("back after unlocking", 6000, () -> !ui(() -> dock().hidden())); other(); open(); shut();
        } finally { start0(); sh("locksettings clear --old 1111"); }
    }
    private static void start0() { sh("input keyevent 224"); nap(500); sh("wm dismiss-keyguard"); nap(900); sh("input text 1111"); sh("input keyevent 66"); nap(1500); }

    @Test public void e_bankSwitch() {
        start(false, true); app("banks"); nap(500); android.view.View r = activity(); shot("banks-full"); tap(see(r, "أوقف الوضع الكامل")); must("accessibility is off", 6000, () -> Dock.full == null && !MainActivity.fullOn(C));
        must("the light mode carries on", 5000, () -> ui(() -> dock() != null && !dock().isFull && dock().running())); other(); nap(500); open(); shut(); log(API + " enabled services after the switch: " + sh("settings get secure enabled_accessibility_services").trim());
        full(true); must("full again", 5000, () -> ui(() -> dock().isFull && !Dock.light.running())); other(); open(); shut();
    }
    static android.view.View activity() { android.view.View[] v = new android.view.View[1]; must("our screen", 5000, () -> { v[0] = ui(() -> { for (android.view.View x : roots()) { android.content.Context c = x.getContext(); while (c instanceof android.content.ContextWrapper) { if (c instanceof MainActivity) return x; c = ((android.content.ContextWrapper) c).getBaseContext(); } if (x.getClass().getSimpleName().equals("DecorView")) return x; } return null; }); return v[0] != null; }); return v[0]; }

    @Test public void f_appThatHidesOverlays() {
        start(false, false); other("hide"); nap(800); clearLog(); up(300, 250); nap(900); log(API + " light mode over an app that hides overlays: shown=" + ui(() -> shade().shown()) + " open=" + ui(() -> shade().open)); shot("hides-light"); shut();
        clearLog(); Point s = screen(); sh("input tap " + s.x / 2 + " " + s.y / 2); nap(500); String t = heard(); log(API + " touch there: " + t.trim().replace('\n', ' ')); assertTrue(t, t.contains("T0") && t.contains("flags=0"));
        other(); start(false, true); other("hide"); nap(600); open(); shut(); clearLog(); sh("input tap " + s.x / 2 + " " + s.y / 2); nap(500); t = heard(); assertTrue("not marked as covered: " + t, t.contains("flags=0")); other();
        clearLog(); sh("input tap " + s.x / 2 + " " + s.y / 2); nap(500); log(API + " plain app under the full mode: " + heard().trim().replace('\n', ' '));
        start(false, false); clearLog(); sh("input tap " + s.x / 2 + " " + s.y / 2); nap(500); log(API + " plain app under the light mode: " + heard().trim().replace('\n', ' '));
    }
    @Test public void g_excludedApp() {
        start(false, true); ui(() -> { P.skip(C, new java.util.HashSet<>(java.util.Collections.singleton(OTHER))); FullService.me.listen(); return 0; }); sh("input keyevent 3"); nap(1500); assertFalse(ui(() -> dock().hidden())); other(); must("hidden in the excluded app", 4000, () -> ui(() -> dock().hidden())); up(300, 250); nap(500); assertFalse(ui(() -> shade().shown()));
        sh("input keyevent 3"); must("back outside it", 4000, () -> !ui(() -> dock().hidden())); open(); shut(); ui(() -> { P.skip(C, new java.util.HashSet<>()); FullService.me.listen(); assertEquals(0, FullService.me.getServiceInfo().eventTypes); return 0; }); other(); must("list emptied", 3000, () -> !ui(() -> dock().hidden()));
    }
    @Test public void h_bigFontAndSmallScreen() {
        start(false, true);
        for (String[] k : new String[][]{{"1.3", ""}, {"2.0", ""}, {"1.0", "540"}, {"1.5", "560"}}) { sh("settings put system font_scale " + k[0]); if (!k[1].isEmpty()) sh("wm density " + k[1]); else sh("wm density reset"); nap(3000); D = ui(() -> dock().c.getResources().getDisplayMetrics().density); must("still running", 6000, () -> ui(() -> dock() != null && dock().running())); other("play"); up(300, 260); must("opens", 6000, () -> ui(() -> shade().open && shade().pos() == 1)); nap(400); shot("font" + k[0] + "-" + k[1]); fits(root(), "font " + k[0] + " " + k[1]); shut(); }
        other("stop");
    }
    @Test public void i_pauseFromTheNotification() throws Exception {
        start(false, true); android.app.Notification n = null; for (android.service.notification.StatusBarNotification s : C.getSystemService(android.app.NotificationManager.class).getActiveNotifications()) if (s.getId() == 1) n = s.getNotification(); assertNotNull("our notification", n);
        n.actions[0].actionIntent.send(); must("paused", 4000, () -> ui(() -> P.paused(C) && !Dock.full.running())); up0(); nap(500); assertFalse(ui(() -> Dock.full.shade.shown()));
        nap(500); for (android.service.notification.StatusBarNotification s : C.getSystemService(android.app.NotificationManager.class).getActiveNotifications()) if (s.getId() == 1) n = s.getNotification(); assertEquals("تشغيل", n.actions[0].title.toString()); n.actions[0].actionIntent.send(); must("running again", 4000, () -> ui(() -> Dock.full.running())); nap(500); open(); shut();
    }
    private static void up0() { Point s = screen(); swipe(s.x / 2, s.y - 8, s.x / 2, s.y - 700, 250); }
    @Test public void j_permissionTakenAway() {
        start(false, false); grant("SYSTEM_ALERT_WINDOW", false); nap(1500); ui(() -> { Dock.sync(C); return 0; }); assertFalse(ui(() -> Dock.light.running())); app("home"); see(activity(), "الوضع الكامل"); shot("no-permission"); grant("SYSTEM_ALERT_WINDOW", true); other(); ui(() -> { Dock.sync(C); return 0; }); must("back", 4000, () -> ui(() -> Dock.light.running())); nap(1000); open(); shut();
    }
    @Test public void k_splitScreen() {
        start(false, true); String id = task("Other"); sh("am start -n " + ME + "/.MainActivity --windowingMode 6"); nap(2500); log("split: " + top()); other(); up(300, 250); must("opens over both", 6000, () -> ui(() -> shade().open)); shot("split"); assertEquals("the whole width", screen().x, (int) ui(() -> root0().getWidth())); shut(); sh("input keyevent 3"); nap(800); other();
    }
    private static android.view.View root0() { return shade().view(); }
    private static String task(String s) { java.util.regex.Matcher m = java.util.regex.Pattern.compile("#(\\d+)[^\\n]*" + s).matcher(sh("dumpsys activity activities")); return m.find() ? m.group(1) : ""; }
    @Test public void l_screenOffCloses() { start(false, true); open(); sh("input keyevent 223"); must("closed with the screen", 5000, () -> !ui(() -> shade().shown())); sh("input keyevent 224"); sh("wm dismiss-keyguard"); must("ready again", 6000, () -> !ui(() -> dock().hidden())); nap(600); other(); open(); shut(); }
    @Test public void m_overTheSystemShade() { start(false, true); sh("cmd statusbar expand-notifications"); nap(1500); up(330, 260); must("over the phone's own shade", 6000, () -> ui(() -> shade().open)); shot("over-system-shade"); shut(); sh("cmd statusbar collapse"); nap(800); sh("cmd statusbar expand-settings"); nap(1200); shot("system-quick-settings"); sh("cmd statusbar collapse"); nap(500); }
    @Test public void n_turnedOff() { start(false, true); app("home"); tap(see(activity(), "إيقاف الستارة")); must("off", 4000, () -> ui(() -> !Dock.full.running() && !P.on(C))); must("no service left", 6000, () -> Dock.light == null); other(); up0(); nap(500); assertFalse(ui(() -> Dock.full.shade.shown())); app("home"); tap(see(activity(), "تشغيل الستارة")); must("on", 5000, () -> ui(() -> Dock.full.running())); other(); open(); shut(); }
}
