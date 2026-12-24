package ly.emad.roam.rased;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.telephony.TelephonyManager;
import android.util.Log;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * يطلب كود USSD من شريحة معيّنة في الخلفية ويرجّع رد الشركة نص (TelephonyManager.sendUssdRequest).
 * ما يفتحش شاشة الاتصال وما يحتاجش التصحيح اللاسلكي. الطلبات وحدة وحدة، لأن الشبكة ما تقبلش اثنين مع بعض.
 */
final class Ussd {
    private Ussd() { }

    static final String TAG = "Rased";

    interface Cb { void done(String reply, String error); }

    /** للاختبار: رد وهمي لكل كود (null = فشل). */
    interface Fake { String reply(int subId, String code); }

    static volatile Fake fake;
    static final List<String> sent = Collections.synchronizedList(new ArrayList<>());
    static volatile long TIMEOUT_MS = 35_000;
    /** للاختبار: كأن الجوال في وضع الطيران. */
    static volatile boolean fakeAirplane;
    /** للاختبار: قداش الرد الوهمي يتأخر. */
    static volatile long fakeDelay = 250;

    static final String NO_NET = "لا توجد شبكة على الخط الآن";
    static final String AIRPLANE = "الهاتف في وضع الطيران";
    static final String NO_REPLY = "لم ترد الشركة";
    static final String LOCKED = "الهاتف مقفل · افتحه ثم حدّث من جديد";
    static final String STOPPED = "أُوقفت القراءة";
    static final String CHANGED = "تغيّرت قائمة الشركة، ولم أكتب فيها شيئًا";
    static final String MENU_NEEDS_WIN = "ردت الشركة بقائمة · فعّل إمكانية الوصول لحارس ليقرأها (-1)";
    /** للاختبار: كأن الجوال مقفول (شاشة القفل). */
    static volatile boolean fakeLocked;

    /** أخطاء تعني إن الطلبات الباقية لنفس الخط بتفشل زيها: نوقفوا ما نعلقوش. */
    static boolean stops(String err) {
        return err != null && (err.startsWith(NO_NET) || err.startsWith(AIRPLANE) || err.startsWith(NO_REPLY) || err.startsWith(LOCKED) || err.startsWith(STOPPED));
    }

    /** ما فيش شبكة ولا وضع طيران: باقي أكواد الخط بتفشل زيها. (الشركة ما ردتش على كود: نكملوا الباقي.) */
    static boolean stopsLine(String err) {
        return err != null && (err.startsWith(NO_NET) || err.startsWith(AIRPLANE) || err.startsWith(LOCKED) || err.startsWith(STOPPED));
    }

    /**
     * نطلبوا الكود من الهاتف (زي ما تطلبه بيدك)؟ لما حارس يقدر يقرا نافذة الشركة: أي رد فيه قائمة ولا يستنى جواب،
     * أندرويد يرميه ويرجّع (-1) لو طلبناه من ورا (sendUssdRequest)، ومن الهاتف سامسونج تفتح نافذتها وحارس يقراها.
     */
    static boolean dialing(Context c) { return ly.emad.roam.UssdWin.ready(c); }

    static boolean locked(Context c) {
        if (fake != null) return fakeLocked;
        try {
            android.app.KeyguardManager km = c.getSystemService(android.app.KeyguardManager.class);
            return km != null && km.isKeyguardLocked();
        } catch (RuntimeException e) { return false; }
    }

    /** رقم الخيار من «2|الحصة الحالية». */
    static String num(String pick) { int b = pick.indexOf('|'); return b < 0 ? pick : pick.substring(0, b); }

    static boolean airplane(Context c) {
        if (fake != null) return fakeAirplane;
        try { return android.provider.Settings.Global.getInt(c.getContentResolver(), android.provider.Settings.Global.AIRPLANE_MODE_ON, 0) == 1; }
        catch (Exception e) { return false; }
    }

    private static final class Job {
        Context c; int sub; String code; Cb cb; List<String> picks;
        /** كود استعلام من «تحديث»: ينطلب أول ما نافذة اللي قبله تتسكّر، ويتوقف بـ«إيقاف». */
        boolean inq, retried;
        ly.emad.roam.UssdWin.Chooser choose;
    }

    /** أقصى انتظار لين نافذة الشركة تتسكّر قبل الكود الجاي (كان ثابت قبل 1.28). */
    static final long GAP_MAX = 1500;
    /** ضغط «إيقاف»: أي كود استعلام باقي ما ينطلبش. يتمسح مع كل تحديث جديد. */
    static volatile boolean stopAsked;
    /** الخيارات اللي اختارها حارس في نافذة آخر كود («1|الرصيد والصلاحية»). */
    static final List<String> chosen = Collections.synchronizedList(new ArrayList<>());
    /** للاختبار: نختاروا في نفس النافذة ولا نعاودوا نطلبوا الكود (الطريقة القديمة، وهي البديلة لو الأولى فشلت). */
    static volatile boolean sameWindow = true;
    private static Cb current;
    private static long lastReplyAt;

