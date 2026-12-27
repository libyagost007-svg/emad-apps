package ly.emad.idara.fill;

import static ly.emad.idara.fill.FillTest.*;
import static org.junit.Assert.*;

import android.app.NotificationManager;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/** شاشات المحفوظات وحالات «ماذا لو». كل القيم مخترعة. */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class VaultTest {
    static final String ME = "ly.emad.idara";

    @org.junit.Rule public org.junit.rules.TestWatcher w = FillTest.watch();

    @BeforeClass public static void up() { FillTest.up(); }
    @Before public void fresh() { new FillTest().fresh(); }
    static void vault() {
        ctx.startActivity(new Intent(ctx, VaultActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        assertTrue(dump(), see("المحفوظات", 9000));
        SystemClock.sleep(500);
    }
    static void hideKeys() { shell("input keyevent KEYCODE_ESCAPE"); SystemClock.sleep(500); }
    /** كتابة بلا لوحة مفاتيح (العربي لا يمر من input text). */
    static void type(String desc, String v) {
        AccessibilityNodeInfo[] f = {null};
        until(() -> { for (AccessibilityNodeInfo x : all(ME)) if (x.isEditable() && desc.equals(String.valueOf(x.getContentDescription()))) f[0] = x; return f[0] != null; }, 8000);
        AccessibilityNodeInfo n = f[0];
        assertNotNull(desc + dump(), n);
        android.os.Bundle b = new android.os.Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, v);
        assertTrue(n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b));
        SystemClock.sleep(250);
    }

    @Test(timeout = 150000) public void a01_firstOpenAndTurnOn() {
        shell("settings put secure autofill_service null");
        assertTrue(until(() -> !ctx.getSystemService(android.view.autofill.AutofillManager.class).hasEnabledAutofillServices(), 8000));
        vault();
        assertTrue(dump(), see("التعبئة في الحقول متوقفة", 6000));
        shot("v01-off");
        tapText("fill_enable");
        SystemClock.sleep(2500);
        shot("v01-system");
        note("system page" + dump());
        AccessibilityNodeInfo me = null;
        for (int i = 0; i < 20 && me == null; i++) { for (AccessibilityNodeInfo n : all("com.android.settings")) if (clean(n.getText()).equals("إدارة")) me = n; SystemClock.sleep(200); }
        assertNotNull("إدارة ليست في صفحة الهاتف" + dump(), me);
        tap(me);
        SystemClock.sleep(1200);
        shot("v01-system2");
        for (String w : new String[]{"OK", "Turn on", "Change", "Use", "Continue", "موافق", "حسنًا"}) if (text(w) != null) { tap(text(w)); SystemClock.sleep(900); }
        note("autofill_service " + shell("settings get secure autofill_service"));
        assertEquals(SVC, shell("settings get secure autofill_service"));
        vault();
        assertTrue(dump(), see("التعبئة في الحقول مفعّلة", 6000));
        shot("v01-on");
    }

    @Test(timeout = 150000) public void a02_addPhone() {
        vault();
        tapText("fill_add");
        assertTrue(see("رقم هاتف جديد", 6000));
        type("fill_value", "12");
        hideKeys();
        tapText("fill_save");
        assertNotNull(dump(), has("اكتب رقم هاتف صحيحًا"));
        type("fill_value", "٠٩١ ٠٠٠ ٠٠٠١");
        type("fill_name", "رقمي");
        shot("v02-edit");
        tapText("fill_save");
        assertTrue(dump(), see(N1, 6000));
        assertTrue("أول رقم ثابت وحده", see("ثابت", 3000));
        // مكرر بصيغة ثانية
        tapText("fill_add");
        type("fill_value", "+218910000001");
        hideKeys();
        tapText("fill_save");
        assertNotNull(dump(), has("محفوظ من قبل"));
        type("fill_value", N2);
        type("fill_name", "المتجر");
        tapText("fill_save");
        assertTrue(dump(), see(N2, 6000));
        shot("v02-list");
        // تثبيت الثاني: يصير أول
        tap(text(N2));
        assertTrue(see("تثبيت في الأول", 5000));
        shot("v02-sheet");
        tap(text("تثبيت في الأول"));
        SystemClock.sleep(800);
        assertEquals(N2, Vault.get(ctx).ordered().get(0).number);
        // حذف بعد سؤال
        tap(text(N1));
        tapText("حذف");
        assertTrue(see("حذف الرقم؟", 5000));
        shell("input keyevent KEYCODE_BACK");
        SystemClock.sleep(500);
        assertEquals(2, Vault.get(ctx).phones.size());
        tap(text(N1));
        tapText("حذف");
        assertTrue(see("حذف الرقم؟", 5000));
        tapText("حذف");
        assertTrue(until(() -> Vault.get(ctx).phones.size() == 1, 4000));
        Vault.forget();
        assertEquals(N2, Vault.get(ctx).phones.get(0).number);
    }

    @Test(timeout = 200000) public void a03_addPasswordShowAndHide() throws Exception {
        vault();
        tapText("seg_secrets");
        tapText("fill_add");
        assertTrue(see("كلمة مرور جديدة", 6000));
        type("fill_value", P1);
        type("fill_name", "حسابي في المثال");
        hideKeys();
        shot("v03-edit");
        for (AccessibilityNodeInfo n : all(null)) assertFalse("ظاهرة وقت الكتابة", clean(n.getText()).contains(P1));
        tapText("fill_app");
        assertTrue(see("اختر التطبيق", 6000));
        shot("v03-apps");
        type("fill_find", "المثال");
        SystemClock.sleep(700);
        tapText("مصرف المثال");
        SystemClock.sleep(700);
        hideKeys();
        tapText("fill_save");
        assertTrue(dump(), see("حسابي في المثال", 6000));
        shot("v03-list");
        Vault.Secret s = Vault.get(ctx).secrets.get(0);
        assertNotNull(Vault.get(ctx).linkOf(s, BANK, ""));
        // الملف لا يحوي شيئًا مقروءًا، وخارج النسخ الاحتياطي
        File f = new File(ctx.getNoBackupFilesDir(), "vault.bin");
        String raw = new String(Files.readAllBytes(f.toPath()), StandardCharsets.ISO_8859_1);
        assertFalse(raw.contains(P1) || raw.contains(BANK));
        assertFalse("كلمة المرور داخل الملف حتى بعد فك الغلاف", s.box.contains(P1));
        // إظهار: بعد القفل فقط
        tap(text("حسابي في المثال"));
        assertTrue(see("إظهار كلمة المرور", 5000));
        shot("v03-sheet");
        tap(text("إظهار كلمة المرور"));
        SystemClock.sleep(1500);
        assertNull(text("secret_value"));
        unlock();
        assertTrue(dump(), see("secret_value", 6000));
        shot("v03-shown");
        tapText("إخفاء");
        SystemClock.sleep(600);
        assertNull(text("secret_value"));
        // لا سجل ولا إشعار ولا حافظة
        assertFalse("في السجل", shell("logcat -d").contains(P1));
        for (android.service.notification.StatusBarNotification n : ctx.getSystemService(NotificationManager.class).getActiveNotifications())
            assertFalse(String.valueOf(n.getNotification().extras).contains(P1));
        // حذف
        tap(text("حسابي في المثال"));
        tapText("حذف");
        assertTrue(see("حذف كلمة المرور؟", 5000));
        tapText("حذف");
        assertTrue(until(() -> Vault.get(ctx).secrets.isEmpty(), 4000));
    }

    /** لقطة الشاشة لا ترى المحفوظات في ملف التثبيت. */
    @Test(timeout = 120000) public void a04_noScreenshots() {
        phone(N1, "", true);
        Look.shots = false;
        try {
            vault();
            Bitmap b = ui.takeScreenshot();
            Bitmap c = b == null ? null : b.copy(Bitmap.Config.ARGB_8888, false);
            int lit = 0;
            if (c != null) for (int y = c.getHeight() / 5; y < c.getHeight() * 4 / 5; y += 7) for (int x = 0; x < c.getWidth(); x += 7) if ((c.getPixel(x, y) & 0xffffff) != 0) lit++;
            note("secure lit " + lit);
            assertEquals("الشاشة تُصوّر", 0, lit);
        } finally { Look.shots = true; }
    }

    @Test(timeout = 200000) public void b01_firstUseFromTheField() {
        bank("std");
        tapField(BANK, 0);
        tapText("احفظ رقم هاتفك");
        assertTrue(dump(), see("رقم هاتف جديد", 6000));
        type("fill_value", N1);
        tapText("fill_save");
        assertTrue("يُملأ مباشرة " + got(1), until(() -> got(1).equals(N1), 6000));
        tapField(BANK, 1);
        tapText("احفظ كلمة مرور هذا التطبيق");
        assertTrue(dump(), see("كلمة مرور جديدة", 6000));
        assertTrue("التطبيق مختار", see("مصرف المثال", 4000));
        type("fill_value", P1);
        tapText("fill_save");
        unlock();
        assertTrue("" + got(2).length(), until(() -> got(2).equals(P1), 6000));
    }

    @Test(timeout = 200000) public void b02_pickAnotherPasswordAsksFirst() {
        secret("حساب قديم", P1);
        bank("std");
        tapField(BANK, 1);
        tapText("اختر كلمة مرور");
        assertTrue(dump(), see("اختر من محفوظاتك", 6000));
        shot("v04-pick");
        tapText("حساب قديم");
        assertTrue(dump(), see("تأكد من التطبيق أولًا", 6000));
        shot("v04-confirm");
        shell("input keyevent KEYCODE_BACK");
        SystemClock.sleep(900);
        assertTrue("لم يُربط", Vault.get(ctx).secrets.get(0).links.isEmpty());
        assertEquals("", got(2));
        bank("std");
        tapField(BANK, 1);
        tapText("اختر كلمة مرور");
        tapText("حساب قديم");
        tapText("ربطها بهذا التطبيق وملؤها");
        unlock();
        assertTrue(until(() -> got(2).equals(P1), 6000));
        assertNotNull(Vault.get(ctx).linkOf(Vault.get(ctx).secrets.get(0), BANK, ""));
    }

    @Test(timeout = 150000) public void b03_noLockNoPasswords() {
        lock(false);
        phone(N1, "", true);
        vault();
        assertNotNull(text(N1));
        tapText("seg_secrets");
        tapText("fill_add");
        assertTrue(dump(), see("فعّل قفل الشاشة أولًا", 6000));
        shot("v05-nolock");
        lock(true);
    }

    @Test(timeout = 150000) public void b04_deadPasswordsAreSaidPlainly() {
        phone(N1, "", true);
        secret("حسابي", P1, BANK);
        lock(false); lock(true);
        ctx.startActivity(new Intent(ctx, VaultActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        assertTrue(dump(), see(GateActivity.DEAD_TITLE, 6000));
        shot("v06-dead");
        tapText("حسنًا");
        assertTrue("الأرقام باقية" + dump(), see(N1, 6000));
        tapText("seg_secrets");
        assertTrue(dump(), until(() -> has("أُلغي مفتاحها") != null, 6000));
        tap(text("حسابي"));
        assertTrue(dump(), see("تعديل كلمة المرور", 6000));
        type("fill_value", P1);
        tapText("fill_save");
        SystemClock.sleep(900);
        assertFalse(Vault.get(ctx).dead());
        assertFalse(Vault.get(ctx).secrets.get(0).box.isEmpty());
    }

    @Test(timeout = 120000) public void b05_brokenFileIsNeverOverwritten() throws Exception {
        phone(N1, "", true);
        File f = new File(ctx.getNoBackupFilesDir(), "vault.bin");
        byte[] bad = new byte[200];
        Files.write(f.toPath(), bad);
        Vault.forget();
        assertTrue(Vault.get(ctx).broken);
        assertFalse(Vault.get(ctx).save());
        assertArrayEquals(bad, Files.readAllBytes(f.toPath()));
        bank("std");
        tapField(BANK, 0);
        SystemClock.sleep(1500);
        vault();
        assertNotNull(dump(), text("تعذّر فتح ملف المحفوظات"));
        tapText("fill_add");
        assertTrue(see("تُحذف كل المحفوظات", 5000));
        tapText("حذف والبدء من جديد");
        SystemClock.sleep(700);
        assertFalse(Vault.get(ctx).broken);
        assertTrue(Vault.get(ctx).save());
    }

    @Test(timeout = 150000) public void b06_missingAppAndManyNumbers() {
        for (int i = 0; i < 14; i++) phone(String.format(java.util.Locale.ROOT, "09100001%02d", i), i == 0 ? "رقمي" : "", i == 13);
        Vault.Secret s = secret("حسابي", P1, BANK);
        s.links.get(0).pkg = "ly.emad.gone";
        Vault.get(ctx).save();
        vault();
        assertNotNull(text("0910000113"));
        shot("v07-many");
        inside();
        tapText("seg_secrets");
        tapText("حسابي");
        assertTrue(dump(), see("غير مثبّت الآن", 5000));
        shell("input keyevent KEYCODE_BACK");
        bank("std");
        tapField(BANK, 0);
        assertTrue(dump(), see("0910000113", 9000));
        shot("v07-many-field");
    }

    /** لا شيء خارج الشاشة: شاشة صغيرة وخط مكبّر، والأزرار تحت كلها ظاهرة. */
    @Test(timeout = 200000) public void c01_fitsSmallScreensAndBigText() {
        phone(N1, "رقمي", true);
        secret("حسابي", P1, BANK);
        for (String[] m : new String[][]{{"1080x2340", "450", "1.0"}, {"720x1280", "320", "1.0"}, {"1080x2340", "450", "1.3"}}) {
            shell("wm size " + m[0]); shell("wm density " + m[1]); shell("settings put system font_scale " + m[2]);
            SystemClock.sleep(2500);
            vault();
            inside();
            shot("v08-" + m[0] + "-" + m[2]);
            tapText("fill_add");
            assertTrue(see("رقم هاتف جديد", 6000));
            SystemClock.sleep(1200);
            Rect r = new Rect();
            assertNotNull(m[0] + dump(), text("fill_save"));
            text("fill_save").getBoundsInScreen(r);
            assertTrue("زر الحفظ فوق لوحة المفاتيح " + r, r.height() > 40);
            shot("v08-edit-" + m[0] + "-" + m[2]);
            shell("input keyevent KEYCODE_BACK"); SystemClock.sleep(400); shell("input keyevent KEYCODE_BACK"); SystemClock.sleep(400);
        }
    }
    private static void inside() {
        int h = ctx.getResources().getDisplayMetrics().heightPixels;
        Rect r = new Rect(), t = new Rect();
        text("fill_add").getBoundsInScreen(r);
        text("المحفوظات").getBoundsInScreen(t);
        android.graphics.Point p = new android.graphics.Point();
        ((android.view.WindowManager) ctx.getSystemService(android.content.Context.WINDOW_SERVICE)).getDefaultDisplay().getRealSize(p);
        assertTrue("الزر داخل الشاشة " + r + " " + p, r.bottom <= p.y && r.top > p.y * 0.6f);
        assertTrue("العنوان فوق " + t, t.top >= 0 && t.bottom < p.y * 0.25f);
    }

    /** الباب من تبويب «الأزرار». */
    @Test(timeout = 120000) public void c02_openFromButtonsTab() {
        ctx.startActivity(new Intent(ctx, ly.emad.roam.MainActivity.class).putExtra(ly.emad.idara.Tabs.EXTRA, ly.emad.idara.Tabs.BUTTONS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        assertTrue(dump(), see("open_vault", 12000));
        SystemClock.sleep(800);
        shot("v09-buttons");
        tap(text("open_vault"));
        assertTrue(dump(), see("أرقام هاتفك وكلمات مرورك، مشفّرة في هذا الهاتف فقط", 6000));
    }

    /** تطبيقان مربوطان بكلمتين: كل واحد يرى كلمته وحدها. وخدمة إيقاف: لا شيء. */
    @Test(timeout = 200000) public void c03_onlyItsOwnPassword() {
        secret("حسابي", P1, BANK);
        secret("تطبيق آخر", "Other#1", ME);
        bank("std");
        tapField(BANK, 1);
        assertTrue(see("حسابي", 9000));
        assertNull("كلمة تطبيق آخر", text("تطبيق آخر"));
        shell("settings put secure autofill_service null");
        bank("std");
        tapField(BANK, 1);
        SystemClock.sleep(2500);
        assertNull(text("حسابي"));
    }

    @Test(timeout = 120000) public void c04_neverAskAndDuplicates() throws Exception {
        assertTrue(FillService.store(ctx, BANK, "", N1, P1));
        assertTrue(FillService.store(ctx, BANK, "", "+218910000001", P1));
        assertEquals(1, Vault.get(ctx).secrets.size());
        assertEquals(1, Vault.get(ctx).phones.size());
        Vault.get(ctx).startOver();
        ctx.sendBroadcast(new Intent(ctx, FillService.NeverReceiver.class).putExtra("pkg", BANK));
        assertTrue(until(() -> Vault.get(ctx).never.contains(BANK), 5000));
        ClipboardManager cm = ctx.getSystemService(ClipboardManager.class);
        assertFalse(cm.hasPrimaryClip() && String.valueOf(cm.getPrimaryClip()).contains(P1));
    }
}
