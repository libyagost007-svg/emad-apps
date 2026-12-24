package ly.emad.roam;

import android.app.AppOpsManager;
import android.app.usage.NetworkStats;
import android.app.usage.NetworkStatsManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.net.ConnectivityManager;
import android.net.TrafficStats;
import android.os.Process;
import android.telephony.SubscriptionManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * «باقتي»: يقرا الاستهلاك من أندرويد (NetworkStatsManager). أندرويد يحفظ السجل بنفسه، فحارس ما يحتاج يشتغل في الخلفية باش يجمعه.
 * لكل تطبيق: يبي «الوصول للاستخدام». لكل خط: نقسموا صرف البيانات على العلامات (BaqaLogic.segments).
 */
final class BaqaStats {
    private BaqaStats() { }

    static final int MOBILE = ConnectivityManager.TYPE_MOBILE, WIFI = ConnectivityManager.TYPE_WIFI;
    static final int UID_REMOVED = -4, UID_TETHERING = -5;

    /** صرف تطبيق (uid) في فترة: الكل، ومنه تجوال. */
    static final class Use { long bytes, roam; }

    /** مصدر الأرقام. في الاختبار نحطوا مصدر وهمي (المحاكي ما فيهش صرف بيانات حقيقي على خطوط). */
    interface Source {
        long device(int type, long from, long to);
        Map<Integer, Use> apps(int type, long from, long to);
    }

    static volatile Source fake;

    static boolean hasAccess(Context c) {
        if (fake != null) return fakeAccess;
        try {
            AppOpsManager ao = c.getSystemService(AppOpsManager.class);
            int m = ao.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName());
            if (m == AppOpsManager.MODE_DEFAULT)
                return c.checkCallingOrSelfPermission(android.Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED;
            return m == AppOpsManager.MODE_ALLOWED;
        } catch (RuntimeException e) { return false; }
    }

    static volatile boolean fakeAccess = true;

    static Source source(Context c) {
        Source f = fake;
        return f != null ? f : new Real(c);
    }

    /** بدون إذن: صرف البيانات من آخر تشغيل للجوال (أندرويد يعطيه لأي تطبيق). */
    static long mobileSinceBoot() {
        long rx = TrafficStats.getMobileRxBytes(), tx = TrafficStats.getMobileTxBytes();
        if (rx < 0 || tx < 0) return -1;
        return rx + tx;
    }

    static final class Real implements Source {
        private final NetworkStatsManager nsm;
        Real(Context c) { nsm = c.getSystemService(NetworkStatsManager.class); }

        @Override public long device(int type, long from, long to) {
            try {
                NetworkStats.Bucket b = nsm.querySummaryForDevice(type, null, from, to);
                return b == null ? 0 : b.getRxBytes() + b.getTxBytes();
            } catch (Exception e) { return -1; }
        }

        @Override public Map<Integer, Use> apps(int type, long from, long to) {
            Map<Integer, Use> out = new HashMap<>();
            NetworkStats st = null;
            try {
                st = nsm.querySummary(type, null, from, to);
                NetworkStats.Bucket b = new NetworkStats.Bucket();
                while (st.hasNextBucket()) {
                    st.getNextBucket(b);
                    long n = b.getRxBytes() + b.getTxBytes();
                    if (n <= 0) continue;
                    Use u = out.get(b.getUid());
                    if (u == null) { u = new Use(); out.put(b.getUid(), u); }
                    u.bytes += n;
                    if (b.getRoaming() == NetworkStats.Bucket.ROAMING_YES) u.roam += n;
                }
            } catch (Exception ignored) {
            } finally { if (st != null) st.close(); }
            return out;
        }
    }

    // ===== الحسابات فوق المصدر =====

    /** صرف البيانات لكل خط في [from, to)، حسب الخط اللي كان يحمل البيانات. */
    static Map<Integer, Long> perSub(Source s, List<BaqaLogic.Mark> marks, long from, long to) {
        Map<Integer, Long> out = new HashMap<>();
        for (BaqaLogic.Seg g : BaqaLogic.segments(marks, from, to)) {
            long v = s.device(MOBILE, g.start, g.end);
            if (v > 0) out.put(g.sub, (out.containsKey(g.sub) ? out.get(g.sub) : 0L) + v);
        }
        return out;
    }

    /** صرف التطبيقات في [from, to)؛ sub ≥ 0 = على هالخط بس. */
    static Map<Integer, Use> apps(Source s, List<BaqaLogic.Mark> marks, int type, int sub, long from, long to) {
        if (type != MOBILE || sub < 0) return s.apps(type, from, to);
        Map<Integer, Use> out = new HashMap<>();
        for (BaqaLogic.Seg g : BaqaLogic.segments(marks, from, to)) {
            if (g.sub != sub) continue;
            for (Map.Entry<Integer, Use> e : s.apps(type, g.start, g.end).entrySet()) {
                Use u = out.get(e.getKey());
                if (u == null) { u = new Use(); out.put(e.getKey(), u); }
                u.bytes += e.getValue().bytes; u.roam += e.getValue().roam;
            }
        }
        return out;
    }

