package ly.emad.zil;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.os.Process;

/** كم قعدت في واتساب: من سجل استخدام التطبيقات في التلفون (يحتاج إذن «الوصول لبيانات الاستخدام»). */
final class Usage {
    private Usage() {}

    static boolean allowed(Context c) {
        AppOpsManager a = c.getSystemService(AppOpsManager.class);
        return a.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName())
                == AppOpsManager.MODE_ALLOWED;
    }

    /** وقت واتساب (العادي والأعمال) في الواجهة بين وقتين، بالمللي ثانية. */
    static long foreground(Context c, long from, long to) {
        if (!allowed(c)) return -1;
        UsageStatsManager u = c.getSystemService(UsageStatsManager.class);
        UsageEvents ev = u.queryEvents(from, to);
        UsageEvents.Event e = new UsageEvents.Event();
        long total = 0;
        java.util.Map<String, Long> open = new java.util.HashMap<>();
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e);
            String p = e.getPackageName();
            if (!Listener.WA.equals(p) && !Listener.WB.equals(p)) continue;
            String k = p + "/" + e.getClassName();
            if (e.getEventType() == UsageEvents.Event.ACTIVITY_RESUMED) {
                open.put(k, e.getTimeStamp());
            } else if (e.getEventType() == UsageEvents.Event.ACTIVITY_PAUSED
                    || e.getEventType() == UsageEvents.Event.ACTIVITY_STOPPED) {
                Long s = open.remove(k);
                if (s != null) total += e.getTimeStamp() - s;
            }
        }
        for (Long s : open.values()) total += to - s; // لسه مفتوح
        return total;
    }

    /** آخر 7 أيام، الأقدم أولاً. */
    static long[] week(Context c, long todayStart) {
        long[] out = new long[7];
        for (int i = 0; i < 7; i++) {
            long from = todayStart - (6 - i) * 86_400_000L;
            long to = Math.min(from + 86_400_000L, System.currentTimeMillis());
            out[i] = foreground(c, from, to);
        }
        return out;
    }
}
