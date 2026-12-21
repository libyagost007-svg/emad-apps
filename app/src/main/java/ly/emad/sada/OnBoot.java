package ly.emad.sada;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** يعيد تشغيل خدمة المراقبة بعد إقلاع الجهاز. */
public class OnBoot extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            try { MicService.start(context); } catch (Exception ignore) {}
        }
    }
}
