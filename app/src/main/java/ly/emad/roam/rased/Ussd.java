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

    static final String NO_NET = "ما فيش شبكة على الخط توا";
    static final String AIRPLANE = "الجوال في وضع الطيران";
    static final String NO_REPLY = "الشركة ما ردتش";

    /** أخطاء تعني إن الطلبات الباقية لنفس الخط بتفشل زيها: نوقفوا ما نعلقوش. */
    static boolean stops(String err) {
        return err != null && (err.startsWith(NO_NET) || err.startsWith(AIRPLANE) || err.startsWith(NO_REPLY));
    }

    /** ما فيش شبكة ولا وضع طيران: باقي أكواد الخط بتفشل زيها. (الشركة ما ردتش على كود: نكملوا الباقي.) */
    static boolean stopsLine(String err) {
        return err != null && (err.startsWith(NO_NET) || err.startsWith(AIRPLANE));
    }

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
        for (String p : picks) r = r.substring(0, r.length() - 1) + "*" + p + "#";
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
        Runnable finish = () -> h.postDelayed(Ussd::next, fake != null ? 50 : 700);
        Cb once = (reply, err) -> {
            if (over[0]) return;
            over[0] = true;
            ly.emad.roam.UssdWin.disarm();
            try { job.cb.done(reply, err); } catch (RuntimeException e) { Log.w(TAG, "cb", e); }
            finish.run();
        };
        final boolean win = ly.emad.roam.UssdWin.ready(j.c);
        h.postDelayed(() -> once.done(null, NO_REPLY + " خلال " + (TIMEOUT_MS / 1000) + " ثانية"
                + (win ? "" : " · لو ردت بقائمة، شغّل إمكانية الوصول لحارس باش يقراها")), TIMEOUT_MS);
        if (airplane(j.c)) { once.done(null, AIRPLANE); return; }
        sent.add(j.sub + "|" + j.code + (j.picks == null || j.picks.isEmpty() ? "" : " > " + String.join(" > ", j.picks)));
        // لو الشركة ردت بقائمة، سامسونج تفتحها في نافذتها: حارس يقراها ويرجّع نصها هنا
        if (win) ly.emad.roam.UssdWin.arm((text, menu) -> h.post(() -> once.done(text, null)), j.picks);
        if (j.picks != null && !j.picks.isEmpty() && !win) { once.done(null, "الشركة ما قبلتش الكود، وحارس يحتاج إمكانية الوصول باش يختار في نافذتها"); return; }
        Fake f = fake;
        if (f != null) {
            h.postDelayed(() -> {
                String r = f.reply(job.sub, job.code);
                if (r != null && r.startsWith("WIN")) {
                    // الشركة ردت بقائمة: نافذة مقلّدة زي نافذة سامسونج، وحارس يقراها
                    try {
                        android.content.Intent i = new android.content.Intent().setClassName(job.c.getPackageName(), "ly.emad.roam.FakeUssdActivity")
                                .putExtra("code", job.code).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                        job.c.startActivity(i);
                    } catch (RuntimeException e) { once.done(null, "فشل الطلب"); }
                    return;
                }
                if ("ERR:-1".equals(r)) {
                    if (win) h.postDelayed(() -> once.done(null, "الشركة ما قبلتش الكود (-1)"), 3000);
                    else once.done(null, "الشركة ما قبلتش الكود (-1)");
                    return;
                }
                if ("ERR:NONET".equals(r)) { once.done(null, NO_NET); return; }
                if ("ERR:SILENT".equals(r)) return;          // الشركة ما ترد: يخلص بالمهلة
                once.done(r, r == null ? "فشل الطلب" : null);
            }, fakeDelay);
            return;
        }
        if (!allowed(j.c)) { once.done(null, "إذن المكالمات مش مفعّل"); return; }
        try {
            TelephonyManager tm = j.c.getSystemService(TelephonyManager.class);
            if (tm == null) { once.done(null, "الجوال ما فيهش اتصالات"); return; }
            if (j.sub >= 0) tm = tm.createForSubscriptionId(j.sub);
            tm.sendUssdRequest(j.code, new TelephonyManager.UssdResponseCallback() {
                @Override public void onReceiveUssdResponse(TelephonyManager t, String req, CharSequence resp) {
                    once.done(resp == null ? "" : resp.toString(), null);
                }

                @Override public void onReceiveUssdResponseFailed(TelephonyManager t, String req, int code) {
                    String e = code == TelephonyManager.USSD_ERROR_SERVICE_UNAVAIL ? NO_NET : "الشركة ما قبلتش الكود (" + code + ")";
                    // سامسونج ساعات تقول فشل وبعدها تفتح القائمة في نافذتها: نستنوا النافذة شوية
                    if (win && code != TelephonyManager.USSD_ERROR_SERVICE_UNAVAIL) h.postDelayed(() -> once.done(null, e), 3000);
                    else once.done(null, e);
                }
            }, h);
        } catch (SecurityException e) {
            once.done(null, "إذن المكالمات مش مفعّل");
        } catch (RuntimeException e) {
            Log.w(TAG, "ussd", e);
            once.done(null, "تعذّر إرسال الكود");
        }
    }
}
