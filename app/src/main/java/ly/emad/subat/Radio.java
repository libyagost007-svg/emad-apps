package ly.emad.subat;

import android.Manifest;
import android.app.usage.NetworkStats;
import android.app.usage.NetworkStatsManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.telephony.SignalStrength;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * الاتصالات بلا تصحيح لاسلكي: يسجّل تغيّر الإشارة لكل خط (حدث، مش فحص متكرر) والمكالمات،
 * ويقرأ حجم بيانات الخط والواي فاي من أندرويد. يكفيه إذن سجل الاستخدام، و«حالة الهاتف» لتفصيل الخطين.
 */
final class Radio {
    private Radio() { }

    private static final Executor EX = Executors.newSingleThreadExecutor();
    private static final List<Object> held = new ArrayList<>();
    private static final long KEEP = 3 * Engine.DAY;

    static SharedPreferences log(Context c) { return c.getSharedPreferences("radio", Context.MODE_PRIVATE); }

    static boolean phoneState(Context c) {
        return c.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED;
    }

    /** يبدأ الاستماع (مرة وحدة لكل تشغيل). */
    static synchronized void start(Context c) {
        if (!held.isEmpty() || Build.VERSION.SDK_INT < 31) return;
        Context a = c.getApplicationContext();
        TelephonyManager tm = a.getSystemService(TelephonyManager.class);
        if (tm == null) return;
        Map<Integer, String> subs = new HashMap<>();
        if (phoneState(a)) {
            try {
                List<SubscriptionInfo> l = a.getSystemService(SubscriptionManager.class).getActiveSubscriptionInfoList();
                if (l != null) for (SubscriptionInfo si : l) {
                    CharSequence n = si.getDisplayName() == null ? si.getCarrierName() : si.getDisplayName();
                    subs.put(si.getSubscriptionId(), "الخط " + (si.getSimSlotIndex() + 1) + (n == null ? "" : " (" + n + ")"));
                }
            } catch (SecurityException ignored) { }
        }
        if (subs.isEmpty()) subs.put(-1, "الخط");
        SharedPreferences.Editor ed = log(a).edit();
        for (Map.Entry<Integer, String> e : subs.entrySet()) ed.putString("label_" + e.getKey(), e.getValue());
        ed.apply();
        for (Map.Entry<Integer, String> e : subs.entrySet()) {
            final int sub = e.getKey();
            TelephonyManager t = sub == -1 ? tm : tm.createForSubscriptionId(sub);
            SignalCb cb = new SignalCb(a, sub);
            try { t.registerTelephonyCallback(EX, cb); held.add(cb); } catch (RuntimeException ignored) { }
            try { SignalStrength s = t.getSignalStrength(); if (s != null) put(a, "s:" + sub + ":" + s.getLevel()); } catch (RuntimeException ignored) { }
        }
        if (phoneState(a)) {
            CallCb cc = new CallCb(a);
            try { tm.registerTelephonyCallback(EX, cc); held.add(cc); } catch (RuntimeException ignored) { }
        }
    }

    /** بعد ما يسمح بحالة الهاتف: نعيد التسجيل باش يفصل الخطين. */
    static synchronized void restart(Context c) {
        TelephonyManager tm = c.getApplicationContext().getSystemService(TelephonyManager.class);
        for (Object o : held) try { tm.unregisterTelephonyCallback((TelephonyCallback) o); } catch (RuntimeException ignored) { }
        held.clear();
        start(c);
    }

    private static final class SignalCb extends TelephonyCallback implements TelephonyCallback.SignalStrengthsListener {
        final Context c; final int sub; int last = -9;
        SignalCb(Context c, int sub) { this.c = c; this.sub = sub; }
        @Override public void onSignalStrengthsChanged(SignalStrength s) {
            int lv = s == null ? 0 : s.getLevel();
            if (lv == last) return;
            last = lv;
            put(c, "s:" + sub + ":" + lv);
        }
    }

    private static final class CallCb extends TelephonyCallback implements TelephonyCallback.CallStateListener {
        final Context c; boolean on;
        CallCb(Context c) { this.c = c; }
        @Override public void onCallStateChanged(int st) {
            boolean now = st != TelephonyManager.CALL_STATE_IDLE;
            if (now == on) return;
            on = now;
            put(c, "c:" + (now ? 1 : 0));
        }
    }

    private static synchronized void put(Context c, String entry) {
        long now = System.currentTimeMillis();
        String s = log(c).getString("log", "");
        StringBuilder b = new StringBuilder();
        for (String e : s.split(";")) {
            int k = e.indexOf('|');
            if (k <= 0) continue;
            try { if (now - Long.parseLong(e.substring(0, k)) < KEEP) b.append(e).append(';'); } catch (NumberFormatException ignored) { }
        }
        b.append(now).append('|').append(entry);
        log(c).edit().putString("log", b.toString()).apply();
    }

    static Map<Integer, Drain.Line> lines(Context c, long t0, long t1) {
        List<long[]> l = new ArrayList<>();
        Map<Integer, String> labels = new HashMap<>();
        for (String e : log(c).getString("log", "").split(";")) {
            String[] p = e.split("[|:]");
            if (p.length == 4 && "s".equals(p[1])) try {
                int sub = Integer.parseInt(p[2]);
                l.add(new long[]{Long.parseLong(p[0]), sub, Long.parseLong(p[3])});
                labels.put(sub, log(c).getString("label_" + sub, "الخط"));
            } catch (NumberFormatException ignored) { }
        }
        return Drain.lines(l, labels, t0, t1);
    }

    static long callMs(Context c, long t0, long t1) {
        List<long[]> l = new ArrayList<>();
        for (String e : log(c).getString("log", "").split(";")) {
            String[] p = e.split("[|:]");
            if (p.length == 3 && "c".equals(p[1])) try { l.add(new long[]{Long.parseLong(p[0]), Long.parseLong(p[2])}); } catch (NumberFormatException ignored) { }
        }
        return Drain.callMs(l, t0, t1);
    }

    /** حجم البيانات (بايت) على الخط أو الواي فاي في فترة؛ -1 لو ما يقدرش يقرأ. */
    static long bytes(Context c, boolean mobile, long t0, long t1) {
        try {
            NetworkStatsManager ns = c.getSystemService(NetworkStatsManager.class);
            NetworkStats.Bucket b = ns.querySummaryForDevice(mobile ? ConnectivityManager.TYPE_MOBILE : ConnectivityManager.TYPE_WIFI, null, t0, t1);
            return b == null ? -1 : b.getRxBytes() + b.getTxBytes();
        } catch (Throwable t) { return -1; }
    }

    static boolean onWifi(Context c) {
        try {
            ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
            NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            return nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        } catch (RuntimeException e) { return false; }
    }
}
