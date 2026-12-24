package ly.emad.subat;

import ly.emad.roam.R;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.os.IBinder;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * خدمة المراقبة الخفيفة (بلا ADB): تصحى عند إطفاء الشاشة وفتحها وعند منبّهاتها فقط.
 * - تسجّل وقت إطفاء الشاشة وفتحها (احتياطًا لو سجل أندرويد ما فيه أحداث الشاشة).
 * - كاشف المستنزف كل 30 دقيقة والشاشة مطفأة: من اشتغل في الخلفية أكثر من الحد.
 * - تقرير الصباح.
 * التنويم نفسه يصير بالموصّل والشاشة مفتوحة (من زر الإشعار أو الاختصار)، لأن إمكانية الوصول ما تقدرش تخدم والشاشة مطفأة.
 */
public class MonitorService extends Service {
    public static final String ACT_DRAIN = "drain", ACT_REPORT = "report", ACT_START = "start";
    static final String CH_MON = "monitor", CH_DRAIN = "drain", CH_REPORT = "report";
    static final int ID_MON = 51, ID_REPORT = 52;
    static final long DRAIN_MS = 30 * 60_000L;

    private final ExecutorService work = Executors.newSingleThreadExecutor();

    // «صحة البطارية»: كل تغيّر في البطارية يدخل لحساب الشحنة
    private final BroadcastReceiver battery = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            Intent x = !Intent.ACTION_BATTERY_CHANGED.equals(i.getAction())
                    ? c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)) : i;
            if (!Battery.worth(x)) return;
            work.execute(() -> Battery.onChanged(c, x));
        }
    };

    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) onScreenOff();
            else if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) onScreenOn();
        }
    };

    public static void kick(Context c, String action) {
        // «إدارة»: لو اخترت إن سُبات القديم هو اللي ينوّم، مراقبة إدارة ما تشتغلش (ما يخدموش الاثنين)
        if (ly.emad.idara.Coexist.freezeByOld(c)) return;
        // وما تشتغلش قبل ما تفتح تبويب «التطبيقات» أول مرة
        if (!ly.emad.idara.Coexist.appsUsed(c)) return;
        try { c.startForegroundService(new Intent(c, MonitorService.class).setAction(action)); } catch (Throwable ignored) { }
    }

    @Override public IBinder onBind(Intent i) { return null; }

    public static volatile boolean running;

    @Override public void onCreate() {
        super.onCreate();
        channels(this);
        running = true;
        // «إدارة»: إشعار واحد مشترك مع مراقبة التغطية
        startForeground(ly.emad.idara.Fg.ID, ly.emad.idara.Fg.notif(this), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        ly.emad.idara.Fg.refresh(this);
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(screen, f);
        scheduleReport();
        Radio.start(this);
        Precise.cleanup(this);
        IntentFilter bf = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        bf.addAction(Intent.ACTION_POWER_DISCONNECTED);
        bf.addAction(Intent.ACTION_POWER_CONNECTED);
        Intent sticky = registerReceiver(battery, bf);
        Battery.resetGate();
        if (sticky != null && Battery.worth(sticky)) work.execute(() -> Battery.onChanged(this, sticky));
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        String a = i == null ? null : i.getAction();
        if (ACT_DRAIN.equals(a)) work.execute(this::drainCheck);
        else if (ACT_REPORT.equals(a)) work.execute(this::report);
        else if (ACT_START.equals(a)) scheduleReport();
        return START_STICKY;
    }

    @Override public void onDestroy() {
        running = false;
        Radio.flush(this);
        ly.emad.idara.Fg.refresh(this);
        try { unregisterReceiver(screen); } catch (Throwable ignored) { }
        try { unregisterReceiver(battery); } catch (Throwable ignored) { }
        work.shutdownNow();
        super.onDestroy();
    }

    // ───────────── سجل الشاشة ─────────────
    static SharedPreferences log(Context c) { return c.getSharedPreferences("screen", Context.MODE_PRIVATE); }

    private void record(boolean on) {
        long now = System.currentTimeMillis();
        String s = log(this).getString("log", "");
        StringBuilder b = new StringBuilder();
        for (String e : s.split(";")) {
            int k = e.indexOf(':');
            if (k <= 0) continue;
            try { if (now - Long.parseLong(e.substring(0, k)) < 3 * Engine.DAY) b.append(e).append(';'); }
            catch (NumberFormatException ignored) { }
        }
        b.append(now).append(':').append(on ? 1 : 0);
        SharedPreferences.Editor ed = log(this).edit().putString("log", b.toString());
        if (!on) ed.putLong("offAt", now);
        ed.apply();
    }

    static List<Meter.Ev> screenLog(Context c, long t0, long t1) {
        List<Meter.Ev> l = new ArrayList<>();
        for (String e : log(c).getString("log", "").split(";")) {
            int k = e.indexOf(':');
            if (k <= 0) continue;
            try {
                long t = Long.parseLong(e.substring(0, k));
                if (t >= t0 && t <= t1) l.add(new Meter.Ev(t, "1".equals(e.substring(k + 1)) ? Meter.SCREEN_ON : Meter.SCREEN_OFF, "android", null));
            } catch (NumberFormatException ignored) { }
        }
        return l;
    }

    private void onScreenOff() {
        record(false);
        log(this).edit().putStringSet("notified", new java.util.HashSet<>()).apply();
        if (Engine.flag(this, Engine.DRAIN, true)) alarm(ACT_DRAIN, DRAIN_MS);
    }

    private void onScreenOn() {
        record(true);
        cancel(ACT_DRAIN);
    }

    // ───────────── كاشف المستنزف ─────────────
    private void drainCheck() {
        if (Engine.screenOn(this) || !Engine.flag(this, Engine.DRAIN, true)) return;
        alarm(ACT_DRAIN, DRAIN_MS);
        long offAt = log(this).getLong("offAt", 0), now = System.currentTimeMillis();
        if (offAt <= 0 || now - offAt < 10 * 60_000L) return;
        Meter.Result r = Engine.usage(this, offAt, now);
        if (r == null) return;
        long limit = Engine.num(this, Engine.DRAIN_MIN, 15) * 60_000L;
        Map<String, Engine.App> apps = Engine.byPkg(this);
        Set<String> nv = Engine.never(this);
        Set<String> done = new java.util.HashSet<>(log(this).getStringSet("notified", new java.util.HashSet<>()));
        // «إدارة» 1.1: الترتيب بالشغل الفعلي (تصحيات ونت في الخلفية)، مش بطول بقاء الخدمة: الخدمة النايمة ما تنبّهش
        Map<String, long[]> nb = Radio.bgBytesByApp(this, offAt, now);
        for (String pkg : Drain.busyTop(r.apps, nb, 5, getPackageName())) {
            Meter.Stat s = r.get(pkg);
            // اللي عنده خدمة في الخلفية: لازم كمان تكون قعدت أكثر من الحد اللي اخترته
            if (s.bgOffMs > 0 && s.bgOffMs < limit) continue;
            Engine.App a = apps.get(pkg);
            if (a == null || nv.contains(pkg) || done.contains(pkg)) continue;
            done.add(pkg);
            notifyDrain(a, s, nb.get(pkg), now - offAt);
        }
        log(this).edit().putStringSet("notified", done).apply();
    }

    private void notifyDrain(Engine.App a, Meter.Stat s, long[] bytes, long offMs) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm == null) return;
        int id = 1000 + Math.abs(a.pkg.hashCode() % 5000);
        Intent fr = new Intent(this, Actions.class).setAction(Actions.SLEEP).putExtra("pkg", a.pkg).putExtra("id", id).putExtra("label", a.label);
        Intent ig = new Intent(this, Actions.class).setAction(Actions.DISMISS).putExtra("id", id);
        Notification n = new Notification.Builder(this, CH_DRAIN)
                .setSmallIcon(R.drawable.subat_stat).setColor(Ui.RED)
                .setContentTitle(a.label + " يعمل في الخلفية")
                .setContentText(Drain.busyText(s, bytes) + " في " + MonitorActivity.duration(offMs) + " والشاشة مطفأة")
                .setContentIntent(PendingIntent.getActivity(this, 4, new Intent(this, MonitorActivity.class),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .addAction(new Notification.Action.Builder(null, "نوّمه",
                        PendingIntent.getBroadcast(this, id, fr, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build())
                .addAction(new Notification.Action.Builder(null, "تجاهل",
                        PendingIntent.getBroadcast(this, id + 1, ig, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build())
                .setAutoCancel(true).build();
        nm.notify(id, n);
    }

    // ───────────── تقرير الصباح ─────────────
    private void scheduleReport() {
        if (!Engine.flag(this, Engine.REPORT, true)) { cancel(ACT_REPORT); return; }
        int h = Engine.num(this, Engine.REPORT_HOUR, 7);
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, h);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        if (cal.getTimeInMillis() <= System.currentTimeMillis() + 60_000) cal.add(Calendar.DAY_OF_YEAR, 1);
        AlarmManager am = getSystemService(AlarmManager.class);
        if (am != null) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(), pi(ACT_REPORT));
    }

    private void report() {
        scheduleReport();
        if (!Engine.flag(this, Engine.REPORT, true)) return;
        long now = System.currentTimeMillis();
        Meter.Result r = Engine.usage(this, now - 10 * 3_600_000L, now);
        Map<String, Engine.App> apps = Engine.byPkg(this);
        String title, body;
        if (r == null) {
            title = "تقرير الصباح";
            body = "اسمح لسُبات بالوصول لبيانات الاستخدام حتى يقرأ نشاط الليل.";
        } else {
            // «إدارة» 1.1: بالشغل الفعلي في الخلفية (تصحيات ونت)، والخدمة اللي قعدت نايمة ما تتحسبش
            Map<String, long[]> nb = Radio.bgBytesByApp(this, now - 10 * 3_600_000L, now);
            List<String> busy = Drain.busyTop(r.apps, nb, 99, getPackageName());
            StringBuilder top = new StringBuilder();
            for (String p : busy.subList(0, Math.min(3, busy.size()))) {
                Engine.App a = apps.get(p);
                if (top.length() > 0) top.append("\n");
                top.append(a != null ? a.label : p).append(": ").append(Drain.busyText(r.get(p), nb.get(p)));
            }
            int sleeping = 0;
            for (Engine.App a : apps.values()) if (a.slept || a.frozen) sleeping++;
            title = busy.isEmpty() ? "تقرير الصباح: ليلة هادئة، لم يعمل أي تطبيق في الخلفية"
                    : "تقرير الصباح: " + busy.size() + (busy.size() == 1 ? " تطبيق عمل" : " تطبيقات عملت") + " في الخلفية ليلًا";
            body = (top.length() == 0 ? "" : top + "\n") + "نائمة الآن: " + sleeping + " تطبيق";
        }
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) nm.notify(ID_REPORT, new Notification.Builder(this, CH_REPORT)
                .setSmallIcon(R.drawable.subat_stat).setColor(Ui.GOLD2)
                .setContentTitle(title).setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setContentIntent(PendingIntent.getActivity(this, 5, new Intent(this, MonitorActivity.class),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .setAutoCancel(true).build());
    }

    // ───────────── منبّهات ─────────────
    private PendingIntent pi(String action) {
        return PendingIntent.getForegroundService(this, action.hashCode(),
                new Intent(this, MonitorService.class).setAction(action),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private void alarm(String action, long inMs) {
        AlarmManager am = getSystemService(AlarmManager.class);
        if (am != null) am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + inMs, pi(action));
    }

    private void cancel(String action) {
        AlarmManager am = getSystemService(AlarmManager.class);
        if (am != null) am.cancel(pi(action));
    }

    static void channels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return;
        if (nm.getNotificationChannel(CH_MON) == null) {
            NotificationChannel ch = new NotificationChannel(CH_MON, "المراقبة (خفي)", NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        if (nm.getNotificationChannel(CH_DRAIN) == null)
            nm.createNotificationChannel(new NotificationChannel(CH_DRAIN, "كاشف المستنزف", NotificationManager.IMPORTANCE_HIGH));
        if (nm.getNotificationChannel(CH_REPORT) == null)
            nm.createNotificationChannel(new NotificationChannel(CH_REPORT, "تقرير الصباح", NotificationManager.IMPORTANCE_DEFAULT));
    }
}
