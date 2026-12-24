package ly.emad.roam;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.app.usage.NetworkStatsManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Handler;
import android.os.HandlerThread;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * «باقتي»: فحص الحدود والتنبيه.
 * البطارية: ما فيش خدمة شغالة ولا متابعة كل دقيقة. لو ما فيش حد محطوط، ما يتجدولش حتى شي.
 * لو فيه حد: مهمة وحدة كل ساعة (والنظام يجمعها مع غيرها)، وكل ربع ساعة بس لما خط يعدّي نسبة التنبيه.
 * ولو المراقبة شغالة (العملية عايشة أصلًا)، أندرويد ينبهنا لما الصرف يوصل العتبة بدل ما نفحصوا.
 */
final class BaqaCheck {
    private BaqaCheck() { }

    static final int JOB_ID = 7301;
    static final String CH = "baqa";

    /** حالة خط واحد (للشاشة وللتنبيه). */
    static final class State {
        int sub; String name;
        long usedDay, limDay, usedMonth, limMonth, usedRoam, limRoam;
        int pct = 80;
        boolean hitDay, hitMonth, hitRoam, snoozed;
        boolean hit() { return !snoozed && (hitDay || hitMonth || hitRoam); }
    }

    static final class Result {
        final Map<Integer, State> states = new HashMap<>();
        boolean nearAny;
        long toNext = Long.MAX_VALUE;   // كم باقي على أقرب عتبة تنبيه (لخط البيانات الحالي)
        int fired;
    }

    /** يحسب حالة الخطوط اللي عندها حد، ويطلق التنبيهات اللي وصلها (مرة وحدة لكل فترة). */
    static Result run(Context c, long now, boolean notify) {
        BaqaStats.markNow(c);
        Result r = new Result();
        Map<Integer, BaqaLogic.Limit> lims = BaqaStore.limits(c);
        if (lims.isEmpty() || !BaqaStats.hasAccess(c)) return r;
        TimeZone tz = TimeZone.getDefault();
        BaqaStats.Source src = BaqaStats.source(c);
        List<BaqaLogic.Mark> marks = BaqaStore.marks(c);
        long ds = BaqaLogic.dayStart(now, tz);
        Map<Integer, Long> today = BaqaStats.perSub(src, marks, ds, now);
        Map<Long, Map<Integer, Long>> months = new HashMap<>();
        Set<String> fired = BaqaStore.fired(c);
        int dataNow = BaqaStats.dataSub();
        for (Map.Entry<Integer, BaqaLogic.Limit> e : lims.entrySet()) {
            int sub = e.getKey(); BaqaLogic.Limit l = e.getValue();
            State s = new State();
            s.sub = sub; s.name = BaqaStore.name(c, sub); s.pct = l.pct;
            s.snoozed = BaqaStore.snoozed(c, sub, now);
            s.usedDay = today.containsKey(sub) ? today.get(sub) : 0;
            s.limDay = l.day > 0 ? l.day + BaqaStore.extra(c, sub, ds) : 0;
            long ms = BaqaLogic.monthStart(now, l.startDay, tz);
            if (!months.containsKey(ms)) months.put(ms, BaqaStats.perSub(src, marks, ms, now));
            Map<Integer, Long> mo = months.get(ms);
            s.usedMonth = mo.containsKey(sub) ? mo.get(sub) : 0;
            s.limMonth = l.month;
            if (l.roamOn && l.roam > 0) { s.limRoam = l.roam; s.usedRoam = BaqaStats.roam(src, marks, sub, ms, now); }
            s.hitDay = s.limDay > 0 && s.usedDay >= s.limDay;
            s.hitMonth = s.limMonth > 0 && s.usedMonth >= s.limMonth;
            s.hitRoam = s.limRoam > 0 && s.usedRoam >= s.limRoam;
            r.states.put(sub, s);
            if (s.snoozed) continue;
            if (BaqaLogic.near(s.usedDay, s.limDay, l.pct) || BaqaLogic.near(s.usedMonth, s.limMonth, l.pct) || BaqaLogic.near(s.usedRoam, s.limRoam, l.pct)) r.nearAny = true;
            if (sub == dataNow) {
                r.toNext = Math.min(r.toNext, toNext(s.usedDay, s.limDay, l.pct));
                r.toNext = Math.min(r.toNext, toNext(s.usedMonth, s.limMonth, l.pct));
            }
            if (!notify) continue;
            r.fired += fire(c, s, BaqaLogic.D, ds, s.usedDay, s.limDay, l.pct, fired);
            r.fired += fire(c, s, BaqaLogic.M, ms, s.usedMonth, s.limMonth, l.pct, fired);
            r.fired += fire(c, s, BaqaLogic.R, ms, s.usedRoam, s.limRoam, l.pct, fired);
        }
        return r;
    }

    static long toNext(long used, long lim, int pct) {
        if (lim <= 0) return Long.MAX_VALUE;
        long warn = lim * pct / 100;
        if (used < warn) return warn - used;
        if (used < lim) return lim - used;
        return Long.MAX_VALUE;
    }

    private static int fire(Context c, State s, int kind, long period, long used, long lim, int pct, Set<String> fired) {
        int n = 0;
        for (int level : BaqaLogic.due(kind, s.sub, period, used, lim, pct, fired)) {
            String key = BaqaLogic.key(kind, s.sub, period, level);
            BaqaStore.addFired(c, key);
            fired.add(key);
            notifyHit(c, s, kind, level, used, lim, key.hashCode());
            n++;
        }
        return n;
    }

