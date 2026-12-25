package ly.emad.madd;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.provider.AlarmClock;
import android.provider.MediaStore;
import java.util.ArrayList;
import java.util.List;

/** تطبيقات الهاتف لاختصارات الستارة وللاستثناءات. */
final class Apps {
    static final class App { final String pkg, name; App(String p, String n) { pkg = p; name = n; } }

    private Apps() { }

    /** الاختصارات المختارة، أو الكاميرا والهاتف والمنبه والحاسبة عند أول استعمال. */
    static List<String> picked(Context c) {
        List<String> r = new ArrayList<>();
        if (P.sp(c).contains("apps")) { for (String s : P.list(c, "apps", "")) if (launch(c, s) != null && r.size() < P.MAX_APPS) r.add(s); return r; }
        for (Intent i : new Intent[]{new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), new Intent(Intent.ACTION_DIAL), new Intent(AlarmClock.ACTION_SHOW_ALARMS), new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALCULATOR)}) {
            ResolveInfo ri = c.getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
            if (ri == null) ri = c.getPackageManager().resolveActivity(i, 0);
            if (ri != null && !"android".equals(ri.activityInfo.packageName) && !r.contains(ri.activityInfo.packageName) && launch(c, ri.activityInfo.packageName) != null) r.add(ri.activityInfo.packageName);
        }
        return r;
    }

    static Intent launch(Context c, String pkg) { try { return c.getPackageManager().getLaunchIntentForPackage(pkg); } catch (RuntimeException e) { return null; } }
    static String name(Context c, String pkg) { try { ApplicationInfo a = c.getPackageManager().getApplicationInfo(pkg, 0); return c.getPackageManager().getApplicationLabel(a).toString(); } catch (PackageManager.NameNotFoundException e) { return pkg; } }
    static Drawable icon(Context c, String pkg) { try { return c.getPackageManager().getApplicationIcon(pkg); } catch (PackageManager.NameNotFoundException e) { return null; } }

    static List<App> all(Context c) {
        List<App> r = new ArrayList<>();
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        for (ResolveInfo i : c.getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0))
            if (!i.activityInfo.packageName.equals(c.getPackageName()) && seen.add(i.activityInfo.packageName)) r.add(new App(i.activityInfo.packageName, String.valueOf(i.loadLabel(c.getPackageManager()))));
        java.text.Collator k = java.text.Collator.getInstance(new java.util.Locale("ar"));
        r.sort((a, b) -> k.compare(a.name, b.name));
        return r;
    }
}
