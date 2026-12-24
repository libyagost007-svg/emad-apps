package ly.emad.roam.rased;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.telephony.TelephonyManager;
import android.os.SystemClock;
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
    static final String NO_REPLY = "لم تردّ الشركة";
    static final String LOCKED = "الهاتف مقفل · سنكمل عند فتحه";
    static final String CHANGED = "قائمة الشركة تغيّرت، ولم يُكتب فيها شيء";
    static final String CANCELLED = "تم إيقاف القراءة";
    static final String MENU_NEEDS_WIN = "ردّت الشركة بقائمة · فعّل إمكانية الوصول لإدارة لكي تقرأها (-1)";
    /** للاختبار: كأن الجوال مقفول (شاشة القفل). */
    static volatile boolean fakeLocked;

    /** أخطاء تعني إن الطلبات الباقية لنفس الخط بتفشل زيها: نوقفوا ما نعلقوش. */
    static boolean stops(String err) {
        return err != null && (err.startsWith(NO_NET) || err.startsWith(AIRPLANE) || err.startsWith(NO_REPLY) || err.startsWith(LOCKED) || err.startsWith(CANCELLED));
    }

    /** ما فيش شبكة ولا وضع طيران: باقي أكواد الخط بتفشل زيها. (الشركة ما ردتش على كود: نكملوا الباقي.) */
    static boolean stopsLine(String err) {
        return err != null && (err.startsWith(NO_NET) || err.startsWith(AIRPLANE) || err.startsWith(LOCKED) || err.startsWith(CANCELLED));
    }

    // «إدارة» 1.2: وقت كل طلب (من ما يطلع الكود لين يوصل الرد) — وقت الشركة. الباقي من الوقت الكلي هو وقتنا.
    static volatile long opMs;
    static volatile int jobs;
    /** آخر طلب: أوقات {انتظار قبل الطلب، الشركة، بعد الرد لين الطلب الجاي} بالملي ثانية. */
    static final List<long[]> steps = Collections.synchronizedList(new ArrayList<>());
    private static volatile Cb current;

    /** «إيقاف» من الغطاء: الطلب الحالي يرجع «وقّفت القراءة» والطابور يتمسح. */
    static void cancel() {
        synchronized (queue) { queue.clear(); }
        Cb c = current;
        if (h == null) h = new Handler(Looper.getMainLooper());
        h.post(() -> {
            ly.emad.roam.UssdWin.abort();
            if (c != null) c.done(null, CANCELLED);
        });
    }

    /**
     * بعد نافذة الشركة: كان يستنى 1.5 ثانية ثابتة قبل الكود الجاي. توا يكمّل أول ما نافذة الهاتف تتسكّر
     * (+150ms لين سامسونج ترتاح)، وحد أقصى 1.5 ثانية زي قبل لو ما قدرناش نشوف النوافذ.
     */
    static final long GAP_MAX = 1500, GAP_SETTLE = 150, GAP_POLL = 80;

    private static void afterWin(long since) {
        long el = SystemClock.uptimeMillis() - since;
        ly.emad.roam.GuardService s = ly.emad.roam.GuardService.self;
        boolean open = s != null && ly.emad.roam.UssdWin.phoneWindowOpen(s);
        if (el >= GAP_MAX || (!open && el >= GAP_SETTLE)) { gapDone(); return; }
        h.postDelayed(() -> afterWin(since), GAP_POLL);
    }

    private static long gapStart;
    private static void gapDone() {
        synchronized (steps) { if (!steps.isEmpty()) steps.get(steps.size() - 1)[2] = SystemClock.uptimeMillis() - gapStart; }
        next();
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

    private static final class Job { Context c; int sub; String code; Cb cb; List<String> picks; }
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

    private static void run(Context c, int subId, String code, List<String> picks, Cb cb) {
        if (h == null) h = new Handler(Looper.getMainLooper());
        Job j = new Job();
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
        final long t0 = SystemClock.uptimeMillis();
        final long[] st = {0, 0, 0};
        synchronized (steps) { steps.add(st); while (steps.size() > 30) steps.remove(0); }
        // بعد الرد: من الهاتف نكمّلوا أول ما نافذة سامسونج تتسكّر؛ من ورا (بلا نافذة) شوية صغيرة
        Runnable finish = () -> {
            gapStart = SystemClock.uptimeMillis();
            if (fake != null && !ly.emad.roam.UssdWin.ready(job.c)) h.postDelayed(Ussd::gapDone, 300);
            else if (ly.emad.roam.UssdWin.ready(job.c)) afterWin(gapStart);
            else h.postDelayed(Ussd::gapDone, 700);
        };
        Cb once = (reply, err) -> {
            if (over[0]) return;
            over[0] = true;
            current = null;
            st[1] = SystemClock.uptimeMillis() - t0;
            opMs += st[1];
            jobs++;
            ly.emad.roam.UssdWin.disarm();
            try { job.cb.done(reply, err); } catch (RuntimeException e) { Log.w(TAG, "cb", e); }
            finish.run();
        };
        current = once;
        final boolean win = ly.emad.roam.UssdWin.ready(j.c);
        h.postDelayed(() -> once.done(null, NO_REPLY + " خلال " + (TIMEOUT_MS / 1000) + " ثانية"), TIMEOUT_MS);
        if (airplane(j.c)) { once.done(null, AIRPLANE); return; }
        // من الهاتف، نافذة الشركة تطلع على شاشة القفل: نستنوا لين تفتح الجوال
        if (win && locked(j.c)) { once.done(null, LOCKED); return; }
        List<String> nums = new ArrayList<>();
        if (j.picks != null) for (String p : j.picks) nums.add(num(p));
        sent.add(j.sub + "|" + j.code + (nums.isEmpty() ? "" : " > " + String.join(" > ", nums)));
        if (win) {
            // من الهاتف: سامسونج تفتح نافذة الشركة، وحارس يقراها (ويكتب الخيارات فيها) تحت الغطاء
            ly.emad.roam.UssdWin.arm((text, menu) -> h.post(() -> {
                if (ly.emad.roam.UssdWin.CHANGED.equals(text)) once.done(null, CHANGED);
                else once.done(text, null);
            }), j.picks, true);
            if (fake != null) {
                h.postDelayed(() -> {
                    if (over[0]) return;   // انوقفت قبل ما «الشركة» ترد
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
        if (j.picks != null && !j.picks.isEmpty()) { once.done(null, "ردّت الشركة بقائمة، وتحتاج إدارة إمكانية الوصول لكي تختار منها"); return; }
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
            if (tm == null) { once.done(null, "الهاتف لا يدعم الاتصال"); return; }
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
