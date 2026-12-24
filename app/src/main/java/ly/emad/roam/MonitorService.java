package ly.emad.roam;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.telephony.ServiceState;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * مراقبة التغطية (رَصَد مدمج): خدمة أمامية تتابع حالة الشبكة لكل خط،
 * فتنبّه بصوت/اهتزاز مميّز عند فقدان التغطية وعند عودتها، وتسجّل كل انقطاع.
 */
public class MonitorService extends Service {
    static final String CH = "roam_monitor";
    static final int NID = 7801;
    public static volatile boolean running;

    private final List<TelephonyCallback> callbacks = new ArrayList<>();
    private final List<TelephonyManager> managers = new ArrayList<>();

    // حالة كل خط (داخل الذاكرة): null = غير معروفة بعد
    private static final Map<String, Boolean> state = new HashMap<>();
    private static final Map<String, Long> lostAt = new HashMap<>();

    static void start(Context c) {
        Intent i = new Intent(c, MonitorService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
        } catch (RuntimeException ignored) { }
    }

    static void stop(Context c) {
        try { c.stopService(new Intent(c, MonitorService.class)); } catch (RuntimeException ignored) { }
    }

    @Override public void onCreate() {
        super.onCreate();
        running = true;
        self = this;
        channel();
        startForegroundSafe();
        hook();
        hookData();
        BaqaCheck.Watch.start(this);
    }

    /** «باقتي»: لما سامسونج يبدّل خط البيانات (حتى مؤقتًا وانت في مكالمة) نسجّلوه في وقته. */
    private TelephonyCallback dataCb;
    private TelephonyManager dataTm;

    private void hookData() {
        if (Build.VERSION.SDK_INT < 31) return;
        try {
            dataTm = getSystemService(TelephonyManager.class);
            final Context app = getApplicationContext();
            dataCb = new DataCb(app);
            dataTm.registerTelephonyCallback(getMainExecutor(), dataCb);
        } catch (RuntimeException e) { dataCb = null; }
    }

    private static final class DataCb extends TelephonyCallback implements TelephonyCallback.ActiveDataSubscriptionIdListener {
        private final Context c;
        DataCb(Context c) { this.c = c; }
        @Override public void onActiveDataSubscriptionIdChanged(int subId) {
            if (subId >= 0) BaqaStore.mark(c, subId, BaqaStats.subName(c, subId), System.currentTimeMillis());
        }
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        startForegroundSafe();
        return START_STICKY;
    }

    @Override public void onDestroy() {
        running = false;
        ly.emad.idara.Fg.refresh(this);
        for (int k = 0; k < callbacks.size(); k++) {
            try { managers.get(k).unregisterTelephonyCallback(callbacks.get(k)); } catch (RuntimeException ignored) { }
        }
        callbacks.clear(); managers.clear();
        if (dataCb != null) { try { dataTm.unregisterTelephonyCallback(dataCb); } catch (RuntimeException ignored) { } dataCb = null; }
        BaqaCheck.Watch.stop(this);
        synchronized (state) { state.clear(); lostAt.clear(); }
        if (self == this) self = null;
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }

    private void channel() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(CH, "مراقبة التغطية", NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("يُبقي رَصَد يراقب تغطية خطوطك");
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
    }

    private void startForegroundSafe() {
        try {
            // «إدارة»: إشعار واحد مشترك مع مراقبة سُبات
            Notification n = ly.emad.idara.Fg.notif(this);
            if (Build.VERSION.SDK_INT >= 34)
                startForeground(ly.emad.idara.Fg.ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            else startForeground(ly.emad.idara.Fg.ID, n);
        } catch (RuntimeException ignored) { }
    }

    private Notification notif() {
        int out = MonitorStore.outagesToday(this);
        String txt = out == 0 ? "لا انقطاعات في آخر ٢٤ ساعة" : "انقطاعات آخر ٢٤ ساعة: " + out;
        PendingIntent pi = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, CH)
                .setSmallIcon(R.drawable.ic_tile)
                .setContentTitle("رَصَد — مراقبة التغطية نشطة")
                .setContentText(txt)
                .setOngoing(true)
                .setContentIntent(pi)
                .build();
    }

    void refreshNotif() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        ly.emad.idara.Fg.refresh(this);
    }

    /** يربط مُستمِعًا لكل خط مفعّل. */
    private void hook() {
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return;
        if (Build.VERSION.SDK_INT < 31) return; // المراقبة تحتاج أندرويد 12+ (TelephonyCallback)
        try {
            SubscriptionManager sm = getSystemService(SubscriptionManager.class);
            TelephonyManager base = getSystemService(TelephonyManager.class);
            List<SubscriptionInfo> act = sm.getActiveSubscriptionInfoList();
            if (act == null) return;
            for (SubscriptionInfo s : act) {
                final String name = lineName(s);
                if (name.isEmpty()) continue;
                TelephonyManager tm = base.createForSubscriptionId(s.getSubscriptionId());
                Cb cb = new Cb(getApplicationContext(), name);
                tm.registerTelephonyCallback(getMainExecutor(), cb);
                managers.add(tm); callbacks.add(cb);
            }
        } catch (RuntimeException ignored) { }
    }

    private static String lineName(SubscriptionInfo s) {
        String n = s.getDisplayName() == null ? "" : GuardService.norm(s.getDisplayName());
        if (n.isEmpty() && s.getCarrierName() != null) n = GuardService.norm(s.getCarrierName());
        return n;
    }

    /** مُستمِع التغطية لخط واحد. */
    private static final class Cb extends TelephonyCallback implements TelephonyCallback.ServiceStateListener {
        private final Context c;
        private final String line;
        Cb(Context c, String line) { this.c = c; this.line = line; }
        @Override public void onServiceStateChanged(ServiceState ss) {
            boolean in = ss != null && ss.getState() == ServiceState.STATE_IN_SERVICE;
            transition(c, line, in, System.currentTimeMillis());
            if (MonitorService.self != null) MonitorService.self.refreshNotif();
        }
    }

    static volatile MonitorService self;

    /**
     * منطق الانتقال (قابل للاختبار مباشرةً): يسجّل الفقدان والعودة ويشغّل التنبيه المناسب.
     * أول قراءة لكل خط تُسجَّل فقط دون تنبيه.
     */
    static void transition(Context c, String line, boolean inService, long now) {
        Boolean prev;
        synchronized (state) {
            prev = state.get(line);
            state.put(line, inService);
            if (prev == null) return; // أول قراءة: لا تنبيه
            if (prev == inService) return;
            if (!inService) lostAt.put(line, now);
        }
        if (!inService) {
            MonitorStore.add(c, new MonitorStore.Event(line, true, now, 0));
            Tones.loss(c);
        } else {
            long lost;
            synchronized (state) { Long l = lostAt.remove(line); lost = l == null ? now : l; }
            long dur = Math.max(0, (now - lost) / 1000);
            MonitorStore.add(c, new MonitorStore.Event(line, false, now, dur));
            Tones.back(c);
        }
    }

    /** للاختبارات فقط: يصفّر الحالة الداخلية. */
    static void resetState() {
        synchronized (state) { state.clear(); lostAt.clear(); }
    }
}
