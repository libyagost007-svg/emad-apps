package ly.emad.subat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * يحسب نشاط كل تطبيق من سجل أحداث الاستخدام في أندرويد (بدون ADB):
 * وقت ظهوره أمامك، ووقت عمله في الخلفية (خدمة أمامية) والشاشة مفتوحة أو مطفأة، وعدد مرات تشغيله في الخلفية.
 * هذا تقدير لنشاط التطبيق وليس قراءة mAh. منطق خالص يُختبر على الحاسوب.
 */
final class Meter {
    private Meter() { }

    // أرقام أنواع أحداث UsageEvents.Event في أندرويد
    static final int RESUMED = 1, PAUSED = 2, SCREEN_ON = 15, SCREEN_OFF = 16, FGS_START = 19, FGS_STOP = 20, STOPPED = 23;

    static final class Ev {
        final long t; final int type; final String pkg, cls;
        Ev(long t, int type, String pkg, String cls) { this.t = t; this.type = type; this.pkg = pkg; this.cls = cls == null ? "" : cls; }
    }

    static final class Stat {
        long fgMs, bgOnMs, bgOffMs, lastUsed;
        int starts, startsOff;
        long bgMs() { return bgOnMs + bgOffMs; }
    }

    static final class Result {
        final Map<String, Stat> apps = new HashMap<>();
        long onMs, offMs;
        Stat get(String pkg) { Stat s = apps.get(pkg); return s == null ? new Stat() : s; }
        private Stat at(String pkg) { Stat s = apps.get(pkg); if (s == null) { s = new Stat(); apps.put(pkg, s); } return s; }
    }

    /**
     * @param evs أحداث مرتبة زمنيًا تبدأ قبل t0 بقليل (لمعرفة ما كان شغالًا عند البداية)
     * @param screenOnNow حالة الشاشة الآن، تُستعمل إن لم يوجد أي حدث شاشة في السجل
     */
    static Result compute(List<Ev> evs, long t0, long t1, boolean screenOnNow) {
        Result r = new Result();
        boolean on = screenOnNow;
        for (Ev e : evs) {
            if (e.type == SCREEN_ON) { on = false; break; }   // قبل أول «فتح» كانت مطفأة
            if (e.type == SCREEN_OFF) { on = true; break; }   // قبل أول «إطفاء» كانت مفتوحة
        }
        Map<String, Set<String>> fg = new HashMap<>(), svc = new HashMap<>();
        long prev = Long.MIN_VALUE;
        for (Ev e : evs) {
            if (e.t > t1) break;
            if (prev != Long.MIN_VALUE) advance(r, fg, svc, on, prev, e.t, t0, t1);
            prev = e.t;
            switch (e.type) {
                case SCREEN_ON: on = true; break;
                case SCREEN_OFF: on = false; break;
                case RESUMED:
                    set(fg, e.pkg).add(e.cls);
                    if (e.t >= t0) r.at(e.pkg).lastUsed = Math.max(r.at(e.pkg).lastUsed, e.t);
                    break;
                case PAUSED: case STOPPED:
                    set(fg, e.pkg).remove(e.cls);
                    break;
                case FGS_START: {
                    set(svc, e.pkg).add(e.cls);
                    if (e.t >= t0) {
                        Stat s = r.at(e.pkg);
                        s.starts++;
                        if (!on && set(fg, e.pkg).isEmpty()) s.startsOff++;
                        s.lastUsed = Math.max(s.lastUsed, e.t);
                    }
                    break;
                }
                case FGS_STOP:
                    set(svc, e.pkg).remove(e.cls);
                    break;
                default: break;
            }
        }
        if (prev == Long.MIN_VALUE) prev = t0;
        advance(r, fg, svc, on, prev, t1, t0, t1);
        r.apps.values().removeIf(s -> s.fgMs == 0 && s.bgMs() == 0 && s.starts == 0 && s.lastUsed == 0);
        return r;
    }

    private static Set<String> set(Map<String, Set<String>> m, String pkg) {
        Set<String> s = m.get(pkg);
        if (s == null) { s = new HashSet<>(); m.put(pkg, s); }
        return s;
    }

    private static void advance(Result r, Map<String, Set<String>> fg, Map<String, Set<String>> svc, boolean on,
                                long a, long b, long t0, long t1) {
        long s = Math.max(a, t0), e = Math.min(b, t1);
        if (e <= s) return;
        long len = e - s;
        if (on) r.onMs += len; else r.offMs += len;
        for (Map.Entry<String, Set<String>> x : fg.entrySet())
            if (!x.getValue().isEmpty()) r.at(x.getKey()).fgMs += len;
        for (Map.Entry<String, Set<String>> x : svc.entrySet()) {
            if (x.getValue().isEmpty()) continue;
            Set<String> f = fg.get(x.getKey());
            if (f != null && !f.isEmpty()) continue; // ظاهر أمامك: ليس خلفية
            Stat st = r.at(x.getKey());
            if (on) st.bgOnMs += len; else st.bgOffMs += len;
        }
    }

    /** الأعلى في الخلفية والشاشة مطفأة، تنازليًا. */
    static List<String> topOff(Result r, int n) {
        List<Map.Entry<String, Stat>> l = new ArrayList<>(r.apps.entrySet());
        l.sort((x, y) -> {
            int c = Long.compare(y.getValue().bgOffMs, x.getValue().bgOffMs);
            return c != 0 ? c : Integer.compare(y.getValue().startsOff, x.getValue().startsOff);
        });
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Stat> e : l) {
            if (out.size() >= n) break;
            if (e.getValue().bgOffMs > 0 || e.getValue().startsOff > 0) out.add(e.getKey());
        }
        return out;
    }
}