    /** كود استعلام. choose: لو الرد قائمة، شن نكتبوا فيها على طول. */
    static void inquire(Context c, int subId, String code, List<String> picks, ly.emad.roam.UssdWin.Chooser choose, Cb cb) {
        Job j = new Job();
        j.inq = true;
        j.choose = sameWindow ? choose : null;
        add(j, c, subId, code, picks, cb);
    }

    /** «إيقاف»: الطلب اللي ماشي يوقف توا، والباقي ما ينطلبش. */
    static void stop() {
        stopAsked = true;
        Cb k = current;
        if (k != null) k.done(null, STOPPED);
    }

    /** «خطأ في الاتصال أو رمز MMI غير صالح»: ممكن طلبناه قبل ما الشبكة تسكّر الجلسة اللي قبله. */
    private static boolean mmiError(String t) {
        String s = t == null ? "" : t.toLowerCase(java.util.Locale.ROOT);
        return s.contains("mmi") && Parser.parse(t).error;
    }
    private static final ArrayDeque<Job> queue = new ArrayDeque<>();
    private static boolean busy;
    private static Handler h;

    static boolean allowed(Context c) {
        return c.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED;
    }

    static boolean isFake() { return fake != null; }

    static boolean busy() { synchronized (queue) { return busy || !queue.isEmpty(); } }

    static void run(Context c, int subId, String code, Cb cb) { run(c, subId, code, null, cb); }

    /**
     * الكود الأصلي، وبعدين أرقام الخيارات تنكتب في نافذة الشركة واحد واحد (زي لما تختار بيدك).
     * نستعملوه لما الشركة ما تقبلش الكود المتسلسل (*000*2#). يحتاج إمكانية الوصول لحارس.
     */
    static void runPath(Context c, int subId, String root, List<String> picks, Cb cb) { run(c, subId, root, picks, cb); }

    /** «*000*2*1#» من «*000#» والأرقام 2 و1. */
    static String chained(String root, List<String> picks) {
        String r = root;
        for (String p : picks) r = r.substring(0, r.length() - 1) + "*" + num(p) + "#";
        return r;
    }

    private static void run(Context c, int subId, String code, List<String> picks, Cb cb) { add(new Job(), c, subId, code, picks, cb); }

    private static void add(Job j, Context c, int subId, String code, List<String> picks, Cb cb) {
        if (h == null) h = new Handler(Looper.getMainLooper());
        j.c = c.getApplicationContext(); j.sub = subId; j.code = code; j.cb = cb; j.picks = picks;
        synchronized (queue) {
            queue.add(j);
            if (busy) return;
            busy = true;
        }
        h.post(Ussd::next);
    }

