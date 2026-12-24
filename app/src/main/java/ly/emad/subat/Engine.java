package ly.emad.subat;

import ly.emad.roam.R;
import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.PowerManager;
import android.os.Process;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * قائمة التطبيقات وحالتها، والتنويم (فرض إيقاف عبر الموصّل)، وقراءة النشاط من سجل الاستخدام.
 * من 2.0: بلا ADB ولا تصحيح لاسلكي ولا Shizuku.
 */
public final class Engine {
    private Engine() { }

    static final class App {
        String pkg, label;
        Drawable icon;
        int uid;
        /** معطّل من نسخة قديمة (تجميد كامل عبر التصحيح اللاسلكي). */
        boolean frozen;
        /** نوّمناه بفرض إيقاف ولم يُفتح من بعدها. */
        boolean slept;
        boolean selected;
        /** وقت العمل في الخلفية آخر 24 ساعة (مللي ثانية)، -1 = بلا إذن سجل الاستخدام. */
        long bg = -1;
        long bgOff;
        int startsOff;
        /** «إدارة» 1.1: كلفة الشغل الفعلي في الخلفية آخر 24 ساعة (mAh تقريبي: تصحيات ونت)؛ الخدمة النايمة صفر. */
        double busy;
        long[] bgBytes;
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("subat", Context.MODE_PRIVATE); }

    static Set<String> selected(Context c) { return new HashSet<>(prefs(c).getStringSet("sel", new HashSet<>())); }

    // ───── الاستثناءات والإعدادات ─────
    static Set<String> never(Context c) { return new HashSet<>(prefs(c).getStringSet("never", new HashSet<>())); }
    static void setNever(Context c, Set<String> s) { prefs(c).edit().putStringSet("never", new HashSet<>(s)).apply(); }
    static boolean flag(Context c, String k, boolean d) { return prefs(c).getBoolean(k, d); }
    static int num(Context c, String k, int d) { return prefs(c).getInt(k, d); }
    static void setFlag(Context c, String k, boolean v) { prefs(c).edit().putBoolean(k, v).apply(); }
    static void setNum(Context c, String k, int v) { prefs(c).edit().putInt(k, v).apply(); }

    static final String LOCK = "lock_after", DRAIN = "drain_on", DRAIN_MIN = "drain_min",
            REPORT = "report_on", REPORT_HOUR = "report_hour";

    static void setSelected(Context c, Set<String> s) { prefs(c).edit().putStringSet("sel", new HashSet<>(s)).apply(); }

    // ───── وقت التنويم لكل تطبيق: «نائم» ما دام لم يشتغل بعده ─────
    private static Map<String, Long> stoppedAt(Context c) {
        Map<String, Long> m = new HashMap<>();
        for (String e : prefs(c).getStringSet("stoppedAt", new HashSet<>())) {
            int i = e.lastIndexOf('=');
            if (i <= 0) continue;
            try { m.put(e.substring(0, i), Long.parseLong(e.substring(i + 1))); } catch (NumberFormatException ignored) { }
        }
        return m;
    }

    private static void saveStopped(Context c, Map<String, Long> m) {
        Set<String> s = new HashSet<>();
        for (Map.Entry<String, Long> e : m.entrySet()) s.add(e.getKey() + "=" + e.getValue());
        prefs(c).edit().putStringSet("stoppedAt", s).apply();
    }

    // ───── الأذونات ─────
    static boolean ready() { return Hand.on(); }

