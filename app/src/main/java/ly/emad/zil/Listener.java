package ly.emad.zil;

import android.app.Notification;
import android.app.Person;
import android.content.Context;
import android.os.Bundle;
import android.os.Parcelable;
import android.os.Process;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * يقرا إشعارات واتساب وواتساب أعمال ويحفظها. هنا سر «القراءة المخفية»:
 * الرسالة تنقرى من «ظِل» وواتساب نفسه ما ينفتحش، فالمرسل يبقى يشوف صحين رماديين (وصلت) وما يتحولوش أزرق (انقرت).
 */
public class Listener extends NotificationListenerService {

    static final String WA = "com.whatsapp", WB = "com.whatsapp.w4b";
    static volatile boolean connected;

    static Set<String> watched(Context c) {
        Set<String> s = new HashSet<>();
        s.add(WA); s.add(WB);
        // للاختبارات الآلية فقط: تطبيق الاختبار يرسل إشعارات بنفس شكل واتساب
        s.addAll(c.getSharedPreferences("zil", MODE_PRIVATE).getStringSet("testPkgs", new HashSet<>()));
        return s;
    }

    @Override public void onListenerConnected() {
        connected = true;
        try {
            StatusBarNotification[] all = getActiveNotifications();
            if (all != null) for (StatusBarNotification sbn : all) handle(this, sbn);
        } catch (RuntimeException e) {
            Log.w("Zil", "active", e);
        }
        Saver.scanSoon(this, 0);
    }

    @Override public void onListenerDisconnected() { connected = false; }

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            handle(this, sbn);
        } catch (RuntimeException e) {
            Log.w("Zil", "posted", e);
        }
    }

    /** مفتاح التطبيق: النسخة المزدوجة (ملف مستخدم ثاني) تنحفظ لحالها. */
    static String appKey(StatusBarNotification sbn) {
        boolean dual = sbn.getUser() != null && !Process.myUserHandle().equals(sbn.getUser());
        return sbn.getPackageName() + (dual ? ":dual" : "");
    }

    static int handle(Context c, StatusBarNotification sbn) {
        if (!watched(c).contains(sbn.getPackageName())) return 0;
        Notification n = sbn.getNotification();
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return 0;
        if (Notification.CATEGORY_CALL.equals(n.category)) return 0;
        return ingest(c, appKey(sbn), n);
    }

    @SuppressWarnings("deprecation")
    static int ingest(Context c, String pkg, Notification n) {
        Bundle x = n.extras;
        if (x == null) return 0;
        CharSequence convTitle = x.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE);
        CharSequence title = x.getCharSequence(Notification.EXTRA_TITLE);
        boolean group = x.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false) || convTitle != null;
        String conv = Parse.cleanTitle(convTitle != null ? convTitle : title);
        if (conv.isEmpty() || Parse.isSummary(conv) || "WhatsApp".equalsIgnoreCase(conv)
                || "واتساب".equals(conv)) return 0;

        Person self = (Person) x.getParcelable(Notification.EXTRA_MESSAGING_PERSON);
        String selfName = self != null && self.getName() != null ? self.getName().toString() : null;

        List<Db.In> items = new ArrayList<>();
        Parcelable[] msgs = x.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (msgs != null && msgs.length > 0) {
            for (Parcelable p : msgs) {
                if (!(p instanceof Bundle)) continue;
                Bundle b = (Bundle) p;
                CharSequence text = b.getCharSequence("text");
                if (text == null) continue;
                long ts = b.getLong("time", n.when);
                Person sp = (Person) b.getParcelable("sender_person");
                CharSequence sender = sp != null ? sp.getName() : b.getCharSequence("sender");
                boolean me = sender == null || (selfName != null && selfName.contentEquals(sender));
                items.add(new Db.In(sender == null ? null : sender.toString(), text.toString(), ts, me));
            }
        } else {
            CharSequence text = x.getCharSequence(Notification.EXTRA_TEXT);
            if (text == null) return 0;
            String sender = null;
            String t = text.toString();
            if (group && title != null) {
                // «قروب: محمد» أو نص «محمد: الرسالة»
                String tt = title.toString();
                int i = tt.indexOf(':');
                if (i > 0 && i < tt.length() - 1) sender = tt.substring(i + 1).trim();
            }
            items.add(new Db.In(sender, t, n.when, false));
        }
        int added = Db.get(c).ingest(pkg, conv, group, items);
        for (Db.In m : items) {
            String k = Parse.kindOf(m.text);
            if (!Parse.TEXT.equals(k)) { Saver.scanSoon(c, 4000); Saver.scanSoon(c, 25000); break; }
        }
        if (added > 0) c.sendBroadcast(new android.content.Intent(Main.CHANGED).setPackage(c.getPackageName()));
        return added;
    }
}
