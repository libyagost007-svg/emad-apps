package ly.emad.souq;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.net.Uri;

import java.util.Locale;
import java.util.Map;

/** تنبيهات السعر: رنة ذهبية واهتزاز. */
final class Notify {
    private Notify() { }

    static final String CH = "souq_alerts_v1";

    static void channels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null || nm.getNotificationChannel(CH) != null) return;
        NotificationChannel ch = new NotificationChannel(CH, "تنبيهات السعر", NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("لما الدولار أو الصك أو الفرق عن المركزي يعدّي الحد اللي حطيته");
        Uri sound = Uri.parse(ContentResolver.SCHEME_ANDROID_RESOURCE + "://" + c.getPackageName() + "/" + R.raw.chime);
        ch.setSound(sound, new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        ch.enableVibration(true);
        ch.setVibrationPattern(new long[]{0, 120, 80, 220});
        ch.setLightColor(0xFFD9B46C);
        ch.enableLights(true);
        nm.createNotificationChannel(ch);
    }

    static String f2(Double v) { return v == null ? "—" : String.format(Locale.US, "%.2f", v); }

    static boolean tip(Agg.Rule r) { return r.key.startsWith(Parser.TIP + "."); }
    static String base(Agg.Rule r) { return tip(r) ? r.key.substring(4) : r.key; }

    static String title(Agg.Rule r) {
        String k = base(r);
        String what = "gap".equals(k) ? "الفرق عن المركزي" : Parser.CHQ.equals(k) ? "الدولار بالصك" : "الدولار كاش";
        if (tip(r)) what += " في المشير";
        String dir = r.above ? (k.equals("gap") ? "فات" : "طلع فوق") : "نزل تحت";
        String thr = "gap".equals(k) ? Math.round(r.threshold) + "%" : f2(r.threshold);
        return what + " " + dir + " " + thr;
    }

    static void alert(Context c, Agg.Rule r, Double v, Map<String, Double> p, Double gap) {
        channels(c);
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return;
        String body;
        String where = tip(r) ? "في سوق المشير" : "في بنغازي";
        if ("gap".equals(base(r))) body = "الفرق صار " + Math.round(v) + "% · الكاش " + f2(p.get(Parser.USD)) + " د.ل " + where;
        else body = f2(v) + " د.ل " + where + (gap != null ? " · الفرق عن المركزي " + Math.round(gap) + "%" : "");
        PendingIntent pi = PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(c, CH)
                .setSmallIcon(R.drawable.ic_stat)
                .setColor(0xFFD9B46C)
                .setContentTitle(title(r))
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_STATUS)
                .build();
        nm.notify(("alert_" + r.id).hashCode(), n);
    }
}
