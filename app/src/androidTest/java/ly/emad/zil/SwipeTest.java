package ly.emad.zil;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.content.Intent;
import android.media.MediaPlayer;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.atomic.AtomicReference;

/** السحب بين تبويبات ظِل وكل حالات «شن يصير لو…». الأحداث تنحقن بالتوقيت الحقيقي زي صبع. */
@RunWith(AndroidJUnit4.class)
public class SwipeTest {
    private Instrumentation ins;
    private ActivityScenario<Main> sc;
    private long downAt;

    @Before public void up() {
        ins = InstrumentationRegistry.getInstrumentation();
        DeviceTest.ins = ins;
        DeviceTest.ctx = ins.getTargetContext();
        Ui.init(DeviceTest.ctx);
        Prefs.apply(DeviceTest.ctx);
        sc = ActivityScenario.launch(new Intent(DeviceTest.ctx, Main.class).putExtra("tab", 0));
        SystemClock.sleep(1500);
    }

    @After public void down() { if (sc != null) sc.close(); }

    private <T> T on(java.util.function.Function<Main, T> f) {
        AtomicReference<T> r = new AtomicReference<>();
        sc.onActivity(a -> r.set(f.apply(a)));
        return r.get();
    }
    private int tab() { return on(a -> a.tab); }
    private int[] area() { return on(a -> { View p = a.pager; int[] o = new int[2]; p.getLocationOnScreen(o); return new int[]{o[0], o[1], p.getWidth(), p.getHeight()}; }); }
    private int[] rect(View v) { int[] o = new int[2]; v.getLocationOnScreen(o); return new int[]{o[0], o[1], v.getWidth(), v.getHeight()}; }
    private int nextDir() { return on(a -> a.pager.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? 1 : -1); }

    private void ev(int action, float x, float y) {
        MotionEvent e = MotionEvent.obtain(downAt, SystemClock.uptimeMillis(), action, x, y, 0);
        ins.sendPointerSync(e);
        e.recycle();
    }
    private void drag(float x0, float y0, float x1, float y1, long ms, boolean lift) {
        downAt = SystemClock.uptimeMillis();
        ev(MotionEvent.ACTION_DOWN, x0, y0);
        int steps = (int) Math.max(6, ms / 16);
        for (int k = 1; k <= steps; k++) { ev(MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * k / steps, y0 + (y1 - y0) * k / steps); SystemClock.sleep(ms / steps); }
        if (lift) ev(MotionEvent.ACTION_UP, x1, y1);
    }
    /** سحبة في نص منطقة الصفحات (تحت الفلاتر). */
    private void swipe(int dir, float frac) {
        int[] r = area(); float cx = r[0] + r[2] / 2f, cy = r[1] + r[3] * .65f, half = r[2] * frac / 2;
        drag(cx - dir * half, cy, cx + dir * half, cy, 180, true);
        settle();
    }
    private void settle() { long e = SystemClock.uptimeMillis() + 3000; while (on(a -> a.pager.busy()) && SystemClock.uptimeMillis() < e) SystemClock.sleep(40); SystemClock.sleep(300); }
    private void tap(int k) { sc.onActivity(a -> a.nav.getChildAt(k).performClick()); SystemClock.sleep(500); }
    private boolean keyboardShown() { return DeviceTest.sh("dumpsys input_method").contains("mInputShown=true"); }

    @Test public void s01_swipeWalksThroughAllTabsBothWays() {
        for (int t = 1; t <= 3; t++) { swipe(nextDir(), .6f); assertEquals("السحب للتبويب " + t, t, tab()); }
        for (int t = 2; t >= 0; t--) { swipe(-nextDir(), .6f); assertEquals("الرجوع بالسحب للتبويب " + t, t, tab()); }
    }

    @Test public void s02_edgesStayPutAndBounceBack() {
        swipe(-nextDir(), .6f); assertEquals("قبل أول تبويب ما فيش شي", 0, tab());
        assertEquals(0f, on(a -> a.pager.pageX()), 0.5f);
        tap(3); assertEquals(3, tab());
        swipe(nextDir(), .6f); assertEquals("بعد آخر تبويب ما فيش شي", 3, tab());
        assertEquals(0f, on(a -> a.pager.pageX()), 0.5f);
    }

    @Test public void s03_shortSlowDragSnapsBack() {
        int[] r = area(); float cx = r[0] + r[2] / 2f, cy = r[1] + r[3] * .65f;
        drag(cx, cy, cx + nextDir() * r[2] * .18f, cy, 900, true); settle();
        assertEquals("سحبة قصيرة ترجع لمكانها", 0, tab());
        assertEquals(0f, on(a -> a.pager.pageX()), 0.5f);
    }

    @Test public void s04_mostlyVerticalDragDoesNotSwitch() {
        int[] r = area(); float cx = r[0] + r[2] / 2f;
        drag(cx, r[1] + r[3] * .85f, cx + nextDir() * r[2] * .12f, r[1] + r[3] * .35f, 250, true); settle();
        assertEquals("سحبة لفوق مايلة شوية ما تبدلش التبويب", 0, tab());
    }

