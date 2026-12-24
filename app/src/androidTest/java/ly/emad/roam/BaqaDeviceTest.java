package ly.emad.roam;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.app.NotificationManager;
import android.app.UiAutomation;
import android.app.job.JobScheduler;
import android.content.Context;
import android.content.Intent;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.View;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

/**
 * «باقتي» 1.27 على المحاكي: التبويب، الشاشات، التنبيه، الجدولة، والحالات الـ11.
 * المحاكي ما فيهش صرف حقيقي على خطوط، فالأرقام من مصدر وهمي (BaqaStats.fake)،
 * واختبار واحد يكلم NetworkStatsManager الحقيقي بإذن «الوصول للاستخدام» الحقيقي.
 */
@RunWith(AndroidJUnit4.class)
public class BaqaDeviceTest {
    private static Instrumentation ins;
    private static UiAutomation ui;
    private static Context ctx;
    static final long H = 3_600_000L, MB = BaqaLogic.MB, GB = BaqaLogic.GB;

    @BeforeClass public static void setup() {
        ins = InstrumentationRegistry.getInstrumentation();
        ui = ins.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        ctx = ins.getTargetContext();
        shell("pm grant ly.emad.idara android.permission.READ_PHONE_STATE");
        shell("pm grant ly.emad.idara android.permission.READ_PHONE_NUMBERS");
        shell("pm grant ly.emad.idara android.permission.POST_NOTIFICATIONS");
        shell("settings put global hide_error_dialogs 1");
        // ثلاث تطبيقات حقيقية بأيقونات (أرقام uid من المحاكي نفسه)، أولهم حارس
        android.content.pm.PackageManager pm = ctx.getPackageManager();
        List<Integer> u = new ArrayList<>();
        u.add(android.os.Process.myUid());
        for (android.content.pm.ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            int uid = r.activityInfo.applicationInfo.uid;
            String[] pk = pm.getPackagesForUid(uid);
            if (uid >= 10000 && pk != null && pk.length == 1 && !u.contains(uid)) u.add(uid);
            if (u.size() >= 4) break;
        }
        assertTrue("ما لقيتش تطبيقات كفاية في المحاكي: " + u, u.size() >= 3);
        U1 = u.get(1); U2 = u.get(0); U3 = u.get(2);
        android.util.Log.i("RoamTest", "BAQA uids " + u);
    }

    static int U1, U2, U3;

    static String shell(String cmd) {
        try (ParcelFileDescriptor pfd = ui.executeShellCommand(cmd);
             FileInputStream in = new FileInputStream(pfd.getFileDescriptor())) {
            byte[] b = new byte[4096];
            StringBuilder sb = new StringBuilder();
            int n;
            while ((n = in.read(b)) > 0) sb.append(new String(b, 0, n));
            return sb.toString();
        } catch (Exception e) { return ""; }
    }

    // ===== مصدر وهمي: صرف بأوقاته =====

    static final class Ev { final long at; final int uid, type; final long bytes; final boolean roam;
        Ev(long at, int uid, int type, long bytes, boolean roam) { this.at = at; this.uid = uid; this.type = type; this.bytes = bytes; this.roam = roam; } }

    static final class Fake implements BaqaStats.Source {
        final List<Ev> ev = new ArrayList<>();
        long hiddenOther;   // صرف تطبيقات مستخدم ثاني: في مجموع الجهاز بس
        Fake add(long at, int uid, int type, long bytes, boolean roam) { ev.add(new Ev(at, uid, type, bytes, roam)); return this; }
        @Override public long device(int type, long from, long to) {
            long s = 0;
            for (Ev e : ev) if (e.type == type && e.at >= from && e.at < to) s += e.bytes;
            if (type == BaqaStats.MOBILE && hiddenOther > 0 && from <= now0 && now0 < to) s += hiddenOther;
            return s;
        }
        @Override public Map<Integer, BaqaStats.Use> apps(int type, long from, long to) {
            Map<Integer, BaqaStats.Use> m = new HashMap<>();
            for (Ev e : ev) if (e.type == type && e.at >= from && e.at < to) {
                BaqaStats.Use u = m.get(e.uid);
                if (u == null) { u = new BaqaStats.Use(); m.put(e.uid, u); }
                u.bytes += e.bytes; if (e.roam) u.roam += e.bytes;
            }
            return m;
        }
    }

    static long now0;
    static int myUid;

