package ly.emad.rasad;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** بعد إعادة تشغيل الجوال أو تحديث التطبيق: يرجع للمراقبة إن كانت مفعّلة. */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (!Store.on(c)) return;
        try { c.startForegroundService(new Intent(c, WatchService.class)); }
        catch (RuntimeException ignored) { }
    }
}