    @Test public void s05_pageFollowsFingerPeekShowsAndRefreshWaits() {
        int[] r = area(); float cy = r[1] + r[3] * .65f, x0 = r[0] + r[2] / 2f - nextDir() * r[2] * .3f, x1 = x0 + nextDir() * r[2] * .45f;
        drag(x0, cy, x1, cy, 400, false);
        SystemClock.sleep(300);
        float px = on(a -> a.pager.pageX());
        assertTrue("الصفحة مشت مع الصبع: " + px, Math.abs(px) > r[2] * .3f);
        assertTrue("صفحة الوسائط باينة جنبها", on(a -> a.pager.peekShown()));
        float pos = on(a -> a.pager.pos);
        assertTrue("الخط الذهبي في النص بين التبويبين: " + pos, pos > .2f && pos < .8f);
        assertEquals("التبويب ما يتحسبش وأنت ماسك", 0, tab());
        // توصل رسالة جديدة وأنت ماسك: الصفحة ما تنعادش من تحت صبعك
        DeviceTest.ctx.sendBroadcast(new Intent(Main.CHANGED).setPackage(DeviceTest.ctx.getPackageName()));
        SystemClock.sleep(1200);
        assertEquals("التحديث ما نطّش الصفحة", px, on(a -> a.pager.pageX()), 1f);
        assertTrue("المعاينة ما زالت باينة", on(a -> a.pager.peekShown()));
        ev(MotionEvent.ACTION_UP, x1, cy); settle();
        assertEquals("لما رفع الصبع كمّل للوسائط", 1, tab());
        boolean peek = on(a -> a.pager.peekShown());
        float x = on(a -> a.pager.pageX());
        assertTrue("الصفحة الجديدة في مكانها والمعاينة اختفت", !peek && Math.abs(x) < 1);
    }

    @Test public void s06_tapWhileSettlingGoesToTappedTab() {
        int[] r = area(); float cx = r[0] + r[2] / 2f, cy = r[1] + r[3] * .65f, half = r[2] * .3f;
        drag(cx - nextDir() * half, cy, cx + nextDir() * half, cy, 120, true);
        tap(3); settle();
        assertEquals("الضغطة على التبويب غلبت", 3, tab());
        assertEquals(0f, on(a -> a.pager.pageX()), 0.5f);
    }

    @Test public void s07_chatFiltersRowDoesNotSwitch() {
        int[] f = on(a -> rect(find(a.page, HorizontalScrollView.class)));
        float y = f[1] + f[3] / 2f;
        for (int dir : new int[]{1, -1}) { drag(f[0] + f[2] / 2f - dir * f[2] * .3f, y, f[0] + f[2] / 2f + dir * f[2] * .3f, y, 200, true); settle(); }
        assertEquals("فلاتر المحادثات تتحرك وحدها", 0, tab());
    }

    @Test public void s08_mediaKindChipsDoNotSwitch() {
        tap(1); assertEquals(1, tab());
        int[] f = on(a -> rect(findTag(a.page, Main.NO_SWIPE)));
        float y = f[1] + f[3] / 2f;
        for (int dir : new int[]{1, -1}) { drag(f[0] + f[2] / 2f - dir * f[2] * .3f, y, f[0] + f[2] / 2f + dir * f[2] * .3f, y, 200, true); settle(); }
        assertEquals("أنواع الوسائط ما تبدلش التبويب", 1, tab());
    }

    @Test public void s09_keyboardClosesOnSwitch() {
        sc.onActivity(a -> { EditText q = find(a.page, EditText.class); q.requestFocus(); a.getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(q, 0); });
        SystemClock.sleep(1500);
        boolean opened = keyboardShown();
        assertTrue("خانة البحث مختارة", on(a -> a.getCurrentFocus() instanceof EditText));
        swipe(nextDir(), .6f);
        assertEquals(1, tab()); SystemClock.sleep(600);
        assertFalse("ما بقاش فيه خانة كتابة مختارة", on(a -> a.getCurrentFocus() instanceof EditText));
        if (opened) assertFalse("الكيبورد تسكّر لما بدّلت التبويب", keyboardShown());
        else android.util.Log.i("zil-test", "الكيبورد ما انفتحش في المحاكي (كيبورد عتادي)، تحققنا من الخانة بس");
    }

    @Test public void s10_voiceStopsWhenLeavingMedia() {
        tap(1);
        sc.onActivity(a -> a.player = new MediaPlayer());
        assertNotNull(on(a -> a.player));
        swipe(nextDir(), .6f); assertEquals(2, tab());
        assertNull("الصوتية وقفت لما طلعت من الوسائط", on(a -> a.player));
    }

    @Test public void s11_tapsStillWork() {
        for (int k : new int[]{2, 1, 3, 0}) { tap(k); assertEquals(k, tab()); assertTrue(on(a -> a.nav.getChildAt(k).isSelected())); }
    }

    @SuppressWarnings("unchecked")
    static <T extends View> T find(View v, Class<T> c) {
        if (c.isInstance(v) && v.isShown()) return (T) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { T x = find(((ViewGroup) v).getChildAt(i), c); if (x != null) return x; }
        return null;
    }

    static View findTag(View v, Object tag) {
        if (tag.equals(v.getTag()) && v.isShown()) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View x = findTag(((ViewGroup) v).getChildAt(i), tag); if (x != null) return x; }
        return null;
    }
}
