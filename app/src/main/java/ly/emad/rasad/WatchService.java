package ly.emad.rasad;

import android.app.KeyguardManager;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.telephony.AccessNetworkConstants;
import android.telephony.CellSignalStrength;
import android.telephony.NetworkRegistrationInfo;
import android.telephony.ServiceState;
import android.telephony.SignalStrength;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;

/**
 * الخدمة المستمرة: تسمع من النظام حالة كل خط مراقَب لحظة تغيّرها (بدون استنزاف البطارية:
 * النظام هو من ينبّهها)، وتطلق الإشارتين، وتسجّل، وتطلب الإرجاع التلقائي إن كان مفعّلًا.
 */
public class WatchService extends Service {
    static final int FIX_COOLDOWN_MS = 180_000;
    static final int FIX_MAX_ATTEMPTS = 3;

    /** حالة خط معروضة في الواجهة. */
    static final class LineState {
        int subId;
        String name = "";
        Monitor mon;
        int dbm = Outage.NO_DBM, level = -1;
        int attempts;
        long lastFixAt;
        boolean fixedByUs;
    }

    static volatile WatchService self;
    static final Map<Integer, LineState> STATES = new HashMap<>();

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Executor main = h::post;
    private final Map<Integer, TelephonyCallback> callbacks = new HashMap<>();
    private final Map<Integer, TelephonyManager> managers = new HashMap<>();
    private SubscriptionManager.OnSubscriptionsChangedListener subListener;
    private boolean ticking;
    private volatile boolean cycling;

    static void start(Context c) {
        Store.p(c).edit().putBoolean("on", true).apply();
        c.startForegroundService(new Intent(c, WatchService.class));
    }

    static void stop(Context c) {
        Store.p(c).edit().putBoolean("on", false).apply();
        c.stopService(new Intent(c, WatchService.class));
    }

    static boolean running() { return self != null; }

    @Override public void onCreate() {
        super.onCreate();
        self = this;
        Alerts.channels(this);
        Alerts.warmUp(this);
        startForeground(Alerts.ID_WATCH, Alerts.watching(this, "جارٍ التشغيل…", false),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        Store.closeStale(this, System.currentTimeMillis());
        IntentFilter f = new IntentFilter(Intent.ACTION_USER_PRESENT);
        f.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(screen, f, Context.RECEIVER_NOT_EXPORTED);
        try {
            SubscriptionManager sm = getSystemService(SubscriptionManager.class);
            subListener = new SubscriptionManager.OnSubscriptionsChangedListener() {
                @Override public void onSubscriptionsChanged() { h.post(WatchService.this::rebuild); }
            };
            sm.addOnSubscriptionsChangedListener(main, subListener);
        } catch (RuntimeException ignored) { }
        rebuild();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "rebuild".equals(intent.getAction())) rebuild();
        return START_STICKY;
    }

    @Override public void onDestroy() {
        self = null;
        h.removeCallbacksAndMessages(null);
        for (Map.Entry<Integer, TelephonyCallback> e : callbacks.entrySet()) unregister(e.getKey());
        callbacks.clear();
        try { unregisterReceiver(screen); } catch (RuntimeException ignored) { }
        try { getSystemService(SubscriptionManager.class).removeOnSubscriptionsChangedListener(subListener); }
        catch (RuntimeException ignored) { }
        synchronized (STATES) { STATES.clear(); }
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }

    /** يعيد بناء قائمة الخطوط المراقبة (عند تشغيل/إطفاء خط أو تغيير الاختيار). */
    void rebuild() {
        List<Lines.L> lines = Lines.active(this);
        Set<Integer> want = Lines.watched(this, lines);
        long now = System.currentTimeMillis();
        // خطوط لم تعد مراقبة أو انطفأت
        for (Integer id : new ArrayList<>(callbacks.keySet())) {
            if (!want.contains(id)) {
                unregister(id);
                callbacks.remove(id);
                LineState s;
                synchronized (STATES) { s = STATES.remove(id); }
                if (s != null && s.mon.update(Monitor.Reg.OFF, now) == Monitor.CANCELLED)
                    Store.close(this, s.name, now, Outage.FIX_OFF, s.attempts);
            }
        }
        for (Lines.L l : lines) {
            if (!want.contains(l.subId)) continue;
            LineState s;
            synchronized (STATES) {
                s = STATES.get(l.subId);
                if (s == null) {
                    s = new LineState();
                    s.subId = l.subId;
                    s.mon = new Monitor(Store.graceSec(this) * 1000L);
                    STATES.put(l.subId, s);
                }
                s.name = l.name;
                s.mon.setGrace(Store.graceSec(this) * 1000L);
            }
            if (!callbacks.containsKey(l.subId)) register(l.subId);
        }
        refreshNotification();
    }

