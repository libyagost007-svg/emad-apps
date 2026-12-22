package ly.emad.cards;

import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.os.SystemClock;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.BySelector;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import java.io.File;
import java.util.regex.Pattern;

/** أدوات مشتركة لاختبارات جسر على المحاكي (بدون أي رسالة أو اتصال حقيقي). */
final class Ui {
    static final String PKG = "ly.emad.cards";
    static final String PERM = "com.android.permissioncontroller";

    static UiDevice dev() { return UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()); }

    static Context ctx() { return InstrumentationRegistry.getInstrumentation().getTargetContext(); }

    /** نصوص التطبيق بلغته هو (عربي افتراضيًا)، مش لغة الجهاز. */
    static String s(int id, Object... a) { return Lang.wrap(ctx()).getString(id, a); }

    /** يقفل لوحة المفاتيح لو مفتوحة (الرجوع يقفلها بس، ما يطلعش من الشاشة). */
    static void hideKeyboard() {
        for (int i = 0; i < 3; i++) {
            sleep(500);
            if (!dev().hasObject(By.pkg(Pattern.compile(".*inputmethod.*")))) return;
            dev().pressBack();
            sleep(700);
        }
    }

    static void launch(boolean skipWelcome) {
        if (skipWelcome) prime();
        Intent i = ctx().getPackageManager().getLaunchIntentForPackage(PKG);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        if (skipWelcome) i.putExtra("skipWelcome", true);
        ctx().startActivity(i);
        dev().wait(Until.hasObject(By.pkg(PKG).depth(0)), 10_000);
        sleep(1500);
    }

    static void sleep(long ms) { SystemClock.sleep(ms); }

    /** زر «تأكيد الشراء» نفسه (عنوان النافذة بنفس النص، فنمسك الزر بمعرّفه). */
    static boolean confirmYes() {
        UiObject2 b = dev().wait(Until.findObject(By.res("android", "button1")), 5000);
        if (b == null) return false;
        b.click();
        sleep(1200);
        return true;
    }

    static UiObject2 res(String id, long ms) { return dev().wait(Until.findObject(By.res(PKG, id)), ms); }

    static UiObject2 text(String t, long ms) { return dev().wait(Until.findObject(By.text(t)), ms); }

    static UiObject2 textHas(String t, long ms) { return dev().wait(Until.findObject(By.textContains(t)), ms); }

    static boolean shown(String id) { return dev().hasObject(By.res(PKG, id)); }

    /** ينزل بالصفحة لين يلقى العنصر، ثم يرجعه. */
    static UiObject2 scrollTo(BySelector sel, int tries) {
        for (int i = 0; i < tries; i++) {
            UiObject2 o = dev().findObject(sel);
            if (o != null) {
                Rect r = o.getVisibleBounds();
                if (r.height() > 8 && r.bottom <= dev().getDisplayHeight()) return o;
            }
            int w = dev().getDisplayWidth(), h = dev().getDisplayHeight();
            // السحب في النص الفوقاني عشان لو لوحة المفاتيح مفتوحة ما نسحبوش عليها
            dev().swipe(w / 2, h * 45 / 100, w / 2, h * 15 / 100, 25);
            sleep(500);
        }
        return dev().findObject(sel);
    }

    static void click(BySelector sel, String what) {
        UiObject2 o = scrollTo(sel, 8);
        if (o == null) throw new AssertionError("ما لقيتش: " + what);
        o.click();
        sleep(900);
    }

    /** يرفض أي نافذة أذونات نظام ظاهرة. يرجع عدد النوافذ المرفوضة. */
    static int denyAllPermissions() {
        int n = 0;
        for (int i = 0; i < 6; i++) {
            UiObject2 deny = dev().wait(Until.findObject(By.res(Pattern.compile(PERM + ":id/permission_deny.*button"))), 4000);
            if (deny == null) break;
            deny.click();
            n++;
            sleep(1200);
        }
        return n;
    }

    static int allowAllPermissions() {
        int n = 0;
        for (int i = 0; i < 6; i++) {
            UiObject2 ok = dev().wait(Until.findObject(By.res(Pattern.compile(PERM + ":id/permission_allow(_foreground_only)?_button"))), 4000);
            if (ok == null) break;
            ok.click();
            n++;
            sleep(1200);
        }
        return n;
    }

    /** نص الفئة بالأرقام اللاتينية أو العربية (حسب لغة الجهاز). */
    static BySelector money(int v) {
        String ar = String.valueOf(v).chars().mapToObj(c -> String.valueOf((char) ('٠' + c - '0'))).reduce("", String::concat);
        return By.text(Pattern.compile("^\\s*(" + v + "|" + ar + ")\\s*د\\.ل\\s*$|^\\s*(LYD\\s*" + v + "|" + v + "\\s*LYD)\\s*$"));
    }

    /** عند الفشل: لقطة + شجرة الواجهة عشان نعرفوا شن كان ظاهر. */
    static void dump(String name) {
        try {
            File dir = new File(ctx().getExternalFilesDir(null), "shots");
            dir.mkdirs();
            dev().takeScreenshot(new File(dir, "FAIL_" + name + ".png"), 0.5f, 70);
            dev().dumpWindowHierarchy(new File(dir, "FAIL_" + name + ".xml"));
        } catch (Exception ignored) { }
    }

    static void shot(String name) {
        File dir = new File(ctx().getExternalFilesDir(null), "shots");
        dir.mkdirs();
        sleep(400);
        dev().takeScreenshot(new File(dir, name + ".png"), 0.5f, 70);
    }

    static boolean appOnTop() {
        return PKG.equals(dev().getCurrentPackageName());
    }

    /** يقفل «جسر آمن وبسيط» لو ظهرت (الزر تحت، لازم ننزل داخل النافذة). */
    static boolean dismissSafety() {
        if (dev().wait(Until.findObject(By.text(s(R.string.safety_title))), 3000) == null) return false;
        UiObject2 ok = scrollTo(By.res(PKG, "safety_ok"), 8);
        if (ok == null) return false;
        ok.click();
        sleep(800);
        return true;
    }

    /** لاختبارات غير «أول فتح»: الأذونات الأولى انطلبت وشاشة الأمان انشافت. */
    static void prime() {
        Store st = new Store(ctx());
        st.markSafetySeen();
        st.setFlag("asked_start");
    }

    static void pickBank(String name) {
        UiObject2 strip = dev().findObject(By.res(PKG, "strip_name"));
        if (strip != null && name.equals(strip.getText())) return;
        if (strip != null) { click(By.res(PKG, "strip_change"), "تغيير المصرف"); }
        click(By.res(PKG, "name").text(name), name);
    }

    /** المصرف ← الشركة ← الفئة ← الرقم السري ← شراء ← تأكيد. */
    static void order(String bank, int op, int value, String pin) {
        pickBank(bank);
        UiObject2 opTile = dev().findObject(By.res(PKG, "name").text(Banks.OPERATORS[op]));
        if (opTile == null) click(By.res(PKG, "shop_banner"), "شراء كروت");
        click(By.res(PKG, "name").text(Banks.OPERATORS[op]), Banks.OPERATORS[op]);
        click(money(value), "فئة " + value);
        typePin(pin);
        hideKeyboard();
        click(By.res(PKG, "buy"), "زر الشراء");
    }

    /** خانات الرقم السري في الشراء: ضغطة على الخانات تفتح لوحة الأرقام، ونكتب بالكيبورد. */
    static void typePin(String pin) {
        UiObject2 p = scrollTo(By.res(PKG, "pin"), 6);
        if (p == null) throw new AssertionError("خانات الرقم السري مش ظاهرة");
        Rect r = p.getVisibleBounds();
        dev().click(r.centerX() + r.width() / 6, r.centerY()); // على الخانات، بعيد عن العين
        sleep(700);
        try { dev().executeShellCommand("input text " + pin); } catch (java.io.IOException ignored) { }
        sleep(700);
    }

    static Store store() { return new Store(ctx()); }
}
