package ly.emad.roam.rased;

import android.content.Context;

import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;

/** يطلب أكواد الاستعلام لكل خط، يقرا الردود، يحفظها، وينبّه لو عدّت حد. */
final class Refresh {
    private Refresh() { }

    interface Done { void done(); }

    /** شنو قاعد يصير توا لكل خط: الخطوة، الكود، ومتى خلصت (للدائرة والخط اللي يمشي لين 100%). */
    static final class Progress {
        String label = "", code = "", err = "";
        int step, total;
        long startAt, stepAt, doneAt;
        boolean ok;

        /** من 0 لين 1: الخطوات اللي خلصت، والخطوة الحالية تمشي بشوية لين 90% منها. */
        double fraction(long now) {
            if (doneAt > 0) return 1;
            if (total <= 0) return 0;
            double inStep = Math.min(0.9, (now - stepAt) / 9000.0);
            return Math.min(0.99, (Math.max(0, step - 1) + inStep) / total);
        }

        boolean running() { return doneAt == 0; }
    }

    interface Listener { void changed(); }

    static final Map<String, Progress> progress = new ConcurrentHashMap<>();
    static volatile Listener listener;
    private static Handler main;

    static Progress progressOf(String key) { return progress.get(key); }

    private static void tell() {
        if (main == null) main = new Handler(Looper.getMainLooper());
        Listener li = listener;
        if (li != null) main.post(() -> { Listener l2 = listener; if (l2 != null) l2.changed(); });
    }

    /** يحدّث خط واحد: كود الرصيد ثم الإنترنت ثم الدقايق (اللي مش فاضي منهم). */
    static void line(Context c, Lines.Line l, Done done) {
        List<Integer> kinds = new ArrayList<>();
        for (int k = Codes.BAL; k <= Codes.MIN; k++) {
            String code = Store.codeFor(c, l, k);
            if (!code.isEmpty() && Codes.valid(code, k)) kinds.add(k);
        }
        Store.Snap s = Store.snap(c, l.key());
        s.error = "";
        Progress p = new Progress();
        p.total = kinds.size();
        p.startAt = p.stepAt = System.currentTimeMillis();
        progress.put(l.key(), p);
        if (kinds.isEmpty()) {
            s.error = l.foreign() ? "ما عندناش أكواد لـ" + l.opName() + " · افتح «كاشف الأكواد»" : "ما فيش كود استعلام محفوظ";
            p.err = s.error;
        }
        step(c, l, s, kinds, 0, done);
    }

    private static void step(Context c, Lines.Line l, Store.Snap s, List<Integer> kinds, int i, Done done) {
        Progress p = progress.get(l.key());
        // ما فيش شبكة، وضع الطيران، ولا الشركة ما ردتش: ما نكملوش باقي الأكواد (ما يعلقش)، وآخر قراية تقعد
        boolean stop = i > 0 && Ussd.stops(s.error);
        if (stop || i >= kinds.size()) {
            Store.putSnap(c, l.key(), s);
            after(c, l, s);
            if (p != null) {
                p.doneAt = System.currentTimeMillis();
                p.ok = s.error.isEmpty() && !kinds.isEmpty();
                p.err = s.error;
                tell();
            }
            if (done != null) done.done();
            return;
        }
        int kind = kinds.get(i);
        String code = Store.codeFor(c, l, kind);
        if (p != null) {
            p.step = i + 1;
            p.label = Codes.KIND_NAME[kind];
            p.code = code;
            p.stepAt = System.currentTimeMillis();
            tell();
        }
        String learned = Store.customFor(c, l, kind) ? "" : Store.learned(c, l.key(), kind);
        String fb = Store.customFor(c, l, kind) ? "" : Codes.menuFallback(l.op, kind);
        Runnable next = () -> step(c, l, s, kinds, i + 1, done);
        if (!learned.isEmpty() && !learned.equals(code)) {
            // الطريق اللي لقيناه في القائمة قبل: نجربوه أول، ولو ما نفعش نرجعوا للكود الأصلي
            ask(c, l, s, kind, learned, 0, ok -> { if (ok || Ussd.stops(s.error)) next.run(); else { Store.forget(c, l.key(), kind); ask(c, l, s, kind, code, 0, ok2 -> fallback(c, l, s, kind, code, fb, ok2, next)); } });
            return;
        }
        ask(c, l, s, kind, code, 0, ok -> fallback(c, l, s, kind, code, fb, ok, next));
    }

