package ly.emad.roam.rased;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

/** يحدّث رصيد كل الخطوط في الخلفية كل مدة يختارها عماد (0 = يدوي). */
public class RefreshJob extends JobService {
    static final int ID = 7301;

    static void schedule(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js == null) return;
        int min = Store.interval(c);
        if (min <= 0) { js.cancel(ID); return; }
        long ms = Math.max(15, min) * 60_000L;
        JobInfo cur = js.getPendingJob(ID);
        if (cur != null && cur.getIntervalMillis() == ms) return;
        js.schedule(new JobInfo.Builder(ID, new ComponentName(c, RefreshJob.class))
                .setPeriodic(ms, Math.min(ms / 3, 15 * 60_000L))
                .setPersisted(true)
                .build());
    }

    @Override public boolean onStartJob(JobParameters params) {
        new Handler(Looper.getMainLooper()).post(() -> Refresh.all(this, () -> jobFinished(params, false)));
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) { return true; }
}
