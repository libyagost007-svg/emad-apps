package ly.emad.roam.rased;

import ly.emad.roam.R;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.net.Uri;

/** تنبيهات الرصيد والإنترنت: رنة ذهبية وزر «اشحن». */
final class Notify {
    private Notify() { }

    static final String CH = "rased_alerts_v1";

    static void channels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null || nm.getNotificationChannel(CH) != null) return;
        NotificationChannel ch = new NotificationChannel(CH, "تنبيهات الرصيد", NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("عندما ينخفض الرصيد أو الإنترنت أو الدقائق عن الحد، أو تقترب الباقة من الانتهاء");
        Uri sound = Uri.parse(ContentResolver.SCHEME_ANDROID_RESOURCE + "://" + c.getPackageName() + "/" + R.raw.rased_chime);
        ch.setSound(sound, new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        ch.enableVibration(true);
        ch.setVibrationPattern(new long[]{0, 120, 80, 220});
        nm.createNotificationChannel(ch);
    }

    static void alert(Context c, String key, Alerts.Alert a) {
        channels(c);
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return;
        String line = key.substring(0, key.indexOf('.'));
        PendingIntent open = PendingIntent.getActivity(c, key.hashCode(),
                new Intent(c, RasedActivity.class).putExtra("line", line).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent charge = PendingIntent.getActivity(c, key.hashCode() + 1,
                new Intent(c, RasedActivity.class).putExtra("line", line).putExtra("tab", 1).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(c, CH)
                .setSmallIcon(R.drawable.rased_stat)
                .setColor(0xFFE2C285)
                .setContentTitle(a.title)
                .setContentText(a.body)
                .setStyle(new Notification.BigTextStyle().bigText(a.body))
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, "شحن", charge).build())
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_STATUS)
                .build();
        nm.notify(key.hashCode(), n);
    }
}
