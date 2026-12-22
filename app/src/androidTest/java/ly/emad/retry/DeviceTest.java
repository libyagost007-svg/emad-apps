package ly.emad.retry;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.ParcelFileDescriptor;
import android.provider.Settings;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.FileInputStream;
import java.util.Arrays;

/**
 * اختبار على المحاكي: مُعاوِد يضغط «إعادة المحاولة» بإذن «إمكانية الوصول» وحده حتى يُقبل الطلب،
 * والتطبيق لا يطلب أي صلاحية تصحيح أو إعدادات آمنة ولا يلمس التصحيح اللاسلكي.
 * (أوامر shell هنا من أداة الاختبار نفسها لتجهيز المحاكي، لا من التطبيق.)
 */
@RunWith(AndroidJUnit4.class)
public class DeviceTest {
    private final Instrumentation in = InstrumentationRegistry.getInstrumentation();
    private final Context c = in.getTargetContext();

    private String sh(String cmd) throws Exception {
        ParcelFileDescriptor pfd = in.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommand(cmd);
        StringBuilder b = new StringBuilder();
        try (FileInputStream f = new ParcelFileDescriptor.AutoCloseInputStream(pfd)) {
            byte[] buf = new byte[4096]; int n;
            while ((n = f.read(buf)) > 0) b.append(new String(buf, 0, n));
        }
        return b.toString().trim();
    }

    @Test public void noDebuggingPermissions() throws Exception {
        PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), PackageManager.GET_PERMISSIONS);
        String[] req = pi.requestedPermissions == null ? new String[0] : pi.requestedPermissions;
        assertFalse(Arrays.asList(req).contains("android.permission.WRITE_SECURE_SETTINGS"));
        assertFalse(Arrays.asList(req).contains("android.permission.INTERNET"));
    }

    @Test public void retriesUntilAcceptedWithAccessibilityOnly() throws Exception {
        sh("settings put global adb_wifi_enabled 0");
        sh("pm grant " + c.getPackageName() + " android.permission.POST_NOTIFICATIONS");
        sh("settings put secure enabled_accessibility_services " + c.getPackageName() + "/" + ClickService.class.getName());
        sh("settings put secure accessibility_enabled 1");
        sh("input keyevent KEYCODE_WAKEUP");
        sh("wm dismiss-keyguard");
        for (int i = 0; i < 100 && ClickService.self == null; i++) Thread.sleep(200);
        assertNotNull("لم يتصل إذن إمكانية الوصول", ClickService.self);

        c.getSharedPreferences("s", Context.MODE_PRIVATE).edit()
                .putString("pkg", c.getPackageName()).putString("label", "اختبار")
                .putString("busy", MainActivity.BUSY).putString("button", MainActivity.BUTTON)
                .putString("accept", MainActivity.ACCEPT)
                .putInt("interval", 3).putInt("max", 5).putInt("tries", 0).commit();

        FakePresto.acceptAfter = 3;
        c.startActivity(new Intent(c, FakePresto.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Thread.sleep(2500);
        c.startForegroundService(new Intent(c, RunnerService.class));
        for (int i = 0; i < 50 && !RunnerService.running; i++) Thread.sleep(100);
        assertTrue("الخدمة لم تبدأ", RunnerService.running);
        for (int i = 0; i < 600 && RunnerService.running; i++) Thread.sleep(100);

        assertFalse("لم ينتهِ خلال دقيقة: " + RunnerService.line, RunnerService.running);
        assertTrue("النتيجة: " + RunnerService.line, RunnerService.line.contains("قُبل"));
        assertEquals(3, FakePresto.clicks);
        assertEquals("لمس التصحيح اللاسلكي", "0", sh("settings get global adb_wifi_enabled"));
    }
}
