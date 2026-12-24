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

    static final String CH_MSG = "messages", CH_CODE = "codes", CH_ALERT = "bank_alert_q", CH_QUIET = "quiet";
    static final String CH_REMIND = "reminders", CH_SALARY = "salary_q", CH_BUNDLE = "bundles", CH_BUNDLE_SMS = "bundles_sms_q",
            CH_SCHED = "scheduled_eve";
    /** قنوات 1.16 القديمة للتنبيهات المرافقة: كانت بالنغمة الافتراضية وتسكت بحيلة المجموعة بس. */
    static final String[] OLD_LOUD = {"bank_alert", "salary"};
    static final String KEY_REPLY = "reply_text";

    static void channels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        NotificationChannel m = new NotificationChannel(CH_MSG, "الرسائل", NotificationManager.IMPORTANCE_HIGH);
        m.setDescription("الرسائل الجديدة");
        if (Build.VERSION.SDK_INT >= 29) m.setAllowBubbles(true);
        nm.createNotificationChannel(m);
        // رموز التحقق صارت على قناة الخط نفسها (بنغمته)، فقناة «رموز التحقق» القديمة ما عادش لها لزوم
        try { nm.deleteNotificationChannel(CH_CODE); } catch (Exception ignored) { }
        // التنبيهات اللي تطلع مع الرسالة (خصم كبير، راتب، باقة) قنواتها بدون صوت ولا اهتزاز خالص:
        // الصوت لنغمة خط الرسالة بس. قبل كانت بالنغمة الافتراضية وتسكت بحيلة المجموعة، وهذي مش مضمونة في كل نسخ أندرويد.
        for (String old : OLD_LOUD) { try { nm.deleteNotificationChannel(old); } catch (Exception ignored) { } }
        nm.createNotificationChannel(silent(CH_ALERT, "تنبيه المبالغ الكبيرة", NotificationManager.IMPORTANCE_HIGH));
        nm.createNotificationChannel(new NotificationChannel(CH_QUIET, "العروض والرسائل الصامتة", NotificationManager.IMPORTANCE_MIN));
        nm.createNotificationChannel(new NotificationChannel(CH_REMIND, "التذكير بالرسائل", NotificationManager.IMPORTANCE_HIGH));
        nm.createNotificationChannel(silent(CH_SALARY, "وصول الراتب", NotificationManager.IMPORTANCE_HIGH));
        nm.createNotificationChannel(new NotificationChannel(CH_BUNDLE, "انتهاء الباقات", NotificationManager.IMPORTANCE_DEFAULT));
        nm.createNotificationChannel(silent(CH_BUNDLE_SMS, "انتهاء الباقات (مع رسالة الشركة)", NotificationManager.IMPORTANCE_DEFAULT));
        nm.createNotificationChannel(new NotificationChannel(CH_SCHED, "الرسائل المجدولة بالهجري", NotificationManager.IMPORTANCE_DEFAULT));
    }

    static NotificationChannel silent(String id, String name, int importance) {
        NotificationChannel ch = new NotificationChannel(id, name, importance);
        ch.setSound(null, null);
        ch.enableVibration(false);
        return ch;
    }

    /**
     * إشعار مرافق لرسالة (الراتب، الخصم الكبير، الباقة): يطلع بدون صوت ولا اهتزاز.
     * الصوت لإشعار الرسالة نفسها بنغمة الخط؛ أندرويد يكتم أي صوت ثاني من نفس التطبيق خلال ثانية
     * («Muting recently noisy»)، فلو المرافق صوّت قبلها كانت نغمة الرسالة تنكتم.
     */
    static Notification.Builder quiet(Notification.Builder b) {
        // نفس اللي يديره setSilent في AndroidX: عضو في مجموعة تنبّه بالملخص بس، فأندرويد ما يصوّتش له
        return b.setGroup("silent").setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY);
    }

    private static void post(Context c, int id, Notification n) {
        try { c.getSystemService(NotificationManager.class).notify(id, n); } catch (Exception ignored) { }
    }

    static void cancelId(Context c, int id) {
        try { c.getSystemService(NotificationManager.class).cancel(id); } catch (Exception ignored) { }
    }

    /** فتح المحادثة على رسالة معيّنة (التذكير). */
    static PendingIntent openChatAt(Context c, long thread, String address, long msg, int req) {
        Intent i = new Intent(c, ChatActivity.class).putExtra("thread", thread).putExtra("address", address).putExtra("focus", msg)
                .setData(Uri.parse("rasaili://focus/" + thread + "/" + msg))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(c, req, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static PendingIntent openScreen(Context c, String screen, int req) {
        Intent i = new Intent(c, MoreActivity.class).putExtra("screen", screen).setData(Uri.parse("rasaili://screen/" + screen))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(c, req, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static PendingIntent idAction(Context c, String action, long id) {
        Intent i = new Intent(c, Receivers.Action.class).setAction(action).putExtra("id", id).setData(Uri.parse("rasaili://" + action + "/" + id));
        return PendingIntent.getBroadcast(c, (int) (id % 100000) + 300000, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static int remindId(long id) { return 700000 + (int) (id % 100000); }

    /** «تذكير · خوي محمد» و«خلي الباب مفتوح»، بزر «فتح المحادثة» و«بعد ساعة». */
    static void reminder(Context c, Db.Rem r) {
        channels(c);
        String name = Contacts.display(c, r.address);
        String body = r.body == null ? "" : r.body.length() > 160 ? r.body.substring(0, 160) + "…" : r.body;
        int id = remindId(r.id);
        PendingIntent open = openChatAt(c, r.thread, r.address, r.msg, id);
        Notification.Builder b = new Notification.Builder(c, CH_REMIND).setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("تذكير · " + name).setContentText("«" + body + "»")
                .setStyle(new Notification.BigTextStyle().bigText("«" + body + "»"))
                .setLargeIcon(avatar(c, name, r.address))
                .setWhen(System.currentTimeMillis()).setShowWhen(true).setAutoCancel(true).setColor(0xFF1AAB93)
                .setCategory(Notification.CATEGORY_REMINDER).setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, "فتح المحادثة", open).build())
                .addAction(new Notification.Action.Builder(null, "بعد ساعة", idAction(c, "remind_snooze", r.id)).build());
        post(c, id, b.build());
    }

    /** «نزل الراتب: 3,250.000 د.ل في AlwahaBank · أكثر من الشهر اللي فات بـ 150.000». */
    static void salary(Context c, String bank, double amount, double diff) {
        channels(c);
        String text = Ui.money(amount) + " د.ل في " + bank;
        if (!Double.isNaN(diff)) {
            if (Math.abs(diff) < 0.0005) text += " · مثل الشهر الماضي";
            else text += " · " + (diff > 0 ? "أكثر" : "أقل") + " من الشهر الماضي بـ " + Ui.money(Math.abs(diff));
        }
        PendingIntent open = openScreen(c, "salary", 650001);
        Notification.Builder b = quiet(new Notification.Builder(c, CH_SALARY).setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("وصل الراتب").setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                .setWhen(System.currentTimeMillis()).setShowWhen(true).setAutoCancel(true).setColor(0xFF1AAB93).setContentIntent(open));
        if (Prefs.on(c, Prefs.HIDE_BANK, true)) {
            b.setVisibility(Notification.VISIBILITY_PRIVATE);
            b.setPublicVersion(new Notification.Builder(c, CH_SALARY).setSmallIcon(R.drawable.ic_stat).setContentTitle("وصل الراتب").setColor(0xFF1AAB93).build());
        }
        post(c, 650000, b.build());
    }

    /** «باقة Libyana تنتهي بكرة» و«متبقي 1.1 جيجا · المس للتعبئة». */
    static void bundle(Context c, int sub, String title, String text) { bundle(c, sub, title, text, false); }

    /** withSms: جا مع رسالة من الشركة، فيطلع بدون صوت والصوت لنغمة الرسالة. */
    static void bundle(Context c, int sub, String title, String text, boolean withSms) {
        channels(c);
        Notification.Builder b = new Notification.Builder(c, withSms ? CH_BUNDLE_SMS : CH_BUNDLE).setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title).setContentText(text).setAutoCancel(true).setColor(0xFF1AAB93)
                .setWhen(System.currentTimeMillis()).setShowWhen(true).setContentIntent(openScreen(c, "lines", 660000 + Math.max(0, sub % 1000)));
        if (withSms) quiet(b);
        post(c, 660000 + Math.max(0, sub % 1000), b.build());
    }

    static int eveId(long id) { return 600000 + (int) (id % 100000); }

    /** ليلة قبل الرسالة الهجرية: «تطلع بكرة الساعة 9:00 ص»، بزر «أجّلها يوم» و«فتح». */
    static void schedEve(Context c, Db.Sched s, String title, String text) {
        channels(c);
        Notification.Builder b = new Notification.Builder(c, CH_SCHED).setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true).setColor(0xFF1AAB93).setWhen(System.currentTimeMillis()).setShowWhen(true)
                .setContentIntent(openScreen(c, "scheduled", 670000 + (int) (s.id % 1000)))
                .addAction(new Notification.Action.Builder(null, "أجّلها يوماً", idAction(c, "sched_postpone", s.id)).build())
                .addAction(new Notification.Action.Builder(null, "فتح", openScreen(c, "scheduled", 670000 + (int) (s.id % 1000))).build());
        post(c, eveId(s.id), b.build());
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
        String code = Parse.otp(body); // رموز المصارف كمان: زر النسخ يبقى وما تتخباش
        boolean hideBank = cat == Parse.BANK && code == null && Prefs.on(c, Prefs.HIDE_BANK, true);
        String shownName = f.hidden ? "رسائلي" : name;
        String shownBody = hideAll ? "رسالة جديدة" : hideBank ? "رسالة جديدة من المصرف" : body;
        boolean promoMuted = cat == Parse.PROMO && Prefs.on(c, Prefs.MUTE_PROMO, true);

        // كل رسالة واردة (شخص، مصرف، رمز تحقق…) على قناة خطها وبنغمته؛ العروض المكتومة بس على القناة الصامتة
        String channel = promoMuted ? CH_QUIET : Tones.msgChannel(c, sub);
        Tones.grantChannel(c, channel);
        Tones.logTone(c, "sms", sub, channel);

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
            if (ussd != null) b.addAction(new Notification.Action.Builder(null, "اشحن البطاقة", action(c, "recharge", thread, address, ussd, false)).build());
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

    /** رسالة وسائط (MMS): على قناة خطها وبنغمته زي الرسائل النصية. */
    static void mms(Context c, String from, int sub) {
        if (!Tones.notifOn(c, sub)) return;
        channels(c);
        String channel = Tones.msgChannel(c, sub);
        Tones.grantChannel(c, channel);
        Tones.logTone(c, "mms", sub, channel);
        String who = from == null ? null : Contacts.display(c, from);
        String title = who == null ? "رسالة وسائط (MMS)" : "رسالة وسائط من " + who;
        String text = "وصلتك رسالة صورة أو صوت. يعرض رسائلي الرسائل النصية فقط حتى الآن.";
        Notification.Builder b = new Notification.Builder(c, channel).setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                .setWhen(System.currentTimeMillis()).setShowWhen(true).setAutoCancel(true)
                .setColor(Ui.SENT == 0 ? 0xFF1AAB93 : Ui.SENT).setCategory(Notification.CATEGORY_MESSAGE)
                .setContentIntent(PendingIntent.getActivity(c, 99001, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
        post(c, 99100 + (int) ((System.currentTimeMillis() / 1000) % 800), b.build()); // كل رسالة وسائط إشعارها
    }

    static void bigAmount(Context c, long thread, String address, double amount) {
        channels(c);
        Notification n = quiet(new Notification.Builder(c, CH_ALERT).setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("تنبيه: خصم كبير")
                .setContentText("خصم " + Ui.money(amount) + " د.ل — " + Contacts.display(c, address))
                .setAutoCancel(true).setColor(0xFFE35A16).setContentIntent(openChat(c, thread, address))).build();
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

    static void copy(Context c, String label, String text) { copy(c, label, text, false); }

    /** رمز تحقق أو رقم كرت: ينلصق عادي، لكن معلّم «حساس» باش اللوحات (مِداد وغيرها) ما تحفظوش في سجل الحافظة ولا تعرضوه. */
    static void copySecret(Context c, String label, String text) { copy(c, label, text, true); }

    private static void copy(Context c, String label, String text, boolean secret) {
        try {
            ClipboardManager cm = c.getSystemService(ClipboardManager.class);
            ClipData clip = ClipData.newPlainText(label, text);
            if (secret) {
                android.os.PersistableBundle extras = new android.os.PersistableBundle();
                extras.putBoolean(Build.VERSION.SDK_INT >= 33 ? android.content.ClipDescription.EXTRA_IS_SENSITIVE : "android.content.extra.IS_SENSITIVE", true);
                clip.getDescription().setExtras(extras);
            }
            cm.setPrimaryClip(clip);
        } catch (Exception ignored) { }
    }
}
