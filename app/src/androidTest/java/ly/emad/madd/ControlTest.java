package ly.emad.madd;

import static ly.emad.madd.Kit.*;
import static org.junit.Assert.*;
import android.bluetooth.BluetoothManager;
import android.media.AudioManager;
import android.net.wifi.WifiManager;
import android.provider.Settings;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/** Every button and bar, pressed by touch, checked in the system itself. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class ControlTest {
    static final AudioManager A = C.getSystemService(AudioManager.class);
    static int sys(String k) { return Settings.System.getInt(C.getContentResolver(), k, -1); }
    static boolean wifi() { return sh("cmd wifi status").contains("Wifi is enabled"); }
    static void all(String ids) { ui(() -> { P.list(C, "tiles", java.util.Arrays.asList(ids.split(","))); MainActivity.stale(); return 0; }); }
    static boolean on(String id) { return ui(() -> shade().tile(id).on()); }

    private void direct() {
        open(); boolean w = wifi(); assertEquals(w, on("wifi"));
        tile("wifi"); assertEquals("the button answers at once", !w, on("wifi")); must("Wi-Fi changed", 9000, () -> wifi() != w); nap(1500); assertEquals(!w, on("wifi"));
        tile("wifi"); must("Wi-Fi back", 12000, () -> wifi() == w); nap(1200); assertEquals(w, on("wifi"));
        android.bluetooth.BluetoothAdapter b = C.getSystemService(BluetoothManager.class).getAdapter();
        if (b != null) { boolean o = b.isEnabled(); tile("bt"); must("Bluetooth changed", 12000, () -> b.isEnabled() != o); nap(2500); tile("bt"); must("Bluetooth back", 15000, () -> b.isEnabled() == o); } else log("no Bluetooth on this emulator");
        tile("torch"); boolean t = until(3000, () -> on("torch")); if (ui(() -> shade().ctl.has(Ctl.of("torch")))) { assertTrue("torch on", t); tile("torch"); must("torch off", 3000, () -> !on("torch")); } else log("no torch on this emulator");
        int r = sys("accelerometer_rotation"); tile("rot"); must("rotation", 2500, () -> sys("accelerometer_rotation") == 1 - r); must("rotation button", 1500, () -> on("rot") == (r == 0)); tile("rot"); must("rotation back", 2500, () -> sys("accelerometer_rotation") == r);
        A.setRingerMode(2); nap(400); tile("ring"); must("vibrate or silent", 2500, () -> A.getRingerMode() != 2); nap(300); tile("ring"); nap(500); if (A.getRingerMode() != 2) { tile("ring"); } must("ringing again", 2500, () -> A.getRingerMode() == 2);
        tile("dnd"); must("do not disturb on", 3000, () -> !sh("settings get global zen_mode").trim().equals("0")); nap(400); assertTrue(on("dnd")); tile("dnd"); must("do not disturb off", 3000, () -> sh("settings get global zen_mode").trim().equals("0"));
        shot("controls"); shut();
    }
    @Test public void a_directFull() { start(false, true); direct(); }
    @Test public void b_directLight() { start(true, false); direct(); }

    @Test public void c_bars() {
        start(false, false); open(); Shade s = shade();
        android.view.View root = ui(() -> s.view()); android.view.View br = see(root, "السطوع"), vo = see(root, "الصوت"); br = find(root, "السطوع"); 
        sh("settings put system screen_brightness_mode 0"); nap(300);
        Line b = (Line) line(root, "السطوع"), v = (Line) line(root, "الصوت");
        int[] m = mid(b); int y = m[1], right = m[2] + m[4], left = m[2];
        swipe(right - 60, y, left + 5, y, 300); must("brightest at the left end", 2500, () -> sys("screen_brightness") >= 250); assertTrue("the shade stays", ui(() -> s.open && s.pos() == 1));
        swipe(left + 60, y, right - 5, y, 300); must("darkest at the right end", 2500, () -> sys("screen_brightness") <= 3);
        sh("input tap " + (left + right) / 2 + " " + y); must("middle", 2500, () -> Math.abs(sys("screen_brightness") - 65) < 14);
        m = mid(v); int vy = m[1], vr = m[2] + m[4], vl = m[2]; int max = A.getStreamMaxVolume(3);
        swipe(vr - 60, vy, vl + 5, vy, 300); must("loudest", 2500, () -> A.getStreamVolume(3) == max); swipe(vl + 60, vy, vr - 5, vy, 300); must("silent media", 2500, () -> A.getStreamVolume(3) == 0);
        sh("input tap " + (vl + vr) / 2 + " " + vy); must("half", 2500, () -> Math.abs(A.getStreamVolume(3) - max / 2) <= 1);
        // outside changes show up
        A.setStreamVolume(3, max, 0); must("bar follows the side keys", 2500, () -> ui(() -> v.part()) > .95f); sh("settings put system screen_brightness 255"); must("bar follows the system", 2500, () -> ui(() -> b.part()) > .95f);
        // vertical swipe that starts on a bar closes the shade and leaves the brightness alone
        int was = sys("screen_brightness"); swipe((left + right) / 2, y, (left + right) / 2, y + Math.round(260 * D), 220); gone("pulled from a bar"); assertEquals(was, sys("screen_brightness"));
        // auto
        open(); tap(see(root(), "السطوع التلقائي")); must("auto on", 2000, () -> sys("screen_brightness_mode") == 1); nap(400); tap(see(root(), "السطوع التلقائي")); must("auto off", 2000, () -> sys("screen_brightness_mode") == 0); shut();
    }
    static android.view.View root() { return ui(() -> shade().view()); }
    static android.view.View line(android.view.View r, String d) { return ui(() -> line0(r, d)); }
    private static android.view.View line0(android.view.View r, String d) { if (r instanceof Line && d.contentEquals(r.getContentDescription())) return r; if (r instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) r).getChildCount(); i++) { android.view.View x = line0(((android.view.ViewGroup) r).getChildAt(i), d); if (x != null) return x; } return null; }

    @Test public void d_allVolumes() {
        start(true, true); open(); tap(see(root(), "كل الأصوات")); must("mixer", 2000, () -> ui(() -> shade().mixing())); nap(400); shot("mixer"); fits(root(), "mixer");
        Object[][] st = {{"صوت الرنين", 2}, {"صوت الإشعارات", 5}, {"صوت المنبه", 4}, {"صوت المكالمة", 0}};
        for (Object[] x : st) { android.view.View l = line(root(), (String) x[0]); assertNotNull((String) x[0], l); int k = (Integer) x[1]; int[] m = mid(l);
            swipe(m[2] + m[4] - 40, m[1], m[2] + 5, m[1], 250); must("stream " + k + " loudest", 2500, () -> A.getStreamVolume(k) == A.getStreamMaxVolume(k)); sh("input tap " + (m[2] + m[4] / 2) + " " + m[1]); must("stream " + k + " half", 2500, () -> A.getStreamVolume(k) < A.getStreamMaxVolume(k)); }
        sh("input keyevent 4"); must("back leaves the mixer first", 2000, () -> !ui(() -> shade().mixing())); assertTrue(ui(() -> shade().open)); sh("input keyevent 4"); gone("back");
    }

    @Test public void e_pagesOpen() {
        start(false, true); all("data,hot,plane,loc,saver,nfc,wifi,bt,torch,ring");
        String[][] w = {{"hot", "Tether"}, {"plane", "Network"}, {"loc", "Location"}, {"saver", "BatterySaver"}};
        for (String[] x : w) { open(); tile(x[0]); must("page of " + x[0], 5000, () -> top().contains("settings")); gone(x[0]); String t = top(); log(API + " " + x[0] + " opens " + t); assertTrue(t, t.contains(x[1])); other(); }
        open(); tile("data"); gone("data"); nap(2000); shot("data-panel"); String f = ""; for (String l : sh("dumpsys window").split("\n")) if (l.contains("mCurrentFocus")) f = l.trim(); log(API + " data opens " + f + " / " + top()); assertFalse(f, f.isEmpty() || f.contains("Other")); sh("input keyevent 4"); nap(600); other();
        // long press on a direct button opens its page as well
        open(); int[] m = mid(ui(() -> shade().tile("wifi").box)); swipe(m[0], m[1], m[0], m[1], 800); must("long press", 5000, () -> top().contains("settings")); other();
    }

    @Test public void f_appShortcuts() {
        start(false, false); ui(() -> { P.list(C, "apps", java.util.Arrays.asList(OTHER, "com.android.settings")); MainActivity.stale(); return 0; });
        sh("input keyevent 3"); nap(1200); open(); shot("apps"); tap(see(root(), "تطبيق آخر")); must("the app opens", 5000, () -> top().contains("Other")); gone("app");
        open(); tap(see(root(), "إضافة")); must("adds from the app", 5000, () -> top().contains(".MainActivity")); must("on its own page", 4000, () -> "apps".equals(ui(() -> page()))); other();
        ui(() -> { P.list(C, "apps", new java.util.ArrayList<>(java.util.Arrays.asList("no.such.app", "com.android.settings"))); assertEquals(1, Apps.picked(C).size()); return 0; });
    }
    static String page() { for (android.view.View v : roots()) if (v.getContext() instanceof MainActivity) return ((MainActivity) v.getContext()).page; for (android.view.View v : roots()) { android.content.Context c = v.getContext(); while (c instanceof android.content.ContextWrapper) { if (c instanceof MainActivity) return ((MainActivity) c).page; c = ((android.content.ContextWrapper) c).getBaseContext(); } } return "?"; }

    @Test public void g_missingPermissions() {
        start(false, true); grant("WRITE_SETTINGS", false); sh("cmd notification disallow_listener " + NOTES); sh("cmd notification disallow_dnd " + ME); nap(500);
        int r = sys("accelerometer_rotation"); open(); tile("rot"); must("asks for system settings", 5000, () -> top().contains("settings")); gone("rot"); assertEquals(r, sys("accelerometer_rotation")); log("write page: " + top()); other();
        open(); tile("dnd"); must("asks for do not disturb", 5000, () -> top().contains("settings")); log("dnd page: " + top()); other();
        A.setRingerMode(2); open(); tile("ring"); must("vibrate needs no permission", 3000, () -> A.getRingerMode() != 2 || top().contains("settings")); if (!top().contains("settings")) { tile("ring"); must("skips silent, back to ringing", 3000, () -> A.getRingerMode() == 2); } shut(); other();
        int b = sys("screen_brightness"); open(); int[] m = mid(line(root(), "السطوع")); sh("input tap " + (m[2] + 40) + " " + m[1]); must("brightness asks", 5000, () -> top().contains("settings")); assertEquals(b, sys("screen_brightness")); other();
        perms(true); open(); tile("rot"); must("works once allowed", 3000, () -> sys("accelerometer_rotation") == 1 - r); shut(); sh("settings put system accelerometer_rotation " + r);
    }

    @Test public void h_awakeShotLock() {
        start(false, true); all("awake,shot,lock,wifi");
        open(); tile("awake"); must("awake", 2000, () -> on("awake")); shut(); must("screen is held", 3000, () -> sh("dumpsys power").contains("WindowManager")); assertTrue(ui(() -> Dock.awake));
        open(); tile("awake"); must("awake off", 2000, () -> !on("awake")); assertFalse(ui(() -> Dock.awake));
        tile("shot"); gone("screenshot"); nap(2500); shot("after-screenshot"); must("a screenshot was made", 6000, () -> sh("ls -R /sdcard/Pictures /sdcard/DCIM").toLowerCase().contains("screenshot"));
        sh("input keyevent 4"); other(); open(); tile("awake"); nap(300); tile("lock"); must("screen goes off", 6000, () -> !C.getSystemService(android.os.PowerManager.class).isInteractive()); must("awake ends with the screen", 6000, () -> !Dock.awake);
        sh("input keyevent 224"); sh("wm dismiss-keyguard"); nap(1000);
        // light mode: these two are dim and say so
        start(false, false); all("shot,lock,wifi"); open(); assertTrue(ui(() -> shade().tile("shot").getAlpha() < .6f)); tile("shot"); must("explains", 5000, () -> top().contains(ME)); other();
    }
}
