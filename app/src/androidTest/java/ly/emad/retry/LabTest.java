package ly.emad.retry;

import android.app.ActivityOptions;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/** تجارب بحث: طرق إخفاء بلا ADB. تسجّل النتيجة في السجل (LAB) بدل ما تفشل. */
@RunWith(AndroidJUnit4.class)
public class LabTest {
    static void lab(String s) { Log.i("LAB", s); System.out.println("LAB " + s); }

    @BeforeClass public static void setUp() { DeviceTest.setUp(); }

    @After public void after() {
        if (FakePresto.live != null) { FakePresto f = FakePresto.live; DeviceTest.in.runOnMainSync(f::finish); }
        DeviceTest.sh("input keyevent KEYCODE_HOME");
        SystemClock.sleep(800);
        FakePresto.live = null;
    }

    /** يدوّر على زر المحاولة في كل النوافذ اللي تشوفها إمكانية الوصول، ويرجّع وصف النافذة. */
    static String pressRetry() {
        ClickService s = ClickService.self;
        if (s == null) return "no-service";
        List<AccessibilityWindowInfo> ws = s.getWindows();
        StringBuilder seen = new StringBuilder();
        for (AccessibilityWindowInfo w : ws) {
            AccessibilityNodeInfo r = w.getRoot();
            Rect b = new Rect(); w.getBoundsInScreen(b);
            seen.append("[").append(w.getType()).append(r == null ? "" : ":" + r.getPackageName()).append(b.toShortString()).append(w.isActive() ? " active" : "").append("]");
            if (r == null) continue;
            List<AccessibilityNodeInfo> ns = r.findAccessibilityNodeInfosByText("إعادة المحاولة");
            for (AccessibilityNodeInfo n : ns) if (n.isClickable()) {
                boolean ok = n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                return "pressed=" + ok + " in " + b.toShortString() + " windows=" + seen;
            }
        }
        return "not-found windows=" + seen;
    }

    static String activeWindowPkg() { String f = ClickService.self == null ? null : ClickService.self.front(); return String.valueOf(f); }

