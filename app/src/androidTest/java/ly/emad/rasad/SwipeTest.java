package ly.emad.rasad;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** السحب بين تبويبات رَصَد وكل حالات «شن يصير لو…». الأحداث تنحقن بالتوقيت الحقيقي زي صبع. */
@RunWith(AndroidJUnit4.class)
public class SwipeTest {
    private Instrumentation ins;
    private ActivityScenario<MainActivity> sc;
    private long downAt;

    @Before public void up() {
        ins = InstrumentationRegistry.getInstrumentation();
        DeviceTest.ins = ins;
        DeviceTest.ui = ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        DeviceTest.shell("pm grant ly.emad.rasad android.permission.READ_PHONE_STATE");
        DeviceTest.shell("pm grant ly.emad.rasad android.permission.POST_NOTIFICATIONS");
        // خدمة الإرجاع (إمكانية الوصول) من اختبارات الطيران ممكن تكون حاطة غطاء فوق الشاشة ياكل اللمس: نطفوها هنا
        DeviceTest.shell("settings delete secure enabled_accessibility_services");
        DeviceTest.shell("settings put secure accessibility_enabled 0");
        DeviceTest.shell("input keyevent KEYCODE_WAKEUP");
        DeviceTest.shell("wm dismiss-keyguard");
        SystemClock.sleep(1500);
        sc = ActivityScenario.launch(MainActivity.class);
        SystemClock.sleep(1500);
    }

    @After public void down() { if (sc != null) sc.close(); }

    private <T> T on(java.util.function.Function<MainActivity, T> f) {
        AtomicReference<T> r = new AtomicReference<>();
        sc.onActivity(a -> r.set(f.apply(a)));
        return r.get();
    }
    private int tab() { return on(MainActivity::currentTab); }
    /** مستطيل منطقة الصفحات على الشاشة. */
    private int[] area() {
        return on(a -> { View p = a.pager(); int[] o = new int[2]; p.getLocationOnScreen(o); return new int[]{o[0], o[1], p.getWidth(), p.getHeight()}; });
    }
    /** اتجاه الصبع اللي يجيب التبويب اللي بعده (+1 يمين). */
    private int nextDir() { return on(a -> a.pager().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? 1 : -1); }

    /**
     * اللمسة تنبعث لشجرة الواجهة متاع النافذة مباشرة (نفس طريق صبع حقيقي داخل التطبيق).
     * الحقن من النظام ما يوصلش لو فيه نافذة نظام فوق (غطاء خدمة الإرجاع من اختبارات الطيران)، فما نعتمدوش عليه هنا.
     */
    private void ev(int action, float x, float y) {
        long t = SystemClock.uptimeMillis();
        sc.onActivity(a -> {
            View d = a.getWindow().getDecorView();
            int[] o = new int[2];
            d.getLocationOnScreen(o);
            MotionEvent e = MotionEvent.obtain(downAt, t, action, x - o[0], y - o[1], 0);
            e.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            d.dispatchTouchEvent(e);
            e.recycle();
        });
    }
    /** سحبة كاملة: من (x0,y0) لـ (x1,y1) في ms. */
    private void drag(float x0, float y0, float x1, float y1, long ms, boolean lift) {
        downAt = SystemClock.uptimeMillis();
        ev(MotionEvent.ACTION_DOWN, x0, y0);
        int steps = (int) Math.max(6, ms / 16);
        for (int k = 1; k <= steps; k++) { ev(MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * k / steps, y0 + (y1 - y0) * k / steps); SystemClock.sleep(ms / steps); }
        if (lift) ev(MotionEvent.ACTION_UP, x1, y1);
    }
    private void swipe(int dir, float frac) {
        int[] r = area(); float cx = r[0] + r[2] / 2f, cy = r[1] + r[3] / 2f, half = r[2] * frac / 2;
        drag(cx - dir * half, cy, cx + dir * half, cy, 180, true);
        settle();
    }
    private void settle() { long e = SystemClock.uptimeMillis() + 3000; while (on(a -> a.pager().busy()) && SystemClock.uptimeMillis() < e) SystemClock.sleep(40); SystemClock.sleep(300); }
    private void tap(int k) { sc.onActivity(a -> clickNth(a, k)); SystemClock.sleep(500); }
    private static void clickNth(MainActivity a, int k) {
        String[] names = {"الآن", "السجل والتشخيص", "الإعدادات"};
        DeviceTest.clickText(a.getWindow().getDecorView(), names[k]);
    }