    private static void next() {
        Job j;
        synchronized (queue) {
            j = queue.poll();
            if (j == null) { busy = false; return; }
        }
        final boolean[] over = {false};
        final Job job = j;
        final boolean win = ly.emad.roam.UssdWin.ready(j.c);
        // كود جا طول ورا اللي قبله (قبل الثانية ونص القديمة)
        final boolean quick = win && android.os.SystemClock.elapsedRealtime() - lastReplyAt < GAP_MAX;
        final boolean[] cut = {false};
        Runnable finish = () -> {
            if (!win || !job.inq) { h.postDelayed(Ussd::next, fake != null ? 300 : win ? GAP_MAX : 700); return; }
            // الكود الجاي ينطلب أول ما نافذة الشركة تختفي. ولو وقفنا ولا ما ردتش، نلغوا الطلب ونسكّروا نافذته أول
            if (cut[0]) ly.emad.roam.UssdWin.drain(() -> h.post(Ussd::next), stopAsked ? 4000 : GAP_MAX, 8000);
            else ly.emad.roam.UssdWin.whenClosed(() -> h.post(Ussd::next), GAP_MAX);
        };
        final Runnable[] late = new Runnable[1];
        Cb once = (reply, err) -> {
            if (over[0]) return;
            over[0] = true;
            current = null;
            h.removeCallbacks(late[0]);
            cut[0] = win && reply == null && ly.emad.roam.UssdWin.waitingReply();
            ly.emad.roam.UssdWin.answered();
            ly.emad.roam.UssdWin.disarm();
            lastReplyAt = android.os.SystemClock.elapsedRealtime();
            try { job.cb.done(reply, err); } catch (RuntimeException e) { Log.w(TAG, "cb", e); }
            finish.run();
        };
        chosen.clear();
        late[0] = () -> once.done(null, NO_REPLY + " خلال " + (TIMEOUT_MS / 1000) + " ثانية");
        if (j.inq) current = once;
        if (j.inq && stopAsked) { once.done(null, STOPPED); return; }
        h.postDelayed(late[0], TIMEOUT_MS);
        if (airplane(j.c)) { once.done(null, AIRPLANE); return; }
        // من الهاتف، نافذة الشركة تطلع على شاشة القفل: نستنوا لين تفتح الجوال
        if (win && locked(j.c)) { once.done(null, LOCKED); return; }
        List<String> nums = new ArrayList<>();
        if (j.picks != null) for (String p : j.picks) nums.add(num(p));
        sent.add(j.sub + "|" + j.code + (nums.isEmpty() ? "" : " > " + String.join(" > ", nums)));
        if (win) {
            // من الهاتف: سامسونج تفتح نافذة الشركة، وحارس يقراها (ويكتب الخيارات فيها) تحت الغطاء
            final long dialAt = android.os.SystemClock.elapsedRealtime();
            ly.emad.roam.UssdWin.Chooser choose = j.choose == null ? null : menu -> {
                String p = job.choose.pick(menu);
                if (p == null) return null;
                chosen.add(p);
                List<String> n = new ArrayList<>();
                for (String x : chosen) n.add(num(x));
                sent.add(job.sub + "|" + job.code + " > " + String.join(" > ", n));
                // المهلة لكل رد بروحه: الشركة بدت ترد على الخيار من توا
                h.removeCallbacks(late[0]);
                h.postDelayed(late[0], TIMEOUT_MS);
                return p;
            };
            ly.emad.roam.UssdWin.arm((text, menu) -> h.post(() -> {
                if (over[0]) return;
                if (job.inq && quick && !job.retried && chosen.isEmpty() && mmiError(text)
                        && android.os.SystemClock.elapsedRealtime() - dialAt < 5000) {
                    // طلبناه بسرعة والشبكة ما كملتش تسكير الجلسة اللي قبله: مرة وحدة زيادة بالانتظار القديم
                    over[0] = true;
                    current = null;
                    h.removeCallbacks(late[0]);
                    job.retried = true;
                    synchronized (queue) { queue.addFirst(job); }
                    h.postDelayed(Ussd::next, GAP_MAX);
                    return;
                }
                if (ly.emad.roam.UssdWin.CHANGED.equals(text)) once.done(null, CHANGED);
                else once.done(text, null);
            }), j.picks, true, choose);
            ly.emad.roam.UssdWin.asked();
            if (fake != null) {
                h.postDelayed(() -> {
                    if (over[0]) return;
                    try {
                        android.content.Intent i = new android.content.Intent().setClassName(job.c.getPackageName(), "ly.emad.roam.FakeUssdActivity")
                                .putExtra("code", job.code).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                        job.c.startActivity(i);
                    } catch (RuntimeException e) { once.done(null, "فشل الطلب"); }
                }, fakeDelay);
                return;
            }
            String e = Caller.call(j.c, j.sub, j.code);
            if (e != null) once.done(null, e);
            return;
        }
        if (j.picks != null && !j.picks.isEmpty()) { once.done(null, "ردت الشركة بقائمة، ويحتاج حارس إلى إمكانية الوصول ليختار منها"); return; }
        ly.emad.roam.UssdWin.asked();
        Fake f = fake;
        if (f != null) {
            h.postDelayed(() -> {
                String r = f.reply(job.sub, job.code);
                if ("ERR:-1".equals(r)) { once.done(null, MENU_NEEDS_WIN); return; }
                if ("ERR:NONET".equals(r)) { once.done(null, NO_NET); return; }
                if ("ERR:SILENT".equals(r)) return;          // الشركة ما ترد: يخلص بالمهلة
                once.done(r, r == null ? "فشل الطلب" : null);
            }, fakeDelay);
            return;
        }
        if (!allowed(j.c)) { once.done(null, "إذن المكالمات غير مفعّل"); return; }
        try {
            TelephonyManager tm = j.c.getSystemService(TelephonyManager.class);
            if (tm == null) { once.done(null, "لا يدعم الهاتف الاتصالات"); return; }
            if (j.sub >= 0) tm = tm.createForSubscriptionId(j.sub);
            tm.sendUssdRequest(j.code, new TelephonyManager.UssdResponseCallback() {
                @Override public void onReceiveUssdResponse(TelephonyManager t, String req, CharSequence resp) {
                    once.done(resp == null ? "" : resp.toString(), null);
                }

                @Override public void onReceiveUssdResponseFailed(TelephonyManager t, String req, int code) {
                    // (-1): الشركة ردت بقائمة ولا بشاشة تستنى جواب، وأندرويد رمى نصها (ما يرجّعه للتطبيقات)
                    once.done(null, code == TelephonyManager.USSD_ERROR_SERVICE_UNAVAIL ? NO_NET
                            : code == TelephonyManager.USSD_RETURN_FAILURE ? MENU_NEEDS_WIN : "لم تقبل الشركة الكود (" + code + ")");
                }
            }, h);
        } catch (SecurityException e) {
            once.done(null, "إذن المكالمات غير مفعّل");
        } catch (RuntimeException e) {
            Log.w(TAG, "ussd", e);
            once.done(null, "تعذّر إرسال الكود");
        }
    }
}
