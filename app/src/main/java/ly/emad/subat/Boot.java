package ly.emad.subat;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** يعيد تشغيل خدمة المراقبة بعد إعادة تشغيل الجوال أو تحديث سُبات. لا يقبل أي أمر آخر. */
public class Boot extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(a) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) return;
        Precise.cleanup(c.getApplicationContext());
        MonitorService.kick(c.getApplicationContext(), MonitorService.ACT_START);
    }
}
