package ly.emad.subat;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * سجل الاستهلاك والشاشة مطفأة ومفتوحة. يحفظ آخر لقطة (الأساس) ومجاميع كل حالة.
 * كل انتقال بين الحالتين: لقطة جديدة، والفرق يُضاف إلى الحالة التي انتهت.
 */
final class Tracker {
    private Tracker() { }

    static SharedPreferences p(Context c) { return c.getSharedPreferences("tracker", Context.MODE_PRIVATE); }

    static Map<Integer, Double> offAcc(Context c) { return Ledger.decode(p(c).getString("offAcc", "")); }
    static Map<Integer, Double> onAcc(Context c) { return Ledger.decode(p(c).getString("onAcc", "")); }
    static long offMs(Context c) { return p(c).getLong("offMs", 0); }
    static long onMs(Context c) { return p(c).getLong("onMs", 0); }
    static long since(Context c) { return p(c).getLong("since", 0); }
    static int gaps(Context c) { return p(c).getInt("gaps", 0); }
    static long lastOk(Context c) { return p(c).getLong("lastOk", 0); }
    static String lastErr(Context c) { return p(c).getString("lastErr", ""); }
    static int snaps(Context c) { return p(c).getInt("snaps", 0); }
    static boolean offCommitted(Context c) { return p(c).getBoolean("offCommitted", false); }

    static void err(Context c, String e) {
        p(c).edit().putString("lastErr", e).putLong("lastErrAt", System.currentTimeMillis()).apply();
    }

    /** يبدأ حالة جديدة من هذه اللقطة دون إضافة أي فرق. */
    static synchronized void rebase(Context c, Map<Integer, Double> snap, boolean off) {
        SharedPreferences.Editor e = p(c).edit()
                .putString("base", snap == null ? "" : Ledger.encode(snap))
                .putBoolean("hasBase", snap != null)
                .putBoolean("baseOff", off)
                .putLong("baseAt", System.currentTimeMillis());
        if (snap != null) e.putLong("lastOk", System.currentTimeMillis()).putInt("snaps", snaps(c) + 1);
        if (since(c) == 0) e.putLong("since", System.currentTimeMillis());
        e.apply();
    }

    /**
     * ينهي الحالة الحالية عند هذه اللقطة: الفرق عن الأساس يُضاف لحالته (مطفأة/مفتوحة)،
     * ثم تصبح اللقطة أساس الحالة التالية. snap=null يعني فشل القراءة: تُحسب فجوة.
     */
    static synchronized void close(Context c, Map<Integer, Double> snap, boolean nextOff) {
        SharedPreferences sp = p(c);
        if (snap == null) {
            sp.edit().putInt("gaps", gaps(c) + 1).apply();
            rebase(c, null, nextOff);
            return;
        }
        if (sp.getBoolean("hasBase", false)) {
            boolean off = sp.getBoolean("baseOff", false);
            long ms = System.currentTimeMillis() - sp.getLong("baseAt", System.currentTimeMillis());
            Map<Integer, Double> d = Ledger.delta(Ledger.decode(sp.getString("base", "")), snap);
            if (d != null) {
                Map<Integer, Double> acc = off ? offAcc(c) : onAcc(c);
                Ledger.add(acc, d);
                SharedPreferences.Editor e = sp.edit()
                        .putString(off ? "offAcc" : "onAcc", Ledger.encode(acc))
                        .putLong(off ? "offMs" : "onMs", (off ? offMs(c) : onMs(c)) + ms);
                if (off) {
                    Map<Integer, Double> rep = Ledger.decode(sp.getString("repOff", ""));
                    Ledger.add(rep, d);
                    e.putString("repOff", Ledger.encode(rep)).putLong("repOffMs", sp.getLong("repOffMs", 0) + ms);
                }
                e.apply();
            }
        }
        rebase(c, snap, nextOff);
    }

    static void setOffCommitted(Context c, boolean v) { p(c).edit().putBoolean("offCommitted", v).apply(); }

    /** أساس فترة الإطفاء الحالية (لكاشف المستنزف). */
    static Map<Integer, Double> offBase(Context c) {
        SharedPreferences sp = p(c);
        if (!sp.getBoolean("hasBase", false) || !sp.getBoolean("baseOff", false)) return null;
        return Ledger.decode(sp.getString("base", ""));
    }

    static long baseAt(Context c) { return p(c).getLong("baseAt", 0); }

    // ───── تنبيهات المستنزف: مرة واحدة لكل تطبيق في كل فترة إطفاء ─────
    static Set<String> notified(Context c) { return new HashSet<>(p(c).getStringSet("notified", new HashSet<>())); }
    static void setNotified(Context c, Set<String> s) { p(c).edit().putStringSet("notified", new HashSet<>(s)).apply(); }

    // ───── تقرير الصباح ─────
    static Map<Integer, Double> repOff(Context c) { return Ledger.decode(p(c).getString("repOff", "")); }
    static long repOffMs(Context c) { return p(c).getLong("repOffMs", 0); }
    static void clearReport(Context c) { p(c).edit().remove("repOff").remove("repOffMs").apply(); }

    static void reset(Context c) {
        p(c).edit().remove("offAcc").remove("onAcc").remove("offMs").remove("onMs").remove("gaps")
                .putLong("since", System.currentTimeMillis()).apply();
    }
}
