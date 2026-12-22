package ly.emad.retry;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.ActivityOptions;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.ImageReader;
import android.graphics.PixelFormat;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.FileInputStream;
import java.util.Arrays;
import java.util.function.BooleanSupplier;

/**
 * تجارب مُعاوِد على المحاكي (أندرويد 14 و15 و16)، كلها بإمكانية الوصول وحدها بلا ADB ولا تصحيح لاسلكي.
 * أوامر shell هنا من أداة الاختبار لتجهيز المحاكي (إذن، إطفاء شاشة، ضغط ذاكرة)، لا من التطبيق.
 */
@RunWith(AndroidJUnit4.class)
public class DeviceTest {
    static Instrumentation in;
    static Context c;

    static String sh(String cmd) {
        try {
            ParcelFileDescriptor pfd = in.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommand(cmd);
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

    static void wake() {
        sh("input keyevent KEYCODE_WAKEUP");
        sh("wm dismiss-keyguard");
        SystemClock.sleep(500);
    }

    @BeforeClass public static void setUp() {
        in = InstrumentationRegistry.getInstrumentation();
        c = in.getTargetContext();
        sh("settings put global adb_wifi_enabled 0");
        sh("pm grant " + c.getPackageName() + " android.permission.POST_NOTIFICATIONS");
        sh("settings put secure enabled_accessibility_services " + c.getPackageName() + "/" + ClickService.class.getName());
        sh("settings put secure accessibility_enabled 1");
        sh("settings put system screen_off_timeout 1800000");
        sh("locksettings set-disabled true");
        wake();
        waitFor(() -> ClickService.self != null, 20_000);
    }

    @Before public void each() {
        wake();
        stopRunner();
        FakePresto.reset();
        ClickService.backs = 0;
        c.getSharedPreferences("s", Context.MODE_PRIVATE).edit().clear()
                .putString("pkg", c.getPackageName()).putString("comp", FakePresto.comp(c).flattenToString())
                .putString("label", "اختبار").putString("busy", MainActivity.BUSY).putString("button", MainActivity.BUTTON)
                .putString("accept", MainActivity.ACCEPT).putInt("interval", 3).putInt("max", 3).putInt("tries", 0)
                .putBoolean("hidden", false).putBoolean("jump", false).commit();
        ClickService.covers = 0;
    }

    @After public void after() {
        stopRunner();
        if (FakePresto.live != null) { FakePresto f = FakePresto.live; in.runOnMainSync(f::finish); }
        sh("input keyevent KEYCODE_HOME");
    }

    static void stopRunner() {
        if (RunnerService.running) c.startService(new Intent(c, RunnerService.class).setAction(RunnerService.STOP));
        waitFor(() -> !RunnerService.running, 10_000);
    }

    static void openFake() {
        c.startActivity(FakePresto.launch(c));
        assertTrue("شاشة الاختبار ما انفتحتش", waitFor(() -> FakePresto.live != null, 10_000));
        SystemClock.sleep(1500);
    }

    static void start() {
        assertNotNull("لم يتصل إذن إمكانية الوصول", ClickService.self);
        c.startForegroundService(new Intent(c, RunnerService.class));
        assertTrue("الخدمة لم تبدأ", waitFor(() -> RunnerService.running, 5_000));
    }

    static void finished(String why, long ms) {
        assertTrue(why + " — لم ينتهِ: " + RunnerService.line + " ضغطات=" + FakePresto.clicks, waitFor(() -> !RunnerService.running, ms));
    }

    /** الطريقتين بلا ADB (النافذة والقفز) ما يلمسوش التصحيح اللاسلكي؛ الخلفية المخفية وحدها تستعمله. */
    @Test public void visibleModesLeaveWirelessDebuggingOff() throws Exception {
        PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), PackageManager.GET_PERMISSIONS);
        String[] req = pi.requestedPermissions == null ? new String[0] : pi.requestedPermissions;
        assertTrue("الخلفية المخفية تحتاج صلاحية تشغيل التصحيح وإطفائه", Arrays.asList(req).contains("android.permission.WRITE_SECURE_SETTINGS"));
        FakePresto.acceptAfter = 1;
        openFake();
        start();
        finished("نافذة", 60_000);
        assertEquals("0", sh("settings get global adb_wifi_enabled"));
    }

    @Test public void floatingWindowRetriesUntilAccepted() {
        openFake();
        start();
        finished("القبول", 60_000);
        assertTrue("النتيجة: " + RunnerService.line, RunnerService.line.contains("قُبل"));
        assertEquals(3, FakePresto.clicks);
        assertEquals("لمس التصحيح اللاسلكي", "0", sh("settings get global adb_wifi_enabled"));
    }