    static String kindWord(int kind) {
        return kind == BaqaLogic.D ? "حد اليوم" : kind == BaqaLogic.M ? "حد الشهر" : "حد التجوال";
    }

    /** نص التنبيه (منفصل باش ينختبر). */
    static String text(String name, int kind, int level, long used, long lim) {
        String amount = BaqaLogic.fmt(used) + " من " + BaqaLogic.fmt(lim);
        if (level >= 100) return name + " بلغ " + kindWord(kind) + ": " + amount;
        return name + " بلغ " + level + "% من " + kindWord(kind) + ": " + amount;
    }

    static volatile String lastText;

    private static void notifyHit(Context c, State s, int kind, int level, long used, long lim, int id) {
        String body = text(s.name, kind, level, used, lim);
        lastText = body;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return;
        try {
            nm.createNotificationChannel(new NotificationChannel(CH, "باقتي: حدود البيانات", NotificationManager.IMPORTANCE_DEFAULT));
            Intent open = new Intent(c, MainActivity.class).putExtra("tab", 1).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pi = PendingIntent.getActivity(c, 7301, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification n = new Notification.Builder(c, CH)
                    .setSmallIcon(Icon.createWithResource(c, R.drawable.ic_tile))
                    .setContentTitle("حارس التجوال · باقتي")
                    .setContentText(body)
                    .setStyle(new Notification.BigTextStyle().bigText(body + (level >= 100 ? "\nلم أقطع الإنترنت. افتح التطبيق لتختار الإجراء." : "")))
                    .setColor(0xFFC79A3E)
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .build();
            nm.notify(id, n);
        } catch (RuntimeException ignored) { }
    }

    // ===== الجدولة =====

    /** يجدول الفحص الجاي (أو يلغيه لو ما فيش حدود). */
    static void schedule(Context c, Result r) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js == null) return;
        if (BaqaStore.limits(c).isEmpty()) { js.cancel(JOB_ID); return; }
        long wait = BaqaLogic.nextCheckMs(r != null && r.nearAny);
        try {
            js.schedule(new JobInfo.Builder(JOB_ID, new ComponentName(c, Job.class))
                    .setMinimumLatency(wait)
                    .setPersisted(true)
                    .build());
        } catch (RuntimeException ignored) { }
    }

    /** بعد ما يحفظ الحدود: فحص فوري وجدولة. */
    static void kick(Context c) {
        final Context app = c.getApplicationContext();
        new Thread(() -> { Result r = run(app, System.currentTimeMillis(), true); schedule(app, r); Watch.rearm(app, r); }, "baqa").start();
    }

    public static final class Job extends JobService {
        @Override public boolean onStartJob(JobParameters p) {
            final Context c = getApplicationContext();
            new Thread(() -> {
                Result r = run(c, System.currentTimeMillis(), true);
                schedule(c, r);
                jobFinished(p, false);
            }, "baqa-job").start();
            return true;
        }

        @Override public boolean onStopJob(JobParameters p) { return false; }
    }

    /** لما خط البيانات يتبدّل (من حارس ولا من الإعدادات)، ولما الجوال يشعل: نسجّلوا الخط الجديد. */
    public static final class Receiver extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            BaqaStats.markNow(c);
            if (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) schedule(c, null);
        }
    }

    // ===== تنبيه أندرويد (لما المراقبة شغالة) =====

    /** أندرويد يعيطلنا لما صرف البيانات يزيد بقد العتبة، بدل ما نفحصوا. يعيش بس ما دامت العملية عايشة (خدمة المراقبة). */
    static final class Watch {
        private static NetworkStatsManager.UsageCallback cb;
        private static HandlerThread th;

        static synchronized void start(Context c) {
            if (cb != null) return;
            rearm(c.getApplicationContext(), null);
        }

        static synchronized void stop(Context c) {
            if (cb == null) return;
            try { c.getSystemService(NetworkStatsManager.class).unregisterUsageCallback(cb); } catch (RuntimeException ignored) { }
            cb = null;
        }

        static synchronized void rearm(Context c, Result r) {
            if (MonitorService.self == null) return;
            NetworkStatsManager nsm = c.getSystemService(NetworkStatsManager.class);
            if (cb != null) { try { nsm.unregisterUsageCallback(cb); } catch (RuntimeException ignored) { } cb = null; }
            if (BaqaStore.limits(c).isEmpty() || !BaqaStats.hasAccess(c)) return;
            long th0 = r == null ? 50 * BaqaLogic.MB : r.toNext;
            if (th0 == Long.MAX_VALUE) th0 = 200 * BaqaLogic.MB;
            long thr = Math.max(2 * BaqaLogic.MB, th0);
            if (th == null) { th = new HandlerThread("baqa-watch"); th.start(); }
            final Context app = c;
            cb = new NetworkStatsManager.UsageCallback() {
                @Override public void onThresholdReached(int networkType, String subscriberId) {
                    Result res = run(app, System.currentTimeMillis(), true);
                    schedule(app, res);
                    rearm(app, res);
                }
            };
            try { nsm.registerUsageCallback(BaqaStats.MOBILE, null, thr, cb, new Handler(th.getLooper())); }
            catch (RuntimeException e) { cb = null; }
        }
    }
}