    @Before public void reset() {
        shell("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS");
        BaqaStore.reset(ctx);
        ctx.getSharedPreferences("roam", Context.MODE_PRIVATE).edit().clear().commit();
        ctx.getSharedPreferences("rased", Context.MODE_PRIVATE).edit().clear().commit();
        BaqaStats.fake = null; BaqaStats.fakeAccess = true; BaqaStats.testDataSub = null;
        Lines.testSubs = null;
        MainActivity.lastBaqa = null;
        BaqaCheck.lastText = null;
        ctx.getSystemService(NotificationManager.class).cancelAll();
        ctx.getSystemService(JobScheduler.class).cancel(BaqaCheck.JOB_ID);
        now0 = System.currentTimeMillis();
        myUid = android.os.Process.myUid();
    }

    @After public void clean() {
        BaqaStats.fake = null; BaqaStats.fakeAccess = true; BaqaStats.testDataSub = null;
        Lines.testSubs = null;
        if (MainActivity.shown != null) { final MainActivity a = MainActivity.shown; ins.runOnMainSync(a::finish); }
        SystemClock.sleep(500);
    }

    /** ستة خطوط زي جواله. الخط 2 يحمل البيانات. */
    static void sixLines() {
        Lines.testSubs = Arrays.asList(
                new Lines.TestSub("MADAR", 1, true, true), new Lines.TestSub("z900000002", 2, true, true),
                new Lines.TestSub("0916595174", 3, true, true), new Lines.TestSub("Orange", 4, false, false),
                new Lines.TestSub("Libyana", 5, false, false), new Lines.TestSub("eSIM.tunis", 6, false, false));
        BaqaStats.testDataSub = 2;
    }

    static long dayStart() { return BaqaLogic.dayStart(now0, TimeZone.getDefault()); }

    /** اليوم: الخط 3 حمل البيانات لين ساعة، ومن بعدها الخط 2. */
    static Fake todayFake() {
        long d = dayStart();
        long early = Math.max(d + 1000, now0 - 3 * H);
        long split = early + (now0 - early) / 3;
        BaqaStore.mark(ctx, 3, "0916595174", d);
        BaqaStore.mark(ctx, 2, "z900000002", split);
        Fake f = new Fake();
        f.add(early + 10, U1, BaqaStats.MOBILE, 190 * MB, false);              // على الخط 3
        f.add(split + 10, U2, BaqaStats.MOBILE, 640 * MB, true);               // على الخط 2، تجوال
        f.add(split + 20, U3, BaqaStats.MOBILE, 210 * MB, false);
        f.add(split + 30, 1000, BaqaStats.MOBILE, 60 * MB, false);                // النظام
        f.add(split + 40, BaqaStats.UID_TETHERING, BaqaStats.MOBILE, 50 * MB, false);
        f.add(split + 50, BaqaStats.UID_REMOVED, BaqaStats.MOBILE, 10 * MB, false);
        f.add(split + 60, U1, BaqaStats.WIFI, 3 * GB, false);
        return f;
    }

