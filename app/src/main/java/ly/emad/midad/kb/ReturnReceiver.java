package ly.emad.midad.kb;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** BOOT_COMPLETED / MY_PACKAGE_REPLACED: reminds to pick مِداد again if it stopped being the default. Owner: kb. */
public final class ReturnReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) { BankSwitch.checkDefault(c); }
}
