package ly.emad.roam;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Context;
import android.content.Intent;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.FileInputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * اختبارات حقيقية على محاكي أندرويد: خدمة إمكانية الوصول تعمل فعلًا،
 * تفتح نسخة مقلّدة من صفحة الشرائح، تجد الخط وتضغط مفتاحه.
 */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class GuardFlowTest {
    private static Instrumentation ins;
    private static UiAutomation ui;
    private static Context ctx;

    @BeforeClass public static void enableService() {
        ins = InstrumentationRegistry.getInstrumentation();
        ui = ins.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        ctx = ins.getTargetContext();
        shell("pm grant ly.emad.roam android.permission.READ_PHONE_STATE");
        shell("pm grant ly.emad.roam android.permission.READ_PHONE_NUMBERS");
        shell("settings put secure enabled_accessibility_services ly.emad.roam/ly.emad.roam.GuardService");
        shell("settings put secure accessibility_enabled 1");
        long end = SystemClock.uptimeMillis() + 30000;
        while (GuardService.self == null && SystemClock.uptimeMillis() < end) SystemClock.sleep(200);
        assertNotNull("لم تعمل خدمة إمكانية الوصول", GuardService.self);
    }

    private static String shell(String cmd) {
        try (ParcelFileDescriptor pfd = ui.executeShellCommand(cmd);
             FileInputStream in = new FileInputStream(pfd.getFileDescriptor())) {
            byte[] b = new byte[4096];
            StringBuilder sb = new StringBuilder();
            int n;
            while ((n = in.read(b)) > 0) sb.append(new String(b, 0, n));
            return sb.toString();
        } catch (Exception e) { return ""; }
    }

    @Before public void reset() {
        waitIdle();
        GuardService.includeOwn = true;
        GuardService.timeoutMs = 24000;
        GuardService.lastResult = null;
        GuardService.settingsOverride = null;
        ctx.getSharedPreferences("roam", Context.MODE_PRIVATE).edit().clear().commit();
        Diag.file(ctx).delete();
        FakeSimActivity.reset();
        FakeAospActivity.reset();
    }

    private static void waitIdle() {
        long end = SystemClock.uptimeMillis() + 15000;
        while (GuardService.self != null && GuardService.self.busy() && SystemClock.uptimeMillis() < end) SystemClock.sleep(200);
        SystemClock.sleep(400);
    }

    private static Intent xiaomi(boolean tall) { return new Intent(ctx, FakeSimActivity.class).putExtra("tall", tall); }

    private static Intent samsung(boolean tall) { return xiaomi(tall).putExtra("samsung", true); }

    private static String run(Intent page, String name, int op) {
        GuardService.settingsOverride = page;
        GuardService.lastResult = null;
        GuardService.self.run(name, op, null);
        return waitResult();
    }

    private static String waitResult() {
        long end = SystemClock.uptimeMillis() + 45000;
        while (GuardService.lastResult == null && SystemClock.uptimeMillis() < end) SystemClock.sleep(200);
        String r = GuardService.lastResult;
        waitIdle();
        return r;
    }

    // ===== شاومي =====

    @Test public void t01_lockEsimWithConfirmDialog() {
        String r = run(xiaomi(false), "0916595174", GuardService.LOCK);
        assertEquals("ok:تم قفل الخط", r);
        assertFalse(FakeSimActivity.state.get("0916595174"));
        assertEquals("نافذة التأكيد", 1, FakeSimActivity.dialogs);
        assertTrue("خط آخر تغيّر", FakeSimActivity.state.get("MADAR"));
    }

    @Test public void t02_unlockEsim() {
        String r = run(xiaomi(false), "eSIM.tunis", GuardService.UNLOCK);
        assertEquals("ok:تم تفعيل الخط", r);
        assertTrue(FakeSimActivity.state.get("eSIM.tunis"));
    }

    @Test public void t03_alreadyOffChangesNothing() {
        String r = run(xiaomi(false), "Orange", GuardService.LOCK);
        assertEquals("ok:الخط موقوف أصلًا", r);
        assertFalse(FakeSimActivity.state.get("Orange"));
        assertEquals(0, FakeSimActivity.dialogs);
    }

    @Test public void t04_similarNamesDoNotMixUp() {
        // MADAR تظهر أيضًا في قسم «المفضلة» وكاسم شركة ALMADAR لخط آخر
        String r = run(xiaomi(false), "MADAR", GuardService.LOCK);
        assertEquals("ok:تم قفل الخط", r);
        assertFalse(FakeSimActivity.state.get("MADAR"));
        assertTrue(FakeSimActivity.state.get("0916595174"));
        assertFalse("ضغط مفتاح النسخ الاحتياطي بالخطأ", FakeSimActivity.backup);
    }

    @Test public void t05_scrollsToHiddenLine() {
        String r = run(xiaomi(true), "eSIM.tunis", GuardService.UNLOCK);
        assertEquals("ok:تم تفعيل الخط", r);
        assertTrue(FakeSimActivity.state.get("eSIM.tunis"));
    }

    @Test public void t06_lockThenUnlockPhysical() {
        assertEquals("ok:تم قفل الخط", run(xiaomi(false), "MADAR", GuardService.LOCK));
        assertFalse(FakeSimActivity.state.get("MADAR"));
        assertEquals("ok:تم تفعيل الخط", run(xiaomi(false), "MADAR", GuardService.UNLOCK));
        assertTrue(FakeSimActivity.state.get("MADAR"));
    }

    @Test public void t07_scanReadsAllCards() {
        GuardService.settingsOverride = xiaomi(false);
        GuardService.self.scan(null);
        String r = waitResult();
        assertEquals("ok:تمت قراءة البطاقات", r);
        List<Lines.Line> ls = Lines.load(ctx);
        Map<String, Lines.Line> m = new HashMap<>();
        for (Lines.Line l : ls) m.put(l.name, l);
        for (String n : FakeSimActivity.state.keySet()) {
            Lines.Line l = m.get(n);
            assertNotNull("لم تُقرأ البطاقة " + n, l);
            assertEquals("حالة " + n, FakeSimActivity.state.get(n), l.scannedOn);
            assertEquals("قسم " + n, FakeSimActivity.esim.get(n) ? 1 : 0, l.section);
        }
        assertFalse("قُرئ صف ليس بطاقة", m.containsKey("تبديل بيانات ونسخ احتياطي للاتصال"));
        assertFalse(m.containsKey("المكالمات"));
    }

    @Test public void t08_missingLineFailsSafelyWithReport() {
        GuardService.timeoutMs = 9000;
        Map<String, Boolean> before = new HashMap<>(FakeSimActivity.state);
        String r = run(xiaomi(false), "NoSuchLine", GuardService.LOCK);
        assertNotNull(r);
        assertTrue(r, r.startsWith("fail:"));
        assertEquals("تغيّر شيء رغم الفشل", before, FakeSimActivity.state);
        assertFalse(FakeSimActivity.backup);
        String rep = Diag.read(ctx);
        assertNotNull("لا يوجد تقرير تشخيص", rep);
        assertTrue(rep.contains("eSIM.tunis"));
    }

    // ===== سامسونج (هاتف المستخدم) =====

    @Test public void t20_samsungLockNumericEsimWithHiddenMarks() {
        String r = run(samsung(false), "0916595174", GuardService.LOCK);
        assertEquals("ok:تم قفل الخط", r);
        assertFalse(FakeSimActivity.state.get("0916595174"));
        assertEquals(1, FakeSimActivity.dialogs);
        assertTrue(FakeSimActivity.state.get("MADAR"));
        assertFalse(FakeSimActivity.backup);
    }

    @Test public void t21_samsungUnlockNumericEsim() {
        FakeSimActivity.state.put("z946419373", false);
        FakeSimActivity.state.put("0916595174", false);
        String r = run(samsung(false), "0916595174", GuardService.UNLOCK);
        assertEquals("ok:تم تفعيل الخط", r);
        assertTrue(FakeSimActivity.state.get("0916595174"));
    }

    @Test public void t22_samsungScrollAndUnlock() {
        String r = run(samsung(true), "eSIM.tunis", GuardService.UNLOCK);
        assertEquals("ok:تم تفعيل الخط", r);
        assertTrue(FakeSimActivity.state.get("eSIM.tunis"));
    }

    @Test public void t23_samsungScanReadsCleanNames() {
        GuardService.settingsOverride = samsung(false);
        GuardService.self.scan(null);
        assertEquals("ok:تمت قراءة البطاقات", waitResult());
        List<String> names = Lines.knownNames(ctx);
        for (String n : FakeSimActivity.state.keySet()) assertTrue("لم تُقرأ " + n + " في " + names, names.contains(n));
        assertEquals(5, names.size());
    }

    @Test public void t24_samsungLockPhysicalMadar() {
        String r = run(samsung(false), "MADAR", GuardService.LOCK);
        assertEquals("ok:تم قفل الخط", r);
        assertFalse(FakeSimActivity.state.get("MADAR"));
        assertTrue(FakeSimActivity.state.get("0916595174"));
    }

    // ===== أندرويد الأصلي =====

    @Test public void t09_aospOpensLinePageAndUsesRightSwitch() {
        String r = run(new Intent(ctx, FakeAospActivity.class), "Libyana", GuardService.LOCK);
        assertEquals("ok:تم قفل الخط", r);
        assertFalse(FakeAospActivity.state.get("Libyana"));
        assertFalse(FakeAospActivity.state.get("Vodafone"));
    }

    // ===== الاختصار والواجهات =====

    @Test public void t10_homeShortcutRunsLock() {
        GuardService.settingsOverride = xiaomi(false);
        GuardService.lastResult = null;
        Intent i = new Intent("ly.emad.roam.RUN").setClass(ctx, ActionActivity.class)
                .putExtra("target", "0916595174").putExtra("op", GuardService.LOCK)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(i);
        assertEquals("ok:تم قفل الخط", waitResult());
        assertFalse(FakeSimActivity.state.get("0916595174"));
    }

    @Test public void t11_mainScreenOpens() {
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            SystemClock.sleep(2500);
            s.onActivity(a -> assertFalse(a.isFinishing()));
        }
    }

    @Test public void t12_cardsScreenAutoScans() {
        GuardService.settingsOverride = xiaomi(false);
        GuardService.lastResult = null;
        try (ActivityScenario<CardsActivity> s = ActivityScenario.launch(CardsActivity.class)) {
            assertEquals("ok:تمت قراءة البطاقات", waitResult());
            SystemClock.sleep(1500);
            assertTrue(Lines.scannedAt(ctx) > 0);
            assertTrue(Lines.knownNames(ctx).contains("eSIM.tunis"));
        }
    }

    @Test public void t13_overlayDrawsAllModes() {
        ins.runOnMainSync(() -> {
            for (int mode = 0; mode < 3; mode++) {
                LockView v = new LockView(ctx, mode, "eSIM.tunis");
                v.measure(1080, 2340);
                v.layout(0, 0, 1080, 2340);
                android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(1080, 2340, android.graphics.Bitmap.Config.ARGB_8888);
                v.draw(new android.graphics.Canvas(bm));
                v.succeed("تم", "x", null);
                v.draw(new android.graphics.Canvas(bm));
                v.fail("فشل", "y", null);
                v.draw(new android.graphics.Canvas(bm));
            }
        });
    }
}
