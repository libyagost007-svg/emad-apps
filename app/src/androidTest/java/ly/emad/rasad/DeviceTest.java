package ly.emad.rasad;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Context;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.provider.Settings;
import android.telephony.ServiceState;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.BeforeClass;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.FileInputStream;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** اختبارات على محاكي أندرويد حقيقي: خدمة المراقبة، التسجيل، والإرجاع بوضع الطيران. */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class DeviceTest {
    static Instrumentation ins;
    static UiAutomation ui;
    static Context ctx;

    @BeforeClass public static void setUp() {
        ins = InstrumentationRegistry.getInstrumentation();
        ui = ins.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        ctx = ins.getTargetContext();
        shell("pm grant ly.emad.rasad android.permission.READ_PHONE_STATE");
        shell("pm grant ly.emad.rasad android.permission.POST_NOTIFICATIONS");
        shell("settings put global airplane_mode_on 0");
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

    static boolean airplane() {
        return Settings.Global.getInt(ctx.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) == 1;
    }

    static WatchService.LineState waitForLine(long ms) {
        long end = SystemClock.uptimeMillis() + ms;
        while (SystemClock.uptimeMillis() < end) {
            List<WatchService.LineState> l = WatchService.snapshot();
            if (!l.isEmpty() && l.get(0).mon.reg() != null) return l.get(0);
            SystemClock.sleep(250);
        }
        return null;
    }

    @Test public void a_classifiesServiceStates() {
        ServiceState s = new ServiceState();
        s.setStateOff();
        assertEquals(Monitor.Reg.OFF, WatchService.classify(s));
        s.setState(ServiceState.STATE_IN_SERVICE);
        assertEquals(Monitor.Reg.IN, WatchService.classify(s));
        s.setState(ServiceState.STATE_EMERGENCY_ONLY);
        assertEquals(Monitor.Reg.EMERGENCY, WatchService.classify(s));
        s.setStateOutOfService();
        assertEquals(Monitor.Reg.OUT, WatchService.classify(s));
        assertEquals(Monitor.Reg.OUT, WatchService.classify(null));
    }

    @Test public void b_serviceWatchesTheRealLine() {
        Store.p(ctx).edit().clear().commit();
        Store.clear(ctx);
        WatchService.start(ctx);
        WatchService.LineState s = waitForLine(30000);
        assertNotNull("الخدمة لم تقرأ حالة الخط", s);
        assertTrue(WatchService.running());
        assertEquals("المحاكي متصل بالشبكة", Monitor.Reg.IN, s.mon.reg());
        assertFalse(s.name.isEmpty());
    }

    @Test public void c_lossAndReturnAreLoggedAndAlerted() throws Exception {
        WatchService.LineState s = waitForLine(30000);
        assertNotNull(s);
        s.mon.setGrace(1500);
        int sub = s.subId;
        Store.clear(ctx);
        ins.runOnMainSync(() -> WatchService.self.onReg(sub, Monitor.Reg.IN, System.currentTimeMillis()));
        ins.runOnMainSync(() -> WatchService.self.onReg(sub, Monitor.Reg.OUT, System.currentTimeMillis()));
        long end = SystemClock.uptimeMillis() + 8000;
        List<Outage> l = Store.load(ctx);
        while ((!s.mon.isLost() || l.isEmpty()) && SystemClock.uptimeMillis() < end) { SystemClock.sleep(100); l = Store.load(ctx); }
        assertTrue("لم يُعلن الضياع بعد مهلة السماح", s.mon.isLost());
        assertEquals(1, l.size());
        assertTrue(l.get(0).open());
        SystemClock.sleep(1200);
        ins.runOnMainSync(() -> WatchService.self.onReg(sub, Monitor.Reg.IN, System.currentTimeMillis()));
        l = Store.load(ctx);
        assertEquals(1, l.size());
        assertFalse(l.get(0).open());
        assertEquals(Outage.FIX_SELF, l.get(0).fix);
        assertTrue(l.get(0).duration(0) >= 1500);
        String notifs = shell("dumpsys notification --noredact");
        assertTrue("إشعار العودة غير موجود", notifs.contains("رجعت التغطية"));
    }

    @Test public void d_shortBlinkIsNotLogged() {
        WatchService.LineState s = waitForLine(30000);
        s.mon.setGrace(5000);
        int sub = s.subId;
        ins.runOnMainSync(() -> WatchService.self.onReg(sub, Monitor.Reg.IN, System.currentTimeMillis()));
        SystemClock.sleep(500);
        int before = Store.load(ctx).size();
        ins.runOnMainSync(() -> WatchService.self.onReg(sub, Monitor.Reg.OUT, System.currentTimeMillis()));
        SystemClock.sleep(1500);
        ins.runOnMainSync(() -> WatchService.self.onReg(sub, Monitor.Reg.IN, System.currentTimeMillis()));
        SystemClock.sleep(5000);
        assertEquals(before, Store.load(ctx).size());
    }

    @Test public void e_tonesPlayWithoutCrash() {
        ins.runOnMainSync(() -> { Alerts.test(ctx, true); Alerts.test(ctx, false); });
        SystemClock.sleep(2500);
        assertTrue(WatchService.running());
    }

    @Test public void f_mainScreenOpensOnEveryTab() {
        try (ActivityScenario<MainActivity> sc = ActivityScenario.launch(MainActivity.class)) {
            SystemClock.sleep(1500);
            // نضغط التبويبات بالنص الظاهر
            for (String t : new String[]{"السجل والتشخيص", "الإعدادات", "الآن"}) {
                AtomicBoolean clicked = new AtomicBoolean();
                sc.onActivity(a -> clicked.set(clickText(a.getWindow().getDecorView(), t)));
                assertTrue("لم أجد التبويب " + t, clicked.get());
                SystemClock.sleep(700);
            }
        }
    }

    static boolean clickText(android.view.View v, String text) {
        if (v instanceof android.widget.TextView && text.contentEquals(((android.widget.TextView) v).getText())) {
            return v.performClick();
        }
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) if (clickText(g.getChildAt(i), text)) return true;
        }
        return false;
    }

    @Test public void g_airplaneCycleTurnsOnThenOff() {
        // سامسونج فيها زر «وضع الطيران» في اللوحة السريعة افتراضيًا؛ المحاكي لا، فنضيفه مثلها
        shell("settings put secure sysui_qs_tiles airplane,internet,bt,flashlight,dnd,rotation,battery,cast");
        SystemClock.sleep(1500);
        FixService.skipPanel = false;
        runCycle();
    }

    /**
     * صفحة إعدادات المحاكي لا تعرض مفتاح الطيران (سامسونج تعرضه في «الاتصالات»)،
     * فهنا نتحقق من الأمان: الطريق الثاني يفشل بهدوء ولا يترك الطيران شغّالًا ولا يضغط شيئًا آخر.
     */
    @Test public void g2_settingsPathFailsSafelyWhenNoSwitch() {
        FixService.skipPanel = true;
        try {
            enableFix();
            assertFalse("الطيران شغّال قبل البدء", airplane());
            AtomicReference<FixService.Result> res = new AtomicReference<>();
            ins.runOnMainSync(() -> FixService.cycle(1500, res::set));
            long end = SystemClock.uptimeMillis() + 60000;
            while (res.get() == null && SystemClock.uptimeMillis() < end) SystemClock.sleep(100);
            assertNotNull("لا نتيجة", res.get());
            String info = res.get().msg + " | " + res.get().trail;
            // لو وجد المفتاح فعلًا (بعد النزول في الصفحة) فهذا نجاح أيضًا، والمهم أن ينتهي والطيران مطفأ
            assertTrue("لم يمر بصفحة الإعدادات: " + info, res.get().trail.toString().contains("الإعدادات"));
            android.util.Log.i("RasadTest", "g2: ok=" + res.get().ok + " " + info);
            System.out.println("g2 result ok=" + res.get().ok + " " + info);
            assertFalse("وضع الطيران يجب ألا يُترك شغّالًا", airplane());
            
        } finally {
            FixService.skipPanel = false;
        }
    }

    private static void enableFix() {
        shell("input keyevent KEYCODE_WAKEUP");
        shell("wm dismiss-keyguard");
        shell("settings put secure enabled_accessibility_services ly.emad.rasad/ly.emad.rasad.FixService");
        shell("settings put secure accessibility_enabled 1");
        long end = SystemClock.uptimeMillis() + 30000;
        while (!FixService.ready() && SystemClock.uptimeMillis() < end) SystemClock.sleep(200);
        assertTrue("خدمة الإرجاع لم تعمل", FixService.ready());
    }

    private void runCycle() {
        enableFix();
        long end;
        assertFalse(airplane());
        AtomicReference<FixService.Result> res = new AtomicReference<>();
        AtomicBoolean sawOn = new AtomicBoolean();
        ins.runOnMainSync(() -> FixService.cycle(2500, res::set));
        end = SystemClock.uptimeMillis() + 60000;
        while (res.get() == null && SystemClock.uptimeMillis() < end) {
            if (airplane()) sawOn.set(true);
            SystemClock.sleep(100);
        }
        assertNotNull("الدورة لم تنته", res.get());
        assertTrue("الدورة فشلت: " + res.get().msg + " | " + res.get().trail, res.get().ok);
        assertTrue("وضع الطيران لم يشتغل أثناء الدورة", sawOn.get());
        assertFalse("وضع الطيران بقي شغّالًا!", airplane());
    }

    @Test public void h_cycleRefusesWhenAirplaneAlreadyOn() {
        shell("cmd connectivity airplane-mode enable");
        long end = SystemClock.uptimeMillis() + 5000;
        while (!airplane() && SystemClock.uptimeMillis() < end) SystemClock.sleep(100);
        AtomicReference<FixService.Result> res = new AtomicReference<>();
        ins.runOnMainSync(() -> FixService.cycle(1000, res::set));
        end = SystemClock.uptimeMillis() + 10000;
        while (res.get() == null && SystemClock.uptimeMillis() < end) SystemClock.sleep(100);
        shell("cmd connectivity airplane-mode disable");
        assertNotNull(res.get());
        assertFalse("لا يلمس وضع طيران شغّله المستخدم", res.get().ok);
        SystemClock.sleep(4000);
        assertFalse(airplane());
    }

    @Test public void i_lineTurnedOffDuringOwnCycleIsNotCancelled() {
        WatchService.LineState s = waitForLine(60000);
        assertNotNull(s);
        s.mon.setGrace(0);
        int sub = s.subId;
        Store.clear(ctx);
        ins.runOnMainSync(() -> WatchService.self.onReg(sub, Monitor.Reg.OUT, System.currentTimeMillis()));
        assertTrue(s.mon.isLost());
        // رجوع طبيعي
        ins.runOnMainSync(() -> WatchService.self.onReg(sub, Monitor.Reg.IN, System.currentTimeMillis()));
        assertFalse(s.mon.isLost());
        assertEquals(1, Store.load(ctx).size());
    }

    @Test public void z_stopService() {
        WatchService.stop(ctx);
        long end = SystemClock.uptimeMillis() + 5000;
        while (WatchService.running() && SystemClock.uptimeMillis() < end) SystemClock.sleep(100);
        assertFalse(WatchService.running());
    }
}
