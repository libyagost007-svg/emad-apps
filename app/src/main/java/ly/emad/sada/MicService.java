package ly.emad.sada;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.telephony.PhoneStateListener;
import android.telephony.TelephonyManager;
import android.text.TextUtils;

import androidx.core.app.NotificationCompat;

/**
 * خدمة أمامية بنوع «ميكروفون». وجودها يمنح التطبيق حقّ التقاط صوت المكالمة في الخلفية
 * (بدونها يرجع التسجيل صامتًا على أندرويد 14+). تراقب أيضًا حالة مكالمات الخط.
 */
public class MicService extends Service {

    public static final String CHANNEL = "sada_mic";
    private static final int NOTIF_ID = 7701;

    private Store store;
    private TelephonyManager tm;
    private PhoneStateListener listener;
    private boolean lineRecording;
    private String lastNumber;
    private boolean lastIncoming;

    @Override
    public void onCreate() {
        super.onCreate();
        store = new Store(this);
        store.migrateV80();
        createChannel();
        inst = this;
        // 0.91: مع «الموصّل» مفعّل ما فيش أي إشعار — النظام نفسه يبقي التطبيق شغّال ويعفيه من كتم المايك.
        // بدون الموصّل نحتاجوا خدمة أمامية (وإشعارها) وإلا أندرويد يوقف المراقبة.
        if (!CallConnectorService.connected) startAsForeground();
        Diag.log(this, "خدمة", CallConnectorService.connected ? "المراقبة شغالة بدون إشعار (الموصّل مفعّل)" : "المراقبة شغالة بإشعار (الموصّل مش مفعّل)");
        watchPhone();
    }

    private void startAsForeground() {
        Notification n = new NotificationCompat.Builder(this, CHANNEL)
                .setContentTitle("صدى")
                .setContentText("مراقبة المكالمات للتسجيل التلقائي")
                .setSmallIcon(R.drawable.ic_launcher_fg)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setOngoing(true)
                .build();
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            } else {
                startForeground(NOTIF_ID, n);
            }
        } catch (Exception ignore) {}
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "مراقبة المكالمات",
                    NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    @SuppressWarnings("deprecation")
    private void watchPhone() {
        tm = (TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
        if (tm == null) return;
        listener = new PhoneStateListener() {
            @Override public void onCallStateChanged(int state, String number) {
                handleLine(state, number);
            }
        };
        try { tm.listen(listener, PhoneStateListener.LISTEN_CALL_STATE); } catch (Exception ignore) {}
    }

    private void handleLine(int state, String number) {
        switch (state) {
            case TelephonyManager.CALL_STATE_RINGING:
                lastNumber = number;
                lastIncoming = true;
                break;
            case TelephonyManager.CALL_STATE_OFFHOOK:
                if (!store.recordLine()) return;
                if (lineRecording) return;
                // واتساب وغيره صاروا يدخّلوا مكالماتهم في نظام الاتصال (Telecom) فأندرويد يقول «مكالمة»
                // حتى وهي مش من الشريحة. قبل 1.00 كنا نسجلوها «خط». توا: نسألوا نظام الاتصال هل فيه مكالمة شريحة فعلاً.
                if (!isSimCall()) {
                    Diag.log(this, "خط", "مكالمة تطبيق مرّت على نظام الاتصال (مش شريحة) — نخلّوها لكاشف التطبيقات");
                    return;
                }
                if (number != null && !number.isEmpty()) lastNumber = number;
                boolean incoming = lastIncoming;
                lineRecording = true;
                // طريقة كيوب/ACR: «الموصّل» + مصدر التعرف على الصوت. الوارد يبدأ لحظة الرد،
                // والصادر من الطلب ويتقص الرنين في الآخر (CallWatch). بدون ADB ولا Shizuku ولا تصحيح لاسلكي.
                Diag.log(this, "خط", "بدأت مكالمة خط (" + (incoming ? "وارد" : "صادر") + ")");
                if (!incoming) CallWatch.beginOutgoing(); else CallWatch.end();
                String who = Contacts.nameFor(this, lastNumber);
                CallEngine.get(this).onCallStart("line", TextUtils.isEmpty(who) ? lastNumber : who, lastNumber, "خط", "خط التجوال", incoming, false);
                break;
            case TelephonyManager.CALL_STATE_IDLE:
                if (lineRecording) {
                    lineRecording = false;
                    CallEngine.get(this).onCallEnd("line");
                }
                lineRecording = false;
                lastNumber = null;
                lastIncoming = false;
                break;
        }
    }

    /** فيه مكالمة شريحة حقيقية؟ (مكالمات التطبيقات المدارة ذاتياً ما تحسبش). نعاود نسأل شوية لو الجواب لا. */
    private boolean isSimCall() {
        // نظام الاتصال هو الحكم: مكالمة شريحة = isInManagedCall. (قبل 1.04 كنا نرفضوا الخط لو فيه اسم تطبيق
        // معلّق من مكالمة واتساب قديمة ما تسكّرتش صح، فتنضاع مكالمات الخط اللي بعدها.)
        for (int i = 0; i < 4; i++) {
            Boolean m = managedCall(this);
            if (m == null || m) return true;   // ما نعرفوش ← نسجلوا كالعادة
            try { Thread.sleep(150); } catch (InterruptedException e) { break; }
        }
        return false;
    }

    /** TelecomManager.isInManagedCall: مكالمة شريحة/مشغل. null لو ما نقدروش نعرفوا. */
    static Boolean managedCall(Context c) {
        try {
            android.telecom.TelecomManager t = (android.telecom.TelecomManager) c.getSystemService(Context.TELECOM_SERVICE);
            if (t == null) return null;
            return t.isInManagedCall();
        } catch (Throwable e) { return null; }
    }

    static volatile MicService inst;
    private static volatile boolean fgRequested;

    public static void start(Context c) {
        try {
            Intent it = new Intent(c, MicService.class);
            boolean ok = false;
            if (CallConnectorService.connected || Build.VERSION.SDK_INT < 26) {
                try { c.startService(it); ok = true; } catch (Exception e) { Diag.log(c, "خدمة", "تشغيل بدون إشعار ما زبطش: " + e.getClass().getSimpleName()); }
            }
            if (!ok) { fgRequested = true; c.startForegroundService(it); }
        } catch (Exception ignore) {}
        quietIfConnector(c);
    }

    /** لو «الموصّل» اشتغل والخدمة كانت بإشعار: نشيلوا الإشعار. */
    static void quietIfConnector(Context c) {
        MicService s = inst;
        if (s != null && CallConnectorService.connected) {
            try {
                if (Build.VERSION.SDK_INT >= 24) s.stopForeground(STOP_FOREGROUND_REMOVE); else s.stopForeground(true);
            } catch (Throwable ignore) {}
        }
    }

    /** «الموصّل» انطفى: نرجعوا للإشعار حتى ما يوقفش أندرويد المراقبة. */
    static void loudIfNoConnector() {
        MicService s = inst;
        if (s != null && !CallConnectorService.connected) { try { s.startAsForeground(); } catch (Throwable ignore) {} }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        // بدأت كخدمة أمامية: لازم إشعار خلال ثواني وإلا أندرويد يقفل التطبيق، وبعدها نشيلوه لو الموصّل مفعّل
        if (fgRequested) { fgRequested = false; startAsForeground(); quietIfConnector(this); }
        return START_STICKY;
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onDestroy() {
        inst = null;
        try { if (tm != null && listener != null) tm.listen(listener, PhoneStateListener.LISTEN_NONE); } catch (Exception ignore) {}
        super.onDestroy();
    }
}
