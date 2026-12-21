package ly.emad.subat;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

import java.util.Collections;

/** أزرار الإشعارات (جمّده / تجاهل). غير مُصدَّر: لا تستطيع تطبيقات أخرى استدعاءه. */
public class Actions extends BroadcastReceiver {
    static final String FREEZE = "ly.emad.subat.A_FREEZE", DISMISS = "ly.emad.subat.A_DISMISS";

    @Override public void onReceive(Context ctx, Intent i) {
        final Context c = ctx.getApplicationContext();
        String a = i.getAction();
        int id = i.getIntExtra("id", 0);
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm != null && id != 0) nm.cancel(id);
        if (!FREEZE.equals(a)) return;
        final String pkg = i.getStringExtra("pkg"), label = i.getStringExtra("label");
        final PendingResult pr = goAsync();
        new Thread(() -> {
            String msg;
            try {
                if (!Shell.ensure(c)) msg = "المحرك غير متصل — تأكد من الواي فاي";
                else {
                    Engine.apply(c, Collections.singletonList(pkg), true);
                    msg = "تم تجميد " + label;
                }
            } catch (Throwable t) { msg = "تعذر التجميد"; }
            final String m = msg;
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> Toast.makeText(c, m, Toast.LENGTH_SHORT).show());
            pr.finish();
        }).start();
    }
}
