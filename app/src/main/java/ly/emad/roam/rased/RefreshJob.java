package ly.emad.roam.rased;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** كان يحدّث في الخلفية؛ توا يلغي بس أي تحديث قديم محفوظ. */
public class RefreshJob extends JobService {
    static final int ID = 7301;

    /**
     * التحديث التلقائي انشال (عماد يبي حارس يطلب الأكواد لما يضغط ↻ بس): هذا يلغي أي تحديث في الخلفية
     * كان محفوظ من نسخة قبل، بعد التحديث ولا بعد إعادة تشغيل الجوال.
     */
    static void schedule(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js != null) js.cancel(ID);
    }

    @Override public boolean onStartJob(JobParameters params) {
        // لو تحديث قديم اشتغل قبل ما يتلغى: ما نطلبوش شي ونلغوه
        schedule(this);
        return false;
    }

    @Override public boolean onStopJob(JobParameters params) { return true; }
}
