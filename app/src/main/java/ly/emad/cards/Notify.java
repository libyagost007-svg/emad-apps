package ly.emad.cards;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

final class Notify {

    private static final String CHANNEL = "reply";

    private Notify() {}

    static void reply(Context c, String code) {
        reply(c, code, Store.WAIT_CARD);
    }

    static void reply(Context c, String code, int kind) {
        if (Build.VERSION.SDK_INT >= 33
                && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL,
                    c.getString(R.string.notif_channel), NotificationManager.IMPORTANCE_HIGH));
        }
        PendingIntent open = PendingIntent.getActivity(c, 0,
                new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.mark)
                .setContentTitle(c.getString(R.string.notif_title))
                .setContentText(kind != Store.WAIT_CARD
                        ? c.getString(R.string.notif_pin_text)
                        : (code != null ? Order.grouped(code) : c.getString(R.string.notif_text)))
                .setContentIntent(open).setAutoCancel(true).build();
        nm.notify(1, n);
    }
}