    @Test public void prestoMessageVariants() {
        FakePresto.busyText = "عذرًا، جميع السائقين مشغولين حاليًا";
        FakePresto.buttonText = "أعد المحاولة";
        FakePresto.acceptAfter = 2;
        openFake();
        start();
        finished("صيغة أخرى للرسالة", 60_000);
        assertTrue(RunnerService.line, RunnerService.line.contains("قُبل"));
        assertEquals(2, FakePresto.clicks);
    }

    @Test public void bannerThatStaysButChangesIsNotStuck() {
        FakePresto.banner = true;
        FakePresto.acceptAfter = 8;
        openFake();
        start();
        finished("شريط ثابت", 90_000);
        assertTrue(RunnerService.line, RunnerService.line.contains("قُبل"));
        assertEquals(8, FakePresto.clicks);
    }

    @Test public void stopsAtTriesLimit() {
        FakePresto.acceptAfter = 100;
        c.getSharedPreferences("s", Context.MODE_PRIVATE).edit().putInt("tries", 2).commit();
        openFake();
        start();
        finished("حد المحاولات", 60_000);
        assertTrue(RunnerService.line, RunnerService.line.contains("اكتمل عدد المحاولات"));
        assertEquals(2, FakePresto.clicks);
    }

    @Test public void stopButtonStopsPressing() {
        FakePresto.acceptAfter = 100;
        openFake();
        start();
        assertTrue(waitFor(() -> FakePresto.clicks >= 1, 20_000));
        c.startService(new Intent(c, RunnerService.class).setAction(RunnerService.STOP));
        finished("الإيقاف", 10_000);
        int n = FakePresto.clicks;
        SystemClock.sleep(8000);
        assertEquals("كمّل يضغط بعد الإيقاف", n, FakePresto.clicks);
        assertTrue(RunnerService.line, RunnerService.line.contains("أوقفته"));
    }

    @Test public void appClosedThenReopenedContinues() {
        FakePresto.acceptAfter = 3;
        openFake();
        start();
        assertTrue(waitFor(() -> FakePresto.clicks >= 1, 20_000));
        FakePresto f = FakePresto.live;
        in.runOnMainSync(f::finish);
        SystemClock.sleep(8000);
        int n = FakePresto.clicks;
        assertTrue("وقف لما انقفل التطبيق", RunnerService.running);
        openFake();
        finished("بعد إعادة الفتح", 60_000);
        assertTrue(RunnerService.line, RunnerService.line.contains("قُبل"));
        assertTrue(FakePresto.clicks > n);
    }

    @Test public void screenOffThenOnContinues() {
        FakePresto.acceptAfter = 3;
        openFake();
        start();
        assertTrue(waitFor(() -> FakePresto.clicks >= 1, 20_000));
        sh("input keyevent KEYCODE_SLEEP");
        SystemClock.sleep(8000);
        assertTrue("الخدمة وقفت مع إطفاء الشاشة", RunnerService.running);
        wake();
        finished("بعد فتح الشاشة", 60_000);
        assertTrue(RunnerService.line, RunnerService.line.contains("قُبل"));
    }

    @Test public void survivesLowMemory() {
        FakePresto.acceptAfter = 4;
        openFake();
        start();
        assertTrue(waitFor(() -> FakePresto.clicks >= 1, 20_000));
        sh("am send-trim-memory " + c.getPackageName() + " RUNNING_CRITICAL");
        sh("am send-trim-memory " + c.getPackageName() + " COMPLETE");
        finished("بعد ضغط الذاكرة", 60_000);
        assertTrue(RunnerService.line, RunnerService.line.contains("قُبل"));
        assertEquals(4, FakePresto.clicks);
    }

    /** طريقة الخلفية: المستخدم في تطبيق ثاني (الإعدادات)، ومُعاوِد يجيب التطبيق وقت المحاولة ويرجعه. */
    @Test public void backgroundJumpWhileUsingAnotherApp() {
        FakePresto.acceptAfter = 3;
        c.getSharedPreferences("s", Context.MODE_PRIVATE).edit().putBoolean("jump", true).putInt("interval", 5).commit();
        openFake();
        start();
        SystemClock.sleep(800);
        sh("am start -W -a android.settings.SETTINGS");
        assertTrue("الإعدادات ما انفتحتش", waitFor(() -> sh("dumpsys window displays").contains("com.android.settings"), 8_000));
        finished("الخلفية", 120_000);
        assertTrue("النتيجة: " + RunnerService.line, RunnerService.line.contains("قُبل"));
        assertEquals(3, FakePresto.clicks);
        assertTrue("ما رجّعش المستخدم لتطبيقه بين المحاولات: " + ClickService.backs, ClickService.backs >= 2);
        assertTrue("الغطاء ما ظهرش وقت القفز: " + ClickService.covers, ClickService.covers >= 2);
        assertFalse("الغطاء قعد بعد ما كمّل", ClickService.coverUp);
        assertEquals("لمس التصحيح اللاسلكي", "0", sh("settings get global adb_wifi_enabled"));
    }

