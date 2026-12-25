package ly.emad.madd;

import static org.junit.Assert.*;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Point;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.InputStream;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

/** Shared hands and eyes of the device tests: real swipes through the input system, the state of the app read inside its process. */
class Kit {
    static final Instrumentation I = InstrumentationRegistry.getInstrumentation();
    static final Context C = I.getTargetContext();
    static final String ME = "ly.emad.madd", OTHER = "ly.emad.madd.test", A11Y = ME + "/" + ME + ".FullService", NOTES = ME + "/" + ME + ".Notes";
    static final UiAutomation U = I.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
    static final int API = android.os.Build.VERSION.SDK_INT;
    static float D = C.getResources().getDisplayMetrics().density;
    static final File OUT = C.getExternalFilesDir(null);

    interface Ok { boolean is() throws Exception; }

    static String sh(String c) {
        try (InputStream i = new ParcelFileDescriptor.AutoCloseInputStream(U.executeShellCommand(c))) { ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[16384]; int n; while ((n = i.read(b)) > 0) o.write(b, 0, n); return o.toString("UTF-8"); }
        catch (Exception e) { throw new RuntimeException(e); }
    }
    static void nap(long ms) { SystemClock.sleep(ms); }
    static boolean until(long ms, Ok o) { long t = SystemClock.uptimeMillis() + ms; do { try { if (o.is()) return true; } catch (Exception ignored) { } nap(60); } while (SystemClock.uptimeMillis() < t); return false; }
    static void must(String what, long ms, Ok o) { if (!until(ms, o)) { shot("FAIL-" + what.replaceAll("[^a-zA-Z0-9]+", "-")); fail(what + " | " + state()); } }
    static <T> T ui(Callable<T> c) { AtomicReference<T> r = new AtomicReference<>(); AtomicReference<Throwable> x = new AtomicReference<>(); I.runOnMainSync(() -> { try { r.set(c.call()); } catch (Throwable e) { x.set(e); } }); if (x.get() != null) throw new RuntimeException(x.get()); return r.get(); }
    static void log(String s) { android.util.Log.i("MADDTEST", s); try (FileWriter w = new FileWriter(new File(OUT, "log.txt"), true)) { w.write(s + "\n"); } catch (Exception ignored) { } }
    static void shot(String n) { try { Bitmap b = U.takeScreenshot(); if (b == null) return; Bitmap s = Bitmap.createScaledBitmap(b, b.getWidth() / 2, b.getHeight() / 2, true); try (FileOutputStream f = new FileOutputStream(new File(OUT, API + "-" + n + ".png"))) { s.compress(Bitmap.CompressFormat.PNG, 90, f); } } catch (Exception ignored) { } }

    static Point screen() { Point p = new Point(); C.getSystemService(WindowManager.class).getDefaultDisplay().getRealSize(p); return p; }
    static Dock dock() { return Dock.active(); }
    static Shade shade() { return dock().shade; }
    static String state() { return ui(() -> { Dock d = Dock.active(); if (d == null) return "no dock"; return (d.isFull ? "full" : "light") + " running=" + d.running() + " touch{" + shade().touched + "}" + " hidden=" + d.hidden() + " key=" + d.keyboard + " imm=" + d.immersive + " lock=" + d.locked + " skip=" + d.skipped + " open=" + d.shade.open + " pos=" + d.shade.pos() + " last{" + d.shade.why + "}" + (d.zone == null ? "" : " zone=" + d.zone.x + "," + d.zone.y + " " + d.zone.w + "x" + d.zone.h); }) + " top=" + top(); }

