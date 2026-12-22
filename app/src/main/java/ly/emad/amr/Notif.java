package ly.emad.amr;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Parcelable;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.List;

/** يقرا إشعارات الرسايل (واتساب، تيليجرام، الرسايل…) ويرد عليها من الإشعار نفسه بدون ما يفتح التطبيق. */
public class Notif extends NotificationListenerService {

    static final class Msg {
        String pkg, title, text, key;
        long when;
        Notification.Action reply;
        String app() {
            if (pkg == null) return "";
            if (pkg.startsWith("com.whatsapp")) return "واتساب";
            if (pkg.contains("telegram")) return "تيليجرام";
            if (pkg.contains("orca") || pkg.contains("messenger")) return "ماسنجر";
            if (pkg.contains("instagram")) return "إنستغرام";
            if (pkg.contains("mms") || pkg.contains("messaging") || pkg.contains("rasaili")) return "الرسائل";
            return "";
        }
    }

    static volatile Notif me;
    static final List<Msg> recent = new ArrayList<>();

    @Override public void onListenerConnected() {
        me = this;
        try {
            for (StatusBarNotification s : getActiveNotifications()) take(s);
        } catch (RuntimeException ignored) { }
    }

    @Override public void onListenerDisconnected() { if (me == this) me = null; }

    @Override public void onNotificationPosted(StatusBarNotification sbn) { take(sbn); }

    @Override public void onNotificationRemoved(StatusBarNotification sbn) {
        synchronized (recent) {
            for (Msg m : recent) if (m.key != null && m.key.equals(sbn.getKey())) m.reply = null;
        }
    }

    static Notification.Action replyAction(Notification n) {
        if (n.actions == null) return null;
        for (Notification.Action a : n.actions) {
            RemoteInput[] ri = a.getRemoteInputs();
            if (ri != null && ri.length > 0 && a.actionIntent != null) return a;
        }
        return null;
    }

    private void take(StatusBarNotification sbn) {
        if (sbn.getPackageName().equals(getPackageName()) && !Runner.testMode) return;
        Notification n = sbn.getNotification();
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        Bundle e = n.extras;
        CharSequence title = e.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE);
        if (title == null) title = e.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence text = e.getCharSequence(Notification.EXTRA_TEXT);
        // آخر رسالة في نمط المحادثة
        Parcelable[] ms = e.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (ms != null && ms.length > 0 && ms[ms.length - 1] instanceof Bundle) {
            Bundle last = (Bundle) ms[ms.length - 1];
            CharSequence t = last.getCharSequence("text");
            if (t != null) text = t;
        }
        Notification.Action reply = replyAction(n);
        boolean messaging = reply != null || Notification.CATEGORY_MESSAGE.equals(n.category);
        if (!messaging || title == null || text == null) return;
        Msg m = new Msg();
        m.pkg = sbn.getPackageName();
        m.title = cleanTitle(title.toString());
        m.text = text.toString();
        m.key = sbn.getKey();
        m.when = sbn.getPostTime();
        m.reply = reply;
        // أي نسخة واتساب جات منها (الأساسي ولا النسخة الثانية في مستخدم ثاني)
        try { WaCopy.sawNotif(this, m.pkg, !sbn.getUser().equals(android.os.Process.myUserHandle()), m.title); } catch (RuntimeException ignored) { }
        synchronized (recent) {
            for (int i = recent.size() - 1; i >= 0; i--) {
                Msg o = recent.get(i);
                if (o.key != null && o.key.equals(m.key) && o.text.equals(m.text)) recent.remove(i);
            }
            recent.add(m);
            while (recent.size() > 60) recent.remove(0);
        }
        Memory.lastPerson = m.title;
        Memory.lastPersonAt = System.currentTimeMillis();
    }

    /** «خالد (3 رسائل)» → «خالد». */
    static String cleanTitle(String t) {
        return t.replaceAll("\\s*\\(\\d+.*?\\)\\s*$", "").replaceAll("\\s*[:：]\\s*$", "").trim();
    }

    /** آخر رسالة من شخص (أو آخر رسالة عموماً لو who = null). */
    static Msg find(String who, boolean needReply) {
        synchronized (recent) {
            Msg best = null; int bestScore = 0;
            for (int i = recent.size() - 1; i >= 0; i--) {
                Msg m = recent.get(i);
                if (needReply && m.reply == null) continue;
                if (who == null) return m;
                int s = Match.score(who, m.title);
                if (s > bestScore) { best = m; bestScore = s; }
            }
            return bestScore >= 60 ? best : null;
        }
    }

    static List<Msg> latest(String who, int max) {
        List<Msg> out = new ArrayList<>();
        synchronized (recent) {
            for (int i = recent.size() - 1; i >= 0 && out.size() < max; i--) {
                Msg m = recent.get(i);
                if (who == null || Match.score(who, m.title) >= 60) out.add(m);
            }
        }
        return out;
    }

    /** يرد من الإشعار. */
    static boolean reply(Context c, Msg m, String text) {
        if (m == null || m.reply == null) return false;
        try {
            Intent fill = new Intent();
            Bundle b = new Bundle();
            for (RemoteInput ri : m.reply.getRemoteInputs()) b.putCharSequence(ri.getResultKey(), text);
            RemoteInput.addResultsToIntent(m.reply.getRemoteInputs(), fill, b);
            m.reply.actionIntent.send(c, 0, fill);
            return true;
        } catch (PendingIntent.CanceledException | RuntimeException e) {
            return false;
        }
    }
}
