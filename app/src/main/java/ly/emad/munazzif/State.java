package ly.emad.munazzif;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** حالة التطبيق وهو مفتوح: آخر فحص، والاختيارات، وتقدّم التطبيق. */
final class State {
    private State() { }

    static List<Model.Contact> book;
    static Plan.Result result;
    static Plan.Decisions decisions = new Plan.Decisions();
    static final Set<Long> deselected = new HashSet<>();
    static long scanMs;

    /** يعاود يحسب الخطة بنفس الاختيارات. */
    static void replan(Prefs pf) {
        if (book == null) return;
        result = Plan.build(book, pf.settings(), decisions);
        for (Plan.Change c : result.pairs) c.selected = !deselected.contains(c.contact.id);
        for (Plan.Change c : result.splits) c.selected = !deselected.contains(c.contact.id);
    }

    static List<Plan.Change> chosen() {
        List<Plan.Change> l = new ArrayList<>();
        if (result == null) return l;
        for (Plan.Change c : result.pairs) if (c.selected) l.add(c);
        for (Plan.Change c : result.splits) if (c.selected) l.add(c);
        for (Plan.Change c : result.decide) if (c.selected && !c.ops.isEmpty()) l.add(c);
        return l;
    }

    /** تقدّم الشغل (يقراه المشهد كل شوية وهو ظاهر بس). */
    static final class Progress {
        volatile String phase = "";
        volatile int done, total, backupDone, backupTotal;
        volatile boolean finished, failed;
        volatile String error = "", backupName = "";
        volatile int pairs, splits, created, skipped, errors;
        final ArrayDeque<String[]> recent = new ArrayDeque<>();
        synchronized void push(String name, String what) { recent.addFirst(new String[]{name, what}); while (recent.size() > 5) recent.removeLast(); }
        synchronized List<String[]> recent() { return new ArrayList<>(recent); }
    }

    static volatile Progress progress;
}
