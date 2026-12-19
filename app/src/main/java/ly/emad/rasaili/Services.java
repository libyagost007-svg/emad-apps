package ly.emad.rasaili;

import android.app.Service;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.IBinder;
import android.telephony.TelephonyManager;

/** الخدمات: الرد السريع من شاشة المكالمة، والصيانة اليومية. */
public final class Services {
    private Services() { }

    /** مطلوبة لتطبيق الرسائل الافتراضي: «الرد برسالة» عند رفض مكالمة. */
    public static class HeadlessSend extends Service {
        @Override public int onStartCommand(Intent i, int flags, int startId) {
            if (i != null && TelephonyManager.ACTION_RESPOND_VIA_MESSAGE.equals(i.getAction())) {
                Uri d = i.getData();
                String text = i.getStringExtra(Intent.EXTRA_TEXT);
                if (d != null && text != null && !text.isEmpty()) {
                    String nums = d.getSchemeSpecificPart();
                    int q = nums.indexOf('?');
                    if (q >= 0) nums = nums.substring(0, q);
                    final String all = Uri.decode(nums);
                    Receivers.BG.execute(() -> {
                        for (String n : all.split("[,;]")) if (!n.trim().isEmpty()) Sms.send(this, n.trim(), text, Sims.forAddress(this, n.trim()));
                        stopSelf(startId);
                    });
                    return START_NOT_STICKY;
                }
            }
            stopSelf(startId);
            return START_NOT_STICKY;
        }

        @Override public IBinder onBind(Intent i) { return null; }
    }

    /** مرة في اليوم: تفريغ السلة بعد 30 يوماً، حذف الرموز القديمة، والنسخ الاحتياطي التلقائي. */
    public static class Maint extends JobService {
        static void schedule(Context c) {
            JobScheduler js = c.getSystemService(JobScheduler.class);
            if (js.getPendingJob(77) != null) return;
            js.schedule(new JobInfo.Builder(77, new ComponentName(c, Maint.class))
                    .setPeriodic(24L * 3600 * 1000).setPersisted(true).build());
        }

        @Override public boolean onStartJob(JobParameters p) {
            Receivers.BG.execute(() -> {
                try { run(this); } finally { jobFinished(p, false); }
            });
            return true;
        }

        @Override public boolean onStopJob(JobParameters p) { return true; }

        static void run(Context c) {
            Db.get(c).purgeTrash(System.currentTimeMillis() - 30L * 24 * 3600 * 1000);
            if (Prefs.on(c, Prefs.PURGE_CODES, false) && Sms.isDefault(c)) {
                long cutoff = System.currentTimeMillis() - 24L * 3600 * 1000;
                for (Sms.Msg m : Sms.all(c, true)) {
                    if (m.date < cutoff && Parse.otp(m.body) != null) {
                        try { c.getContentResolver().delete(Uri.withAppendedPath(Sms.ALL, "" + m.id), null, null); } catch (Exception ignored) { }
                    }
                }
            }
            if (Prefs.on(c, Prefs.BACKUP_AUTO, false)) Backup.auto(c);
        }
    }
}
