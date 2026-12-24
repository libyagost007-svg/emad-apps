package ly.emad.subat;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.BatteryManager;
import android.os.Build;
import android.provider.Settings;

import java.util.List;

/** «صحة البطارية» على الجوال: يتابع الشحنات، ويقرأ أرقام النظام لو متاحة. */
final class Battery {
    private Battery() { }

    static final int SOH_PROPERTY = 10; // BatteryManager.BATTERY_PROPERTY_STATE_OF_HEALTH
    static final String CYCLE_EXTRA = "android.os.extra.CYCLE_COUNT";

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("health", Context.MODE_PRIVATE); }

    static int boot(Context c) {
        try { return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, -1); } catch (RuntimeException e) { return -1; }
    }

    static long uah(Context c, Intent i) {
        long v = i == null ? Long.MIN_VALUE : i.getIntExtra("charge_counter", Integer.MIN_VALUE);
        if (v == Integer.MIN_VALUE || v <= 0) {
            try { v = c.getSystemService(BatteryManager.class).getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER); }
            catch (RuntimeException e) { v = Long.MIN_VALUE; }
        }
        return v <= 0 || v == Long.MIN_VALUE ? Long.MIN_VALUE : v;
    }

    private static int gLevel = -1, gPlug = -1;

    /**
     * «إدارة» 1.1: «تغيّر البطارية» يجي كل ما تتغير الحرارة أو الفولت (عشرات المرات في الساعة).
     * والجوال مش على الشاحن ما نحتاجوه إلا لما النسبة أو الشاحن يتغيروا، فالباقي نتجاهلوه بدون كتابة على الذاكرة.
     * على الشاحن كل قراءة تنفع لحساب صحة البطارية، فتعدّي.
     */
    static synchronized boolean worth(int level, boolean plugged) {
        int pl = plugged ? 1 : 0;
        boolean w = plugged || level != gLevel || pl != gPlug;
        gLevel = level; gPlug = pl;
        return w;
    }

    static synchronized void resetGate() { gLevel = -1; gPlug = -1; }

    static boolean worth(Intent i) {
        if (i == null) return false;
        int lv = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), sc = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        if (lv < 0 || sc <= 0) return false;
        return worth(Math.round(lv * 100f / sc), i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0);
    }

    /** من «تغيّر البطارية» في خدمة المراقبة. */
    static synchronized void onChanged(Context c, Intent i) {
        if (i == null) return;
        int lv = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), sc = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        if (lv < 0 || sc <= 0) return;
        int level = Math.round(lv * 100f / sc);
        boolean plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
        int temp = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
        SharedPreferences p = prefs(c);
        SharedPreferences.Editor ed = p.edit().putInt("level", level).putInt("temp", temp);
        int cyc = i.getIntExtra(CYCLE_EXTRA, -1);
        if (cyc >= 0) ed.putInt("cycles", cyc);
        Health.Session s = Health.Session.load(p.getString("session", null));
        if (plugged) {
            s = Health.sample(s, level, uah(c, i), temp, boot(c));
            ed.putString("session", s.save());
        } else if (s != null) {
            finish(c, s, ed);
            ed.remove("session");
        }
        ed.apply();
    }

    /** آخر نتيجة شحنة: نص للواجهة. */
    private static void finish(Context c, Health.Session s, SharedPreferences.Editor ed) {
        double[] f = Health.finish(s, design(c));
        String note;
        switch ((int) f[0]) {
            case Health.OK:
                List<Double> h = Health.add(Health.parseList(prefs(c).getString("history", "")), f[1]);
                ed.putString("history", Health.list(h));
                note = "احتُسبت (" + s.startLevel + "% ← " + s.endLevel + "%)";
                break;
            case Health.SHORT: note = "لم تُحتسب: الفرق أقل من " + Health.MIN_SPAN + "%"; break;
            case Health.HOT: note = "لم تُحتسب: البطارية كانت ساخنة"; break;
            case Health.ODD: note = "لم تُحتسب: القراءة غير طبيعية"; break;
            default: note = "لم تُحتسب: انطفأ الهاتف أثناء الشحن أو لا يوجد عدّاد"; break;
        }
        ed.putString("last_note", note).putLong("last_at", System.currentTimeMillis());
    }

    static boolean statsGranted(Context c) {
        return c.checkSelfPermission(Manifest.permission.BATTERY_STATS) == PackageManager.PERMISSION_GRANTED;
    }

    /** نسبة الصحة من النظام لو يعطيها، وإلا -1. */
    static int systemSoh(Context c) {
        if (Build.VERSION.SDK_INT < 34) return -1;
        try {
            int v = c.getSystemService(BatteryManager.class).getIntProperty(SOH_PROPERTY);
            return Health.validSoh(v) ? v : -1;
        } catch (Throwable t) { return -1; }
    }

    /** السعة الأصلية بالـ mAh: من النظام، ثم من آخر قياس دقيق، ثم من موديل الجوال. */
    static int design(Context c) {
        try {
            Class<?> pp = Class.forName("com.android.internal.os.PowerProfile");
            Object o = pp.getConstructor(Context.class).newInstance(c);
            double v = (double) pp.getMethod("getBatteryCapacity").invoke(o);
            if (v >= 1000 && v <= 20000) return (int) Math.round(v);
        } catch (Throwable ignored) { }
        int saved = Engine.prefs(c).getInt("design_mah", -1);
        if (saved >= 1000) return saved;
        String m = Build.MODEL == null ? "" : Build.MODEL.toUpperCase();
        if (m.startsWith("SM-S938")) return 5000; // جالكسي S25 ألترا
        return -1;
    }

    static final class Reading {
        int pct = -1, cycles = -1, design = -1, temp, sessions;
        double capMah = -1;
        String source = "", note = "";
        long lastAt;
        boolean needsPairing;
    }

    static Reading read(Context c) {
        SharedPreferences p = prefs(c);
        Reading r = new Reading();
        Intent sticky = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (sticky != null) {
            int cyc = sticky.getIntExtra(CYCLE_EXTRA, -1);
            if (cyc >= 0) p.edit().putInt("cycles", cyc).apply();
            r.temp = sticky.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, p.getInt("temp", 0));
        }
        r.cycles = p.getInt("cycles", p.getInt("samsung_cycles", -1));
        r.design = design(c);
        List<Double> h = Health.parseList(p.getString("history", ""));
        r.sessions = h.size();
        r.note = p.getString("last_note", "");
        r.lastAt = p.getLong("last_at", 0);
        int sys = systemSoh(c), sam = p.getInt("samsung_soh", -1);
        if (sys > 0) {
            r.pct = Math.min(100, sys); r.source = "قراءة من البطارية نفسها";
            if (r.design > 0) r.capMah = r.design * sys / 100.0;
        } else if (Health.validSoh(sam)) {
            r.pct = Math.min(100, sam); r.source = "قراءة من سامسونج";
            if (r.design > 0) r.capMah = r.design * sam / 100.0;
        } else if (!h.isEmpty()) {
            r.capMah = Health.median(h);
            r.pct = Health.percent(r.capMah, r.design);
            r.source = "تقدير من آخر " + h.size() + (h.size() == 1 ? " شحنة" : " شحنات");
        }
        r.needsPairing = sys < 0 && !statsGranted(c);
        return r;
    }

    /** فحص عميق (بعد الربط): ياخذ إذن قراءة البطارية مرة، ويقرأ اللي تعطيه سامسونج. */
    static void deep(Context c, Precise.Link link) throws Exception {
        String pkg = c.getPackageName();
        String[] o = Precise.session(c, link, "جارٍ قراءة صحة البطارية…",
                statsGranted(c) ? "true" : "pm grant " + pkg + " android.permission.BATTERY_STATS", "dumpsys battery");
        int[] v = Health.fromDump(o[1]);
        SharedPreferences.Editor ed = prefs(c).edit().putLong("deep_at", System.currentTimeMillis());
        if (v[0] > 0) ed.putInt("samsung_soh", v[0]);
        if (v[1] >= 0) ed.putInt("samsung_cycles", v[1]);
        ed.commit();
    }

    static void reset(Context c) {
        prefs(c).edit().remove("history").remove("session").remove("last_note").remove("last_at").remove("samsung_soh").commit();
    }
}
