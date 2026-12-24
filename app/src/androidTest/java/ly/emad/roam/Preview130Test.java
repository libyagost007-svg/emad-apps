package ly.emad.roam;

import static org.junit.Assert.*;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Arrays;

/** معمل فقط: صور الشاشات الحقيقية بأسماء عامة. */
@RunWith(AndroidJUnit4.class)
public class Preview130Test {
    static final Instrumentation ins = InstrumentationRegistry.getInstrumentation();
    static UiAutomation ui;
    static Context ctx;

    static void shell(String c) { try { android.os.ParcelFileDescriptor p = ui.executeShellCommand(c); new java.io.FileInputStream(p.getFileDescriptor()).readAllBytes(); p.close(); } catch (Exception ignored) { } }

    static void shot(String n) throws Exception {
        android.graphics.Bitmap b = ui.takeScreenshot();
        java.io.File d = new java.io.File(ctx.getExternalFilesDir(null), "shots"); d.mkdirs();
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(new java.io.File(d, n + ".png"))) { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o); }
    }

    static MainActivity open() {
        MainActivity.shown = null;
        ctx.startActivity(new Intent(ctx, MainActivity.class).putExtra("tab", 2).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        long end = SystemClock.uptimeMillis() + 15000;
        while (MainActivity.shown == null && SystemClock.uptimeMillis() < end) SystemClock.sleep(100);
        SystemClock.sleep(1500);
        MainActivity a = MainActivity.shown;
        for (int k = 0; k < 2 && a.tab != 2; k++) {
            ins.runOnMainSync(() -> {
                android.view.View f = swipe(a.getWindow().getDecorView());
                float y = f.getHeight() * 0.5f, x0 = f.getWidth() * 0.5f, d = f.getResources().getDisplayMetrics().density * 140;
                long t = SystemClock.uptimeMillis();
                f.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t, 0, x0, y, 0));
                for (int i = 1; i <= 6; i++) f.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + i * 16, 2, x0 + d * i / 6f, y, 0));
                f.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + 120, 1, x0 + d, y, 0));
            });
            SystemClock.sleep(700);
        }
        return a;
    }

    static android.view.View swipe(android.view.View v) {
        if (v instanceof MainActivity.SwipeFrame) return v;
        if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) { android.view.View r = swipe(((android.view.ViewGroup) v).getChildAt(i)); if (r != null) return r; }
        return null;
    }

    @Test public void shots() throws Exception {
        ui = ins.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        ctx = ins.getTargetContext();
        shell("settings put secure enabled_accessibility_services ly.emad.roam/ly.emad.roam.GuardService");
        shell("settings put secure accessibility_enabled 1");
        long end = SystemClock.uptimeMillis() + 30000;
        while (GuardService.self == null && SystemClock.uptimeMillis() < end) SystemClock.sleep(200);
        ctx.getSharedPreferences("roam", 0).edit().clear().commit();
        Lines.testSubs = Arrays.asList(new Lines.TestSub("المدار", 1, true, true), new Lines.TestSub("ليبيانا", 2, true, true), new Lines.TestSub("Orange", 3, false, false));
        Lines.load(ctx);
        long now = System.currentTimeMillis();
        ctx.getSharedPreferences("roam", 0).edit().putString("real:المدار", "3G|" + (now - 4 * 60000)).putString("real:ليبيانا", "5G|" + (now - 4 * 60000))
                .putString("pin:المدار", "3G").putString("pin:ليبيانا", "5G").commit();
        NetWatch.fakeNow = id -> id == 1 ? "3G" : "5G";
        open(); shot("p1-pinned");
        NetWatch.fakeNow = id -> id == 1 ? "LTE" : "5G";
        open(); shot("p2-moved");
        NetWatch.judge(ctx, "المدار", 4, false, 1000); NetWatch.judge(ctx, "المدار", 4, false, 30000);
        shell("input keyevent KEYCODE_HOME"); SystemClock.sleep(1500);
        shell("cmd statusbar expand-notifications"); SystemClock.sleep(2000); shot("p3-note"); shell("cmd statusbar collapse"); SystemClock.sleep(800);
        // القفل ومعاه التثبيت: نصوّروا الغطاء كل شوية
        GuardService.includeOwn = true;
        FakeSimActivity.reset(); FakeNetActivity.reset();
        Lines.testSubs = Arrays.asList(new Lines.TestSub("MADAR", 1, true, true), new Lines.TestSub("0910000001", 7, true, true), new Lines.TestSub("z900000002", 2, true, true));
        Lines.load(ctx); Lines.setPin(ctx, "MADAR", "3G"); Lines.setPin(ctx, "z900000002", "5G"); FakeNetActivity.mode.put("z900000002", "LTE");
        GuardService.settingsOverride = new Intent(ctx, FakeSimActivity.class).putExtra("samsung", true);
        GuardService.netOverride = new Intent(ctx, FakeNetActivity.class).putExtra("modeLayout", "oneui");
        GuardService.lastResult = null;
        GuardService.self.run("0910000001", GuardService.LOCK, null);
        for (int i = 0; i < 14; i++) { SystemClock.sleep(250); shot(String.format(java.util.Locale.US, "p4-%02d", i)); }
        SystemClock.sleep(2500);
        assertEquals("3G", FakeNetActivity.mode.get("MADAR"));
        assertEquals("5G", FakeNetActivity.mode.get("z900000002"));
    }
}