    static MainActivity openData() {
        MainActivity.shown = null;
        MainActivity.lastBaqa = null;
        ctx.startActivity(new Intent(ctx, MainActivity.class).putExtra("tab", 1)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        long end = SystemClock.uptimeMillis() + 15000;
        while (MainActivity.shown == null && SystemClock.uptimeMillis() < end) SystemClock.sleep(100);
        assertNotNull("الشاشة ما فتحتش", MainActivity.shown);
        SystemClock.sleep(1200);
        return MainActivity.shown;
    }

    static void waitBaqa() {
        long end = SystemClock.uptimeMillis() + 15000;
        while (MainActivity.lastBaqa == null && SystemClock.uptimeMillis() < end) SystemClock.sleep(100);
        assertNotNull("الأرقام ما طلعتش", MainActivity.lastBaqa);
        SystemClock.sleep(500);
    }

    static View tag(MainActivity a, String t) {
        final View[] v = new View[1];
        ins.runOnMainSync(() -> v[0] = a.getWindow().getDecorView().findViewWithTag(t));
        return v[0];
    }

    static String text(View v) {
        final String[] s = new String[1];
        ins.runOnMainSync(() -> s[0] = ((TextView) v).getText().toString());
        return s[0];
    }

    static void click(View v) { ins.runOnMainSync(v::performClick); SystemClock.sleep(600); }

    /** كامل في الشاشة بدون سكرول (نجمعوا على الخيط الرئيسي، ونتأكدوا برا باش الفشل يطلع فشل مش انهيار). */
    static void assertFits(MainActivity a) {
        final List<String> bad = new ArrayList<>();
        ins.runOnMainSync(() -> {
            List<View> fits = new ArrayList<>();
            collect(a.getWindow().getDecorView(), MainActivity.FitFrame.class, fits);
            for (View f : fits) {
                if (f.getVisibility() != View.VISIBLE) continue;
                View ch = ((android.view.ViewGroup) f).getChildAt(0);
                android.util.Log.i("RoamTest", "BAQA fit content " + ch.getHeight() + " frame " + f.getHeight() + " scale " + ch.getScaleY());
                if (ch.getHeight() * ch.getScaleY() > f.getHeight() + 2) bad.add("أطول من الشاشة");
                if (ch.getScaleY() < 0.6f) bad.add("صغر برشا " + ch.getScaleY());
            }
            List<View> sv = new ArrayList<>();
            collect(a.getWindow().getDecorView(), android.widget.ScrollView.class, sv);
            if (!sv.isEmpty()) bad.add("فيه سكرول في التبويب");
        });
        assertTrue(bad.toString(), bad.isEmpty());
    }

    static void collect(View v, Class<?> k, List<View> out) {
        if (k.isInstance(v)) out.add(v);
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), k, out);
        }
    }

    static int[] onScreen(View v) { int[] p = new int[2]; ins.runOnMainSync(() -> v.getLocationOnScreen(p)); return p; }

    // ===== التبويب =====

    @Test(timeout = 90000) public void b01_tabShowsPerLineAppsAndWifi_noScroll_controlsLow() {
        sixLines();
        BaqaStats.fake = todayFake();
        MainActivity a = openData();
        assertEquals("التنبيه يفتح على «البيانات»", 1, a.tab);
        waitBaqa();
        BaqaUi.Data d = MainActivity.lastBaqa;
        assertEquals(0, d.period);
        assertEquals(190 * MB + 640 * MB + 210 * MB + 60 * MB + 50 * MB + 10 * MB, d.total);
        assertEquals(3 * GB, d.wifi);
        Map<Integer, Long> per = new HashMap<>();
        for (BaqaUi.LineRow r : d.lines) per.put(r.sub, r.used);
        assertEquals("الخط 3 حمل الصبح بس", 190 * MB, (long) per.get(3));
        assertEquals(970 * MB, (long) per.get(2));
        assertEquals("خط البيانات توا أول سطر", 2, d.lines.get(0).sub);
        assertEquals("يحمل البيانات الآن", d.lines.get(0).sub2);
        assertNotNull(tag(a, "baqa.banner"));
        assertNotNull(tag(a, "baqa.top"));
        assertEquals(4, d.top.size());
        assertEquals(U2, d.top.get(0).uid);
        assertNotNull("اسم التطبيق", d.top.get(0).name);
        assertEquals("تطبيق عادي مش «النظام»", 0, d.top.get(0).kind);
        assertEquals("3.00 جيجا", text(tag(a, "baqa.wifi")));
        // البيانات فوق، والأزرار تحت
        int bannerY = onScreen(tag(a, "baqa.banner"))[1], limY = onScreen(tag(a, "baqa.limits"))[1], chipY = onScreen(tag(a, "data.chip.MADAR"))[1];
        assertTrue(limY > bannerY);
        assertTrue("أزرار خط البيانات في الآخر", chipY > limY);
        assertTrue("الأزرار في النص اللوطاني من الشاشة", limY > a.getWindow().getDecorView().getHeight() / 2);
        assertFits(a);
    }

    @Test(timeout = 90000) public void b02_periodWeekAndMonth() {
        sixLines();
        Fake f = todayFake();
        long d = dayStart();
        f.add(d - 3 * BaqaLogic.DAY, U2, BaqaStats.MOBILE, GB, false);        // قبل 3 أيام
        BaqaStore.mark(ctx, 3, "0916595174", d - 10 * BaqaLogic.DAY);
        BaqaStats.fake = f;
        MainActivity a = openData();
        waitBaqa();
        MainActivity.lastBaqa = null;
        click(tag(a, "seg.الأسبوع"));
        waitBaqa();
        assertEquals(1, MainActivity.lastBaqa.period);
        assertTrue(MainActivity.lastBaqa.total >= GB + 1160 * MB);
        assertEquals(1, BaqaStore.period(ctx));
        assertFits(a);
    }

    // ===== الحالة 5: الإذن مطفي =====

    @Test(timeout = 90000) public void b05_noUsageAccessShowsOneStepAndTotalOnly() {
        sixLines();
        BaqaStats.fake = todayFake();
        BaqaStats.fakeAccess = false;
        MainActivity a = openData();
        SystemClock.sleep(800);
        assertNotNull("كرت الإذن", tag(a, "baqa.perm"));
        assertNotNull("زر يفتح الإذن", tag(a, "baqa.grant"));
        assertNull("ما فيش تفصيل تطبيقات", tag(a, "baqa.top"));
        assertNotNull("أزرار خط البيانات باقية", tag(a, "data.chip.MADAR"));
        assertFits(a);
    }

    /** NetworkStatsManager الحقيقي بإذن «الوصول للاستخدام» الحقيقي (من غير مصدر وهمي). */
    @Test(timeout = 90000) public void b06_realUsageAccessAndRealQueries() {
        shell("appops set ly.emad.idara GET_USAGE_STATS deny");
        SystemClock.sleep(300);
        assertFalse(BaqaStats.hasAccess(ctx));
        shell("appops set ly.emad.idara GET_USAGE_STATS allow");
        SystemClock.sleep(300);
        assertTrue("الإذن الحقيقي ما وصلش", BaqaStats.hasAccess(ctx));
        BaqaStats.Real r = new BaqaStats.Real(ctx);
        long from = now0 - 30 * BaqaLogic.DAY;
        long mob = r.device(BaqaStats.MOBILE, from, now0), wifi = r.device(BaqaStats.WIFI, from, now0);
        assertTrue("صرف الجهاز (بيانات) رجع خطأ", mob >= 0);
        assertTrue("صرف الجهاز (واي فاي) رجع خطأ", wifi >= 0);
        Map<Integer, BaqaStats.Use> apps = r.apps(BaqaStats.MOBILE, from, now0);
        Map<Integer, BaqaStats.Use> wapps = r.apps(BaqaStats.WIFI, from, now0);
        long sum = 0; for (BaqaStats.Use u : apps.values()) sum += u.bytes;
        android.util.Log.i("RoamTest", "BAQA real mobile=" + mob + " wifi=" + wifi + " apps=" + apps.size() + " wapps=" + wapps.size() + " appsum=" + sum);
        List<BaqaStats.AppRow> rows = BaqaStats.rows(ctx, wapps, wifi);
        for (BaqaStats.AppRow x : rows) assertNotNull(x.name);
        assertTrue("صرف من آخر تشغيل", BaqaStats.mobileSinceBoot() >= -1);
        shell("appops set ly.emad.idara GET_USAGE_STATS default");
    }

    // ===== الحدود والجدولة (البطارية) =====

    @Test(timeout = 90000) public void b07_limitsScreenSavesSchedulesAndNoLimitNoJob() {
        sixLines();
        BaqaStats.fake = todayFake();
        JobScheduler js = ctx.getSystemService(JobScheduler.class);
        BaqaCheck.schedule(ctx, null);
        assertNull("بدون حدود: ما فيش ولا مهمة (صفر بطارية)", js.getPendingJob(BaqaCheck.JOB_ID));
        BaqaLimitsActivity.shown = null;
        ctx.startActivity(new Intent(ctx, BaqaLimitsActivity.class).putExtra("sub", 2).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        long end = SystemClock.uptimeMillis() + 10000;
        while (BaqaLimitsActivity.shown == null && SystemClock.uptimeMillis() < end) SystemClock.sleep(100);
        BaqaLimitsActivity l = BaqaLimitsActivity.shown;
        assertNotNull(l);
        SystemClock.sleep(600);
        View root = l.getWindow().getDecorView();
        final View[] v = new View[1];
        for (int i = 0; i < 6; i++) { ins.runOnMainSync(() -> v[0] = root.findViewWithTag("lim.day.plus")); click(v[0]); }
        ins.runOnMainSync(() -> v[0] = root.findViewWithTag("lim.day.value"));
        assertEquals("2.00 جيجا", text(v[0]));
        for (int i = 0; i < 10; i++) { ins.runOnMainSync(() -> v[0] = root.findViewWithTag("lim.month.plus")); click(v[0]); }
        ins.runOnMainSync(() -> v[0] = root.findViewWithTag("lim.start.plus")); click(v[0]);
        ins.runOnMainSync(() -> v[0] = root.findViewWithTag("lim.roam.toggle")); click(v[0]);
        ins.runOnMainSync(() -> v[0] = root.findViewWithTag("lim.save")); click(v[0]);
        SystemClock.sleep(1500);
        BaqaLogic.Limit lim = BaqaStore.limit(ctx, 2);
        assertEquals(2 * GB, lim.day);
        assertEquals(30 * GB, lim.month);
        assertEquals(2, lim.startDay);
        assertTrue(lim.roamOn);
        assertNotNull("الفحص اتجدول", js.getPendingJob(BaqaCheck.JOB_ID));
        long lat = js.getPendingJob(BaqaCheck.JOB_ID).getMinLatencyMillis();
        assertTrue("الفحص مش أقل من ربع ساعة", lat >= 15 * 60_000L);
        assertTrue(js.getPendingJob(BaqaCheck.JOB_ID).isPersisted());
        // ما فيش سكرول في شاشة الحدود
        final List<View> sv = new ArrayList<>();
        ins.runOnMainSync(() -> collect(root, android.widget.ScrollView.class, sv));
        assertTrue("فيه سكرول في شاشة الحدود", sv.isEmpty());
        ins.runOnMainSync(l::finish);
        // نشيلوا الحد: المهمة تتلغى
        BaqaStore.setLimit(ctx, 2, new BaqaLogic.Limit());
        BaqaCheck.schedule(ctx, null);
        assertNull("بعد ما شلنا الحد: المهمة تتلغى", js.getPendingJob(BaqaCheck.JOB_ID));
    }

    // ===== الحالة 8: وصل الحد =====

    static void limitDay(int sub, long day) {
        BaqaLogic.Limit l = BaqaStore.limit(ctx, sub);
        l.day = day;
        BaqaStore.setLimit(ctx, sub, l);
        BaqaStore.setName(ctx, sub, BaqaStats.subName(ctx, sub));
    }

    @Test(timeout = 60000) public void b08_alertAt80ThenAt100OnceEach() {
        sixLines();
        Fake f = todayFake();      // الخط 2: 970 ميقا اليوم
        BaqaStats.fake = f;
        limitDay(2, (long) (1.1 * GB));
        BaqaCheck.Result r = BaqaCheck.run(ctx, now0, true);
        assertEquals(1, r.fired);
        assertTrue(BaqaCheck.lastText, BaqaCheck.lastText.contains("80% من حد اليوم"));
        assertTrue(r.nearAny);
        assertEquals(0, BaqaCheck.run(ctx, now0, true).fired);
        f.add(now0 - 1000, U2, BaqaStats.MOBILE, 300 * MB, false);
        r = BaqaCheck.run(ctx, now0, true);
        assertEquals(1, r.fired);
        assertTrue(BaqaCheck.lastText, BaqaCheck.lastText.contains("وصل حد اليوم"));
        assertFalse("وصل = مش «قريب»", r.nearAny);
        assertEquals(0, BaqaCheck.run(ctx, now0, true).fired);
        SystemClock.sleep(500);
        assertTrue("التنبيه ما طلعش", ctx.getSystemService(NotificationManager.class).getActiveNotifications().length >= 1);
    }

    @Test(timeout = 90000) public void b09_hitCardChoicesAndNothingAutomatic() {
        sixLines();
        BaqaStats.fake = todayFake();
        limitDay(2, 900 * MB);
        MainActivity a = openData();
        waitBaqa();
        assertNotNull("كرت وصل الحد", tag(a, "baqa.hit"));
        assertEquals("حوّل البيانات لـ 0916595174", text(tag(a, "baqa.switch")));
        assertEquals("اقفل خط z900000002", text(tag(a, "baqa.lock")));
        assertNotNull(tag(a, "baqa.later"));
        assertEquals("ما يقطعش بروحه: خط البيانات ما تبدّلش", 2, (int) BaqaStats.testDataSub);
        assertFits(a);
        // زيد 500 ميقا لليوم: يرجع للعادي
        MainActivity.lastBaqa = null;
        click(tag(a, "baqa.more"));
        waitBaqa();
        assertNull(MainActivity.lastBaqa.hit);
        assertNotNull(tag(a, "baqa.banner"));
        assertEquals(1400 * MB, BaqaStore.limit(ctx, 2).day + BaqaStore.extra(ctx, 2, dayStart()));
    }

    @Test(timeout = 90000) public void b10_leaveTillTomorrowSnoozes() {
        sixLines();
        BaqaStats.fake = todayFake();
        limitDay(2, 900 * MB);
        MainActivity a = openData();
        waitBaqa();
        MainActivity.lastBaqa = null;
        click(tag(a, "baqa.later"));
        waitBaqa();
        assertNull(MainActivity.lastBaqa.hit);
        assertTrue(BaqaStore.snoozed(ctx, 2, now0 + 60_000));
        assertFalse("بكرة يرجع", BaqaStore.snoozed(ctx, 2, BaqaLogic.nextDay(now0, TimeZone.getDefault()) + 1));
        assertEquals("مؤجّل: ما فيش تنبيه", 0, BaqaCheck.run(ctx, now0, true).fired);
    }

    // ===== الحالة 1: خط موقوف =====

    @Test(timeout = 90000) public void b11_switchedOffLineShowsStoppedKeepsUsage() {
        sixLines();
        Fake f = todayFake();
        BaqaStats.fake = f;
        Lines.testSubs = Arrays.asList(
                new Lines.TestSub("MADAR", 1, true, true), new Lines.TestSub("z900000002", 2, true, true),
                new Lines.TestSub("0916595174", 3, false, false));
        MainActivity a = openData();
        waitBaqa();
        BaqaUi.LineRow r3 = null;
        for (BaqaUi.LineRow r : MainActivity.lastBaqa.lines) if (r.sub == 3) r3 = r;
        assertNotNull(r3);
        assertEquals("موقوف", r3.sub2);
        assertEquals(190 * MB, r3.used);
    }

    // ===== الحالة 2 و11: تبديل خط البيانات (من حارس، من الإعدادات، أو سامسونج وقت مكالمة) =====

    @Test(timeout = 30000) public void b12_dataLineChangeIsRecorded() {
        sixLines();
        BaqaStats.testDataSub = 5;
        new BaqaCheck.Receiver().onReceive(ctx, new Intent("android.intent.action.ACTION_DEFAULT_DATA_SUBSCRIPTION_CHANGED"));
        List<BaqaLogic.Mark> m = BaqaStore.marks(ctx);
        assertEquals(5, m.get(m.size() - 1).sub);
        assertEquals("Libyana", BaqaStore.name(ctx, 5));
        BaqaStats.testDataSub = 1;
        BaqaStats.markNow(ctx);
        m = BaqaStore.marks(ctx);
        assertEquals(1, m.get(m.size() - 1).sub);
        assertEquals(5, m.get(m.size() - 2).sub);
        BaqaStats.markNow(ctx);
        assertEquals("نفس الخط ما يزيدش علامة", m.size(), BaqaStore.marks(ctx).size());
    }

    // ===== الحالة 3: اسم الخط تغيّر (ولا eSIM ثانية بنفس الرقم في النظام) =====

    @Test(timeout = 90000) public void b13_renameFollowsBySubId() {
        sixLines();
        BaqaStats.fake = todayFake();
        limitDay(2, 5 * GB);
        Lines.testSubs = Arrays.asList(new Lines.TestSub("MADAR", 1, true, true), new Lines.TestSub("تجوال تونس", 2, true, true));
        MainActivity a = openData();
        waitBaqa();
        assertEquals("تجوال تونس", MainActivity.lastBaqa.lines.get(0).name);
        assertEquals("الحد قعد مع الخط", 5 * GB, MainActivity.lastBaqa.lines.get(0).limit);
    }

    // ===== الحالات 7 و9 و10: تجوال، نقطة اتصال، تطبيقات انمسحت، تطبيقات المستخدم الثاني =====

    @Test(timeout = 90000) public void b14_appsScreenSpecialRowsRoamingAndLineFilter() {
        sixLines();
        Fake f = todayFake();
        f.hiddenOther = 120 * MB;
        BaqaStats.fake = f;
        BaqaAppsActivity.lastRows = null;
        BaqaAppsActivity.shown = null;
        ctx.startActivity(new Intent(ctx, BaqaAppsActivity.class).putExtra("period", 0).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        long end = SystemClock.uptimeMillis() + 15000;
        while (BaqaAppsActivity.lastRows == null && SystemClock.uptimeMillis() < end) SystemClock.sleep(100);
        assertNotNull(BaqaAppsActivity.lastRows);
        Map<Integer, BaqaStats.AppRow> byKind = new HashMap<>();
        for (BaqaStats.AppRow r : BaqaAppsActivity.lastRows) byKind.put(r.kind, r);
        assertEquals("نقطة الاتصال", byKind.get(2).name);
        assertEquals("تطبيقات محذوفة", byKind.get(3).name);
        assertEquals("تطبيقات النسخة الثانية", byKind.get(4).name);
        assertEquals(120 * MB, byKind.get(4).bytes);
        assertTrue(byKind.get(1).bytes >= 60 * MB);
        BaqaStats.AppRow tt = null;
        for (BaqaStats.AppRow r : BaqaAppsActivity.lastRows) if (r.uid == U2) tt = r;
        assertNotNull(tt);
        assertEquals("منها تجوال", 640 * MB, tt.roam);
        BaqaAppsActivity a = BaqaAppsActivity.shown;
        View root = a.getWindow().getDecorView();
        final View[] v = new View[1];
        ins.runOnMainSync(() -> v[0] = root.findViewWithTag("apps.sum.1"));
        assertEquals("640 ميجا", text(v[0]));
        // فلتر خط: الخط 3 صرف 190 ميقا بس (تطبيق واحد)
        BaqaAppsActivity.lastRows = null;
        ins.runOnMainSync(() -> v[0] = root.findViewWithTag("apps.line.0916595174"));
        assertNotNull("زر الخط 3", v[0]);
        click(v[0]);
        end = SystemClock.uptimeMillis() + 10000;
        while (BaqaAppsActivity.lastRows == null && SystemClock.uptimeMillis() < end) SystemClock.sleep(100);
        long sum = 0; for (BaqaStats.AppRow r : BaqaAppsActivity.lastRows) sum += r.bytes;
        assertEquals(190 * MB, sum);
        ins.runOnMainSync(a::finish);
    }

    @Test(timeout = 60000) public void b15_roamingLimitAlert() {
        sixLines();
        BaqaStats.fake = todayFake();      // 640 ميقا تجوال على الخط 2
        BaqaLogic.Limit l = new BaqaLogic.Limit();
        l.roamOn = true; l.roam = 500 * MB;
        BaqaStore.setLimit(ctx, 2, l);
        BaqaCheck.Result r = BaqaCheck.run(ctx, now0, true);
        assertEquals(1, r.fired);
        assertTrue(BaqaCheck.lastText, BaqaCheck.lastText.contains("وصل حد التجوال"));
        assertTrue(r.states.get(2).hitRoam);
    }

    /** «رصيد» جنب الحد: الباقي حسب الشركة من آخر استعلام. */
    @Test(timeout = 60000) public void b16_rasedRemainingShownBesideLimits() {
        sixLines();
        BaqaStats.fake = todayFake();
        ly.emad.roam.rased.Bridge.putForTest(ctx, 2, 6.8 * 1024, now0 - H);
        BaqaLimitsActivity.shown = null;
        ctx.startActivity(new Intent(ctx, BaqaLimitsActivity.class).putExtra("sub", 2).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        long end = SystemClock.uptimeMillis() + 10000;
        while (BaqaLimitsActivity.shown == null && SystemClock.uptimeMillis() < end) SystemClock.sleep(100);
        SystemClock.sleep(600);
        BaqaLimitsActivity a = BaqaLimitsActivity.shown;
        final View[] v = new View[1];
        ins.runOnMainSync(() -> v[0] = a.getWindow().getDecorView().findViewWithTag("lim.rased"));
        assertNotNull("كرت رصيد", v[0]);
        ins.runOnMainSync(a::finish);
    }

    /** التبويب كامل في الشاشة حتى في «وصل الحد» وفي أطول حالة (3 خطوط + 4 تطبيقات + 6 أزرار خطوط). */
    @Test(timeout = 90000) public void b17_monthViewWithLimitsFits() {
        sixLines();
        BaqaStats.fake = todayFake();
        BaqaLogic.Limit l = new BaqaLogic.Limit(); l.month = 30 * GB;
        BaqaStore.setLimit(ctx, 2, l);
        BaqaStore.setPeriod(ctx, 2);
        MainActivity a = openData();
        waitBaqa();
        assertEquals(2, MainActivity.lastBaqa.period);
        assertEquals(30 * GB, MainActivity.lastBaqa.lines.get(0).limit);
        assertFits(a);
    }
}