    interface Ok { void ok(boolean got); }

    /** لو الكود ما جابش الرقم، نجربوا القائمة البديلة (زي *000# ← الحصة الحالية). */
    private static void fallback(Context c, Lines.Line l, Store.Snap s, int kind, String code, String fb, boolean ok, Runnable next) {
        if (ok || fb.isEmpty() || fb.equals(code) || Ussd.stops(s.error)) { next.run(); return; }
        ask(c, l, s, kind, fb, 0, got -> next.run());
    }

    /**
     * يطلب الكود ويقرا الرد. لو الرد قائمة: نختاروا خيار الاستعلام ونطلبوه متسلسل (لين 3 مستويات).
     * ok = جاب رقم ينفع.
     */
    static void ask(Context c, Lines.Line l, Store.Snap s, int kind, String code, int depth, Ok cb) {
        Progress p = progress.get(l.key());
        if (p != null && p.running() && !code.equals(p.code)) { p.code = code; tell(); }
        Ussd.run(c, l.subId, code, (reply, err) -> {
            if (reply == null) {
                if (err != null) s.error = err;
                cb.ok(false);
                return;
            }
            Parser.Reading r = Parser.parse(reply);
            if (!r.empty()) {
                s.r.merge(r);
                s.raw = reply.trim();
                s.rawCode = code;
                s.at = System.currentTimeMillis();
                if (depth > 0) Store.learn(c, l.key(), kind, code);
                s.error = "";
                cb.ok(true);
                return;
            }
            if (r.menu) {
                List<Menu.Opt> opts = Menu.options(reply);
                int n = Menu.pick(opts, kind);
                String nextCode = n > 0 ? Menu.chain(code, n) : null;
                if (nextCode != null && depth < Menu.MAX_DEPTH) {
                    ask(c, l, s, kind, nextCode, depth + 1, cb);
                    return;
                }
                s.raw = reply.trim();
                s.rawCode = code;
                s.error = "قائمة " + code + " ما فيهاش خيار «" + Codes.KIND_NAME[kind] + "» للاستعلام";
                cb.ok(false);
                return;
            }
            s.raw = reply.trim();
            s.rawCode = code;
            if (r.error) s.error = "الشركة ردت على " + code + " بخطأ";
            cb.ok(false);
        });
    }

    /** بعد أي قراءة: سجل الإنترنت والتنبيهات. */
    static void after(Context c, Lines.Line l, Store.Snap s) {
        long now = System.currentTimeMillis();
        if (s.r.dataMb != null && s.at > 0) Store.addHistory(c, l.key(), new Usage.Sample(s.at, s.r.dataMb));
        TimeZone tz = TimeZone.getDefault();
        double avg = Usage.average(Store.history(c, l.key()), now, 7, tz);
        List<Alerts.Alert> as = Alerts.check(l.title(), s.r, Store.limits(c), avg, now, tz);
        List<String> hit = new ArrayList<>();
        for (Alerts.Alert a : as) {
            String key = l.key() + "." + a.key;
            hit.add(a.key);
            if (Store.shouldFire(c, key, now)) {
                Notify.alert(c, key, a);
                Store.fired(c, key, now);
            }
        }
        for (String k : new String[]{"bal", "data", "exp", "min"}) if (!hit.contains(k)) Store.clearFired(c, l.key() + "." + k);
    }

    static void all(Context c, Done done) {
        List<Lines.Line> ls = Lines.all(c);
        next(c, ls, 0, done);
    }

    private static void next(Context c, List<Lines.Line> ls, int i, Done done) {
        if (i >= ls.size()) { if (done != null) done.done(); return; }
        line(c, ls.get(i), () -> next(c, ls, i + 1, done));
    }
}
