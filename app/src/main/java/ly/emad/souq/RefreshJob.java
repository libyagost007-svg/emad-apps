package ly.emad.souq;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** يفحص السعر في الخلفية كل مدة يختارها عماد (أقل شي 15 دقيقة، حسب أندرويد). */
public class RefreshJob extends JobService {
    static final int ID = 7101;

    static void schedule(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js == null) return;
        long ms = Math.max(15, Store.interval(c)) * 60_000L;
        JobInfo cur = js.getPendingJob(ID);
        if (cur != null && cur.getIntervalMillis() == ms) return;
        js.schedule(new JobInfo.Builder(ID, new ComponentName(c, RefreshJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(ms, Math.min(ms / 3, 10 * 60_000L))
                .setPersisted(true)
                .build());
    }

    @Override public boolean onStartJob(JobParameters params) {
        new Thread(() -> {
            try { Refresh.fetchAll(this); } catch (Throwable t) { android.util.Log.w(Refresh.TAG, "job", t); }
            jobFinished(params, false);
        }, "souq-refresh").start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) { return true; }
}
