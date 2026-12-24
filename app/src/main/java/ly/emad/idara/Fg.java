package ly.emad.idara;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import ly.emad.roam.R;

/**
 * إشعار واحد لإدارة في الخلفية. مراقبة التغطية (حارس) ومراقبة نشاط التطبيقات (سُبات) يشاركوا نفس رقم الإشعار،
 * فيبان إشعار واحد بس حتى لو الاثنين شغالين، وأندرويد ما يمسحهش لين يوقفوا الاثنين.
 */
public final class Fg {
    public static final String CH = "idara_bg";
    public static final int ID = 7700;

    private Fg() { }

    private static void channel(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null || nm.getNotificationChannel(CH) != null) return;
        NotificationChannel ch = new NotificationChannel(CH, "إدارة في الخلفية", NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("إشعار واحد لمراقبة التغطية ومراقبة نشاط التطبيقات");
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
    }

    /** نص الإشعار حسب الأجزاء الشغالة. */
    static String text(Context c) {
        boolean cov = ly.emad.roam.MonitorService.running;
        boolean apps = ly.emad.subat.MonitorService.running;
        StringBuilder b = new StringBuilder();
        if (cov) {
            int out = ly.emad.roam.MonitorStore.outagesToday(c);
            b.append(out == 0 ? "التغطية: لا انقطاعات اليوم" : "التغطية: " + out + " انقطاع اليوم");
        }
        if (apps) { if (b.length() > 0) b.append(" · "); b.append("نشاط التطبيقات"); }
        return b.length() == 0 ? "تعمل في الخلفية" : b.toString();
    }

    public static Notification notif(Context c) {
        channel(c);
        PendingIntent pi = PendingIntent.getActivity(c, 7700,
                new Intent(c, ly.emad.roam.MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(c, CH)
                .setSmallIcon(R.drawable.ic_tile)
                .setContentTitle("إدارة تعمل في الخلفية")
                .setContentText(text(c))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(pi)
                .build();
    }

    /** يحدّث النص لو فيه جزء شغال (وما يحطش إشعار يتيم لو الاثنين وقفوا). */
    public static void refresh(Context c) {
        Context a = c.getApplicationContext();
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (!ly.emad.roam.MonitorService.running && !ly.emad.subat.MonitorService.running) return;
            NotificationManager nm = a.getSystemService(NotificationManager.class);
            if (nm != null) try { nm.notify(ID, notif(a)); } catch (RuntimeException ignored) { }
        }, 400);
    }
}
