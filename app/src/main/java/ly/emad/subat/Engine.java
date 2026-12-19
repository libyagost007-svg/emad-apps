package ly.emad.subat;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** قائمة التطبيقات وحالتها وتنفيذ التجميد والسكون وقراءة الاستهلاك. */
final class Engine {
    private Engine() { }

    static final class App {
        String pkg, label;
        Drawable icon;
        int uid;
        boolean frozen, slept, selected;
        double mah = -1;
    }

    static final class Usage {
        Map<Integer, Double> byUid;
        double total, capacity;
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("subat", Context.MODE_PRIVATE); }

    static Set<String> selected(Context c) { return new HashSet<>(prefs(c).getStringSet("sel", new HashSet<>())); }
    static Set<String> slept(Context c) { return new HashSet<>(prefs(c).getStringSet("slept", new HashSet<>())); }
    static boolean freezeMode(Context c) { return prefs(c).getBoolean("freeze", true); }

    static void setSelected(Context c, Set<String> s) { prefs(c).edit().putStringSet("sel", new HashSet<>(s)).apply(); }
    static void setFreezeMode(Context c, boolean f) { prefs(c).edit().putBoolean("freeze", f).apply(); }
    private static void setSlept(Context c, Set<String> s) { prefs(c).edit().putStringSet("slept", new HashSet<>(s)).apply(); }

    /** واجهة الشاشة الرئيسية ولوحة المفاتيح الحاليتان لا تُعرضان أبدًا حتى لا يتعطل الجهاز. */
    private static Set<String> protectedNow(Context c) {
        Set<String> s = new HashSet<>();
        PackageManager pm = c.getPackageManager();
        try {
            ResolveInfo home = pm.resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0);
            if (home != null && home.activityInfo != null) s.add(home.activityInfo.packageName);
        } catch (RuntimeException ignored) { }
        try {
            String ime = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
            if (ime != null && ime.contains("/")) s.add(ime.substring(0, ime.indexOf('/')));
        } catch (RuntimeException ignored) { }
        return s;
    }

    static List<App> apps(Context c) {
        PackageManager pm = c.getPackageManager();
        Set<String> sel = selected(c), sl = slept(c), prot = protectedNow(c);
        int flags = PackageManager.MATCH_DISABLED_COMPONENTS | PackageManager.MATCH_DISABLED_UNTIL_USED_COMPONENTS;
        List<App> out = new ArrayList<>();
        for (ApplicationInfo ai : pm.getInstalledApplications(flags)) {
            if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0) continue;
            if (!Cmds.safe(ai.packageName) || prot.contains(ai.packageName)) continue;
            App a = new App();
            a.pkg = ai.packageName;
            a.uid = ai.uid;
            try { a.label = String.valueOf(pm.getApplicationLabel(ai)); } catch (RuntimeException e) { a.label = a.pkg; }
            try { a.icon = pm.getApplicationIcon(ai); } catch (RuntimeException e) { a.icon = null; }
            int st;
            try { st = pm.getApplicationEnabledSetting(a.pkg); } catch (RuntimeException e) { st = 0; }
            a.frozen = !ai.enabled || st == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
                    || st == PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
            a.slept = !a.frozen && sl.contains(a.pkg);
            a.selected = sel.contains(a.pkg);
            out.add(a);
        }
        return out;
    }

    /** الاستهلاك منذ آخر شحن كامل، من إحصائيات البطارية في النظام. */
    static Usage usage(Context c) throws Exception {
        final BatteryParser p = new BatteryParser();
        Shell.stream(c, "dumpsys batterystats", p::feed);
        if (p.byUid.isEmpty()) Shell.stream(c, "dumpsys batterystats --checkin", p::feed);
        Usage u = new Usage();
        u.byUid = p.byUid;
        u.total = p.total();
        u.capacity = p.capacity;
        return u;
    }

    /** on=true: تجميد/تنويم. on=false: فك/إيقاظ. يرجع عدد الحزم التي نُفّذ عليها الأمر. */
    static int apply(Context c, Collection<String> pkgs, boolean on) throws Exception {
        boolean fm = freezeMode(c);
        List<String> ok = new ArrayList<>();
        for (String p : pkgs) if (Cmds.safe(p)) ok.add(p);
        if (ok.isEmpty()) return 0;
        Set<String> sl = slept(c);
        if (on) {
            Shell.run(c, Cmds.batch(ok, fm, true));
            if (fm) sl.removeAll(ok); else sl.addAll(ok);
        } else {
            // الإيقاظ يفك الحالتين معًا حتى لا يبقى تطبيق عالقًا
            Shell.run(c, Cmds.batch(ok, true, false) + "; " + Cmds.batch(ok, false, false));
            sl.removeAll(ok);
        }
        setSlept(c, sl);
        return ok.size();
    }

    /** يفك التطبيق إن كان مجمّدًا ثم يفتحه. */
    static void open(Context c, String pkg) throws Exception {
        apply(c, java.util.Collections.singletonList(pkg), false);
        Intent i = c.getPackageManager().getLaunchIntentForPackage(pkg);
        if (i != null) c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
