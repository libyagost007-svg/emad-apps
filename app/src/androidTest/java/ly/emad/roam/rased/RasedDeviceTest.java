package ly.emad.roam.rased;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.AlertDialog;
import android.app.Instrumentation;
import android.app.NotificationManager;
import android.app.UiAutomation;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.util.Log;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** اختبارات «رصيد» على محاكي أندرويد حقيقي: الشاشات، طلب الأكواد، التعبئة، الإعدادات، التنبيهات، الرسايل، والكاميرا. */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class RasedDeviceTest {
    static final String T = "RasedTest";
    static Instrumentation ins;
    static UiAutomation ui;
    static Context ctx;
    static final Map<String, String> replies = new ConcurrentHashMap<>();
    /** قائمة *000# الحقيقية (24 ديسمبر): النقطتين بعد الرقم، والحصة هي الخيار 0. */
    static final String HIS_000 = "1:باقات\n2:بجوك\n3:نت لغيرك\n4:ترقية 4G\n5:نت في وقته\n6:الإعدادات\n0:الحصة الحالية";
    /** رد *000*0# الحقيقي (24 ديسمبر): قائمة شراء باقات، مش الحصة. */
    static final String MADAR_0000 = "1:الباقات الاساسية\n2:باقات 5G";
    /** رد الخيار 0 على خط بلا باقة. */
    static final String NO_PLAN = "عذرا, ليس لديك اشتراك انترنت";
    static final String HIS_121 = "1.الرصيد والصلاحية\n2.الإنترنت\n3.خدمات اخرى\n4.اللغة";

    static String date(int plusDays) {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_MONTH, plusDays);
        return new SimpleDateFormat("dd/MM/yyyy", Locale.ROOT).format(c.getTime());
    }

    static Lines.Line line(int sub, int op, String name, String number, boolean roaming) {
        Lines.Line l = new Lines.Line();
        l.subId = sub; l.op = op; l.name = name; l.number = number; l.roaming = roaming; l.carrier = name;
        return l;
    }

    @BeforeClass public static void setUp() {
        ins = InstrumentationRegistry.getInstrumentation();
        ui = ins.getUiAutomation();
        ctx = ins.getTargetContext();
        for (String p : new String[]{"CALL_PHONE", "READ_PHONE_STATE", "READ_PHONE_NUMBERS", "POST_NOTIFICATIONS", "RECEIVE_SMS"})
            shell("pm grant ly.emad.roam android.permission." + p);
        shell("settings put global window_animation_scale 0");
        Lines.fake = new ArrayList<>(Arrays.asList(
                line(3, Codes.LIBYANA, "Libyana", "0920000002", false),
                line(2, Codes.MADAR, "ALMADAR", "0910000001", true)));
        replies.put("*111#", "رصيدك الحالي 18.750 د.ل صالح حتى " + date(9));
        replies.put("*000#", "باقة نت: متبقي 7.4 GB من 20 GB، تنتهي في " + date(9));
        // ليبيانا: *121# قائمة جوال عماد الحقيقية (من صورة الشاشة)؛ الرصيد هو الخيار 1، والباقي ما ينختارش
        replies.put("*121#", HIS_121);
        replies.put("*121*1#", "رصيدك 4.200 د.ل");
        replies.put("*222#", "الرصيد المتبقي من باقتك 1.1GB صالحة حتى " + date(12));
        replies.put("*131#", "المتبقي 140 دقيقة و 50 رسالة");
        replies.put("*777#", "1. شحن\n2. تحويل رصيد\n3. سلفني");
        Ussd.fake = (sub, code) -> {
            if (code.startsWith("*112*")) return "تم شحن رصيدك بقيمة 20 د.ل بنجاح. رصيدك الآن 38.750 د.ل";
            return replies.get(code);
        };
        Caller.fake = true;
        // الاختبارات القديمة تبي التحديث يبدا لما الشاشة تنفتح؛ عند عماد ما يبداش إلا بضغطته (t38)
        RasedActivity.autoOnOpenForTest = true;
        // نافذة الشركة: مقفولة إلا في الاختبارات اللي تبيها (حتى لو خدمة حارس شغالة من اختبار ثاني)
        ly.emad.roam.UssdWin.forceReady = false;
        // لو شاشة رصيد انفتحت في اختبارات حارس وطلبت كود حقيقي، نستنوه يكمل قبل الردود الوهمية
        long end = SystemClock.uptimeMillis() + 60000;
        while (Ussd.busy() && SystemClock.uptimeMillis() < end) SystemClock.sleep(200);
        Store.reset(ctx);
    }

    @AfterClass public static void tearDown() {
        Ussd.fake = null; Lines.fake = null; Caller.fake = false;
        RasedActivity.autoOnOpenForTest = false;
        ly.emad.roam.UssdWin.forceReady = null; ly.emad.roam.UssdWin.allowOwnForTest = false;
    }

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

    static void shot(String name) {
        SystemClock.sleep(1200);
        Bitmap b = ui.takeScreenshot();
        if (b == null) return;
        File dir = new File(ctx.getExternalFilesDir(null), "shots");
        dir.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(dir, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        } catch (Exception e) { Log.w(T, "shot", e); }
    }

    static RasedActivity act(ActivityScenario<RasedActivity> s) {
        AtomicReference<RasedActivity> a = new AtomicReference<>();
        s.onActivity(a::set);
        return a.get();
    }

    static View find(ActivityScenario<RasedActivity> s, String tag) {
        AtomicReference<View> v = new AtomicReference<>();
        s.onActivity(a -> v.set(a.getWindow().getDecorView().findViewWithTag(tag)));
        return v.get();
    }

    static String text(ActivityScenario<RasedActivity> s, String tag) {
        AtomicReference<String> t = new AtomicReference<>();
        s.onActivity(a -> {
            View v = a.getWindow().getDecorView().findViewWithTag(tag);
            t.set(v instanceof TextView ? ((TextView) v).getText().toString() : null);
        });
        return t.get();
    }

    /** يستنى لين النص في الفيو يحتوي على want (لين 12 ثانية). */
    static String waitText(ActivityScenario<RasedActivity> s, String tag, String want) { return waitText(s, tag, want, 12000); }

    static String waitText(ActivityScenario<RasedActivity> s, String tag, String want, long ms) {
        long end = SystemClock.uptimeMillis() + ms;
        String t = null;
        while (SystemClock.uptimeMillis() < end) {
            t = text(s, tag);
            if (t != null && t.contains(want)) return t;
            SystemClock.sleep(200);
        }
        throw new AssertionError("«" + tag + "» ما وصلش «" + want + "»، النص: " + t);
    }

    static void click(ActivityScenario<RasedActivity> s, String tag) {
        AtomicReference<Boolean> ok = new AtomicReference<>(false);
        s.onActivity(a -> {
            View v = a.getWindow().getDecorView().findViewWithTag(tag);
            if (v != null) { v.performClick(); ok.set(true); }
        });
        assertTrue("ما لقيتش «" + tag + "»", ok.get());
        SystemClock.sleep(400);
    }

    static void type(ActivityScenario<RasedActivity> s, String tag, String value) {
        s.onActivity(a -> ((EditText) a.getWindow().getDecorView().findViewWithTag(tag)).setText(value));
        SystemClock.sleep(200);
    }

    static void dialogYes(ActivityScenario<RasedActivity> s) {
        s.onActivity(a -> {
            AlertDialog d = a.lastDialog;
            assertNotNull("ما طلعش سؤال التأكيد", d);
            assertTrue(d.isShowing());
            d.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        });
        SystemClock.sleep(400);
    }

    static boolean sent(String x) {
        synchronized (Ussd.sent) { return Ussd.sent.contains(x); }
    }

    // ------------------------------------------------------------------------------------------

    static boolean sentAny(String prefix) {
        synchronized (Ussd.sent) { for (String x : Ussd.sent) if (x.startsWith(prefix)) return true; }
        return false;
    }

    @Test public void t01_homeShowsEveryLineWithConfirmedCodes() {
        Ussd.sent.clear();
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            waitText(s, "line.balance.s2", "18.750");
            waitText(s, "line.data.s2", "7.4 ج.ب من 20 ج.ب");
            waitText(s, "line.balance.s3", "4.200");
            long end = SystemClock.uptimeMillis() + 10000;
            while (SystemClock.uptimeMillis() < end && !sent("3|*131#")) SystemClock.sleep(200);
            // كل كود من شريحته، والمدار بالأكواد المؤكدة
            for (String x : new String[]{"2|*111#", "2|*000#", "3|*121#", "3|*121*1#", "3|*222#", "3|*131#"}) assertTrue(x, sent(x));
            assertFalse("المدار ما عندهاش كود دقايق", sent("2|*131#"));
            // من قائمة *121# اختار «الرصيد والصلاحية» بس، وما لمسش الإنترنت ولا الخدمات ولا اللغة
            for (String x : new String[]{"3|*121*2#", "3|*121*3#", "3|*121*4#"}) assertFalse(x, sent(x));
            assertEquals("*121*1#", Store.learned(ctx, "s3", Codes.BAL));
            assertTrue(waitText(s, "line.codes.s3", "*121*1#").contains("*222#"));
            assertTrue(text(s, "line.codes.s2").contains("*111#"));
            // خط التجوال (المدار هنا) أول، وما فيش شريط تبويبات «رصيد» القديم
            assertNotNull(find(s, "home.charge"));
            assertNotNull(find(s, "home.codes"));
            View nav = find(s, "nav.0");
            assertTrue(nav == null || !nav.isShown());
            SystemClock.sleep(600);
            shot("01-home");
            Log.i(T, "PASS home " + text(s, "header.sub"));
        }
    }

    @Test public void t02_detailShowsRingUsageAndForecast() {
        List<Usage.Sample> h = new ArrayList<>();
        long now = System.currentTimeMillis();
        double mb = 7.4 * 1024 + 6 * 1000;
        for (int d = 6; d >= 1; d--) { h.add(new Usage.Sample(now - d * 86_400_000L, mb)); mb -= 1000; }
        Store.setHistory(ctx, "s2", h);
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            waitText(s, "line.balance.s2", "18.750");
            click(s, "home.usage");
            waitText(s, "detail.balance", "18.750");
            View ring = find(s, "detail.ring");
            assertTrue(ring.getContentDescription().toString().contains("7.4"));
            assertTrue(waitText(s, "detail.forecast", "تكفيك").contains("تنتهي بعد 9"));
            assertNotNull(find(s, "detail.bars"));
            assertTrue(text(s, "detail.raw").contains("GB"));
            shot("02-detail");
            click(s, "btn.back");
            assertNotNull(find(s, "line.s2"));
        }
    }

    @Test public void t03_rechargeMadarSendsCardCode() {
        Ussd.sent.clear();
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            click(s, "home.charge");
            assertTrue(text(s, "charge.preview").startsWith("*112*"));
            type(s, "charge.card", "1234567890123");
            assertEquals("*112*1234567890123#", text(s, "charge.preview"));
            click(s, "charge.go");
            shot("03a-confirm");
            dialogYes(s);
            waitText(s, "charge.reply", "تم شحن رصيدك");
            assertTrue(sent("2|*112*1234567890123#"));
            assertTrue(Store.lastRechargeOk(ctx));
            assertEquals(38.75, Store.snap(ctx, "s2").r.balance, 1e-9);
            shot("03-recharge");
        }
    }

    @Test public void t04_rechargeLibyanaCallsFromSameSimAndRejectsBadCard() {
        Ussd.sent.clear();
        Caller.placed.clear();
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            click(s, "home.charge");
            click(s, "charge.line.s3");
            assertTrue(text(s, "charge.preview"), text(s, "charge.preview").startsWith("120"));
            type(s, "charge.card", "12345");
            s.onActivity(a -> a.lastDialog = null);
            click(s, "charge.go");
            s.onActivity(a -> assertTrue(a.lastDialog == null || !a.lastDialog.isShowing()));
            assertTrue(Caller.placed.isEmpty());
            type(s, "charge.card", "9876543210123");
            click(s, "charge.go");
            s.onActivity(a -> {
                TextView m = a.lastDialog.findViewById(android.R.id.message);
                assertTrue(m.getText().toString(), m.getText().toString().contains("اتصال من الشريحة نفسها"));
            });
            assertTrue("ما يتصلش قبل التأكيد", Caller.placed.isEmpty());
            dialogYes(s);
            waitText(s, "charge.reply", "اتصلنا");
            assertEquals("[3|1209876543210123]", Caller.placed.toString());
            assertFalse("شحن ليبيانا مش USSD", sentAny("3|120") || sentAny("3|*120"));
        }
    }

    @Test public void t05_codesTestWalksMenuButNeverPicksMoneyOptions() {
        Ussd.sent.clear();
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            click(s, "home.codes");
            click(s, "codes.op.0");
            assertNotNull("قائمة كل أكواد ليبيانا", find(s, "codes.all"));
            click(s, "codes.test.1");
            String p = waitText(s, "codes.parsed", "فهم التطبيق");
            assertTrue(p, p.contains("1.1 ج.ب"));
            assertTrue(text(s, "codes.raw").contains("1.1GB"));
            shot("05-codes");
            // الرصيد من قائمة *121#
            click(s, "codes.test.0");
            p = waitText(s, "codes.parsed", "4.200");
            assertTrue(p, p.contains("*121*1#"));
            // قائمة كلها فلوس: ما يختارش منها شي
            type(s, "codes.in.0", "*777#");
            click(s, "codes.test.0");
            waitText(s, "codes.parsed", "لا تحتوي على خيار");
            assertFalse(sentAny("3|*777*"));
        }
    }

    @Test public void t06_codesSaveValidateAndReset() {
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            click(s, "home.codes");
            click(s, "codes.op.1");
            type(s, "codes.in.0", "*999#");
            click(s, "codes.save");
            assertEquals("*999#", Store.code(ctx, Codes.MADAR, Codes.BAL));
            type(s, "codes.in.0", "123");
            click(s, "codes.save");
            assertEquals("كود غلط ما ينحفظش", "*999#", Store.code(ctx, Codes.MADAR, Codes.BAL));
            type(s, "codes.in.3", "*112*55#");
            click(s, "codes.save");
            assertEquals("كود شحن بلا V ما ينحفظش", "*112*V#", Store.code(ctx, Codes.MADAR, Codes.RECH));
            click(s, "codes.reset");
            assertEquals("*111#", Store.code(ctx, Codes.MADAR, Codes.BAL));
            assertEquals("*000#", Store.code(ctx, Codes.MADAR, Codes.DATA));
            click(s, "codes.op.0");
            assertEquals("120V", Store.code(ctx, Codes.LIBYANA, Codes.RECH));
            type(s, "codes.in.3", "120");
            click(s, "codes.save");
            assertEquals("120V", Store.code(ctx, Codes.LIBYANA, Codes.RECH));
        }
    }

    @Test public void t07_lowBalanceRaisesNotification() throws Exception {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        nm.cancelAll();
        replies.put("*111#", "رصيدك 2.500 د.ل");
        replies.put("*000#", "متبقي 700 MB من 20 GB، تنتهي في " + date(1));
        CountDownLatch done = new CountDownLatch(1);
        ins.runOnMainSync(() -> Refresh.line(ctx, Lines.fake.get(1), done::countDown));
        assertTrue(done.await(20, TimeUnit.SECONDS));
        SystemClock.sleep(800);
        List<String> titles = new ArrayList<>();
        for (StatusBarNotification n : nm.getActiveNotifications())
            titles.add(String.valueOf(n.getNotification().extras.getCharSequence("android.title")));
        Log.i(T, "notifications " + titles);
        assertTrue(titles.toString(), titles.toString().contains("انخفض الرصيد"));
        assertTrue(titles.toString(), titles.toString().contains("الإنترنت على وشك النفاد"));
        assertTrue(titles.toString(), titles.toString().contains("تنتهي الباقة غدًا"));
        nm.cancelAll();
        CountDownLatch again = new CountDownLatch(1);
        ins.runOnMainSync(() -> Refresh.line(ctx, Lines.fake.get(1), again::countDown));
        assertTrue(again.await(20, TimeUnit.SECONDS));
        SystemClock.sleep(500);
        assertEquals(0, nm.getActiveNotifications().length);
        replies.put("*111#", "رصيدك الحالي 18.750 د.ل صالح حتى " + date(9));
        replies.put("*000#", "باقة نت: متبقي 7.4 GB من 20 GB، تنتهي في " + date(9));
    }

    @Test public void t08_alertLimitsEditable() {
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            click(s, "home.alerts");
            shot("08-alerts");
            click(s, "lim.bal");
            s.onActivity(a -> {
                AlertDialog d = a.lastDialog;
                EditText e = findEdit(d.getWindow().getDecorView());
                e.setText("10");
                d.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            });
            SystemClock.sleep(500);
            assertEquals(10, Store.limits(ctx).balance, 1e-9);
            waitText(s, "lim.bal", "10 د.ل");
            // التحديث في الخلفية انشال: ما فيش اختيار مدة، وحارس يقول إنه يتحدث بضغطتك
            assertNull(find(s, "interval.120"));
            assertNotNull(find(s, "refresh.manual"));
            assertEquals(0, Store.interval(ctx));
        }
    }

    static EditText findEdit(View v) {
        if (v instanceof EditText) return (EditText) v;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                EditText e = findEdit(g.getChildAt(i));
                if (e != null) return e;
            }
        }
        return null;
    }

    @Test public void t09_operatorSmsUpdatesLine() {
        AtomicReference<Boolean> r = new AtomicReference<>();
        ins.runOnMainSync(() -> r.set(SmsIn.handle(ctx, "ALMADAR", "تم شحن رصيدك بنجاح. رصيدك الحالي 41.000 د.ل", 2)));
        assertTrue(r.get());
        assertEquals(41.0, Store.snap(ctx, "s2").r.balance, 1e-9);
        ins.runOnMainSync(() -> r.set(SmsIn.handle(ctx, "0912345678", "رصيدك 1 د.ل", 2)));
        assertFalse("رسالة من رقم جوال مش من الشركة", r.get());
        assertEquals(41.0, Store.snap(ctx, "s2").r.balance, 1e-9);
        ins.runOnMainSync(() -> r.set(SmsIn.handle(ctx, "1214", "المتبقي من باقتك 3 GB", 3)));
        assertTrue(r.get());
        assertEquals(3 * 1024, Store.snap(ctx, "s3").r.dataMb, 1e-6);
    }

    @Test public void t10_cameraTextRecognitionReadsCard() throws Exception {
        Bitmap b = Bitmap.createBitmap(1400, 520, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(Color.WHITE);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.BLACK);
        p.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        p.setTextSize(64);
        c.drawText("LIBYANA  10 LD", 80, 140, p);
        p.setTextSize(110);
        c.drawText("1234 5678 90123", 80, 330, p);
        p.setTextSize(48);
        c.drawText("SN 000981", 80, 450, p);
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<String> card = new AtomicReference<>();
        AtomicReference<String> all = new AtomicReference<>();
        ins.runOnMainSync(() -> Scan.fromBitmap(b, (cd, t) -> { card.set(cd); all.set(t); done.countDown(); }));
        assertTrue("الكاميرا ما ردتش", done.await(60, TimeUnit.SECONDS));
        Log.i(T, "OCR text: " + all.get());
        assertEquals("1234567890123", card.get());
    }

    @Test public void t11_realTelephonyCallReturns() throws Exception {
        // المسار الحقيقي (بلا ردود وهمية): sendUssdRequest على شريحة المحاكي، لازم يرجع رد ولا خطأ وما يطيحش
        Ussd.Fake keep = Ussd.fake;
        Ussd.fake = null;
        long keepT = Ussd.TIMEOUT_MS;
        Ussd.TIMEOUT_MS = 25_000;
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<String> out = new AtomicReference<>();
        try {
            ins.runOnMainSync(() -> Ussd.run(ctx, -1, "*111#", (reply, err) -> { out.set(reply != null ? "REPLY " + reply : "ERR " + err); done.countDown(); }));
            assertTrue("ما رجعش شي من الاتصالات", done.await(40, TimeUnit.SECONDS));
            Log.i(T, "REAL USSD -> " + out.get());
            assertNotNull(out.get());
        } finally {
            Ussd.fake = keep;
            Ussd.TIMEOUT_MS = keepT;
        }
    }

    @Test public void t12_noBackgroundRefresh() {
        JobScheduler js = ctx.getSystemService(JobScheduler.class);
        // تحديث محفوظ من نسخة قبل (كل ساعتين): يتلغى أول ما حارس يشتغل
        js.schedule(new JobInfo.Builder(RefreshJob.ID, new android.content.ComponentName(ctx, RefreshJob.class))
                .setPeriodic(120 * 60_000L).setPersisted(true).build());
        assertNotNull(js.getPendingJob(RefreshJob.ID));
        RefreshJob.schedule(ctx);
        assertNull(js.getPendingJob(RefreshJob.ID));
        Store.setInterval(ctx, 120);
        assertEquals("ما فيش مدة: يدوي بس", 0, Store.interval(ctx));
        RefreshJob.schedule(ctx);
        assertNull(js.getPendingJob(RefreshJob.ID));
    }

    /** بلا نافذة الشركة: قائمة *000# ما ينطلبش خيارها متسلسل (*000*0# يفتح قائمة شراء)، والكود القديم المحفوظ يتمسح. */
    @Test public void t13_madarQuotaIsNeverAskedAsChainedCode() throws Exception {
        waitIdle();
        Ussd.sent.clear();
        String keep = replies.put("*000#", HIS_000);
        replies.put("*000*0#", MADAR_0000);
        // محفوظات من نسخة قبل 1.30
        Store.learn(ctx, "s2", Codes.DATA, "*000*0#");
        Store.p(ctx).edit().putString("code.1.1", "*000*0#").commit();
        try {
            assertEquals("*000#", Store.codeFor(ctx, Lines.fake.get(1), Codes.DATA));
            assertFalse(Store.customFor(ctx, Lines.fake.get(1), Codes.DATA));
            refreshLine(1);
            assertTrue(Ussd.sent.toString(), sent("2|*000#"));
            assertFalse("*000*0# ما ينطلبش: " + Ussd.sent, sentAny("2|*000*"));
            String e = Store.snap(ctx, "s2").error;
            assertTrue(e, e.contains("إمكانية الوصول"));
            assertEquals("", Store.learned(ctx, "s2", Codes.DATA));
            // ورد مباشر فيه الحصة ينقرا عادي
            replies.put("*000#", "حصتك الحالية: متبقي 5 GB من 20 GB");
            refreshLine(1);
            assertEquals(5 * 1024, Store.snap(ctx, "s2").r.dataMb, 1e-6);
            assertEquals("", Store.snap(ctx, "s2").error);
            // والطريق اللي تعلمه من قائمة ليبيانا يبدا بيه على طول
            Store.learn(ctx, "s3", Codes.BAL, "*121*1#");
            Ussd.sent.clear();
            refreshLine(0);
            assertTrue(sent("3|*121*1#"));
            assertFalse(sent("3|*121#"));
        } finally {
            replies.put("*000#", keep);
            replies.remove("*000*0#");
            Store.forget(ctx, "s2", Codes.DATA);
        }
    }

    static void refreshLine(int i) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        ins.runOnMainSync(() -> Refresh.line(ctx, Lines.fake.get(i), done::countDown));
        assertTrue(done.await(30, TimeUnit.SECONDS));
    }

    @Test public void t14_screensForReview() {
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            waitText(s, "line.balance.s2", ".");
            shot("14-home");
            click(s, "home.charge");
            shot("14-charge");
            click(s, "btn.back");
            click(s, "home.codes");
            shot("14-codes");
        }
    }

    // ------------------------------------------------------------------ 1.22

    /** ينتظر لين يلقى الفيو بالعلامة (لين ms). */
    static View waitView(ActivityScenario<RasedActivity> s, String tag, long ms) {
        long end = SystemClock.uptimeMillis() + ms;
        while (SystemClock.uptimeMillis() < end) {
            View v = find(s, tag);
            if (v != null) return v;
            SystemClock.sleep(100);
        }
        throw new AssertionError("ما طلعش «" + tag + "»");
    }

    static int[] onScreen(ActivityScenario<RasedActivity> s, String tag) {
        int[] xy = new int[2];
        int[] hh = new int[2];
        s.onActivity(a -> {
            View v = a.getWindow().getDecorView().findViewWithTag(tag);
            v.getLocationOnScreen(xy);
            hh[0] = v.getHeight();
            hh[1] = a.getWindow().getDecorView().getHeight();
        });
        return new int[]{xy[1], xy[1] + hh[0], hh[1]};
    }

    @Test public void t15_cardsTopButtonsLowNoScroll() {
        // شاشة بحجم S25 Ultra (384×832dp)
        shell("wm size 1080x2340");
        shell("wm density 450");
        SystemClock.sleep(1500);
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            SystemClock.sleep(800);
            int[] card = onScreen(s, "line.s2");
            int[] gold = onScreen(s, "home.charge");
            int[] slim = onScreen(s, "home.codes");
            Log.i(T, "LAYOUT card " + card[0] + " gold " + gold[0] + "-" + gold[1] + " slim " + slim[0] + "-" + slim[1] + " screen " + gold[2]);
            assertTrue("الكروت فوق", card[0] < gold[2] * 0.3);
            assertTrue("تعبئة كرت تحت في متناول الإبهام", gold[0] > gold[2] * 0.7);
            assertTrue("الأزرار الرقاق فوق الذهبي", slim[1] <= gold[0]);
            assertTrue("مرفوع عن الحافة", gold[2] - gold[1] > 30);
            assertTrue("رقاق", slim[1] - slim[0] < gold[1] - gold[0]);
            assertNotNull("تحديث داخل الذهبي", find(s, "btn.refresh"));
            // كل شي يبان بلا سكرول
            AtomicReference<int[]> hs = new AtomicReference<>();
            s.onActivity(a -> hs.set(new int[]{a.page.getHeight(), a.scroll.getHeight()}));
            assertTrue("بلا سكرول " + hs.get()[0] + " > " + hs.get()[1], hs.get()[0] <= hs.get()[1]);
            shot("15-home-layout");
        } finally {
            shell("wm size reset");
            shell("wm density reset");
            SystemClock.sleep(1500);
        }
    }

    @Test public void t16_progressShowsStepCodeAndDone() {
        Ussd.sent.clear();
        // الشركة تتأخر 3 ثواني في كل رد، باش نشوفوا الدائرة والخطوة والكود والخط يمشي
        Ussd.fakeDelay = 3000;
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            waitView(s, "line.refresh.s2", 8000);
            click(s, "line.refresh.s2");
            waitView(s, "line.spin.s2", 5000);
            waitText(s, "line.progress.text.s2", "جارٍ الاستعلام عن الرصيد");
            waitText(s, "line.progress.code.s2", "*111#");
            AtomicReference<Integer> p1 = new AtomicReference<>();
            SystemClock.sleep(1500);
            s.onActivity(a -> p1.set(((android.widget.ProgressBar) a.page.findViewWithTag("line.progress.s2")).getProgress()));
            assertTrue("الخط يمشي " + p1.get(), p1.get() > 0 && p1.get() < 50);
            shot("16a-progress");
            waitText(s, "line.progress.text.s2", "الإنترنت المتبقي");
            waitText(s, "line.progress.code.s2", "*000");
            View d = waitView(s, "line.done.s2", 10000);
            assertEquals("✓ تم", text(s, "line.done.s2"));
            shot("16b-done");
            // بعد ثواني ترجع الأرقام
            long end = SystemClock.uptimeMillis() + 6000;
            while (find(s, "line.done.s2") != null && SystemClock.uptimeMillis() < end) SystemClock.sleep(200);
            assertNull(find(s, "line.done.s2"));
            assertTrue(text(s, "line.balance.s2").contains("18.750"));
        } finally { Ussd.fakeDelay = 250; }
    }

    @Test public void t17_noNetworkSaysSoKeepsLastReadingAndStops() {
        Store.Snap s0 = Store.snap(ctx, "s2");
        s0.r.balance = 18.75; s0.at = System.currentTimeMillis() - 3600_000L;
        Store.putSnap(ctx, "s2", s0);
        Ussd.Fake f0 = Ussd.fake;
        Ussd.fake = (sub, code) -> sub == 2 ? "ERR:NONET" : f0.reply(sub, code);
        Ussd.sent.clear();
        RasedActivity.autoOnOpenForTest = false;     // التحديث وقت الفتح يخبّي زر ↻ لو ما فيش قراية جديدة لأي خط
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            waitView(s, "line.refresh.s2", 8000);     // «✓ تم» من اختبار قبله تقعد 3 ثواني مكان الزر
            click(s, "line.refresh.s2");
            String e = waitText(s, "line.error.s2", "لا توجد شبكة");
            assertTrue(e, e.contains("آخر قراءة"));
            assertTrue(text(s, "line.balance.s2").contains("18.750"));
            int n = 0;
            synchronized (Ussd.sent) { for (String x : Ussd.sent) if (x.startsWith("2|")) n++; }
            assertEquals("ما يكملش باقي الأكواد بلا شبكة", 1, n);
            shot("17-no-network");
        } finally { RasedActivity.autoOnOpenForTest = true; Ussd.fake = f0; }
    }

    @Test public void t18_airplaneAndSilentCompany() {
        // آخر قراية محفوظة (كانت جاية من t17، والاختبارات توا مقسومة على 3 محاكيات فما نعتمدوش على ترتيبها)
        Store.Snap s0 = Store.snap(ctx, "s2");
        s0.r.balance = 18.75; s0.at = System.currentTimeMillis() - 3600_000L;
        Store.putSnap(ctx, "s2", s0);
        Ussd.Fake f0 = Ussd.fake;
        long old = Ussd.TIMEOUT_MS;
        Ussd.sent.clear();
        RasedActivity.autoOnOpenForTest = false;     // التحديث وقت الفتح يخبّي زر ↻ لو ما فيش قراية جديدة لأي خط
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            Ussd.fakeAirplane = true;
            waitView(s, "line.refresh.s2", 8000);     // «✓ تم» من اختبار قبله تقعد 3 ثواني مكان الزر
            click(s, "line.refresh.s2");
            waitText(s, "line.error.s2", "وضع الطيران");
            assertFalse("ما يبعثش كود في وضع الطيران", sentAny("2|"));
            Ussd.fakeAirplane = false;
            Ussd.TIMEOUT_MS = 2500;
            Ussd.fake = (sub, code) -> sub == 2 ? "ERR:SILENT" : f0.reply(sub, code);
            SystemClock.sleep(600);
            waitView(s, "line.refresh.s2", 8000);     // «✓ تم» من اختبار قبله تقعد 3 ثواني مكان الزر
            click(s, "line.refresh.s2");
            waitText(s, "line.error.s2", "لم ترد الشركة");
            assertTrue(text(s, "line.balance.s2").contains("18.750"));
            shot("18-silent");
        } finally { RasedActivity.autoOnOpenForTest = true; Ussd.fake = f0; Ussd.TIMEOUT_MS = old; Ussd.fakeAirplane = false; }
        long end = SystemClock.uptimeMillis() + 10000;
        while (Ussd.busy() && SystemClock.uptimeMillis() < end) SystemClock.sleep(100);
    }

    @Test public void t19_stoppedLineShowsOffAndIsNotAsked() {
        Ussd.sent.clear();
        RasedActivity.stoppedFake = Arrays.asList("ليبيانا الثاني");
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            View v = waitView(s, "line.off.ليبيانا الثاني", 3000);
            assertNotNull(v);
            shot("19-stopped");
            click(s, "btn.refresh");
            long end = SystemClock.uptimeMillis() + 8000;
            while (Ussd.busy() && SystemClock.uptimeMillis() < end) SystemClock.sleep(100);
            synchronized (Ussd.sent) { for (String x : Ussd.sent) assertTrue(x, x.startsWith("2|") || x.startsWith("3|")); }
        } finally { RasedActivity.stoppedFake = null; }
    }

    @Test public void t20_rejectedCardShowsCompanyReplyAndButtonLocks() {
        Ussd.Fake f0 = Ussd.fake;
        Ussd.sent.clear();
        Ussd.fake = (sub, code) -> code.startsWith("*112*") ? "عذرا، الكرت مستخدم مسبقا" : f0.reply(sub, code);
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            click(s, "home.charge");
            click(s, "charge.line.s2");
            type(s, "charge.card", "1111222233334");
            click(s, "charge.go");
            dialogYes(s);
            // وهو يشحن: الزر مقفول، ضغطة ثانية ما تبعثش
            s.onActivity(a -> a.findViewById(android.R.id.content).findViewWithTag("charge.go").performClick());
            String r = waitText(s, "charge.reply", "الكرت مستخدم مسبقا");
            assertEquals("عذرا، الكرت مستخدم مسبقا", r);
            View res = find(s, "charge.result");
            assertNotNull(res);
            AtomicReference<String> title = new AtomicReference<>();
            s.onActivity(a -> title.set(((TextView) ((android.view.ViewGroup) res).getChildAt(0)).getText().toString()));
            assertEquals("رفضت الشركة البطاقة", title.get());
            int n = 0;
            synchronized (Ussd.sent) { for (String x : Ussd.sent) if (x.startsWith("2|*112*")) n++; }
            assertEquals(1, n);
            assertFalse(Store.lastRechargeOk(ctx));
            shot("20-rejected");
        } finally { Ussd.fake = f0; }
    }

    static final String SITE = "<html><body><ul>"
            + "<li>معرفة الرصيد: *100#</li>"
            + "<li>الاستعلام عن الإنترنت المتبقي *100*1#</li>"
            + "<li>شحن الرصيد *101*رقم الكرت#</li>"
            + "<li>اشتراك باقة الشهر *155*3#</li>"
            + "</ul><a href=\"/ar/ussd\">الأكواد</a></body></html>";

    @Test public void t21_foreignSimFinderFindsSiteAndYouApprove() {
        List<Lines.Line> before = new ArrayList<>(Lines.fake);
        Lines.Line tn = line(9, -1, "Ooredoo TN", "21650000000", false);
        tn.carrier = "Ooredoo"; tn.mccmnc = "605-03";
        Lines.Line tn2 = line(10, -1, "Ooredoo 2", "21650000001", false);
        tn2.carrier = "Ooredoo"; tn2.mccmnc = "605-03";
        List<Lines.Line> ls = new ArrayList<>(before);
        ls.add(tn);
        Lines.fake = ls;
        Map<String, String> net = new java.util.HashMap<>();
        net.put(Net.CODES_URL, "{\"version\":1,\"operators\":{}}");
        net.put("https://www.wikidata.org/w/api.php?action=wbsearchentities", "{\"search\":[{\"id\":\"Q1\"}]}");
        net.put("https://www.wikidata.org/w/api.php?action=wbgetentities", "{\"entities\":{\"Q1\":{\"labels\":{\"en\":{\"value\":\"Ooredoo Tunisia\"}},\"claims\":{\"P856\":[{\"mainsnak\":{\"datavalue\":{\"value\":\"https://www.ooredoo.tn/\"}}}]}}}}");
        net.put("https://www.ooredoo.tn/", SITE);
        net.put("https://www.ooredoo.tn/ar/ussd", "<p>رصيد الدقائق *100*3#</p>");
        Net.fake = net;
        Ussd.Fake f0 = Ussd.fake;
        Ussd.fake = (sub, code) -> code.equals("*100#") ? "Votre solde est 12.500 DT" : f0.reply(sub, code);
        Ussd.sent.clear();
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            waitView(s, "line.finder.s9", 4000);
            shot("21a-new-sim");
            click(s, "line.finder.s9");
            waitView(s, "finder.code.*100#", 10000);
            waitView(s, "finder.code.*100*3#", 3000);
            assertTrue(text(s, "header.sub").contains("تونس"));
            assertNotNull("جرّب للاستعلام", find(s, "finder.try.*100#"));
            assertNull("ما فيش جرّب لكود فيه فلوس", find(s, "finder.try.*155*3#"));
            assertEquals("لا يصلح زرًا", text(s, "finder.slot.*155*3#"));
            assertEquals("مدفوع", text(s, "finder.kind.*101*PIN#"));
            // ولا كود يصير زر من غير ما تعتمده
            assertTrue(text(s, "finder.save").contains("اعتمد"));
            click(s, "finder.try.*100#");
            waitText(s, "finder.reply.*100#", "12.500");
            click(s, "finder.slot.*100#");
            assertEquals("✓ الرصيد", text(s, "finder.slot.*100#"));
            click(s, "finder.slot.*100*1#");
            assertEquals("✓ الإنترنت", text(s, "finder.slot.*100*1#"));
            click(s, "finder.slot.*101*PIN#");
            assertEquals("✓ الشحن", text(s, "finder.slot.*101*PIN#"));
            shot("21b-finder");
            click(s, "finder.save");
            assertEquals("*100#", Store.codeFor(ctx, tn, Codes.BAL));
            assertEquals("*100*1#", Store.codeFor(ctx, tn, Codes.DATA));
            assertEquals("*101*V#", Store.codeFor(ctx, tn, Codes.RECH));
            assertEquals("", Store.codeFor(ctx, tn, Codes.MIN));
            // ولا كود فلوس انطلب
            assertFalse(sentAny("9|*155"));
            assertFalse(sentAny("9|*101"));
            // الخط الجديد يتحدّث بأكواده، والشريحة الثانية من نفس الشركة ترجعلها نفس الأزرار
            assertEquals("*100#", Store.codeFor(ctx, tn2, Codes.BAL));
            click(s, "line.refresh.s9");
            waitText(s, "line.balance.s9", "12.500");
            assertTrue(sent("9|*100#"));
            shot("21c-foreign-balance");
            // صفحة الأكواد: الشركة مذكورة وتقدر تمسحها
            click(s, "home.codes");
            assertNotNull(waitView(s, "codes.foreign.605-03", 2000));
            shot("21d-codes");
            click(s, "codes.forget.605-03");
            dialogYes(s);
            assertEquals("", Store.codeFor(ctx, tn, Codes.BAL));
        } finally { Lines.fake = before; Net.fake = null; Ussd.fake = f0; }
    }

    @Test public void t22_finderNoInternetLetsYouTypeTheCode() {
        List<Lines.Line> before = new ArrayList<>(Lines.fake);
        Lines.Line eg = line(11, -1, "Vodafone EG", "201000000000", false);
        eg.carrier = "Vodafone"; eg.mccmnc = "602-02";
        List<Lines.Line> ls = new ArrayList<>(before);
        ls.add(eg);
        Lines.fake = ls;
        Net.fake = new java.util.HashMap<>();
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            click(s, "line.finder.s11");
            waitText(s, "finder.error", "Vodafone");
            type(s, "finder.manual.code", "*868*1#");
            click(s, "finder.save");
            assertEquals("*868*1#", Store.codeFor(ctx, eg, Codes.BAL));
            shot("22-manual");
        } finally { Lines.fake = before; Net.fake = null; Store.clearForeign(ctx, "602-02"); }
    }

    /** ويكي داتا الحقيقية: نتأكدوا إن الطريق يخدم من النت (لو المحاكي ما عندهوش نت، نسجلوا بس). */
    @Test public void t23_realWikidataLookupSmoke() {
        Net.fake = null;
        String sj = Net.get(Net.wikidataSearch("Ooredoo Tunisia"));
        if (sj == null) { Log.i(T, "WIKIDATA no network on emulator"); return; }
        List<String> ids = Finder.wikidataIds(sj);
        String site = ids.isEmpty() ? null : Finder.pickSite(Net.get(Net.wikidataEntities(ids.size() > 6 ? ids.subList(0, 6) : ids)), "Ooredoo", "605");
        Log.i(T, "WIKIDATA ids=" + ids + " site=" + site);
    }

    // ------------------------------------------------------------------ 1.23: الخدمات والقوائم

    static final String HIS_MENU = "للاستفسار عن:\n1.نت للكل\n2.نت للصبح\n3.نت للكل اكسترا\n4.لامحدودة";

    static void waitIdle() {
        long end = SystemClock.uptimeMillis() + 15000;
        while (Ussd.busy() && SystemClock.uptimeMillis() < end) SystemClock.sleep(100);
        SystemClock.sleep(300);
    }

    @Test public void t24_libyanaPackagesMenuShowsEachPackage() {
        String keep = replies.get("*222#");
        replies.put("*222#", HIS_MENU);
        replies.put("*222*1#", "المتبقي من باقتك 1.1GB من 5GB صالحة حتى " + date(6));
        replies.put("*222*2#", "عذرا، لا يوجد لديك اشتراك في هذه الباقة");
        replies.put("*222*3#", "عذرا، لا يوجد لديك اشتراك في هذه الباقة");
        replies.put("*222*4#", "باقتك اللامحدودة فعالة حتى " + date(11));
        Ussd.sent.clear();
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            waitIdle();
            Ussd.sent.clear();
            waitView(s, "line.refresh.s3", 8000); // بعد «✓ تم» يرجع زر التحديث
            click(s, "line.refresh.s3");
            waitView(s, "line.pkgs.s3", 15000);
            assertEquals("1.1 ج.ب من 5 ج.ب", text(s, "line.pkg.s3.نت للكل"));
            assertEquals("مشترك", text(s, "line.pkg.s3.لامحدودة"));
            String none = text(s, "line.pkgnone.s3");
            assertTrue(none, none.contains("نت للصبح") && none.contains("غير مشترك"));
            for (String x : new String[]{"3|*222#", "3|*222*1#", "3|*222*2#", "3|*222*3#", "3|*222*4#"}) assertTrue(x, sent(x));
            assertEquals("1,4", Store.pkgOpts(ctx, "s3", "*222#"));
            shot("24a-packages");
            // المرة الجاية: الباقات اللي عندك بس
            waitIdle();
            Ussd.sent.clear();
            waitView(s, "line.refresh.s3", 8000); // بعد «✓ تم» يرجع زر التحديث
            click(s, "line.refresh.s3");
            waitView(s, "line.pkgs.s3", 15000);
            waitIdle();
            assertTrue(sent("3|*222*1#"));
            assertTrue(sent("3|*222*4#"));
            assertFalse("ما يسألش على باقة ما عندكش", sent("3|*222*2#"));
        } finally {
            replies.put("*222#", keep);
            for (String k : new String[]{"*222*1#", "*222*2#", "*222*3#", "*222*4#"}) replies.remove(k);
            Store.setPkgOpts(ctx, "s3", "*222#", "");
        }
    }

    static void openServicesOn(ActivityScenario<RasedActivity> s, String line) {
        waitIdle();
        click(s, "home.services");
        click(s, "svc.line." + line);
    }

    @Test public void t25_inquiryMenuInAppNoConfirm() {
        replies.put("*222#", HIS_MENU);
        replies.put("*222*1#", "المتبقي من باقتك 1.1GB من 5GB صالحة حتى " + date(6));
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            openServicesOn(s, "s3");
            Ussd.sent.clear();
            click(s, "svc.باقاتي وحصتها");
            waitText(s, "sess.reply", "للاستفسار");
            for (int i = 1; i <= 4; i++) assertNotNull("الخيار " + i, find(s, "sess.opt." + i));
            assertTrue(sent("3|*222#"));
            shot("25a-menu");
            click(s, "sess.opt.1");
            assertNull("الاستعلام ما يحتاجش تأكيد", find(s, "sess.confirm"));
            waitText(s, "sess.reply", "1.1GB");
            assertTrue(sent("3|*222*1#"));
            assertTrue(text(s, "sess.path").contains("نت للكل"));
            assertNotNull(find(s, "sess.done"));
            shot("25b-answer");
            // رجوع خطوة: يرجع للقائمة بلا ما يعاود يطلب
            int n = Ussd.sent.size();
            s.onActivity(RasedActivity::onBackPressed);
            SystemClock.sleep(300);
            assertNotNull(find(s, "sess.opt.4"));
            assertEquals(n, Ussd.sent.size());
        } finally { replies.remove("*222*1#"); replies.put("*222#", "الرصيد المتبقي من باقتك 1.1GB صالحة حتى " + date(12)); }
    }

    @Test public void t26_subscribeConfirmsEveryStepAndCancelSendsNothing() {
        replies.put("*555#", "اختر الباقة المطلوبة\n1. نت للكل\n2. لامحدودة\n3. طلاب بلس");
        replies.put("*555*1#", "اختر الحجم\n1. 5GB بـ 5 د.ل\n2. 10GB بـ 10 د.ل");
        replies.put("*555*1*2#", "باقة 10GB بسعر 10 د.ل لمدة 30 يوم\n1.تأكيد\n2.إلغاء");
        replies.put("*555*1*2*1#", "تم الاشتراك في باقة 10GB بنجاح");
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            openServicesOn(s, "s3");
            click(s, "svc.group.1");
            Ussd.sent.clear();
            click(s, "svc.الاشتراك في باقات الإنترنت");
            assertNotNull("لازم تأكيد قبل أول كود", find(s, "sess.confirm"));
            assertTrue(text(s, "sess.confirm.code").contains("*555#"));
            assertFalse(sentAny("3|*555"));
            shot("26a-confirm-first");
            // إلغاء: ما ينبعتش شي
            click(s, "sess.cancel");
            assertFalse(sentAny("3|*555"));
            click(s, "svc.الاشتراك في باقات الإنترنت");
            click(s, "sess.confirm");
            waitText(s, "sess.reply", "اختر الباقة");
            click(s, "sess.opt.1");
            assertNotNull(find(s, "sess.confirm"));
            assertFalse(sent("3|*555*1#"));
            click(s, "sess.confirm");
            waitText(s, "sess.reply", "اختر الحجم");
            click(s, "sess.opt.2");
            click(s, "sess.confirm");
            waitText(s, "sess.reply", "بسعر 10");
            click(s, "sess.opt.1");
            // شاشة التأكيد فيها رد الشركة والسعر كما قالته
            assertTrue(text(s, "sess.confirm.reply").contains("10GB"));
            assertTrue(text(s, "sess.confirm.code").contains("*555*1*2*1#"));
            assertFalse(sent("3|*555*1*2*1#"));
            shot("26b-confirm-price");
            click(s, "sess.confirm");
            waitText(s, "sess.reply", "تم الاشتراك");
            assertTrue(sent("3|*555*1*2*1#"));
            assertFalse("اللي ما اخترتهوش ما ينبعتش", sent("3|*555*2#") || sent("3|*555*1*1#"));
            shot("26c-done");
        } finally { for (String k : new String[]{"*555#", "*555*1#", "*555*1*2#", "*555*1*2*1#"}) replies.remove(k); }
    }

    @Test public void t27_transferAsksNumberAndAmountThenConfirms() {
        replies.put("*122*0921234567*5000#", "هل تريد تحويل 5 د.ل إلى 0921234567؟ 1.نعم 2.لا");
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            openServicesOn(s, "s3");
            click(s, "svc.group." + Services.G_BAL);
            Ussd.sent.clear();
            click(s, "svc.تحويل رصيد");
            assertNotNull(find(s, "sess.field.NUMBER"));
            type(s, "sess.field.NUMBER", "092 1234567");
            type(s, "sess.field.AMOUNT_DH", "70");
            click(s, "sess.next");
            assertNull("قيمة فوق 50 ما تعديش", find(s, "sess.confirm"));
            type(s, "sess.field.AMOUNT_DH", "5");
            click(s, "sess.next");
            assertTrue(text(s, "sess.confirm.code").contains("*122*0921234567*5000#"));
            assertFalse(sentAny("3|*122"));
            shot("27-transfer-confirm");
            click(s, "sess.confirm");
            waitText(s, "sess.reply", "تحويل 5");
            assertTrue(sent("3|*122*0921234567*5000#"));
        } finally { replies.remove("*122*0921234567*5000#"); }
    }

    @Test public void t28_typedCodesKnownInquiryGoesUnknownAsks() {
        replies.put("*999*9#", "تم");
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            openServicesOn(s, "s3");
            Ussd.sent.clear();
            type(s, "svc.typed", "*131#");
            click(s, "svc.typed.go");
            waitText(s, "sess.reply", "دقيقة");
            assertTrue(sent("3|*131#"));
            s.onActivity(RasedActivity::onBackPressed);
            SystemClock.sleep(300);
            type(s, "svc.typed", "*999*9#");
            click(s, "svc.typed.go");
            assertNotNull("كود مش معروف: تأكيد", find(s, "sess.confirm"));
            assertTrue(text(s, "sess.confirm.warn").contains("غير موجود في قائمتنا"));
            assertFalse(sent("3|*999*9#"));
        } finally { replies.remove("*999*9#"); }
    }

    @Test public void t29_refusedCodeOffersCompanyWindowAfterConfirm() {
        Caller.placed.clear();
        replies.remove("*303#");
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            openServicesOn(s, "s3");
            click(s, "svc.نقاطي");
            waitText(s, "sess.error", "فشل");
            assertNotNull(find(s, "sess.retry"));
            click(s, "sess.dial");
            assertNotNull(find(s, "sess.confirm"));
            assertTrue(Caller.placed.isEmpty());
            click(s, "sess.confirm");
            assertTrue(Caller.placed.toString(), Caller.placed.contains("3|*303#"));
            shot("29-company-window");
        }
    }

    @Test public void t30_smsServiceIsPreparedNotSent() {
        RasedActivity.lastSms = null;
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            openServicesOn(s, "s3");
            click(s, "svc.group." + Services.G_SMS);
            Ussd.sent.clear();
            click(s, "svc.أنغامي يومي");
            assertTrue(text(s, "sess.confirm.code").contains("10700"));
            assertNull(RasedActivity.lastSms);
            click(s, "sess.confirm");
            assertEquals("10700|1", RasedActivity.lastSms);
            assertTrue(Ussd.sent.isEmpty());
            // المدار: قائمة خدماته غير
            click(s, "svc.line.s2");
            click(s, "svc.group.0");
            assertNotNull(find(s, "svc.قائمة الإنترنت"));
            assertNull("*000*0# انشال", find(s, "svc.الحصة الحالية"));
            assertNull(find(s, "svc.نقاطي"));
            shot("30-madar-services");
        }
    }

    /** تشغيل خدمة حارس (إمكانية الوصول) باش تقرا النافذة المقلّدة، والطلب يمشي من «الهاتف» (النافذة المقلّدة). */
    static void companyWindowOn() {
        // UiAutomation العادية توقف خدمات إمكانية الوصول وقت الاختبار: نبوها تخلّيها شغالة
        ui = ins.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        if (ly.emad.roam.GuardService.self == null) {
            shell("settings put secure enabled_accessibility_services ly.emad.roam/ly.emad.roam.GuardService");
            shell("settings put secure accessibility_enabled 1");
        }
        long end = SystemClock.uptimeMillis() + 20000;
        while (ly.emad.roam.GuardService.self == null && SystemClock.uptimeMillis() < end) SystemClock.sleep(200);
        assertNotNull("خدمة حارس ما اشتغلتش", ly.emad.roam.GuardService.self);
        ly.emad.roam.UssdWin.allowOwnForTest = true;
        ly.emad.roam.UssdWin.forceReady = null;
        ly.emad.roam.UssdWin.reads = 0;
        ly.emad.roam.UssdWin.closes = 0;
        ly.emad.roam.UssdWin.typed.clear();
        ly.emad.roam.FakeUssdActivity.visited.clear();
        ly.emad.roam.FakeUssdActivity.progressCancelled = 0;
        // «*121#|1» = رد *121*1# (نفس اللي ترد بيه الشركة لو كتبت 1 في قائمتها)
        ly.emad.roam.FakeUssdActivity.resolver = path -> {
            String[] p = path.split("\\|");
            String code = p[0];
            for (int i = 1; i < p.length; i++) code = code.substring(0, code.length() - 1) + "*" + p[i] + "#";
            String v = replies.get(code);
            return v == null || v.startsWith("ERR") ? null : v;
        };
    }

    static void companyWindowOff() {
        ly.emad.roam.UssdWin.allowOwnForTest = false;
        ly.emad.roam.UssdWin.forceReady = false;
        ly.emad.roam.UssdWin.disarm();
        ly.emad.roam.FakeUssdActivity.tree.clear();
        ly.emad.roam.FakeUssdActivity.second.clear();
        ly.emad.roam.FakeUssdActivity.resolver = null;
        ly.emad.roam.FakeUssdActivity.progressFirst = false;
        Ussd.fakeLocked = false;
        waitIdle();
    }

    static List<String> typed() { return new ArrayList<>(ly.emad.roam.UssdWin.typed); }

    static boolean visited(String path) { return ly.emad.roam.FakeUssdActivity.visited.contains(path); }

    /** ليبيانا: *121# ينطلب من الهاتف، حارس يقرا القائمة، ويكتب 1 (الرصيد والصلاحية) بس في نافذتها. */
    @Test public void t31_libyanaBalanceDialedAndReadFromCompanyWindow() {
        String keep1 = replies.get("*121*1#");
        replies.put("*121*1#", "رصيدك 9.350 د.ل صالح حتى " + date(40));
        Store.forget(ctx, "s3", Codes.BAL);
        try {
            companyWindowOn();
            // سامسونج تبين «جارٍ تشغيل رمز USSD…» بزر إلغاء قبل الرد: حارس ما يلمسهاش
            ly.emad.roam.FakeUssdActivity.progressFirst = true;
            try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
                waitIdle();
                Ussd.sent.clear();
                ly.emad.roam.UssdWin.typed.clear();
                ly.emad.roam.FakeUssdActivity.visited.clear();
                waitView(s, "line.refresh.s3", 8000);
                click(s, "line.refresh.s3");
                String b = waitText(s, "line.balance.s3", "9.350", 45000);
                assertTrue(b, b.contains("9.350"));
                assertTrue(sent("3|*121#"));
                assertTrue("كتب الخيار في النافذة", sent("3|*121# > 1"));
                assertFalse("من الهاتف ما يطلبش الكود المتسلسل", sent("3|*121*1#"));
                assertEquals("كتب 1 بس (الرصيد)", List.of("1"), typed());
                assertTrue(visited("*121#|1"));
                for (String x : new String[]{"*121#|2", "*121#|3", "*121#|4"}) assertFalse(x, visited(x));
                assertEquals("ما لمسش نافذة «جارٍ تشغيل»", 0, ly.emad.roam.FakeUssdActivity.progressCancelled);
                assertTrue("سكّر النوافذ", ly.emad.roam.UssdWin.closes >= 2);
                // الإنترنت *222# رده رسالة: انقرت وتسكّرت
                waitText(s, "line.data.s3", "1.1", 30000);
                shot("31-company-window");
            }
        } finally {
            companyWindowOff();
            replies.put("*121*1#", keep1);
            Store.forget(ctx, "s3", Codes.BAL);
        }
    }

    /** المدار: قائمة *000#، ونكتبوا «الحصة الحالية» بس (مش الباقات). */
    @Test public void t32_madarQuotaFromMenuWindowNeverPicksMoney() {
        String keep = replies.put("*000#", HIS_000);
        Store.forget(ctx, "s2", Codes.DATA);
        try {
            companyWindowOn();
            ly.emad.roam.FakeUssdActivity.tree.put("*000#|0", "متبقي 3.2 GB من 20 GB، تنتهي في " + date(15));
            try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
                waitIdle();
                Ussd.sent.clear();
                ly.emad.roam.UssdWin.typed.clear();
                ly.emad.roam.FakeUssdActivity.visited.clear();
                waitView(s, "line.refresh.s2", 8000);
                click(s, "line.refresh.s2");
                String d = waitText(s, "line.data.s2", "3.2", 45000);
                assertTrue(d, d.contains("3.2"));
                assertFalse(sentAny("2|*000*"));
                assertTrue(sent("2|*000# > 0"));
                assertEquals("0 بس", List.of("0"), typed());
                assertEquals("القائمة انطلبت مرة وحدة: " + Ussd.sent, 1, count("2|*000#"));
                for (int i = 1; i <= 6; i++) assertFalse("ما يختارش " + i, visited("*000#|" + i));
                shot("32-madar-window");
            }
        } finally {
            companyWindowOff();
            replies.put("*000#", keep);
            Store.forget(ctx, "s2", Codes.DATA);
        }
    }

    /** القائمة تغيّرت بين القراية والكتابة: ما يكتبش رقم ممكن يختار حاجة ثانية. */
    @Test public void t34_menuChangedNothingTyped() {
        String keep = replies.put("*000#", HIS_000);
        ly.emad.roam.FakeUssdActivity.second.put("*000#", "1:باقات\n2:بجوك\n7:الحصة الحالية\n0:ترقية 4G");
        Store.forget(ctx, "s2", Codes.DATA);
        Ussd.sameWindow = false;     // الطريقة البديلة (نعاودوا نطلبوا الكود): هي اللي ممكن القائمة تتغيّر فيها
        try {
            companyWindowOn();
            ly.emad.roam.FakeUssdActivity.second.put("*000#", "1:باقات\n2:بجوك\n7:الحصة الحالية\n0:ترقية 4G");
            try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
                waitIdle();
                ly.emad.roam.UssdWin.typed.clear();
                ly.emad.roam.FakeUssdActivity.visited.clear();
                waitView(s, "line.refresh.s2", 8000);
                click(s, "line.refresh.s2");
                String e = waitText(s, "line.error.s2", "تغيّرت قائمة", 45000);
                assertTrue(e, e.contains("لم أكتب"));
                assertTrue("ما كتبش شي", typed().isEmpty());
                for (int i = 0; i <= 7; i++) assertFalse("ما يختارش " + i, visited("*000#|" + i));
            }
        } finally {
            Ussd.sameWindow = true;
            companyWindowOff();
            replies.put("*000#", keep);
            Store.forget(ctx, "s2", Codes.DATA);
        }
    }

    /** خدمة فيها فلوس من الهاتف: تأكيد قبل الكود، خياراتها أزرار، تأكيد قبل كل خيار، وإلغاء ما يكتب شي. */
    @Test public void t35_serviceFromCompanyWindowOptionsAndConfirm() {
        replies.put("*555#", "اختر الباقة المطلوبة\n1. نت للكل\n2. لامحدودة\n3. طلاب بلس");
        replies.put("*555*1#", "باقة 10GB بسعر 10 د.ل لمدة 30 يوم\n1.تأكيد\n2.إلغاء");
        replies.put("*555*1*1#", "تم الاشتراك في باقة 10GB بنجاح");
        try {
            companyWindowOn();
            try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
                openServicesOn(s, "s3");
                click(s, "svc.group.1");
                Ussd.sent.clear();
                ly.emad.roam.UssdWin.typed.clear();
                ly.emad.roam.FakeUssdActivity.visited.clear();
                click(s, "svc.الاشتراك في باقات الإنترنت");
                assertNotNull("تأكيد قبل أول كود", find(s, "sess.confirm"));
                assertTrue(ly.emad.roam.FakeUssdActivity.visited.isEmpty());
                click(s, "sess.confirm");
                waitText(s, "sess.reply", "اختر الباقة", 30000);
                for (int i = 1; i <= 3; i++) assertNotNull("الخيار " + i, find(s, "sess.opt." + i));
                assertTrue("ما كتبش شي في القائمة", typed().isEmpty());
                click(s, "sess.opt.1");
                assertNotNull("تأكيد قبل الخيار", find(s, "sess.confirm"));
                click(s, "sess.cancel");
                SystemClock.sleep(1500);
                assertFalse("الإلغاء ما يكتبش", visited("*555#|1"));
                click(s, "sess.opt.1");
                click(s, "sess.confirm");
                waitText(s, "sess.reply", "بسعر 10", 30000);
                assertTrue(sent("3|*555# > 1"));
                click(s, "sess.opt.1");
                assertTrue("السعر في التأكيد", text(s, "sess.confirm.reply").contains("10GB"));
                assertFalse(visited("*555#|1|1"));
                click(s, "sess.confirm");
                waitText(s, "sess.reply", "تم الاشتراك", 30000);
                assertTrue(visited("*555#|1|1"));
                assertFalse("ما اختارش اللي ما اخترتهوش", visited("*555#|2") || visited("*555#|1|2"));
                shot("35-service-window");
            }
        } finally {
            companyWindowOff();
            for (String k : new String[]{"*555#", "*555*1#", "*555*1*1#"}) replies.remove(k);
        }
    }

    /** الجوال مقفول: ما يطلبش من الهاتف (النافذة تطلع على شاشة القفل)، وآخر قراية تقعد. */
    @Test public void t36_lockedPhoneWaits() {
        try {
            companyWindowOn();
            Ussd.fakeLocked = true;
            try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
                waitIdle();
                ly.emad.roam.FakeUssdActivity.visited.clear();
                waitView(s, "line.refresh.s2", 8000);
                click(s, "line.refresh.s2");
                String e = waitText(s, "line.error.s2", "مقفل", 20000);
                assertTrue(e, e.contains("افتحه"));
                assertTrue("ما انطلبش شي", ly.emad.roam.FakeUssdActivity.visited.isEmpty());
                assertTrue("آخر رصيد يقعد", text(s, "line.balance.s2").contains("18.750"));
            }
        } finally { companyWindowOff(); }
    }

    /** إمكانية الوصول لحارس مقفولة: الكود اللي رده قائمة يقول بالواضح شن يلزم بدل (-1) بس. */
    @Test public void t37_menuWithoutAccessibilitySaysWhatToDo() {
        String keep = replies.get("*121#");
        replies.put("*121#", "ERR:-1");
        Store.forget(ctx, "s3", Codes.BAL);
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            waitIdle();
            Store.forget(ctx, "s3", Codes.BAL);
            waitIdle();
            waitView(s, "line.refresh.s3", 8000);
            click(s, "line.refresh.s3");
            String e = waitText(s, "line.error.s3", "إمكانية الوصول", 20000);
            assertTrue(e, e.contains("قائمة"));
        } finally { replies.put("*121#", keep); waitIdle(); Store.forget(ctx, "s3", Codes.BAL); }
    }

    /** عماد: «حسب طلبي نضغط انا». الشاشة تنفتح وما ينطلب حتى كود، لين يضغط ↻. */
    @Test public void t38_nothingDialedUntilHeTaps() {
        RasedActivity.autoOnOpenForTest = false;
        try {
            waitIdle();
            for (Lines.Line l : Lines.all(ctx)) { Store.Snap sn = Store.snap(ctx, l.key()); sn.at = 1; Store.putSnap(ctx, l.key(), sn); }
            Ussd.sent.clear();
            try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
                SystemClock.sleep(4000);
                assertTrue("ما ينطلبش شي وحده: " + Ussd.sent, Ussd.sent.isEmpty());
                waitView(s, "line.refresh.s3", 8000);
                click(s, "line.refresh.s3");
                waitRefreshDone("s3");
                assertTrue("انطلب بعد الضغطة", sentAny("3|"));
                assertFalse("خط ثاني ما انطلبش", sentAny("2|"));
            }
        } finally { RasedActivity.autoOnOpenForTest = true; }
    }

    /** يستنى لين تحديث الخط يخلص (لين 45 ثانية)، ولو ما خلصش يقول وين وقف. */
    static void waitRefreshDone(String key) {
        long end = SystemClock.uptimeMillis() + 45000;
        Refresh.Progress p = Refresh.progressOf(key);
        while (SystemClock.uptimeMillis() < end) {
            p = Refresh.progressOf(key);
            if (p == null || !p.running()) { waitIdle(); return; }
            SystemClock.sleep(200);
        }
        throw new AssertionError("تحديث " + key + " ما خلصش: الخطوة " + p.step + " من " + p.total + " «" + p.label + "» " + p.code
                + " · المرسل: " + Ussd.sent);
    }

    /** ليبيانا *131# من جوال عماد: «1.استفسار 2.اللغة»، يختار استفسار ويقرا الدقايق. */
    @Test public void t39_inquiryWordPickedNotLanguage() {
        String keep = replies.get("*131#");
        replies.put("*131#", "1.استفسار\n2.اللغة");
        replies.put("*131*1#", "المتبقي 120 دقيقة و 50 رسالة");
        waitIdle();
        Store.forget(ctx, "s3", Codes.MIN);
        // بلا تحديث لما الشاشة تنفتح (زي عند عماد): زر ↻ يبان على طول
        RasedActivity.autoOnOpenForTest = false;
        waitRefreshDone("s3");
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            Ussd.sent.clear();
            // لو الشاشة انفتحت و«✓ تم» من التحديث اللي قبل: زر ↻ يرجع بعد 3 ثواني وحده
            long until = SystemClock.uptimeMillis() + 5000;
            while (find(s, "line.refresh.s3") == null && SystemClock.uptimeMillis() < until) SystemClock.sleep(200);
            if (find(s, "line.refresh.s3") == null) {
                StringBuilder b = new StringBuilder();
                for (String t : new String[]{"line.spin.s3", "line.done.s3", "line.balance.s3", "line.error.s3", "line.info.s3"}) b.append(t).append('=').append(find(s, t) != null ? text(s, t) + "✓" : "—").append(' ');
                Refresh.Progress p = Refresh.progressOf("s3");
                b.append(" progress=").append(p == null ? "null" : p.step + "/" + p.total + " running=" + p.running());
                throw new AssertionError("ما فيش ↻ لليبيانا: " + b);
            }
            click(s, "line.refresh.s3");
            waitText(s, "line.info.s3", "120 دقيقة", 30000);
            assertTrue(sent("3|*131*1#"));
            assertFalse("اللغة ما تنختارش", sent("3|*131*2#"));
        } finally { RasedActivity.autoOnOpenForTest = true; replies.put("*131#", keep); replies.remove("*131*1#"); waitIdle(); Store.forget(ctx, "s3", Codes.MIN); }
    }

    /** قائمة ما فيها خيار يناسب: ما يختارش شي، ويوري خياراتها كاملة في الكرت. */
    @Test public void t40_unknownMenuShowsAllItsOptions() {
        String keep = replies.put("*000#", HIS_000.replace("\n0:الحصة الحالية", ""));
        Store.forget(ctx, "s2", Codes.DATA);
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            waitIdle();
            Ussd.sent.clear();
            waitView(s, "line.refresh.s2", 8000);
            click(s, "line.refresh.s2");
            String e = waitText(s, "line.error.s2", "بجوك", 30000);
            assertTrue(e, e.contains("1 باقات") && e.contains("6 الإعدادات"));
            for (int i = 1; i <= 6; i++) assertFalse("ما يختارش " + i, sent("2|*000*" + i + "#"));
        } finally {
            replies.put("*000#", keep);
            Store.forget(ctx, "s2", Codes.DATA);
            waitIdle();
        }
    }

    /** تحديث خط فيه ثلاث أكواد من الهاتف: غطاء واحد بس، ما يطلعش ويختفي مع كل كود. */
    @Test public void t41_oneCoverForTheWholeRefresh() {
        String keep1 = replies.get("*121*1#");
        replies.put("*121*1#", "رصيدك 9.350 د.ل صالح حتى " + date(40));
        Store.forget(ctx, "s3", Codes.BAL);
        try {
            companyWindowOn();
            try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
                waitIdle();
                SystemClock.sleep(1500);
                ly.emad.roam.GuardService.ussdCovers = 0;
                Ussd.sent.clear();
                waitView(s, "line.refresh.s3", 8000);
                click(s, "line.refresh.s3");
                waitText(s, "line.balance.s3", "9.350", 45000);
                waitIdle();
                assertTrue("الثلاث أكواد انطلبوا: " + Ussd.sent, sent("3|*121#") && sent("3|*222#") && sent("3|*131#"));
                assertEquals("غطاء واحد", 1, ly.emad.roam.GuardService.ussdCovers);
                SystemClock.sleep(1500);
                assertFalse("الغطاء انشال في الآخر", ly.emad.roam.GuardService.self.ussdHeld());
            }
        } finally {
            companyWindowOff();
            replies.put("*121*1#", keep1);
            Store.forget(ctx, "s3", Codes.BAL);
        }
    }

    /** البطارية: حارس قاعد ما يسمعش أحداث الشاشات، ويسمعها بس وقت يقرا نافذة الشركة، وبعدها يطفيها. */
    @Test public void t42_eventsOnlyWhileWorking() {
        try {
            companyWindowOn();
            RasedActivity.autoOnOpenForTest = false;
            waitIdle();
            SystemClock.sleep(2500);
            ly.emad.roam.GuardService g = ly.emad.roam.GuardService.self;
            assertFalse("قاعد: ما يسمعش", g.listening());
            assertEquals(0, g.getServiceInfo().eventTypes);
            try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
                waitRefreshDone("s3");
                long until = SystemClock.uptimeMillis() + 5000;
                while (find(s, "line.refresh.s3") == null && SystemClock.uptimeMillis() < until) SystemClock.sleep(200);
                click(s, "line.refresh.s3");
                boolean heard = false;
                long end = SystemClock.uptimeMillis() + 20000;
                while (SystemClock.uptimeMillis() < end && !heard) { heard = g.listening(); SystemClock.sleep(50); }
                assertTrue("وقت نافذة الشركة يسمع", heard);
                waitRefreshDone("s3");
                SystemClock.sleep(2500);
                assertFalse("بعد ما خلص يطفي", g.listening());
            }
        } finally { RasedActivity.autoOnOpenForTest = true; companyWindowOff(); }
    }

    /** فحص الأكواد: يطلب أكواد الاستعلام بس، ويعلّم كل واحد، و«اعتمد اللي خدموا» يبدّل اللي ما خدمش بس. */
    @Test public void t33_codeCheckRunsInquiryOnlyAndKeepsWorking() {
        String keep = replies.remove("*111#");
        replies.put("*140#", "1.كلمني\n2.حولي\n4.الرصيد\n7.اللغة");
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            waitIdle();
            click(s, "home.codes");
            click(s, "codes.op.1");
            Ussd.sent.clear();
            click(s, "codes.check");
            waitView(s, "codes.check.use", 60000);
            String box = text(s, "codes.check.st.*111#");
            assertTrue(box, box.contains("✕"));
            assertTrue("النت", text(s, "codes.check.st.*000#").contains("✓"));
            assertTrue("قائمة *140#", text(s, "codes.check.st.*140#").contains("☰"));
            // ما طلب حتى كود فيه فلوس
            for (String x : new String[]{"2|*112", "2|*140*5#", "2|*140*4*4#", "2|*001#"}) assertFalse(x, sentAny(x));
            shot("33-code-check");
            click(s, "codes.check.use");
            assertEquals("النت خدم: يقعد", "*000#", Store.code(ctx, Codes.MADAR, Codes.DATA));
        } finally {
            replies.put("*111#", keep);
            replies.remove("*140#");
            Store.resetCodes(ctx, Codes.MADAR);
        }
    }

    // ------------------------------------------------------------------ 1.28: الحلقة الذهبية والقراية الأسرع (كل الأرقام وهمية)

    static ly.emad.roam.BalanceCover cover() { return ly.emad.roam.GuardService.self.balance(); }

    static String coverText() {
        AtomicReference<String> t = new AtomicReference<>("");
        ins.runOnMainSync(() -> t.set(cover().textForTest()));
        return t.get();
    }

    static boolean coverUp() {
        AtomicReference<Boolean> t = new AtomicReference<>(false);
        ins.runOnMainSync(() -> t.set(cover().visible()));
        return t.get();
    }

    static String waitCover(String want, long ms) {
        long end = SystemClock.uptimeMillis() + ms;
        String t = "";
        while (SystemClock.uptimeMillis() < end) {
            t = coverText();
            if (t.contains(want)) return t;
            SystemClock.sleep(40);
        }
        throw new AssertionError("الغطاء ما كتبش «" + want + "»، فيه: " + t);
    }

    static void waitCoverGone(long ms) {
        long end = SystemClock.uptimeMillis() + ms;
        while (coverUp() && SystemClock.uptimeMillis() < end) SystemClock.sleep(50);
        assertFalse("الغطاء ما انشالش: " + coverText(), coverUp());
    }

    /** لمسة حقيقية على زر «إيقاف» (مش performClick): الغطاء لازم يوصل اللمس للزر. */
    static void tapStop() {
        int[] p = null;
        long end = SystemClock.uptimeMillis() + 5000;
        while (p == null && SystemClock.uptimeMillis() < end) {
            AtomicReference<int[]> r = new AtomicReference<>();
            ins.runOnMainSync(() -> r.set(cover().stopCenterForTest()));
            p = r.get();
            if (p == null) SystemClock.sleep(50);
        }
        assertNotNull("زر «إيقاف» مش ظاهر", p);
        android.util.DisplayMetrics m = new android.util.DisplayMetrics();
        ctx.getSystemService(android.view.WindowManager.class).getDefaultDisplay().getRealMetrics(m);
        assertTrue("«إيقاف» تحت، قريب من الإبهام", p[1] > m.heightPixels * 0.8);
        long t = SystemClock.uptimeMillis();
        for (int a : new int[]{android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP}) {
            android.view.MotionEvent e = android.view.MotionEvent.obtain(t, SystemClock.uptimeMillis(), a, p[0], p[1], 0);
            e.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            assertTrue(ui.injectInputEvent(e, true));
            e.recycle();
        }
    }

    interface Body { void run(ActivityScenario<RasedActivity> s) throws Exception; }

    /** شاشة رصيد مفتوحة ونافذة الشركة شغالة، وما ينطلب شي لين نضغطوا ↻. */
    static void reading(Body b) {
        String keep1 = replies.get("*121*1#");
        replies.put("*121*1#", "رصيدك 9.350 د.ل صالح حتى " + date(40));
        Store.forget(ctx, "s3", Codes.BAL);
        RasedActivity.autoOnOpenForTest = false;
        try {
            companyWindowOn();
            waitIdle();
            try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
                waitCoverGone(5000);
                Ussd.sent.clear();
                ly.emad.roam.UssdWin.typed.clear();
                ly.emad.roam.FakeUssdActivity.visited.clear();
                waitView(s, "line.refresh.s3", 8000);
                b.run(s);
            }
        } catch (Exception e) {
            throw new AssertionError(e);
        } finally {
            Ussd.fakeDelay = 250;
            Ussd.TIMEOUT_MS = 35_000;
            Ussd.fakeAirplane = false;
            ly.emad.roam.BalanceCover.SLOW_MS = 10_000;
            ly.emad.roam.BalanceCover.STUCK_MS = 180_000;
            ly.emad.roam.BalanceCover.forceAnim = null;
            RasedActivity.autoOnOpenForTest = true;
            waitIdle();
            companyWindowOff();
            replies.put("*121*1#", keep1);
            Store.forget(ctx, "s3", Codes.BAL);
        }
    }

    static int count(String x) {
        int n = 0;
        synchronized (Ussd.sent) { for (String y : Ussd.sent) if (y.equals(x)) n++; }
        return n;
    }

    /** الرصيد من قائمة *121#: يكتب 1 في نفس النافذة، والكود ينطلب مرة وحدة بس (كان ينطلب مرتين). */
    @Test public void t50_menuPickedInTheSameWindow() {
        reading(s -> {
            ly.emad.roam.FakeUssdActivity.progressFirst = true;
            click(s, "line.refresh.s3");
            waitRefreshDone("s3");
            waitText(s, "line.balance.s3", "9.350", 8000);
            assertEquals("*121# مرة وحدة: " + Ussd.sent, 1, count("3|*121#"));
            assertEquals(List.of("1"), typed());
            assertTrue(sent("3|*121# > 1"));
            assertEquals("ما لمسش «جارٍ تشغيل»", 0, ly.emad.roam.FakeUssdActivity.progressCancelled);
        });
    }

    /** نفس النافذة ما نفعتش (خطأ شبكة): يعاود يطلب الكود ويكتب نفس الخيار، والرصيد يوصل. */
    @Test public void t51_sameWindowFailsThenDialsAgain() {
        reading(s -> {
            ly.emad.roam.FakeUssdActivity.tree.put("*121#|1", "خطأ في الاتصال أو رمز MMI غير صالح.");
            ly.emad.roam.FakeUssdActivity.second.put("*121#|1", "رصيدك 9.350 د.ل");
            click(s, "line.refresh.s3");
            waitRefreshDone("s3");
            waitText(s, "line.balance.s3", "9.350", 8000);
            assertEquals("انطلب مرتين: " + Ussd.sent, 2, count("3|*121#") + count("3|*121# > 1") - 1);
            assertEquals(List.of("1", "1"), typed());
        });
    }

    /** كود انطلب بسرعة ورا اللي قبله والشبكة ردت بخطأ MMI: يعاوده مرة وحدة، والرقم يوصل. */
    @Test public void t52_tooFastCodeIsRetriedOnce() {
        reading(s -> {
            ly.emad.roam.FakeUssdActivity.tree.put("*222#", "خطأ في الاتصال أو رمز MMI غير صالح.");
            ly.emad.roam.FakeUssdActivity.second.put("*222#", "الرصيد المتبقي من باقتك 1.1GB صالحة حتى " + date(12));
            click(s, "line.refresh.s3");
            waitRefreshDone("s3");
            waitText(s, "line.data.s3", "1.1", 8000);
            assertEquals(2, count("3|*222#"));
        });
    }

    /** الحلقة: اسم الشركة، شن ينطلب، كل رقم ينزل قبل ما يكمل الباقي، وفي الآخر الوقت مقسوم. وبخط تجوال. */
    @Test public void t53_coverShowsEachValueAsItIsRead() {
        reading(s -> {
            Ussd.fakeDelay = 1500;
            click(s, "line.refresh.s3");
            String a = waitCover("نطلب الرصيد…", 8000);
            assertTrue(a, a.contains("حارس يقرأ رصيد خطوطك") && a.contains("ليبيانا") && a.contains("1 من 3"));
            assertFalse("الاسم حارس مش إدارة", a.contains("إدارة"));
            assertFalse("مازال ما انقراش شي", a.contains("9.350"));
            shot("53-1-start");
            String m = waitCover("نطلب الإنترنت المتبقي…", 20000);
            assertTrue("الرصيد نزل قبل ما يكمل الباقي: " + m, m.contains("الرصيد=9.350 د.ل") && m.contains("الصلاحية=") && m.contains("2 من 3"));
            assertFalse(m, m.contains("الدقائق="));
            shot("53-2-landed");
            AtomicReference<Typeface[]> f = new AtomicReference<>();
            ins.runOnMainSync(() -> f.set(cover().fontsForTest()));
            assertEquals("تجوال العريض", ctx.getResources().getFont(ly.emad.roam.R.font.tajawal_bold), f.get()[0]);
            assertEquals("تجوال", ctx.getResources().getFont(ly.emad.roam.R.font.tajawal_medium), f.get()[1]);
            String z = waitCover("استغرقت", 20000);
            assertTrue(z, z.contains("رد الشركة") && z.contains("· حارس "));
            assertTrue(z, z.contains("الإنترنت المتبقي=1.1 ج.ب") && z.contains("الدقائق=140 دقيقة · 50 رسالة"));
            Bitmap b = ui.takeScreenshot();
            save(b, "53-3-done");
            waitCoverGone(5000);
            // نفس الوقت مكتوب في الكرت، والمجموع يطلع صح
            String t = waitText(s, "line.took.s3", "استغرقت", 5000);
            java.util.regex.Matcher x = java.util.regex.Pattern.compile("استغرقت ([\\d.]+) ث · رد الشركة ([\\d.]+) ث · حارس ([\\d.]+) ث").matcher(t);
            assertTrue(t, x.find());
            assertEquals(Double.parseDouble(x.group(1)), Double.parseDouble(x.group(2)) + Double.parseDouble(x.group(3)), 0.051);
            assertTrue("3 أكواد وكل رد 1.5 ث على الأقل: " + t, Double.parseDouble(x.group(2)) >= 4.5);
        });
    }

    static void save(Bitmap b, String name) {
        if (b == null) return;
        File dir = new File(ctx.getExternalFilesDir(null), "shots");
        dir.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        catch (Exception e) { Log.w(T, "save", e); }
    }

    /** وقتنا نحنا (من غير رد الشركة) أقل من 4.5 ثانية اللي كانت ثابتة قبل، في قراءة 3 أكواد فيها قائمة. */
    @Test public void t54_ourShareIsShorterThanTheOldFixedWaits() {
        reading(s -> {
            click(s, "line.refresh.s3");
            waitRefreshDone("s3");
            Store.Snap n = Store.snap(ctx, "s3");
            Log.i(T, "BENCH read took=" + n.tookMs + " operator=" + n.opMs + " app=" + (n.tookMs - n.opMs));
            assertTrue("انقاس", n.tookMs > 0 && n.opMs > 0 && n.opMs <= n.tookMs);
            assertTrue("وقت حارس " + (n.tookMs - n.opMs), n.tookMs - n.opMs < 4500);
        });
    }

    /** الشركة تأخرت: برتقالي «الشبكة بطيئة»، ولما ترد يرجع ذهبي ويكمل. */
    @Test public void t55_slowNetworkTurnsOrangeThenRecovers() {
        reading(s -> {
            ly.emad.roam.BalanceCover.SLOW_MS = 1200;
            Ussd.fakeDelay = 3500;
            click(s, "line.refresh.s3");
            waitCover("الشبكة بطيئة · بانتظار رد ليبيانا", 8000);
            assertEquals(1, cover().state());
            shot("55-slow");
            Ussd.fakeDelay = 250;
            waitCover("استغرقت", 30000);
            assertEquals(2, cover().state());
            waitCoverGone(5000);
        });
    }

    /** الشركة ما ردتش: علامة حمرا بالسبب، وآخر قراية تقعد في الكرت، وما يعلقش. */
    @Test public void t56_noReplyIsRedAndKeepsLastReading() {
        reading(s -> {
            click(s, "line.refresh.s3");
            waitRefreshDone("s3");
            waitCoverGone(5000);
            long old = Store.snap(ctx, "s3").at;
            Ussd.TIMEOUT_MS = 2000;
            Ussd.fakeDelay = 600_000;
            waitView(s, "line.refresh.s3", 8000);
            click(s, "line.refresh.s3");
            String t = waitCover("لم ترد الشركة", 40000);
            assertTrue(t, t.contains("تبقى آخر قراءة"));
            assertEquals(3, cover().state());
            save(ui.takeScreenshot(), "56-no-reply");
            waitCoverGone(5000);
            assertEquals("وقت آخر قراية ما تبدلش", old, Store.snap(ctx, "s3").at);
            assertTrue(waitText(s, "line.balance.s3", "9.350", 8000).contains("9.350"));
            assertTrue(waitText(s, "line.error.s3", "لم ترد", 8000).contains("آخر قراءة"));
        });
    }

    /** «إيقاف» بلمسة حقيقية وسط الطلب: «جارٍ تشغيل» تتلغى، ما ينطلب حتى كود بعدها، والتحديث الجاي يخدم. */
    @Test public void t57_stopMidwayCancelsAndNothingElseIsDialed() {
        reading(s -> {
            ly.emad.roam.FakeUssdActivity.progressFirst = true;
            click(s, "line.refresh.s3");
            waitCover("نطلب الإنترنت المتبقي…", 20000);
            long end = SystemClock.uptimeMillis() + 5000;
            while (!sent("3|*222#") && SystemClock.uptimeMillis() < end) SystemClock.sleep(20);
            SystemClock.sleep(700);          // نافذة «جارٍ تشغيل» قدامنا توا
            tapStop();
            waitCover(Ussd.STOPPED, 3000);
            save(ui.takeScreenshot(), "57-stopped");
            waitCoverGone(4000);
            waitIdle();
            assertTrue("نافذة الشركة تلغت", ly.emad.roam.FakeUssdActivity.progressCancelled >= 1);
            assertFalse("كود الدقايق ما انطلبش: " + Ussd.sent, sent("3|*131#"));
            assertTrue(waitText(s, "line.error.s3", Ussd.STOPPED, 5000), true);
            assertTrue("اللي انقرا قبل الإيقاف يقعد", text(s, "line.balance.s3").contains("9.350"));
            // نافذة الشركة ما قعدتش قدامه: شاشة رصيد هي اللي فوق
            assertTrue(shell("dumpsys activity activities").replace("\n", " ").matches(".*(topResumedActivity|mResumedActivity|ResumedActivity)[^}]*RasedActivity.*"));
            ly.emad.roam.FakeUssdActivity.progressFirst = false;
            waitView(s, "line.refresh.s3", 8000);
            click(s, "line.refresh.s3");
            waitRefreshDone("s3");
            assertEquals("", Store.snap(ctx, "s3").error);
        });
    }

    /** «إيقاف» وسط «تحديث الكل»: الخط الثاني ما ينطلبش. */
    @Test public void t58_stopInRefreshAllSkipsTheOtherLine() {
        reading(s -> {
            Ussd.fakeDelay = 1500;
            click(s, "btn.refresh");
            waitCover("نطلب الرصيد…", 8000);
            tapStop();
            waitCoverGone(6000);
            waitIdle();
            SystemClock.sleep(1500);
            assertFalse("خط المدار ما انطلبش: " + Ussd.sent, sentAny("2|"));
            assertNotNull("زر التحديث رجع", find(s, "line.refresh.s2"));
        });
    }

    /** البطارية: الحلقة ترسم وهي ظاهرة بس، وتوقف أول ما تنشال. ولو الحركة مطفية في الجوال ما تتحركش أصلا. */
    @Test public void t59_drawsOnlyWhileVisibleAndRespectsMotionSetting() {
        reading(s -> {
            Ussd.fakeDelay = 2500;
            ly.emad.roam.BalanceCover.forceAnim = true;
            click(s, "line.refresh.s3");
            waitCover("نطلب الرصيد…", 8000);
            int f0 = ly.emad.roam.BalanceCover.frames;
            SystemClock.sleep(1500);
            int f1 = ly.emad.roam.BalanceCover.frames;
            assertTrue("تتحرك وهي ظاهرة: " + (f1 - f0), f1 - f0 >= 5);
            waitRefreshDone("s3");
            waitCoverGone(5000);
            int f2 = ly.emad.roam.BalanceCover.frames;
            SystemClock.sleep(2000);
            assertEquals("بعد ما انشالت: ولا رسمة", f2, ly.emad.roam.BalanceCover.frames);
            ly.emad.roam.BalanceCover.forceAnim = false;
            waitView(s, "line.refresh.s3", 8000);
            click(s, "line.refresh.s3");
            waitCover("نطلب الرصيد…", 8000);
            SystemClock.sleep(300);
            int f3 = ly.emad.roam.BalanceCover.frames;
            SystemClock.sleep(1500);
            assertTrue("الحركة مطفية: ثابتة " + (ly.emad.roam.BalanceCover.frames - f3), ly.emad.roam.BalanceCover.frames - f3 <= 2);
            waitRefreshDone("s3");
        });
    }

    /** خطين من نفس الشركة: الغطاء يكتب اسم الخط، وكل كود يمشي من شريحته، والخط اللي خلص يقعد في سطر. */
    @Test public void t60_twoLinesSameOperatorAreNamed() {
        List<Lines.Line> keep = Lines.fake;
        Lines.fake = new ArrayList<>(Arrays.asList(
                line(3, Codes.LIBYANA, "شغل", "0920000002", false),
                line(4, Codes.LIBYANA, "الحوش", "0920000003", false)));
        try {
            reading(s -> {
                Ussd.fakeDelay = 900;
                click(s, "btn.refresh");
                String a = waitCover("شغل", 8000);
                assertTrue(a, a.contains("ليبيانا"));
                String b = waitCover("الحوش", 40000);
                assertTrue("الخط الأول في سطر واحد: " + b, b.contains("شغل=9.350 د.ل · 1.1 ج.ب"));
                shot("60-two-lines");
                waitCover("استغرقت", 40000);
                waitRefreshDone("s4");
                for (String c : new String[]{"*121#", "*222#", "*131#"}) { assertEquals(1, count("3|" + c)); assertEquals(1, count("4|" + c)); }
                waitCoverGone(5000);
            });
        } finally { Lines.fake = keep; }
    }

    /** الغطاء علق بلا أي تحديث: ينشال وحده والقراءة توقف، وما يقعدش فوق الشاشة. */
    @Test public void t61_stuckCoverRemovesItself() {
        reading(s -> {
            ly.emad.roam.BalanceCover.STUCK_MS = 1500;
            Ussd.fakeDelay = 600_000;
            click(s, "line.refresh.s3");
            waitCover("نطلب الرصيد…", 8000);
            waitCoverGone(5000);
            waitRefreshDone("s3");
            assertFalse(ly.emad.roam.GuardService.self.ussdHeld());
            assertFalse(sent("3|*222#"));
        });
    }

    /** وضع الطيران والجوال مقفول: السبب يبان في الغطاء على طول، وما ينطلب شي. */
    @Test public void t62_airplaneAndLockedSayWhyAtOnce() {
        reading(s -> {
            Ussd.fakeAirplane = true;
            click(s, "line.refresh.s3");
            waitCover(Ussd.AIRPLANE, 5000);
            waitCoverGone(5000);
            Ussd.fakeAirplane = false;
            Ussd.fakeLocked = true;
            waitView(s, "line.refresh.s3", 8000);
            click(s, "line.refresh.s3");
            waitCover("الهاتف مقفل", 5000);
            waitCoverGone(5000);
            assertTrue("ما انطلبش شي: " + Ussd.sent, Ussd.sent.isEmpty());
            assertTrue(ly.emad.roam.FakeUssdActivity.visited.isEmpty());
        });
    }

    /** بدت عملية قفل وحارس يقرا: القراءة توقف وغطاها ينشال على طول، باش ما يغطيش على شاشة القفل. */
    @Test public void t63_lockOperationDropsTheReading() {
        reading(s -> {
            Ussd.fakeDelay = 2500;
            click(s, "line.refresh.s3");
            waitCover("نطلب الرصيد…", 8000);
            java.lang.reflect.Method m = ly.emad.roam.GuardService.class.getDeclaredMethod("dropRead");
            m.setAccessible(true);
            AtomicReference<Exception> bad = new AtomicReference<>();
            ins.runOnMainSync(() -> { try { m.invoke(ly.emad.roam.GuardService.self); } catch (Exception e) { bad.set(e); } });
            assertNull(bad.get());
            assertFalse(coverUp());
            waitRefreshDone("s3");
            assertFalse(sent("3|*222#"));
        });
    }

    /** مكالمة رنت وحارس يقرا: الغطاء ينشال على طول وما ينطلب شي بعدها. */
    @Test public void t64_incomingCallDropsTheCover() {
        reading(s -> {
            Ussd.fakeDelay = 3000;
            click(s, "line.refresh.s3");
            waitCover("نطلب الرصيد…", 8000);
            ly.emad.roam.BalanceCover.fakeRinging = true;
            try { waitCoverGone(2000); } finally { ly.emad.roam.BalanceCover.fakeRinging = false; }
            waitRefreshDone("s3");
            assertFalse(sent("3|*222#"));
            assertFalse(ly.emad.roam.GuardService.self.ussdHeld());
        });
    }

    /** خط عليه باقة: *000# يفتح القائمة، يكتب 0 في نفس النافذة، ويطلب مرة وحدة. */
    @Test public void t65_menuTypesZeroOnce() {
        String keep = replies.put("*000#", HIS_000);
        replies.put("*000*0#", MADAR_0000);
        try {
            reading(s -> {
                ly.emad.roam.FakeUssdActivity.tree.put("*000#|0", "حصتك الحالية: متبقي 6.1 GB من 20 GB، تنتهي في " + date(8));
                waitView(s, "line.refresh.s2", 8000);
                click(s, "line.refresh.s2");
                waitCover("الإنترنت المتبقي=6.1 ج.ب", 30000);
                save(ui.takeScreenshot(), "65-madar-quota");
                waitRefreshDone("s2");
                waitText(s, "line.data.s2", "6.1 ج.ب من 20 ج.ب", 8000);
                assertEquals(List.of("0"), typed());
                assertEquals("مرة وحدة: " + Ussd.sent, 1, count("2|*000#"));
                assertFalse("*000*0# ما ينطلبش أبدًا", sentAny("2|*000*"));
                Store.Snap n = Store.snap(ctx, "s2");
                assertEquals("", n.error);
                assertFalse(n.noNet);
                assertEquals("*000# › 0", n.rawCode);
            });
        } finally { replies.put("*000#", keep); replies.remove("*000*0#"); }
    }

    /** الشركة رفضت 0 في نفس النافذة: يعاود يطلب القائمة ويكتب 0 بس، ولا خيار ثاني. */
    @Test public void t66_zeroRefusedThenTypedAgain() {
        String keep = replies.put("*000#", HIS_000);
        try {
            reading(s -> {
                ly.emad.roam.FakeUssdActivity.tree.put("*000#|0", "خطأ في الاتصال أو رمز MMI غير صالح.");
                ly.emad.roam.FakeUssdActivity.second.put("*000#|0", "حصتك الحالية: متبقي 4.5 GB من 20 GB");
                waitView(s, "line.refresh.s2", 8000);
                click(s, "line.refresh.s2");
                waitRefreshDone("s2");
                waitText(s, "line.data.s2", "4.5", 8000);
                assertEquals(List.of("0", "0"), typed());
                for (int i = 1; i <= 6; i++) assertFalse("ما يختارش " + i, visited("*000#|" + i));
            });
        } finally { replies.put("*000#", keep); }
    }

    /** قائمة *000# في صفحة الخدمات: زر الخيار 0 يخدم، و«ترقية 4G» ما تنبعتش إلا بتأكيد. */
    @Test public void t67_menuScreenOptionZeroAndUpgradeAsks() {
        String keep = replies.put("*000#", HIS_000);
        replies.put("*000*0#", "حصتك الحالية: متبقي 7.4 GB من 20 GB");
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            openServicesOn(s, "s2");
            Ussd.sent.clear();
            click(s, "svc.قائمة الإنترنت");
            waitText(s, "sess.reply", "الحصة الحالية");
            for (int i = 0; i <= 6; i++) assertNotNull("الخيار " + i, find(s, "sess.opt." + i));
            click(s, "sess.opt.4");
            assertNotNull("ترقية 4G: تأكيد", find(s, "sess.confirm"));
            click(s, "sess.cancel");
            assertFalse(sentAny("2|*000*4"));
            shot("67-menu-zero");
            click(s, "sess.opt.0");
            waitText(s, "sess.reply", "7.4 GB");
            assertTrue(sent("2|*000*0#"));
        } finally { replies.put("*000#", keep); replies.remove("*000*0#"); }
    }

    /**
     * ردود خط المدار الحقيقية (صور 24 ديسمبر): *000*0# = قائمة شراء، *000# = القائمة، و0 = «ليس لديك اشتراك انترنت».
     * إجابة صحيحة: تنكتب كما هي، والحصة القديمة تتمسح، بلا خطأ وبلا تنبيه.
     */
    @Test public void t68_noPlanIsAnAnswerNotAFailure() {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        String keep = replies.put("*000#", HIS_000), bal = replies.put("*111#", "رصيدك الحالي 31.250 د.ل صالح حتى " + date(400));
        replies.put("*000*0#", MADAR_0000);
        try {
            // كانت عليه باقة قبل
            Store.Snap was = new Store.Snap();
            was.r.dataMb = 500.0; was.r.dataTotalMb = 20480.0; was.r.expiry = "2020-01-01"; was.at = System.currentTimeMillis() - 86_400_000L;
            Store.putSnap(ctx, "s2", was);
            nm.cancelAll();
            reading(s -> {
                ly.emad.roam.FakeUssdActivity.tree.put("*000#|0", NO_PLAN);
                waitView(s, "line.refresh.s2", 8000);
                click(s, "line.refresh.s2");
                waitCover("الإنترنت=لا يوجد اشتراك إنترنت", 30000);
                waitCover("استغرقت", 15000);
                assertFalse(coverText(), coverText().contains("لا تحتوي"));
                save(ui.takeScreenshot(), "68-no-plan-cover");
                waitRefreshDone("s2");
                waitCoverGone(15000);
                waitText(s, "line.data.s2", "لا يوجد اشتراك إنترنت", 8000);
                assertNull("بلا سطر أحمر", find(s, "line.error.s2"));
                shot("68-no-plan-card");
                assertEquals(List.of("0"), typed());
                assertFalse("*000*0# ما ينطلبش", sentAny("2|*000*"));
                Store.Snap n = Store.snap(ctx, "s2");
                assertTrue(n.noNet);
                assertNull(n.r.dataMb);
                assertEquals("", n.error);
                assertEquals(31.25, n.r.balance, 1e-6);
                assertNotNull("صلاحية الخط تقعد", n.r.expiry);
                assertFalse(n.r.expiry.startsWith("2020"));
                assertEquals("بلا تنبيه", 0, nm.getActiveNotifications().length);
                String info = text(s, "line.info.s2");
                assertTrue(info, info.contains("صلاحية الخط") && info.matches("(?s).*20\\d\\d.*"));
                click(s, "line.s2");
                waitText(s, "detail.balance", "31.250");
                shot("68-no-plan-detail");
                // اشترك في باقة: الحصة ترجع
                ly.emad.roam.FakeUssdActivity.tree.put("*000#|0", "حصتك الحالية: متبقي 9 GB من 10 GB، تنتهي في " + date(20));
                refreshLine(1);
                n = Store.snap(ctx, "s2");
                assertFalse(n.noNet);
                assertEquals(9 * 1024, n.r.dataMb, 1e-6);
            });
        } finally { replies.put("*000#", keep); replies.put("*111#", bal); replies.remove("*000*0#"); nm.cancelAll(); }
    }

    /** نافذة رد الكود اللي قبله ما تسكّرتش: ما تنقراش كأنها رد الكود الجديد (هذا سبب «قائمة *000#: 1 الباقات الاساسية، 2 باقات 5G»). */
    @Test public void t69_previousWindowIsNeverReadAsNextReply() {
        String keep = replies.put("*000#", HIS_000), bal = replies.put("*111#", "رصيدك الحالي 31.250 د.ل صالح حتى " + date(400));
        try {
            reading(s -> {
                ly.emad.roam.FakeUssdActivity.tree.put("*000#|0", NO_PLAN);
                ly.emad.roam.FakeUssdActivity.stickyCode = "*111#";
                ly.emad.roam.FakeUssdActivity.stickyMs = 3000;
                Ussd.fakeDelay = 2500;
                waitView(s, "line.refresh.s2", 8000);
                click(s, "line.refresh.s2");
                waitRefreshDone("s2");
                Store.Snap n = Store.snap(ctx, "s2");
                assertTrue("انقرا رد *000#: " + n.raw + " | " + n.error, n.noNet);
                assertEquals(31.25, n.r.balance, 1e-6);
                assertEquals(List.of("0"), typed());
            });
        } finally { ly.emad.roam.FakeUssdActivity.stickyCode = null; replies.put("*000#", keep); replies.put("*111#", bal); }
    }

    /** أكواد فيديو 25 ديسمبر: غير المؤكد يقول إنه غير مؤكد، وما ينبعت شي قبل التأكيد، والرسالة تتجهز بس. */
    @Test public void t70_videoCodesAskFirstAndSayUnsure() {
        replies.put("*121*1*1#", "رقمك 0920000000 ورصيدك 4.200 د.ل");
        replies.put("*121*3*3*1#", "1.عند الإغلاق\n2.عند الإغلاق والانشغال");
        RasedActivity.lastSms = null;
        try (ActivityScenario<RasedActivity> s = ActivityScenario.launch(RasedActivity.class)) {
            openServicesOn(s, "s3");
            click(s, "svc.group." + Services.G_INQ);
            Ussd.sent.clear();
            shot("70a-inquiry-list");
            click(s, "svc.رقمك ورصيدك");
            assertTrue(text(s, "sess.confirm.warn"), text(s, "sess.confirm.warn").contains("لم نجد هذا الكود في موقع ليبيانا"));
            assertTrue(text(s, "sess.confirm.code").contains("*121*1*1#"));
            assertFalse(sentAny("3|*121*1*1"));
            shot("70b-unsure-confirm");
            click(s, "sess.cancel");
            assertFalse("إلغاء: ما ينبعتش شي", sentAny("3|*121*1*1"));
            // نفس الكود مكتوب باليد: نفس السؤال
            type(s, "svc.typed", "*121*1*1#");
            click(s, "svc.typed.go");
            assertTrue(text(s, "sess.confirm.warn").contains("لم نجد هذا الكود"));
            assertFalse(sentAny("3|*121*1*1"));
            click(s, "sess.confirm");
            waitText(s, "sess.reply", "4.200");
            assertTrue(sent("3|*121*1*1#"));
            s.onActivity(RasedActivity::onBackPressed);
            SystemClock.sleep(300);
            // 4 إلى 130: رسالة جاهزة، وما تنبعتش وحدها
            click(s, "svc.هل تدعم الشريحة 4G؟");
            assertTrue(text(s, "sess.confirm.warn").contains("لم نجد هذا الكود"));
            assertTrue(text(s, "sess.confirm.code").contains("130"));
            assertNull(RasedActivity.lastSms);
            click(s, "sess.confirm");
            assertEquals("130|4", RasedActivity.lastSms);
            // تنبيه المكالمات الفائتة: مدفوع، وكل خطوة بتأكيد
            click(s, "svc.group." + Services.G_CMD);
            shot("70c-commands-list");
            click(s, "svc.نوع تنبيه المكالمات الفائتة");
            assertTrue(text(s, "sess.confirm.warn").contains("مدفوعة"));
            assertFalse(sentAny("3|*121*3*3"));
            click(s, "sess.confirm");
            waitText(s, "sess.reply", "عند الإغلاق");
            click(s, "sess.opt.1");
            assertNotNull("الخيار بتأكيد زادة", find(s, "sess.confirm"));
            assertFalse(sent("3|*121*3*3*1*1#"));
            click(s, "sess.cancel");
            s.onActivity(RasedActivity::onBackPressed);
            SystemClock.sleep(300);
            click(s, "svc.أنا متاح الآن");
            assertTrue(text(s, "sess.confirm.code").contains("*121*3*3*2#"));
            click(s, "sess.cancel");
            assertFalse(sent("3|*121*3*3*2#"));
            // المدار: ما فيهش أكواد ليبيانا
            click(s, "svc.line.s2");
            click(s, "svc.group.0");
            assertNull(find(s, "svc.رقمك ورصيدك"));
            assertNull(find(s, "svc.هل تدعم الشريحة 4G؟"));
        } finally { replies.remove("*121*1*1#"); replies.remove("*121*3*3*1#"); }
    }
}
