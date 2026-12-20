package ly.emad.rasad;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/**
 * اختبار من الطرف للطرف بدون حقن: سكربت CI يقطع شبكة المحاكي فعلًا
 * (adb emu gsm voice/data unregistered) ثم يرجعها، ورَصَد يجب أن يلتقط ذلك وحده.
 */
@RunWith(AndroidJUnit4.class)
public class RadioE2ETest {
    @Test public void realNetworkLossIsDetectedAndRestored() {
        DeviceTest.setUp();
        Store.clear(DeviceTest.ctx);
        Store.p(DeviceTest.ctx).edit().clear().putInt("grace", 4).commit();
        WatchService.start(DeviceTest.ctx);
        WatchService.LineState s = DeviceTest.waitForLine(60000);
        assertNotNull(s);
        assertEquals(Monitor.Reg.IN, s.mon.reg());
        Log.i("RasadE2E", "READY");
        boolean sawLost = false;
        long end = SystemClock.uptimeMillis() + 180000;
        while (SystemClock.uptimeMillis() < end) {
            if (s.mon.isLost()) sawLost = true;
            List<Outage> l = Store.load(DeviceTest.ctx);
            if (!l.isEmpty() && !l.get(l.size() - 1).open() && sawLost) break;
            SystemClock.sleep(250);
        }
        assertTrue("رَصَد لم يكتشف انقطاع الشبكة الحقيقي", sawLost);
        List<Outage> l = Store.load(DeviceTest.ctx);
        assertTrue(l.size() >= 1);
        Outage o = l.get(l.size() - 1);
        assertTrue("الانقطاع لم يُغلق بعد رجوع الشبكة", !o.open());
        assertEquals(Outage.FIX_SELF, o.fix);
        assertTrue("مدة الانقطاع غير منطقية: " + o.duration(0), o.duration(0) >= 4000);
        WatchService.stop(DeviceTest.ctx);
    }
}