    static void nav(boolean gestures) {
        String want = gestures ? "2" : "0";
        if (sh("settings get secure navigation_mode").trim().equals(want)) return;
        sh("cmd overlay enable-exclusive --category com.android.internal.systemui.navbar." + (gestures ? "gestural" : "threebutton"));
        must("nav mode " + want, 15000, () -> sh("settings get secure navigation_mode").trim().equals(want)); nap(3500);
    }
    static void grant(String op, boolean y) { sh("appops set " + ME + " " + op + " " + (y ? "allow" : "deny")); }
    static void perms(boolean y) {
        grant("SYSTEM_ALERT_WINDOW", y); grant("WRITE_SETTINGS", y);
        sh("cmd notification " + (y ? "allow_dnd " : "disallow_dnd ") + ME); sh("cmd notification " + (y ? "allow_listener " : "disallow_listener ") + NOTES);
        sh("pm grant " + ME + " android.permission.POST_NOTIFICATIONS"); sh("pm grant " + OTHER + " android.permission.POST_NOTIFICATIONS");
    }
    static void full(boolean y) {
        if (y) { sh("settings put secure enabled_accessibility_services " + A11Y); sh("settings put secure accessibility_enabled 1"); must("full mode up", 12000, () -> Dock.full != null && Dock.full.running()); }
        else { sh("settings delete secure enabled_accessibility_services"); must("full mode down", 8000, () -> Dock.full == null); }
    }
    /** A clean start: permissions given, defaults, the wanted mode running, another app on the screen. */
    static void start(boolean gestures, boolean fullMode) {
        sh("settings put secure immersive_mode_confirmations confirmed"); sh("settings put system screen_off_timeout 1800000"); sh("input keyevent 224"); sh("wm dismiss-keyguard");
        ui(() -> { if (Dock.active() != null) Dock.active().shade.drop(); return 0; }); nav(gestures); perms(true);
        ui(() -> { P.sp(C).edit().clear().putBoolean("on", true).commit(); return 0; });
        // the service may be started only while the app is seen
        app("home"); must("light host", 9000, () -> Dock.light != null);
        full(fullMode);
        ui(() -> { Dock.sync(C); if (Dock.full != null) Dock.full.shade.stale(); Dock.light.shade.stale(); if (FullService.me != null) FullService.me.listen(); return 0; });
        other(); must("strip up", 6000, () -> dock() != null && dock().running() && dock().isFull == fullMode && !ui(() -> dock().hidden()));
        nap(1200);
    }
    /** A page of Settings that is still opening may come over what was asked for, so ask again. */
    static void front(String start, String name) { for (int k = 0; k < 4; k++) { sh(start); if (until(3500, () -> top().contains(name))) { nap(250); if (top().contains(name)) return; } } must(name + " on top", 3000, () -> top().contains(name)); }
    static void app(String page) { front("am start -n " + ME + "/.MainActivity --es page " + page, ".MainActivity"); nap(700); }
    static void other(String... flags) { StringBuilder s = new StringBuilder("am start -n " + OTHER + "/ly.emad.madd.other.Other"); for (String f : flags) s.append(" --ez ").append(f).append(" true"); front(s.toString(), "Other"); nap(1000); }
    static String top() { String s = sh("dumpsys activity activities"); java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:topResumedActivity|ResumedActivity)[=:].*? (\\S+/\\S+)").matcher(s); return m.find() ? m.group(1) : "?"; }
    static String focus() { String f = ""; for (String l : sh("dumpsys window").split("\n")) if (l.contains("mCurrentFocus")) f = l.trim(); return f; }
    static void clearLog() { sh("logcat -c"); }
    static String heard() { return sh("logcat -d -s MADDOTHER:I -v raw"); }

