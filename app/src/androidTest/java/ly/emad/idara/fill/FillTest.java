package ly.emad.idara.fill;

import static org.junit.Assert.*;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.util.Log;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * التعبئة في تطبيقات أخرى، على صفحات دخول مخترعة («مصرف المثال»). كل الأرقام وكلمات المرور هنا مخترعة.
 * الاختبار يضغط الشاشة كما تضغطها أنت، ويقرأ ما وصل إلى خانة التطبيق.
 */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class FillTest {
    static final String BANK = "ly.emad.testbank", N1 = "0910000001", N2 = "0920000002", P1 = "Mithal#2026", PIN = "1234";
    static final String SVC = "ly.emad.idara/ly.emad.idara.fill.FillService";
    static Instrumentation ins;
    static UiAutomation ui;
    static Context ctx;

    /** صورة الشاشة وقت الفشل. */
    static org.junit.rules.TestWatcher watch() { return new org.junit.rules.TestWatcher() {
        @Override protected void starting(org.junit.runner.Description d) { Log.i("FillLab", "== " + d.getMethodName()); }
        @Override protected void failed(Throwable e, org.junit.runner.Description d) { shot("fail-" + d.getMethodName()); }
        @Override protected void finished(org.junit.runner.Description d) {
            shell("am force-stop " + BANK);
            shell("wm size reset"); shell("wm density reset"); shell("settings put system font_scale 1.0");
            shell("input keyevent KEYCODE_HOME");
            SystemClock.sleep(600);
        }
    }; }
    @org.junit.Rule public org.junit.rules.TestWatcher w = watch();

    @BeforeClass public static void up() {
        ins = InstrumentationRegistry.getInstrumentation();
        ui = ins.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        ctx = ins.getTargetContext();
        AccessibilityServiceInfo i = ui.getServiceInfo();
        i.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS | AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
        ui.setServiceInfo(i);
        shell("settings put global hide_error_dialogs 1");
        shell("settings put system screen_off_timeout 1800000");
        shell("svc power stayon true");
        shell("input keyevent KEYCODE_WAKEUP");
        shell("wm dismiss-keyguard");
        Look.shots = true;
    }

    @Before public void fresh() {
        Look.shots = true;
        lock(true);
        shell("settings put secure autofill_service " + SVC);
        Vault.get(ctx).startOver();
        ctx.getSharedPreferences("idara_fill", 0).edit().clear().commit();
        shell("logcat -c");
        FillService.trace = "";
    }

    // ===== أدوات =====
    static String shell(String cmd) {
        try (ParcelFileDescriptor f = ui.executeShellCommand(cmd); FileInputStream in = new FileInputStream(f.getFileDescriptor())) {
            return new String(in.readAllBytes()).trim();
        } catch (Exception e) { return ""; }
    }
    static boolean locked;
    static void lock(boolean on) {
        if (on == locked && Vault.locked(ctx) == on) return;
        shell(on ? "locksettings set-pin " + PIN : "locksettings clear --old " + PIN);
        locked = on;
        assertTrue("قفل الشاشة " + on, until(() -> Vault.locked(ctx) == on, 8000));
    }
    static boolean until(java.util.function.BooleanSupplier ok, long ms) {
        long end = SystemClock.uptimeMillis() + ms;
        while (SystemClock.uptimeMillis() < end) {
            if (ok.getAsBoolean()) return true;
            SystemClock.sleep(200);
            // نوافذ النظام الجديدة (قائمة التعبئة) تتأخر أحيانًا في ذاكرة أداة الاختبار مع أنها على الشاشة: نفرغها
            try { ui.setServiceInfo(ui.getServiceInfo()); } catch (RuntimeException ignored) { }
        }
        return ok.getAsBoolean();
    }
    static void note(String s) {
        Log.i("FillLab", s);
        Bundle b = new Bundle(); b.putString("note", s); ins.sendStatus(2, b);
    }
    static List<AccessibilityNodeInfo> all(String pkg) {
        List<AccessibilityNodeInfo> o = new ArrayList<>();
        for (AccessibilityWindowInfo w : ui.getWindows()) {
            AccessibilityNodeInfo r = w.getRoot();
            if (r != null) add(r, pkg, o, 0);
        }
        return o;
    }
    private static void add(AccessibilityNodeInfo n, String pkg, List<AccessibilityNodeInfo> o, int d) {
        if (d > 60) return;
        if (pkg == null || pkg.contentEquals(n.getPackageName() == null ? "" : n.getPackageName())) o.add(n);
        for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo c = n.getChild(i); if (c != null) add(c, pkg, o, d + 1); }
    }
    static String clean(CharSequence c) { return c == null ? "" : c.toString().replaceAll("[\u2066-\u2069\u200e\u200f]", ""); }
    /** نص على الشاشة في أي نافذة، ما عدا خانات الكتابة نفسها. */
    static AccessibilityNodeInfo text(String t) {
        for (AccessibilityNodeInfo n : all(null)) if (n.isVisibleToUser() && !n.isEditable() && (clean(n.getText()).equals(t) || clean(n.getContentDescription()).equals(t))) return n;
        return null;
    }
    static AccessibilityNodeInfo has(String t) {
        for (AccessibilityNodeInfo n : all(null)) if (n.isVisibleToUser() && !n.isEditable() && (clean(n.getText()).contains(t) || clean(n.getContentDescription()).contains(t))) return n;
        return null;
    }
    static boolean see(String t, long ms) { return until(() -> text(t) != null, ms); }
    static void tap(AccessibilityNodeInfo n) { Rect r = new Rect(); n.getBoundsInScreen(r); shell("input tap " + r.centerX() + " " + r.centerY()); SystemClock.sleep(350); }
    static void tapText(String t) { if (!see(t, 9000)) { shot("miss-" + SystemClock.uptimeMillis() % 100000); fail("لا يظهر: " + t + dump()); } SystemClock.sleep(300); tap(text(t)); }
    static List<AccessibilityNodeInfo> fields(String pkg) {
        List<AccessibilityNodeInfo> o = new ArrayList<>();
        for (AccessibilityNodeInfo n : all(pkg)) if (n.isEditable() && n.isVisibleToUser()) o.add(n);
        return o;
    }
    static void tapField(String pkg, int i) {
        assertTrue("لا توجد خانة " + i + dump(), until(() -> fields(pkg).size() > i, 12000));
        SystemClock.sleep(400);
        tap(fields(pkg).get(i));
    }
    /** يكتب كما تكتب لوحة المفاتيح؛ والمحاكي البطيء يضيّع ضغطات أحيانًا، فيكمّلها. */
    static void typeInto(int i, String v) {
        shell("input text " + v);
        if (until(() -> got(i + 1).equals(v), 5000)) return;
        Bundle b = new Bundle(); b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, v);
        fields(BANK).get(i).performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
        assertTrue("كتابة " + got(i + 1), until(() -> got(i + 1).equals(v), 5000));
    }
    static String dump() {
        StringBuilder b = new StringBuilder(" | trace=" + FillService.trace + " | ");
        for (AccessibilityNodeInfo n : all(null)) if (n.isVisibleToUser() && n.getText() != null && b.length() < 900) b.append(clean(n.getText())).append(" / ");
        return b.toString();
    }
    /** آخر قيمة وصلت إلى الخانة في التطبيق الآخر. */
    static String got(int i) {
        String v = "";
        for (String l : shell("logcat -d -v raw TestBank:I flutter:I *:S").split("\n")) if (l.startsWith("field" + i + "=")) v = l.substring(7);
        return v;
    }
    static boolean pressed() { return shell("logcat -d -v raw TestBank:I *:S").contains("pressed"); }
    static void bank(String mode) { app(BANK, "--es mode " + mode); }
    static void app(String pkg, String extra) {
        for (int i = 0; i < 3; i++) {
            open(pkg, extra);
            if (until(() -> !all(pkg).isEmpty(), 8000)) return;   // جهاز المختبر يضيّع فتح الصفحة أحيانًا
        }
    }
    static void open(String pkg, String extra) {
        shell("am force-stop " + pkg);
        shell("logcat -c");
        shell("am start -W -n " + pkg + "/" + (pkg.startsWith("ly.emad.testcompose") ? "ly.emad.testcompose.Login" : pkg.contains("flutter") ? ".MainActivity" : ".Login") + " " + extra);
        SystemClock.sleep(900);
    }
    static void shot(String name) {
        SystemClock.sleep(500);
        Bitmap b = ui.takeScreenshot();
        if (b == null) return;
        File d = new File(ctx.getExternalFilesDir(null), "fill");
        d.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(d, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); } catch (Exception ignored) { }
    }
    /** رقم قفل الهاتف في نافذة النظام. */
    static void unlock() {
        // أندرويد 17 يرسم لوحة الرقم بطريقة أخرى (وأحيانًا يخفيها عن خدمات الوصول): نكتفي بنص الطلب، وإلا نكتب الرقم بعد مهلة
        boolean seen = until(() -> {
            for (AccessibilityNodeInfo n : all("com.android.systemui")) if (n.isEditable() || n.isPassword()) return true;
            return has("ليُملأ في") != null || has("لإظهارها على الشاشة") != null;
        }, 7000);
        if (!seen) note("lock window not readable");
        SystemClock.sleep(1000);
        shell("input text " + PIN);
        SystemClock.sleep(300);
        shell("input keyevent KEYCODE_ENTER");
        SystemClock.sleep(900);
    }

    static Vault.Phone phone(String n, String name, boolean fixed) {
        Vault v = Vault.get(ctx);
        Vault.Phone p = new Vault.Phone();
        p.id = Vault.newId(); p.number = n; p.name = name; p.fixed = fixed;
        v.phones.add(p);
        assertTrue(v.save());
        return p;
    }
    static Vault.Secret secret(String name, String value, String... pkgs) {
        Vault v = Vault.get(ctx);
        Vault.Secret s = new Vault.Secret();
        s.id = Vault.newId(); s.name = name;
        try { v.seal(s, value); } catch (Exception e) { throw new AssertionError(e); }
        for (String p : pkgs) assertNotNull("ربط " + p, v.link(s, p, ""));
        v.secrets.add(s);
        assertTrue(v.save());
        return s;
    }
    void fillsPhone(String pkg, int i) { tapField(pkg, i); tapText(N1); assertTrue("وصل: " + got(i + 1), until(() -> got(i + 1).equals(N1), 4000)); }
    void fillsSecret(String pkg, int i) {
        tapField(pkg, i);
        tapText("حسابي");
        unlock();
        assertTrue("وصل: " + got(i + 1).length() + dump(), until(() -> got(i + 1).equals(P1), 6000));
    }

    // ===== الطريقة نفسها =====
    @Test(timeout = 120000) public void a01_phoneAtTheField() {
        phone(N2, "المتجر", false);
        phone(N1, "رقمي", true);
        bank("std");
        tapField(BANK, 0);
        assertTrue(dump(), see(N1, 9000));
        note("trace " + FillService.trace + " api " + Build.VERSION.SDK_INT);
        // الثابت أولًا، والقائمة عند الخانة لا في لوحة المفاتيح
        Rect a = new Rect(), b = new Rect(), f = new Rect();
        text(N1).getBoundsInScreen(a); text(N2).getBoundsInScreen(b); fields(BANK).get(0).getBoundsInScreen(f);
        assertTrue("الثابت أول", a.top < b.top);
        assertTrue("تحت الخانة: " + f + " " + a, a.top >= f.top && a.top - f.bottom < f.height() * 2);
        shot("a01-phone");
        tap(text(N1));
        assertTrue(got(1), until(() -> got(1).equals(N1), 4000));
        assertFalse("لا يضغط زر الدخول", pressed());
    }

    @Test(timeout = 150000) public void a02_passwordAfterUnlock() {
        secret("حسابي", P1, BANK);
        bank("std");
        tapField(BANK, 1);
        assertTrue(dump(), see("حسابي", 9000));
        shot("a02-password");
        for (AccessibilityNodeInfo n : all(null)) assertFalse("كلمة المرور ظاهرة", clean(n.getText()).contains(P1));
        tap(text("حسابي"));
        SystemClock.sleep(1500);
        assertEquals("لا شيء قبل القفل", "", got(2));
        shot("a02-unlock");
        unlock();
        assertTrue("وصل " + got(2).length(), until(() -> got(2).equals(P1), 6000));
        assertFalse(pressed());
        shot("a02-filled");
        // كل مرة يسأل من جديد
        bank("std");
        tapField(BANK, 1);
        tapText("حسابي");
        SystemClock.sleep(1500);
        assertEquals("", got(2));
        unlock();
        assertTrue(until(() -> got(2).equals(P1), 6000));
    }

    @Test(timeout = 150000) public void a03_cancelUnlockFillsNothing() {
        secret("حسابي", P1, BANK);
        bank("std");
        tapField(BANK, 1);
        tapText("حسابي");
        SystemClock.sleep(1500);
        shell("input keyevent KEYCODE_BACK");
        SystemClock.sleep(600);
        shell("input keyevent KEYCODE_BACK");
        SystemClock.sleep(1200);
        assertEquals("", got(2));
    }

    /** «ثابت الرقم»: الخانة فيها رقم من قبل (تذكرني)، والقائمة تبقى تُعرض وتُبدّله. */
    @Test(timeout = 150000) public void a04_fieldAlreadyHasANumber() {
        phone(N1, "رقمي", true);
        phone(N2, "المتجر", false);
        bank("full");
        tapField(BANK, 1);
        SystemClock.sleep(900);
        tapField(BANK, 0);
        if (Build.VERSION.SDK_INT >= 35) {
            // من أندرويد 15 لا يعرض النظام قائمة على خانة فيها أكثر من 3 أحرف (max_input_length_for_autofill)، فتظهر حين تُمسح
            SystemClock.sleep(2500);
            note("full: القائمة والخانة ممتلئة " + (text(N1) != null));
            shot("a04-before");
            shell("input keyevent KEYCODE_MOVE_END");
            for (int i = 0; i < 10; i++) shell("input keyevent KEYCODE_DEL");
            assertTrue("مسح " + got(1), until(() -> got(1).isEmpty(), 4000));
        }
        assertTrue(dump(), see(N1, 9000));
        assertNotNull(text(N2));
        shot("a04-full");
        tap(text(N1));
        assertTrue(got(1), until(() -> got(1).equals(N1), 4000));
    }

    @Test(timeout = 400000) public void b01_everyKindOfNativeField() {
        phone(N1, "", true);
        secret("حسابي", P1, BANK);
        StringBuilder bad = new StringBuilder();
        for (String m : new String[]{"label", "hints", "digits", "user", "secure", "nine"}) {
            try {
                bank(m);
                tapField(BANK, 0);
                tapText(N1);
                String want = m.equals("nine") ? N1.substring(1) : N1;
                assertTrue(m + " وصل " + got(1), until(() -> got(1).equals(want), 4000));
                bank(m);
                tapField(BANK, 1);
                assertTrue(m + dump(), see("حسابي", 8000));
                note("ok " + m + " " + FillService.trace);
            } catch (Throwable e) { bad.append(m).append(": ").append(e.getMessage()).append('\n'); shot("b01-" + m); }
        }
        assertEquals("", bad.toString());
    }

    @Test(timeout = 300000) public void b02_quietFields() {
        phone(N1, "", true);
        secret("حسابي", P1);
        for (String m : new String[]{"otp", "card", "mail", "search", "blank"}) {
            bank(m);
            tapField(BANK, 0);
            SystemClock.sleep(2500);
            assertNull(m + dump(), text(N1));
            assertNull(m + dump(), has("من محفوظات إدارة"));
            note("quiet " + m + " " + FillService.trace);
        }
    }

    @Test(timeout = 150000) public void b03_blankFieldInALinkedApp() {
        phone(N1, "", true);
        secret("حسابي", P1, BANK);
        bank("blank");
        tapField(BANK, 0);
        tapText("اختر رقمًا أو كلمة مرور");
        assertTrue(dump(), see(N1, 6000));
        shot("b03-pick");
        tap(text(N1));
        assertTrue(got(1), until(() -> got(1).equals(N1), 5000));
    }

    @Test(timeout = 200000) public void b04_web() {
        phone(N1, "", true);
        Vault.Secret s = secret("حسابي", P1);
        assertNotNull(Vault.get(ctx).link(s, BANK, "login.bank.example"));
        bank("web");
        SystemClock.sleep(2500);
        tapField(BANK, 0);
        assertTrue(dump(), see(N1, 9000));
        note("web " + FillService.trace);
        // عارض الويب القديم في 14 و16 لا يقول الموقع: كلمة المرور تُربط بالتطبيق نفسه. وفي متصفح بلا موقع لا تُعرض أبدًا
        if (!FillService.trace.contains("@login.bank.example")) assertNotNull(Vault.get(ctx).link(s, BANK, ""));
        assertFalse(FillService.browser(ctx, BANK));
        if (!shell("pm path com.android.chrome").isEmpty()) assertTrue(FillService.browser(ctx, "com.android.chrome"));
        shot("b04-web");
        tap(text(N1));
        bank("web");
        SystemClock.sleep(2500);
        tapField(BANK, 0);
        tapText(N1);
        SystemClock.sleep(1200);
        assertTrue(dump(), clean(fields(BANK).get(0).getText()).contains(N1));
        shell("input keyevent KEYCODE_ESCAPE");
        SystemClock.sleep(900);
        tapField(BANK, 1);
        tapText("حسابي");
        unlock();
        assertTrue("كلمة المرور في صفحة الويب", until(() -> clean(fields(BANK).size() > 1 ? fields(BANK).get(1).getText() : "").length() == P1.length(), 6000));
    }

    /** التطبيق يمنع التعبئة: لا نظهر، ولا نلتف عليه. ونسجّل هل يعطي الهاتف خياره الرسمي بالضغط المطوّل. */
    @Test(timeout = 300000) public void b05_appSaysNo() {
        phone(N1, "", true);
        secret("حسابي", P1, BANK);
        for (String m : new String[]{"no", "noall", "canvas"}) {
            bank(m);
            int before = FillService.calls;
            if (m.equals("canvas")) { until(() -> text("تسجيل الدخول") != null, 9000); Rect r = new Rect(); text("تسجيل الدخول").getBoundsInScreen(r); shell("input tap " + r.centerX() + " " + (r.top - 60)); }
            else tapField(BANK, 0);
            SystemClock.sleep(2500);
            boolean auto = text(N1) != null;
            // أندرويد 14 وما بعده قد يقرر بنفسه أن الخانة تُملأ رغم طلب التطبيق: القرار للنظام، ونحن لا نطلبه
            note("app-says-no " + m + " shown " + auto + " calls " + (FillService.calls - before));
            if (m.equals("canvas")) { assertFalse(auto); continue; }
            if (auto) { tap(text(N1)); note("app-says-no " + m + " filled " + until(() -> got(1).equals(N1), 3000)); continue; }
            Rect r = new Rect(); fields(BANK).get(0).getBoundsInScreen(r);
            shell("input swipe " + r.centerX() + " " + r.centerY() + " " + r.centerX() + " " + r.centerY() + " 900");
            SystemClock.sleep(1500);
            shot("b05-long-" + m);
            AccessibilityNodeInfo a = null;
            for (String w : new String[]{"Autofill", "ملء تلقائي", "الملء التلقائي"}) if (a == null) a = text(w);
            note("long-press " + m + " menu " + (a != null));
            if (a == null) continue;
            tap(a);
            boolean seen = see(N1, 6000);
            note("manual " + m + " shows " + seen + " " + FillService.trace);
            shot("b05-manual-" + m);
            if (seen) { tap(text(N1)); SystemClock.sleep(1500); note("manual " + m + " filled " + got(1).equals(N1)); }
        }
    }

    // ===== Flutter وCompose (تطبيقات حقيقية بأدواتها) =====
    /** يضغط الخانة، ولو لم يعرّف التطبيق خاناته لأدوات الوصول فبمكانها على الشاشة. */
    private static void spot(String pkg, int i) {
        List<AccessibilityNodeInfo> l = fields(pkg);
        if (l.size() > i) { tap(l.get(i)); return; }
        float d = ctx.getResources().getDisplayMetrics().density;
        shell("input tap " + Math.round(200 * d) + " " + Math.round((i == 0 ? 190 : 266) * d));
        SystemClock.sleep(350);
    }
    private void toolkit(String pkg, String extra, String tag) {
        if (shell("pm path " + pkg).isEmpty()) { note(tag + " not installed"); return; }
        phone(N1, "", true);
        secret("حسابي", P1, pkg);
        String r1, r2;
        app(pkg, extra);
        until(() -> fields(pkg).size() > 1, pkg.contains("flutter") ? 45000 : 12000);
        SystemClock.sleep(1500);
        shot(tag + "-0");
        int before = FillService.calls;
        spot(pkg, 0);
        boolean s1 = see(N1, 6000), door = text("اختر رقمًا أو كلمة مرور") != null;
        r1 = "phone " + s1 + (door ? " door" : "") + " [" + FillService.trace + "] calls " + (FillService.calls - before);
        shot(tag + "-1");
        if (s1) { tap(text(N1)); SystemClock.sleep(1500); r1 += " filled " + got(1).equals(N1); }
        shell("input keyevent KEYCODE_ESCAPE");
        SystemClock.sleep(900);
        spot(pkg, 1);
        boolean s2 = see("حسابي", 6000);
        r2 = "password " + s2 + (text("اختر رقمًا أو كلمة مرور") != null ? " door" : "") + " [" + FillService.trace + "]";
        shot(tag + "-2");
        if (s2) { tap(text("حسابي")); unlock(); r2 += " filled " + until(() -> got(2).equals(P1), 5000); }
        note(tag + ": " + r1 + " | " + r2);
    }
    @Test(timeout = 200000) public void c01_flutterPlain() { toolkit("ly.emad.testflutter", "--es route /plain", "flutter-plain"); }
    @Test(timeout = 200000) public void c02_flutterOff() { toolkit("ly.emad.testflutter", "--es route /off", "flutter-off"); }
    @Test(timeout = 200000) public void c03_flutterHints() { toolkit("ly.emad.testflutter", "--es route /hints", "flutter-hints"); }
    @Test(timeout = 200000) public void c04_composeOld() { toolkit("ly.emad.testcompose.old", "", "compose-1.7"); }
    @Test(timeout = 200000) public void c05_composeNew() { toolkit("ly.emad.testcompose", "", "compose-1.8"); }

    // ===== مِداد: القائمة تبقى عند الخانة ولو كانت لوحة المفاتيح تعرض التعبئة في شريطها =====
    @Test(timeout = 150000) public void d01_withMidad() {
        if (shell("pm path ly.emad.midad").isEmpty()) { note("midad not installed"); return; }
        String old = shell("settings get secure default_input_method");
        String id = "";
        for (String l : shell("ime list -a -s").split("\n")) if (l.startsWith("ly.emad.midad/")) id = l.trim();
        try {
            shell("ime enable " + id); shell("ime set " + id);
            phone(N1, "رقمي", true);
            secret("حسابي", P1, BANK);
            bank("std");
            tapField(BANK, 0);
            assertTrue(dump(), see(N1, 9000));
            SystemClock.sleep(1500);
            shot("d01-midad");
            note("midad " + FillService.trace);
            tap(text(N1));
            SystemClock.sleep(1500);
            shot("d01-midad-after");
            assertTrue(got(1), until(() -> got(1).equals(N1), 4000));
            fillsSecret(BANK, 1);
        } finally { shell("ime set " + old); }
    }

    // ===== تطبيق يقلّد الأصلي: الاسم والحزمة نفسهما، والتوقيع غير =====
    @Test(timeout = 200000) public void e01_lookalikeGetsNoPassword() {
        String dir = "/data/local/tmp/";
        if (shell("ls " + dir + "bank-fake.apk").isEmpty()) { note("no fake apk"); return; }
        secret("حسابي", P1, BANK);
        try {
            shell("pm uninstall " + BANK);
            assertTrue(shell("pm install " + dir + "bank-fake.apk").contains("Success"));
            bank("std");
            tapField(BANK, 1);
            assertTrue(dump(), see("لن تُعرض كلمة المرور هنا", 9000));
            assertNull(text("حسابي"));
            shot("e01-fake");
            tap(text("لن تُعرض كلمة المرور هنا"));
            assertTrue(dump(), see("لم نعرض كلمة مرورك", 6000));
            shot("e01-why");
        } finally {
            shell("pm uninstall " + BANK);
            shell("pm install " + dir + "bank.apk");
        }
    }

    // ===== الحفظ بعد الكتابة =====
    @Test(timeout = 200000) public void f01_saveAfterTyping() {
        bank("std");
        tapField(BANK, 0);
        SystemClock.sleep(1200);
        typeInto(0, N2);
        tapField(BANK, 1);
        SystemClock.sleep(1200);
        typeInto(1, "Mithal2026");
        shell("input keyevent KEYCODE_ESCAPE");
        SystemClock.sleep(500);
        tapText("تسجيل الدخول");
        SystemClock.sleep(2500);
        shot("f01-ask");
        note("save dialog" + dump());
        AccessibilityNodeInfo ok = null;
        for (String w : new String[]{"Save", "حفظ"}) if (ok == null) ok = text(w);
        assertNotNull(dump(), ok);
        tap(ok);
        Vault v = Vault.get(ctx);
        assertTrue(until(() -> v.secrets.size() == 1, 5000));
        assertEquals(1, v.phones.size());
        assertEquals(N2, v.phones.get(0).number);
        assertTrue(v.linkOf(v.secrets.get(0), BANK, "") != null);
    }

    // ===== قفل الشاشة أُلغي بعد الحفظ =====
    @Test(timeout = 200000) public void g01_lockRemoved() {
        phone(N1, "", true);
        secret("حسابي", P1, BANK);
        lock(false);
        assertTrue("المفتاح مات", Vault.get(ctx).dead());
        bank("std");
        fillsPhone(BANK, 0);
        tapField(BANK, 1);
        tapText("حسابي");
        assertTrue(dump(), see(GateActivity.DEAD_TITLE, 6000));
        assertEquals("", got(2));
        lock(true);
        assertTrue("القفل الجديد لا يفتح القديم", Vault.get(ctx).dead());
        Vault.get(ctx).dropDead();
        secret("جديد", P1, BANK);
        assertFalse(Vault.get(ctx).dead());
    }
}