    /** وصف للتشخيص: مكان وحجم منطقة الصفحات والنافذة وشن اللي تحت نص المنطقة. */
    private String diag() {
        return on(a -> {
            View p = a.pager(), d = a.getWindow().getDecorView();
            int[] o = new int[2], od = new int[2];
            p.getLocationOnScreen(o); d.getLocationOnScreen(od);
            StringBuilder b = new StringBuilder("pager=" + o[0] + "," + o[1] + " " + p.getWidth() + "x" + p.getHeight() + " shown=" + p.isShown()
                    + " decor=" + od[0] + "," + od[1] + " " + d.getWidth() + "x" + d.getHeight() + " path=");
            View v = p;
            while (v != null) { b.append(v.getClass().getSimpleName()).append('(').append(v.getWidth()).append('x').append(v.getHeight()).append(")<");
                v = v.getParent() instanceof View ? (View) v.getParent() : null; }
            return b.toString();
        });
    }

    @Test public void s00_pagesFillTheScreenAndPillSitsUnderTheTab() {
        int[] r = area();
        assertTrue("منطقة الصفحات لها ارتفاع حقيقي: " + diag(), r[3] > 200);
        int[] pill = on(a -> { View p = (View) a.pager().getRootView().findViewWithTag("pill"); int[] o = new int[2]; p.getLocationOnScreen(o); return new int[]{o[0], o[1], p.getWidth(), p.getHeight()}; });
        int[] t0 = on(a -> { View t = a.tabView(0); int[] o = new int[2]; t.getLocationOnScreen(o); return new int[]{o[0], o[1], t.getWidth(), t.getHeight()}; });
        assertTrue("الحبة الذهبية تحت تبويب «الآن» pill=" + java.util.Arrays.toString(pill) + " tab=" + java.util.Arrays.toString(t0), Math.abs((pill[0] + pill[2] / 2) - (t0[0] + t0[2] / 2)) < 6 && pill[3] > 10 && pill[3] <= t0[3] + 2);
    }

    @Test public void s01_swipeWalksThroughAllTabsBothWays() {
        for (int t = 1; t <= 2; t++) { swipe(nextDir(), .6f); assertEquals("السحب للتبويب " + t + " (لمسات وصلت=" + on(a -> a.pager().downs) + ") " + diag(), t, tab()); }
        for (int t = 1; t >= 0; t--) { swipe(-nextDir(), .6f); assertEquals("الرجوع بالسحب للتبويب " + t, t, tab()); }
    }

    @Test public void s02_edgesStayPutAndBounceBack() {
        swipe(-nextDir(), .6f); assertEquals("قبل أول تبويب ما فيش شي", 0, tab());
        assertEquals("الصفحة رجعت لمكانها", 0f, on(a -> a.pager().pageX()), 0.5f);
        tap(2); assertEquals(2, tab());
        swipe(nextDir(), .6f); assertEquals("بعد آخر تبويب ما فيش شي", 2, tab());
        assertEquals(0f, on(a -> a.pager().pageX()), 0.5f);
    }

    @Test public void s03_shortSlowDragSnapsBack() {
        int[] r = area(); float cx = r[0] + r[2] / 2f, cy = r[1] + r[3] / 2f;
        drag(cx, cy, cx + nextDir() * r[2] * .18f, cy, 900, true); settle();
        assertEquals("سحبة قصيرة ترجع لمكانها", 0, tab());
        assertEquals(0f, on(a -> a.pager().pageX()), 0.5f);
    }

    @Test public void s04_mostlyVerticalDragDoesNotSwitch() {
        int[] r = area(); float cx = r[0] + r[2] / 2f;
        drag(cx, r[1] + r[3] * .8f, cx + nextDir() * r[2] * .12f, r[1] + r[3] * .2f, 250, true); settle();
        assertEquals("سحبة لفوق مايلة شوية ما تبدلش التبويب", 0, tab());
    }

