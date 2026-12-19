package ly.emad.cards;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.net.Uri;

import java.util.List;
import java.util.Locale;

/** تطبيقات المصارف الرسمية: معرّف المتجر إن كان مؤكدًا، وكلمات اسم التطبيق للبحث عنه في الهاتف. */
final class BankApps {

    static final class App {
        final String pkg;        // معرّف Google Play المؤكد، أو null
        final String store;      // اسم التطبيق للبحث في المتجر
        final String[] words;    // كلمات يُتعرّف بها على التطبيق المثبّت
        App(String pkg, String store, String... words) {
            this.pkg = pkg;
            this.store = store;
            this.words = words;
        }
    }

    private BankApps() {}

    static App of(String bankId) {
        switch (bankId) {
            case "jumhouria": return new App("mitt.JamBank", "مصرفي Plus", "مصرفي", "musrefy", "masrafy", "الرائد", "alraeed");
            case "ncb": return new App("mitt.NCBBank", "موبي مال", "موبي مال", "mobimal", "mobi mal");
            case "wahda": return new App("com.wahdabank.future", "مصرف الوحدة", "مصرف الوحدة", "wahda bank");
            case "nab": return new App("mitt.NorthBank", "موبي ناب", "موبي ناب", "mobinab", "mobi nab");
            case "lib": return new App("com.lib.libank", "LiBank Mobile", "libank", "ليبانك", "digital lib");
            case "sahara": return new App(null, "Sahara Mobile", "sahara mobile", "صحارى موبايل");
            case "aman": return new App(null, "Aman Mobile Libya", "aman mobile", "أمان موبايل");
            case "nuran": return new App(null, "Nuran Mobile", "nuran", "النوران");
            case "yaqeen": return new App(null, "Yaqeen Bank", "yaqeen", "اليقين");
            case "bcd": return new App(null, "مصرف التجارة والتنمية", "bcd", "التجارة والتنمية");
            case "seraj": return new App(null, "مصرف السراج الإسلامي", "seraj", "السراج");
            case "waha": return new App(null, "مصرف الواحة", "alwaha", "الواحة");
            default: return null;
        }
    }

    /** اسم الحزمة إن كان التطبيق مثبّتًا، وإلا null. */
    static String installed(Context c, App a) {
        PackageManager pm = c.getPackageManager();
        if (a.pkg != null && pm.getLaunchIntentForPackage(a.pkg) != null) return a.pkg;
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> all = pm.queryIntentActivities(main, 0);
        for (ResolveInfo r : all) {
            String label = String.valueOf(r.loadLabel(pm)).toLowerCase(Locale.ROOT);
            if (label.contains("mail") || label.contains(" hr")) continue;
            for (String w : a.words) {
                if (label.contains(w.toLowerCase(Locale.ROOT))) return r.activityInfo.packageName;
            }
        }
        return null;
    }

    static Drawable icon(Context c, String pkg) {
        try {
            return c.getPackageManager().getApplicationIcon(pkg);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    static String label(Context c, String pkg) {
        try {
            PackageManager pm = c.getPackageManager();
            return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    static Intent storeIntent(App a, boolean web) {
        String q = a.pkg != null ? "details?id=" + a.pkg : "search?c=apps&q=" + Uri.encode(a.store);
        return new Intent(Intent.ACTION_VIEW, Uri.parse(
                (web ? "https://play.google.com/store/apps/" : "market://") + q));
    }
}
