package ly.emad.rased;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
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
public class DeviceTest {
    static final String T = "RasedTest";
    static Instrumentation ins;
    static UiAutomation ui;
    static Context ctx;
    static final Map<String, String> replies = new ConcurrentHashMap<>();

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
            shell("pm grant ly.emad.rased android.permission." + p);
        shell("settings put global window_animation_scale 0");
        Lines.fake = new ArrayList<>(Arrays.asList(
                line(3, Codes.LIBYANA, "Libyana", "0920000002", false),
                line(2, Codes.MADAR, "ALMADAR", "0910000001", true)));
        replies.put("*111#", "رصيدك الحالي 18.750 د.ل صالح حتى " + date(9));
        replies.put("*155#", "باقة نت: متبقي 7.4 GB من 20 GB، تنتهي في " + date(9));
        replies.put("*121#", "رصيدك 4.200 د.ل");
        replies.put("*222#", "الرصيد المتبقي من باقتك 1.1GB صالحة حتى " + date(12));
        replies.put("*131#", "المتبقي 140 دقيقة و 50 رسالة");
        replies.put("*777#", "1. باقات الإنترنت\n2. الرصيد\n3. خدمات أخرى");
        Ussd.fake = (sub, code) -> {
            if (code.startsWith("*112*")) return "تم شحن رصيدك بقيمة 20 د.ل بنجاح. رصيدك الآن 38.750 د.ل";
            if (code.startsWith("*120*")) return "عملية الشحن تمت بنجاح";
            return replies.get(code);
        };
        Store.reset(ctx);
        Store.setCode(ctx, Codes.MADAR, Codes.DATA, "*155#");
    }

    @AfterClass public static void tearDown() { Ussd.fake = null; Lines.fake = null; }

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

    static MainActivity act(ActivityScenario<MainActivity> s) {
        AtomicReference<MainActivity> a = new AtomicReference<>();
        s.onActivity(a::set);
        return a.get();
    }

    static View find(ActivityScenario<MainActivity> s, String tag) {
        AtomicReference<View> v = new AtomicReference<>();
        s.onActivity(a -> v.set(a.getWindow().getDecorView().findViewWithTag(tag)));
        return v.get();
    }

    static String text(ActivityScenario<MainActivity> s, String tag) {
        AtomicReference<String> t = new AtomicReference<>();
        s.onActivity(a -> {
            View v = a.getWindow().getDecorView().findViewWithTag(tag);
            t.set(v instanceof TextView ? ((TextView) v).getText().toString() : null);
        });
        return t.get();
    }

    /** يستنى لين النص في الفيو يحتوي على want (لين 12 ثانية). */
    static String waitText(ActivityScenario<MainActivity> s, String tag, String want) {
        long end = SystemClock.uptimeMillis() + 12000;
        String t = null;
        while (SystemClock.uptimeMillis() < end) {
            t = text(s, tag);
            if (t != null && t.contains(want)) return t;
            SystemClock.sleep(200);
        }
        throw new AssertionError("«" + tag + "» ما وصلش «" + want + "»، النص: " + t);
    }

    static void click(ActivityScenario<MainActivity> s, String tag) {
        AtomicReference<Boolean> ok = new AtomicReference<>(false);
        s.onActivity(a -> {
            View v = a.getWindow().getDecorView().findViewWithTag(tag);
            if (v != null) { v.performClick(); ok.set(true); }
        });
        assertTrue("ما لقيتش «" + tag + "»", ok.get());
        SystemClock.sleep(400);
    }

    static void type(ActivityScenario<MainActivity> s, String tag, String value) {
        s.onActivity(a -> ((EditText) a.getWindow().getDecorView().findViewWithTag(tag)).setText(value));
        SystemClock.sleep(200);
    }

    static void dialogYes(ActivityScenario<MainActivity> s) {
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

    @Test public void t01_firstOpenAsksCodesAndShowsRoamingLine() {
        Ussd.sent.clear();
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            waitText(s, "hero.balance", "18.750");
            waitText(s, "hero.data", "7.4 قيقا من 20 قيقا");
            assertNotNull(text(s, "hero.expiry"));
            assertTrue(text(s, "hero.expiry").contains("باقي 9 أيام"));
            // كل الأكواد انطلبت كل واحد من شريحته
            long end = SystemClock.uptimeMillis() + 10000;
            while (SystemClock.uptimeMillis() < end && !sent("3|*131#")) SystemClock.sleep(200);
            for (String x : new String[]{"2|*111#", "2|*155#", "3|*121#", "3|*222#", "3|*131#"}) assertTrue(x, sent(x));
            assertFalse("المدار ما عندهاش كود دقايق", sent("2|*131#"));
            // الخط الأساسي = خط التجوال (المدار) والثاني تحت
            View hero = find(s, "hero");
            assertNotNull(hero);
            assertNotNull(find(s, "line.s3"));
            SystemClock.sleep(600);
            shot("01-home");
            Log.i(T, "PASS home " + text(s, "header.sub"));
        }
    }

    @Test public void t02_detailShowsRingUsageAndForecast() {
        // سجل 6 أيام: صرف قرابة 1 قيقا في اليوم
        List<Usage.Sample> h = new ArrayList<>();
        long now = System.currentTimeMillis();
        double mb = 7.4 * 1024 + 6 * 1000;
        for (int d = 6; d >= 1; d--) { h.add(new Usage.Sample(now - d * 86_400_000L, mb)); mb -= 1000; }
        Store.setHistory(ctx, "s2", h);
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            waitText(s, "hero.balance", "18.750");
            click(s, "hero.details");
            waitText(s, "detail.balance", "18.750");
            View ring = find(s, "detail.ring");
            assertTrue(ring.getContentDescription().toString().contains("7.4"));
            assertTrue(waitText(s, "detail.forecast", "تكفيك").contains("تخلص بعد 9"));
            assertNotNull(find(s, "detail.bars"));
            assertTrue(text(s, "detail.raw").contains("GB"));
            shot("02-detail");
            click(s, "btn.back");
            assertNotNull(find(s, "hero"));
        }
    }

    @Test public void t03_rechargeMadarSendsCardCode() {
        Ussd.sent.clear();
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            click(s, "nav.1");
            assertTrue(text(s, "charge.preview").startsWith("*112*"));
            type(s, "charge.card", "1234567890123");
            assertEquals("*112*1234567890123#", text(s, "charge.preview"));
            click(s, "charge.go");
            shot("03a-confirm");
            dialogYes(s);
            waitText(s, "charge.reply", "تم شحن رصيدك");
            assertTrue(sent("2|*112*1234567890123#"));
            assertTrue(Store.lastRechargeOk(ctx));
            // الرد فيه الرصيد الجديد
            assertEquals(38.75, Store.snap(ctx, "s2").r.balance, 1e-9);
            shot("03-recharge");
        }
    }

    @Test public void t04_rechargeLibyanaUsesItsOwnCodeAndRejectsBadCard() {
        Ussd.sent.clear();
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            click(s, "nav.1");
            click(s, "charge.line.s3");
            assertTrue(text(s, "charge.preview").startsWith("*120*"));
            // رقم ناقص: ما يطلعش سؤال وما ينطلبش شي
            type(s, "charge.card", "12345");
            s.onActivity(a -> a.lastDialog = null);
            click(s, "charge.go");
            s.onActivity(a -> assertTrue(a.lastDialog == null || !a.lastDialog.isShowing()));
            type(s, "charge.card", "9876543210123");
            click(s, "charge.go");
            dialogYes(s);
            waitText(s, "charge.reply", "تمت بنجاح");
            assertTrue(sent("3|*120*9876543210123#"));
            assertFalse(sent("3|*120*12345#"));
        }
    }

    @Test public void t05_codesTestButtonShowsWhatAppUnderstood() {
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            click(s, "nav.3");
            click(s, "codes.op.0");
            click(s, "codes.test.1");
            String p = waitText(s, "codes.parsed", "التطبيق فهم");
            assertTrue(p, p.contains("1.1 قيقا"));
            assertTrue(text(s, "codes.raw").contains("1.1GB"));
            shot("05-codes");
            // كود يرد بقائمة
            type(s, "codes.in.0", "*777#");
            click(s, "codes.test.0");
            waitText(s, "codes.parsed", "قائمة");
        }
    }

    @Test public void t06_codesSaveValidateAndReset() {
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            click(s, "nav.3");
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
            assertEquals("", Store.code(ctx, Codes.MADAR, Codes.DATA));
        }
        Store.setCode(ctx, Codes.MADAR, Codes.DATA, "*155#");
    }

    @Test public void t07_lowBalanceRaisesNotification() throws Exception {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        nm.cancelAll();
        replies.put("*111#", "رصيدك 2.500 د.ل");
        replies.put("*155#", "متبقي 700 MB من 20 GB، تنتهي في " + date(1));
        CountDownLatch done = new CountDownLatch(1);
        ins.runOnMainSync(() -> Refresh.line(ctx, Lines.fake.get(1), done::countDown));
        assertTrue(done.await(20, TimeUnit.SECONDS));
        SystemClock.sleep(800);
        List<String> titles = new ArrayList<>();
        for (StatusBarNotification n : nm.getActiveNotifications())
            titles.add(String.valueOf(n.getNotification().extras.getCharSequence("android.title")));
        Log.i(T, "notifications " + titles);
        assertTrue(titles.toString(), titles.toString().contains("الرصيد نزل"));
        assertTrue(titles.toString(), titles.toString().contains("الإنترنت قرب يخلص"));
        assertTrue(titles.toString(), titles.toString().contains("الباقة تخلص بكرة"));
        // ما يعاودش نفس التنبيه في نفس الساعة
        nm.cancelAll();
        CountDownLatch again = new CountDownLatch(1);
        ins.runOnMainSync(() -> Refresh.line(ctx, Lines.fake.get(1), again::countDown));
        assertTrue(again.await(20, TimeUnit.SECONDS));
        SystemClock.sleep(500);
        assertEquals(0, nm.getActiveNotifications().length);
        shell("cmd statusbar expand-notifications");
        replies.put("*111#", "رصيدك الحالي 18.750 د.ل صالح حتى " + date(9));
        replies.put("*155#", "باقة نت: متبقي 7.4 GB من 20 GB، تنتهي في " + date(9));
        shell("cmd statusbar collapse");
    }

    @Test public void t08_alertLimitsEditable() {
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            click(s, "nav.2");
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
            click(s, "interval.120");
            assertEquals(120, Store.interval(ctx));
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

    @Test public void t12_backgroundRefreshScheduled() {
        JobScheduler js = ctx.getSystemService(JobScheduler.class);
        Store.setInterval(ctx, 120);
        RefreshJob.schedule(ctx);
        JobInfo j = js.getPendingJob(RefreshJob.ID);
        assertNotNull(j);
        assertEquals(120 * 60_000L, j.getIntervalMillis());
        assertTrue(j.isPersisted());
        Store.setInterval(ctx, 0);
        RefreshJob.schedule(ctx);
        assertEquals(null, js.getPendingJob(RefreshJob.ID));
        Store.setInterval(ctx, 360);
        RefreshJob.schedule(ctx);
        assertEquals(360 * 60_000L, js.getPendingJob(RefreshJob.ID).getIntervalMillis());
    }

    @Test public void t13_primaryLinePicker() {
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            click(s, "nav.0");
            click(s, "btn.primary");
            s.onActivity(a -> {
                android.widget.ListView lv = a.lastDialog.getListView();
                lv.performItemClick(lv.getChildAt(0), 0, 0);
            });
            SystemClock.sleep(600);
            assertEquals("s3", Store.primaryKey(ctx));
            waitText(s, "hero.balance", "4.200");
            assertNotNull(find(s, "line.s2"));
            Store.setPrimary(ctx, "");
        }
    }

    @Test public void t14_screensForReview() {
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            waitText(s, "hero.balance", ".");
            shot("14-home");
            click(s, "nav.1");
            shot("14-charge");
            click(s, "nav.3");
            shot("14-codes");
        }
    }
}
