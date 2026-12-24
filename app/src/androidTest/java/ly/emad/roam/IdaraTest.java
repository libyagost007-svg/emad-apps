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
        long end = SystemClock.uptimeMillis() + 30000;
        while (GuardService.self == null && SystemClock.uptimeMillis() < end) SystemClock.sleep(200);
        assertNotNull("خدمة إدارة ما اشتغلتش", GuardService.self);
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
        assertTrue(Coexist.linesWarning(ctx).contains("طفيها"));
        assertTrue(Coexist.freezeWarning(ctx).contains("طفيه"));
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
            assertTrue(hasText(root, "منظف الأسماء القديم مش مثبّت"));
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
        assertEquals("القفل وسط الدفعة: " + ly.emad.subat.Hand.trace, "ok:تم قفل الخط", GuardService.lastResult);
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
}