    @Test public void s05_pageFollowsFingerPeekShowsAndTabCountsOnlyOnRelease() {
        int[] r = area(); float cy = r[1] + r[3] / 2f, x0 = r[0] + r[2] / 2f - nextDir() * r[2] * .3f, x1 = x0 + nextDir() * r[2] * .45f;
        drag(x0, cy, x1, cy, 400, false);
        SystemClock.sleep(300);
        float px = on(a -> a.pager().pageX());
        assertTrue("الصفحة مشت مع الصبع: " + px + " لمسات وصلت=" + on(a -> a.pager().downs) + " تركيز=" + on(a -> a.hasWindowFocus()) + " " + diag(), Math.abs(px) > r[2] * .3f);
        assertTrue("صفحة التبويب الجاي باينة", on(a -> a.pager().peekShown()));
        float pos = on(a -> a.pager().pos);
        assertTrue("الحبة الذهبية في النص بين التبويبين: " + pos, pos > .2f && pos < .8f);
        assertEquals("التبويب ما يتحسبش وأنت ماسك", 0, tab());
        // ماسك الصبع ثانيتين: التحديث كل ثانية ما يحركش الصفحة من تحته
        SystemClock.sleep(2200);
        assertEquals("التحديث ما نطّش الصفحة", px, on(a -> a.pager().pageX()), 1f);
        ev(MotionEvent.ACTION_UP, x1, cy); settle();
        assertEquals("لما رفع الصبع كمّل للتبويب الجاي", 1, tab());
        boolean peek = on(a -> a.pager().peekShown());
        float x = on(a -> a.pager().pageX());
        assertTrue("الصفحة الجديدة في مكانها والمعاينة اختفت", !peek && Math.abs(x) < 1);
    }

    @Test public void s06_tapWhileSettlingGoesToTappedTab() {
        int[] r = area(); float cx = r[0] + r[2] / 2f, cy = r[1] + r[3] / 2f, half = r[2] * .3f;
        drag(cx - nextDir() * half, cy, cx + nextDir() * half, cy, 120, true);
        tap(2); settle();
        assertEquals("الضغطة على التبويب غلبت", 2, tab());
        assertEquals(0f, on(a -> a.pager().pageX()), 0.5f);
    }

    @Test public void s07_settingsSliderMovesOnlyTheSlider() {
        tap(2); assertEquals(2, tab());
        AtomicReference<SeekBar> sb = new AtomicReference<>();
        sc.onActivity(a -> {
            SeekBar s = find(a.getWindow().getDecorView());
            sb.set(s);
            if (s != null) { ScrollView sv = (ScrollView) a.pager().getChildAt(1); int[] o = new int[2]; s.getLocationInWindow(o); int[] p = new int[2]; sv.getLocationInWindow(p); sv.scrollBy(0, o[1] - p[1] - sv.getHeight() / 3); }
        });
        assertTrue("فيه شريط في الإعدادات", sb.get() != null);
        SystemClock.sleep(500);
        int before = on(a -> sb.get().getProgress());
        int[] o = on(a -> { int[] q = new int[2]; sb.get().getLocationOnScreen(q); return new int[]{q[0], q[1], sb.get().getWidth(), sb.get().getHeight()}; });
        float y = o[1] + o[3] / 2f, x0 = o[0] + o[2] * (nextDir() > 0 ? .08f : .92f), x1 = o[0] + o[2] * (nextDir() > 0 ? .92f : .08f);
        drag(x0, y, x1, y, 350, true); settle();
        assertEquals("الشريط ما يبدلش التبويب", 2, tab());
        int after = on(a -> sb.get().getProgress());
        if (after == before) { // صدف ووقف على نفس القيمة: نسحبوه للجهة الثانية
            drag(x1, y, x0, y, 350, true); settle();
            assertEquals("الشريط ما يبدلش التبويب", 2, tab());
            after = on(a -> sb.get().getProgress());
        }
        assertNotEquals("الشريط تحرك seek=" + java.util.Arrays.toString(o) + " enabled=" + on(a -> sb.get().isEnabled()) + " max=" + on(a -> sb.get().getMax())
                + " downs=" + on(a -> a.pager().downs) + " from=" + x0 + " to=" + x1 + " y=" + y + " " + diag(), before, after);
        // نرجعوه زي ما كان
        sc.onActivity(a -> sb.get().setProgress(before));
    }

    @Test public void s08_tapsStillWork() {
        AtomicInteger seen = new AtomicInteger();
        for (int k : new int[]{1, 2, 0}) { tap(k); assertEquals(k, tab()); seen.incrementAndGet(); }
        assertEquals(3, seen.get());
    }

    private static SeekBar find(View v) {
        if (v instanceof SeekBar && v.isShown()) return (SeekBar) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { SeekBar s = find(((ViewGroup) v).getChildAt(i)); if (s != null) return s; }
        return null;
    }
}
