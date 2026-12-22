package ly.emad.souq;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.os.Bundle;
import android.os.Parcelable;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * يلقط الأسعار من إشعارات قروبات واتساب وتيليجرام وصفحات فيسبوك.
 * ما يحفظش نص الرسايل: بس اسم القروب والأرقام اللي فيها.
 */
public class GroupListener extends NotificationListenerService {
    static final Set<String> APPS = new HashSet<>(java.util.Arrays.asList(
            "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.telegram.messenger.web",
            "org.thunderdog.challegram", "com.facebook.katana", "com.facebook.lite", "com.facebook.orca"));
    /** للاختبار بس: تطبيقات زيادة نقبل إشعاراتها. */
    static final Set<String> EXTRA = new HashSet<>();

    static String appName(String pkg) {
        if (pkg.startsWith("com.whatsapp")) return "واتساب";
        if (pkg.contains("telegram") || pkg.contains("challegram")) return "تيليجرام";
        if (pkg.startsWith("com.facebook")) return "فيسبوك";
        return "تطبيق";
    }

    static boolean enabled(Context c) {
        String flat = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return flat != null && flat.contains(new ComponentName(c, GroupListener.class).flattenToString());
    }

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            String pkg = sbn.getPackageName();
            if (!APPS.contains(pkg) && !EXTRA.contains(pkg)) return;
            Notification n = sbn.getNotification();
            if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
            Bundle x = n.extras;
            CharSequence conv = x.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE);
            CharSequence title = x.getCharSequence(Notification.EXTRA_TITLE);
            String name = conv != null ? conv.toString() : title != null ? title.toString() : "";
            List<String> texts = new ArrayList<>();
            Parcelable[] msgs = x.getParcelableArray(Notification.EXTRA_MESSAGES);
            if (msgs != null && msgs.length > 0) {
                Parcelable last = msgs[msgs.length - 1];
                if (last instanceof Bundle) {
                    CharSequence t = ((Bundle) last).getCharSequence("text");
                    if (t != null) texts.add(t.toString());
                }
            }
            CharSequence big = x.getCharSequence(Notification.EXTRA_BIG_TEXT);
            CharSequence txt = x.getCharSequence(Notification.EXTRA_TEXT);
            if (texts.isEmpty() && big != null) texts.add(big.toString());
            if (texts.isEmpty() && txt != null) texts.add(txt.toString());
            handle(getApplicationContext(), pkg, name, texts);
        } catch (RuntimeException e) {
            android.util.Log.w(Refresh.TAG, "listener", e);
        }
    }

    static String cleanTitle(String t) {
        if (t == null) return "";
        return t.replaceAll("\\s*\\(\\d+[^)]*\\)\\s*$", "").replaceAll("\\s*:\\s*[^:]{1,40}$", "").trim();
    }

    static Double first(Map<String, Double> v, String key) {
        if (v.containsKey(key)) return v.get(key);
        if (v.containsKey(Parser.BGZ + "." + key)) return v.get(Parser.BGZ + "." + key);
        return v.get(Parser.TIP + "." + key);
    }

    /** يرجع true لو لقى سعر وحفظه كقراية (يعني القروب مختار). */
    static boolean handle(Context c, String pkg, String rawTitle, List<String> texts) {
        String title = cleanTitle(rawTitle);
        if (title.isEmpty()) return false;
        Map<String, Double> v = null;
        for (String t : texts) {
            if (Parser.foreignHits(t) > 0) continue;
            Map<String, Double> m = Parser.parseCities(t);
            if (!m.isEmpty()) { v = m; break; }
        }
        if (v == null) return false;
        long now = System.currentTimeMillis();
        StringBuilder pv = new StringBuilder();
        Double cash = first(v, Parser.USD), chq = first(v, Parser.CHQ);
        if (cash != null) pv.append("كاش ").append(Notify.f2(cash));
        if (chq != null) pv.append(pv.length() > 0 ? " · " : "").append("صك ").append(Notify.f2(chq));
        if (pv.length() == 0) pv.append("أسعار عملات");
        Store.addSeen(c, pkg, title, now, pv.toString());
        String id = "grp:" + pkg + "|" + title;
        Store.Source s = Store.source(c, id);
        if (s == null || !s.on) return false;
        Store.saveReading(c, new Agg.Reading(id, now, v), true);
        Refresh.recompute(c);
        return true;
    }
}