    private void register(int subId) {
        try {
            TelephonyManager tm = getSystemService(TelephonyManager.class).createForSubscriptionId(subId);
            TelephonyCallback cb = new LineCallback(subId);
            tm.registerTelephonyCallback(main, cb);
            callbacks.put(subId, cb);
            managers.put(subId, tm);
        } catch (RuntimeException ignored) { }
    }

    private void unregister(int subId) {
        TelephonyManager tm = managers.remove(subId);
        TelephonyCallback cb = callbacks.get(subId);
        if (tm != null && cb != null) try { tm.unregisterTelephonyCallback(cb); } catch (RuntimeException ignored) { }
    }

    private final class LineCallback extends TelephonyCallback
            implements TelephonyCallback.ServiceStateListener, TelephonyCallback.SignalStrengthsListener {
        final int subId;
        LineCallback(int subId) { this.subId = subId; }

        @Override public void onServiceStateChanged(ServiceState ss) { onReg(subId, classify(ss), System.currentTimeMillis()); }

        @Override public void onSignalStrengthsChanged(SignalStrength sig) {
            LineState s;
            synchronized (STATES) { s = STATES.get(subId); }
            if (s == null) return;
            s.level = sig.getLevel();
            int dbm = Outage.NO_DBM;
            for (CellSignalStrength c : sig.getCellSignalStrengths()) {
                int d = c.getDbm();
                if (d != Integer.MAX_VALUE && d < 0 && d > -160) { dbm = d; break; }
            }
            // نحتفظ بآخر قراءة جيدة: عند الضياع تصبح القراءة فارغة ونريد ما قبلها
            if (dbm != Outage.NO_DBM) s.dbm = dbm;
        }
    }

    /** متصل = مسجّل للمكالمات أو للبيانات على الشبكة الخلوية. */
    static Monitor.Reg classify(ServiceState ss) {
        if (ss == null) return Monitor.Reg.OUT;
        int st = ss.getState();
        if (st == ServiceState.STATE_POWER_OFF) return Monitor.Reg.OFF;
        if (st == ServiceState.STATE_IN_SERVICE) return Monitor.Reg.IN;
        try {
            for (NetworkRegistrationInfo n : ss.getNetworkRegistrationInfoList()) {
                if (n.getTransportType() == AccessNetworkConstants.TRANSPORT_TYPE_WWAN
                        && (n.getDomain() & NetworkRegistrationInfo.DOMAIN_PS) != 0 && n.isRegistered())
                    return Monitor.Reg.IN;
            }
        } catch (RuntimeException ignored) { }
        return st == ServiceState.STATE_EMERGENCY_ONLY ? Monitor.Reg.EMERGENCY : Monitor.Reg.OUT;
    }

    void onReg(int subId, Monitor.Reg r, long now) {
        LineState s;
        synchronized (STATES) { s = STATES.get(subId); }
        if (s == null) return;
        // أثناء دورة وضع الطيران التي أطلقها رَصَد: الانطفاء متوقع، لا نعتبره إطفاء للخط
        if (r == Monitor.Reg.OFF && cycling) return;
        boolean wasOut = s.mon.isOut();
        int ev = s.mon.update(r, now);
        if (!wasOut && s.mon.isOut()) startTicking();
        handle(s, ev, now);
        refreshNotification();
    }

