package ly.emad.roam.rased;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** يرجّع جدول التحديث بعد إعادة تشغيل الجوال أو تحديث التطبيق. */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) { RefreshJob.schedule(c); }
}
