package ly.emad.roam.rased;

import android.content.Context;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import ly.emad.roam.UssdWin;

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
        long startAt, stepAt, doneAt, t0;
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

    // ------------------------------------------------------------------ جلسة تحديث (خط ولا كل الخطوط) تحت غطاء واحد
    private static long sesStart, sesOp;
    private static int sesLeft;
    private static boolean sesMany, sesTwins;
    private static String sesErr = "";

    private static void session(List<Lines.Line> ls) {
        Ussd.stopAsked = false;
        sesStart = SystemClock.elapsedRealtime();
        sesOp = 0;
        sesLeft = ls.size();
        sesMany = ls.size() > 1;
        sesErr = "";
        // خطين من نفس الشركة: الغطاء يكتب اسم الخط تحت العنوان
        sesTwins = false;
        for (int i = 0; i < ls.size(); i++) for (int k = i + 1; k < ls.size(); k++) if (ls.get(i).opName().equals(ls.get(k).opName())) sesTwins = true;
    }

    /** «إيقاف»: الطلب الماشي ينلغى، وما ينطلب حتى كود بعده، واللي انقرا يقعد. */
    static void stop() { Ussd.stop(); }

    /** يحدّث خط واحد: كود الرصيد ثم الإنترنت ثم الدقايق (اللي مش فاضي منهم). */
    static void line(Context c, Lines.Line l, Done done) {
        List<Lines.Line> one = new ArrayList<>();
        one.add(l);
        session(one);
        // خط ثاني من نفس الشركة في الجوال: نكتبوا اسم الخط
        for (Lines.Line o : Lines.all(c)) if (!o.key().equals(l.key()) && o.opName().equals(l.opName())) sesTwins = true;
        line0(c, l, done);
    }

    private static void line0(Context c, Lines.Line l, Done done) {
        List<Integer> kinds = new ArrayList<>();
        for (int k = Codes.BAL; k <= Codes.MIN; k++) {
            String code = Store.codeFor(c, l, k);
            if (!code.isEmpty() && Codes.valid(code, k)) kinds.add(k);
        }
        Store.Snap s = Store.snap(c, l.key());
        s.error = "";
        if (!kinds.isEmpty() && Ussd.dialing(c)) hold(l);
        UssdWin.meterReset();
        Progress p = new Progress();
        p.total = kinds.size();
        p.startAt = p.stepAt = System.currentTimeMillis();
        p.t0 = SystemClock.elapsedRealtime();
        progress.put(l.key(), p);
        if (kinds.isEmpty()) {
            s.error = l.foreign() ? "لا توجد أكواد لـ" + l.opName() + " · افتح «كاشف الأكواد»" : "لا يوجد كود استعلام محفوظ";
            p.err = s.error;
        }
        step(c, l, s, kinds, 0, done);
    }

    private static void step(Context c, Lines.Line l, Store.Snap s, List<Integer> kinds, int i, Done done) {
        Progress p = progress.get(l.key());
        // ما فيش شبكة، وضع الطيران، ولا الشركة ما ردتش: ما نكملوش باقي الأكواد (ما يعلقش)، وآخر قراية تقعد
        boolean stop = i > 0 && Ussd.stopsLine(s.error);
        if (stop || i >= kinds.size()) {
            long op = UssdWin.operatorMs();
            // نقيسوا اللي انطلب فعلا بس (بلا شبكة ولا وضع طيران ما فيش وقت شركة)
            if (p != null && op > 0 && !s.error.startsWith(Ussd.STOPPED)) { s.tookMs = SystemClock.elapsedRealtime() - p.t0; s.opMs = Math.min(op, s.tookMs); }
            else s.tookMs = s.opMs = 0;
            sesOp += s.opMs;
            sesLeft--;
            if (!s.error.isEmpty() && sesErr.isEmpty()) sesErr = (sesMany && !s.error.startsWith(Ussd.STOPPED) ? l.opName() + ": " : "") + s.error;
            if (kinds.isEmpty()) sesErr = sesErr.isEmpty() ? s.error : sesErr;
            if (sesLeft <= 0 || Ussd.stopAsked) release(s.at > 0);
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
            p.step = Math.max(i + 1, p.step + 1);
            p.label = Codes.KIND_NAME[kind];
            p.code = code;
            p.stepAt = System.currentTimeMillis();
            show(p);
            tell();
        }
        // من الهاتف نكتبوا الخيار في نافذة الشركة، فما نستعملوش الكود المتسلسل اللي تعلمناه
        String learned = Store.customFor(c, l, kind) || Ussd.dialing(c) ? "" : Store.learned(c, l.key(), kind);
        String fb = Store.customFor(c, l, kind) ? "" : Codes.menuFallback(l.op, kind);
        // لو الكود هذا جاب رقمه، نرجّعوا الخطأ اللي كان قبله (متاع كود ثاني) وما نمسحوهش:
        // كل رقم ما وصلش يقعد سببه ظاهر في الكرت
        String before = s.error;
        Ok next = got -> { if (got) s.error = before; step(c, l, s, kinds, i + 1, done); };
        if (!learned.isEmpty() && !learned.equals(code)) {
            // الطريق اللي لقيناه في القائمة قبل: نجربوه أول، ولو ما نفعش نرجعوا للكود الأصلي
            ask(c, l, s, kind, learned, 0, ok -> { if (ok || Ussd.stops(s.error)) next.ok(ok); else { Store.forget(c, l.key(), kind); ask(c, l, s, kind, code, 0, ok2 -> fallback(c, l, s, kind, code, fb, ok2, next)); } });
            return;
        }
        ask(c, l, s, kind, code, 0, ok -> fallback(c, l, s, kind, code, fb, ok, next));
    }

    interface Ok { void ok(boolean got); }

    /** غطاء واحد طول التحديث (ما يطلعش ويختفي مع كل كود): الشركة، شن ينطلب، والأرقام أول ما تنقرا. */
    private static void hold(Lines.Line l) {
        String who = sesTwins ? (l.name.isEmpty() ? l.title() : l.name) : "";
        ui(g -> g.readLine(l.opName(), who, Refresh::stop));
    }

    private static void show(Progress p) {
        String what = p.label;
        int step = p.step, total = Math.max(p.step, p.total);
        ui(g -> g.readStep(what, step, total));
    }

    private static void release(boolean hasOld) {
        long all = SystemClock.elapsedRealtime() - sesStart;
        String msg = sesErr.isEmpty() ? took(all, Math.min(sesOp, all)) : shortErr(sesErr, hasOld);
        boolean ok = sesErr.isEmpty();
        ui(g -> g.readEnd(ok, msg));
    }

    private interface OnCover { void on(ly.emad.roam.GuardService g); }

    private static void ui(OnCover f) {
        ly.emad.roam.GuardService g = ly.emad.roam.GuardService.self;
        if (g == null) return;
        if (main == null) main = new Handler(Looper.getMainLooper());
        if (Looper.myLooper() == Looper.getMainLooper()) f.on(g); else main.post(() -> f.on(g));
    }

    /** «خذت 9.4 ث · رد الشركة 7.9 ث · حارس 1.5 ث» */
    static String took(long all, long op) {
        // نقرّبوا الكل وحصة الشركة، والباقي بالطرح، باش المجموع يطلع صح
        long a = Math.round(all / 100.0), o = Math.min(a, Math.round(op / 100.0));
        return "استغرقت " + sec(a) + " ث · رد الشركة " + sec(o) + " ث · حارس " + sec(a - o) + " ث";
    }

    private static String sec(long tenths) { return tenths / 10 + "." + tenths % 10; }

    /** سبب الوقوف في سطر ولا سطرين، ومعاه إن القراءة القديمة ما راحتش. */
    static String shortErr(String e, boolean hasOld) {
        String x = e.length() > 90 ? e.substring(0, 90).trim() + "…" : e;
        return hasOld && e.contains(Ussd.NO_REPLY) ? x + "\nتبقى آخر قراءة في البطاقة" : x;
    }

    /** الأرقام اللي في رد واحد، بأسمائها وبوحداتها. */
    static List<String[]> landed(int kind, Parser.Reading r) {
        List<String[]> out = new ArrayList<>();
        if (r.balance != null) out.add(new String[]{"الرصيد", Alerts.money(r.balance) + " د.ل"});
        if (r.dataMb != null) out.add(new String[]{"الإنترنت المتبقي", size(r.dataMb)});
        if (r.minutes != null) out.add(new String[]{"الدقائق", r.minutes + " دقيقة" + (r.sms != null ? " · " + r.sms + " رسالة" : "")});
        else if (r.sms != null) out.add(new String[]{"الرسائل", r.sms + " رسالة"});
        if (r.expiry != null) out.add(new String[]{kind == Codes.DATA ? "تنتهي الباقة" : "الصلاحية", r.expiry});
        return out;
    }

    private static String size(double mb) {
        if (mb >= 1024) return String.format(java.util.Locale.US, "%.1f", mb / 1024).replace(".0", "") + " ج.ب";
        return Math.round(mb) + " م.ب";
    }

    private static void land(Lines.Line l, int kind, Parser.Reading r) {
        for (String[] x : landed(kind, r)) {
            // العملة لليبيانا والمدار بس: خط من دولة ثانية رصيده بعملتها، والكرت حتى هو يكتبه رقم بس
            String v = l.foreign() && x[0].equals("الرصيد") ? x[1].replace(" د.ل", "") : x[1];
            ui(g -> g.readValue(x[0], v));
        }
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
        String code = Codes.path(root, picks);
        Progress p = progress.get(l.key());
        if (p != null && p.running() && !code.equals(p.code)) { p.code = code; tell(); }
        if (!picks.isEmpty() && (Ussd.dialing(c) || Codes.windowOnly(root))) {
            // من الهاتف: نطلبوا الكود الأصلي ونكتبوا الخيارات في نافذة الشركة (نفس اللي تديره بيدك)
            Ussd.inquire(c, l.subId, root, picks, null, (r2, e2) -> handle(c, l, s, kind, root, picks, code, depth, r2, e2, cb));
            return;
        }
        Ussd.inquire(c, l.subId, code, null, menu -> choose(menu, kind), (reply, err) -> {
            List<String> ch = new ArrayList<>(Ussd.chosen);
            if (ch.isEmpty()) { handle(c, l, s, kind, root, picks, code, depth, reply, err, cb); return; }
            // اخترنا في نفس نافذة القائمة. لو ما نفعش، نعاودوا نطلبوا الكود ونكتبوا نفس الخيارات (الطريقة القديمة)
            boolean bad = reply == null ? !Ussd.stops(err) : Parser.parse(reply).error;
            if (bad) askPath(c, l, s, kind, root, ch, ch.size(), cb);
            else handle(c, l, s, kind, root, ch, Codes.path(root, ch), ch.size(), reply, err, cb);
        });
    }

    /** قائمة الشركة قدامنا: خيار الاستعلام اللي نبوه، ولا null (فيها رقم أصلا، قائمة باقات، ما فيش خيار يناسب، ولا وصلنا 3 مستويات). */
    static String choose(String menu, int kind) {
        Parser.Reading r = Parser.parse(menu);
        if (!r.menu || Ussd.chosen.size() >= Menu.MAX_DEPTH) return null;
        if (kind == Codes.DATA && Services.inquiryMenu(menu)) return null;
        Menu.Opt o = Menu.best(Menu.options(menu), kind);
        return o == null ? null : o.n + "|" + o.label;
    }

    private static void handle(Context c, Lines.Line l, Store.Snap s, int kind, String root, List<String> picks, String code,
                               int depth, String reply, String err, Ok cb) {
        if (reply == null) {
            if (err != null) s.error = err + (picks.isEmpty() || Ussd.stops(err) ? "" : " · " + code);
            cb.ok(false);
            return;
        }
        Parser.Reading r = Parser.parse(reply);
        if (kind == Codes.DATA && Services.noNet(reply)) {
            s.raw = reply.trim();
            noNet(s, code);
            cb.ok(true);
            return;
        }
        if (!r.empty()) {
            s.r.merge(r);
            if (kind == Codes.BAL) s.lineExp = r.expiry;
            if (r.dataMb != null) s.noNet = false;
            land(l, kind, r);
            s.raw = reply.trim();
            s.rawCode = code;
            s.at = System.currentTimeMillis();
            if (depth > 0 && !Ussd.dialing(c) && !Codes.windowOnly(root)) Store.learn(c, l.key(), kind, code);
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
            s.error = "قائمة " + code + " لا تحتوي على خيار «" + Codes.KIND_NAME[kind] + "» للاستعلام: " + all;
            cb.ok(false);
            return;
        }
        s.raw = reply.trim();
        s.rawCode = code;
        if (r.error) s.error = "ردت الشركة على " + code + " بخطأ";
        cb.ok(false);
    }

    static final String NO_NET = "لا يوجد اشتراك إنترنت";

    /** الشركة ردت إن الخط ما فيهش باقة: نكتبوها كما هي، والحصة القديمة تتمسح، بلا خطأ وبلا تنبيه. */
    private static void noNet(Store.Snap s, String code) {
        s.noNet();
        s.rawCode = code;
        s.at = System.currentTimeMillis();
        s.error = "";
        ui(g -> g.readValue("الإنترنت", NO_NET));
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
        final int[] noOne = {0};
        scanNext(c, l, s, code, list, 0, got, none, noOne, () -> {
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
            if (got.isEmpty() && noOne[0] == list.size()) {
                // كل باقة ردت الشركة عليها صراحة «غير مشترك»
                s.raw = reply.trim();
                noNet(s, code);
                cb.ok(true);
                return;
            }
            s.pkgs = got;
            if (!got.isEmpty()) s.noNet = false;
            s.pkgNone = none;
            for (Menu.Opt o : opts) if (!list.contains(o) && !none.contains(o.label)) none.add(o.label);
            double sum = 0, tot = 0;
            boolean anyMb = false, allTot = true;
            String exp = null;
            for (Store.Pkg g : got) {
                if (g.mb != null) { sum += g.mb; anyMb = true; if (g.total != null) tot += g.total; else allTot = false; }
                if (g.expiry != null && (exp == null || g.expiry.compareTo(exp) < 0)) exp = g.expiry;
            }
            if (anyMb) { s.r.dataMb = sum; s.r.dataTotalMb = allTot && tot > 0 ? tot : null; }
            if (exp != null) s.r.expiry = exp;
            Parser.Reading sumR = new Parser.Reading();
            if (anyMb) sumR.dataMb = sum;
            sumR.expiry = exp;
            land(l, Codes.DATA, sumR);
            s.raw = reply.trim();
            s.rawCode = code;
            s.at = System.currentTimeMillis();
            if (got.isEmpty()) s.error = "لم أجد باقة إنترنت مشتركًا فيها";
            else s.error = "";
            cb.ok(!got.isEmpty());
        });
    }

    private static void scanNext(Context c, Lines.Line l, Store.Snap s, String code, List<Menu.Opt> opts, int i,
                                 List<Store.Pkg> got, List<String> none, int[] noOne, Runnable done) {
        if (i >= opts.size()) { done.run(); return; }
        Menu.Opt o = opts.get(i);
        String sub = Menu.chain(code, o.n);
        Progress p = progress.get(l.key());
        if (p != null) { p.step++; p.label = "حصة «" + o.label + "»"; p.code = sub; p.stepAt = System.currentTimeMillis(); if (p.running()) show(p); tell(); }
        Ussd.Cb one = (reply, err) -> {
            if (reply == null) {
                if (Ussd.stops(err)) { s.error = err; done.run(); return; }
                none.add(o.label);
            } else {
                Parser.Reading r = Parser.parse(reply);
                Store.Pkg g = new Store.Pkg();
                g.name = o.label;
                if (Services.notSubscribed(reply) && r.dataMb == null) { none.add(o.label); if (Services.noNet(reply)) noOne[0]++; }
                else if (r.dataMb != null) { g.mb = r.dataMb; g.total = r.dataTotalMb; g.expiry = r.expiry; got.add(g); }
                else if (Services.unlimited(o.label, reply) || r.expiry != null) { g.unlimited = Services.unlimited(o.label, reply); g.expiry = r.expiry; got.add(g); }
                else none.add(o.label);
            }
            scanNext(c, l, s, code, opts, i + 1, got, none, noOne, done);
        };
        if (Ussd.dialing(c)) {
            List<String> pk = new ArrayList<>();
            pk.add(o.n + "|" + o.label);
            Ussd.inquire(c, l.subId, code, pk, null, one);
        } else Ussd.inquire(c, l.subId, sub, null, null, one);
    }

    /** بعد أي قراءة: سجل الإنترنت والتنبيهات. */
    static void after(Context c, Lines.Line l, Store.Snap s) {
        long now = System.currentTimeMillis();
        if (s.r.dataMb != null && s.at > 0) Store.addHistory(c, l.key(), new Usage.Sample(s.at, s.r.dataMb));
        TimeZone tz = TimeZone.getDefault();
        double avg = Usage.average(Store.history(c, l.key()), now, 7, tz);
        List<Alerts.Alert> as = Alerts.check(l.title(), s.r, Store.limits(c), avg, now, tz, s.noNet);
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
        session(ls);
        next(c, ls, 0, done);
    }

    private static void next(Context c, List<Lines.Line> ls, int i, Done done) {
        if (i >= ls.size() || Ussd.stopAsked) { if (done != null) done.done(); return; }
        line0(c, ls.get(i), () -> next(c, ls, i + 1, done));
    }
}
