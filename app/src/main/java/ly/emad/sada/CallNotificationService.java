package ly.emad.sada;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;

import java.util.HashMap;
import java.util.Map;

/**
 * يلتقط مكالمات تطبيقات المراسلة من إشعاراتها الجارية (واتساب/تيلجرام/ماسنجر/فايبر)،
 * ويبدأ/يوقف التسجيل عبر CallEngine.
 */
public class CallNotificationService extends NotificationListenerService {

    private static final Map<String, String> APPS = new HashMap<>();
    static {
        APPS.put("com.whatsapp", "واتساب");
        APPS.put("com.whatsapp.w4b", "واتساب");
        APPS.put("org.telegram.messenger", "تيلجرام");
        APPS.put("org.telegram.messenger.web", "تيلجرام");
        APPS.put("com.facebook.orca", "ماسنجر");
        APPS.put("com.viber.voip", "فايبر");
    }
    private static final Map<String, String> KEYS = new HashMap<>();
    static {
        KEYS.put("com.whatsapp", "wa");
        KEYS.put("com.whatsapp.w4b", "wa");
        KEYS.put("org.telegram.messenger", "tg");
        KEYS.put("org.telegram.messenger.web", "tg");
        KEYS.put("com.facebook.orca", "ms");
        KEYS.put("com.viber.voip", "vb");
    }

    private Store store;
    @Override
    public void onListenerConnected() {
        store = new Store(this);
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (store == null) store = new Store(this);
        String pkg = sbn.getPackageName();
        if (!APPS.containsKey(pkg)) return;
        Notification n = sbn.getNotification();
        if (!isCallNotification(n)) return;
        long now = System.currentTimeMillis();

        // مكالمة شغّالة لنفس التطبيق: بس نحدّثوا حالة الرد
        if (AppCallWatch.active(pkg) && pkg.equals(activePkg)) {
            track(n, now);
            return;
        }
        if (!store.recordApp(KEYS.get(pkg), true)) return;
        if (CallEngine.get(this).isRecording()) return;

        String name = contactName(sbn);
        activePkg = pkg;
        final String appLabel = APPS.get(pkg);
        // التسجيل يبدأ من أول إشعار (حتى لو رنين)، والرنين يتقص في الآخر حسب لحظة الرد
        AppCallWatch.begin(pkg, now);
        boolean incoming = AppCallWatch.classify(notifText(n), false, callType(n), actions(n)) == AppCallWatch.RINGING
                && (callType(n) == 1 || hasAnswerAction(n) || notifText(n).contains("وارد") || notifText(n).toLowerCase().contains("incoming"));
        CallEngine.get(this).onCallStart("app:" + pkg, name, null, appLabel, null, incoming);
        track(n, now);
    }

    private void track(Notification n, long now) {
        boolean chrono = n.extras != null && n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false);
        int type = callType(n);
        String[] acts = actions(n);
        String text = notifText(n);
        int state = AppCallWatch.classify(text, chrono, type, acts);
        String snap = "«" + text.trim() + "» عدّاد=" + chrono + " نوع=" + type + " أزرار=" + java.util.Arrays.toString(acts);
        AppCallWatch.update(this, state, chrono, n.when, now, snap);
    }

    private static int callType(Notification n) {
        return n.extras == null ? 0 : n.extras.getInt("android.callType", 0);
    }

    private static String[] actions(Notification n) {
        if (n.actions == null) return new String[0];
        String[] a = new String[n.actions.length];
        for (int i = 0; i < a.length; i++) a[i] = n.actions[i].title == null ? "" : n.actions[i].title.toString();
        return a;
    }

    private static boolean hasAnswerAction(Notification n) {
        return AppCallWatch.classify("", false, 0, actions(n)) == AppCallWatch.RINGING;
    }

    private String activePkg;
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        String pkg = sbn.getPackageName();
        if (!APPS.containsKey(pkg)) return;
        if (!pkg.equals(activePkg)) return;
        // واتساب يشيل إشعار «مكالمة واردة» ويحط إشعار «مكالمة جارية» لما ترد: نستنوا شوية قبل ما نقفلوا
        main.postDelayed(() -> {
            if (!pkg.equals(activePkg)) return;
            if (stillInCall(pkg)) return;
            activePkg = null;
            CallEngine.get(this).onCallEnd("app:" + pkg);
        }, 1500);
    }

    private boolean stillInCall(String pkg) {
        try {
            StatusBarNotification[] all = getActiveNotifications();
            if (all != null) for (StatusBarNotification x : all)
                if (pkg.equals(x.getPackageName()) && isCallNotification(x.getNotification())) return true;
        } catch (Throwable ignore) {}
        return false;
    }

    // كلمات تدل على مكالمة فعلية (دقيقة، لتفادي إشعارات مثل النسخ الاحتياطي)
    private static final String[] CALL_HINTS = {
            "مكالمة", "calling", "ongoing call", "voice call", "video call",
            "in call", "incoming call", "جارية", "اتصال وارد", "مكالمة صوتية", "مكالمة فيديو"
    };
    // كلمات تستبعد الإشعار صراحةً (نسخ احتياطي، رسائل… ليست مكالمات)
    private static final String[] NOT_CALL = {
            "نسخ احتياطي", "النسخ الاحتياطي", "backup", "backing up", "restore",
            "رسالة", "message", "تحديث", "updating", "downloading", "تنزيل"
    };

    // كلمات تدل على مكالمة لم تُردّ بعد (رنين/جارٍ الاتصال) — لا نسجّلها حتى الرد
    private static final String[] RINGING_HINTS = {
            "واردة", "incoming", "ringing", "يرن", "جارٍ الاتصال", "جاري الاتصال",
            "calling", "تصل", "مكالمة واردة"
    };

    /** إشعار مكالمة (رنين أو جارية)، مش نسخ احتياطي ولا رسالة. */
    private boolean isCallNotification(Notification n) {
        if (n == null) return false;
        String text = notifText(n).toLowerCase();
        for (String bad : NOT_CALL) if (text.contains(bad)) return false;
        if (Notification.CATEGORY_CALL.equals(n.category)) return true;
        boolean ongoing = (n.flags & Notification.FLAG_ONGOING_EVENT) != 0;
        if (!ongoing) return false;
        for (String hint : CALL_HINTS) if (text.contains(hint)) return true;
        return false;
    }

    private String contactName(StatusBarNotification sbn) {
        Notification n = sbn.getNotification();
        if (n == null || n.extras == null) return "مكالمة";
        CharSequence t = n.extras.getCharSequence(Notification.EXTRA_TITLE);
        if (!TextUtils.isEmpty(t)) return t.toString();
        return "مكالمة";
    }

    private String notifText(Notification n) {
        Bundle b = n.extras;
        if (b == null) return "";
        StringBuilder sb = new StringBuilder();
        CharSequence t = b.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence x = b.getCharSequence(Notification.EXTRA_TEXT);
        CharSequence s = b.getCharSequence(Notification.EXTRA_SUB_TEXT);
        if (t != null) sb.append(t).append(' ');
        if (x != null) sb.append(x).append(' ');
        if (s != null) sb.append(s);
        return sb.toString();
    }
}
