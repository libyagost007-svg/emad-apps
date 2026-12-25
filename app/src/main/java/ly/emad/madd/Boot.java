package ly.emad.madd;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** بعد تشغيل الهاتف أو تحديث التطبيق تعود الستارة إن كانت مشغلة. */
public class Boot extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if ((Intent.ACTION_BOOT_COMPLETED.equals(a) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) && P.on(c)) Keeper.sync(c);
    }
}