    static boolean usageAccess(Context c) {
        try {
            AppOpsManager ao = c.getSystemService(AppOpsManager.class);
            return ao.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName())
                    == AppOpsManager.MODE_ALLOWED;
        } catch (Throwable t) { return false; }
    }

    static boolean screenOn(Context c) {
        PowerManager pm = c.getSystemService(PowerManager.class);
        return pm == null || pm.isInteractive();
    }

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

    static volatile String diag = "لم تبدأ بعد";

    static final long DAY = 24 * 3_600_000L;

    /** التطبيقات المثبتة مع حالتها ونشاطها آخر 24 ساعة. */
    static List<App> apps(Context c) {
        PackageManager pm = c.getPackageManager();
        Set<String> sel = selected(c), prot = protectedNow(c);
        int flags = PackageManager.MATCH_DISABLED_COMPONENTS | PackageManager.MATCH_DISABLED_UNTIL_USED_COMPONENTS;
        List<ApplicationInfo> infos = new ArrayList<>();
        try {
            for (ApplicationInfo ai : pm.getInstalledApplications(flags))
                if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) == 0) infos.add(ai);
        } catch (Throwable t) { diag = "تعذر جلب القائمة: " + t; }

        long now = System.currentTimeMillis();
        Map<String, Long> st = stoppedAt(c);
        long from = now - DAY;
        for (long v : st.values()) from = Math.min(from, v);
        from = Math.max(from, now - 3 * DAY);
        Meter.Result day = null, since = null;
        Map<String, long[]> dayBytes = new java.util.HashMap<>();
        boolean ua = usageAccess(c);
        if (ua) {
            List<Meter.Ev> evs = events(c, from - 3 * 3_600_000L, now);
            day = Meter.compute(evs, now - DAY, now, screenOn(c));
            dayBytes = Radio.bgBytesByApp(c, now - DAY, now);
            since = Meter.compute(evs, from, now, screenOn(c));
        }
        // من نوّمناه ثم اشتغل (فتحته أو شغّله غيره) يرجع نشط
        boolean changed = false;
        for (String p : new ArrayList<>(st.keySet())) {
            Long at = st.get(p);
            if (since != null && at != null && since.get(p).lastUsed > at + 1500) { st.remove(p); changed = true; }
        }
        if (changed) saveStopped(c, st);

        List<App> out = new ArrayList<>();
        int frozen = 0;
        for (ApplicationInfo ai : infos) {
            String pkg = ai.packageName;
            if (!Cmds.safe(pkg) || prot.contains(pkg)) continue;
            App a = new App();
            a.pkg = pkg;
            a.uid = ai.uid;
            a.label = pkg;
            try { a.label = String.valueOf(pm.getApplicationLabel(ai)); } catch (Throwable ignored) { }
            try { a.icon = pm.getApplicationIcon(ai); } catch (Throwable ignored) { }
            if (a.icon == null) a.icon = c.getDrawable(R.drawable.subat_app);
            int es;
            try { es = pm.getApplicationEnabledSetting(pkg); } catch (Throwable t) { es = 0; }
            a.frozen = !ai.enabled || es == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
                    || es == PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
            if (a.frozen) frozen++;
            a.slept = !a.frozen && st.containsKey(pkg);
            a.selected = sel.contains(pkg);
            if (day != null) {
                Meter.Stat s = day.get(pkg);
                a.bg = s.bgMs();
                a.bgOff = s.bgOffMs;
                a.startsOff = s.startsOff;
                a.bgBytes = dayBytes.get(pkg);
                a.busy = Drain.bgCost(s, a.bgBytes);
            }
            out.add(a);
        }
        diag = "التطبيقات: " + out.size() + " · مجمّدة من نسخة قديمة: " + frozen
                + " · سجل الاستخدام: " + (ua ? "مسموح" : "غير مسموح") + " · الموصّل: " + (ready() ? "مفعّل" : "غير مفعّل");
        return out;
    }

    /** أحداث الاستخدام من أندرويد، مع أحداث الشاشة التي سجّلها سُبات بنفسه. */
    static List<Meter.Ev> events(Context c, long t0, long t1) {
        List<Meter.Ev> l = new ArrayList<>();
        try {
            UsageStatsManager um = c.getSystemService(UsageStatsManager.class);
            UsageEvents ue = um.queryEvents(t0, t1);
            UsageEvents.Event e = new UsageEvents.Event();
            while (ue.hasNextEvent()) {
                ue.getNextEvent(e);
                int ty = e.getEventType();
                if (ty == Meter.RESUMED || ty == Meter.PAUSED || ty == Meter.STOPPED || ty == Meter.FGS_START
                        || ty == Meter.FGS_STOP || ty == Meter.SCREEN_ON || ty == Meter.SCREEN_OFF)
                    l.add(new Meter.Ev(e.getTimeStamp(), ty, e.getPackageName(), e.getClassName()));
            }
        } catch (Throwable ignored) { }
        boolean hasScreen = false;
        for (Meter.Ev x : l) if (x.type == Meter.SCREEN_ON || x.type == Meter.SCREEN_OFF) { hasScreen = true; break; }
        if (!hasScreen) l.addAll(MonitorService.screenLog(c, t0, t1));
        l.sort((a, b) -> Long.compare(a.t, b.t));
        return l;
    }

    /** النشاط في فترة. null إن لم يُسمح بسجل الاستخدام. */
    static Meter.Result usage(Context c, long t0, long t1) {
        if (!usageAccess(c)) return null;
        return Meter.compute(events(c, t0 - 3 * 3_600_000L, t1), t0, t1, screenOn(c));
    }

    static Map<String, App> byPkg(Context c) {
        Map<String, App> m = new HashMap<>();
        try { for (App a : apps(c)) m.put(a.pkg, a); } catch (Throwable ignored) { }
        return m;
    }

    private static String label(Context c, String pkg) {
        try {
            PackageManager pm = c.getPackageManager();
            return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS)));
        } catch (Throwable t) { return pkg; }
    }

    /**
     * on=true: تنويم (فرض إيقاف عبر الموصّل). on=false: إيقاظ — يمسح علامة النوم، ويحاول تمكين المعطّل من نسخة قديمة.
     * يُستدعى من خيط خلفي. lock: يقفل الشاشة بعد الانتهاء. back: يرجع لسُبات بعدها.
     */
    static Hand.Out apply(Context c, Collection<String> pkgs, boolean on, boolean lock, boolean back) {
        // «إدارة»: اخترت إن سُبات القديم هو اللي ينوّم: إدارة ما تنوّمش (ما يخدموش الاثنين)
        if (ly.emad.idara.Coexist.freezeByOld(c)) {
            Hand.Out x = new Hand.Out();
            x.err = "سُبات القديم هو الذي يتولى التنويم. غيّر ذلك من «الأزرار ← من يعمل»";
            x.failed = pkgs.size();
            return x;
        }
        Set<String> nv = never(c);
        Map<String, Long> st = stoppedAt(c);
        List<String[]> run = new ArrayList<>();
        Hand.trace = "apply " + pkgs.size() + (on ? " تنويم" : " إيقاظ") + " موصّل=" + Hand.on() + " | ";
        PackageManager pm = c.getPackageManager();
        for (String p : pkgs) {
            if (!Cmds.safe(p)) continue;
            if (on && nv.contains(p)) continue;
            if (!on) {
                st.remove(p);
                boolean disabled;
                try {
                    int es = pm.getApplicationEnabledSetting(p);
                    disabled = es == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER || es == PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
                } catch (Throwable t) { disabled = false; }
                if (!disabled) continue;
            }
            run.add(new String[]{p, label(c, p)});
        }
        if (!on) saveStopped(c, st);
        Hand.Out o;
        if (run.isEmpty()) { o = new Hand.Out(); if (lock && on) Hand.lockNow(); return o; }
        o = Hand.runBlocking(run, !on, lock && on, back);
        if (on) {
            long now = System.currentTimeMillis();
            Map<String, Long> st2 = stoppedAt(c);
            for (String p : o.ok) st2.put(p, now);
            saveStopped(c, st2);
        }
        return o;
    }

    /** للاختبارات من حزم ثانية في إدارة: تنويم ويرجع «done/already/failed/err». */
    public static String applyForTest(Context c, List<String> pkgs, boolean on) {
        Hand.Out o = apply(c, pkgs, on, false, false);
        return o.done + "/" + o.already + "/" + o.failed + "/" + o.err;
    }

    /** نص قصير للمستخدم عن نتيجة دفعة. */
    static String say(Hand.Out o, boolean on) {
        if (o == null) return "تعذر التنفيذ";
        int ok = o.done + o.already;
        String s;
        if (on) s = ok == 0 && o.failed == 0 ? "لا يوجد تطبيق للتنويم" : "تم تنويم " + ok + " تطبيق";
        else s = o.done == 0 && o.failed == 0 ? "تم الإيقاظ" : "تم تمكين " + o.done + " تطبيق";
        if (o.failed > 0) s += " · تعذر " + o.failed + (o.err != null ? ": " + o.err : "");
        else if (ok == 0 && o.err != null) s = o.err;
        return s;
    }
}
