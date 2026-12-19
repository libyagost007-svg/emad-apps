package ly.emad.miqat;

import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

/** يُستدعى بعد أن يضع النظام الساعة الجديدة على الشاشة الرئيسية. */
public class PinReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        int id = i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return;
        Cfg p = Cfg.load(c, "pending");
        if (p != null) {
            p.save(c, "w" + id);
            Cfg.delete(c, "pending");
        }
        ClockWidget.update(c, AppWidgetManager.getInstance(c), id);
        Toast.makeText(c, "أُضيفت الساعة إلى الشاشة الرئيسية", Toast.LENGTH_SHORT).show();
    }
}
