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
        APPS.put("com.imo.android.imoim", "إيمو");
        APPS.put("com.imo.android.imoimbeta", "إيمو");
        APPS.put("com.imo.android.imoimhd", "إيمو");
        APPS.put("org.thoughtcrime.securesms", "سيجنال");
        APPS.put("im.thebot.messenger", "بوتيم");
        APPS.put("us.zoom.videomeetings", "زووم");
        APPS.put("com.google.android.apps.tachyon", "قوقل ميت");
        APPS.put("com.google.android.apps.meetings", "قوقل ميت");
        APPS.put("com.skype.raider", "سكايب");
        APPS.put("com.microsoft.teams", "تيمز");
        APPS.put("com.instagram.android", "إنستغرام");
        APPS.put("com.discord", "ديسكورد");
        APPS.put("com.snapchat.android", "سناب شات");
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

    /**
     * من أي نسخة جات المكالمة: «أعمال» (واتساب للأعمال)، «المكرّر» (نسخة ماسنجر المزدوج في سامسونج،
     * تشتغل كمستخدم ثاني رقمه 95 تقريباً)، وإلا «العادي».
     */
    static String variant(StatusBarNotification sbn) {
        String pkg = sbn.getPackageName();
        boolean biz = pkg.endsWith(".w4b") || pkg.endsWith(".business");
        int user = 0;
        try { user = sbn.getUser().getIdentifier(); } catch (Throwable ignore) {}
        int me = 0;
        try { me = android.os.Process.myUserHandle().hashCode(); } catch (Throwable ignore) {}
        boolean dual = user != me && user >= 0;
        return variantLabel(biz, dual);
    }

    static String variantLabel(boolean biz, boolean dual) {
        if (biz && dual) return "أعمال المكرّر";
        if (biz) return "أعمال";
        if (dual) return "المكرّر";
        return "العادي";
    }

    /** التطبيقات اللي يعرف مكالماتها (باسمها العربي): للإعدادات والاختبارات. */
    static Map<String, String> apps() { return APPS; }

    /** مكالمة فيديو؟ من CallStyle نفسه أو من كلام الإشعار. */
    static boolean isVideo(Notification n, String text) {
        if (n != null && n.extras != null && n.extras.getBoolean("android.callIsVideo", false)) return true;
        String t = text == null ? "" : text.toLowerCase(java.util.Locale.ROOT);
        return t.contains("video") || t.contains("فيديو") || t.contains("مرئية") || t.contains("مرئي") || t.contains("meeting") || t.contains("اجتماع");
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
        String key = KEYS.containsKey(pkg) ? KEYS.get(pkg) : APPS.get(pkg);
        if (!store.recordApp(key, true)) return;
        String name = bestName(n);
        final String appLabel = APPS.get(pkg);
        final String variant = variant(sbn);
        if (CallEngine.get(this).isRecording()) {
            // تسجيل بدا كـ«خط» لأن التطبيق دخّل مكالمته في نظام الاتصال: نحوّلوه لمكالمة التطبيق
            if (CallEngine.get(this).adoptLine("app:" + pkg, appLabel, name)) {
                activePkg = pkg;
                AppCallWatch.begin(pkg, now);
                CallEngine.get(this).setAppVariant("app:" + pkg, variant);
                if (isVideo(n, notifText(n))) CallEngine.get(this).markVideo("app:" + pkg);
                track(n, now);
            }
            return;
        }
        activePkg = pkg;
        // التسجيل يبدأ من أول إشعار (حتى لو رنين)، والرنين يتقص في الآخر حسب لحظة الرد
        AppCallWatch.begin(pkg, now);
        boolean incoming = AppCallWatch.classify(notifText(n), false, callType(n), actions(n)) == AppCallWatch.RINGING
                && (callType(n) == 1 || hasAnswerAction(n) || notifText(n).contains("وارد") || notifText(n).toLowerCase().contains("incoming"));
        CallEngine.get(this).onCallStart("app:" + pkg, name != null ? name : "مكالمة " + appLabel, null, appLabel, null, incoming);
        CallEngine.get(this).setAppVariant("app:" + pkg, variant);
        if (isVideo(n, notifText(n))) CallEngine.get(this).markVideo("app:" + pkg);
        track(n, now);
    }

    private void track(Notification n, long now) {
        boolean chrono = n.extras != null && n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false);
        int type = callType(n);
        String[] acts = actions(n);
        String text = notifText(n);
        int state = AppCallWatch.classify(text, chrono, type, acts);
        String snap = "«" + text.trim() + "» عدّاد=" + chrono + " نوع=" + type + " أزرار=" + java.util.Arrays.toString(acts);
        String nm = bestName(n);
        if (nm != null && activePkg != null) CallEngine.get(this).updateName("app:" + activePkg, nm);
        if (activePkg != null && isVideo(n, text)) CallEngine.get(this).markVideo("app:" + activePkg);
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
            "in call", "incoming call", "جارية", "اتصال وارد", "مكالمة صوتية", "مكالمة فيديو",
            "meeting in progress", "in meeting", "اجتماع جار", "مكالمة مرئية"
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

    // كلمات عامة مش اسم شخص (عنوان/نص إشعار المكالمة)
    private static final String[] GENERIC = {
            "واتساب", "whatsapp", "تيلجرام", "تيليجرام", "telegram", "ماسنجر", "messenger", "فايبر", "viber",
            "مكالمة", "call", "voice", "video", "صوتية", "فيديو", "جارية", "واردة", "صادرة", "جارٍ", "جاري", "يرن",
            "ringing", "calling", "ongoing", "incoming", "outgoing", "connecting", "ending", "انتهت"
    };

    static boolean isGenericName(CharSequence cs) {
        if (cs == null) return true;
        String t = cs.toString().trim().toLowerCase(java.util.Locale.ROOT);
        if (t.isEmpty()) return true;
        for (String g : GENERIC) if (t.contains(g)) return true;
        return false;
    }

    /**
     * اسم الطرف الثاني من إشعار المكالمة: الشخص في CallStyle، وإلا العنوان، وإلا النص
     * (اللي مش كلام عام زي «مكالمة صوتية»). لو طلع رقم: اسمه من جهات الاتصال.
     */
    private String bestName(Notification n) {
        if (n == null || n.extras == null) return null;
        Bundle b = n.extras;
        java.util.List<CharSequence> cands = new java.util.ArrayList<>();
        try {
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                android.app.Person p = b.getParcelable("android.callPerson");
                if (p != null) cands.add(p.getName());
                java.util.ArrayList<android.app.Person> people = b.getParcelableArrayList(Notification.EXTRA_PEOPLE_LIST);
                if (people != null) for (android.app.Person x : people) if (x != null) cands.add(x.getName());
            }
        } catch (Throwable ignore) {}
        cands.add(b.getCharSequence(Notification.EXTRA_TITLE));
        cands.add(b.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE));
        cands.add(b.getCharSequence(Notification.EXTRA_TEXT));
        for (CharSequence c : cands) {
            if (isGenericName(c)) continue;
            String nm = c.toString().trim();
            if (nm.replaceAll("[\\s+\\-()]", "").matches("\\d{6,}")) {
                String looked = Contacts.nameFor(this, nm);
                return looked != null ? looked : nm;
            }
            if (!nm.matches(".*\\p{L}.*")) continue;   // عدّاد أو رموز، مش اسم
            return nm;
        }
        return null;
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
