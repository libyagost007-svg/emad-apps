package ly.emad.darb;

import android.app.*;
import android.content.*;
import android.media.AudioAttributes;
import android.net.Uri;

/** What the person hears about while the app is not on the screen. */
final class Notes {
    static final int WORK = 1;
    private static final String[][] CH = {{"req", "طلبات قريبة منك"}, {"offer", "أسعار السائقين والرسائل"}, {"won", "المشوار"}, {"arrive", "وصول السائق"}};

    static void channels(Context c) {
        NotificationManager m = c.getSystemService(NotificationManager.class);
        NotificationChannel w = new NotificationChannel("work", "أثناء العمل أو المشوار", NotificationManager.IMPORTANCE_LOW); w.setShowBadge(false); m.createNotificationChannel(w);
        AudioAttributes a = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
        for (String[] k : CH) {
            NotificationChannel n = new NotificationChannel(k[0], k[1], NotificationManager.IMPORTANCE_HIGH);
            n.setSound(Uri.parse("android.resource://" + c.getPackageName() + "/raw/" + k[0]), a); n.enableVibration(true); n.setVibrationPattern("req".equals(k[0]) ? new long[]{0, 350, 180, 350} : new long[]{0, 180}); m.createNotificationChannel(n);
        }
        NotificationChannel q = new NotificationChannel("quiet", "دون صوت", NotificationManager.IMPORTANCE_DEFAULT); q.setSound(null, null); m.createNotificationChannel(q);
    }

    static PendingIntent open(Context c) { return open(c, ""); }
    // one intent for each side, so the tap opens the side the note belongs to
    static PendingIntent open(Context c, String side) { return PendingIntent.getActivity(c, "r".equals(side) ? 1 : "d".equals(side) ? 2 : "m".equals(side) ? 3 : 0, new Intent(c, MainActivity.class).putExtra("side", side).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT); }

    static void show(Context c, String kind, String title, String text, String side) {
        String ch; int id;
        switch (kind) {
            case "req": ch = "req"; id = 10; break;
            case "offer": case "ctr": ch = "offer"; id = 11; break;
            case "msg": ch = "offer"; id = 12; break;
            case "near": ch = "offer"; id = 15; break;
            case "won": case "start": case "end": case "cancel": case "okd": ch = "won"; id = 13; break;
            case "arrive": ch = "arrive"; id = 13; break;
            default: ch = "offer"; id = 20 + Math.floorMod(kind.hashCode(), 40);
        }
        if (c.getSharedPreferences("darb", 0).getBoolean("mute", false)) ch = "quiet";
        Notification.Builder b = new Notification.Builder(c, ch).setSmallIcon(R.drawable.ic_note).setColor(0xff7a1a40).setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text)).setContentIntent(open(c, side)).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE);
        if (id == 10) b.setTimeoutAfter(120_000).setCategory(Notification.CATEGORY_CALL); // a request nobody can answer any more is only noise
        if (id == 11) b.setTimeoutAfter(60_000);
        try { c.getSystemService(NotificationManager.class).notify(id, b.build()); } catch (RuntimeException ignored) { }
    }

    static void clear(Context c) { NotificationManager m = c.getSystemService(NotificationManager.class); for (android.service.notification.StatusBarNotification n : m.getActiveNotifications()) if (n.getId() != WORK) m.cancel(n.getId()); }
}
