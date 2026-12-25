package ly.emad.madd;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** الإشعارات واسم المقطع. لا يحفظ شيئًا، ولا يعمل شيئًا إلا والستارة مفتوحة. */
public class Notes extends NotificationListenerService {
    static Notes me;
    static Runnable watcher;

    static ComponentName id(Context c) { return new ComponentName(c, Notes.class); }

    static boolean allowed(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        if (s != null) for (String k : s.split(":")) { ComponentName n = ComponentName.unflattenFromString(k); if (id(c).equals(n)) return true; }
        return false;
    }

    static final class Note {
        final StatusBarNotification n; final String title, text;
        Note(StatusBarNotification n, String title, String text) { this.n = n; this.title = title; this.text = text; }
    }

    /** الأحدث أولًا، من غير ملخصات المجموعات ولا الإشعارات الفارغة ولا إشعارنا. */
    static List<Note> list(Context c) {
        List<Note> r = new ArrayList<>();
        StatusBarNotification[] all;
        try { all = me == null ? null : me.getActiveNotifications(); } catch (RuntimeException e) { all = null; }
        if (all == null) return r;
        Set<String> kids = new HashSet<>();
        for (StatusBarNotification s : all) if (s.isGroup() && (s.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) == 0) kids.add(s.getGroupKey());
        for (StatusBarNotification s : all) {
            Notification n = s.getNotification();
            if (s.getPackageName().equals(c.getPackageName())) continue;
            if (s.getPackageName().equals("android") && String.valueOf(s.getTag()).endsWith(c.getPackageName())) continue;       // «يظهر فوق التطبيقات» عن مَدّ نفسه
            if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0 && kids.contains(s.getGroupKey())) continue;
            if (n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) continue;       // الموسيقى لها بطاقتها
            CharSequence t = n.extras.getCharSequence(Notification.EXTRA_TITLE), x = n.extras.getCharSequence(Notification.EXTRA_TEXT);
            if (t == null && x == null) continue;
            if (!s.isClearable() && (n.flags & Notification.FLAG_FOREGROUND_SERVICE) != 0) continue;
            r.add(new Note(s, t == null ? "" : t.toString().trim(), x == null ? "" : x.toString().replace('\n', ' ').trim()));
        }
        Collections.sort(r, (a, b) -> Long.compare(b.n.getPostTime(), a.n.getPostTime()));
        return r;
    }

    /** يمسح واحدًا، وملخص مجموعته إن كان آخرها. */
    static void clear(Note n) {
        try {
            if (me == null) return;
            me.cancelNotification(n.n.getKey());
            if (!n.n.isGroup()) return;
            StatusBarNotification head = null;
            for (StatusBarNotification s : me.getActiveNotifications()) {
                if (!n.n.getGroupKey().equals(s.getGroupKey()) || s.getKey().equals(n.n.getKey())) continue;
                if ((s.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) == 0) return;
                head = s;
            }
            if (head != null && head.isClearable()) me.cancelNotification(head.getKey());
        } catch (RuntimeException ignored) { }
    }

    /** يمسح كل ما يُمسح، ومعه ملخصات المجموعات، ويترك المشغل. */
    static void clearAll(Context c) {
        try {
            if (me != null) for (StatusBarNotification s : me.getActiveNotifications())
                if (s.isClearable() && !s.getPackageName().equals(c.getPackageName()) && !s.getNotification().extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) me.cancelNotification(s.getKey());
        } catch (RuntimeException ignored) { }
    }

    @Override public void onListenerConnected() { me = this; ping(); }
    @Override public void onListenerDisconnected() { me = null; ping(); }
    @Override public void onDestroy() { me = null; super.onDestroy(); }
    @Override public void onNotificationPosted(StatusBarNotification s) { ping(); }
    @Override public void onNotificationRemoved(StatusBarNotification s) { ping(); }
    private void ping() { Runnable w = watcher; if (w != null) w.run(); }
}
