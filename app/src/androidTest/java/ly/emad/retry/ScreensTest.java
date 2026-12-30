package ly.emad.retry;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.UiAutomation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.SystemClock;
import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/** الشاشات: كل صفحة كاملة بلا تمرير ولا نص مقطوع على شاشة كبيرة وصغيرة، ولوحة اختيار الزمن. */
@RunWith(AndroidJUnit4.class)
public class ScreensTest {
    static Context c;
    MainActivity a;

    @BeforeClass public static void setUp() { DeviceTest.setUp(); c = DeviceTest.c; }

    @Before public void each() {
        DeviceTest.wake();
        DeviceTest.stopRunner();
        RunnerService.line = "";
        RunnerService.attempts = 0; RunnerService.real = 0;
        sp().clear().putString("pkg", c.getPackageName()).putString("comp", FakePresto.comp(c).flattenToString()).putString("label", "بريستو").commit();
    }

    @After public void after() {
        RunnerService.running = false; RunnerService.line = ""; RunnerService.real = 0; RunnerService.attempts = 0; RunnerService.shot = null;
        RunnerService.jumping = RunnerService.late = false;
        if (a != null) DeviceTest.in.runOnMainSync(a::finish);
        DeviceTest.sh("wm size reset"); DeviceTest.sh("wm density reset"); DeviceTest.sh("settings put system font_scale 1.0");
        SystemClock.sleep(800);
    }

    static SharedPreferences.Editor sp() { return c.getSharedPreferences("s", Context.MODE_PRIVATE).edit(); }

    void open() {
        a = (MainActivity) DeviceTest.in.startActivitySync(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        DeviceTest.in.waitForIdleSync();
        SystemClock.sleep(700);
    }

    void page(int p) { ui(() -> a.show(p)); }
    void ui(Runnable r) { DeviceTest.in.runOnMainSync(r); DeviceTest.in.waitForIdleSync(); SystemClock.sleep(250); }

    static List<View> all(View v, List<View> out) {
        if (v.getVisibility() != View.VISIBLE) return out;
        out.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) all(((ViewGroup) v).getChildAt(i), out);
        return out;
    }

    TextView find(String s) {
        for (View v : all(a.root, new ArrayList<>())) if (v instanceof TextView && (s.contentEquals(((TextView) v).getText())
                || s.contentEquals(String.valueOf(v.getContentDescription())))) return (TextView) v;
        return null;
    }

    boolean shows(String part) {
        for (View v : all(a.root, new ArrayList<>())) if (v instanceof TextView && ((TextView) v).getText().toString().contains(part)) return true;
        return false;
    }

    void tap(String s) {
        TextView t = find(s);
        assertNotNull("لا يوجد: " + s, t);
        ui(() -> { View v = t; while (!v.isClickable()) v = (View) v.getParent(); if (v.isEnabled()) v.performClick(); });
    }

    /** مفتاح في لوحة الأرقام، لا الزمن الجاهز الذي يحمل الرقم نفسه فوقها. */
    void key(String s) {
        TextView last = null;
        for (View v : all(a.root, new ArrayList<>())) if (v instanceof Button && s.contentEquals(((TextView) v).getText())) last = (TextView) v;
        TextView t = last;
        assertNotNull("لا يوجد مفتاح: " + s, t);
        ui(t::performClick);
    }

