package ly.emad.madd;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.IBinder;
import android.provider.Settings;

/** تبقي مَدّ حيًّا بإشعار صامت فيه زر إيقاف مؤقت. لا تفعل شيئًا بين سحبة وأخرى. */
public class Keeper extends Service {
    static final String CH = "keep", PAUSE = "ly.emad.madd.PAUSE", RESUME = "ly.emad.madd.RESUME";
    private Dock mine;
    private int turn;

    /** يشغل الخدمة أو يوقفها حسب الإعدادات. */
    static void sync(Context c) {
        Intent i = new Intent(c, Keeper.class);
        if (P.on(c)) try { c.startForegroundService(i); } catch (RuntimeException ignored) { }
        else c.stopService(i);
        Dock.sync(c);
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        Ui.init(this);
        turn = getResources().getConfiguration().orientation;
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(CH, "عمل الستارة", NotificationManager.IMPORTANCE_MIN));
        mine = Dock.light = new Dock(this, false);
    }

    @Override public int onStartCommand(Intent i, int f, int id) {
        String a = i == null ? null : i.getAction();
        if (PAUSE.equals(a)) P.paused(this, true);
        if (RESUME.equals(a)) P.paused(this, false);
        startForeground(1, note());
        if (!P.on(this)) { stopSelf(); return START_NOT_STICKY; }
        Dock.sync(this);
        return START_STICKY;
    }

    private Notification note() {
        boolean p = P.paused(this), can = Dock.full != null || Settings.canDrawOverlays(this);
        Notification.Builder b = new Notification.Builder(this, CH).setSmallIcon(R.drawable.ic_note).setColor(Ui.AQUA).setOngoing(true).setShowWhen(false)
            .setContentTitle(p ? "الستارة متوقفة مؤقتًا" : can ? "اسحب من أسفل الشاشة لفتح الستارة" : "الستارة تحتاج إلى إذن")
            .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
        b.addAction(new Notification.Action.Builder(null, p ? "تشغيل" : "إيقاف مؤقت", PendingIntent.getService(this, p ? 2 : 1, new Intent(this, Keeper.class).setAction(p ? RESUME : PAUSE), PendingIntent.FLAG_IMMUTABLE)).build());
        return b.build();
    }

    @Override public void onConfigurationChanged(Configuration n) { super.onConfigurationChanged(n); if (mine != null) mine.turned(); }

    @Override public void onDestroy() {
        if (mine != null) mine.run(false);
        if (Dock.light == mine) Dock.light = null;
        super.onDestroy();
    }
}
