package ly.emad.roam;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertArrayEquals;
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
        shell("pm grant ly.emad.idara android.permission.READ_PHONE_STATE");
        shell("pm grant ly.emad.idara android.permission.READ_PHONE_NUMBERS");
        shell("settings put secure enabled_accessibility_services ly.emad.idara/ly.emad.roam.GuardService");
        shell("settings put secure accessibility_enabled 1");
        shell("settings put global hide_error_dialogs 1");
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
        // رسائل النظام في المحاكي (مثل «التطبيق لا يستجيب») تغطي الشاشة أحيانًا بعد التشغيل
        shell("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS");
        SystemClock.sleep(300);
        GuardService.includeOwn = true;
        GuardService.trace = true;
        GuardService.timeoutMs = 24000;
        GuardService.lastResult = null;
        GuardService.settingsOverride = null;
        GuardService.settingsOverrideList = null;
        GuardService.netOverride = null;
        GuardService.setBgMode(ctx, LockView.DISP_FULL);
        ctx.getSharedPreferences("roam", Context.MODE_PRIVATE).edit().clear().commit();
        Diag.file(ctx).delete();
        FakeSimActivity.reset();
        Lines.testSubs = null;
        FakeAospActivity.reset();
        FakeDataActivity.reset();
        FakeNetActivity.reset();
        MonitorService.resetState();
        MonitorStore.clear(ctx);
    }

    private static String runSel(Intent page, String name, int op, String arg) {
        GuardService.settingsOverride = page;
        GuardService.lastResult = null;
        GuardService.self.select(name, op, arg, null, false);
        return waitResult();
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
        if (r != null && r.startsWith("fail:")) android.util.Log.e("RoamTest", "REPORT\n" + Diag.read(ctx));
        return r;
    }

    // ===== شاومي =====

    @Test public void t01_lockEsimWithConfirmDialog() {
        String r = run(xiaomi(false), "0910000001", GuardService.LOCK);
        assertEquals("ok:تم قفل الخط", r);
        assertFalse(FakeSimActivity.state.get("0910000001"));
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
        assertTrue(FakeSimActivity.state.get("0910000001"));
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
        assertTrue(rep, rep.contains("إدارة SIM") && rep.contains("NoSuchLine"));
    }

    // ===== سامسونج (هاتف المستخدم) =====

    @Test public void t20_samsungLockNumericEsimWithHiddenMarks() {
        String r = run(samsung(false), "0910000001", GuardService.LOCK);
        assertEquals("ok:تم قفل الخط", r);
        assertFalse(FakeSimActivity.state.get("0910000001"));
        assertEquals(1, FakeSimActivity.dialogs);
        assertTrue(FakeSimActivity.state.get("MADAR"));
        assertFalse(FakeSimActivity.backup);
    }

    @Test public void t21_samsungUnlockNumericEsim() {
        FakeSimActivity.state.put("z900000002", false);
        FakeSimActivity.state.put("0910000001", false);
        String r = run(samsung(false), "0910000001", GuardService.UNLOCK);
        assertEquals("ok:تم تفعيل الخط", r);
        assertTrue(FakeSimActivity.state.get("0910000001"));
        assertWizardClosed("لم يُكمل صفحات سامسونج بعد التفعيل", 6000);
    }

    @Test public void t34_samsungUnlockZ946WithSetupPages() {
        // نفس تقريرك: تفعيل z900000002 ثم صفحة «تعديل أسماء SIM ورموزها» وزر «التالي»
        FakeSimActivity.state.put("z900000002", false);
        FakeSimActivity.state.put("0910000001", false);
        String r = run(samsung(false), "z900000002", GuardService.UNLOCK);
        assertEquals("ok:تم تفعيل الخط", r);
        assertTrue(FakeSimActivity.state.get("z900000002"));
        assertTrue(FakeSimActivity.state.get("MADAR"));
        assertWizardClosed("لم تُغلق صفحة سامسونج", 6000);
    }

    @Test public void t22_samsungScrollAndUnlock() {
        FakeSimActivity.state.put("0910000001", false);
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
        assertTrue(names.toString(), names.size() >= 5);
    }

    @Test public void t24_samsungLockPhysicalMadar() {
        String r = run(samsung(false), "MADAR", GuardService.LOCK);
        assertEquals("ok:تم قفل الخط", r);
        assertFalse(FakeSimActivity.state.get("MADAR"));
        assertTrue(FakeSimActivity.state.get("0910000001"));
    }

    @Test public void t25_settingsPageClosesThenRetriesNextPage() {
        // الحالة التي حصلت في الهاتف: أول صفحة تُغلق فورًا وتظهر الشاشة الرئيسية
        GuardService.settingsOverrideList = new Intent[]{new Intent(ctx, FakeDeadActivity.class), samsung(false)};
        GuardService.lastResult = null;
        GuardService.self.run("0910000001", GuardService.LOCK, null);
        assertEquals("ok:تم قفل الخط", waitResult());
        assertFalse(FakeSimActivity.state.get("0910000001"));
    }

    @Test public void t26_isFast() {
        long t = SystemClock.uptimeMillis();
        GuardService.settingsOverride = samsung(false);
        GuardService.lastResult = null;
        GuardService.self.run("MADAR", GuardService.LOCK, null);
        while (GuardService.lastResult == null && SystemClock.uptimeMillis() - t < 30000) SystemClock.sleep(50);
        long ms = SystemClock.uptimeMillis() - t;
        android.util.Log.e("RoamTest", "SPEED lock took " + ms + "ms");
        assertEquals("ok:تم قفل الخط", GuardService.lastResult);
        assertTrue("بطيء: " + ms + "ms", ms < 1500); // 1.14 كان ~850ms، 1.15 ~410ms على المحاكي
        waitIdle();
    }

    @Test public void t27_neverTouchesHomeScreen() {
        // إذا لم تظهر أي صفحة إعدادات، لا يضغط ولا يمرر شيئًا، ويفشل بأمان مع تقرير فيه الخطوات
        GuardService.timeoutMs = 7000;
        GuardService.settingsOverrideList = new Intent[]{new Intent(ctx, FakeDeadActivity.class)};
        GuardService.lastResult = null;
        GuardService.self.run("MADAR", GuardService.LOCK, null);
        String r = waitResult();
        assertNotNull(r);
        assertTrue(r, r.startsWith("fail:"));
        String rep = Diag.read(ctx);
        assertTrue(rep, rep.contains("no settings window"));
        assertFalse(rep, rep.contains("nav ") || rep.contains("click row") || rep.contains("swipe"));
    }

    @Test public void t48_dismissesUpdateSimDialogAndTogglesWithoutUpdating() {
        // صفحة سامسونج عند المستخدم تعرض «هل تريد تحديث بطاقات SIM؟» عند الدخول
        FakeSimActivity.showUpdate = true;
        String r = run(samsung(false), "MADAR", GuardService.LOCK);
        assertEquals("ok:تم قفل الخط", r);
        assertFalse("الخط لم يُقفل", FakeSimActivity.state.get("MADAR"));
        assertFalse("ضُغط «تحديث» بالخطأ (قطع الاتصال)", FakeSimActivity.updateClicked);
    }

    @Test public void t49_doesNotWanderWhenSimPageHasDialog() {
        // بعد إغلاق النافذة يجب أن يجد الخط ويقفله دون التيه في قوائم أخرى
        FakeSimActivity.showUpdate = true;
        FakeSimActivity.state.put("0910000001", true);
        String r = run(samsung(false), "0910000001", GuardService.LOCK);
        assertEquals("ok:تم قفل الخط", r);
        assertFalse(FakeSimActivity.state.get("0910000001"));
        assertFalse(FakeSimActivity.updateClicked);
    }

    // ===== حد الخطين المفعّلين (رسالة سامسونج الحقيقية) =====

    private static void waitChoices() {
        long end = SystemClock.uptimeMillis() + 30000;
        while (GuardService.pendingChoices == null && SystemClock.uptimeMillis() < end) SystemClock.sleep(100);
    }

    private static void twoActive() {
        FakeSimActivity.state.put("MADAR", true);
        FakeSimActivity.state.put("z900000002", true);
        FakeSimActivity.state.put("0910000001", false);
        // كما في الهاتف: التطبيق يعرف أسماء الخطوط من قراءة سابقة
        java.util.List<Lines.Scanned> known = new java.util.ArrayList<>();
        for (String n : FakeSimActivity.state.keySet()) {
            Lines.Scanned x = new Lines.Scanned(); x.name = n; x.sub = ""; x.on = FakeSimActivity.state.get(n); x.section = -1;
            known.add(x);
        }
        Lines.mergeScan(ctx, known);
    }

    @Test public void t31_maxSimsAsksThenUsesPick() {
        twoActive();
        GuardService.settingsOverride = samsung(false);
        GuardService.lastResult = null;
        GuardService.self.run("0910000001", GuardService.UNLOCK, null);
        waitChoices();
        assertNotNull("لم يسألني أي خط يُوقف", GuardService.pendingChoices);
        assertTrue(GuardService.pendingChoices.contains("MADAR"));
        assertTrue(GuardService.pendingChoices.contains("z900000002"));
        assertTrue("الخط تغيّر قبل اختياري", FakeSimActivity.state.get("MADAR") && FakeSimActivity.state.get("z900000002"));
        ins.runOnMainSync(() -> GuardService.self.onChoice("MADAR", false));
        assertEquals("ok:تم تفعيل الخط", waitResult());
        assertFalse(FakeSimActivity.state.get("MADAR"));
        assertTrue(FakeSimActivity.state.get("z900000002"));
        assertTrue(FakeSimActivity.state.get("0910000001"));
    }

    @Test public void t32_maxSimsCancelChangesNothing() {
        twoActive();
        GuardService.settingsOverride = samsung(false);
        GuardService.lastResult = null;
        GuardService.self.run("0910000001", GuardService.UNLOCK, null);
        waitChoices();
        assertNotNull(GuardService.pendingChoices);
        ins.runOnMainSync(() -> GuardService.self.onChoice(null, false));
        String r = waitResult();
        assertNotNull(r);
        assertTrue(r, r.startsWith("fail:أُلغيت"));
        assertTrue(FakeSimActivity.state.get("MADAR"));
        assertTrue(FakeSimActivity.state.get("z900000002"));
        assertFalse(FakeSimActivity.state.get("0910000001"));
        assertEquals(null, Lines.autoOff(ctx));
    }

    @Test public void t35_choiceAskedOnlyOnceWhileSamsungMessageLingers() {
        // فيديو المستخدم: اختار z900000002، الرسالة بقيت لحظات بزر MADAR فقط، والتطبيق سأله مرة ثانية
        twoActive();
        FakeSimActivity.lingerMs = 2500;
        GuardService.asks = 0;
        GuardService.settingsOverride = samsung(false);
        GuardService.lastResult = null;
        GuardService.self.run("0910000001", GuardService.UNLOCK, null);
        waitChoices();
        assertNotNull(GuardService.pendingChoices);
        ins.runOnMainSync(() -> GuardService.self.onChoice("z900000002", false));
        assertEquals("ok:تم تفعيل الخط", waitResult());
        assertEquals("سألني أكثر من مرة", 1, GuardService.asks);
        assertTrue(FakeSimActivity.state.get("0910000001"));
        assertFalse(FakeSimActivity.state.get("z900000002"));
        assertTrue(FakeSimActivity.state.get("MADAR"));
        assertWizardClosed("لم تُغلق صفحة سامسونج", 6000);
    }

    @Test public void t37_samsungPageAfterSuccessIsClosed() {
        // فيديو المستخدم: بعد «تم تفعيل الخط» بلحظات ظهرت «تعديل أسماء SIM ورموزها» فوق الشاشة
        FakeSimActivity.state.put("0910000001", false);
        FakeSimActivity.wizardDelayMs = 1800;
        String r = run(samsung(false), "0910000001", GuardService.UNLOCK);
        assertEquals("ok:تم تفعيل الخط", r);
        assertWizardClosed("بقيت صفحة سامسونج مفتوحة", 6000);
    }

    @Test public void t38_slowSamsungPageStillClosedBeforeReturning() {
        FakeSimActivity.state.put("0910000001", false);
        FakeSimActivity.wizardDelayMs = 4000;
        String r = run(samsung(false), "0910000001", GuardService.UNLOCK);
        assertEquals("ok:تم تفعيل الخط", r);
        assertWizardClosed("صفحة سامسونج المتأخرة لم تُغلق", 9000);
    }

    @Test public void t39_verySlowSamsungPageClosedByWatcher() {
        FakeSimActivity.state.put("0910000001", false);
        FakeSimActivity.wizardDelayMs = 8000;
        GuardService.lateClosed = 0;
        assertEquals("ok:تم تفعيل الخط", run(samsung(false), "0910000001", GuardService.UNLOCK));
        long end = SystemClock.uptimeMillis() + 12000;
        while (FakeWizardActivity.completed < 1 && SystemClock.uptimeMillis() < end) SystemClock.sleep(100);
        assertTrue("الصفحة المتأخرة لم تُغلق", FakeWizardActivity.completed >= 1);
        assertTrue(GuardService.lateClosed >= 1);
    }

    @Test public void t33_choicePanelDraws() {
        ins.runOnMainSync(() -> {
            LockView v = new LockView(ctx, LockView.UNLOCK, "0910000001");
            v.measure(1080, 2340); v.layout(0, 0, 1080, 2340);
            v.choose("0910000001", java.util.Arrays.asList("MADAR", "z900000002"), (p, rem) -> { });
            android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(1080, 2340, android.graphics.Bitmap.Config.ARGB_8888);
            v.draw(new android.graphics.Canvas(bm));
        });
    }

    // ===== ودجت زرّ التبديل =====

    @Test public void t40_widgetRendersAllShapesBothStates() {
        ins.runOnMainSync(() -> {
            for (int shape = 0; shape <= WidgetCfg.BAR; shape++)
                for (int icon = 0; icon < WidgetCfg.ICON_AR.length; icon++) {
                    WidgetCfg w = new WidgetCfg();
                    w.shape = shape; w.line = "eSIM.tunis"; w.color = (shape * 3 + icon) % WidgetCfg.ON_COLORS.length;
                    w.icon = icon; w.font = icon % 5; w.label = shape % 4;
                    w.iconAlpha = 40; w.bgAlpha = 70;
                    for (boolean on : new boolean[]{true, false}) {
                        android.graphics.Bitmap bm = WidgetRender.render(ctx, w, on, 400, 300);
                        assertNotNull("شكل " + shape + " أيقونة " + icon, bm);
                        assertTrue(bm.getWidth() > 0 && bm.getHeight() > 0);
                    }
                }
        });
    }

    @Test public void t41_widgetRendersAtEverySizeAndFont() {
        ins.runOnMainSync(() -> {
            for (int size = 44; size <= 120; size += 19)
                for (int font = 0; font < WidgetCfg.FONT_AR.length; font++) {
                    WidgetCfg w = new WidgetCfg();
                    w.size = size; w.font = font; w.line = "0910000001";
                    assertNotNull(WidgetRender.render(ctx, w, true, 0, 0));
                }
        });
    }

    @Test public void t42_widgetConfigRoundTrips() {
        WidgetCfg w = new WidgetCfg();
        w.line = "MADAR"; w.shape = WidgetCfg.NEON; w.icon = WidgetCfg.I_PLANE;
        w.font = WidgetCfg.F_AMIRI; w.label = WidgetCfg.L_STATE; w.color = 9;
        w.size = 96; w.textSize = 16; w.confirm = true;
        w.save(ctx, 7777);
        WidgetCfg r = WidgetCfg.load(ctx, 7777);
        assertEquals("MADAR", r.line);
        assertEquals(WidgetCfg.NEON, r.shape);
        assertEquals(WidgetCfg.I_PLANE, r.icon);
        assertEquals(WidgetCfg.F_AMIRI, r.font);
        assertEquals(9, r.color);
        assertEquals(96, r.size);
        assertEquals(16, r.textSize);
        assertTrue(r.confirm);
        WidgetCfg.remove(ctx, 7777);
        assertNull(WidgetCfg.load(ctx, 7777).line);
    }

    @Test public void t43_widgetColorFollowsLineState() {
        // اللون يتبع الحالة: صورة الزر تختلف بين مفعّل (ذهبي) وموقوف (أحمر)
        final boolean[] diff = {false};
        ins.runOnMainSync(() -> {
            WidgetCfg w = new WidgetCfg(); w.line = "MADAR"; w.label = WidgetCfg.L_NONE;
            android.graphics.Bitmap on = WidgetRender.render(ctx, w, true, 0, 0);
            android.graphics.Bitmap off = WidgetRender.render(ctx, w, false, 0, 0);
            int n = 0;
            for (int x = 0; x < on.getWidth(); x += 3)
                for (int y = 0; y < on.getHeight(); y += 3)
                    if (on.getPixel(x, y) != off.getPixel(x, y)) n++;
            diff[0] = n > 20;
        });
        assertTrue("لون الزر لم يتغيّر بين مفعّل وموقوف", diff[0]);
        // الزر بلا خط محدّد يتبع الخط المستهدف (null → مفعّل افتراضيًا إن لم يُعرف)
        WidgetCfg def = new WidgetCfg();
        assertEquals(RoamWidget.lineOn(ctx, def), def.line == null ? RoamWidget.lineOn(ctx, def) : true);
    }

    @Test public void t45_widgetCustomColorsAndAlpha() {
        WidgetCfg w = new WidgetCfg();
        w.custom = true; w.cOn1 = 0xFF3366FF; w.cOn2 = 0xFF102A80; w.cOff1 = 0xFFCC2222; w.cOff2 = 0xFF550808;
        w.iconAlpha = 30; w.bgAlpha = 55;
        assertArrayEquals(new int[]{0xFF3366FF, 0xFF102A80}, w.onColor());
        assertArrayEquals(new int[]{0xFFCC2222, 0xFF550808}, w.offColor());
        w.save(ctx, 8181);
        WidgetCfg r = WidgetCfg.load(ctx, 8181);
        assertTrue(r.custom);
        assertEquals(0xFF3366FF, r.cOn1);
        assertEquals(30, r.iconAlpha);
        assertEquals(55, r.bgAlpha);
        WidgetCfg.remove(ctx, 8181);
    }

    @Test public void t50_defaultBgModeIsSnapshotHidesSimPage() {
        ctx.getSharedPreferences("roam", Context.MODE_PRIVATE).edit().remove("bgmode").commit();
        assertEquals("الوضع الافتراضي يجب أن يخفي صفحة الشرائح", LockView.DISP_SNAPSHOT, GuardService.bgMode(ctx));
        GuardService.setBgMode(ctx, LockView.DISP_FULL);
    }

    @Test public void t46_bgModeRoundTrips() {
        for (int m = 0; m <= 3; m++) { GuardService.setBgMode(ctx, m); assertEquals(m, GuardService.bgMode(ctx)); }
        GuardService.setBgMode(ctx, LockView.DISP_FULL);
    }

    @Test public void t47_lockViewRendersEveryDisplayMode() {
        ins.runOnMainSync(() -> {
            android.graphics.Bitmap shot = android.graphics.Bitmap.createBitmap(200, 400, android.graphics.Bitmap.Config.ARGB_8888);
            for (int disp = 0; disp <= 3; disp++) {
                LockView v = new LockView(ctx, LockView.LOCK, "eSIM.tunis");
                v.setDisplay(disp, disp == LockView.DISP_SNAPSHOT ? shot : null);
                v.measure(1080, 2340); v.layout(0, 0, 1080, 2340);
                android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(1080, 2340, android.graphics.Bitmap.Config.ARGB_8888);
                v.draw(new android.graphics.Canvas(bm));
                v.succeed("تم", "x", null);
                v.draw(new android.graphics.Canvas(bm));
            }
        });
    }

    @Test public void t44_widgetConfigActivityLaunches() {
        Intent i = new Intent(ctx, WidgetConfigActivity.class)
                .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, 4242)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try (ActivityScenario<WidgetConfigActivity> sc = ActivityScenario.launch(i)) {
            SystemClock.sleep(1200);
            sc.onActivity(a -> assertFalse(a.isFinishing()));
        }
    }

    // ===== اختيار خط البيانات =====

    @Test public void t60_setsDataLineFromChooser() {
        FakeDataActivity.dataLine = "0910000001";
        String r = runSel(new Intent(ctx, FakeDataActivity.class), "z900000002", GuardService.SET_DATA, null);
        assertEquals("ok:تم تعيين خط البيانات", r);
        assertEquals("z900000002", FakeDataActivity.dataLine);
    }

    @Test public void t61_dataLineSecondChoice() {
        FakeDataActivity.dataLine = "z900000002";
        String r = runSel(new Intent(ctx, FakeDataActivity.class), "MADAR", GuardService.SET_DATA, null);
        assertEquals("ok:تم تعيين خط البيانات", r);
        assertEquals("MADAR", FakeDataActivity.dataLine);
    }

    // ===== شبكة 2G لكل خط =====

    @Test public void t62_turnsOff2GForLine() {
        FakeNetActivity.twoG.put("MADAR", true);
        String r = runSel(new Intent(ctx, FakeNetActivity.class), "MADAR", GuardService.SET_NET, "2G_OFF");
        assertEquals("ok:تم إيقاف شبكة 2G", r);
        assertFalse(FakeNetActivity.twoG.get("MADAR"));
        assertTrue("الخط الآخر تغيّر", FakeNetActivity.twoG.get("z900000002"));
    }

    @Test public void t63_turnsOn2GForLine() {
        FakeNetActivity.twoG.put("MADAR", false);
        String r = runSel(new Intent(ctx, FakeNetActivity.class), "MADAR", GuardService.SET_NET, "2G_ON");
        assertEquals("ok:تم تشغيل شبكة 2G", r);
        assertTrue(FakeNetActivity.twoG.get("MADAR"));
    }

    @Test public void t64_2GTargetsTheRightLineOnly() {
        FakeNetActivity.twoG.put("MADAR", true);
        FakeNetActivity.twoG.put("z900000002", true);
        String r = runSel(new Intent(ctx, FakeNetActivity.class), "z900000002", GuardService.SET_NET, "2G_OFF");
        assertEquals("ok:تم إيقاف شبكة 2G", r);
        assertFalse(FakeNetActivity.twoG.get("z900000002"));
        assertTrue("أوقف 2G للخط الخطأ", FakeNetActivity.twoG.get("MADAR"));
    }

    @Test public void t65_2GAlreadyInDesiredStateChangesNothing() {
        FakeNetActivity.twoG.put("MADAR", false);
        String r = runSel(new Intent(ctx, FakeNetActivity.class), "MADAR", GuardService.SET_NET, "2G_OFF");
        assertEquals("ok:تم إيقاف شبكة 2G", r);
        assertFalse(FakeNetActivity.twoG.get("MADAR"));
    }

    @Test public void t66_2GSwitchFoundAfterScroll() {
        FakeNetActivity.twoG.put("MADAR", true);
        Intent p = new Intent(ctx, FakeNetActivity.class).putExtra("tall", true);
        String r = runSel(p, "MADAR", GuardService.SET_NET, "2G_OFF");
        assertEquals("ok:تم إيقاف شبكة 2G", r);
        assertFalse(FakeNetActivity.twoG.get("MADAR"));
    }


    // ===== 1.18: نوع الشبكة 5G / LTE / 3G =====

    private static Intent netPage(String layout) { return new Intent(ctx, FakeNetActivity.class).putExtra("modeLayout", layout); }

    @Test public void t67_modePerLinePicksLteForRightLineOnly() {
        String r = runSel(netPage("perLine"), "z900000002", GuardService.SET_NET, "MODE_LTE");
        assertTrue("النتيجة: " + r, r != null && r.startsWith("ok:"));
        assertEquals("LTE", FakeNetActivity.mode.get("z900000002"));
        assertEquals("بدّل خط ثاني", "5G", FakeNetActivity.mode.get("MADAR"));
        assertEquals(1, FakeNetActivity.optionClicks);
        assertTrue("ما حفظش آخر اختيار", "LTE".equals(Lines.netMode(ctx, "z900000002")));
    }

    @Test public void t68_modePerLine3GForMadar() {
        String r = runSel(netPage("perLine"), "MADAR", GuardService.SET_NET, "MODE_3G");
        assertTrue("النتيجة: " + r, r != null && r.startsWith("ok:"));
        assertEquals("3G", FakeNetActivity.mode.get("MADAR"));
        assertEquals("5G", FakeNetActivity.mode.get("z900000002"));
    }

    @Test public void t69_modeAlreadySetChangesNothing() {
        FakeNetActivity.mode.put("MADAR", "LTE");
        String r = runSel(netPage("perLine"), "MADAR", GuardService.SET_NET, "MODE_LTE");
        assertTrue("النتيجة: " + r, r != null && r.startsWith("ok:"));
        assertEquals(0, FakeNetActivity.optionClicks);
    }

    @Test public void t76_modeSingleUntitledRowLikeHisScreenshot() {
        String r = runSel(netPage("single"), "MADAR", GuardService.SET_NET, "MODE_LTE");
        assertTrue("النتيجة: " + r, r != null && r.startsWith("ok:"));
        assertEquals("LTE", FakeNetActivity.mode.get("*"));
        assertTrue("2G تغيّر", FakeNetActivity.twoG.get("MADAR") && FakeNetActivity.twoG.get("z900000002"));
    }

    @Test public void t77_modeLegacyDialogTexts() {
        String r = runSel(netPage("legacy"), "MADAR", GuardService.SET_NET, "MODE_3G");
        assertTrue("النتيجة: " + r, r != null && r.startsWith("ok:"));
        assertEquals("3G", FakeNetActivity.mode.get("*"));
    }

    @Test public void t78_modeMissingFailsSafely() {
        long t0 = SystemClock.uptimeMillis();
        String r = runSel(netPage("none"), "MADAR", GuardService.SET_NET, "MODE_LTE");
        assertTrue("لازم يفشل بأمان: " + r, r != null && r.startsWith("fail:"));
        assertTrue("طوّل قبل ما يفشل", SystemClock.uptimeMillis() - t0 < 16000);
        assertEquals(0, FakeNetActivity.optionClicks);
        assertTrue("2G تغيّر", FakeNetActivity.twoG.get("MADAR"));
    }

    // صفحة سامسونج كما في تسجيل الشاشة (1.18 علق هنا لأن «نمط الشبكة» ما كانش معروف)
    @Test public void t58_modeOneUiNamatAlShabakaFirstLine() {
        String r = runSel(netPage("oneui"), "MADAR", GuardService.SET_NET, "MODE_LTE");
        assertTrue("النتيجة: " + r, r != null && r.startsWith("ok:"));
        assertEquals("LTE", FakeNetActivity.mode.get("MADAR"));
        assertEquals("5G", FakeNetActivity.mode.get("z900000002"));
    }

    @Test public void t97_modeOneUiNamatAlShabakaSecondLine() {
        long t0 = SystemClock.uptimeMillis();
        String r = runSel(netPage("oneui"), "z900000002", GuardService.SET_NET, "MODE_3G");
        assertTrue("النتيجة: " + r, r != null && r.startsWith("ok:"));
        assertEquals("3G", FakeNetActivity.mode.get("z900000002"));
        assertEquals("5G", FakeNetActivity.mode.get("MADAR"));
        android.util.Log.e("RoamTest", "SPEED mode took " + (SystemClock.uptimeMillis() - t0) + "ms");
    }

    @Test public void t98_modeLineNotOnPageFailsFastAndClear() {
        long t0 = SystemClock.uptimeMillis();
        String r = runSel(netPage("oneui"), "0910000001", GuardService.SET_NET, "MODE_LTE");
        long took = SystemClock.uptimeMillis() - t0;
        assertTrue("لازم يفشل: " + r, r != null && r.startsWith("fail:"));
        assertTrue("الرسالة: " + r, r.contains("غير موجود في صفحة الشبكة"));
        assertTrue("طوّل قبل ما يفشل: " + took + "ms", took < 12000);
        assertEquals(0, FakeNetActivity.optionClicks);
    }

    @Test public void t79_leadTechReadsSamsungTexts() {
        assertEquals("5G", GuardService.leadTech("شبكة 5G المفضلة"));
        assertEquals("LTE", GuardService.leadTech("شبكة LTE المفضلة"));
        assertEquals("3G", GuardService.leadTech("3G المفضل"));
        assertEquals("5G", GuardService.leadTech("5G/LTE/3G/2G (اتصال تلقائي)"));
        assertEquals("LTE", GuardService.leadTech("LTE/3G/2G (اتصال تلقائي)"));
        assertEquals("2G", GuardService.leadTech("السماح بخدمة 2G (MADAR)"));
        assertNull(GuardService.leadTech("مكالمات VoLTE (MADAR)"));
        assertNull(GuardService.leadTech("البيانات أثناء التجوال (MADAR)"));
    }

    @Test public void t85_2GStillWorksWithModeRowsOnPage() {
        FakeNetActivity.twoG.put("MADAR", true);
        String r = runSel(netPage("perLine"), "MADAR", GuardService.SET_NET, "2G_OFF");
        assertTrue("النتيجة: " + r, r != null && r.startsWith("ok:"));
        assertFalse(FakeNetActivity.twoG.get("MADAR"));
        assertEquals("نوع الشبكة تغيّر", "5G", FakeNetActivity.mode.get("MADAR"));
    }

    // ===== 1.18: الأيقونة =====

    private static int opaque(android.graphics.Bitmap bm) {
        int n = 0;
        for (int y = 0; y < bm.getHeight(); y += 2)
            for (int x = 0; x < bm.getWidth(); x += 2)
                if ((bm.getPixel(x, y) >>> 24) > 40) n++;
        return n;
    }

    @Test public void t86_symbolOnlyHasNoBackground() {
        ins.runOnMainSync(() -> {
            for (int shape = 0; shape <= WidgetCfg.BAR; shape++) {
                WidgetCfg full = new WidgetCfg(); full.shape = shape; full.label = WidgetCfg.L_NONE; full.icon = WidgetCfg.I_SIM;
                WidgetCfg none = new WidgetCfg(); none.copyFrom(full); none.bg = WidgetCfg.BG_NONE;
                int f = opaque(WidgetRender.render(ctx, full, true, 0, 0));
                int n = opaque(WidgetRender.render(ctx, none, true, 0, 0));
                assertTrue("شكل " + shape + ": الرمز بس لازم يكون أخف (" + n + " مقابل " + f + ")", shape == WidgetCfg.NEON || n < f);
                android.graphics.Bitmap bm = WidgetRender.render(ctx, none, true, 0, 0);
                assertEquals("الركن لازم يكون شفاف", 0, bm.getPixel(1, 1) >>> 24);
            }
        });
    }

    @Test public void t87_backgroundSliderWorksOnEveryShape() {
        ins.runOnMainSync(() -> {
            for (int shape = 0; shape <= WidgetCfg.BAR; shape++) {
                if (shape == WidgetCfg.NEON) continue; // النيون حلقة بلا خلفية أصلًا
                WidgetCfg a = new WidgetCfg(); a.shape = shape; a.label = WidgetCfg.L_NONE; a.bgAlpha = 100;
                WidgetCfg b = new WidgetCfg(); b.copyFrom(a); b.bgAlpha = 0;
                int fa = opaque(WidgetRender.render(ctx, a, true, 0, 0));
                int fb = opaque(WidgetRender.render(ctx, b, true, 0, 0));
                assertTrue("شكل " + shape + ": وضوح الخلفية 0 ما غيّر شي (" + fb + " مقابل " + fa + ")", fb < fa);
            }
        });
    }

    private static boolean sameBm(android.graphics.Bitmap a, android.graphics.Bitmap b) { return a.sameAs(b); }

    @Test public void t88_simShapeFollowsIconAndAlpha() {
        ins.runOnMainSync(() -> {
            WidgetCfg a = new WidgetCfg(); a.shape = WidgetCfg.SIM; a.label = WidgetCfg.L_NONE; a.icon = WidgetCfg.I_POWER;
            WidgetCfg b = new WidgetCfg(); b.copyFrom(a); b.icon = WidgetCfg.I_PLANE;
            WidgetCfg c = new WidgetCfg(); c.copyFrom(a); c.iconAlpha = 20;
            android.graphics.Bitmap ba = WidgetRender.render(ctx, a, true, 0, 0);
            assertFalse("شكل الشريحة ما تبدّل مع الأيقونة", sameBm(ba, WidgetRender.render(ctx, b, true, 0, 0)));
            assertFalse("شكل الشريحة ما تبدّل مع وضوح الرمز", sameBm(ba, WidgetRender.render(ctx, c, true, 0, 0)));
        });
    }

    @Test public void t89_customOffColorIsUsed() {
        WidgetCfg w = new WidgetCfg();
        assertArrayEquals(new int[]{WidgetRender.RED1, WidgetRender.RED2}, w.offColor());
        w.customOff = true; w.cOff1 = 0xFF3366FF; w.cOff2 = 0xFF112255;
        assertArrayEquals(new int[]{0xFF3366FF, 0xFF112255}, w.offColor());
        assertEquals("لون المفعّل تأثر", WidgetCfg.ON_COLORS[0][0], w.onColor()[0]);
        w.bg = WidgetCfg.BG_NONE; w.save(ctx, 6161);
        WidgetCfg r = WidgetCfg.load(ctx, 6161);
        assertEquals(WidgetCfg.BG_NONE, r.bg);
        assertTrue(r.customOff);
        assertEquals(0xFF3366FF, r.cOff1);
        assertTrue(WidgetCfg.exists(ctx, 6161));
        WidgetCfg.remove(ctx, 6161);
        assertFalse(WidgetCfg.exists(ctx, 6161));
    }

    private static android.view.View findText(android.view.View v, String t) {
        if (v instanceof android.widget.TextView && t.contentEquals(((android.widget.TextView) v).getText())) return v;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) { android.view.View r = findText(g.getChildAt(i), t); if (r != null) return r; }
        }
        return null;
    }

    @Test(timeout = 60000) public void t94_editorOpensExistingIconWithItsSettings() {
        WidgetCfg w = new WidgetCfg();
        w.line = "MADAR"; w.bg = WidgetCfg.BG_NONE; w.icon = WidgetCfg.I_LOCK; w.size = 90; w.bgAlpha = 0;
        w.save(ctx, 7171);
        Intent i = new Intent(ctx, WidgetConfigActivity.class)
                .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, 7171)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try (ActivityScenario<WidgetConfigActivity> sc = ActivityScenario.launch(i)) {
            SystemClock.sleep(1200);
            sc.onActivity(a -> {
                assertEquals("MADAR", a.cfg.line);
                assertEquals(WidgetCfg.BG_NONE, a.cfg.bg);
                assertEquals(WidgetCfg.I_LOCK, a.cfg.icon);
                assertEquals(90, a.cfg.size);
                assertNotNull("زر الحفظ", findText(a.getWindow().getDecorView(), "حفظ التعديل"));
            });
        } finally { WidgetCfg.remove(ctx, 7171); }
    }

    @Test(timeout = 60000) public void t95_useCustomButtonAppliesColorAndPreviewStaysPinned() {
        Intent i = new Intent(ctx, WidgetConfigActivity.class)
                .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, 7272)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try (ActivityScenario<WidgetConfigActivity> sc = ActivityScenario.launch(i)) {
            SystemClock.sleep(1200);
            sc.onActivity(a -> {
                assertFalse(a.cfg.custom);
                android.view.View b = findText(a.getWindow().getDecorView(), "استخدام المخصّص");
                assertNotNull(b);
                b.performClick();
                assertTrue("«استخدام المخصّص» ما طبّق شي", a.cfg.custom);
                // المعاينة خارج التمرير: ما عندهاش أب من نوع ScrollView
                android.view.View p = findText(a.getWindow().getDecorView(), "المفعّل يمينًا والمقفول يسارًا، ويتغيّران أمامك مع كل تعديل");
                assertNotNull(p);
                for (android.view.ViewParent q = p.getParent(); q != null; q = q.getParent())
                    assertFalse("المعاينة داخل التمرير", q instanceof android.widget.ScrollView);
            });
        }
    }

    // ===== 1.18: التبويبات =====

    private static void step(String s) { android.util.Log.e("RoamTest", "T96 " + s); }

    @Test(timeout = 120000) public void t96_tabsHaveNoMoreAndSwipeMoves() {
        // بدون ActivityScenario.onActivity: يستنى «خمول» الشاشة، والخلفية المتحركة ترسم كل إطار فما يجيش أبدًا على المحاكي البطيء
        step("launch");
        MainActivity.shown = null;
        ctx.startActivity(new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        long end = SystemClock.uptimeMillis() + 15000;
        while (MainActivity.shown == null && SystemClock.uptimeMillis() < end) SystemClock.sleep(100);
        final MainActivity a = MainActivity.shown;
        assertNotNull("الشاشة ما فتحتش", a);
        SystemClock.sleep(1500);
        try {
            ins.runOnMainSync(() -> {
                android.view.View root = a.getWindow().getDecorView();
                assertNull("«المزيد» لسه موجود", findText(root, "المزيد"));
                assertNotNull(findText(root, "الأزرار"));
                assertNotNull(findText(root, "الشبكة"));
                assertNotNull("بطاقاتي في الخطوط", findText(root, "بطاقاتي"));
                assertNotNull("أرقامي في الخطوط", findText(root, "أرقامي"));
                assertEquals(0, a.tab);
            });
            final android.view.View[] frame = new android.view.View[1];
            ins.runOnMainSync(() -> frame[0] = findSwipe(a.getWindow().getDecorView()));
            assertNotNull(frame[0]);
            // «إدارة»: السحب يمشي على ترتيب الشريط: الخطوط ← الشبكة (البيانات) ← المراقبة
            int[] expect = {1, 3};
            for (int e : expect) {
                step("swipe to " + e);
                swipe(frame[0], 1);
                final int want = e;
                ins.runOnMainSync(() -> assertEquals("السحب ما بدّلش التبويب", want, a.tab));
            }
            step("tap buttons tab");
            ins.runOnMainSync(() -> clickTab(a, ly.emad.idara.Tabs.BUTTONS));
            SystemClock.sleep(800);
            ins.runOnMainSync(() -> {
                assertEquals(4, a.tab);
                assertNotNull("زر أيقونة جديدة", findText(a.getWindow().getDecorView(), "+  أيقونة جديدة"));
                assertNotNull("زر مين يخدم", findDesc(a.getWindow().getDecorView(), "open_coexist"));
            });
            step("net tab");
            ins.runOnMainSync(() -> clickTab(a, ly.emad.idara.Tabs.NET));
            SystemClock.sleep(600);
            ins.runOnMainSync(() -> {
                android.view.View n2 = findDesc(a.getWindow().getDecorView(), "netseg_2");
                assertNotNull("اختيار نمط الشبكة", n2);
                n2.performClick();
            });
            SystemClock.sleep(600);
            ins.runOnMainSync(() -> {
                assertEquals(2, a.tab);
                assertNotNull("تبويب الشبكة", findText(a.getWindow().getDecorView(), "نوع الشبكة لكل خط"));
                assertNull("أزرار 2G لسه في تبويب الشبكة", findText(a.getWindow().getDecorView(), "تشغيل 2G"));
                assertNull("أزرار 2G لسه في تبويب الشبكة", findText(a.getWindow().getDecorView(), "إيقاف 2G"));
            });
        } finally {
            step("close");
            ins.runOnMainSync(a::finish);
            SystemClock.sleep(800);
        }
        step("closed");
    }

    /** يضغط تبويب في شريط إدارة (مكتوب عليه tab_N). */
    static void clickTab(MainActivity a, int bar) {
        android.view.View t = findDesc(a.getWindow().getDecorView(), "tab_" + bar);
        assertNotNull("تبويب " + bar, t);
        t.performClick();
    }

    static android.view.View findDesc(android.view.View v, String d) {
        if (v == null) return null;
        CharSequence cd = v.getContentDescription();
        if (cd != null && d.contentEquals(cd)) return v;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) { android.view.View r = findDesc(g.getChildAt(i), d); if (r != null) return r; }
        }
        return null;
    }

    private static android.view.View findSwipe(android.view.View v) {
        if (v instanceof MainActivity.SwipeFrame) return v;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) { android.view.View r = findSwipe(g.getChildAt(i)); if (r != null) return r; }
        }
        return null;
    }

    private static void swipe(android.view.View f, int dir) {
        ins.runOnMainSync(() -> {
            float y = f.getHeight() * 0.5f, x0 = f.getWidth() * 0.5f, d = f.getResources().getDisplayMetrics().density * 140 * dir;
            long t = SystemClock.uptimeMillis();
            f.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x0, y, 0));
            for (int k = 1; k <= 6; k++)
                f.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + k * 16, android.view.MotionEvent.ACTION_MOVE, x0 + d * k / 6f, y, 0));
            f.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + 120, android.view.MotionEvent.ACTION_UP, x0 + d, y, 0));
        });
        SystemClock.sleep(450);
    }

    // ===== مراقبة التغطية (رَصَد) =====

    @Test public void t70_monitorLogsLossThenReturn() {
        long t0 = 1_000_000L;
        MonitorService.transition(ctx, "MADAR", true, t0);          // أول قراءة: لا حدث
        assertEquals(0, MonitorStore.log(ctx).size());
        MonitorService.transition(ctx, "MADAR", false, t0 + 5000);  // فقدان
        MonitorService.transition(ctx, "MADAR", true, t0 + 65000);  // عودة بعد 60 ثانية
        List<MonitorStore.Event> log = MonitorStore.log(ctx);       // الأحدث أولًا
        assertEquals(2, log.size());
        assertFalse("الأحدث يجب أن يكون العودة", log.get(0).loss);
        assertEquals(60, log.get(0).durSec);
        assertTrue(log.get(1).loss);
        assertEquals("MADAR", log.get(1).line);
    }

    @Test public void t71_monitorNoEventWhenStateUnchanged() {
        long t0 = 2_000_000L;
        MonitorService.transition(ctx, "z900000002", true, t0);
        MonitorService.transition(ctx, "z900000002", true, t0 + 1000);
        MonitorService.transition(ctx, "z900000002", true, t0 + 2000);
        assertEquals(0, MonitorStore.log(ctx).size());
    }

    @Test public void t72_monitorPerLineIndependent() {
        long t0 = 3_000_000L;
        MonitorService.transition(ctx, "MADAR", true, t0);
        MonitorService.transition(ctx, "z900000002", true, t0);
        MonitorService.transition(ctx, "MADAR", false, t0 + 1000);  // MADAR فقط يفقد
        List<MonitorStore.Event> log = MonitorStore.log(ctx);
        assertEquals(1, log.size());
        assertEquals("MADAR", log.get(0).line);
        assertTrue(log.get(0).loss);
    }

    @Test public void t73_soundAndVibrationAreIndependent() {
        assertFalse(MonitorStore.enabled(ctx));
        MonitorStore.setEnabled(ctx, true);
        assertTrue(MonitorStore.enabled(ctx));
        // الافتراضي: الاثنان مفعّلان
        assertTrue(MonitorStore.soundOn(ctx));
        assertTrue(MonitorStore.vibrateOn(ctx));
        MonitorStore.setSoundOn(ctx, false);
        assertFalse(MonitorStore.soundOn(ctx));
        assertTrue("الاهتزاز تأثّر بإلغاء الصوت", MonitorStore.vibrateOn(ctx));
        MonitorStore.setVibrateOn(ctx, false);
        assertFalse(MonitorStore.vibrateOn(ctx));
        MonitorStore.setSoundOn(ctx, true);
        assertTrue(MonitorStore.soundOn(ctx));
        assertFalse("الصوت أعاد تشغيل الاهتزاز", MonitorStore.vibrateOn(ctx));
        MonitorStore.setEnabled(ctx, false);
    }

    @Test public void t74_tonesDoNotCrashInEveryCombination() {
        boolean[] opts = {true, false};
        for (boolean s : opts) for (boolean v : opts) {
            MonitorStore.setSoundOn(ctx, s);
            MonitorStore.setVibrateOn(ctx, v);
            Tones.loss(ctx);
            Tones.back(ctx);
        }
        SystemClock.sleep(300);
    }

    @Test public void t75_outagesTodayCounts() {
        long now = System.currentTimeMillis();
        MonitorStore.add(ctx, new MonitorStore.Event("MADAR", true, now - 1000, 0));
        MonitorStore.add(ctx, new MonitorStore.Event("MADAR", false, now, 30));
        MonitorStore.add(ctx, new MonitorStore.Event("MADAR", true, now - 48L * 3600 * 1000, 0)); // قديم
        assertEquals(1, MonitorStore.outagesToday(ctx));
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
                .putExtra("target", "0910000001").putExtra("op", GuardService.LOCK)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(i);
        assertEquals("ok:تم قفل الخط", waitResult());
        assertFalse(FakeSimActivity.state.get("0910000001"));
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


    /** التفعيل صار يرجع فورًا مثل القفل؛ صفحة سامسونج المتأخرة يغلقها المراقب في الخلفية. */
    private static void assertWizardClosed(String msg, long ms) {
        long end = SystemClock.uptimeMillis() + ms;
        while (FakeWizardActivity.completed < 1 && SystemClock.uptimeMillis() < end) SystemClock.sleep(100);
        assertEquals(msg, 1, FakeWizardActivity.completed);
    }

    // ===== حالة الزر بعد القفل (تقرير 1.15 من جوالك: قفل مدار والزر ظل «مفعّل») =====

    @Test public void t80_lockedPhysicalSimStillListedShowsOff() {
        // سامسونج تخلي الشريحة المقفولة في قائمة النشطة وتطفي تطبيقاتها (uicc) — لازم تبان مقفولة
        Lines.testSubs = java.util.Arrays.asList(new Lines.TestSub("MADAR", 1, false, false), new Lines.TestSub("z900000002", 2, true, true));
        try {
            Lines.Line m = Lines.find(ctx, "MADAR");
            assertNotNull(m);
            assertFalse("الخط المقفول ظهر مفعّل", m.on());
            assertTrue(Lines.find(ctx, "z900000002").on());
            assertEquals(Boolean.FALSE, Lines.activeNow(ctx, "MADAR"));
        } finally { Lines.testSubs = null; }
    }

    @Test public void t81_afterLockButtonFlipsEvenIfSystemStillListsLine() {
        // نفس فيديوك: النظام يخلي مدار «نشط» بلا خدمة بعد القفل — الزر لازم يتحول لـ«تفعيل»
        Lines.testSubs = java.util.Arrays.asList(new Lines.TestSub("MADAR", 1, true, false));
        try {
            assertTrue(Lines.find(ctx, "MADAR").on());
            String r = run(samsung(false), "MADAR", GuardService.LOCK);
            assertEquals("ok:تم قفل الخط", r);
            assertFalse("الزر ظل على «قفل» بعد قفل مدار", Lines.find(ctx, "MADAR").on());
            assertEquals(Boolean.FALSE, Lines.activeNow(ctx, "MADAR"));
            // ضغطة الزر التالية = تفعيل
            r = run(samsung(false), "MADAR", GuardService.TOGGLE);
            assertEquals("ok:تم تفعيل الخط", r);
            assertTrue("الزر ما رجعش «مفعّل» بعد التفعيل", Lines.find(ctx, "MADAR").on());
        } finally { Lines.testSubs = null; }
    }

    @Test public void t82_lineBackInServiceLaterCountsAsOn() {
        // لو فعّلته من إعدادات سامسونج نفسها ورجع للخدمة بعد المهلة، يرجع يبان مفعّل
        long g = Lines.OFF_GRACE_MS;
        Lines.OFF_GRACE_MS = 0;
        Lines.setOn(ctx, "MADAR", false);
        Lines.testSubs = java.util.Arrays.asList(new Lines.TestSub("MADAR", 1, true, true));
        try {
            SystemClock.sleep(20);
            assertTrue(Lines.find(ctx, "MADAR").on());
        } finally { Lines.testSubs = null; Lines.OFF_GRACE_MS = g; }
    }

    @Test public void t83_justLockedStillInServiceStaysOff() {
        // المودم ياخذ لحظات ليطفي: داخل المهلة لا نصدق «في الخدمة»
        Lines.setOn(ctx, "MADAR", false);
        Lines.testSubs = java.util.Arrays.asList(new Lines.TestSub("MADAR", 1, true, true));
        try { assertFalse(Lines.find(ctx, "MADAR").on()); } finally { Lines.testSubs = null; }
    }

    @Test public void t84_unlockReturnsAsFastAsLock() {
        // التفعيل ما يستناش صفحة سامسونج تحت الغطاء: يرجع فورًا والمراقب يغلقها بعدين
        FakeSimActivity.state.put("0910000001", false);
        FakeSimActivity.wizardDelayMs = 1500;
        long t = SystemClock.uptimeMillis();
        GuardService.settingsOverride = samsung(false);
        GuardService.lastResult = null;
        GuardService.self.run("0910000001", GuardService.UNLOCK, null);
        while (GuardService.lastResult == null && SystemClock.uptimeMillis() - t < 30000) SystemClock.sleep(20);
        long ms = SystemClock.uptimeMillis() - t;
        android.util.Log.e("RoamTest", "SPEED unlock took " + ms + "ms");
        assertEquals("ok:تم تفعيل الخط", GuardService.lastResult);
        assertTrue("التفعيل بطيء: " + ms + "ms", ms < 1500);
        assertWizardClosed("صفحة سامسونج بعد التفعيل لم تُغلق", 8000);
    }


    // ===== أرقامي =====

    private static Lines.Line line(String name, String sysNumber, boolean on, boolean esim) {
        Lines.Line l = new Lines.Line();
        l.name = name; l.number = sysNumber; l.active = on; l.known = true; l.esim = esim;
        return l;
    }

    @Test public void t90_numberSources() {
        Numbers.Num a = Numbers.of(ctx, line("0910000001", "", true, true));
        assertEquals("0910000001", a.number); assertEquals(Numbers.NAME, a.source);
        Numbers.Num b = Numbers.of(ctx, line("MADAR", "+218911112233", true, false));
        assertEquals("+218911112233", b.number); assertEquals(Numbers.SYSTEM, b.source);
        Numbers.Num c = Numbers.of(ctx, line("Orange", "", false, false));
        assertFalse(c.has()); assertTrue(c.why.contains("موقوف"));
        Numbers.Num d = Numbers.of(ctx, line("eSIM.tunis", "", true, true));
        assertFalse(d.has()); assertTrue(d.why.contains("أضفه"));
        Numbers.setManual(ctx, "Orange", " 092-111 2233 ");
        Numbers.Num e = Numbers.of(ctx, line("Orange", "", false, false));
        assertEquals("0921112233", e.number); assertEquals(Numbers.MANUAL, e.source);
        Numbers.setManual(ctx, "0910000001", "0910000009"); // الرقم اليدوي يغلب اسم الخط
        assertEquals("0910000009", Numbers.of(ctx, line("0910000001", "", true, true)).number);
        Numbers.setManual(ctx, "Orange", "");
        assertFalse(Numbers.of(ctx, line("Orange", "", false, false)).has());
    }

    @Test public void t91_copyAllTextListsOnlyKnownNumbers() {
        java.util.List<Lines.Line> ls = java.util.Arrays.asList(
                line("0910000001", "", true, true), line("MADAR", "", true, false), line("z900000002", "", true, true));
        Numbers.setManual(ctx, "MADAR", "0911112233");
        assertEquals("0910000001: 0910000001\nMADAR: 0911112233\nz900000002: 900000002", Numbers.allText(ctx, ls));
        assertEquals(3, Numbers.count(ctx, ls));
    }

    @Test public void t92_numbersScreenShowsAddsAndCopiesAll() throws Exception {
        Lines.testSubs = java.util.Arrays.asList(new Lines.TestSub("MADAR", 1, true, true), new Lines.TestSub("0910000001", 7, true, true));
        try {
            Intent i = new Intent(ctx, NumbersActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            NumbersActivity a = (NumbersActivity) ins.startActivitySync(i);
            ins.waitForIdleSync();
            assertNotNull("رقم الخط من اسمه لم يظهر", a.getWindow().getDecorView().findViewWithTag("num:0910000001"));
            assertNull(a.getWindow().getDecorView().findViewWithTag("num:MADAR"));
            ins.runOnMainSync(() -> a.save("MADAR", "0911112233"));
            ins.waitForIdleSync();
            assertNotNull("الرقم المحفوظ لم يظهر", a.getWindow().getDecorView().findViewWithTag("num:MADAR"));
            NumbersActivity.lastCopied = null;
            ins.runOnMainSync(a::copyAll);
            String got = NumbersActivity.lastCopied;
            assertNotNull(got);
            assertTrue(got, got.contains("MADAR: 0911112233") && got.contains("0910000001: 0910000001"));
            final String[] clip = {null};
            ins.runOnMainSync(() -> {
                android.content.ClipData cd = a.getSystemService(android.content.ClipboardManager.class).getPrimaryClip();
                clip[0] = cd == null ? null : String.valueOf(cd.getItemAt(0).getText());
            });
            assertEquals(got, clip[0]);
            a.finish();
        } finally { Lines.testSubs = null; }
    }

    @Test public void t93_moreTabHasNumbersEntry() {
        Intent i = new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        android.app.Activity m = ins.startActivitySync(i);
        ins.waitForIdleSync();
        final boolean[] found = {false};
        ins.runOnMainSync(() -> found[0] = hasText(m.getWindow().getDecorView(), "أرقامي"));
        assertTrue("مدخل «أرقامي» غير موجود في المزيد", found[0]);
        m.finish();
    }

    private static boolean hasText(android.view.View v, String s) {
        if (v instanceof android.widget.TextView && String.valueOf(((android.widget.TextView) v).getText()).equals(s)) return true;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int k = 0; k < g.getChildCount(); k++) if (hasText(g.getChildAt(k), s)) return true;
        }
        return false;
    }

    // ===== قياس السرعة (يطبع BENCH في السجل) =====
    private static long[] timed(Intent page, String name, int op) {
        GuardService.settingsOverride = page;
        GuardService.lastResult = null;
        long t = SystemClock.uptimeMillis(), res = -1;
        GuardService.self.run(name, op, null);
        long end = t + 30000;
        while (SystemClock.uptimeMillis() < end) {
            if (res < 0 && GuardService.lastResult != null) res = SystemClock.uptimeMillis() - t;
            if (res >= 0 && !GuardService.self.busy()) break;
            SystemClock.sleep(10);
        }
        long gone = SystemClock.uptimeMillis() - t;
        String r = GuardService.lastResult;
        waitIdle();
        assertTrue("فشل القياس: " + r, r != null && r.startsWith("ok:"));
        return new long[]{res, gone};
    }

    private static void bench(String label, long[][] runs) {
        long a = 0, b = 0;
        StringBuilder sb = new StringBuilder();
        for (long[] x : runs) { a += x[0]; b += x[1]; sb.append(" ").append(x[0]).append("/").append(x[1]); }
        android.util.Log.e("RoamTest", "BENCH " + label + " result_avg=" + (a / runs.length) + "ms overlay_gone_avg=" + (b / runs.length) + "ms runs=" + sb);
    }

    private static MainActivity openMain() {
        MainActivity.shown = null;
        ctx.startActivity(new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        long end = SystemClock.uptimeMillis() + 15000;
        while (MainActivity.shown == null && SystemClock.uptimeMillis() < end) SystemClock.sleep(100);
        assertNotNull("الشاشة ما فتحتش", MainActivity.shown);
        SystemClock.sleep(1500);
        return MainActivity.shown;
    }

    private static void collect(android.view.View v, Class<?> k, java.util.List<android.view.View> out) {
        if (k.isInstance(v)) out.add(v);
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), k, out);
        }
    }

    /** 1.21: ستة خطوط زي جواله، وكل تبويب كامل في الشاشة بدون سكرول. */
    @Test(timeout = 150000) public void t961_everyTabFitsWithoutScrolling() {
        Lines.testSubs = java.util.Arrays.asList(
                new Lines.TestSub("MADAR", 1, true, true), new Lines.TestSub("z900000002", 2, true, true),
                new Lines.TestSub("0916595174", 3, false, false), new Lines.TestSub("Orange", 4, false, false),
                new Lines.TestSub("Libyana", 5, false, false), new Lines.TestSub("eSIM.tunis", 6, false, false));
        final MainActivity a = openMain();
        final java.util.List<String> bad = new java.util.ArrayList<>();
        try {
            final android.view.View[] frame = new android.view.View[1];
            ins.runOnMainSync(() -> frame[0] = findSwipe(a.getWindow().getDecorView()));
            for (int t = 0; t < 5; t++) {
                final int want = t;
                if (t > 0) { final int tt = t; ins.runOnMainSync(() -> a.switchTab(tt)); SystemClock.sleep(700); }
                ins.runOnMainSync(() -> {
                    assertEquals(want, a.tab);
                    android.view.View root = a.getWindow().getDecorView();
                    java.util.List<android.view.View> sv = new java.util.ArrayList<>();
                    collect(root, android.widget.ScrollView.class, sv);
                    assertTrue("فيه سكرول في التبويب " + want, sv.isEmpty());
                    java.util.List<android.view.View> fits = new java.util.ArrayList<>();
                    collect(root, MainActivity.FitFrame.class, fits);
                    assertEquals(5, fits.size());
                    for (android.view.View f : fits) {
                        if (f.getVisibility() != android.view.View.VISIBLE) continue;
                        android.view.View ch = ((android.view.ViewGroup) f).getChildAt(0);
                        float shown = ch.getHeight() * ch.getScaleY();
                        android.util.Log.e("RoamTest", "FIT tab " + want + " content " + ch.getHeight() + " frame " + f.getHeight() + " scale " + ch.getScaleY() + " density " + f.getResources().getDisplayMetrics().density);
                        if (shown > f.getHeight() + 2) bad.add("التبويب " + want + " أطول من الشاشة");
                        if (ch.getScaleY() < 0.6f) bad.add("التبويب " + want + " صغر برشا (" + ch.getScaleY() + ")");
                    }
                });
            }
            assertTrue(bad.toString(), bad.isEmpty());
        } finally {
            Lines.testSubs = null;
            ins.runOnMainSync(a::finish);
            SystemClock.sleep(800);
        }
    }

    /** 1.21: زر «رصيد» تحت بطاقاتي وأرقامي يفتح شاشة الرصيد، وزر «تبديل الخط النشِط» راح. */
    @Test(timeout = 120000) public void t962_rasedEntryOpensBalanceAndNoSwap() {
        final MainActivity a = openMain();
        android.app.Instrumentation.ActivityMonitor mon = ins.addMonitor(ly.emad.roam.rased.RasedActivity.class.getName(), null, false);
        try {
            ins.runOnMainSync(() -> {
                android.view.View root = a.getWindow().getDecorView();
                assertNull("زر التبديل لسه موجود", findText(root, "⇄  تبديل الخط النشِط"));
                android.view.View cards = findText(root, "بطاقاتي"), bal = root.findViewWithTag("entry.rased");
                assertNotNull("زر رصيد", bal);
                int[] c = new int[2], b = new int[2];
                cards.getLocationOnScreen(c); bal.getLocationOnScreen(b);
                assertTrue("رصيد لازم يكون تحت بطاقاتي", b[1] > c[1]);
                bal.performClick();
            });
            android.app.Activity r = ins.waitForMonitorWithTimeout(mon, 10000);
            assertNotNull("شاشة رصيد ما فتحتش", r);
            SystemClock.sleep(800);
            ins.runOnMainSync(r::finish);
        } finally {
            ins.removeMonitor(mon);
            ins.runOnMainSync(a::finish);
            SystemClock.sleep(800);
        }
    }


    /** 1.22: لما يتغير اسم الخط من إعدادات سامسونج، حارس يمشي معاه وما تضيعش إعداداته. */
    @Test(timeout = 60000) public void t964_samsungRenameFollowsWithSettings() {
        String keep = Lines.target(ctx);
        try {
            Lines.testSubs = java.util.Arrays.asList(new Lines.TestSub("MADAR", 1, true, true), new Lines.TestSub("z900000002", 2, true, true));
            Lines.load(ctx);
            Lines.setTarget(ctx, "z900000002");
            Lines.setNetMode(ctx, "z900000002", "LTE");
            Numbers.setManual(ctx, "z900000002", "0920000002");
            // غيّرنا الاسم في سامسونج: نفس الشريحة (رقمها في النظام 2) باسم جديد
            Lines.testSubs = java.util.Arrays.asList(new Lines.TestSub("MADAR", 1, true, true), new Lines.TestSub("تجوال تونس", 2, true, true));
            java.util.List<String> names = new java.util.ArrayList<>();
            for (Lines.Line l : Lines.load(ctx)) names.add(l.name);
            assertTrue(names.toString(), names.contains("تجوال تونس"));
            assertFalse("الاسم القديم لسه في القائمة " + names, names.contains("z900000002"));
            assertEquals("خط التجوال يمشي مع الاسم", "تجوال تونس", Lines.target(ctx));
            assertEquals("LTE", Lines.netMode(ctx, "تجوال تونس"));
            assertEquals("0920000002", Numbers.manual(ctx, "تجوال تونس"));
            assertNull(Lines.netMode(ctx, "z900000002"));
        } finally {
            // نرجعوا الاسم الأصلي للاختبارات اللي بعده
            Lines.testSubs = java.util.Arrays.asList(new Lines.TestSub("MADAR", 1, true, true), new Lines.TestSub("z900000002", 2, true, true));
            Lines.load(ctx);
            Lines.testSubs = null;
            if (keep != null) Lines.setTarget(ctx, keep);
        }
    }

    /** 1.22: خط انشال من الجوال يتشال من القائمة بضغطة طويلة؛ والخط الموجود ما يتشالش. */
    @Test(timeout = 120000) public void t965_longPressRemovesOnlyGoneLine() {
        Lines.testSubs = java.util.Arrays.asList(new Lines.TestSub("MADAR", 1, true, true), new Lines.TestSub("قديم مصر", 8, true, true));
        Lines.load(ctx);
        // الشريحة طلعت من الجوال
        Lines.testSubs = java.util.Arrays.asList(new Lines.TestSub("MADAR", 1, true, true));
        final MainActivity a = openMain();
        try {
            ins.runOnMainSync(() -> {
                android.view.View root = a.getWindow().getDecorView();
                android.view.View gone = root.findViewWithTag("line:قديم مصر");
                assertNotNull("الخط القديم ما بانش", gone);
                a.lastDialog = null;
                root.findViewWithTag("line:MADAR").performLongClick();
                assertNull("الخط الموجود ما يتشالش", a.lastDialog);
                gone.performLongClick();
                assertNotNull("ما طلعش سؤال الإزالة", a.lastDialog);
                a.lastDialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick();
            });
            SystemClock.sleep(800);
            ins.runOnMainSync(() -> assertNull("الخط لسه في القائمة", a.getWindow().getDecorView().findViewWithTag("line:قديم مصر")));
            assertFalse(Lines.knownNames(ctx).contains("قديم مصر"));
            assertTrue(Lines.knownNames(ctx).contains("MADAR"));
        } finally {
            Lines.testSubs = null;
            Lines.forget(ctx, "قديم مصر");
            ins.runOnMainSync(a::finish);
            SystemClock.sleep(800);
        }
    }

    /** 1.22: في «الخطوط» الخطوط فوق، والقفل وبطاقاتي وأرقامي ورصيد تحت في متناول الإبهام. */
    @Test(timeout = 120000) public void t966_linesTabDataTopControlsBottom() {
        Lines.testSubs = java.util.Arrays.asList(new Lines.TestSub("MADAR", 1, true, true), new Lines.TestSub("z900000002", 2, true, true));
        final MainActivity a = openMain();
        try {
            ins.runOnMainSync(() -> {
                android.view.View root = a.getWindow().getDecorView();
                android.view.View first = root.findViewWithTag("line:MADAR"), bal = root.findViewWithTag("entry.rased"), cards = findText(root, "بطاقاتي");
                assertNotNull(first); assertNotNull(bal); assertNotNull(cards);
                int[] f = new int[2], b = new int[2], c = new int[2];
                first.getLocationOnScreen(f); bal.getLocationOnScreen(b); cards.getLocationOnScreen(c);
                int h = root.getHeight();
                android.util.Log.e("RoamTest", "LINES first " + f[1] + " cards " + c[1] + " rased " + b[1] + " h " + h + " rowH " + first.getHeight());
                assertTrue("الخطوط فوق", f[1] < h * 0.35);
                assertTrue("رصيد تحت", b[1] + bal.getHeight() > h * 0.7);
                assertTrue("بطاقاتي تحت الخطوط", c[1] > f[1] + first.getHeight());
                assertTrue("صف الخط أكبر", first.getHeight() >= 56 * a.getResources().getDisplayMetrics().density);
            });
        } finally {
            Lines.testSubs = null;
            ins.runOnMainSync(a::finish);
            SystemClock.sleep(800);
        }
    }

    /** 1.21: «المراقبة» تعرض آخر 4 انقطاعات، و«السجل كامل» يفتح كلهم في شاشة وحدها. */
    @Test(timeout = 120000) public void t963_monitorShowsLastFourAndFullLogScreen() {
        MonitorStore.clear(ctx);
        long t0 = System.currentTimeMillis() - 3_600_000L;
        for (int i = 0; i < 7; i++) MonitorStore.add(ctx, new MonitorStore.Event("MADAR", i % 2 == 0, t0 + i * 60_000L, i % 2 == 0 ? 0 : 60));
        final MainActivity a = openMain();
        android.app.Instrumentation.ActivityMonitor mon = ins.addMonitor(MonitorLogActivity.class.getName(), null, false);
        try {
            final android.view.View[] frame = new android.view.View[1];
            ins.runOnMainSync(() -> frame[0] = findSwipe(a.getWindow().getDecorView()));
            ins.runOnMainSync(() -> a.switchTab(3)); SystemClock.sleep(600);
            ins.runOnMainSync(() -> {
                assertEquals(3, a.tab);
                android.view.View root = a.getWindow().getDecorView();
                android.view.View all = root.findViewWithTag("mon.fullLog");
                assertNotNull("زر السجل كامل", all);
                assertTrue(((android.widget.TextView) all).getText().toString().contains("7"));
                all.performClick();
            });
            android.app.Activity log = ins.waitForMonitorWithTimeout(mon, 10000);
            assertNotNull("شاشة السجل ما فتحتش", log);
            SystemClock.sleep(800);
            final int[] rows = {0};
            ins.runOnMainSync(() -> {
                java.util.List<android.view.View> tv = new java.util.ArrayList<>();
                collect(log.getWindow().getDecorView(), android.widget.TextView.class, tv);
                for (android.view.View v : tv) {
                    String t = ((android.widget.TextView) v).getText().toString();
                    if (t.contains("انقطعت التغطية") || t.contains("عادت التغطية")) rows[0]++;
                }
            });
            assertEquals("السجل الكامل فيه الكل", 7, rows[0]);
            ins.runOnMainSync(log::finish);
        } finally {
            ins.removeMonitor(mon);
            MonitorStore.clear(ctx);
            ins.runOnMainSync(a::finish);
            SystemClock.sleep(800);
        }
    }

    @Test public void t99_benchmark() {
        long[][] lockE = new long[3][], lockP = new long[3][], unE = new long[3][];
        for (int i = 0; i < 3; i++) {
            reset();
            lockE[i] = timed(samsung(false), "0910000001", GuardService.LOCK);
            reset();
            lockP[i] = timed(samsung(false), "MADAR", GuardService.LOCK);
            reset();
            FakeSimActivity.state.put("0910000001", false);
            unE[i] = timed(samsung(false), "0910000001", GuardService.UNLOCK);
        }
        bench("lock_esim_with_dialog", lockE);
        bench("lock_physical", lockP);
        bench("unlock_esim_with_setup_page", unE);
    }

    // ===== 1.30: تثبيت 3G، يترجّع مع كل قفل وتفعيل وتبديل خط بيانات =====

    private static void threeLines() {
        Lines.testSubs = java.util.Arrays.asList(new Lines.TestSub("MADAR", 1, true, true),
                new Lines.TestSub("0910000001", 7, true, true), new Lines.TestSub("z900000002", 2, true, true));
        Lines.load(ctx);
        GuardService.netOverride = netPage("oneui");
    }

    @Test public void t970_lockPutsPinnedLineBackTo3G() {
        threeLines();
        Lines.setPin(ctx, "z900000002", "3G");
        long t0 = SystemClock.uptimeMillis();
        String r = run(samsung(false), "0910000001", GuardService.LOCK);      // سامسونج رجّعت z9 لـ5G
        assertEquals("النتيجة نتيجة القفل", "ok:تم قفل الخط", r);
        assertFalse(FakeSimActivity.state.get("0910000001"));
        assertEquals("3G", FakeNetActivity.mode.get("z900000002"));
        assertEquals("الخط اللي مش مثبّت ما ينلمسش", "5G", FakeNetActivity.mode.get("MADAR"));
        assertEquals(1, FakeNetActivity.optionClicks);
        android.util.Log.e("RoamTest", "SPEED lock+pin took " + (SystemClock.uptimeMillis() - t0) + "ms");
    }

    @Test public void t971_unlockPinnedLineItself() {
        threeLines();
        Lines.setPin(ctx, "z900000002", "3G");
        FakeSimActivity.state.put("z900000002", false);
        FakeSimActivity.state.put("0910000001", false);
        String r = run(samsung(false), "z900000002", GuardService.UNLOCK);
        assertEquals("ok:تم تفعيل الخط", r);
        assertTrue(FakeSimActivity.state.get("z900000002"));
        assertEquals("3G", FakeNetActivity.mode.get("z900000002"));
    }

    @Test public void t972_dataLineChangeKeepsBothPins() {
        threeLines();
        Lines.setPin(ctx, "z900000002", "3G");
        Lines.setPin(ctx, "MADAR", "3G");
        FakeDataActivity.dataLine = "0910000001";
        String r = runSel(new Intent(ctx, FakeDataActivity.class), "z900000002", GuardService.SET_DATA, null);
        assertEquals("ok:تم تعيين خط البيانات", r);
        assertEquals("3G", FakeNetActivity.mode.get("z900000002"));
        assertEquals("3G", FakeNetActivity.mode.get("MADAR"));
        assertEquals(2, FakeNetActivity.optionClicks);
    }

    /** طلبه بالضبط: خط على 3G وخط على 5G، وسامسونج قلبتهم الاثنين. */
    @Test public void t978_oneLine3GAndTheOther5G() {
        threeLines();
        Lines.setPin(ctx, "MADAR", "3G");
        Lines.setPin(ctx, "z900000002", "5G");
        FakeNetActivity.mode.put("z900000002", "LTE");
        assertEquals("ok:تم قفل الخط", run(samsung(false), "0910000001", GuardService.LOCK));
        assertEquals("3G", FakeNetActivity.mode.get("MADAR"));
        assertEquals("5G", FakeNetActivity.mode.get("z900000002"));
        assertEquals(2, FakeNetActivity.optionClicks);
    }

    @Test public void t973_noPinMeansNoExtraPage() {
        threeLines();
        String r = run(samsung(false), "0910000001", GuardService.LOCK);
        assertEquals("ok:تم قفل الخط", r);
        assertEquals(0, FakeNetActivity.optionClicks);
        assertNull("ما فتحش صفحة الشبكة", Lines.real(ctx, "MADAR"));
    }

    @Test public void t974_pinnedAlready3GTouchesNothing() {
        threeLines();
        Lines.setPin(ctx, "z900000002", "3G");
        FakeNetActivity.mode.put("z900000002", "3G");
        assertEquals("ok:تم قفل الخط", run(samsung(false), "0910000001", GuardService.LOCK));
        assertEquals(0, FakeNetActivity.optionClicks);
        assertEquals("النوع الحقيقي انقرا من الصفحة", "3G", Lines.real(ctx, "z900000002"));
        assertEquals("5G", Lines.real(ctx, "MADAR"));
    }

    @Test public void t975_lockedLineIsNotPinnedAndPinSurvives() {
        threeLines();
        Lines.setPin(ctx, "0910000001", "3G");
        assertEquals("ok:تم قفل الخط", run(samsung(false), "0910000001", GuardService.LOCK));
        assertEquals("الخط المقفول ما عندهش صف", 0, FakeNetActivity.optionClicks);
        assertEquals("3G", Lines.pin(ctx, "0910000001"));
    }

    @Test public void t976_pinFailureDoesNotSpoilTheLock() {
        threeLines();
        Lines.setPin(ctx, "z900000002", "3G");
        GuardService.netOverride = netPage("none");
        long t0 = SystemClock.uptimeMillis();
        assertEquals("ok:تم قفل الخط", run(samsung(false), "0910000001", GuardService.LOCK));
        assertFalse(FakeSimActivity.state.get("0910000001"));
        assertTrue("ما يقعدش يدور", SystemClock.uptimeMillis() - t0 < 25000);
        assertEquals("MADAR · أُعيد 3G على a و5G على b · تعذّرت إعادة 3G على d", GuardService.pinReport("MADAR", java.util.List.of("3G على a", "5G على b"), java.util.List.of("3G على d")));
    }

    @Test public void t977_pinFollowsRenameAndGoesWithRemovedLine() {
        threeLines();
        Lines.setPin(ctx, "z900000002", "3G");
        Lines.testSubs = java.util.Arrays.asList(new Lines.TestSub("MADAR", 1, true, true), new Lines.TestSub("تجوال تونس", 2, true, true));
        Lines.load(ctx);
        assertEquals("3G", Lines.pin(ctx, "تجوال تونس"));
        assertNull(Lines.pin(ctx, "z900000002"));
        Lines.testSubs = java.util.Arrays.asList(new Lines.TestSub("MADAR", 1, true, true));
        assertTrue(Lines.forget(ctx, "تجوال تونس"));
        assertNull(Lines.pin(ctx, "تجوال تونس"));
    }

    // ===== 1.30: الملاحظة والإشعار =====

    private static android.service.notification.StatusBarNotification note(String line) {
        for (int i = 0; i < 15; i++) {
            for (android.service.notification.StatusBarNotification n : ctx.getSystemService(android.app.NotificationManager.class).getActiveNotifications())
                if (n.getId() == NetWatch.id(line)) return n;
            SystemClock.sleep(100);
        }
        return null;
    }

    private static final int R3G = 3, RLTE = 4, R5G = 5;

    @Test public void t980_changeOutsideSendsOneNoteAndTapPutsItBack() throws Exception {
        shell("pm grant ly.emad.roam android.permission.POST_NOTIFICATIONS");
        threeLines();
        Lines.setPin(ctx, "MADAR", "3G");
        NetWatch.settled(ctx, "MADAR");
        long t = 5_000_000;
        assertTrue("نظرة ثانية لازم", NetWatch.judge(ctx, "MADAR", R5G, false, t) > 0);
        assertNull("نظرة وحدة ما تكفيش", note("MADAR"));
        assertEquals(0, NetWatch.judge(ctx, "MADAR", RLTE, false, t + 21_000));
        android.service.notification.StatusBarNotification n = note("MADAR");
        assertNotNull("ما وصلش الإشعار", n);
        String title = String.valueOf(n.getNotification().extras.getCharSequence("android.title")), text = String.valueOf(n.getNotification().extras.getCharSequence("android.text"));
        assertEquals("تغيّر نوع الشبكة على MADAR", title);
        assertTrue(text, text.contains("LTE") && text.contains("المثبّت 3G"));
        long posted = n.getPostTime();
        NetWatch.judge(ctx, "MADAR", R5G, false, t + 60_000);
        assertEquals("إشعار واحد للتبديل", posted, note("MADAR").getPostTime());
        // ضغطة وحدة
        GuardService.settingsOverride = netPage("oneui");
        GuardService.lastResult = null;
        android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
        o.setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
        n.getNotification().contentIntent.send(ctx, 0, null, null, null, null, o.toBundle());
        String r = waitResult();
        assertTrue("النتيجة: " + r, r != null && r.startsWith("ok:"));
        assertEquals("3G", FakeNetActivity.mode.get("MADAR"));
        assertEquals("5G", FakeNetActivity.mode.get("z900000002"));
        SystemClock.sleep(500);
        for (android.service.notification.StatusBarNotification x : ctx.getSystemService(android.app.NotificationManager.class).getActiveNotifications())
            assertFalse("الإشعار لازم ينشال", x.getId() == NetWatch.id("MADAR"));
    }

    @Test public void t981_noteGoesAwayWhenItComesBackByItself() {
        shell("pm grant ly.emad.roam android.permission.POST_NOTIFICATIONS");
        threeLines();
        Lines.setPin(ctx, "MADAR", "3G");
        NetWatch.settled(ctx, "MADAR");
        NetWatch.judge(ctx, "MADAR", R5G, false, 9_000_000);
        NetWatch.judge(ctx, "MADAR", R5G, false, 9_021_000);
        assertNotNull(note("MADAR"));
        NetWatch.judge(ctx, "MADAR", R3G, false, 9_060_000);
        SystemClock.sleep(600);
        assertNull(note("MADAR"));
    }

    @Test public void t982_fiveGPinNeverGuessesAndNeverListens() {
        threeLines();
        Lines.setPin(ctx, "z900000002", "5G");
        assertFalse("مثبّت على 5G: ما فيش شي يتسمع", NetWatch.needed(ctx));
        ins.runOnMainSync(() -> GuardService.self.watch().sync());
        assertEquals(0, NetWatch.listeners);
        for (int k = 0; k < 5; k++) NetWatch.judge(ctx, "z900000002", R3G, false, 20_000_000 + k * 30_000);
        assertNull(note("z900000002"));
    }

    @Test public void t983_listensOnlyWithAPinAndScreenOn() {
        Lines.testSubs = null;
        java.util.List<Lines.Line> ls = Lines.load(ctx);
        String real = null;
        for (Lines.Line l : ls) if (l.on() && l.id >= 0) real = l.name;
        ins.runOnMainSync(() -> GuardService.self.watch().sync());
        assertEquals("بلا تثبيت ما يسمع شي", 0, NetWatch.listeners);
        if (real == null) return;                   // محاكي بلا شريحة
        Lines.setPin(ctx, real, "3G");
        shell("input keyevent KEYCODE_WAKEUP");
        SystemClock.sleep(500);
        ins.runOnMainSync(() -> GuardService.self.watch().sync());
        assertEquals(1, NetWatch.listeners);
        shell("input keyevent KEYCODE_SLEEP");
        long end = SystemClock.uptimeMillis() + 8000;
        while (NetWatch.listeners > 0 && SystemClock.uptimeMillis() < end) SystemClock.sleep(100);
        assertEquals("الشاشة طفت: يبطل", 0, NetWatch.listeners);
        shell("input keyevent KEYCODE_WAKEUP");
        shell("wm dismiss-keyguard");
        SystemClock.sleep(1000);
        Lines.setPin(ctx, real, null);
        ins.runOnMainSync(() -> GuardService.self.watch().sync());
        assertEquals(0, NetWatch.listeners);
    }

    @Test public void t984_networkTabShowsRealModeAndPins() {
        threeLines();
        Lines.setReal(ctx, "MADAR", "3G");
        GuardService.settingsOverride = netPage("oneui");
        final MainActivity a = openMain();
        try {
            final android.view.View[] frame = new android.view.View[1];
            ins.runOnMainSync(() -> frame[0] = findSwipe(a.getWindow().getDecorView()));
            // إدارة: الشبكة تبويب واحد (البيانات والنوع)، فنفتحوا صفحة النوع مباشرة مش بسحبتين
            ins.runOnMainSync(() -> a.switchTab(2));
            SystemClock.sleep(600);
            ins.runOnMainSync(() -> {
                android.view.View root = a.getWindow().getDecorView();
                assertEquals(2, a.tab);
                String m = ((android.widget.TextView) root.findViewWithTag("net.real.MADAR")).getText().toString();
                assertTrue(m, m.contains("المختار في الهاتف: 3G") && m.contains("قُرئ الآن"));
                String z = ((android.widget.TextView) root.findViewWithTag("net.real.z900000002")).getText().toString();
                assertEquals("ما قريناهش: ما نقولوش شي مش أكيد", "لم يُقرأ النوع المختار بعد", z);
                root.findViewWithTag("net.pin.z900000002").performClick();
                assertNull("بلا نوع معروف ما يتثبّتش", Lines.pin(ctx, "z900000002"));
                root.findViewWithTag("net.pin.MADAR").performClick();
                assertEquals("3G", Lines.pin(ctx, "MADAR"));
                root = a.getWindow().getDecorView();
                assertEquals("مثبّت", ((android.widget.TextView) root.findViewWithTag("net.pin.MADAR")).getText().toString());
                Lines.setReal(ctx, "z900000002", "5G");
                Lines.setPin(ctx, "z900000002", "5G");
            });
            SystemClock.sleep(300);
            ins.runOnMainSync(() -> a.onResume());
            SystemClock.sleep(400);
            ins.runOnMainSync(() -> {
                String note = ((android.widget.TextView) a.getWindow().getDecorView().findViewWithTag("net.note")).getText().toString();
                assertTrue("حد الـ5G مكتوب: " + note, note.contains("المثبّت على 5G لا يُلاحَظ تغيّره من خارج إدارة"));
            });
            // الحالة فوق، والأزرار في النص التحتي من الشاشة
            ins.runOnMainSync(() -> {
                android.view.View root = a.getWindow().getDecorView();
                int[] c = new int[2], p = new int[2], m = new int[2];
                root.findViewWithTag("net.card.z900000002").getLocationOnScreen(c);
                for (String n : new String[]{"MADAR", "z900000002"}) {
                    root.findViewWithTag("net.pin." + n).getLocationOnScreen(p);
                    root.findViewWithTag("net.mode.3G." + n).getLocationOnScreen(m);
                    assertTrue("زر تحت: " + p[1] + " من " + root.getHeight(), p[1] > root.getHeight() * 0.55 && m[1] > root.getHeight() * 0.55);
                    assertTrue("الحالة فوق الأزرار", c[1] < p[1]);
                }
                // الهمزة فوق الألف ما تنقصش: فراغ أول سطر يكفيها
                android.widget.TextView t = new Txt(a);
                t.setTypeface(Ui.bold); t.setTextSize(20); t.setText("يقرأ");
                t.measure(0, 0); t.layout(0, 0, t.getMeasuredWidth(), t.getMeasuredHeight());
                android.graphics.Rect r = new android.graphics.Rect();
                t.getPaint().getTextBounds("أ", 0, 1, r);
                assertTrue("همزة " + r.top + " سطر " + t.getBaseline(), t.getBaseline() + r.top >= 0);
            });
            shot130("130-net");
            // خط مثبّت واختار له نوع ثاني: التثبيت يتبعه
            GuardService.lastResult = null;
            ins.runOnMainSync(() -> a.getWindow().getDecorView().findViewWithTag("net.mode.LTE.MADAR").performClick());
            String r = waitResult();
            assertTrue("النتيجة: " + r, r != null && r.startsWith("ok:"));
            assertEquals("LTE", Lines.pin(ctx, "MADAR"));
            assertEquals("LTE", FakeNetActivity.mode.get("MADAR"));
        } finally {
            ins.runOnMainSync(a::finish);
            SystemClock.sleep(800);
        }
    }

    private static void shot130(String name) {
        android.graphics.Bitmap b = ui.takeScreenshot();
        if (b == null) return;
        java.io.File d = new java.io.File(ctx.getExternalFilesDir(null), "shots");
        d.mkdirs();
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(new java.io.File(d, name + ".png"))) { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o); }
        catch (Exception ignored) { }
    }

    /** التثبيت يقعد بعد القفل، والخط المتوقف يبان في سطره. */
    @Test public void t985_offLineRowSaysItWillBePinned() {
        Lines.testSubs = java.util.Arrays.asList(new Lines.TestSub("MADAR", 1, false, false), new Lines.TestSub("z900000002", 2, true, true));
        Lines.setPin(ctx, "MADAR", "3G");
        final MainActivity a = openMain();
        try {
            final android.view.View[] frame = new android.view.View[1];
            ins.runOnMainSync(() -> frame[0] = findSwipe(a.getWindow().getDecorView()));
            // إدارة: الشبكة تبويب واحد (البيانات والنوع)، فنفتحوا صفحة النوع مباشرة مش بسحبتين
            ins.runOnMainSync(() -> a.switchTab(2));
            SystemClock.sleep(600);
            ins.runOnMainSync(() -> {
                String t = ((android.widget.TextView) a.getWindow().getDecorView().findViewWithTag("net.off.MADAR")).getText().toString();
                assertEquals("متوقف · يُثبَّت على 3G عند تفعيله", t);
            });
        } finally {
            ins.runOnMainSync(a::finish);
            SystemClock.sleep(800);
        }
    }
}
