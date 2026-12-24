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
        /** «إدارة» 1.2: الوقت الكلي، ومنه وقت الشركة (من طلب الكود لين ردها)، وعدد الطلبات، والأكواد اللي ما احتجناهاش. */
        long totalMs, opMs;
        int asks, skipped;

        /** «استغرقت 9 ث · ردّ الشركة 7 ث · إدارة 2 ث» */
        String timing() {
            if (totalMs <= 0) return "";
            return "استغرقت " + sec(totalMs) + " · ردّ الشركة " + sec(opMs) + " · إدارة " + sec(Math.max(0, totalMs - opMs))
                    + (skipped > 0 ? " · تم الاستغناء عن " + skipped + " كود" : "");
        }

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

    static String sec(long ms) { return String.format(java.util.Locale.US, ms < 10_000 ? "%.1f ث" : "%.0f ث", ms / 1000.0); }

    /** «إيقاف» من الغطاء. */
    static volatile boolean cancelled;
    private static volatile boolean inAll;
    /** القراءة الجديدة في التحديث هذا بس (باش نعرفوا شن جا من رد سابق ونتخطّوا كوده). */
    private static final Map<String, Parser.Reading> fresh = new ConcurrentHashMap<>();
    private static final Map<String, Long> opAtStart = new ConcurrentHashMap<>();

    /** النوع هذا جا رقمه من رد كود ثاني في نفس التحديث؟ */
    static boolean already(Parser.Reading r, int kind) {
        if (r == null) return false;
        // الإنترنت ما نتخطّوهش أبدًا: رد الرصيد ممكن يذكر ميقات هدية مش الباقة، والرقم لازم يجي من كوده.
        // الدقايق والرسايل بس: لو جوا كاملين في رد سابق، كودهم ما يزيدش شي.
        return kind == Codes.MIN && r.minutes != null && r.sms != null;
    }

    static void cancel() {
        cancelled = true;
        Ussd.cancel();
    }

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
        if (!inAll) cancelled = false;
        fresh.put(l.key(), new Parser.Reading());
        opAtStart.put(l.key(), Ussd.opMs);
        if (!kinds.isEmpty() && Ussd.dialing(c)) hold(l, "", 0, kinds.size());
        Progress p = new Progress();
        p.total = kinds.size();
        p.startAt = p.stepAt = System.currentTimeMillis();
        progress.put(l.key(), p);
        if (kinds.isEmpty()) {
            s.error = l.foreign() ? "لا توجد أكواد لـ" + l.opName() + " · افتح «كاشف الأكواد»" : "لا يوجد كود استعلام محفوظ";
            p.err = s.error;
        }
        step(c, l, s, kinds, 0, done);
    }

    private static void step(Context c, Lines.Line l, Store.Snap s, List<Integer> kinds, int i0, Done done) {
        int i = i0;
        Progress p = progress.get(l.key());
        // ما فيش شبكة، وضع الطيران، ولا الشركة ما ردتش: ما نكملوش باقي الأكواد (ما يعلقش)، وآخر قراية تقعد
        if (cancelled && !Ussd.CANCELLED.equals(s.error)) s.error = Ussd.CANCELLED;
        boolean stop = (i > 0 && Ussd.stopsLine(s.error)) || cancelled;
        // «إدارة» 1.2: الرقم جا في رد كود سابق (نفس التحديث)؟ ما نطلبوش كوده (رحلة شبكة كاملة أقل)
        while (!stop && i < kinds.size() && already(fresh.get(l.key()), kinds.get(i))) {
            if (p != null) { p.skipped++; p.step = Math.max(i + 1, p.step + 1); }
            i++;
        }
        if (stop || i >= kinds.size()) {
            boolean ok = s.error.isEmpty() && !kinds.isEmpty();
            if (p != null) {
                p.doneAt = System.currentTimeMillis();
                p.totalMs = p.doneAt - p.startAt;
                Long o0 = opAtStart.get(l.key());
                p.opMs = Math.min(p.totalMs, Ussd.opMs - (o0 == null ? Ussd.opMs : o0));
                p.ok = ok;
                p.err = s.error;
                Store.putTiming(c, l.key(), p.timing());
            }
            finishCover(ok, ok ? (p == null ? "" : p.timing()) : s.error);
            Store.putSnap(c, l.key(), s);
            after(c, l, s);
            if (p != null) tell();
            if (done != null) done.done();
            return;
        }
        int kind = kinds.get(i);
        String code = Store.codeFor(c, l, kind);
        if (Ussd.dialing(c)) hold(l, Codes.KIND_NAME[kind], i + 1, kinds.size());
        if (p != null) {
            p.step = Math.max(i + 1, p.step + 1);
            p.label = Codes.KIND_NAME[kind];
            p.code = code;
            p.stepAt = System.currentTimeMillis();
            tell();
        }
        // من الهاتف نكتبوا الخيار في نافذة الشركة، فما نستعملوش الكود المتسلسل اللي تعلمناه
        String learned = Store.customFor(c, l, kind) || Ussd.dialing(c) ? "" : Store.learned(c, l.key(), kind);
        String fb = Store.customFor(c, l, kind) ? "" : Codes.menuFallback(l.op, kind);
        // لو الكود هذا جاب رقمه، نرجّعوا الخطأ اللي كان قبله (متاع كود ثاني) وما نمسحوهش:
        // كل رقم ما وصلش يقعد سببه ظاهر في الكرت
        String before = s.error;
        final int at = i;
        Ok next = got -> { if (got) s.error = before; step(c, l, s, kinds, at + 1, done); };
        if (!learned.isEmpty() && !learned.equals(code)) {
            // الطريق اللي لقيناه في القائمة قبل: نجربوه أول، ولو ما نفعش نرجعوا للكود الأصلي
            ask(c, l, s, kind, learned, 0, ok -> { if (ok || Ussd.stops(s.error)) next.ok(ok); else { Store.forget(c, l.key(), kind); ask(c, l, s, kind, code, 0, ok2 -> fallback(c, l, s, kind, code, fb, ok2, next)); } });
            return;
        }
        ask(c, l, s, kind, code, 0, ok -> fallback(c, l, s, kind, code, fb, ok, next));
    }

    interface Ok { void ok(boolean got); }

    /** غطاء واحد طول تحديث الخط (ما يطلعش ويختفي مع كل كود): الشركة والخطوة، والأرقام تنزل لما توصل. */
    private static void hold(Lines.Line l, String what, int step, int total) {
        ly.emad.roam.GuardService g = ly.emad.roam.GuardService.self;
        if (g == null) return;
        if (main == null) main = new Handler(Looper.getMainLooper());
        String text = "إدارة تقرأ رصيد خطوطك\n" + l.opName() + (what.isEmpty() ? "" : " · " + what) + (step > 0 ? "\nالخطوة " + step + " من " + total : "");
        main.post(() -> {
            g.ussdHold(null);
            ly.emad.idara.ReadCover rc = g.readCover();
            if (rc == null) { g.ussdHold(text); return; }
            rc.title("إدارة تقرأ رصيد خطوطك");
            rc.op(l.opName());
            rc.step(what, step, total);
            rc.onCancel(Refresh::cancel);
        });
    }

    /** رقم وصل: يبان في الغطاء على طول. */
    private static void show(Context c, Parser.Reading r) {
        ly.emad.roam.GuardService g = ly.emad.roam.GuardService.self;
        if (g == null || !Ussd.dialing(c)) return;
        if (main == null) main = new Handler(Looper.getMainLooper());
        main.post(() -> {
            ly.emad.idara.ReadCover rc = g.readCover();
            if (rc == null) return;
            if (r.balance != null) rc.value("الرصيد", Alerts.money(r.balance) + " د.ل");
            if (r.dataMb != null) rc.value("الإنترنت المتبقي", Alerts.size(r.dataMb));
            if (r.minutes != null) rc.value("الدقائق", r.minutes + " دقيقة");
            if (r.sms != null) rc.value("الرسائل", r.sms + " رسالة");
            if (r.expiry != null) rc.value("الصلاحية", r.expiry);
        });
    }

    private static void showText(Context c, String lab, String v) {
        ly.emad.roam.GuardService g = ly.emad.roam.GuardService.self;
        if (g == null || !Ussd.dialing(c)) return;
        if (main == null) main = new Handler(Looper.getMainLooper());
        main.post(() -> { ly.emad.idara.ReadCover rc = g.readCover(); if (rc != null) rc.value(lab, v); });
    }

    private static void finishCover(boolean ok, String msg) {
        ly.emad.roam.GuardService g = ly.emad.roam.GuardService.self;
        if (g == null) return;
        if (main == null) main = new Handler(Looper.getMainLooper());
        main.post(() -> {
            ly.emad.idara.ReadCover rc = g.readCover();
            if (rc != null && g.ussdHeld()) rc.done(ok, msg);
            // النجاح يبان لحظة قصيرة، والفشل شوية أطول باش تقرا السبب
            if (g.ussdHeld()) g.ussdRelease(rc == null ? 600 : ok ? 700 : 1600);
        });
    }

    private static void release() {
        ly.emad.roam.GuardService g = ly.emad.roam.GuardService.self;
        if (g == null) return;
        if (main == null) main = new Handler(Looper.getMainLooper());
        main.post(g::ussdRelease);
    }

    /** لو الكود ما جابش الرقم، نجربوا القائمة البديلة (زي *000# ← الحصة الحالية). */
    private static void fallback(Context c, Lines.Line l, Store.Snap s, int kind, String code, String fb, boolean ok, Ok next) {
        if (ok || fb.isEmpty() || fb.equals(code) || Ussd.stops(s.error)) { next.ok(ok); return; }
        ask(c, l, s, kind, fb, 0, next);
    }

    /**
     * يطلب الكود ويقرا الرد. لو الرد قائمة (سامسونج تفتحها في نافذتها وحارس يقراها): نختاروا خيار الاستعلام بس
     * ونطلبوه بالكود المتسلسل (*121*1#). لو الشركة ما قبلتش المتسلسل، نكتبوا الخيار في نافذتها (لين 3 مستويات).
     * ok = جاب رقم ينفع.
     */
    static void ask(Context c, Lines.Line l, Store.Snap s, int kind, String code, int depth, Ok cb) {
        askPath(c, l, s, kind, code, new ArrayList<>(), depth, cb);
    }

    private static void askPath(Context c, Lines.Line l, Store.Snap s, int kind, String root, List<String> picks, int depth, Ok cb) {
        if (!picks.isEmpty() && !Ussd.dialing(c) && Codes.neverChain(root)) {
            // *000# ← 0 متسلسل هو *000*0# (يفتح قائمة شراء): الخيار ينكتب في نافذة الشركة بس
            s.error = Ussd.MENU_NEEDS_WIN;
            cb.ok(false);
            return;
        }
        String code = picks.isEmpty() ? root : Ussd.chained(root, picks);
        // كود ممنوع ما ينطلبش كرقم واحد أبدًا (في نافذة الشركة نطلبوا الأصل ونكتبوا الخيار)
        if (Codes.forbidden(code) && !(Ussd.dialing(c) && !picks.isEmpty())) { s.error = Ussd.MENU_NEEDS_WIN; cb.ok(false); return; }
        Progress p = progress.get(l.key());
        if (p != null && p.running() && !code.equals(p.code)) { p.code = code; tell(); }
        if (!picks.isEmpty() && Ussd.dialing(c)) {
            // من الهاتف: نطلبوا الكود الأصلي ونكتبوا الخيارات في نافذة الشركة (نفس اللي تديره بيدك)
            Ussd.runPath(c, l.subId, root, picks, (r2, e2) -> handle(c, l, s, kind, root, picks, code, depth, r2, e2, cb));
            return;
        }
        Ussd.run(c, l.subId, code, (reply, err) -> {
            handle(c, l, s, kind, root, picks, code, depth, reply, err, cb);
        });
    }

    private static void handle(Context c, Lines.Line l, Store.Snap s, int kind, String root, List<String> picks, String code,
                               int depth, String reply, String err, Ok cb) {
        if (reply == null) {
            if (err != null) s.error = err + (picks.isEmpty() ? "" : " · " + code);
            cb.ok(false);
            return;
        }
        Parser.Reading r = Parser.parse(reply);
        if (kind == Codes.DATA && Services.noNet(reply)) {
            // «ليس لديك اشتراك انترنت»: هذي إجابة، مش خطأ ولا تنبيه
            s.noNet = true;
            s.r.dataMb = null;
            s.r.dataTotalMb = null;
            s.pkgs.clear();
            s.raw = reply.trim();
            s.rawCode = code;
            s.at = System.currentTimeMillis();
            s.error = "";
            Parser.Reading fr = fresh.get(l.key());
            if (fr != null) fr.dataMb = 0.0;   // جا جواب الإنترنت (ما نعاودوش نطلبوه)
            showText(c, "الإنترنت المتبقي", "لا يوجد اشتراك");
            cb.ok(true);
            return;
        }
        if (!r.empty()) {
            if (r.dataMb != null) s.noNet = false;   // اشترك في باقة: الحصة رجعت
            s.r.merge(r);
            Parser.Reading fr = fresh.get(l.key());
            if (fr != null) fr.merge(r);
            show(c, r);
            s.raw = reply.trim();
            s.rawCode = code;
            s.at = System.currentTimeMillis();
            if (depth > 0 && !Ussd.dialing(c)) Store.learn(c, l.key(), kind, code);
            s.error = "";
            cb.ok(true);
            return;
        }
        if (r.menu && kind == Codes.DATA && Services.inquiryMenu(reply)) {
            // قائمة باقات للاستفسار (زي *222#): نسألوا على كل باقة ونجيبوا حصتها
            scanPackages(c, l, s, code, reply, cb);
            return;
        }
        if (r.menu) {
            List<Menu.Opt> opts = Menu.options(reply);
            // الخيار ممكن يكون 0 (المدار *000#: «0:الحصة الحالية»)
            Menu.Opt o = Menu.best(opts, kind);
            if (o != null && depth < Menu.MAX_DEPTH) {
                List<String> next = new ArrayList<>(picks);
                next.add(o.n + "|" + o.label);
                askPath(c, l, s, kind, root, next, depth + 1, cb);
                return;
            }
            s.raw = reply.trim();
            s.rawCode = code;
            // نكتبوا خيارات القائمة كاملة، باش أي صورة للكرت توري القائمة الحقيقية
            String all = Menu.labels(opts);
            if (all.length() > 140) all = all.substring(0, 140) + "…";
            s.error = "قائمة " + code + " لا تحتوي خيار «" + Codes.KIND_NAME[kind] + "» للاستعلام: " + all;
            cb.ok(false);
            return;
        }
        s.raw = reply.trim();
        s.rawCode = code;
        if (r.error) s.error = "ردّت الشركة على " + code + " بخطأ";
        cb.ok(false);
    }

    /**
     * قائمة «للاستفسار عن: 1.نت للكل 2.نت للصبح…»: نطلبوا كل خيار بالكود المتسلسل (*222*1#…) ونقروا حصته.
     * المرة الجاية نسألوا على الباقات اللي جابت حصة بس، ولو ما جابوش شي نرجعوا نسألوا على الكل.
     */
    static void scanPackages(Context c, Lines.Line l, Store.Snap s, String code, String reply, Ok cb) {
        List<Menu.Opt> opts = Menu.inquiries(reply);
        String learned = Store.pkgOpts(c, l.key(), code);
        List<Menu.Opt> ask = new ArrayList<>();
        if (!learned.isEmpty()) for (Menu.Opt o : opts) if (("," + learned + ",").contains("," + o.n + ",")) ask.add(o);
        boolean partial = !ask.isEmpty() && ask.size() < opts.size();
        if (ask.isEmpty()) ask = opts;
        Progress p = progress.get(l.key());
        if (p != null) { p.total += ask.size(); tell(); }
        List<Store.Pkg> got = new ArrayList<>();
        List<String> none = new ArrayList<>();
        final List<Menu.Opt> list = ask;
        scanNext(c, l, s, code, list, 0, got, none, () -> {
            if (Ussd.stops(s.error)) { cb.ok(false); return; }
            if (got.isEmpty() && partial) {
                // الباقات اللي كانت عندك خلصوا: نسألوا على الكل
                Store.setPkgOpts(c, l.key(), code, "");
                scanPackages(c, l, s, code, reply, cb);
                return;
            }
            StringBuilder lo = new StringBuilder();
            for (Menu.Opt o : list) for (Store.Pkg g : got) if (g.name.equals(o.label)) { if (lo.length() > 0) lo.append(','); lo.append(o.n); }
            Store.setPkgOpts(c, l.key(), code, lo.toString());
            s.pkgs = got;
            s.pkgNone = none;
            for (Menu.Opt o : opts) if (!list.contains(o) && !none.contains(o.label)) none.add(o.label);
            double sum = 0, tot = 0;
            boolean anyMb = false, allTot = true;
            String exp = null;
            for (Store.Pkg g : got) {
                if (g.mb != null) { sum += g.mb; anyMb = true; if (g.total != null) tot += g.total; else allTot = false; }
                if (g.expiry != null && (exp == null || g.expiry.compareTo(exp) < 0)) exp = g.expiry;
            }
            if (anyMb) {
                s.r.dataMb = sum; s.r.dataTotalMb = allTot && tot > 0 ? tot : null;
                Parser.Reading fr = fresh.get(l.key());
                if (fr != null) fr.dataMb = sum;
                Parser.Reading one = new Parser.Reading(); one.dataMb = sum; show(c, one);
            }
            if (exp != null) s.r.expiry = exp;
            s.raw = reply.trim();
            s.rawCode = code;
            s.at = System.currentTimeMillis();
            if (got.isEmpty()) s.error = "لم يُعثر على باقة إنترنت مشترك فيها";
            else s.error = "";
            cb.ok(!got.isEmpty());
        });
    }

    private static void scanNext(Context c, Lines.Line l, Store.Snap s, String code, List<Menu.Opt> opts, int i,
                                 List<Store.Pkg> got, List<String> none, Runnable done) {
        if (i >= opts.size()) { done.run(); return; }
        Menu.Opt o = opts.get(i);
        String sub = Menu.chain(code, o.n);
        Progress p = progress.get(l.key());
        if (p != null) { p.step++; p.label = "حصة «" + o.label + "»"; p.code = sub; p.stepAt = System.currentTimeMillis(); tell(); }
        Ussd.Cb one = (reply, err) -> {
            if (reply == null) {
                if (Ussd.stops(err)) { s.error = err; done.run(); return; }
                none.add(o.label);
            } else {
                Parser.Reading r = Parser.parse(reply);
                Store.Pkg g = new Store.Pkg();
                g.name = o.label;
                if (Services.notSubscribed(reply) && r.dataMb == null) none.add(o.label);
                else if (r.dataMb != null) { g.mb = r.dataMb; g.total = r.dataTotalMb; g.expiry = r.expiry; got.add(g); }
                else if (Services.unlimited(o.label, reply) || r.expiry != null) { g.unlimited = Services.unlimited(o.label, reply); g.expiry = r.expiry; got.add(g); }
                else none.add(o.label);
            }
            scanNext(c, l, s, code, opts, i + 1, got, none, done);
        };
        if (Ussd.dialing(c)) {
            List<String> pk = new ArrayList<>();
            pk.add(o.n + "|" + o.label);
            Ussd.runPath(c, l.subId, code, pk, one);
        } else Ussd.run(c, l.subId, sub, one);
    }

    /** بعد أي قراءة: سجل الإنترنت والتنبيهات. */
    static void after(Context c, Lines.Line l, Store.Snap s) {
        long now = System.currentTimeMillis();
        if (s.r.dataMb != null && s.at > 0) Store.addHistory(c, l.key(), new Usage.Sample(s.at, s.r.dataMb));
        TimeZone tz = TimeZone.getDefault();
        double avg = Usage.average(Store.history(c, l.key()), now, 7, tz);
        List<Alerts.Alert> as = Alerts.check(l.title(), s.r, Store.limits(c), avg, now, tz, s.noNet && s.r.dataMb == null);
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
        cancelled = false;
        inAll = true;
        next(c, ls, 0, () -> { inAll = false; if (done != null) done.done(); });
    }

    private static void next(Context c, List<Lines.Line> ls, int i, Done done) {
        if (i >= ls.size() || cancelled) { if (done != null) done.done(); return; }
        line(c, ls.get(i), () -> next(c, ls, i + 1, done));
    }
}
