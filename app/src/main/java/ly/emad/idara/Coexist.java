package ly.emad.idara;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.provider.Settings;
import android.widget.Toast;

/**
 * «إدارة» تتركب جنب حارس التجوال وسُبات ومنظف الأسماء القدام. هني تعرف شن مثبّت منهم، وهل خدمة إمكانية الوصول
 * متاعهم شغالة، ومين اخترت يخدم كل جزء، باش ما يخدموش الاثنين في نفس الوقت (خدمتين، إشعارين، تنبيه مرتين).
 * إدارة ما تقدرش تطفي خدمة تطبيق ثاني: تفتحلك صفحته وانت تطفيها.
 */
public final class Coexist {
    public static final String OLD_ROAM = "ly.emad.roam", OLD_SUBAT = "ly.emad.subat", OLD_NAMES = "ly.emad.munazzif";
    /** مين يخدم الجزء: إدارة، القديم، ولا الاثنين. */
    public static final int IDARA = 0, OLD = 1, BOTH = 2;
    public static final String LINES = "lines", FREEZE = "freeze", NAMES = "names";

    private Coexist() { }

    // للاختبارات فقط: تطبيقات «مثبّتة» وقائمة خدمات مقلّدة، وعدّاد بدل فتح التطبيق القديم
    public static volatile java.util.Set<String> testInstalled;
    public static volatile String testServices;
    public static volatile int testOpens = -1;

    static SharedPreferences p(Context c) { return c.getSharedPreferences("idara", Context.MODE_PRIVATE); }

    public static boolean installed(Context c, String pkg) {
        java.util.Set<String> t = testInstalled;
        if (t != null) return t.contains(pkg);
        try { c.getPackageManager().getPackageInfo(pkg, 0); return true; }
        catch (PackageManager.NameNotFoundException e) { return false; }
        catch (RuntimeException e) { return false; }
    }

    /** خدمة إمكانية الوصول متاع تطبيق ثاني شغالة؟ (القائمة تنقرا من الإعدادات). */
    public static boolean serviceOn(Context c, String pkg) {
        if (testServices != null) return servicesContain(testServices, pkg);
        String s;
        try { s = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES); }
        catch (RuntimeException e) { return false; }
        return servicesContain(s, pkg);
    }

    /** منطق خالص: «pkg/…» موجود في القائمة المفصولة بـ «:». */
    public static boolean servicesContain(String list, String pkg) {
        if (list == null || pkg == null || pkg.isEmpty()) return false;
        for (String x : list.split(":")) if (x.trim().startsWith(pkg + "/")) return true;
        return false;
    }

    public static boolean anyOld(Context c) { return installed(c, OLD_ROAM) || installed(c, OLD_SUBAT) || installed(c, OLD_NAMES); }

    public static int who(Context c, String part) { return p(c).getInt("who_" + part, NAMES.equals(part) ? BOTH : IDARA); }

    public static void setWho(Context c, String part, int w) {
        p(c).edit().putInt("who_" + part, w).apply();
        if (w != OLD) return;
        // القديم هو اللي يخدم: نوقفوا نفس الجزء في إدارة
        if (FREEZE.equals(part)) {
            try { c.stopService(new Intent(c, ly.emad.subat.MonitorService.class)); } catch (RuntimeException ignored) { }
        } else if (LINES.equals(part)) {
            ly.emad.roam.MonitorStore.setEnabled(c, false);
            try { c.stopService(new Intent(c, ly.emad.roam.MonitorService.class)); } catch (RuntimeException ignored) { }
        }
    }

    /** فتحت تبويب «التطبيقات» مرة على الأقل؟ (قبلها مراقبة سُبات ما تشتغلش حتى بعد إعادة التشغيل: بطارية صفر). */
    public static boolean appsUsed(Context c) { return p(c).getBoolean("apps_used", false); }
    public static void markAppsUsed(Context c) { if (!appsUsed(c)) p(c).edit().putBoolean("apps_used", true).apply(); }

    public static boolean asked(Context c) { return p(c).getBoolean("asked", false); }
    public static void setAsked(Context c) { p(c).edit().putBoolean("asked", true).apply(); }

    /** أول فتحة: نسألوا «مين يخدم» بس لو فيه تطبيق قديم مثبّت. */
    public static boolean shouldAsk(Context c) { return !asked(c) && anyOld(c); }

    public static boolean linesByOld(Context c) { return who(c, LINES) == OLD && installed(c, OLD_ROAM); }
    public static boolean freezeByOld(Context c) { return who(c, FREEZE) == OLD && installed(c, OLD_SUBAT); }

    /** تحذير فوق تبويب الخطوط، ولا null. */
    public static String linesWarning(Context c) {
        if (!installed(c, OLD_ROAM)) return null;
        int w = who(c, LINES);
        if (w == OLD) return "حارس التجوال القديم هو اللي يخدم الخطوط. القفل والشبكة هني يفتحولك حارس القديم.";
        if (serviceOn(c, OLD_ROAM)) return w == BOTH
                ? "اخترت الاثنين: خلي ضغطة وحدة في المرة، لا تضغط القفل في الاثنين مع بعض."
                : "إمكانية الوصول في حارس التجوال القديم مازالت شغالة. طفيها باش ما يخدموش الاثنين.";
        return null;
    }

    /** تحذير فوق تبويب التطبيقات، ولا null. */
    public static String freezeWarning(Context c) {
        if (!installed(c, OLD_SUBAT)) return null;
        int w = who(c, FREEZE);
        if (w == OLD) return "سُبات القديم هو اللي ينوّم. التنويم هني يفتحلك سُبات القديم.";
        if (serviceOn(c, OLD_SUBAT)) return w == BOTH
                ? "اخترت الاثنين: التنويم عند إطفاء الشاشة خليه شغال في واحد بس."
                : "«الموصّل» في سُبات القديم مازال شغال. طفيه باش ما يخدموش الاثنين.";
        return null;
    }

    /** يفتح التطبيق القديم (ولا صفحة معلوماته لو ما عندهش واجهة). */
    public static void openOld(Context c, String pkg) {
        if (testOpens >= 0) { testOpens++; return; }
        Intent i = c.getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + pkg));
        try { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (RuntimeException ignored) { }
    }

    public static void openA11y(Context c) {
        try { c.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (RuntimeException ignored) { }
    }

    /** عملية خط طُلبت وانت مختار القديم: نفتحوا حارس القديم بدلها. يرجّع true لو حوّلناها. */
    public static boolean redirectLines(Context c) {
        if (!linesByOld(c)) return false;
        try { Toast.makeText(c, "الخطوط يخدمها حارس التجوال القديم", Toast.LENGTH_SHORT).show(); } catch (RuntimeException ignored) { }
        openOld(c, OLD_ROAM);
        return true;
    }

    /** نص «مين يخدم» القصير لكل جزء. */
    public static String label(int w) { return w == OLD ? "القديم يخدمه" : w == BOTH ? "الاثنين" : "إدارة يخدمه"; }

    public static void finishInto(Activity a) { setAsked(a); a.finish(); }
}
