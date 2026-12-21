package ly.emad.sadalab;
import android.app.*; import android.content.*; import android.content.pm.ServiceInfo; import android.os.*;
public class ProbeFgs extends Service {
    private BroadcastReceiver rx;
    @Override public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("lab", "lab", NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(this, "lab").setContentTitle("SadaLab").setSmallIcon(android.R.drawable.ic_btn_speak_now).build();
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        rx = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) {
            if ("ly.emad.sadalab.STOP_FGS".equals(i.getAction())) { Probe.log("fgs stopping"); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return; }
            Probe.runAsync(ProbeFgs.this, "fgs", i);
        }};
        IntentFilter f = new IntentFilter("ly.emad.sadalab.REC"); f.addAction("ly.emad.sadalab.STOP_FGS");
        registerReceiver(rx, f, Context.RECEIVER_EXPORTED);
        Probe.log("fgs started");
    }
    @Override public void onDestroy() { try { unregisterReceiver(rx); } catch (Exception ignore) {} super.onDestroy(); }
    @Override public IBinder onBind(Intent i) { return null; }
}
