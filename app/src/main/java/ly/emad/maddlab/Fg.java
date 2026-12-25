package ly.emad.maddlab;
import android.app.*; import android.content.*; import android.os.*;
public class Fg extends Service {
    @Override public IBinder onBind(Intent i) { return null; }
    @Override public int onStartCommand(Intent i, int f, int id) {
        try { getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("c", "c", 2));
            startForeground(1, new Notification.Builder(this, "c").setSmallIcon(android.R.drawable.ic_menu_add).setContentTitle("lab").build());
            if (Host.fg == null) Host.fg = new Host(this, false); L.i("FG up"); } catch (RuntimeException e) { L.i("FG failed " + e); }
        return START_STICKY;
    }
    @Override public void onDestroy() { if (Host.fg != null) Host.fg.off(); Host.fg = null; L.i("FG down"); }
}