    /** وقت القفز الغطاء يغطي التطبيق: اللي في نص الشاشة شاشة مُعاوِد مش التطبيق، والضغط يصير من تحتها. */
    @Test public void jumpCoversTheAppWhilePressing() {
        FakePresto.acceptAfter = 3;
        c.getSharedPreferences("s", Context.MODE_PRIVATE).edit().putBoolean("jump", true).putInt("interval", 5).commit();
        openFake();
        start();
        SystemClock.sleep(800);
        sh("am start -W -a android.settings.SETTINGS");
        final boolean[] sawCover = {false};
        waitFor(() -> {
            if (ClickService.coverUp) {
                android.graphics.Bitmap bm = in.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).takeScreenshot();
                if (bm != null) {
                    int px = bm.getPixel(bm.getWidth() / 2, bm.getHeight() / 4);
                    if (android.graphics.Color.red(px) < 30 && android.graphics.Color.green(px) < 40
                            && android.graphics.Color.blue(px) > 15 && android.graphics.Color.blue(px) < 60) sawCover[0] = true;
                }
            }
            return sawCover[0] || !RunnerService.running;
        }, 90_000);
        finished("الغطاء", 120_000);
        assertTrue("ما شفتش الغطاء فوق التطبيق وقت القفز", sawCover[0]);
        assertTrue("النتيجة: " + RunnerService.line, RunnerService.line.contains("قُبل"));
        assertEquals(3, FakePresto.clicks);
    }

    /** المخفي هو الأساسي من أول تثبيت؛ وبلا اقتران (زي المحاكي) يكمّل بالقفز تحت الغطاء بدل ما يوقف، وما يلمسش التصحيح اللاسلكي. */
    @Test public void hiddenIsDefaultAndFallsBackToJump() {
        FakePresto.acceptAfter = 3;
        c.getSharedPreferences("s", Context.MODE_PRIVATE).edit().remove("hidden").remove("jump").putInt("interval", 5).commit();
        assertTrue("المخفي مش الأساسي", c.getSharedPreferences("s", Context.MODE_PRIVATE).getBoolean("hidden", true));
        openFake();
        start();
        SystemClock.sleep(800);
        sh("am start -W -a android.settings.SETTINGS");
        finished("الأساسي", 120_000);
        assertTrue("ما رجعش للقفز: " + RunnerService.fallback, RunnerService.fallback.contains("القفز"));
        assertTrue("النتيجة: " + RunnerService.line, RunnerService.line.contains("قُبل"));
        assertEquals(3, FakePresto.clicks);
        assertTrue(ClickService.covers >= 1);
        assertEquals("لمس التصحيح اللاسلكي", "0", sh("settings get global adb_wifi_enabled"));
    }

    /** يثبت أن الشاشة الافتراضية المخفية (طريقة 3.0) ممنوعة على تطبيق عادي بلا ADB: أندرويد يرفض تشغيل تطبيق غيره عليها. */
    @Test public void hiddenVirtualDisplayIsBlockedWithoutAdb() {
        ImageReader ir = ImageReader.newInstance(720, 1280, PixelFormat.RGBA_8888, 2);
        VirtualDisplay vd = c.getSystemService(DisplayManager.class).createVirtualDisplay("muawid-probe", 720, 1280, 320, ir.getSurface(), 0);
        boolean blocked = false;
        try {
            Intent other = new Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(other, ActivityOptions.makeBasic().setLaunchDisplayId(vd.getDisplay().getDisplayId()).toBundle());
            SystemClock.sleep(2500);
            // لو ما رماش استثناء، نتأكد إن الإعدادات فعلًا ما طلعتش على الشاشة الافتراضية
            String d = sh("dumpsys activity activities");
            blocked = !d.contains("displayId=" + vd.getDisplay().getDisplayId()) || !d.contains("com.android.settings");
        } catch (SecurityException e) {
            blocked = true;
        } finally {
            vd.release();
            ir.close();
            sh("input keyevent KEYCODE_HOME");
        }
        assertTrue("الشاشة الافتراضية قبلت تطبيقًا آخر بلا ADB", blocked);
    }
}
