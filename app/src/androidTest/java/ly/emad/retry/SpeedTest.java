package ly.emad.retry;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Process;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/** الزمن بين المحاولات من جزء من الثانية: ما المعدّل الذي يحدث فعلًا في كل طريقة؟ كل رقم يُكتب في log.txt. */
@RunWith(AndroidJUnit4.class)
public class SpeedTest {
    static Context c;
    final DeviceTest d = new DeviceTest();

    @BeforeClass public static void setUp() { DeviceTest.setUp(); c = DeviceTest.c; }
    @Before public void each() { d.each(); SystemClock.sleep(500); }
    @After public void after() { d.after(); }

    static void log(String s) {
        android.util.Log.i("MUAWIDTEST", s);
        try (FileOutputStream o = new FileOutputStream(new File(c.getExternalFilesDir(null), "log.txt"), true)) {
            o.write(("API " + android.os.Build.VERSION.SDK_INT + " " + s + "\n").getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {}
    }

    private static SharedPreferences.Editor sp() { return c.getSharedPreferences("s", Context.MODE_PRIVATE).edit(); }

    private static long avg() {
        Long[] t = FakePresto.times.toArray(new Long[0]);
        return (t[t.length - 1] - t[0]) / (t.length - 1);
    }

    private static long median() {
        Long[] t = FakePresto.times.toArray(new Long[0]);
        long[] g = new long[t.length - 1];
        for (int i = 0; i < g.length; i++) g[i] = t[i + 1] - t[i];
        java.util.Arrays.sort(g);
        return g[g.length / 2];
    }

    /** التطبيق ظاهر ويردّ فورًا: الزمن المختار هو الذي يحدث. */
    private void visible(int ms, int presses, int most) {
        FakePresto.banner = true;
        FakePresto.acceptAfter = presses;
        sp().putInt("interval_ms", ms).commit();
        DeviceTest.openFake();
        DeviceTest.start();
        assertTrue(DeviceTest.waitFor(() -> FakePresto.clicks >= 1, 20_000));
        Nodes.Eye.full = Nodes.Eye.quick = 0;
        long cpu = Process.getElapsedCpuTime(), at = SystemClock.elapsedRealtime();
        DeviceTest.finished("زمن " + ms, 90_000);
        long used = 100 * (Process.getElapsedCpuTime() - cpu) / Math.max(1, SystemClock.elapsedRealtime() - at);
        log("MEASURE visible chosen=" + ms + " average=" + avg() + " median=" + median() + " presses=" + FakePresto.clicks + " cpu%=" + used
                + " shown=" + RunnerService.real + " rows=" + FakePresto.rows + " fullRead=" + Nodes.Eye.cost + "ms" + " fullReads=" + Nodes.Eye.full + " quickReads=" + Nodes.Eye.quick);
        assertTrue(RunnerService.line, RunnerService.line.contains("قُبل"));
        assertEquals(presses, FakePresto.clicks);
        assertTrue("أسرع من المختار: " + avg(), avg() >= ms - 5);
        assertTrue("أبطأ من المختار: " + avg(), median() <= most);
        assertTrue("الرقم المعروض غير الفعلي: " + RunnerService.real + " / " + avg(), Math.abs(RunnerService.real - avg()) <= Math.max(120, avg() / 3));
    }

    @Test public void a01_tenthOfASecond() { visible(100, 60, 220); }
    /** صفحة فيها 300 عنصر: قراءة الشاشة أثقل، فكم يصير عُشر الثانية؟ */
    @Test public void a01b_tenthOfASecondOnACrowdedPage() { FakePresto.rows = 300; visible(100, 60, 200); }

    /** الصفحة المزدحمة مع رد بطيء: لا ضغطة قبل الرد، والقبول يُلتقط. */
    @Test public void b3_slowReplyOnACrowdedPage() { FakePresto.rows = 300; slow(false); }
    @Test public void b4_slowReplyDisablesTheButtonOnACrowdedPage() { FakePresto.rows = 300; slow(true); }
    @Test public void a02_fifthOfASecond() { visible(200, 40, 330); }
    @Test public void a05_halfASecond() { visible(500, 20, 640); }
    @Test public void a10_oneSecond() { visible(1000, 10, 1150); }
    @Test public void a30_threeSeconds() { visible(3000, 5, 3200); }

    /** التطبيق يأخذ ثانية ونصفًا ليرد: لا ضغطة تصل قبل الرد، والمعدّل المعروض هو الفعلي وسببه التطبيق. */
    private void slow(boolean disabledButton) {
        FakePresto.replyMs = 1500;
        FakePresto.disable = disabledButton;
        FakePresto.acceptAfter = 6;
        sp().putInt("interval_ms", 200).commit();
        DeviceTest.openFake();
        DeviceTest.start();
        DeviceTest.finished("رد بطيء", 60_000);
        log("MEASURE slowReply(1500, " + (disabledButton ? "button disabled" : "message hidden") + ") chosen=200 average=" + avg() + " rows=" + FakePresto.rows + " fullRead=" + Nodes.Eye.cost + "ms" + " during=" + FakePresto.during + " shown=" + RunnerService.real);
        assertTrue(RunnerService.line, RunnerService.line.contains("قُبل"));
        assertEquals(6, FakePresto.clicks);
        assertEquals("ضغط قبل وصول الرد", 0, FakePresto.during);
        assertTrue("" + avg(), avg() >= 1490 && avg() <= (FakePresto.rows > 0 ? 2400 : 2100));
        assertTrue(RunnerService.late);
        assertTrue(Gap.slower(RunnerService.real, 200));
    }

    @Test public void b1_slowReplyHidesTheMessage() { slow(false); }
    @Test public void b2_slowReplyDisablesTheButton() { slow(true); }

    /** القفز: عدة ضغطات بالزمن المختار داخل كل قفزة، ثم يعود الهاتف لصاحبه حتى القفزة التالية. */
    @Test public void c1_jumpPressesInBurstsAndGivesThePhoneBack() {
        FakePresto.banner = true;
        FakePresto.acceptAfter = 16;
        sp().putBoolean("jump", true).putInt("interval_ms", 300).commit();
        // المستخدم خرج من التطبيق قبل بدء المحاولات
        DeviceTest.openFake();
        DeviceTest.sh("am start -W -a android.settings.SETTINGS");
        SystemClock.sleep(1000);
        DeviceTest.start();
        long at = SystemClock.elapsedRealtime(), covered = 0, last = at;
        while (RunnerService.running && last - at < 120_000) {
            SystemClock.sleep(50);
            long n = SystemClock.elapsedRealtime();
            if (ClickService.coverUp) covered += n - last;
            last = n;
        }
        DeviceTest.finished("القفز السريع", 5_000);
        log("MEASURE jump chosen=300 average=" + avg() + " median=" + median() + " presses=" + FakePresto.clicks + " jumps=" + ClickService.covers
                + " returns=" + ClickService.backs + " covered%=" + 100 * covered / (last - at) + " shown=" + RunnerService.real);
        assertTrue("النتيجة: " + RunnerService.line, RunnerService.line.contains("قُبل"));
        assertEquals(16, FakePresto.clicks);
        assertTrue("القفزات: " + ClickService.covers, ClickService.covers >= 2 && ClickService.covers <= 5);
        assertTrue("ما رجّعش الهاتف", ClickService.backs >= 1);
        assertTrue("الغطاء أكثر من نصف الوقت", covered * 2 < last - at);
        assertFalse("الغطاء قعد", ClickService.coverUp);
        assertTrue("لا يتكرر الضغط داخل القفزة: " + median(), median() <= 450);
        assertTrue(Gap.slower(RunnerService.real, 300));
    }

    /** طريقة القفز والتطبيق أمامك: يعمل بالزمن المختار بلا غطاء. */
    @Test public void c2_jumpModeWithTheAppInFront() {
        FakePresto.banner = true;
        FakePresto.acceptAfter = 12;
        sp().putBoolean("jump", true).putInt("interval_ms", 400).commit();
        DeviceTest.openFake();
        DeviceTest.start();
        DeviceTest.finished("القفز والتطبيق ظاهر", 60_000);
        log("MEASURE jump-in-front chosen=400 average=" + avg() + " covers=" + ClickService.covers);
        assertEquals(0, ClickService.covers);
        assertTrue("" + median(), median() <= 540);
    }

    @Test public void d1_stopIsImmediateEvenAtATenth() {
        FakePresto.banner = true;
        FakePresto.acceptAfter = 100_000;
        sp().putInt("interval_ms", 100).commit();
        DeviceTest.openFake();
        DeviceTest.start();
        assertTrue(DeviceTest.waitFor(() -> FakePresto.clicks >= 20, 20_000));
        c.startService(new Intent(c, RunnerService.class).setAction(RunnerService.STOP));
        assertTrue(DeviceTest.waitFor(() -> !RunnerService.running, 3_000));
        SystemClock.sleep(400);
        int n = FakePresto.clicks;
        SystemClock.sleep(2500);
        assertEquals("كمّل يضغط بعد الإيقاف", n, FakePresto.clicks);
        assertTrue(RunnerService.line, RunnerService.line.contains("أوقفته"));
    }

    @Test public void d2_triesLimitHoldsAtATenth() {
        FakePresto.banner = true;
        FakePresto.acceptAfter = 100_000;
        sp().putInt("interval_ms", 100).putInt("tries", 25).commit();
        DeviceTest.openFake();
        DeviceTest.start();
        DeviceTest.finished("حد المحاولات", 60_000);
        assertEquals(25, FakePresto.clicks);
        assertTrue(RunnerService.line, RunnerService.line.contains("اكتمل عدد المحاولات"));
    }

    /** المحاولات المتلاحقة لا تمنع ظهور إشعار النتيجة. */
    @Test public void d3_resultNotificationArrivesAfterFastAttempts() {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.cancelAll();
        visible(100, 50, 220);
        assertTrue("إشعار القبول لم يظهر", DeviceTest.waitFor(() -> {
            for (StatusBarNotification n : nm.getActiveNotifications()) if (n.getId() == 2) return true;
            return false;
        }, 5_000));
        nm.cancelAll();
    }

    /** تطبيق لا يستجيب أبدًا: يُقال «معلّق» بعد وقت كافٍ لا بعد نصف ثانية. */
    @Test public void d4_deadButtonIsStuckAfterFifteenSeconds() {
        FakePresto.acceptAfter = 100_000; // الشاشة لا تتغيّر بعد الضغط
        sp().putInt("interval_ms", 200).commit();
        DeviceTest.openFake();
        DeviceTest.start();
        long at = SystemClock.elapsedRealtime();
        DeviceTest.finished("معلّق", 60_000);
        assertTrue(RunnerService.line, RunnerService.line.contains("معلّق"));
        assertTrue(SystemClock.elapsedRealtime() - at >= 14_000);
    }

    /** قيمة 3.4 المحفوظة بالثواني تبقى كما هي بعد التحديث. */
    @Test public void e1_oldSavedSecondsStay() {
        SharedPreferences p = c.getSharedPreferences("s", Context.MODE_PRIVATE);
        sp().putInt("interval", 20).commit();
        assertEquals(20_000, RunnerService.interval(p));
        sp().remove("interval").commit();
        assertEquals(20_000, RunnerService.interval(p));
        sp().putInt("interval", 7).commit();
        assertEquals(7_000, RunnerService.interval(p));
        sp().putInt("interval_ms", 250).commit();
        assertEquals(250, RunnerService.interval(p));
    }
}
