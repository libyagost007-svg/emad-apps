package ly.emad.subat;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.provider.Settings;

/**
 * الإقران من الإشعار (نفس أسلوب Shizuku): يفتح خيارات المطوّر، ويكتب المستخدم رمز الإقران
 * في رد الإشعار دون أن يغلق نافذة الإقران.
 */
public class Pairing extends BroadcastReceiver {
    static final String CH = "pair", KEY = "code", ACTION = "ly.emad.subat.PAIR";
    static final int ID = 41;

    static boolean canNotify(Context c) {
        return c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    /** يبدأ الإقران: يعرض إشعار إدخال الرمز ثم يفتح خيارات المطوّر. */
    static void start(Activity a) {
        post(a, "اكتب رمز الإقران هنا",
                "في «تصحيح الأخطاء اللاسلكي» اضغط «إقران الجهاز برمز إقران»، ثم اسحب هذا الإشعار واضغط «إدخال الرمز».", true);
        try {
            a.startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            a.startActivity(new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
    }

    static void post(Context c, String title, String body, boolean withReply) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return;
        if (nm.getNotificationChannel(CH) == null) {
            NotificationChannel ch = new NotificationChannel(CH, "إقران المحرك الداخلي", NotificationManager.IMPORTANCE_HIGH);
            ch.setSound(null, null);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Notification.Builder b = new Notification.Builder(c, CH)
                .setSmallIcon(R.drawable.ic_stat)
                .setColor(Ui.GOLD2)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setContentIntent(PendingIntent.getActivity(c, 1, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .setOnlyAlertOnce(true)
                .setAutoCancel(!withReply)
                .setOngoing(withReply);
        if (withReply) {
            RemoteInput ri = new RemoteInput.Builder(KEY).setLabel("رمز الإقران (6 أرقام)").build();
            Intent i = new Intent(ACTION).setClass(c, Pairing.class);
            PendingIntent pi = PendingIntent.getBroadcast(c, 2, i, PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            b.addAction(new Notification.Action.Builder(null, "إدخال الرمز", pi).addRemoteInput(ri).build());
        }
        nm.notify(ID, b.build());
    }

    @Override public void onReceive(Context ctx, Intent intent) {
        Bundle r = RemoteInput.getResultsFromIntent(intent);
        CharSequence cs = r == null ? null : r.getCharSequence(KEY);
        final String code = cs == null ? "" : cs.toString();
        final Context c = ctx.getApplicationContext();
        final PendingResult pr = goAsync();
        post(c, "جارِ الإقران…", "أبقِ نافذة الإقران مفتوحة لحظات.", false);
        new Thread(() -> {
            try {
                String err = Adb.pair(c, code);
                if (err != null) {
                    post(c, "لم يتم الإقران", err, true);
                    return;
                }
                post(c, "تم الإقران ✓", "جارِ الاتصال بالمحرك الداخلي…", false);
                boolean ok = Adb.ensure(c);
                post(c, ok ? "سُبات جاهز ✓" : "تم الإقران — الاتصال لم يكتمل",
                        ok ? "المحرك الداخلي متصل. ارجع إلى سُبات." : "افتح سُبات وسيكمل الاتصال تلقائيًا، وتأكد أن الواي فاي متصل.", false);
            } catch (Throwable t) {
                post(c, "تعذر الإقران", String.valueOf(t.getMessage()), true);
            } finally {
                pr.finish();
            }
        }).start();
    }
}
