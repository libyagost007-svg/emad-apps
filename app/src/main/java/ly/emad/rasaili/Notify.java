package ly.emad.rasaili;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Person;
import android.app.RemoteInput;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;

import java.util.Collections;
import java.util.List;

/** الإشعارات: رد مباشر بجمل جاهزة، نسخ الرمز، الشحن، الفقاعات، وإخفاء محتوى المصرف. */
final class Notify {
    private Notify() { }

    static final String CH_MSG = "messages", CH_CODE = "codes", CH_ALERT = "bank_alert", CH_QUIET = "quiet";
    static final String KEY_REPLY = "reply_text";

    static void channels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        NotificationChannel m = new NotificationChannel(CH_MSG, "الرسائل", NotificationManager.IMPORTANCE_HIGH);
        m.setDescription("الرسائل الجديدة");
        if (Build.VERSION.SDK_INT >= 29) m.setAllowBubbles(true);
        nm.createNotificationChannel(m);
        nm.createNotificationChannel(new NotificationChannel(CH_CODE, "رموز التحقق", NotificationManager.IMPORTANCE_HIGH));
        NotificationChannel a = new NotificationChannel(CH_ALERT, "تنبيه المبالغ الكبيرة", NotificationManager.IMPORTANCE_HIGH);
        a.enableVibration(true);
        a.setVibrationPattern(new long[]{0, 300, 150, 300, 150, 300});
        nm.createNotificationChannel(a);
        nm.createNotificationChannel(new NotificationChannel(CH_QUIET, "العروض والرسائل الصامتة", NotificationManager.IMPORTANCE_MIN));
    }

    static int idFor(long thread) { return (int) (thread % 100000) + 1000; }

    static Bitmap avatar(Context c, String name, String key) {
        int s = Ui.dp(c, 48);
        Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        boolean letter = name != null && !name.isEmpty() && !Parse.isPhoneNumber(name) && !Character.isDigit(name.charAt(0));
        p.setColor(letter ? Ui.avatarColor(key) : 0xFFDDDCDF);
        cv.drawCircle(s / 2f, s / 2f, s / 2f, p);
        p.setColor(0xFFFFFFFF);
        if (letter) {
            p.setTextSize(s * 0.42f);
            p.setTextAlign(Paint.Align.CENTER);
            String t = name.substring(0, name.offsetByCodePoints(0, 1));
            cv.drawText(t, s / 2f, s / 2f - (p.descent() + p.ascent()) / 2, p);
        } else {
            cv.drawCircle(s / 2f, s * 0.36f, s * 0.16f, p);
            cv.drawOval(s * 0.2f, s * 0.58f, s * 0.8f, s * 1.05f, p);
        }
        return b;
    }

    static PendingIntent openChat(Context c, long thread, String address) {
        Intent i = new Intent(c, ChatActivity.class).putExtra("thread", thread).putExtra("address", address)
                .setData(Uri.parse("rasaili://chat/" + thread))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(c, (int) thread, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent action(Context c, String action, long thread, String address, String extra, boolean mutable) {
        Intent i = new Intent(c, Receivers.Action.class).setAction(action).putExtra("thread", thread).putExtra("address", address)
                .putExtra("extra", extra).setData(Uri.parse("rasaili://" + action + "/" + thread));
        return PendingIntent.getBroadcast(c, (int) thread, i, PendingIntent.FLAG_UPDATE_CURRENT
                | (mutable ? PendingIntent.FLAG_MUTABLE : PendingIntent.FLAG_IMMUTABLE));
    }

    /** اختصار المحادثة (مطلوب للفقاعات ولظهور المحادثة في قسم المحادثات). */
    static String shortcut(Context c, long thread, String address, String name) {
        String id = "chat_" + thread;
        try {
            ShortcutManager sm = c.getSystemService(ShortcutManager.class);
            Intent i = new Intent(c, ChatActivity.class).setAction(Intent.ACTION_VIEW).putExtra("thread", thread).putExtra("address", address);
            Person p = new Person.Builder().setName(name).setKey(address).build();
            ShortcutInfo.Builder b = new ShortcutInfo.Builder(c, id).setShortLabel(name)
                    .setIcon(Icon.createWithBitmap(avatar(c, name, address))).setIntent(i);
            if (Build.VERSION.SDK_INT >= 29) b.setLongLived(true).setPerson(p);
            if (Build.VERSION.SDK_INT >= 30) sm.pushDynamicShortcut(b.build());
            else sm.addDynamicShortcuts(Collections.singletonList(b.build()));
        } catch (Exception ignored) { }
        return id;
    }

    /** إشعار رسالة واردة. */
    static void incoming(Context c, long thread, String address, String body, long date, int cat) { incoming(c, thread, address, body, date, cat, -1); }

    static void incoming(Context c, long thread, String address, String body, long date, int cat, int sub) {
        if (!Tones.notifOn(c, sub)) return; // إشعارات هذا الخط مطفأة من الضبط
        Db.Flags f = Db.get(c).flags(address);
        String name = Contacts.display(c, address);
        boolean hideAll = f.hidden || f.locked;
        boolean hideBank = cat == Parse.BANK && Prefs.on(c, Prefs.HIDE_BANK, true);
        String shownName = f.hidden ? "رسائلي" : name;
        String shownBody = hideAll ? "رسالة جديدة" : hideBank ? "رسالة جديدة من المصرف" : body;
        boolean promoMuted = cat == Parse.PROMO && Prefs.on(c, Prefs.MUTE_PROMO, true);

        String code = cat == Parse.CODE ? Parse.otp(body) : null;
        String channel = promoMuted ? CH_QUIET : code != null ? CH_CODE : Tones.msgChannel(c, sub);
        Tones.grantChannel(c, channel);

        Person me = new Person.Builder().setName("أنا").build();
        Person who = new Person.Builder().setName(shownName).setKey(address)
                .setIcon(Icon.createWithBitmap(avatar(c, shownName, address))).build();
        Notification.MessagingStyle style = new Notification.MessagingStyle(me).addMessage(shownBody, date, who);

        Notification.Builder b = new Notification.Builder(c, channel)
                .setSmallIcon(R.drawable.ic_stat)
                .setStyle(style)
                .setContentTitle(shownName)
                .setContentText(shownBody)
                .setWhen(date).setShowWhen(true)
                .setColor(Ui.SENT == 0 ? 0xFF1AAB93 : Ui.SENT)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setAutoCancel(true)
                .setContentIntent(openChat(c, thread, address));
        if (hideAll || hideBank) b.setVisibility(Notification.VISIBILITY_PRIVATE);
        if (!f.hidden) b.setShortcutId(shortcut(c, thread, address, name));

        if (code != null && !hideAll) {
            b.addAction(new Notification.Action.Builder(null, "نسخ " + code, action(c, "copy", thread, address, code, false)).build());
        }
        String card = Parse.cardCode(body);
        if (card != null && !hideAll) {
            String ussd = Parse.rechargeUssd(Parse.operator(body), card);
            if (ussd != null) b.addAction(new Notification.Action.Builder(null, "اشحن الكرت", action(c, "recharge", thread, address, ussd, false)).build());
        }
        if (Parse.isPhoneNumber(address) || cat == Parse.PERSON) {
            List<String> quick = Db.get(c).quick();
            RemoteInput ri = new RemoteInput.Builder(KEY_REPLY).setLabel("رد").setChoices(quick.toArray(new CharSequence[0])).build();
            b.addAction(new Notification.Action.Builder(null, "رد", action(c, "reply", thread, address, null, true))
                    .addRemoteInput(ri).setAllowGeneratedReplies(true).build());
        }
        b.addAction(new Notification.Action.Builder(null, "مقروءة", action(c, "read", thread, address, null, false)).build());

        if (Build.VERSION.SDK_INT >= 30 && Prefs.on(c, Prefs.BUBBLES, false) && !hideAll) {
            Intent bi = new Intent(c, ChatActivity.class).putExtra("thread", thread).putExtra("address", address).putExtra("bubble", true)
                    .setData(Uri.parse("rasaili://bubble/" + thread));
            PendingIntent bp = PendingIntent.getActivity(c, (int) thread + 7, bi, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
            b.setBubbleMetadata(new Notification.BubbleMetadata.Builder(bp, Icon.createWithBitmap(avatar(c, name, address)))
                    .setDesiredHeight(Ui.dp(c, 560)).setSuppressNotification(false).build());
        }
        try { c.getSystemService(NotificationManager.class).notify(idFor(thread), b.build()); } catch (Exception ignored) { }
    }

    static void bigAmount(Context c, long thread, String address, double amount) {
        Notification n = new Notification.Builder(c, CH_ALERT).setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("تنبيه: خصم كبير")
                .setContentText("خصم " + Ui.money(amount) + " د.ل — " + Contacts.display(c, address))
                .setAutoCancel(true).setColor(0xFFE35A16).setContentIntent(openChat(c, thread, address)).build();
        try { c.getSystemService(NotificationManager.class).notify(idFor(thread) + 500000, n); } catch (Exception ignored) { }
    }

    static void simple(Context c, int id, String title, String text) {
        Notification n = new Notification.Builder(c, CH_MSG).setSmallIcon(R.drawable.ic_stat).setContentTitle(title)
                .setContentText(text).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, id, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE)).build();
        try { c.getSystemService(NotificationManager.class).notify(id, n); } catch (Exception ignored) { }
    }

    static void cancel(Context c, long thread) {
        try { c.getSystemService(NotificationManager.class).cancel(idFor(thread)); } catch (Exception ignored) { }
    }

    static void copy(Context c, String label, String text) {
        try {
            ClipboardManager cm = c.getSystemService(ClipboardManager.class);
            cm.setPrimaryClip(ClipData.newPlainText(label, text));
        } catch (Exception ignored) { }
    }
}
