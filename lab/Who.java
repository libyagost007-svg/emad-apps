package ly.emad.amr;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * من هو المقصود: الاسم المنطوق ← اسم جهة اتصال بالضبط، مع درجة التطابق.
 * جافا خالصة (بدون أندرويد) باش تنختبر على الكمبيوتر مع آلاف الأسماء.
 */
final class Who {
    static final class Hit {
        final String name; final int score;
        Hit(String n, int s) { name = n; score = s; }
        @Override public String toString() { return name + "(" + score + ")"; }
    }

    final List<String> names;
    final NameIndex index;
    private final Map<String, String> norms = new HashMap<>();

    Who(List<String> names) {
        this.names = names;
        this.index = new NameIndex(names);
        for (String x : names) {
            String n = Cmd.norm(x);
            norms.putIfAbsent(n, x);
            norms.putIfAbsent("#" + n.replace(" ", ""), x);
        }
    }

    /** أحسن اسم للكلام المنطوق، أو null لو ما فيش حد قريب (أقل من 60). */
    Hit find(String target) {
        if (target == null || Cmd.norm(target).isEmpty()) return null;
        String nt = Cmd.norm(target);
        String exact = exact(nt);
        if (exact != null) return new Hit(exact, 100);
        Hit best = bestOf(target);
        // «بعبد العظيم» / «لوليد»: نجربوا بدون حرف الجر الملتصق
        for (String pre : new String[]{"ب", "ل", "لل"}) {
            if (nt.startsWith(pre) && nt.length() > pre.length() + 2) {
                String stripped = (pre.equals("لل") ? "ال" : "") + target.trim().substring(pre.length());
                String e2 = exact(Cmd.norm(stripped));
                if (e2 != null) return new Hit(e2, 100);
                Hit b2 = bestOf(stripped);
                if (b2 != null && (best == null || b2.score > best.score)) best = b2;
            }
        }
        return best;
    }

    private String exact(String n) {
        String e = norms.get(n);
        if (e == null) e = norms.get(NameIndex.noAl(n));
        if (e == null) e = norms.get("#" + n.replace(" ", ""));
        return e;
    }

    private Hit bestOf(String target) {
        Set<String> cand = new HashSet<>(index.candidates(target));
        String best = null; int bestScore = 0;
        for (String p : names) {
            if (names.size() > 800 && !cand.contains(p)) continue;
            int s = Match.score(target, p);
            if (s > bestScore) { best = p; bestScore = s; }
        }
        return bestScore >= 60 ? new Hit(best, bestScore) : null;
    }
}
