package ly.emad.subat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.FileInputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.function.BooleanSupplier;

/**
 * اختبارات على المحاكي لسُبات 2.0 بلا تصحيح لاسلكي:
 * الموصّل يضغط «فرض الإيقاف» فعلًا ويوقف تطبيقًا حقيقيًا، ويمكّن تطبيقًا معطّلًا، وسجل الاستخدام يُقرأ،
 * والشاشات تفتح بدون انهيار، والتطبيق لا يطلب صلاحية تصحيح.
 * (أوامر shell هنا من أداة الاختبار لتجهيز المحاكي والتحقق فقط، لا من التطبيق.)
 */
@RunWith(AndroidJUnit4.class)
public class DeviceTest {
    static Instrumentation in;
    static Context c;
    static String target;

    static UiAutomation ua() { return in.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES); }

    static String sh(String cmd) {
        try {
            ParcelFileDescriptor pfd = ua().executeShellCommand(cmd);
            StringBuilder b = new StringBuilder();
            try (FileInputStream f = new ParcelFileDescriptor.AutoCloseInputStream(pfd)) {
                byte[] buf = new byte[4096]; int n;
                while ((n = f.read(buf)) > 0) b.append(new String(buf, 0, n));
            }
            return b.toString().trim();
        } catch (Exception e) { return ""; }
    }

    static boolean waitFor(BooleanSupplier ok, long ms) {
        long end = SystemClock.uptimeMillis() + ms;
        while (SystemClock.uptimeMillis() < end) { if (ok.getAsBoolean()) return true; SystemClock.sleep(200); }
        return ok.getAsBoolean();
    }

    @BeforeClass public static void setUp() {
        in = InstrumentationRegistry.getInstrumentation();
        c = in.getTargetContext();
        String p = c.getPackageName();
        sh("settings put global adb_wifi_enabled 0");
        sh("pm grant " + p + " android.permission.POST_NOTIFICATIONS");
        sh("appops set " + p + " GET_USAGE_STATS allow");
        // «إدارة»: الموصّل جزء من خدمة إمكانية الوصول الوحيدة (GuardService)
        sh("settings put secure enabled_accessibility_services " + p + "/" + ly.emad.roam.GuardService.class.getName());
        ly.emad.idara.Coexist.markAppsUsed(c);
        sh("settings put secure accessibility_enabled 1");
        sh("input keyevent KEYCODE_WAKEUP");
        sh("wm dismiss-keyguard");
        sh("settings put system screen_off_timeout 1800000");
        // المحاكي ساعات يرجّع شاشة القفل وسط الجولة (فتعلق فتحة الشاشات وتقول «الشاشة مقفولة»): نشيلوها خالص
        sh("locksettings set-disabled true");
        sh("svc power stayon true");
        waitFor(Hand::on, 20_000);
        PackageManager pm = c.getPackageManager();
        for (String t : new String[]{"com.android.contacts", "com.android.deskclock", "com.android.dialer", "com.android.camera2", "com.android.calendar"}) {
            if (pm.getLaunchIntentForPackage(t) != null) { target = t; break; }
        }
    }

    /** قبل كل تجربة: الشاشة شاعلة ومفتوحة. */
    @org.junit.Before public void awake() {
        sh("input keyevent KEYCODE_WAKEUP");
        sh("wm dismiss-keyguard");
    }

    static String pid(String pkg) { return sh("pidof " + pkg); }

    /** التنويم والتقدير ما يلمسوش التصحيح اللاسلكي؛ صلاحيته موجودة للقياس الدقيق بس، وهو مطفي من الأول. */
    /** تجربة وحدة ما تعلقش الجولة كاملة: بعد 4 دقايق تفشل وتورّي وين وقفت. */
    @org.junit.Rule public org.junit.rules.Timeout perTest = org.junit.rules.Timeout.builder()
            .withTimeout(240, java.util.concurrent.TimeUnit.SECONDS).withLookingForStuckThread(true).build();

    @Test public void wirelessDebuggingOnlyForPreciseMeasure() throws Exception {
        PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), PackageManager.GET_PERMISSIONS);
        String[] req = pi.requestedPermissions == null ? new String[0] : pi.requestedPermissions;
        assertTrue(Arrays.asList(req).contains("android.permission.WRITE_SECURE_SETTINGS"));
        assertFalse("القياس الدقيق لازم يكون مطفي من الأول", Engine.flag(c, DrainActivity.PRECISE_ON, false));
        try (ActivityScenario<DrainActivity> s = ActivityScenario.launch(DrainActivity.class)) { SystemClock.sleep(3000); }
        assertEquals("0", sh("settings get global adb_wifi_enabled"));
    }

    /** شاشة «الأكثر استنزاف»: ثلاث تبويبات، والنسب كلها مع بعض 100%، وكل تبويب مرتّب من الأعلى. */
    @Test public void drainScreenThreeTabsInPercent() {
        try (ActivityScenario<DrainActivity> s = ActivityScenario.launch(DrainActivity.class)) {
            assertTrue("ما طلعش التقدير", waitFor(() -> DrainActivity.live != null && DrainActivity.live.shown() != null, 20_000));
            Drain.Result r = DrainActivity.live.shown();
            assertFalse("ما فيش ولا بند", r.rows.isEmpty());
            double sum = 0;
            for (Drain.Row x : r.rows) sum += x.pct;
            assertEquals(100, sum, 0.5);
            boolean screen = false;
            for (Drain.Row x : r.rows) if (x.key.equals("screen")) { screen = true; assertEquals(Drain.SYS, x.tab); }
            assertTrue("الشاشة مش في خدمات النظام", screen);
            for (int t = 0; t < 3; t++) {
                final int k = t;
                in.runOnMainSync(() -> DrainActivity.live.setTab(k));
                SystemClock.sleep(500);
                java.util.List<Drain.Row> l = r.tab(t);
                for (int i = 1; i < l.size(); i++) assertTrue(l.get(i - 1).pct >= l.get(i).pct);
            }
        }
    }

    /**
     * «الأكثر استنزافًا»: كل اسم يبدا من اليمين جنب أيقونته مهما كانت حروفه (كان «13%TikTok» لاصق في النسبة يسار):
     * لاتيني، عربي، مخلوط، وطويل برشا (يتقص بنقاط وما يغطيش النسبة).
     */
    @Test public void drainNamesStartAtRightWhateverTheirLetters() {
        String[] names = {"TikTok", "واتساب", "WhatsApp واتساب", "Samsung Health Monitor Pro Max Edition With A Very Long Name 2026"};
        Drain.Result r = new Drain.Result();
        double m = 40;
        for (String n : names) { r.rows.add(new Drain.Row("test." + n.hashCode(), n, 0, m, (int) m + " mAh")); m /= 2; }
        DrainActivity.testResult = Drain.finish(r);
        try (ActivityScenario<DrainActivity> s = ActivityScenario.launch(DrainActivity.class)) {
            assertTrue(waitFor(() -> DrainActivity.live != null, 10_000));
            in.runOnMainSync(() -> DrainActivity.live.setTab(0));
            SystemClock.sleep(800);
            java.util.List<String> bad = new java.util.ArrayList<>();
            in.runOnMainSync(() -> {
                android.view.View root = DrainActivity.live.getWindow().getDecorView();
                for (String n : names) {
                    java.util.ArrayList<android.view.View> found = new java.util.ArrayList<>();
                    root.findViewsWithText(found, n, android.view.View.FIND_VIEWS_WITH_TEXT);
                    android.widget.TextView t = null;
                    for (android.view.View v : found) if (v instanceof android.widget.TextView && ((android.widget.TextView) v).getText().toString().equals(n)) t = (android.widget.TextView) v;
                    if (t == null) { bad.add("ما لقيتش «" + n + "»"); continue; }
                    android.text.Layout l = t.getLayout();
                    float right = l.getLineRight(0), left = l.getLineLeft(0);
                    float edge = t.getWidth() - t.getPaddingRight();
                    if (right < edge - 3) bad.add("«" + n + "» ما يبداش من اليمين: " + right + " من " + edge);
                    // النسبة على يسار الاسم: ما يلمسهاش
                    if (left < -1) bad.add("«" + n + "» طالع برّا مساحته يسار: " + left);
                    int[] at = new int[2]; t.getLocationOnScreen(at);
                    if (at[0] + t.getWidth() < root.getWidth() / 2) bad.add("«" + n + "» في النص اليسار من الشاشة");
                    if (n.length() > 40 && l.getEllipsisCount(0) == 0 && l.getLineWidth(0) > edge) bad.add("الاسم الطويل ما تقصّش");
                }
            });
            assertTrue(String.join("\n", bad), bad.isEmpty());
        } finally {
            DrainActivity.testResult = null;
        }
    }

    static Precise.Link shellLink() {
        return new Precise.Link() {
            @Override public void open(Context cc) { }
            @Override public String run(String cmd) { return sh("dumpsys batterystats --charged"); }
            @Override public void close() { }
        };
    }

    /** «قياس دقيق»: خيارات المطور مطفية، يشعّلها مع التصحيح قبل القراءة ويطفيهم الاثنين فور ما تطلع، ويقرأ أرقام أندرويد الحقيقية. */
    @Test public void preciseTurnsDevOptionsAndWirelessOnOnlyWhileReading() {
        String p = c.getPackageName();
        sh("pm grant " + p + " android.permission.WRITE_SECURE_SETTINGS");
        sh("settings put global adb_wifi_enabled 0");
        sh("settings put global development_settings_enabled 0");
        sh("dumpsys battery unplug");
        long end = SystemClock.uptimeMillis() + 4000;
        double x = 0;
        while (SystemClock.uptimeMillis() < end) x += Math.sqrt(x + 1);
        Drain.Result r = null;
        String err = "";
        try { r = Precise.measure(c, shellLink()); } catch (Exception e) { err = String.valueOf(e.getMessage()); }
        finally { sh("dumpsys battery reset"); }
        assertEquals("ترتيب الخطوات: " + Precise.trace, Arrays.asList("dev_on", "on", "read", "off", "dev_off"), Precise.trace);
        assertEquals("ما طفاش التصحيح اللاسلكي", "0", sh("settings get global adb_wifi_enabled"));
        assertEquals("ما طفاش خيارات المطور", "0", sh("settings get global development_settings_enabled"));
        assertTrue("الإذن ضاع بعد ما طفّى خيارات المطور", Adb.canToggle(c));
        assertFalse(Engine.prefs(c).getBoolean("we_dev", false));
        if (r != null) {
            double sum = 0;
            for (Drain.Row y : r.rows) sum += y.pct;
            assertEquals(100, sum, 0.5);
            assertTrue(r.precise);
            assertTrue("وقت القياس ما تسجلش", System.currentTimeMillis() - Precise.at(c) < 60_000);
        } else assertTrue("خطأ غير متوقع: " + err, err.contains("أرقام بطارية"));
        assertTrue(x > 0);
    }

    /** لو إنت شعّلت خيارات المطور بروحك: سُبات ما يطفيهاش بعد القياس. */
    @Test public void preciseLeavesDevOptionsTheUserTurnedOn() {
        sh("pm grant " + c.getPackageName() + " android.permission.WRITE_SECURE_SETTINGS");
        sh("settings put global adb_wifi_enabled 0");
        sh("settings put global development_settings_enabled 1");
        try { Precise.measure(c, shellLink()); } catch (Exception ignored) { }
        assertEquals("ترتيب الخطوات: " + Precise.trace, Arrays.asList("on", "read", "off"), Precise.trace);
        assertEquals("طفّى خيارات المطور اللي شعّلتها إنت", "1", sh("settings get global development_settings_enabled"));
        assertEquals("0", sh("settings get global adb_wifi_enabled"));
        sh("settings put global development_settings_enabled 0");
    }

    /** انقطع القياس (انقفل سُبات أو طفى الجوال) وخيارات المطور قعدت مشغّلة: أول ما يرجع يطفيها. */
    @Test public void cleanupAfterInterruptedMeasure() {
        sh("pm grant " + c.getPackageName() + " android.permission.WRITE_SECURE_SETTINGS");
        sh("settings put global development_settings_enabled 1");
        Engine.prefs(c).edit().putBoolean("we_dev", true).putBoolean("we_wifi", true).commit();
        Precise.cleanup(c);
        assertEquals("0", sh("settings get global development_settings_enabled"));
        assertEquals("0", sh("settings get global adb_wifi_enabled"));
        assertFalse(Engine.prefs(c).getBoolean("we_dev", false));
        // ومن غير علامة: ما يلمسش اللي شعّلته إنت
        sh("settings put global development_settings_enabled 1");
        Precise.cleanup(c);
        assertEquals("1", sh("settings get global development_settings_enabled"));
        sh("settings put global development_settings_enabled 0");
    }

    // ───────────── «صحة البطارية» ─────────────
    static void battery(String k, Object v) { sh("dumpsys battery set " + k + " " + v); SystemClock.sleep(700); }

    static Health.Session session() { return Health.Session.load(Battery.prefs(c).getString("session", null)); }

    /** ينتظر لين سُبات يستلم القراءة (أندرويد يدمج رسائل البطارية لو جات ورا بعض بسرعة). */
    static void until(String why, BooleanSupplier ok) { assertTrue("ما وصلتش قراءة البطارية: " + why, waitFor(ok, 10_000)); }

    /** شحنة حقيقية (من الشاحن) من نسبة لنسبة، خطوة خطوة وكل خطوة نتأكد إنها وصلت. */
    static void fakeCharge(int from, int to, long uahFrom, long uahTo, int temp) {
        battery("ac", 0); battery("usb", 0); battery("wireless", 0);
        until("مفصول", () -> session() == null);
        battery("counter", uahFrom); battery("temp", 300); battery("level", from);
        battery("ac", 1);
        until("بداية الشحن", () -> { Health.Session x = session(); return x != null && x.startLevel == from && x.endUah == uahFrom; });
        int mid = (from + to) / 2;
        long midU = (uahFrom + uahTo) / 2;
        // أندرويد 16 يبعت رسالة البطارية مع تغيّر النسبة بس، فالعدّاد والحرارة نحطوهم قبل النسبة (زي الجوال الحقيقي)
        battery("counter", midU); battery("temp", temp); battery("level", mid);
        until("نص الشحن", () -> { Health.Session x = session(); return x != null && x.endUah == midU && x.maxTemp >= temp; });
        battery("counter", uahTo); battery("temp", 300); battery("level", to);
        until("آخر الشحن", () -> { Health.Session x = session(); return x != null && x.endLevel == to && x.endUah == uahTo; });
        battery("ac", 0);
        until("نهاية الشحنة", () -> session() == null);
    }

    @Test public void healthLearnsFromChargeAndIgnoresBadOnes() {
        MonitorService.kick(c, MonitorService.ACT_START);
        Battery.reset(c);
        SystemClock.sleep(2000);
        try {
            // سعة البطارية الأصلية في المحاكي تختلف عن الجوال؛ نبني شحنة صحتها 94% من سعته هو
            int design = Battery.design(c);
            double cap = design > 0 ? design * 0.94 : 4700;
            long uah0 = Math.round(cap * 1000 * 0.30), uah1 = Math.round(cap * 1000 * 0.85);
            fakeCharge(30, 85, uah0, uah1, 320);
            java.util.List<Double> h = Health.parseList(Battery.prefs(c).getString("history", ""));
            assertEquals("ما تعلّمش من الشحنة (السعة الأصلية " + design + "): " + Battery.prefs(c).getString("last_note", ""), 1, h.size());
            assertEquals(cap, h.get(0), cap * 0.01);
            // قصيرة: ما تنحسبش
            fakeCharge(60, 75, Math.round(cap * 600), Math.round(cap * 750), 300);
            assertTrue(Battery.prefs(c).getString("last_note", "").contains("أقل"));
            // سخونة: ما تنحسبش
            fakeCharge(20, 90, Math.round(cap * 200), Math.round(cap * 900), 460);
            assertTrue(Battery.prefs(c).getString("last_note", "").contains("ساخنة"));
            assertEquals(1, Health.parseList(Battery.prefs(c).getString("history", "")).size());
            Battery.Reading r = Battery.read(c);
            if (Battery.systemSoh(c) < 0 && Battery.prefs(c).getInt("samsung_soh", -1) < 0) {
                assertTrue("المصدر: " + r.source, r.source.startsWith("تقدير"));
                assertEquals(cap, r.capMah, cap * 0.01);
                if (design > 0) assertEquals(94, r.pct);
            }
            Battery.reset(c);
            assertEquals(0, Health.parseList(Battery.prefs(c).getString("history", "")).size());
        } finally { sh("dumpsys battery reset"); }
    }

    @Test public void healthScreenShowsReadingWithButtonsLow() {
        try (ActivityScenario<HealthActivity> s = ActivityScenario.launch(HealthActivity.class)) {
            assertTrue(waitFor(() -> HealthActivity.live != null && HealthActivity.live.shown != null, 15_000));
            Battery.Reading r = HealthActivity.live.shown;
            assertTrue(r.temp > 0);
            SystemClock.sleep(800);
        }
    }

    /** الفحص العميق بعد الربط: ياخذ إذن قراءة البطارية مرة، ويطفي خيارات المطور والتصحيح بعده. */
    @Test public void healthDeepCheckGrantsPermissionThenTurnsOff() {
        String p = c.getPackageName();
        sh("pm grant " + p + " android.permission.WRITE_SECURE_SETTINGS");
        sh("pm revoke " + p + " android.permission.BATTERY_STATS");
        sh("settings put global adb_wifi_enabled 0");
        sh("settings put global development_settings_enabled 0");
        Precise.Link link = new Precise.Link() {
            @Override public void open(Context cc) { }
            @Override public String run(String cmd) { return cmd.equals("true") ? "" : sh(cmd); }
            @Override public void close() { }
        };
        try { Battery.deep(c, link); } catch (Exception e) { throw new AssertionError(e); }
        assertEquals("ترتيب الخطوات: " + Precise.trace, Arrays.asList("dev_on", "on", "read", "off", "dev_off"), Precise.trace);
        assertTrue("إذن قراءة البطارية ما انعطاش", Battery.statsGranted(c));
        assertEquals("0", sh("settings get global development_settings_enabled"));
        assertEquals("0", sh("settings get global adb_wifi_enabled"));
        Battery.systemSoh(c); // ما يطيحش حتى لو المحاكي ما يعطيش الرقم
    }

    @Test public void handForceStopsRealApp() {
        assertTrue("لم يتصل الموصّل", Hand.on());
        assertNotNull("ما فيش تطبيق نظام نجرب عليه", target);
        sh("monkey -p " + target + " -c android.intent.category.LAUNCHER 1");
        assertTrue("التطبيق ما اشتغلش", waitFor(() -> !pid(target).isEmpty(), 15_000));
        SystemClock.sleep(1500);
        sh("input keyevent KEYCODE_HOME");
        SystemClock.sleep(800);

        Hand.Out o = Engine.apply(c, Collections.singletonList(target), true, false, false);
        assertEquals("نتيجة: " + o.err, 1, o.done + o.already);
        assertEquals("نتيجة: " + o.err, 0, o.failed);
        assertTrue("ما توقفش فعليًا: " + target + " done=" + o.done + " already=" + o.already + " pid=" + pid(target)
                + " trace=" + Hand.trace, waitFor(() -> pid(target).isEmpty(), 5_000));

        // مرة ثانية: الزر معطّل لأنه موقوف أصلًا
        Hand.Out o2 = Engine.apply(c, Collections.singletonList(target), true, false, false);
        assertEquals("نتيجة: " + o2.err, 0, o2.failed);
        assertTrue(o2.ok.contains(target));
        assertEquals("لمس التصحيح اللاسلكي", "0", sh("settings get global adb_wifi_enabled"));
    }

    @Test public void handEnablesLegacyFrozenApp() {
        assertTrue("لم يتصل الموصّل", Hand.on());
        assertNotNull(target);
        try {
            sh("pm disable-user --user 0 " + target);
            assertTrue(waitFor(() -> sh("pm list packages -d").contains("package:" + target), 5_000));
            Hand.Out o = Engine.apply(c, Collections.singletonList(target), false, false, false);
            assertEquals("نتيجة: " + o.err, 0, o.failed);
            assertFalse("ما تمكّنش", sh("pm list packages -d").contains("package:" + target));
        } finally {
            sh("pm enable --user 0 " + target);
        }
    }

    @Test public void usageLogReadsWithoutAdb() {
        assertTrue(Engine.usageAccess(c));
        long t0 = System.currentTimeMillis();
        MonitorService.kick(c, MonitorService.ACT_START);
        SystemClock.sleep(4000);
        long now = System.currentTimeMillis();
        Meter.Result r = Engine.usage(c, t0 - 60_000, now);
        assertNotNull(r);
        assertTrue("ما انقراش تشغيل الخدمة من سجل الاستخدام: " + r.apps.keySet(), r.get(c.getPackageName()).starts >= 1
                || r.get(c.getPackageName()).bgMs() > 0 || r.get(c.getPackageName()).fgMs > 0);
    }

    @Test public void screensOpenWithoutCrash() {
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) { SystemClock.sleep(3000); }
        try (ActivityScenario<MonitorActivity> s = ActivityScenario.launch(MonitorActivity.class)) { SystemClock.sleep(2500); }
        try (ActivityScenario<SettingsActivity> s = ActivityScenario.launch(SettingsActivity.class)) { SystemClock.sleep(1500); }
        assertTrue(true);
    }

    @Test public void shortcutSleepsSelectedApps() {
        assertNotNull(target);
        sh("monkey -p " + target + " -c android.intent.category.LAUNCHER 1");
        assertTrue(waitFor(() -> !pid(target).isEmpty(), 15_000));
        sh("input keyevent KEYCODE_HOME");
        SystemClock.sleep(800);
        Engine.setSelected(c, Collections.singleton(target));
        c.startActivity(new Intent(QuickActivity.FREEZE).setClass(c, QuickActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        assertTrue("الاختصار ما نوّمش التطبيق: " + target + " pid=" + pid(target) + " نتيجة=" + QuickActivity.last + " trace=" + Hand.trace,
                waitFor(() -> pid(target).isEmpty(), 20_000));
        Engine.setSelected(c, Collections.emptySet());
    }
}
