package ly.ledger.app;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.net.Uri;
import android.provider.Settings;

import androidx.core.app.NotificationCompat;
import androidx.core.app.Person;
import androidx.core.app.RemoteInput;

/** Notification channels and the simple notifications (transactions, chat, missed calls). */
public final class Notify {
    public static final String CH_RING = "calls_ring_v4";          // silent channel: RingService plays the ringtone itself
    public static final String CH_RING_SOUND = "calls_ring_sound_v4"; // fallback when no service can start: the channel rings (insistent)
    public static final String CH_ONGOING = "calls_ongoing_v1";
    public static final String CH_MISSED = "calls_missed_v1";
    public static final String CH_CHAT = "chat_v1";
    public static final String CH_TX = "ledger_cashier_v2";
    public static final String CH_GENERAL = "ledger_general_v1";
    public static final String KEY_REPLY = "reply";

    private Notify() {}

    public static void channels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        AudioAttributes ring = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
        NotificationChannel r = new NotificationChannel(CH_RING, "مكالمات واردة", NotificationManager.IMPORTANCE_HIGH);
        r.setSound(null, null); r.enableVibration(false); r.setLockscreenVisibility(android.app.Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(r);
        NotificationChannel rs = new NotificationChannel(CH_RING_SOUND, "مكالمات واردة (رنة النظام)", NotificationManager.IMPORTANCE_HIGH);
        rs.setSound(Settings.System.DEFAULT_RINGTONE_URI, ring); rs.enableVibration(true);
        rs.setVibrationPattern(new long[]{0, 900, 700, 900, 700}); rs.setLockscreenVisibility(android.app.Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(rs);
        NotificationChannel o = new NotificationChannel(CH_ONGOING, "مكالمة جارية", NotificationManager.IMPORTANCE_LOW);
        o.setSound(null, null); nm.createNotificationChannel(o);
        nm.createNotificationChannel(new NotificationChannel(CH_MISSED, "مكالمات فائتة", NotificationManager.IMPORTANCE_HIGH));
        nm.createNotificationChannel(new NotificationChannel(CH_CHAT, "المحادثات", NotificationManager.IMPORTANCE_HIGH));
        NotificationChannel tx = new NotificationChannel(CH_TX, "إشعارات دفتر الحسابات بصوت الكاشير", NotificationManager.IMPORTANCE_HIGH);
        tx.setSound(Uri.parse("android.resource://" + c.getPackageName() + "/" + R.raw.cashier),
                new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        nm.createNotificationChannel(tx);
        nm.createNotificationChannel(new NotificationChannel(CH_GENERAL, "إشعارات عامة", NotificationManager.IMPORTANCE_DEFAULT));
        for (String old : new String[]{"ledger_calls_v1", "ledger_calls_v2", "incoming_calls_v2", "incoming_calls_v3"}) nm.deleteNotificationChannel(old);
    }

    static PendingIntent openApp(Context c, String extraKey, String extraVal, int req) {
        Intent i = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (extraKey != null) i.putExtra(extraKey, extraVal);
        return PendingIntent.getActivity(c, req, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    public static void simple(Context c, String channel, String title, String body) {
        NotificationCompat.Builder b = new NotificationCompat.Builder(c, channel).setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title).setContentText(body).setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true).setContentIntent(openApp(c, null, null, 1)).setPriority(NotificationCompat.PRIORITY_HIGH);
        post(c, (int) (System.currentTimeMillis() & 0x7fffffff), b);
    }

    public static void missed(Context c, String callId, String caller) {
        String who = caller == null || caller.isEmpty() ? "مدير الحسابات" : caller;
        NotificationCompat.Builder b = new NotificationCompat.Builder(c, CH_MISSED).setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("مكالمة فائتة").setContentText("مكالمة فائتة من " + who).setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
                .setAutoCancel(true).setContentIntent(openApp(c, "openCalls", "1", 2));
        post(c, id("missed", callId), b);
    }

    /** A chat message, WhatsApp style: grouped per account, with an inline reply box. */
    public static void chat(Context c, String accountId, String sender, String text) {
        Intent reply = new Intent(c, ActionReceiver.class).setAction(ActionReceiver.CHAT_REPLY).putExtra("accountId", accountId);
        PendingIntent rp = PendingIntent.getBroadcast(c, id("reply", accountId), reply, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
        NotificationCompat.Action act = new NotificationCompat.Action.Builder(0, "رد", rp)
                .addRemoteInput(new RemoteInput.Builder(KEY_REPLY).setLabel("اكتب ردّك…").build())
                .setAllowGeneratedReplies(false).setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY).build();
        Person me = new Person.Builder().setName("أنا").build();
        Person who = new Person.Builder().setName(sender == null || sender.isEmpty() ? "رسالة" : sender).build();
        NotificationCompat.MessagingStyle st = new NotificationCompat.MessagingStyle(me).addMessage(text, System.currentTimeMillis(), who);
        NotificationCompat.Builder b = new NotificationCompat.Builder(c, CH_CHAT).setSmallIcon(R.drawable.ic_stat).setStyle(st)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE).addAction(act).setAutoCancel(true)
                .setContentIntent(openApp(c, "openChat", accountId, id("chatopen", accountId)));
        post(c, id("chat", accountId), b);
    }

    static void post(Context c, int id, NotificationCompat.Builder b) {
        try { c.getSystemService(NotificationManager.class).notify(id, b.build()); } catch (SecurityException ignored) { }
    }

    public static int id(String kind, String key) { return ((kind + ":" + key).hashCode() & 0x3fffffff) | 0x40000000; }
}
