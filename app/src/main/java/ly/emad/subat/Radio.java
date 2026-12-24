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

    // «إدارة» 1.1: تغيّر الإشارة يجي واجد؛ نجمعوه في الذاكرة ونكتبوه دفعة وحدة (كل 15 دقيقة أو 40 تغيير)
    // بدل ما نعاودوا كتابة سجل 3 أيام كامل على الذاكرة مع كل تغيير. المكالمات تنكتب على طول.
    static final long FLUSH_MS = 15 * 60_000L;
    static final int FLUSH_N = 40;
    private static final List<String> pending = new ArrayList<>();
    private static long pendingSince;
    static volatile int writes;

    private static synchronized void put(Context c, String entry) {
        long now = System.currentTimeMillis();
        if (pending.isEmpty()) pendingSince = now;
        pending.add(now + "|" + entry);
        if (!entry.startsWith("c:") && pending.size() < FLUSH_N && now - pendingSince < FLUSH_MS) return;
        flush(c);
    }

    /** يكتب اللي متجمع (قبل أي قراءة للسجل، ومع وقوف الخدمة). */
    static synchronized void flush(Context c) {
        if (pending.isEmpty()) return;
        long now = System.currentTimeMillis();
        writes++;
        String s = log(c).getString("log", "");
        StringBuilder b = new StringBuilder();
        for (String e : s.split(";")) {
            int k = e.indexOf('|');
            if (k <= 0) continue;
            try { if (now - Long.parseLong(e.substring(0, k)) < KEEP) b.append(e).append(';'); } catch (NumberFormatException ignored) { }
        }
        for (String e : pending) b.append(e).append(';');
        pending.clear();
        if (b.length() > 0 && b.charAt(b.length() - 1) == ';') b.setLength(b.length() - 1);
        log(c).edit().putString("log", b.toString()).apply();
    }

    /** للتجارب: كم تغيير مستني الكتابة. */
    static synchronized int pendingCount() { return pending.size(); }

    static Map<Integer, Drain.Line> lines(Context c, long t0, long t1) {
        flush(c);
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
        flush(c);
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

    /**
     * نت كل تطبيق وهو في الخلفية في فترة: الباكدج ← {خط، واي فاي} بالبايت. يحتاج إذن بيانات الاستخدام بس.
     * هذا اللي يفرّق تطبيق يخدم في الخلفية من تطبيق خدمته موجودة ونايمة.
     */
    static Map<String, long[]> bgBytesByApp(Context c, long t0, long t1) {
        Map<String, long[]> out = new HashMap<>();
        android.content.pm.PackageManager pm = c.getPackageManager();
        Map<Integer, String> names = new HashMap<>();
        for (int k = 0; k < 2; k++) {
            NetworkStats st = null;
            try {
                NetworkStatsManager ns = c.getSystemService(NetworkStatsManager.class);
                st = ns.querySummary(k == 0 ? ConnectivityManager.TYPE_MOBILE : ConnectivityManager.TYPE_WIFI, null, t0, t1);
                NetworkStats.Bucket b = new NetworkStats.Bucket();
                while (st.hasNextBucket()) {
                    st.getNextBucket(b);
                    if (b.getState() != NetworkStats.Bucket.STATE_DEFAULT) continue; // الخلفية بس
                    int uid = b.getUid();
                    if (uid < android.os.Process.FIRST_APPLICATION_UID) continue;
                    String pkg = names.get(uid);
                    if (pkg == null && !names.containsKey(uid)) {
                        String[] ps = null;
                        try { ps = pm.getPackagesForUid(uid); } catch (RuntimeException ignored) { }
                        pkg = ps == null || ps.length == 0 ? null : ps[0];
                        names.put(uid, pkg);
                    }
                    if (pkg == null) continue;
                    long[] v = out.get(pkg);
                    if (v == null) { v = new long[2]; out.put(pkg, v); }
                    v[k] += b.getRxBytes() + b.getTxBytes();
                }
            } catch (Throwable ignored) {
            } finally { if (st != null) try { st.close(); } catch (Throwable ignored) { } }
        }
        return out;
    }

    /** وقت معالج تطبيقنا (ms) في آخر windowMs، مقاس من العملية نفسها. */
    static long ownCpuMs(long windowMs) {
        try {
            long cpu = android.os.Process.getElapsedCpuTime();
            long up = android.os.SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime();
            if (cpu <= 0 || up <= 0) return -1;
            return up <= windowMs ? cpu : Math.round(cpu * (double) windowMs / up);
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
