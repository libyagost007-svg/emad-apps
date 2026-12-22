package ly.emad.rased;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

/** يطلب أكواد الاستعلام لكل خط، يقرا الردود، يحفظها، وينبّه لو عدّت حد. */
final class Refresh {
    private Refresh() { }

    interface Done { void done(); }

    /** يحدّث خط واحد: كود الرصيد ثم الإنترنت ثم الدقايق (اللي مش فاضي منهم). */
    static void line(Context c, Lines.Line l, Done done) {
        List<Integer> kinds = new ArrayList<>();
        for (int k = Codes.BAL; k <= Codes.MIN; k++) {
            String code = Store.code(c, l.op, k);
            if (!code.isEmpty() && Codes.valid(code, k)) kinds.add(k);
        }
        Store.Snap s = Store.snap(c, l.key());
        s.error = "";
        step(c, l, s, kinds, 0, done);
    }

    private static void step(Context c, Lines.Line l, Store.Snap s, List<Integer> kinds, int i, Done done) {
        if (i >= kinds.size()) {
            Store.putSnap(c, l.key(), s);
            after(c, l, s);
            if (done != null) done.done();
            return;
        }
        String code = Store.code(c, l.op, kinds.get(i));
        Ussd.run(c, l.subId, code, (reply, err) -> {
            if (reply != null) {
                Parser.Reading r = Parser.parse(reply);
                s.r.merge(r);
                s.raw = reply.trim();
                s.rawCode = code;
                if (!r.empty()) s.at = System.currentTimeMillis();
                else if (r.menu) s.error = "رد " + code + " قائمة، مش رصيد. بدّل الكود من الإعدادات";
            } else if (err != null) {
                s.error = err;
            }
            step(c, l, s, kinds, i + 1, done);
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