    /** From the middle of the starting place, up by dp. */
    static int[] from() { Zone z = ui(() -> dock().zone); Point s = screen(); return new int[]{z.x + z.w / 2, s.y - z.y - z.h / 2 - 1}; }
    /** A finger as a real screen reports it: a point every 8 ms with its own time. (`input swipe` on a slow emulator lifts the finger half way.) */
    static void swipe(int x, int y, int x2, int y2, int ms) {
        int n = Math.max(4, ms / 8); long t0 = SystemClock.uptimeMillis();
        for (int i = 0; i <= n; i++) { long t = t0 + (long) ms * i / n, w = t - SystemClock.uptimeMillis(); if (w > 0) nap(w); float q = (float) i / n; touch(t0, t, i == 0 ? android.view.MotionEvent.ACTION_DOWN : android.view.MotionEvent.ACTION_MOVE, x + (x2 - x) * q, y + (y2 - y) * q); }
        touch(t0, t0 + ms + 1, android.view.MotionEvent.ACTION_UP, x2, y2); nap(40);
    }
    private static void touch(long down, long at, int what, float x, float y) { android.view.MotionEvent e = android.view.MotionEvent.obtain(down, at, what, x, y, 1, 1, 0, 1, 1, 0, 0); e.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN); U.injectInputEvent(e, false); e.recycle(); }
    static void up(float dp, int ms) { int[] f = from(); swipe(f[0], f[1], f[0], Math.max(5, Math.round(f[1] - dp * D)), ms); }
    static void open() { if (ui(() -> shade().open)) return; up(330, 260); must("shade open", 6000, () -> ui(() -> shade().open && shade().pos() == 1)); nap(120); }
    static void gone(String why) { must("shade closed: " + why, 6000, () -> ui(() -> !shade().shown())); nap(150); }
    static void shut() { if (ui(() -> dock() != null && shade().shown())) { ui(() -> { shade().close(); return 0; }); gone("by code"); } }

    static int[] mid(View v) { return ui(() -> { int[] a = new int[2]; v.getLocationOnScreen(a); return new int[]{a[0] + v.getWidth() / 2, a[1] + v.getHeight() / 2, a[0], a[1], v.getWidth(), v.getHeight()}; }); }
    static void tap(View v) { int[] m = mid(v); sh("input tap " + m[0] + " " + m[1]); }
    static void tile(String id) { Tile t = ui(() -> shade().tile(id)); assertNotNull("no tile " + id, t); tap(t.box); }
    static View find(View r, String desc) { return ui(() -> find0(r, desc)); }
    private static View find0(View r, String d) {
        if (r.getVisibility() != View.VISIBLE) return null;
        if (r.getContentDescription() != null && r.getContentDescription().toString().startsWith(d)) return r;
        if (r instanceof android.widget.TextView && ((android.widget.TextView) r).getText().toString().startsWith(d)) return r;
        if (r instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) r).getChildCount(); i++) { View x = find0(((ViewGroup) r).getChildAt(i), d); if (x != null) return x; }
        return null;
    }
    static View see(View r, String d) { View[] v = new View[1]; must("see " + d.length() + " letters: " + d, 4000, () -> (v[0] = find(r, d)) != null); return v[0]; }

    /** Everything drawn lies inside the screen, and no text line is cut by its own box. */
    static void fits(View r, String what) {
        Point s = screen();
        String bad = ui(() -> { StringBuilder b = new StringBuilder(); fit0(r, s, b); return b.toString(); });
        if (!bad.isEmpty()) { shot("FIT-" + what); fail(what + " doesn't fit: " + bad); }
    }
    private static void fit0(View v, Point s, StringBuilder b) {
        if (v.getVisibility() != View.VISIBLE || v.getAlpha() == 0) return;
        if (v instanceof android.widget.ListView) return;
        if (v instanceof android.widget.TextView && ((android.widget.TextView) v).length() > 0) {
            int[] a = new int[2]; v.getLocationOnScreen(a);
            if (a[0] < -1 || a[1] < -1 || a[0] + v.getWidth() > s.x + 1 || a[1] + v.getHeight() > s.y + 1) b.append(((android.widget.TextView) v).getText()).append(" at ").append(a[0]).append(',').append(a[1]).append(' ').append(v.getWidth()).append('x').append(v.getHeight()).append("; ");
            android.text.Layout l = ((android.widget.TextView) v).getLayout();
            if (l != null && l.getHeight() + v.getPaddingTop() + v.getPaddingBottom() > v.getHeight() + 2) b.append(((android.widget.TextView) v).getText()).append(" cut; ");
        }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) fit0(((ViewGroup) v).getChildAt(i), s, b);
    }
    static View activityRoot() { return ui(() -> { for (View v : roots()) if (v.getContext() instanceof MainActivity || v.getClass().getSimpleName().equals("DecorView")) return v; return null; }); }
    @SuppressWarnings("unchecked") static java.util.List<View> roots() { return android.view.inspector.WindowInspector.getGlobalWindowViews(); }
}
