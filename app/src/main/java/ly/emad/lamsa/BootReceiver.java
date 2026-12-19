package ly.emad.lamsa;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        Widgets.refreshAll(c);
        WatchService.ensure(c);
    }
}
