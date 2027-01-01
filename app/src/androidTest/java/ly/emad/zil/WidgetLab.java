package ly.emad.zil;

import static org.junit.Assert.*;
import android.app.Instrumentation; import android.appwidget.*; import android.content.*; import android.os.*; import android.util.Log;
import androidx.test.ext.junit.runners.AndroidJUnit4; import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.*; import org.junit.runner.RunWith; import org.junit.runners.MethodSorters;
import java.util.*; import java.util.concurrent.*; import java.util.concurrent.atomic.*;

/** إثبات الآلية: قراءة أداة واتساب (بديل مخترع) من داخل ظِل. */
@RunWith(AndroidJUnit4.class) @FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class WidgetLab {
    static Instrumentation ins; static Context ctx; static WaWidget w; static int id; static final String WA = "com.whatsapp";
    static void log(String s) { Log.i("ZILLAB", s); }
    @BeforeClass public static void up() { ins = InstrumentationRegistry.getInstrumentation(); ctx = ins.getTargetContext(); DeviceTest.ins = ins; DeviceTest.ctx = ctx; }

    static String cmd(String... kv) throws Exception {
        Intent i = new Intent("stub.CMD").setClassName(WA, WA + ".Cmd").addFlags(Intent.FLAG_RECEIVER_FOREGROUND | Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
        for (int k = 0; k < kv.length; k += 2) if (kv[k].equals("rep")) i.putExtra("rep", Integer.parseInt(kv[k + 1])); else i.putExtra(kv[k], kv[k + 1]);
        CountDownLatch l = new CountDownLatch(1); AtomicReference<String> r = new AtomicReference<>();
        ctx.sendOrderedBroadcast(i, null, new BroadcastReceiver() { @Override public void onReceive(Context c, Intent x) { r.set(getResultCode() + ":" + getResultData()); l.countDown(); } }, null, 0, null, null);
        assertTrue("stub answered", l.await(30, TimeUnit.SECONDS)); return r.get();
    }
    static Object[] read() throws Exception {
        CountDownLatch l = new CountDownLatch(1); Object[] o = new Object[3];
        w.read((rows, total, ms) -> { o[0] = rows; o[1] = total; o[2] = ms; l.countDown(); });
        assertTrue("read finished", l.await(90, TimeUnit.SECONDS)); return o;
    }
    @SuppressWarnings("unchecked") static List<WaWidget.Row> rows(Object[] o) { return (List<WaWidget.Row>) o[0]; }

    @Test public void a_dialogThenBind() throws Exception {
        List<AppWidgetProviderInfo> ps = WaWidget.providers(ctx, WA);
        log("providers " + ps.size() + " " + (ps.isEmpty() ? "" : ps.get(0).provider.getClassName()));
        assertEquals(WA + ".Unread", ps.get(0).provider.getClassName());
        ins.runOnMainSync(() -> w = new WaWidget(ctx));
        id = w.host.allocateAppWidgetId();
        AppWidgetManager m = AppWidgetManager.getInstance(ctx);
        boolean direct = m.bindAppWidgetIdIfAllowed(id, ps.get(0).provider);
        log("bind without asking allowed: " + direct);
        if (!direct) {
            Intent ask = new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, ps.get(0).provider);
            android.app.Activity act = ins.startActivitySync(new Intent(ctx, Main.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            SystemClock.sleep(1000);
            ins.runOnMainSync(() -> act.startActivityForResult(ask, 7));
            SystemClock.sleep(2500);
            DeviceTest.sh("screencap -p /sdcard/Android/data/ly.emad.zil/files/bind.png");
            for (android.view.accessibility.AccessibilityNodeInfo n : all(root())) if (n.getText() != null) log("dialog: " + n.getText() + " [" + n.getViewIdResourceName() + "]");
            List<android.view.accessibility.AccessibilityNodeInfo> ok = root().findAccessibilityNodeInfosByViewId("android:id/button1");
            assertFalse(ok.isEmpty());
            ok.get(0).performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
            SystemClock.sleep(2000);
        }
        AppWidgetProviderInfo inf = m.getAppWidgetInfo(id);
        log("bound: " + (inf != null));
        assertNotNull(inf);
        ins.runOnMainSync(() -> w.show(id, inf));
    }
    static List<android.view.accessibility.AccessibilityNodeInfo> all(android.view.accessibility.AccessibilityNodeInfo n) { List<android.view.accessibility.AccessibilityNodeInfo> o = new ArrayList<>(); if (n == null) return o; o.add(n); for (int i = 0; i < n.getChildCount(); i++) o.addAll(all(n.getChild(i))); return o; }

    static android.view.accessibility.AccessibilityNodeInfo root() { for (int i = 0; i < 40; i++) { android.view.accessibility.AccessibilityNodeInfo n = ins.getUiAutomation().getRootInActiveWindow(); if (n != null) return n; SystemClock.sleep(250); } throw new AssertionError("no window"); }
    void full(String mode) throws Exception {
        log(mode + " fill " + cmd("op", "fill", "n", "825"));
        SystemClock.sleep(3000);
        Object[] o = read(); List<WaWidget.Row> r = rows(o);
        log(mode + " total " + o[1] + " read " + r.size() + " in " + o[2] + " ms; first " + r.get(0) + " last " + r.get(r.size() - 1));
        assertEquals("غرفة الاختبار الأولى", r.get(0).conv); assertEquals("~ مرسل 0", r.get(0).sender); assertEquals("رسالة مخترعة رقم 0", r.get(0).text);
        for (int i = 0; i < r.size(); i++) assertEquals("رسالة مخترعة رقم " + i, r.get(i).text);
        // نص طويل متعدد الأسطر
        for (int rep : new int[]{20, 100, 400}) {
            cmd("op", "add", "g", "غرفة الاختبار الأولى", "s", "~ مرسل طويل", "t", "سطر مخترع للتجربة\n", "rep", "" + rep, "h", "4:0" + (rep % 7) + " م");
            SystemClock.sleep(2500);
            r = rows(read()); log(mode + " long text sent " + 18 * rep + " got " + r.get(0).text.length() + " (trim) conv " + r.get(0).conv + " sender " + r.get(0).sender);
        }
        // السرعة: من لحظة التحديث لين يوصل النص
        long t = SystemClock.uptimeMillis(); cmd("op", "add", "g", "غرفة الاختبار الأولى", "s", "~ سريع", "t", "وصلت الآن", "h", "4:10 م");
        long seen = -1; while (SystemClock.uptimeMillis() - t < 30000) { r = rows(read()); if (!r.isEmpty() && r.get(0).text.equals("وصلت الآن")) { seen = SystemClock.uptimeMillis() - t; break; } SystemClock.sleep(100); }
        log(mode + " new message seen after " + seen + " ms"); assertTrue(seen >= 0);
    }
    @Test public void b_serviceMode() throws Exception { cmd("op", "items", "n", "0"); full("service"); }
    @Test public void c_itemsMode() throws Exception { cmd("op", "items", "n", "1"); full("items"); }

    @Test public void d_background() throws Exception {
        cmd("op", "items", "n", "0"); cmd("op", "fill", "n", "30"); SystemClock.sleep(2000);
        DeviceTest.sh("input keyevent KEYCODE_HOME"); SystemClock.sleep(1500); DeviceTest.sh("input keyevent KEYCODE_SLEEP"); SystemClock.sleep(3000);
        for (int k = 0; k < 3; k++) {
            int c0 = w.changes; long t = SystemClock.uptimeMillis(); String txt = "والشاشة مطفأة " + k;
            cmd("op", "add", "g", "غرفة الاختبار الأولى", "s", "~ ليلي", "t", txt, "h", "5:0" + k + " م");
            while (w.changes == c0 && SystemClock.uptimeMillis() - t < 20000) SystemClock.sleep(50);
            long upd = SystemClock.uptimeMillis() - t; long seen = -1;
            while (SystemClock.uptimeMillis() - t < 30000) { List<WaWidget.Row> r = rows(read()); if (!r.isEmpty() && r.get(0).text.equals(txt)) { seen = SystemClock.uptimeMillis() - t; break; } SystemClock.sleep(100); }
            log("screen off: update signal after " + upd + " ms, text after " + seen + " ms"); assertTrue(seen >= 0);
        }
        DeviceTest.sh("input keyevent KEYCODE_WAKEUP");
    }
    @Test public void e_readInWhatsApp_andNoClicks() throws Exception {
        String r = cmd("op", "clear"); SystemClock.sleep(3000); Object[] o = read();
        log("after reading in WhatsApp: total " + o[1] + "; stub says " + r);
        assertEquals("no row was ever pressed", "0", r.split("\\|")[1]);
    }
}