    static int centerPixel() {
        Bitmap bm = DeviceTest.in.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).takeScreenshot();
        if (bm == null) return 0;
        return bm.getPixel(bm.getWidth() / 2, bm.getHeight() / 2);
    }

    /** 1) بريستو مفتوح، ومُعاوِد يغطيه بشاشة كاملة فوقه، ويضغط من تحت الغطاء. */
    @Test public void aCoverOverlay() {
        DeviceTest.wake(); FakePresto.reset();
        DeviceTest.c.startActivity(FakePresto.launch(DeviceTest.c));
        DeviceTest.waitFor(() -> FakePresto.live != null, 10_000); SystemClock.sleep(1500);
        final View[] cover = new View[1];
        ClickService s = ClickService.self;
        DeviceTest.in.runOnMainSync(() -> {
            View v = new View(s); v.setBackgroundColor(Color.rgb(10, 120, 60));
            s.getSystemService(WindowManager.class).addView(v, new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.OPAQUE));
            cover[0] = v;
        });
        SystemClock.sleep(1200);
        int px = centerPixel();
        StringBuilder r = new StringBuilder();
        for (int i = 0; i < 3; i++) { r.append(pressRetry()).append(" | "); SystemClock.sleep(800); }
        lab("coverOverlay clicks=" + FakePresto.clicks + " screenCenterIsCover=" + (Color.green(px) > 100 && Color.red(px) < 40) + " " + r);
        DeviceTest.in.runOnMainSync(() -> s.getSystemService(WindowManager.class).removeView(cover[0]));
    }

    /** 2) بريستو وراء تطبيق ثاني كامل الشاشة: هل إمكانية الوصول تقدر تضغط فيه؟ */
    @Test public void behindAnotherApp() {
        DeviceTest.wake(); FakePresto.reset();
        DeviceTest.c.startActivity(FakePresto.launch(DeviceTest.c));
        DeviceTest.waitFor(() -> FakePresto.live != null, 10_000); SystemClock.sleep(1500);
        AccessibilityNodeInfo kept = null;
        for (AccessibilityWindowInfo w : ClickService.self.getWindows()) {
            AccessibilityNodeInfo r = w.getRoot();
            if (r == null) continue;
            for (AccessibilityNodeInfo n : r.findAccessibilityNodeInfosByText("إعادة المحاولة")) if (n.isClickable()) kept = n;
        }
        DeviceTest.c.startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        SystemClock.sleep(2500);
        boolean keptOk = false;
        if (kept != null) { kept.refresh(); keptOk = kept.performAction(AccessibilityNodeInfo.ACTION_CLICK); }
        SystemClock.sleep(800);
        lab("behindAnotherApp front=" + activeWindowPkg() + " keptNodeClick=" + keptOk + " clicks=" + FakePresto.clicks + " search=" + pressRetry());
    }

    static void freeform(String name, Rect bounds) {
        DeviceTest.wake(); FakePresto.reset();
        ActivityOptions o = ActivityOptions.makeBasic().setLaunchBounds(bounds);
        String mode = "bounds-only";
        try {
            java.lang.reflect.Method m = ActivityOptions.class.getMethod("setLaunchWindowingMode", int.class);
            m.invoke(o, 5); mode = "reflection-freeform";
        } catch (Throwable t) { mode = "no-reflection:" + t.getClass().getSimpleName(); }
        DeviceTest.c.startActivity(FakePresto.launch(DeviceTest.c), o.toBundle());
        DeviceTest.waitFor(() -> FakePresto.live != null, 10_000); SystemClock.sleep(2000);
        Rect real = new Rect();
        if (FakePresto.live != null) FakePresto.live.getWindow().getDecorView().getGlobalVisibleRect(real);
        boolean multi = FakePresto.live != null && FakePresto.live.isInMultiWindowMode();
        // المستخدم يفتح تطبيقه العادي
        DeviceTest.c.startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        SystemClock.sleep(2500);
        String front = activeWindowPkg();
        StringBuilder r = new StringBuilder();
        for (int i = 0; i < 3; i++) { r.append(pressRetry()).append(" | "); SystemClock.sleep(800); }
        String wm = DeviceTest.sh("dumpsys activity activities").replaceAll("\\s+", " ");
        int i = wm.indexOf("FakePresto");
        String around = i < 0 ? "" : wm.substring(Math.max(0, i - 200), Math.min(wm.length(), i + 120));
        lab(name + " opt=" + mode + " multiWindow=" + multi + " visibleRect=" + real.toShortString() + " frontAfterUserApp=" + front
                + " clicks=" + FakePresto.clicks + " " + r + " task=" + (around.contains("mode=freeform") || around.contains("freeform") ? "freeform" : "?"));
    }

    /** 3) نافذة عائمة صغيرة في الركن (زي النافذة المنبثقة في سامسونج)، والمستخدم شغّال في تطبيق ثاني. */
    @Test public void freeformTinyCorner() {
        DisplayMetrics d = DeviceTest.c.getResources().getDisplayMetrics();
        freeform("freeformTinyCorner", new Rect(d.widthPixels - 240, d.heightPixels - 360, d.widthPixels, d.heightPixels));
    }

    /** 4) نفس الشي لكن النافذة برا الشاشة. */
    @Test public void freeformOffscreen() {
        DisplayMetrics d = DeviceTest.c.getResources().getDisplayMetrics();
        freeform("freeformOffscreen", new Rect(d.widthPixels + 50, d.heightPixels + 50, d.widthPixels + 700, d.heightPixels + 1100));
    }

    /** 5) نفس التجارب بعد تفعيل النوافذ الحرة (تحاكي جهاز يدعم النوافذ المنبثقة زي سامسونج). */
    @Test public void zFreeformEnabled() {
        DeviceTest.sh("settings put global enable_freeform_support 1");
        DeviceTest.sh("settings put global force_resizable_activities 1");
        DeviceTest.sh("settings put global development_settings_enabled 1");
        SystemClock.sleep(1500);
        DisplayMetrics d = DeviceTest.c.getResources().getDisplayMetrics();
        freeform("FF_tinyCorner", new Rect(d.widthPixels - 240, d.heightPixels - 360, d.widthPixels, d.heightPixels));
        after();
        freeform("FF_offscreen", new Rect(d.widthPixels + 50, d.heightPixels + 50, d.widthPixels + 700, d.heightPixels + 1100));
        after();
        freeform("FF_1px", new Rect(0, 0, 1, 1));
    }
}