    void shot(String name) {
        SystemClock.sleep(400);
        Bitmap b = DeviceTest.in.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).takeScreenshot();
        if (b == null) return;
        try (FileOutputStream o = new FileOutputStream(new File(c.getExternalFilesDir(null), name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        catch (Exception ignored) {}
    }

    /** لا تمرير، ولا عنصر خارج الشاشة، ولا نص مقطوع. */
    void whole(String where) {
        StringBuilder bad = new StringBuilder();
        DeviceTest.in.runOnMainSync(() -> {
            View p = a.root.getChildAt(0);
            int room = a.root.getHeight() - a.root.getPaddingTop() - a.root.getPaddingBottom();
            if (p.getHeight() > room) bad.append("تمرير: ").append(p.getHeight()).append(" > ").append(room).append("; ");
            for (View v : all(p, new ArrayList<>())) {
                Rect r = new Rect();
                if (v.getWidth() > 0 && v.getHeight() > 0 && (!v.getGlobalVisibleRect(r) || r.width() < v.getWidth() - 2 || r.height() < v.getHeight() - 2)) bad.append("مقصوص: ").append(name(v)).append("; ");
                if (v instanceof TextView && !(v instanceof EditText)) {
                    TextView t = (TextView) v;
                    Layout l = t.getLayout();
                    if (l == null || t.length() == 0) continue;
                    if (l.getHeight() > t.getHeight() - t.getCompoundPaddingTop() - t.getCompoundPaddingBottom() + 2) bad.append("نص أطول من مكانه: ").append(name(v)).append("; ");
                    for (int i = 0; i < l.getLineCount(); i++) {
                        if (l.getEllipsisCount(i) > 0) bad.append("نقاط: ").append(name(v)).append("; ");
                        if (l.getLineMax(i) > t.getWidth() - t.getCompoundPaddingLeft() - t.getCompoundPaddingRight() + 2) bad.append("نص أعرض من مكانه: ").append(name(v)).append("; ");
                    }
                    if (l.getLineCount() < 1 || l.getText().length() != t.length()) bad.append("سطور ناقصة: ").append(name(v)).append("; ");
                }
                if (v.isClickable() && v.getHeight() < 39 * a.getResources().getDisplayMetrics().density) bad.append("زر صغير: ").append(name(v)).append("; ");
            }
        });
        SpeedTest.c = c;
        SpeedTest.log("SCREEN " + where + ": " + (bad.length() == 0 ? "whole" : bad));
        assertEquals(where, "", bad.toString());
    }

    static String name(View v) { return v instanceof TextView ? "«" + ((TextView) v).getText() + "»" : v.getClass().getSimpleName(); }

    private void pages(String size) {
        String[] modes = {"hidden", "jump", "window"};
        StringBuilder err = new StringBuilder();
        for (int m = 0; m < 3; m++) {
            sp().putBoolean("hidden", m == 0).putBoolean("jump", m == 1).putInt("interval_ms", 500).remove("real").remove("real_for").commit();
            for (int k = 0; k < 4; k++) {
                int kk = k; String w = size + "-" + modes[m] + "-" + new String[]{"home", "time", "words", "setup"}[k];
                page(kk); shot(w);
                try { whole(w); } catch (AssertionError e) { err.append(e.getMessage()).append("\n"); }
            }
            // أثناء العمل، والمعدّل أبطأ من المختار
            RunnerService.running = true; RunnerService.line = "المحاولات: 1234 من 9999 • فعليًا كل 1.85 ثانية"; RunnerService.real = 1850; RunnerService.attempts = 1234;
            RunnerService.jumping = m == 1; RunnerService.late = m != 1;
            page(MainActivity.HOME); shot(size + "-" + modes[m] + "-running");
            try { whole(size + "-" + modes[m] + "-running"); } catch (AssertionError e) { err.append(e.getMessage()).append("\n"); }
            RunnerService.running = false; RunnerService.line = "اختفت نافذة إعادة المحاولة وبقيت صفحة الطلب معلّقة. راجع طلباتك قبل إعادة التشغيل حتى لا يتكرر الطلب. (المحاولات: 1234)";
            page(MainActivity.HOME); shot(size + "-" + modes[m] + "-ended");
            try { whole(size + "-" + modes[m] + "-ended"); } catch (AssertionError e) { err.append(e.getMessage()).append("\n"); }
            RunnerService.line = ""; RunnerService.real = 0; RunnerService.attempts = 0;
            // نفس آخر معدّل محفوظ في صفحة الزمن
            sp().putLong("real", 1850).putInt("real_for", 500).commit();
            page(MainActivity.TIME); shot(size + "-" + modes[m] + "-time-real");
            try { whole(size + "-" + modes[m] + "-time-real"); } catch (AssertionError e) { err.append(e.getMessage()).append("\n"); }
        }
        assertEquals("", err.toString());
    }

    private void size(String size, int density, String font) {
        DeviceTest.sh("wm size " + size); DeviceTest.sh("wm density " + density); DeviceTest.sh("settings put system font_scale " + font);
        SystemClock.sleep(2500);
        open();
    }

    @Test public void bigPhone() { size("1080x2340", 420, "1.0"); pages("big"); }
    @Test public void bigPhoneLargeText() { size("1080x2340", 450, "1.3"); pages("bigfont"); }
    @Test public void smallPhone() { size("720x1280", 320, "1.0"); pages("small"); }
    @Test public void smallPhoneLargeText() { size("720x1280", 320, "1.3"); pages("smallfont"); }

    /** نصف الشاشة: المحتوى لا يضيع، يُمرَّر. */
    @Test public void halfScreenScrolls() {
        size("1080x1000", 420, "1.0");
        page(MainActivity.HOME);
        ui(() -> a.root.fullScroll(View.FOCUS_DOWN));
        SystemClock.sleep(600);
        TextView go = find("تشغيل");
        assertNotNull(go);
        Rect r = new Rect();
        assertTrue(go.getGlobalVisibleRect(r) && r.height() == go.getHeight());
    }

    @Test public void choosingAFractionOfASecond() {
        sp().putInt("interval", 20).commit();
        open();
        assertTrue("القديم تغيّر", shows("20 ثانية"));
        tap("الزمن بين المحاولات");
        assertEquals(MainActivity.TIME, a.at);
        key("0"); key("."); key("3");
        assertTrue(shows("0.3 ثانية"));
        assertTrue("التنبيه غائب", shows("قد يكرر الطلب"));
        tap("حفظ");
        assertEquals(MainActivity.HOME, a.at);
        assertEquals(300, RunnerService.interval(c.getSharedPreferences("s", Context.MODE_PRIVATE)));
        assertTrue(shows("0.3 ثانية"));
        // زر جاهز
        tap("الزمن بين المحاولات"); tap("0.1 ثانية"); tap("حفظ");
        assertEquals(100, RunnerService.interval(c.getSharedPreferences("s", Context.MODE_PRIVATE)));
        // رجوع بلا حفظ
        tap("الزمن بين المحاولات"); key("5"); tap("رجوع");
        assertEquals(100, RunnerService.interval(c.getSharedPreferences("s", Context.MODE_PRIVATE)));
        // زر الرجوع في الهاتف يعود للرئيسية لا يخرج
        tap("الزمن بين المحاولات");
        ui(a::onBackPressed);
        assertEquals(MainActivity.HOME, a.at);
        assertFalse(a.isFinishing());
    }

    @Test public void wrongTimesAreExplainedNotSaved() {
        sp().putInt("interval_ms", 700).commit();
        open();
        page(MainActivity.TIME);
        for (String[] k : new String[][]{{"0", ".", "0", "5"}, {"4", "0", "0", "0"}, {"0"}, {}}) {
            tap("مسح");
            for (int i = 0; i < 8; i++) tap("مسح");
            for (String s : k) key(s);
            Button save = (Button) find("حفظ");
            assertFalse(String.join("", k), save.isEnabled());
            tap("حفظ");
            assertEquals(MainActivity.TIME, a.at);
        }
        assertTrue(shows("اكتب مثلًا 0.5"));
        assertEquals(700, RunnerService.interval(c.getSharedPreferences("s", Context.MODE_PRIVATE)));
        key("."); key("2"); key("5");
        assertTrue(shows("0.25 ثانية"));
        tap("حفظ");
        assertEquals(250, RunnerService.interval(c.getSharedPreferences("s", Context.MODE_PRIVATE)));
    }

    @Test public void wordsAreKept() {
        open();
        page(MainActivity.WORDS);
        EditText e = null;
        for (View v : all(a.root, new ArrayList<>())) if (v instanceof EditText) { e = (EditText) v; break; }
        EditText f = e;
        ui(() -> f.setText("لا سائق الآن"));
        tap("حفظ");
        assertEquals("لا سائق الآن", c.getSharedPreferences("s", Context.MODE_PRIVATE).getString("busy", ""));
        page(MainActivity.WORDS);
        tap("النصوص الأصلية"); tap("حفظ");
        assertEquals(MainActivity.BUSY, c.getSharedPreferences("s", Context.MODE_PRIVATE).getString("busy", ""));
    }

    /** أثناء المحاولات لا تتغيّر الخيارات. */
    @Test public void optionsWaitUntilStopped() {
        open();
        RunnerService.running = true;
        tap("الزمن بين المحاولات");
        assertEquals(MainActivity.HOME, a.at);
        RunnerService.running = false;
    }
}
