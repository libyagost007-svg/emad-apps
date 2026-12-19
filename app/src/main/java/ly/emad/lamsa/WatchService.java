package ly.emad.lamsa;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.wifi.WifiManager;
import android.os.IBinder;

/** يتابع تغيّر الواي فاي والبلوتوث من أي مكان ليبقى شكل الأداة صحيحًا. */
public class WatchService extends Service {
    static final String PREF = "watch";

    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (WifiManager.WIFI_STATE_CHANGED_ACTION.equals(a)) Widgets.refresh(c, Cfg.WIFI);
            else Widgets.refresh(c, Cfg.BT);
        }
    };

    static boolean wanted(Context c) { return Cfg.sp(c).getBoolean(PREF, true); }

    static void ensure(Context c) {
        try {
            Intent i = new Intent(c, WatchService.class);
            if (wanted(c) && Widgets.any(c)) c.startForegroundService(i);
            else c.stopService(i);
        } catch (RuntimeException ignored) { }
    }

    @Override public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel("watch", "متابعة الحالة", NotificationManager.IMPORTANCE_MIN);
        ch.setShowBadge(false);
        ch.setDescription("يبقي أدوات «لمسة» على الشاشة مطابقة لحالة الواي فاي والبلوتوث. يمكنك إخفاء هذا الإشعار من هنا.");
        nm.createNotificationChannel(ch);
        PendingIntent open = PendingIntent.getActivity(this, 1, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, "watch")
                .setSmallIcon(R.drawable.ic_app)
                .setContentTitle("لمسة")
                .setContentText("أدوات الواي فاي والبلوتوث محدَّثة")
                .setContentIntent(open)
                .setOngoing(true)
                .build();
        startForeground(7, n);
        IntentFilter f = new IntentFilter(WifiManager.WIFI_STATE_CHANGED_ACTION);
        f.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        registerReceiver(rx, f);
        Widgets.refreshAll(this);
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (!wanted(this) || !Widgets.any(this)) { stopSelf(); return START_NOT_STICKY; }
        return START_STICKY;
    }

    @Override public void onDestroy() {
        try { unregisterReceiver(rx); } catch (RuntimeException ignored) { }
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
