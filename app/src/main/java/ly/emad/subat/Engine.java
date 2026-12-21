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

    // ───── الاستثناءات والإعدادات ─────
    static Set<String> never(Context c) { return new HashSet<>(prefs(c).getStringSet("never", new HashSet<>())); }
    static void setNever(Context c, Set<String> s) { prefs(c).edit().putStringSet("never", new HashSet<>(s)).apply(); }
    static boolean flag(Context c, String k, boolean d) { return prefs(c).getBoolean(k, d); }
    static int num(Context c, String k, int d) { return prefs(c).getInt(k, d); }
    static void setFlag(Context c, String k, boolean v) { prefs(c).edit().putBoolean(k, v).apply(); }
    static void setNum(Context c, String k, int v) { prefs(c).edit().putInt(k, v).apply(); }

    static final String AUTO = "auto_freeze", AUTO_MIN = "auto_min", TEMP_MIN = "temp_min",
            DRAIN = "drain_on", DRAIN_MAH = "drain_mah", REPORT = "report_on", REPORT_HOUR = "report_hour";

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

    /** سطر تشخيص يظهر في الواجهة حين لا تظهر تطبيقات أو قراءة. */
    static volatile String diagApps = "لم تبدأ بعد", diagUsage = "لم تبدأ بعد";

    static List<App> apps(Context c) {
        PackageManager pm = c.getPackageManager();
        Set<String> sel = selected(c), sl = slept(c), prot = protectedNow(c);
        int flags = PackageManager.MATCH_DISABLED_COMPONENTS | PackageManager.MATCH_DISABLED_UNTIL_USED_COMPONENTS;

        // ١) ما يسمح به أندرويد لسُبات مباشرة
        Map<String, ApplicationInfo> infos = new java.util.HashMap<>();
        String pmErr = "";
        try {
            for (ApplicationInfo ai : pm.getInstalledApplications(flags))
                if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) == 0) infos.put(ai.packageName, ai);
        } catch (Throwable t) { pmErr = " خطأ:" + t.getClass().getSimpleName(); }

        // ٢) القائمة الكاملة من المحرك (يرى كل التطبيقات حتى لو أخفاها أندرويد)
        Map<String, Integer> shellAll = new java.util.LinkedHashMap<>();
        Set<String> shellOff = new HashSet<>();
        String shErr = "";
        if (Shell.ready()) {
            try {
                shellAll = Cmds.pkgList(Shell.run(c, "pm list packages -3 -U"));
                shellOff = Cmds.pkgList(Shell.run(c, "pm list packages -3 -d")).keySet();
            } catch (Throwable t) { shErr = " خطأ:" + t.getMessage(); }
        }

        Set<String> pkgs = new java.util.LinkedHashSet<>(shellAll.keySet());
        pkgs.addAll(infos.keySet());
        List<App> out = new ArrayList<>();
        int hidden = 0;
        for (String pkg : pkgs) {
            if (!Cmds.safe(pkg) || prot.contains(pkg)) continue;
            ApplicationInfo ai = infos.get(pkg);
            if (ai == null) {
                try { ai = pm.getApplicationInfo(pkg, flags); } catch (Throwable t) { ai = null; }
            }
            if (ai == null) hidden++;
            App a = new App();
            a.pkg = pkg;
            Integer su = shellAll.get(pkg);
            a.uid = ai != null ? ai.uid : (su == null ? -1 : su);
            a.label = pkg;
            if (ai != null) {
                try { a.label = String.valueOf(pm.getApplicationLabel(ai)); } catch (Throwable ignored) { }
                try { a.icon = pm.getApplicationIcon(ai); } catch (Throwable ignored) { }
            }
            if (a.icon == null) a.icon = c.getDrawable(R.drawable.ic_app);
            boolean off = shellOff.contains(pkg);
            if (!off && ai != null) {
                int st;
                try { st = pm.getApplicationEnabledSetting(pkg); } catch (Throwable t) { st = 0; }
                off = !ai.enabled || st == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
                        || st == PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
            }
            a.frozen = off;
            a.slept = !a.frozen && sl.contains(pkg);
            a.selected = sel.contains(pkg);
            out.add(a);
        }
        diagApps = "أندرويد:" + infos.size() + pmErr + " · المحرك:" + shellAll.size() + shErr
                + " · مخفية:" + hidden + " · المعروضة:" + out.size();
        return out;
    }

    /** الاستهلاك منذ آخر شحن كامل، من إحصائيات البطارية في النظام. */
    static Usage usage(Context c) throws Exception {
        BatteryParser p = new BatteryParser();
        Shell.stream(c, "dumpsys batterystats", p::feed, 45000);
        String d1 = "نص:" + p.lines + " سطر" + (p.sawSection ? " (وجدت القسم)" : " (بدون القسم)") + " uid:" + p.byUid.size();
        BatteryParser q = p;
        if (p.byUid.isEmpty()) {
            q = new BatteryParser();
            Shell.stream(c, "dumpsys batterystats --checkin", q::feed, 45000);
            d1 += " · checkin:" + q.lines + " سطر uid:" + q.byUid.size();
        }
        diagUsage = d1;
        p = q;
        Usage u = new Usage();
        u.byUid = p.byUid;
        u.total = p.total();
        u.capacity = p.capacity;
        return u;
    }

    /** on=true: تجميد/تنويم. on=false: فك/إيقاظ. يرجع عدد الحزم التي نُفّذ عليها الأمر. */
    static int apply(Context c, Collection<String> pkgs, boolean on) throws Exception {
        boolean fm = freezeMode(c);
        Set<String> nv = never(c);
        List<String> ok = new ArrayList<>();
        // الاستثناءات لا تُجمَّد أبدًا، لكن الإيقاظ يشملها
        for (String p : pkgs) if (Cmds.safe(p) && (!on || !nv.contains(p))) ok.add(p);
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

    /** يفتح تطبيقًا مجمّدًا مؤقتًا: يفكه ويفتحه، وخدمة المراقبة تعيد تجميده بعد خروجك منه. */
    static void openTemp(Context c, String pkg) throws Exception {
        open(c, pkg);
        Set<String> t = new HashSet<>(prefs(c).getStringSet("temp", new HashSet<>()));
        t.add(pkg);
        prefs(c).edit().putStringSet("temp", t).apply();
        MonitorService.kick(c, MonitorService.ACT_TEMP);
    }

    static Set<String> temp(Context c) { return new HashSet<>(prefs(c).getStringSet("temp", new HashSet<>())); }
    static void setTemp(Context c, Set<String> t) { prefs(c).edit().putStringSet("temp", new HashSet<>(t)).apply(); }

    /** لقطة استهلاك كل uid الآن (null عند الفشل). */
    static Map<Integer, Double> snapshot(Context c) {
        try {
            if (!Shell.ensure(c)) { Tracker.err(c, "المحرك غير متصل (واي فاي؟)"); return null; }
            Usage u = usage(c);
            if (u.byUid.isEmpty()) { Tracker.err(c, "لم تُقرأ إحصائيات: " + diagUsage); return null; }
            return u.byUid;
        } catch (Throwable t) {
            Tracker.err(c, "تعذرت القراءة: " + t.getMessage());
            return null;
        }
    }

    /** «مين يصحّي الجوال» منذ آخر شحن كامل. */
    static WakeParser wake(Context c) throws Exception {
        WakeParser p = new WakeParser();
        Shell.stream(c, "dumpsys batterystats --checkin", p::feed, 45000);
        return p;
    }

    /** يفك التطبيق إن كان مجمّدًا ثم يفتحه. */
    static void open(Context c, String pkg) throws Exception {
        apply(c, java.util.Collections.singletonList(pkg), false);
        Intent i = c.getPackageManager().getLaunchIntentForPackage(pkg);
        if (i != null) c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