    private void handle(LineState s, int ev, long now) {
        if (ev == Monitor.LOST) {
            Outage o = new Outage();
            o.line = s.name;
            o.start = s.mon.outSince();
            o.emergency = s.mon.emergency();
            o.dbm = s.dbm;
            o.screenOff = !getSystemService(PowerManager.class).isInteractive();
            Store.add(this, o);
            s.attempts = 0; s.fixedByUs = false;
            Alerts.lost(this, s.name, s.mon.emergency());
        } else if (ev == Monitor.RESTORED) {
            long dur = s.mon.lastRestoredAt() - s.mon.lastLostAt();
            String fix = s.fixedByUs ? Outage.FIX_AIRPLANE : Outage.FIX_SELF;
            Store.close(this, s.name, now, fix, s.attempts);
            Alerts.restored(this, s.name, dur);
        } else if (ev == Monitor.CANCELLED) {
            Store.close(this, s.name, now, Outage.FIX_OFF, s.attempts);
        }
    }

    private void startTicking() {
        if (ticking) return;
        ticking = true;
        h.postDelayed(tick, 1000);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            long now = System.currentTimeMillis();
            boolean anyOut = false;
            List<LineState> all;
            synchronized (STATES) { all = new ArrayList<>(STATES.values()); }
            for (LineState s : all) {
                int ev = s.mon.tick(now);
                if (ev != Monitor.NONE) { handle(s, ev, now); refreshNotification(); }
                if (s.mon.isOut()) anyOut = true;
            }
            maybeFix(now, false);
            if (anyOut) h.postDelayed(this, 1000);
            else ticking = false;
        }
    };

    /** الإرجاع التلقائي: يقلب وضع الطيران عبر خدمة إمكانية الوصول، بحدود صارمة. */
    void maybeFix(long now, boolean screenJustOn) {
        if (cycling || !Store.autoFix(this) || !FixService.ready()) return;
        if (!getSystemService(PowerManager.class).isInteractive()) return; // يُعاد عند تشغيل الشاشة
        if (getSystemService(KeyguardManager.class).isKeyguardLocked()) return; // يُعاد بعد فتح القفل
        if (Settings.Global.getInt(getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) == 1) return;
        long after = Store.fixAfterSec(this) * 1000L;
        LineState target = null;
        synchronized (STATES) {
            for (LineState s : STATES.values()) {
                if (!s.mon.isLost() || s.attempts >= FIX_MAX_ATTEMPTS) continue;
                if (s.mon.outFor(now) < after) continue;
                if (now - s.lastFixAt < FIX_COOLDOWN_MS) continue;
                target = s;
                break;
            }
        }
        if (target == null) return;
        final LineState t = target;
        t.attempts++;
        t.lastFixAt = now;
        cycling = true;
        FixService.cycle(Store.airHoldSec(this) * 1000L, res -> h.post(() -> {
            // نترك للمودم ٢٠ ثانية ليعيد التسجيل قبل أن نسمح بانطفاء يُحسب
            h.postDelayed(() -> cycling = false, 20_000);
            if (res.ok) t.fixedByUs = true;
            refreshNotification();
        }));
    }

    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            h.postDelayed(() -> maybeFix(System.currentTimeMillis(), true), 1200);
        }
    };

    void refreshNotification() {
        StringBuilder sb = new StringBuilder();
        boolean bad = false;
        long now = System.currentTimeMillis();
        synchronized (STATES) {
            for (LineState s : STATES.values()) {
                if (sb.length() > 0) sb.append("  ·  ");
                Monitor.Reg r = s.mon.reg();
                if (s.mon.isLost()) { bad = true; sb.append(s.name).append(" ✕ ").append(Diagnosis.dur(s.mon.outFor(now))); }
                else if (r == Monitor.Reg.OFF) sb.append(s.name).append(" مطفأ");
                else if (r == null) sb.append(s.name).append(" …");
                else sb.append(s.name).append(" ✓");
            }
        }
        if (sb.length() == 0) sb.append(Lines.allowed(this) ? "لا يوجد خط مختار للمراقبة" : "يحتاج إذن قراءة حالة الهاتف");
        try { getSystemService(NotificationManager.class).notify(Alerts.ID_WATCH, Alerts.watching(this, sb.toString(), bad)); }
        catch (RuntimeException ignored) { }
    }

    static List<LineState> snapshot() {
        synchronized (STATES) { return new ArrayList<>(STATES.values()); }
    }
}
