package ly.emad.amr;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;

/** الإشعارات: «تم التنفيذ»، التذكيرات، والأوامر المجدولة. */
final class Notes {
    private Notes() {}

    static final String DONE = "done", REMIND = "remind";
    static final int DONE_ID = 7001;

    static void channels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(DONE) == null) {
            NotificationChannel ch = new NotificationChannel(DONE, "تم التنفيذ", NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("إشعار بعد ما ينفّذ «أمر» كلامك");
            ch.setSound(null, null);
            ch.enableVibration(false);
            nm.createNotificationChannel(ch);
        }
        if (nm.getNotificationChannel(REMIND) == null) {
            NotificationChannel ch = new NotificationChannel(REMIND, "التذكيرات والأوامر المجدولة", NotificationManager.IMPORTANCE_HIGH);
            nm.createNotificationChannel(ch);
        }
    }

    static Icon small(Context c) { return Icon.createWithResource(c, R.drawable.ic_stat); }

    static void done(Context c, boolean ok, String title, String body) {
        channels(c);
        if (!Prefs.on(c, Prefs.DONE_NOTIF) && ok) return;
        Notification n = new Notification.Builder(c, DONE)
                .setSmallIcon(small(c))
                .setColor(ok ? 0xFFD9B66E : 0xFFE07A7A)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setTimeoutAfter(ok ? 12_000 : 60_000)
                .setContentIntent(PendingIntent.getActivity(c, 1, new Intent(c, Setup.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        PendingIntent.FLAG_IMMUTABLE))
                .build();
        try { c.getSystemService(NotificationManager.class).notify(DONE_ID, n); } catch (SecurityException ignored) { }
    }

    static void remind(Context c, int id, String title, String body, PendingIntent tap) {
        channels(c);
        Notification.Builder b = new Notification.Builder(c, REMIND)
                .setSmallIcon(small(c))
                .setColor(0xFFD9B66E)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setAutoCancel(true);
        if (tap != null) b.setContentIntent(tap);
        try { c.getSystemService(NotificationManager.class).notify(id, b.build()); } catch (SecurityException ignored) { }
    }
}
