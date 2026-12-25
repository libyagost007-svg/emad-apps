package ly.emad.roam;

import static org.junit.Assert.*;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.UiAutomation;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import ly.emad.idara.Coexist;
import ly.emad.idara.Fg;
import ly.emad.idara.Tabs;

/**
 * «إدارة»: الأجزاء الجديدة — الشريط الست، «مين يخدم» وحالات التعايش مع حارس وسُبات ومنظف القدام،
 * الخدمة الوحيدة (القفل وسط دفعة تنويم)، والإشعار الواحد للمراقبتين.
 */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class IdaraTest {
    private static Instrumentation ins;
    private static UiAutomation ui;
    private static Context ctx;
    private static String target, target2;

    @BeforeClass public static void setUp() {
        ins = InstrumentationRegistry.getInstrumentation();
        ui = ins.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        ctx = ins.getTargetContext();
        String p = ctx.getPackageName();
        assertEquals("ly.emad.idara", p);
        shell("pm grant " + p + " android.permission.READ_PHONE_STATE");
        shell("pm grant " + p + " android.permission.READ_PHONE_NUMBERS");
        shell("pm grant " + p + " android.permission.POST_NOTIFICATIONS");
        shell("appops set " + p + " GET_USAGE_STATS allow");
        shell("settings put secure enabled_accessibility_services " + p + "/ly.emad.roam.GuardService");
        shell("settings put secure accessibility_enabled 1");
        shell("settings put global hide_error_dialogs 1");
        shell("input keyevent KEYCODE_WAKEUP");
        shell("wm dismiss-keyguard");
        shell("settings put system screen_off_timeout 1800000");
        // المحاكي ساعات يرجّع شاشة القفل وسط الجولة (فتعلق فتحة الشاشات وتقول «الشاشة مقفولة»): نشيلوها خالص
        shell("locksettings set-disabled true");
        shell("svc power stayon true");
        long end = SystemClock.uptimeMillis() + 30000;
        while (GuardService.self == null && SystemClock.uptimeMillis() < end) SystemClock.sleep(200);
        assertNotNull("خدمة إدارة ما اشتغلتش", GuardService.self);
        // الخدمة تتربط بالموصّل بعد ما تشتغل بلحظة (onServiceConnected): نستنوه شوية بدل ما نفشلوا من أول قراءة
        long end2 = SystemClock.uptimeMillis() + 15000;
        while (!ly.emad.subat.Hand.on() && SystemClock.uptimeMillis() < end2) SystemClock.sleep(200);
        assertTrue("الموصّل ما تربطش بالخدمة", ly.emad.subat.Hand.on());
        PackageManager pm = ctx.getPackageManager();
        List<String> picks = new ArrayList<>();
        for (String t : new String[]{"com.android.contacts", "com.android.deskclock", "com.android.dialer", "com.android.camera2", "com.android.calendar"})
            if (pm.getLaunchIntentForPackage(t) != null) picks.add(t);
        // المحاكي ما فيهش ديما اثنين من فوق: أي تطبيق عنده واجهة ومش من اللي ما يتنوّموش
        for (android.content.pm.ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            String t = r.activityInfo.packageName;
            if (picks.contains(t) || t.equals(p) || t.startsWith("com.google.android.gms") || t.contains("launcher")
                    || t.equals("com.android.settings") || t.equals("com.android.vending") || t.equals("com.android.phone")) continue;
            picks.add(t);
        }
        if (picks.size() > 0) target = picks.get(0);
        if (picks.size() > 1) target2 = picks.get(1);
        android.util.Log.i("RoamTest", "targets " + picks);
    }

    private static String shell(String cmd) {
        try (ParcelFileDescriptor pfd = ui.executeShellCommand(cmd);
             FileInputStream in = new FileInputStream(pfd.getFileDescriptor())) {
            byte[] b = new byte[4096];
            StringBuilder sb = new StringBuilder();
            int n;
            while ((n = in.read(b)) > 0) sb.append(new String(b, 0, n));
            return sb.toString().trim();
        } catch (Exception e) { return ""; }
    }

    private static boolean waitFor(java.util.function.BooleanSupplier ok, long ms) {
        long end = SystemClock.uptimeMillis() + ms;
        while (SystemClock.uptimeMillis() < end) { if (ok.getAsBoolean()) return true; SystemClock.sleep(150); }
        return ok.getAsBoolean();
    }

    @Before public void reset() {
        shell("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS");
        Coexist.testInstalled = null;
        Coexist.testServices = null;
        Coexist.testOpens = -1;
        ctx.getSharedPreferences("idara", Context.MODE_PRIVATE).edit().clear().commit();
        GuardService.includeOwn = true;
        GuardService.trace = true;
        GuardService.timeoutMs = 24000;
        GuardService.lastResult = null;
        GuardService.settingsOverride = null;
        GuardService.settingsOverrideList = null;
        GuardService.setBgMode(ctx, LockView.DISP_FULL);
        ctx.getSharedPreferences("roam", Context.MODE_PRIVATE).edit().clear().commit();
        FakeSimActivity.reset();
        Lines.testSubs = null;
        MonitorStore.clear(ctx);
    }

    @After public void after() {
        Coexist.testInstalled = null;
        Coexist.testServices = null;
        Coexist.testOpens = -1;
        try { ctx.stopService(new Intent(ctx, MonitorService.class)); } catch (RuntimeException ignored) { }
        try { ctx.stopService(new Intent(ctx, ly.emad.subat.MonitorService.class)); } catch (RuntimeException ignored) { }
        MonitorStore.setEnabled(ctx, false);
        SystemClock.sleep(500);
    }

    private static View findDesc(View v, String d) {
        if (v == null) return null;
        CharSequence cd = v.getContentDescription();
        if (cd != null && d.contentEquals(cd)) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) { View r = findDesc(g.getChildAt(i), d); if (r != null) return r; }
        }
        return null;
    }

    private static boolean hasText(View v, String s) {
        if (v instanceof TextView && ((TextView) v).getText().toString().contains(s)) return true;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) if (hasText(g.getChildAt(i), s)) return true;
        }
        return false;
    }

    private static MainActivity openMain() {
        MainActivity.shown = null;
        ctx.startActivity(new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        assertTrue("الشاشة ما فتحتش", waitFor(() -> MainActivity.shown != null, 15000));
        SystemClock.sleep(1200);
        return MainActivity.shown;
    }

    // ───────────── الشريط الست ─────────────

    /** ستة تبويبات في كل الشاشات، والتطبيقات والأسماء ينفتحوا بنفس الشريط، ويرجعوا للخطوط. */
    @Test(timeout = 120000) public void t01_sixTabsEverywhere() {
        MainActivity a = openMain();
        Instrumentation.ActivityMonitor subat = ins.addMonitor(ly.emad.subat.MainActivity.class.getName(), null, false);
        Instrumentation.ActivityMonitor names = ins.addMonitor(ly.emad.munazzif.MainActivity.class.getName(), null, false);
        try {
            ins.runOnMainSync(() -> {
                View root = a.getWindow().getDecorView();
                for (int i = 0; i < 6; i++) assertNotNull("تبويب " + Tabs.NAMES[i], findDesc(root, "tab_" + i));
                for (String n : Tabs.NAMES) assertTrue(n, hasText(root, n));
                assertTrue("العنوان", hasText(root, "إدارة"));
                assertFalse("«المزيد» رجع", hasText(root, "المزيد"));
                findDesc(root, "tab_" + Tabs.APPS).performClick();
            });
            Activity s = ins.waitForMonitorWithTimeout(subat, 10000);
            assertNotNull("تبويب التطبيقات ما فتحش سُبات", s);
            SystemClock.sleep(1500);
            ins.runOnMainSync(() -> {
                View root = s.getWindow().getDecorView();
                assertTrue(hasText(root, "التطبيقات"));
                for (int i = 0; i < 6; i++) assertNotNull("شريط في سُبات " + i, findDesc(root, "tab_" + i));
                findDesc(root, "tab_" + Tabs.CONTACTS).performClick();
            });
            Activity m = ins.waitForMonitorWithTimeout(names, 10000);
            assertNotNull("تبويب الأسماء ما فتحش المنظف", m);
            SystemClock.sleep(1500);
            ins.runOnMainSync(() -> {
                View root = m.getWindow().getDecorView();
                assertTrue(hasText(root, "الأسماء"));
                assertNotNull("شريط في المنظف", findDesc(root, "tab_" + Tabs.LINES));
                findDesc(root, "tab_" + Tabs.MON).performClick();
            });
            assertTrue("رجع لشاشة حارس على المراقبة", waitFor(() -> MainActivity.shown != null && MainActivity.shown.tab == 3, 10000));
            assertTrue("سُبات اتسكر", waitFor(s::isDestroyed, 8000));
        } finally {
            ins.removeMonitor(subat);
            ins.removeMonitor(names);
            ins.runOnMainSync(() -> { if (MainActivity.shown != null) MainActivity.shown.finish(); });
            SystemClock.sleep(600);
        }
    }

    // ───────────── السحب بين الست (1.1) ─────────────

    /** سحب أفقي على مستوى الشاشة كلها (يمر من dispatchTouchEvent متاع الشاشة نفسها). dir=+1 الإصبع لليمين. */
    private static void swipeOn(Activity a, int dir, float yFrac) {
        ins.runOnMainSync(() -> {
            View d = a.getWindow().getDecorView();
            float y = d.getHeight() * yFrac, x0 = d.getWidth() * 0.5f, dx = d.getResources().getDisplayMetrics().density * 150 * dir;
            long t = SystemClock.uptimeMillis();
            a.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x0 - dx / 2, y, 0));
            for (int k = 1; k <= 8; k++)
                a.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + k * 16, android.view.MotionEvent.ACTION_MOVE, x0 - dx / 2 + dx * k / 8f, y + k, 0));
            a.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + 160, android.view.MotionEvent.ACTION_UP, x0 + dx / 2, y + 8, 0));
        });
        SystemClock.sleep(700);
    }

    /** سحب عمودي (تمرير القائمة): ما يبدّلش التبويب. */
    private static void scrollOn(Activity a) {
        ins.runOnMainSync(() -> {
            View d = a.getWindow().getDecorView();
            float x = d.getWidth() * 0.5f, y0 = d.getHeight() * 0.6f, dy = -d.getResources().getDisplayMetrics().density * 200;
            long t = SystemClock.uptimeMillis();
            a.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x, y0, 0));
            for (int k = 1; k <= 8; k++)
                a.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + k * 16, android.view.MotionEvent.ACTION_MOVE, x + k * 2, y0 + dy * k / 8f, 0));
            a.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + 160, android.view.MotionEvent.ACTION_UP, x + 16, y0 + dy, 0));
        });
        SystemClock.sleep(600);
    }

    /** الشاشة اللي قدامك توا (RESUMED) من نوع معيّن، أو null. */
    private static Activity resumed(Class<?> cls) {
        AtomicReference<Activity> r = new AtomicReference<>();
        ins.runOnMainSync(() -> {
            for (Activity x : androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED))
                if (cls.isInstance(x) && !x.isFinishing()) r.set(x);
        });
        return r.get();
    }

    private static Activity waitResumed(Class<?> cls, String why) {
        AtomicReference<Activity> r = new AtomicReference<>();
        boolean ok = waitFor(() -> { r.set(resumed(cls)); return r.get() != null; }, 10000);
        assertTrue(why + ": go=" + Tabs.lastGo, ok);
        SystemClock.sleep(1200);
        return r.get();
    }

    /** 1.0 كان السحب يوقف عند «التطبيقات»: شاشة سُبات والمنظف ما فيهمش سحب. توا يمشي الست في الاتجاهين. */
    @Test(timeout = 180000) public void t03_swipeThroughAllSixBothWays() {
        Tabs.lastGo = "";
        MainActivity a = openMain();
        try {
            assertEquals(0, a.tab);
            swipeOn(a, -1, 0.45f);
            assertEquals("قبل الخطوط ما فيش تبويب", 0, a.tab);
            swipeOn(a, 1, 0.45f);
            assertTrue("الخطوط ← الشبكة", waitFor(() -> a.tab == 1, 3000));
            swipeOn(a, 1, 0.45f);
            assertTrue("الشبكة ← المراقبة", waitFor(() -> a.tab == 3, 3000));
            swipeOn(a, 1, 0.45f);
            Activity s = waitResumed(ly.emad.subat.MainActivity.class, "المراقبة ← التطبيقات");
            SystemClock.sleep(800);
            // فوق القائمة: التمرير العمودي يقعد في التطبيقات
            scrollOn(s);
            assertFalse("التمرير بدّل التبويب", s.isFinishing());
            swipeOn(s, 1, 0.55f);
            Activity m = waitResumed(ly.emad.munazzif.MainActivity.class, "التطبيقات ← الأسماء (هني كان يوقف)");
            assertTrue("سُبات اتسكر", waitFor(s::isDestroyed, 8000));
            swipeOn(m, 1, 0.5f);
            MainActivity b = (MainActivity) waitResumed(MainActivity.class, "الأسماء ← الأزرار");
            assertEquals("الأسماء ← الأزرار", 4, b.tab);
            swipeOn(b, 1, 0.45f);
            assertEquals("بعد الأزرار ما فيش تبويب", 4, b.tab);
            // ورا: الأزرار ← الأسماء ← التطبيقات ← المراقبة
            swipeOn(b, -1, 0.45f);
            Activity m2 = waitResumed(ly.emad.munazzif.MainActivity.class, "الأزرار ← الأسماء");
            swipeOn(m2, -1, 0.5f);
            Activity s2 = waitResumed(ly.emad.subat.MainActivity.class, "الأسماء ← التطبيقات");
            SystemClock.sleep(800);
            swipeOn(s2, -1, 0.3f);
            MainActivity c = (MainActivity) waitResumed(MainActivity.class, "التطبيقات ← المراقبة");
            assertEquals("التطبيقات ← المراقبة", 3, c.tab);
            swipeOn(c, -1, 0.45f);
            assertTrue("المراقبة ← الشبكة", waitFor(() -> c.tab == 1 || c.tab == 2, 3000));
            swipeOn(c, -1, 0.45f);
            assertTrue("الشبكة ← الخطوط", waitFor(() -> c.tab == 0, 3000));
        } finally {
            ins.runOnMainSync(() -> {
                for (Activity x : androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                        .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)) x.finish();
            });
            shell("input keyevent KEYCODE_HOME");
            SystemClock.sleep(800);
        }
    }

    /** ترتيب السحب في الطرفين. */
    @Test public void t04_targetOrder() {
        assertEquals(Tabs.CONTACTS, Tabs.target(Tabs.APPS, 1));
        assertEquals(Tabs.BUTTONS, Tabs.target(Tabs.CONTACTS, 1));
        assertEquals(Tabs.MON, Tabs.target(Tabs.APPS, -1));
        assertEquals(-1, Tabs.target(Tabs.BUTTONS, 1));
        assertEquals(-1, Tabs.target(Tabs.LINES, -1));
    }

    // ───────────── الأزرار أعلى والفراغ يتقسم (1.1) ─────────────

    private static int[] box(View v) { int[] p = new int[2]; v.getLocationInWindow(p); return new int[]{p[1], p[1] + (int) (v.getHeight() * scaleOf(v))}; }

    private static float scaleOf(View v) {
        float s = 1; View p = v;
        while (p != null) { s *= p.getScaleY(); p = p.getParent() instanceof View ? (View) p.getParent() : null; }
        return s;
    }

    private static void linesLayout(int n, boolean notice) {
        List<Lines.TestSub> subs = new ArrayList<>();
        for (int i = 0; i < n; i++) subs.add(new Lines.TestSub(i == 0 ? "z912345678" : "LINE" + i, i + 1, i == 0, i == 0));
        Lines.testSubs = subs;
        if (notice) {
            Coexist.testInstalled = new HashSet<>(Arrays.asList(Coexist.OLD_ROAM));
            Coexist.testServices = "ly.emad.idara/ly.emad.roam.GuardService:ly.emad.roam/ly.emad.roam.GuardService";
            Coexist.setAsked(ctx);
        }
        MainActivity b = openMain();
        try {
            SystemClock.sleep(1500);
            ins.runOnMainSync(() -> {
                MainActivity.GrowCol col = (MainActivity.GrowCol) b.colForTest(0);
                View root = b.getWindow().getDecorView();
                assertEquals("التنبيه الأصفر", notice, root.findViewWithTag("coexist") != null);
                View big = b.bigForTest();
                View bal = root.findViewWithTag("entry.rased");
                View bar = findDesc(root, "tab_0");
                assertNotNull(big); assertNotNull(bal); assertNotNull(bar);
                float d = b.getResources().getDisplayMetrics().density;
                int[] bb = box(big), lb = box(bal), tb = box((View) bar.getParent());
                assertTrue("رصيد داخل الشاشة فوق الشريط (" + lb[1] + " > " + tb[0] + ")", lb[1] <= tb[0] + 1);
                assertTrue("القفل تحت الخطوط", bb[0] < lb[0]);
                // آخر خط فوق القفل (ما فيش تراكب)
                View last = findTextView(root, n == 1 ? "z912345678" : "LINE" + (n - 1));
                assertNotNull("الخط الأخير", last);
                assertTrue("الخطوط فوق القفل", box(last)[1] <= bb[0]);
                String info = "خطوط=" + n + " تنبيه=" + notice + " فراغ=" + Math.round(col.lastExtra / d) + "dp تحت=" + Math.round(col.lastGap / d) + "dp قفل=" + Math.round(big.getHeight() / d) + "dp";
                android.util.Log.i("IdaraTest", info);
                if (col.lastExtra > d * 40) {
                    assertTrue("الأزرار ما ترفعتش: " + info, col.lastGap > d * 8);
                    assertTrue("القفل ما كبرش: " + info, big.getHeight() > d * 104 + 2);
                    assertTrue("الفراغ تحت أكبر من حده: " + info, col.lastGap <= d * 72 + 1);
                    // بين رصيد والشريط فيه مسافة الفراغ تحت
                    assertTrue("رصيد لاصق في الشريط: " + info, tb[0] - lb[1] >= col.lastGap * scaleOf(col) - d * 16);
                } else if (col.lastExtra == 0) {
                    assertEquals("بدون فراغ القفل يقعد 104: " + info, Math.round(d * 104), big.getHeight());
                    assertEquals(0, col.lastGap);
                }
            });
        } finally {
            Lines.testSubs = null;
            ins.runOnMainSync(() -> { if (MainActivity.shown != null) MainActivity.shown.finish(); });
            SystemClock.sleep(600);
        }
    }

    @Test(timeout = 60000) public void t40_linesRaisedOneLine() { linesLayout(1, false); }
    @Test(timeout = 60000) public void t41_linesRaisedTwoLinesNotice() { linesLayout(2, true); }
    @Test(timeout = 60000) public void t42_linesRaisedTwoLinesNoNotice() { linesLayout(2, false); }
    @Test(timeout = 60000) public void t43_linesFourLinesNotice() { linesLayout(4, true); }
    @Test(timeout = 60000) public void t44_linesManyLinesStillFits() { linesLayout(8, true); }

    /** المراقبة والأزرار: نفس الشي، الأزرار تحت تترفع شوية لو فيه فراغ، وكل شي داخل الشاشة. */
    @Test(timeout = 90000) public void t45_monitorAndButtonsRaised() {
        MainActivity a = openMain();
        try {
            for (int bar : new int[]{Tabs.MON, Tabs.BUTTONS}) {
                ins.runOnMainSync(() -> findDesc(a.getWindow().getDecorView(), "tab_" + bar).performClick());
                SystemClock.sleep(1200);
                final int in = bar == Tabs.MON ? 3 : 4;
                ins.runOnMainSync(() -> {
                    MainActivity.GrowCol col = (MainActivity.GrowCol) a.colForTest(in);
                    float d = a.getResources().getDisplayMetrics().density;
                    View last = col.getChildAt(col.getChildCount() - 1);
                    int[] lb = box(last), tb = box((View) findDesc(a.getWindow().getDecorView(), "tab_0").getParent());
                    String info = "تبويب " + bar + " فراغ=" + Math.round(col.lastExtra / d) + " تحت=" + Math.round(col.lastGap / d);
                    android.util.Log.i("IdaraTest", info);
                    assertTrue("آخر زر داخل الشاشة: " + info, lb[1] <= tb[0] + 1);
                    if (col.lastExtra > d * 40) assertTrue("ما ترفعش: " + info, col.lastGap > d * 8);
                });
            }
        } finally {
            ins.runOnMainSync(a::finish);
            SystemClock.sleep(600);
        }
    }

    /** «الشبكة» فيها البيانات ونمط الشبكة: الاختيار فوق يبدّل بينهم. */
    @Test(timeout = 90000) public void t02_netTabHasDataAndMode() {
        MainActivity a = openMain();
        try {
            ins.runOnMainSync(() -> findDesc(a.getWindow().getDecorView(), "tab_" + Tabs.NET).performClick());
            SystemClock.sleep(500);
            ins.runOnMainSync(() -> {
                assertEquals(1, a.tab);
                View n2 = findDesc(a.getWindow().getDecorView(), "netseg_2");
                assertNotNull(n2);
                assertEquals(View.VISIBLE, ((View) n2.getParent()).getVisibility());
                n2.performClick();
            });
            SystemClock.sleep(500);
            ins.runOnMainSync(() -> {
                assertEquals(2, a.tab);
                findDesc(a.getWindow().getDecorView(), "tab_" + Tabs.LINES).performClick();
            });
            SystemClock.sleep(400);
            ins.runOnMainSync(() -> {
                assertEquals(0, a.tab);
                assertEquals("اختيار الشبكة يختفي برا الشبكة", View.GONE, ((View) findDesc(a.getWindow().getDecorView(), "netseg_2").getParent()).getVisibility());
                findDesc(a.getWindow().getDecorView(), "tab_" + Tabs.NET).performClick();
            });
            SystemClock.sleep(400);
            ins.runOnMainSync(() -> assertEquals("يرجع لآخر اختيار داخل الشبكة", 2, a.tab));
        } finally {
            ins.runOnMainSync(a::finish);
            SystemClock.sleep(600);
        }
    }

    // ───────────── التعايش مع القدام ─────────────

    @Test public void t10_noOldAppsNoQuestion() {
        Coexist.testInstalled = new HashSet<>();
        assertFalse(Coexist.shouldAsk(ctx));
        assertNull(Coexist.linesWarning(ctx));
        assertNull(Coexist.freezeWarning(ctx));
        assertFalse(Coexist.linesByOld(ctx));
        assertFalse(Coexist.freezeByOld(ctx));
    }

    @Test public void t11_oldAppsInstalledAsksOnceAndWarnsWhenTheirServiceIsOn() {
        Coexist.testInstalled = new HashSet<>(Arrays.asList(Coexist.OLD_ROAM, Coexist.OLD_SUBAT, Coexist.OLD_NAMES));
        assertTrue("أول فتحة تسأل", Coexist.shouldAsk(ctx));
        Coexist.setAsked(ctx);
        assertFalse("تسأل مرة بس", Coexist.shouldAsk(ctx));
        Coexist.testServices = "ly.emad.idara/ly.emad.roam.GuardService";
        assertNull("خدمتهم مطفية: ما فيش تحذير", Coexist.linesWarning(ctx));
        Coexist.testServices = "ly.emad.idara/ly.emad.roam.GuardService:ly.emad.roam/ly.emad.roam.GuardService:ly.emad.subat/ly.emad.subat.Hand";
        assertTrue(Coexist.linesWarning(ctx).contains("أوقفها"));
        assertTrue(Coexist.freezeWarning(ctx).contains("أوقفه"));
        Coexist.setWho(ctx, Coexist.LINES, Coexist.BOTH);
        assertTrue(Coexist.linesWarning(ctx).contains("الاثنين"));
        assertEquals("الأسماء: الاثنين من الأول (ما فيه تعارض)", Coexist.BOTH, Coexist.who(ctx, Coexist.NAMES));
    }

    /** «القديم يخدم الخطوط»: إدارة ما تفتحش الإعدادات ولا تقفل، تفتح حارس القديم، ومراقبتها تطفى. */
    @Test(timeout = 60000) public void t12_linesByOldStepsAside() {
        Coexist.testInstalled = new HashSet<>(Arrays.asList(Coexist.OLD_ROAM));
        Coexist.testOpens = 0;
        MonitorStore.setEnabled(ctx, true);
        Coexist.setWho(ctx, Coexist.LINES, Coexist.OLD);
        assertTrue(Coexist.linesByOld(ctx));
        assertFalse("مراقبة إدارة طفت", MonitorStore.enabled(ctx));
        assertFalse("ما تفتحش صفحة الشرائح", GuardService.openSettingsFrom(ctx));
        GuardService.settingsOverride = new Intent(ctx, FakeSimActivity.class);
        GuardService.self.run("0910000001", GuardService.LOCK, null);
        assertTrue("فتح حارس القديم", waitFor(() -> Coexist.testOpens >= 1, 5000));
        SystemClock.sleep(800);
        assertFalse("إدارة بدت عملية", GuardService.self.busy());
        assertNull("ما صارش قفل", GuardService.lastResult);
        assertTrue("الخط ما تغيّرش", FakeSimActivity.state.get("0910000001") == null || FakeSimActivity.state.get("0910000001"));
        assertTrue(Coexist.linesWarning(ctx).contains("حارس التجوال القديم"));
    }

    /** «القديم ينوّم»: إدارة ما تنوّمش، ومراقبتها ما تشتغلش. */
    @Test(timeout = 60000) public void t13_freezeByOldStepsAside() {
        Coexist.testInstalled = new HashSet<>(Arrays.asList(Coexist.OLD_SUBAT));
        Coexist.markAppsUsed(ctx);
        Coexist.setWho(ctx, Coexist.FREEZE, Coexist.OLD);
        assertNotNull(target);
        String r = ly.emad.subat.Engine.applyForTest(ctx, Arrays.asList(target), true);
        assertTrue(r, r.startsWith("0/0/1/") && r.contains("سُبات القديم"));
        ly.emad.subat.MonitorService.kick(ctx, ly.emad.subat.MonitorService.ACT_START);
        SystemClock.sleep(2500);
        assertFalse("مراقبة سُبات اشتغلت", ly.emad.subat.MonitorService.running);
    }

    /** شاشة «مين يخدم»: كل اختيار ينحفظ، و«كمّل» تقفلها وما تتسألش ثاني. */
    @Test(timeout = 60000) public void t14_coexistScreenSaves() {
        Coexist.testInstalled = new HashSet<>(Arrays.asList(Coexist.OLD_ROAM, Coexist.OLD_SUBAT));
        Instrumentation.ActivityMonitor mon = ins.addMonitor(ly.emad.idara.CoexistActivity.class.getName(), null, false);
        ctx.startActivity(new Intent(ctx, ly.emad.idara.CoexistActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Activity c = ins.waitForMonitorWithTimeout(mon, 10000);
        ins.removeMonitor(mon);
        assertNotNull(c);
        SystemClock.sleep(1000);
        ins.runOnMainSync(() -> {
            View root = c.getWindow().getDecorView();
            assertTrue(hasText(root, "حارس التجوال مثبّت"));
            assertTrue(hasText(root, "منظف الأسماء القديم غير مثبّت"));
            assertNull("ما فيش اختيار لتطبيق مش مثبّت", findDesc(root, Coexist.NAMES + "_" + Coexist.OLD));
            findDesc(root, Coexist.LINES + "_" + Coexist.OLD).performClick();
        });
        SystemClock.sleep(400);
        ins.runOnMainSync(() -> findDesc(c.getWindow().getDecorView(), Coexist.FREEZE + "_" + Coexist.BOTH).performClick());
        SystemClock.sleep(400);
        assertEquals(Coexist.OLD, Coexist.who(ctx, Coexist.LINES));
        assertEquals(Coexist.BOTH, Coexist.who(ctx, Coexist.FREEZE));
        ins.runOnMainSync(() -> findDesc(c.getWindow().getDecorView(), "coexist_done").performClick());
        assertTrue(waitFor(c::isFinishing, 5000));
        assertTrue(Coexist.asked(ctx));
        assertFalse(Coexist.shouldAsk(ctx));
    }

    /** المراقبة وحارس القديم مثبّت: تسأل قبل ما تشغّل (لو مراقبته شغالة يرن مرتين). */
    @Test(timeout = 60000) public void t15_monitorAsksWhenOldRoamInstalled() {
        Coexist.testInstalled = new HashSet<>(Arrays.asList(Coexist.OLD_ROAM));
        Coexist.setAsked(ctx);
        MainActivity a = openMain();
        try {
            ins.runOnMainSync(() -> a.switchTab(3));
            SystemClock.sleep(600);
            ins.runOnMainSync(() -> {
                View root = a.getWindow().getDecorView();
                ViewGroup sw = root.findViewWithTag("mon.switch");
                assertNotNull("مفتاح المراقبة", sw);
                sw.getChildAt(sw.getChildCount() - 1).performClick();
            });
            SystemClock.sleep(1200);
            assertFalse("شغّل من غير ما يسأل", MonitorStore.enabled(ctx));
        } finally {
            shell("input keyevent KEYCODE_BACK");
            SystemClock.sleep(400);
            ins.runOnMainSync(a::finish);
            SystemClock.sleep(600);
        }
    }

    private static View findTextView(View v, String s) {
        if (v instanceof TextView && ((TextView) v).getText().toString().equals(s)) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) { View r = findTextView(g.getChildAt(i), s); if (r != null) return r; }
        }
        return null;
    }

    // ───────────── خدمة وحدة ─────────────

    /** قفل خط وسط دفعة تنويم: الدفعة توقف، القفل يكمل، والدفعة تكمّل وتنوّم الاثنين. */
    @Test(timeout = 150000) public void t20_lockDuringFreezeBatch() throws Exception {
        assertNotNull(target);
        assertNotNull(target2);
        for (String t : new String[]{target, target2}) shell("monkey -p " + t + " -c android.intent.category.LAUNCHER 1");
        SystemClock.sleep(2500);
        shell("input keyevent KEYCODE_HOME");
        SystemClock.sleep(800);
        AtomicReference<String> res = new AtomicReference<>();
        Thread th = new Thread(() -> res.set(ly.emad.subat.Engine.applyForTest(ctx, Arrays.asList(target, target2), true)));
        th.start();
        assertTrue("الدفعة ما بدتش", waitFor(ly.emad.subat.Hand::active, 10000));
        SystemClock.sleep(300);
        GuardService.settingsOverride = new Intent(ctx, FakeSimActivity.class);
        GuardService.lastResult = null;
        GuardService.self.run("0910000001", GuardService.LOCK, null);
        long end = SystemClock.uptimeMillis() + 45000;
        while (GuardService.lastResult == null && SystemClock.uptimeMillis() < end) SystemClock.sleep(200);
        String gt;
        synchronized (GuardService.trail) { List<String> all = new ArrayList<>(GuardService.trail); gt = String.join(" | ", all.subList(0, Math.min(18, all.size()))) + " … " + String.join(" | ", all.subList(Math.max(0, all.size() - 4), all.size())); }
        assertEquals("القفل وسط الدفعة: " + ly.emad.subat.Hand.trace + " ‖ guard: " + gt, "ok:تم قفل الخط", GuardService.lastResult);
        assertFalse(FakeSimActivity.state.get("0910000001"));
        th.join(90000);
        String r = res.get();
        assertNotNull("الدفعة ما كملتش: " + ly.emad.subat.Hand.trace, r);
        String[] p = r.split("/");
        assertEquals("نتيجة " + r + " trace=" + ly.emad.subat.Hand.trace, 2, Integer.parseInt(p[0]) + Integer.parseInt(p[1]));
        assertEquals("نتيجة " + r, "0", p[2]);
        assertFalse(ly.emad.subat.Hand.active());
    }

    /** وقفة طلبت وما جاتش عملية خط: الدفعة ما تقعدش واقفة، تكمّل وحدها. */
    @Test(timeout = 120000) public void t21_pauseWithoutLockExpires() throws Exception {
        assertNotNull(target);
        shell("monkey -p " + target + " -c android.intent.category.LAUNCHER 1");
        SystemClock.sleep(2000);
        shell("input keyevent KEYCODE_HOME");
        SystemClock.sleep(800);
        AtomicReference<String> res = new AtomicReference<>();
        Thread th = new Thread(() -> res.set(ly.emad.subat.Engine.applyForTest(ctx, Arrays.asList(target), true)));
        th.start();
        assertTrue(waitFor(ly.emad.subat.Hand::active, 10000));
        ly.emad.subat.Hand.requestPause();
        assertTrue("ما وقفتش", waitFor(ly.emad.subat.Hand::parked, 3000));
        th.join(60000);
        assertNotNull("قعدت واقفة: " + ly.emad.subat.Hand.trace, res.get());
        assertEquals(res.get(), "0", res.get().split("/")[2]);
    }

    /** الأحداث تقعد مطفية وإدارة فاضية (بطارية)، وتشتغل وقت الدفعة بس. */
    @Test(timeout = 60000) public void t22_eventsOnlyWhileWorking() {
        assertTrue("الأحداث شغالة وهي فاضية", waitFor(() -> !GuardService.self.listening(), 5000));
    }

    // ───────────── إشعار واحد ─────────────

    private static int ongoing() {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        int n = 0;
        for (StatusBarNotification s : nm.getActiveNotifications())
            if ((s.getNotification().flags & Notification.FLAG_ONGOING_EVENT) != 0) n++;
        return n;
    }

    /** المراقبتين شغالين: إشعار واحد بس، ويقعد لين يوقفوا الاثنين. */
    @Test(timeout = 60000) public void t30_oneNotificationForBothMonitors() {
        Coexist.markAppsUsed(ctx);
        MonitorStore.setEnabled(ctx, true);
        MonitorService.start(ctx);
        ly.emad.subat.MonitorService.kick(ctx, ly.emad.subat.MonitorService.ACT_START);
        assertTrue(waitFor(() -> MonitorService.running && ly.emad.subat.MonitorService.running, 10000));
        SystemClock.sleep(1500);
        assertEquals("إشعارين بدل واحد", 1, ongoing());
        ctx.stopService(new Intent(ctx, MonitorService.class));
        assertTrue(waitFor(() -> !MonitorService.running, 5000));
        SystemClock.sleep(1200);
        assertEquals("الإشعار طاح وسُبات مازال يراقب", 1, ongoing());
        ctx.stopService(new Intent(ctx, ly.emad.subat.MonitorService.class));
        assertTrue(waitFor(() -> !ly.emad.subat.MonitorService.running, 5000));
        SystemClock.sleep(1200);
        assertEquals("إشعار يتيم بعد ما وقفوا", 0, ongoing());
    }

    /** مراقبة سُبات ما تشتغلش (حتى بعد إعادة التشغيل) قبل ما تفتح تبويب التطبيقات أول مرة. */
    @Test(timeout = 30000) public void t31_appsMonitorWaitsForFirstOpen() {
        assertFalse(Coexist.appsUsed(ctx));
        ly.emad.subat.MonitorService.kick(ctx, ly.emad.subat.MonitorService.ACT_START);
        SystemClock.sleep(2500);
        assertFalse(ly.emad.subat.MonitorService.running);
    }

    /**
     * الهمزة والنقاط فوق أول سطر ما تنقصش في أي شاشة (خط تجوال أقصر منها، و«يقرأ» كانت تبان «يقرا»):
     * كل Ui.text في الأجزاء الأربعة يرسم النص كامل، والصف الأول من الصورة فاضي.
     */
    @Test(timeout = 60000) public void t47_hamzaNotCutInAnyPart() throws Exception {
        String[] parts = {"ly.emad.roam.Ui", "ly.emad.roam.rased.Ui", "ly.emad.subat.Ui", "ly.emad.munazzif.Ui"};
        List<String> bad = new ArrayList<>();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            try {
                for (String cn : parts) {
                    Class<?> k = Class.forName(cn);
                    java.lang.reflect.Method init = k.getDeclaredMethod("init", Context.class);
                    init.setAccessible(true);
                    init.invoke(null, ctx);
                    for (String fn : new String[]{"bold", "med", "reg"}) {
                        java.lang.reflect.Field f = k.getDeclaredField(fn);
                        f.setAccessible(true);
                        android.graphics.Typeface tf = (android.graphics.Typeface) f.get(null);
                        java.lang.reflect.Method text = k.getDeclaredMethod("text", Context.class, CharSequence.class, float.class, android.graphics.Typeface.class, int.class);
                        text.setAccessible(true);
                        for (float sp : new float[]{12, 20, 30}) {
                            TextView t = (TextView) text.invoke(null, ctx, "يقرأ أإآ ئؤ ثـ", sp, tf, 0xFF000000);
                            t.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                            t.layout(0, 0, t.getMeasuredWidth(), t.getMeasuredHeight());
                            android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(Math.max(1, t.getWidth()), Math.max(1, t.getHeight()), android.graphics.Bitmap.Config.ARGB_8888);
                            t.draw(new android.graphics.Canvas(b));
                            int top = -1;
                            for (int y = 0; y < b.getHeight() && top < 0; y++)
                                for (int x = 0; x < b.getWidth(); x++) if (android.graphics.Color.alpha(b.getPixel(x, y)) > 40) { top = y; break; }
                            if (top <= 0) bad.add(cn + "." + fn + " " + sp + "sp: أعلى حبر في الصف " + top + " من " + b.getHeight());
                        }
                    }
                }
            } catch (Exception e) { bad.add(e.toString()); }
        });
        assertTrue(String.join("\n", bad), bad.isEmpty());
    }

    /**
     * Txt.name مع Ui.text في الأجزاء الأربعة (الخطوط، الرصيد، التطبيقات، الأسماء): في صف من اليمين لليسار
     * (أيقونة، اسم، نسبة) كل اسم يبدا من اليمين جنب الأيقونة: لاتيني، عربي، مخلوط، وطويل برشا.
     */
    @Test(timeout = 60000) public void t48_namesStartAtRightInEveryPart() {
        String[] parts = {"ly.emad.roam.Ui", "ly.emad.roam.rased.Ui", "ly.emad.subat.Ui", "ly.emad.munazzif.Ui"};
        String[] names = {"TikTok", "واتساب", "WhatsApp واتساب", "Samsung Health Monitor Pro Max Edition With A Very Long Name 2026", "Snap!"};
        List<String> bad = new ArrayList<>();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            try {
                for (String cn : parts) {
                    Class<?> k = Class.forName(cn);
                    java.lang.reflect.Method init = k.getDeclaredMethod("init", Context.class);
                    init.setAccessible(true);
                    init.invoke(null, ctx);
                    java.lang.reflect.Field f = k.getDeclaredField("bold");
                    f.setAccessible(true);
                    android.graphics.Typeface tf = (android.graphics.Typeface) f.get(null);
                    java.lang.reflect.Method text = k.getDeclaredMethod("text", Context.class, CharSequence.class, float.class, android.graphics.Typeface.class, int.class);
                    text.setAccessible(true);
                    for (String n : names) {
                        android.widget.LinearLayout row = new android.widget.LinearLayout(ctx);
                        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                        row.addView(new View(ctx), new android.widget.LinearLayout.LayoutParams(100, 100));
                        TextView t = Txt.name((TextView) text.invoke(null, ctx, n, 15f, tf, 0xFF000000));
                        t.setSingleLine(true);
                        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
                        row.addView(t, new android.widget.LinearLayout.LayoutParams(0, -2, 1));
                        row.addView((TextView) text.invoke(null, ctx, "13%", 15f, tf, 0xFF000000));
                        int w = 1000;
                        row.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                        row.layout(0, 0, w, row.getMeasuredHeight());
                        android.text.Layout l = t.getLayout();
                        float edge = t.getWidth() - t.getPaddingRight();
                        if (l.getLineRight(0) < edge - 3) bad.add(cn + " «" + n + "»: يبدا عند " + l.getLineRight(0) + " من " + edge);
                        if (t.getRight() < w - 100 - 2) bad.add(cn + " «" + n + "»: الاسم مش جنب الأيقونة");
                        if (l.getLineLeft(0) < -1) bad.add(cn + " «" + n + "»: يطلع على النسبة");
                        if (n.length() > 40 && l.getEllipsisCount(0) == 0 && t.getPaint().measureText(n) > t.getWidth() - t.getPaddingLeft() - t.getPaddingRight()) bad.add(cn + " «" + n + "»: الطويل ما تقصّش");
                        if (n.equals("Snap!") && !t.getText().toString().equals("Snap!")) bad.add("النص نفسه تبدّل");
                    }
                }
            } catch (Exception e) { bad.add(e.toString()); }
        });
        assertTrue(String.join("\n", bad), bad.isEmpty());
    }
}