    /** صرف التجوال لخط في [from, to). */
    static long roam(Source s, List<BaqaLogic.Mark> marks, int sub, long from, long to) {
        long r = 0;
        for (Use u : apps(s, marks, MOBILE, sub, from, to).values()) r += u.roam;
        return r;
    }

    // ===== أسماء التطبيقات =====

    static final class AppRow {
        String name; Drawable icon; long bytes, roam; int uid; int kind; // kind: 0 تطبيق، 1 النظام، 2 نقطة اتصال، 3 انمسحت، 4 النسخة الثانية
    }

    /**
     * يحوّل uid لأسماء، ويجمع تطبيقات النظام في سطر واحد. other = الفرق بين صرف الجهاز كامل ومجموع التطبيقات
     * (تطبيقات المستخدم الثاني: واتساب الثاني والمجلد الآمن، أندرويد يعطينا مجموعهم بس).
     */
    static List<AppRow> rows(Context c, Map<Integer, Use> apps, long deviceTotal) {
        PackageManager pm = c.getPackageManager();
        Map<String, AppRow> byKey = new HashMap<>();
        long sum = 0;
        int myUser = Process.myUid() / 100000;
        for (Map.Entry<Integer, Use> e : apps.entrySet()) {
            int uid = e.getKey();
            Use u = e.getValue();
            sum += u.bytes;
            AppRow r = new AppRow();
            r.uid = uid; r.bytes = u.bytes; r.roam = u.roam;
            String key;
            if (uid == UID_TETHERING) { r.kind = 2; r.name = "نقطة الاتصال"; key = "teth"; }
            else if (uid == UID_REMOVED) { r.kind = 3; r.name = "تطبيقات محذوفة"; key = "rm"; }
            else if (uid >= 0 && uid / 100000 != myUser) { r.kind = 4; r.name = "تطبيقات النسخة الثانية"; key = "other"; }
            else {
                String label = null; Drawable icon = null; boolean sys = uid % 100000 < Process.FIRST_APPLICATION_UID;
                try {
                    String[] pk = pm.getPackagesForUid(uid);
                    if (pk != null && pk.length > 0) {
                        ApplicationInfo ai = pm.getApplicationInfo(pk[0], 0);
                        label = String.valueOf(pm.getApplicationLabel(ai));
                        icon = pm.getApplicationIcon(ai);
                        if (pk.length > 1 || (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0 && pm.getLaunchIntentForPackage(pk[0]) == null) sys = true;
                    } else sys = true;
                } catch (Exception ex) { sys = true; }
                if (sys) { r.kind = 1; r.name = "النظام وتحديثات الهاتف"; key = "sys"; }
                else { r.kind = 0; r.name = label; r.icon = icon; key = "u" + uid; }
            }
            AppRow have = byKey.get(key);
            if (have == null) byKey.put(key, r);
            else { have.bytes += r.bytes; have.roam += r.roam; }
        }
        long other = deviceTotal - sum;
        if (other > BaqaLogic.MB) {
            AppRow o = byKey.get("other");
            if (o == null) { o = new AppRow(); o.kind = 4; o.name = "تطبيقات النسخة الثانية"; o.uid = -100; byKey.put("other", o); }
            o.bytes += other;
        }
        List<AppRow> out = new ArrayList<>(byKey.values());
        out.sort((a, b) -> Long.compare(b.bytes, a.bytes));
        return out;
    }

    // ===== خط البيانات توا =====

    /** للاختبار: خط البيانات بدل اللي يقوله النظام. */
    static volatile Integer testDataSub;

    static int dataSub() {
        Integer t = testDataSub;
        if (t != null) return t;
        return SubscriptionManager.getDefaultDataSubscriptionId();
    }

    /** يسجّل خط البيانات الحالي (رخيص: سؤال واحد للنظام). */
    static void markNow(Context c) {
        int s = dataSub();
        if (s < 0) return;
        BaqaStore.mark(c, s, subName(c, s), System.currentTimeMillis());
    }

    /** اسم الخط من النظام (بدون ما نقراو كل الخطوط). */
    static String subName(Context c, int s) {
        java.util.List<Lines.TestSub> t = Lines.testSubs;
        if (t != null) { for (Lines.TestSub x : t) if (x.id == s) return x.name; return null; }
        if (!Lines.canRead(c)) return null;
        try {
            android.telephony.SubscriptionInfo i = c.getSystemService(SubscriptionManager.class).getActiveSubscriptionInfo(s);
            if (i == null) return null;
            String n = i.getDisplayName() == null ? "" : GuardService.norm(i.getDisplayName());
            if (n.isEmpty() && i.getCarrierName() != null) n = GuardService.norm(i.getCarrierName());
            return n.isEmpty() ? null : n;
        } catch (RuntimeException e) { return null; }
    }
}
