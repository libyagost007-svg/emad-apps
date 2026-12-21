package ly.emad.subat;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * خدمة المراقبة الخفيفة: تصحى فقط عند إطفاء الشاشة وفتحها وعند منبّهاتها.
 * - تسجّل لقطة إحصائيات عند كل انتقال (مطفأة ↔ مفتوحة) — بعد دقيقتين من الإطفاء حتى لا تُحسب لمحة قصيرة.
 * - تجمّد المختارة بعد مهلة من إطفاء الشاشة (ميزة 1).
 * - تعيد تجميد التطبيق المفتوح مؤقتًا بعد خروجك منه (ميزة 2).
 * - كاشف المستنزف كل 30 دقيقة والشاشة مطفأة (ميزة 6).
 * - تقرير الصباح (ميزة 8).
 */
public class MonitorService extends Service {
    static final String ACT_COMMIT = "commit", ACT_FREEZE = "freeze", ACT_DRAIN = "drain",
            ACT_REPORT = "report", ACT_TEMP = "temp", ACT_START = "start";
    static final String CH_MON = "monitor", CH_DRAIN = "drain", CH_REPORT = "report";
    static final int ID_MON = 51, ID_REPORT = 52;
    static final long COMMIT_MS = 2 * 60_000L, DRAIN_MS = 30 * 60_000L;

    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<String, Long> tempSeen = new HashMap<>();
    private boolean polling;

    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) onScreenOff();
            else if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) onScreenOn();
        }
    };

    /** يشغّل الخدمة (أو يرسل لها أمرًا). */
    static void kick(Context c, String action) {
        try {
            c.startForegroundService(new Intent(c, MonitorService.class).setAction(action));
        } catch (Throwable ignored) { }
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        channels(this);
        Notification n = new Notification.Builder(this, CH_MON)
                .setSmallIcon(R.drawable.ic_stat).setColor(Ui.GOLD2)
                .setContentTitle("سُبات يراقب البطارية")
                .setContentText("يصحى فقط عند إطفاء الشاشة وفتحها")
                .setContentIntent(PendingIntent.getActivity(this, 3, new Intent(this, MonitorActivity.class),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .setOngoing(true).build();
        startForeground(ID_MON, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(screen, f);
        scheduleReport();
        // بداية: لقطة أساس للحالة الحالية
        final boolean off = !isOn();
        work.execute(() -> {
            if (!Tracker.p(this).getBoolean("hasBase", false)) Tracker.rebase(this, Engine.snapshot(this), off);
        });
        if (!off) startTempPoll();
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        String a = i == null ? null : i.getAction();
        if (ACT_COMMIT.equals(a)) work.execute(this::commitOff);
        else if (ACT_FREEZE.equals(a)) work.execute(this::autoFreeze);
        else if (ACT_DRAIN.equals(a)) work.execute(this::drainCheck);
        else if (ACT_REPORT.equals(a)) work.execute(this::report);
        else if (ACT_TEMP.equals(a)) startTempPoll();
        else if (ACT_START.equals(a)) scheduleReport();
        return START_STICKY;
    }

    @Override public void onDestroy() {
        try { unregisterReceiver(screen); } catch (Throwable ignored) { }
        ui.removeCallbacksAndMessages(null);
        work.shutdownNow();
        super.onDestroy();
    }

    private boolean isOn() {
        PowerManager pm = getSystemService(PowerManager.class);
        return pm == null || pm.isInteractive();
    }

    // ───────────── الانتقالات ─────────────
    private void onScreenOff() {
        stopTempPoll();
        alarm(ACT_COMMIT, COMMIT_MS);
        if (Engine.flag(this, Engine.AUTO, false)) {
            int min = Engine.num(this, Engine.AUTO_MIN, 10);
            if (min <= 0) work.execute(this::autoFreeze);
            else alarm(ACT_FREEZE, min * 60_000L);
        }
        // التطبيقات المفتوحة مؤقتًا تعود للتجميد فورًا مع إطفاء الشاشة
        work.execute(() -> refreezeTemps(true));
    }

    private void onScreenOn() {
        cancel(ACT_COMMIT);
        cancel(ACT_FREEZE);
        cancel(ACT_DRAIN);
        startTempPoll();
        work.execute(() -> {
            if (!Tracker.offCommitted(this)) return; // إطفاء قصير: يبقى ضمن فترة الشاشة المفتوحة
            Tracker.close(this, Engine.snapshot(this), false);
            Tracker.setOffCommitted(this, false);
        });
    }

    /** بعد دقيقتين من الإطفاء: تنتهي فترة «المفتوحة» وتبدأ «المطفأة». */
    private void commitOff() {
        if (isOn() || Tracker.offCommitted(this)) return;
        Tracker.close(this, Engine.snapshot(this), true);
        Tracker.setOffCommitted(this, true);
        Tracker.setNotified(this, new java.util.HashSet<>());
        if (Engine.flag(this, Engine.DRAIN, true)) alarm(ACT_DRAIN, DRAIN_MS);
    }

    private void autoFreeze() {
        if (isOn()) return;
        try {
            if (!Shell.ensure(this)) { Tracker.err(this, "التجميد التلقائي: المحرك غير متصل"); return; }
            List<String> pkgs = new ArrayList<>(Engine.selected(this));
            if (!pkgs.isEmpty()) Engine.apply(this, pkgs, true);
        } catch (Throwable t) { Tracker.err(this, "التجميد التلقائي: " + t.getMessage()); }
    }

    // ───────────── كاشف المستنزف ─────────────
    private void drainCheck() {
        if (isOn() || !Engine.flag(this, Engine.DRAIN, true)) return;
        alarm(ACT_DRAIN, DRAIN_MS);
        Map<Integer, Double> base = Tracker.offBase(this);
        if (base == null) return;
        Map<Integer, Double> now = Engine.snapshot(this);
        Map<Integer, Double> d = Ledger.delta(base, now);
        if (d == null) return;
        int limit = Engine.num(this, Engine.DRAIN_MAH, 30);
        Map<Integer, Engine.App> byUid = appsByUid();
        Set<String> nv = Engine.never(this), done = Tracker.notified(this);
        long mins = Math.max(1, (System.currentTimeMillis() - Tracker.baseAt(this)) / 60_000);
        for (Integer uid : Ledger.top(d, 5)) {
            double mah = d.get(uid);
            if (mah < limit) break;
            Engine.App a = byUid.get(uid);
            if (a == null || a.frozen || nv.contains(a.pkg) || done.contains(a.pkg)) continue;
            done.add(a.pkg);
            notifyDrain(a, mah, mins);
        }
        Tracker.setNotified(this, done);
    }

    private void notifyDrain(Engine.App a, double mah, long mins) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm == null) return;
        int id = 1000 + Math.abs(a.pkg.hashCode() % 5000);
        Intent fr = new Intent(this, Actions.class).setAction(Actions.FREEZE).putExtra("pkg", a.pkg).putExtra("id", id).putExtra("label", a.label);
        Intent ig = new Intent(this, Actions.class).setAction(Actions.DISMISS).putExtra("id", id);
        String time = mins >= 60 ? String.format(Locale.US, "%d س %d د", mins / 60, mins % 60) : mins + " د";
        Notification n = new Notification.Builder(this, CH_DRAIN)
                .setSmallIcon(R.drawable.ic_stat).setColor(Ui.RED)
                .setContentTitle(a.label + " يستنزف البطارية")
                .setContentText(String.format(Locale.US, "%.0f mAh والشاشة مطفأة خلال %s", mah, time))
                .setContentIntent(PendingIntent.getActivity(this, 4, new Intent(this, MonitorActivity.class),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .addAction(new Notification.Action.Builder(null, "جمّده",
                        PendingIntent.getBroadcast(this, id, fr, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build())
                .addAction(new Notification.Action.Builder(null, "تجاهل",
                        PendingIntent.getBroadcast(this, id + 1, ig, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build())
                .setAutoCancel(true).build();
        nm.notify(id, n);
    }

    private Map<Integer, Engine.App> appsByUid() {
        Map<Integer, Engine.App> m = new HashMap<>();
        try { for (Engine.App a : Engine.apps(this)) m.put(a.uid, a); } catch (Throwable ignored) { }
        return m;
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
        // نغلق فترة الإطفاء الجارية أولًا حتى يدخل الليل كله في التقرير
        if (Tracker.offCommitted(this)) Tracker.close(this, Engine.snapshot(this), true);
        Map<Integer, Double> rep = Tracker.repOff(this);
        long ms = Tracker.repOffMs(this);
        Map<Integer, Engine.App> byUid = appsByUid();
        StringBuilder top = new StringBuilder();
        for (Integer uid : Ledger.top(rep, 3)) {
            Engine.App a = byUid.get(uid);
            String name = a != null ? a.label : uidName(uid);
            if (top.length() > 0) top.append(" · ");
            top.append(name).append(String.format(Locale.US, " %.0f", rep.get(uid)));
        }
        int frozen = 0;
        for (Engine.App a : byUid.values()) if (a.frozen) frozen++;
        double total = Ledger.sum(rep);
        String title = rep.isEmpty() ? "تقرير الصباح: لا توجد قراءة لليلة" :
                String.format(Locale.US, "تقرير الصباح: %.0f mAh والشاشة مطفأة", total);
        String body = rep.isEmpty()
                ? "لم تُسجَّل فترة إطفاء مقروءة (تأكد من اتصال الواي فاي ليلًا)."
                : String.format(Locale.US, "خلال %d س %d د · الأكثر (mAh): %s\nمجمّدة الآن: %d تطبيق",
                    ms / 3_600_000, (ms / 60_000) % 60, top, frozen);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) nm.notify(ID_REPORT, new Notification.Builder(this, CH_REPORT)
                .setSmallIcon(R.drawable.ic_stat).setColor(Ui.GOLD2)
                .setContentTitle(title).setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setContentIntent(PendingIntent.getActivity(this, 5, new Intent(this, MonitorActivity.class),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .setAutoCancel(true).build());
        Tracker.clearReport(this);
    }

    static String uidName(int uid) {
        if (uid == 1000) return "النظام";
        if (uid < 10000) return "خدمات النظام";
        return "تطبيق " + uid;
    }

    // ───────────── الفتح المؤقت ─────────────
    private final Runnable tempTick = new Runnable() {
        @Override public void run() {
            if (!polling) return;
            work.execute(() -> refreezeTemps(false));
            ui.postDelayed(this, 20_000);
        }
    };

    private void startTempPoll() {
        if (Engine.temp(this).isEmpty() || polling) return;
        polling = true;
        ui.postDelayed(tempTick, 20_000);
    }

    private void stopTempPoll() {
        polling = false;
        ui.removeCallbacks(tempTick);
    }

    private void refreezeTemps(boolean now) {
        Set<String> t = Engine.temp(this);
        if (t.isEmpty()) { ui.post(this::stopTempPoll); return; }
        String fg = now ? null : foreground();
        long limit = Engine.num(this, Engine.TEMP_MIN, 1) * 60_000L, ts = System.currentTimeMillis();
        List<String> back = new ArrayList<>();
        for (String pkg : t) {
            if (!now && pkg.equals(fg)) { tempSeen.put(pkg, ts); continue; }
            Long seen = tempSeen.get(pkg);
            if (seen == null) { seen = ts; tempSeen.put(pkg, ts); }
            // إن لم نعرف التطبيق الظاهر نمهله 5 دقائق
            long wait = fg == null && !now ? Math.max(limit, 5 * 60_000L) : limit;
            if (now || ts - seen >= wait) back.add(pkg);
        }
        if (back.isEmpty()) return;
        try {
            if (Shell.ensure(this)) {
                Engine.apply(this, back, true);
                t.removeAll(back);
                for (String b : back) tempSeen.remove(b);
                Engine.setTemp(this, t);
            }
        } catch (Throwable e) { Tracker.err(this, "إعادة التجميد: " + e.getMessage()); }
        if (t.isEmpty()) ui.post(this::stopTempPoll);
    }

    /** التطبيق الظاهر الآن (يحتاج صلاحية الاستخدام التي يمنحها المحرك). */
    private String foreground() {
        try {
            UsageStatsManager um = getSystemService(UsageStatsManager.class);
            long now = System.currentTimeMillis();
            UsageEvents ev = um.queryEvents(now - 10 * 60_000L, now);
            UsageEvents.Event e = new UsageEvents.Event();
            String last = null;
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e);
                if (e.getEventType() == UsageEvents.Event.ACTIVITY_RESUMED) last = e.getPackageName();
            }
            return last;
        } catch (Throwable t) { return null; }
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
