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
        APPS.put("com.facebook.orca", "ماسنجر");
        APPS.put("com.viber.voip", "فايبر");
    }
    private static final Map<String, String> KEYS = new HashMap<>();
    static {
        KEYS.put("com.whatsapp", "wa");
        KEYS.put("com.whatsapp.w4b", "wa");
        KEYS.put("org.telegram.messenger", "tg");
        KEYS.put("com.facebook.orca", "ms");
        KEYS.put("com.viber.voip", "vb");
    }

    private Store store;
    private String activePkg;

    @Override
    public void onListenerConnected() {
        store = new Store(this);
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (store == null) store = new Store(this);
        String pkg = sbn.getPackageName();
        if (!APPS.containsKey(pkg)) return;
        if (!isOngoingCall(sbn)) return;
        if (!store.recordApp(KEYS.get(pkg), true)) return;
        if (CallEngine.get(this).isRecording()) return;

        String name = contactName(sbn);
        activePkg = pkg;
        final String appLabel = APPS.get(pkg);
        // المسار المفضّل: shell (VOICE_COMMUNICATION) — يستبعد الرنين ويلتقط صوت المكالمة
        if (store.useAdbLine()) {
            appName = name; appLabelStr = appLabel; appStart = System.currentTimeMillis(); appViaAdb = false;
            String stamp = (String) android.text.format.DateFormat.format("yyyyMMdd_HHmmss", appStart);
            appDevicePath = "/data/local/tmp/sada_app_" + stamp + ".wav";
            appLocalPath = new java.io.File(store.recDir(), "rec_app_" + stamp + ".wav").getAbsolutePath();
            new Thread(() -> {
                if (AdbRec.ensureConnected(this) && AdbRec.startApp(this, appDevicePath)) {
                    appViaAdb = true;
                    Diag.log(this, appLabel, "بدأ تسجيل مكالمة تطبيق عبر shell");
                } else {
                    // رجوع للمايك إن تعذّر ADB
                    Diag.log(this, appLabel, "تعذّر ADB — تسجيل بالمايك");
                    CallEngine.get(this).onCallStart("app:" + pkg, name, null, appLabel, null, true);
                }
            }).start();
            return;
        }
        CallEngine.get(this).onCallStart("app:" + pkg, name, null, appLabel, null, true);
    }

    private volatile boolean appViaAdb;
    private String appDevicePath, appLocalPath, appName, appLabelStr;
    private long appStart;

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        String pkg = sbn.getPackageName();
        if (!APPS.containsKey(pkg)) return;
        if (!pkg.equals(activePkg)) return;
        activePkg = null;
        if (appViaAdb) {
            appViaAdb = false;
            final String localPath = appLocalPath, name = appName, label = appLabelStr;
            final long start = appStart;
            new Thread(() -> {
                java.io.File lf = new java.io.File(localPath);
                AdbRec.stopAndPull(this, lf);
                AdbRec.saveRec(this, lf, name, null, label, null, true, start);
            }).start();
            return;
        }
        CallEngine.get(this).onCallEnd("app:" + pkg);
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

    /** يميّز إشعار مكالمة جارية **بعد الرد** (لتفادي تسجيل نغمة الرنين). */
    private boolean isOngoingCall(StatusBarNotification sbn) {
        Notification n = sbn.getNotification();
        if (n == null) return false;
        String text = notifText(n).toLowerCase();
        for (String bad : NOT_CALL) if (text.contains(bad)) return false;

        boolean isCall = Notification.CATEGORY_CALL.equals(n.category);
        if (!isCall) {
            boolean ongoing = (n.flags & Notification.FLAG_ONGOING_EVENT) != 0;
            if (!ongoing) return false;
            for (String hint : CALL_HINTS) if (text.contains(hint)) { isCall = true; break; }
        }
        if (!isCall) return false;

        // تم الرد؟ أقوى إشارة: عرض مؤقّت مدة المكالمة (chronometer)
        boolean answered = n.extras != null && n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false);
        if (!answered) {
            // غير ذلك: نعتبرها مردودة فقط إن لم تكن نصوص رنين/اتصال جارٍ
            boolean ringing = false;
            for (String r : RINGING_HINTS) if (text.contains(r)) { ringing = true; break; }
            answered = !ringing;
        }
        return answered;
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
