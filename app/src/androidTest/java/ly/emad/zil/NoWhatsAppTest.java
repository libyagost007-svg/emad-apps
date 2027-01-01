package ly.emad.zil;

import static org.junit.Assert.*;
import android.content.Context;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.*;
import org.junit.runner.RunWith;

/** هاتف بلا واتساب: لا عطل، والسبب مكتوب. */
@RunWith(AndroidJUnit4.class)
public class NoWhatsAppTest {
    @Test public void saysWhy() {
        GroupTest.up();
        Context c = WidgetTest.ctx = GroupTest.ctx;
        assertFalse(WaWidget.installed(c, "com.whatsapp"));
        try (ActivityScenario<GroupsScreen> s = WidgetTest.page()) {
            WidgetTest.press(s, "تفعيل");
            android.os.SystemClock.sleep(800);
            assertTrue(WidgetTest.sees(s, "غير مفعّلة"));
        }
        assertFalse(WaWidget.on(c)); assertNull(WaWidget.get(c).problem());
        assertTrue(WaWidget.get(c).report().contains("com.whatsapp: not installed"));
    }
}
