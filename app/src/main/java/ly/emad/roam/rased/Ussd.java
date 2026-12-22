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

    private static final class Job { Context c; int sub; String code; Cb cb; }
    private static final ArrayDeque<Job> queue = new ArrayDeque<>();
    private static boolean busy;
    private static Handler h;

    static boolean allowed(Context c) {
        return c.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED;
    }

    static boolean busy() { synchronized (queue) { return busy || !queue.isEmpty(); } }

    static void run(Context c, int subId, String code, Cb cb) {
        if (h == null) h = new Handler(Looper.getMainLooper());
        Job j = new Job();
        j.c = c.getApplicationContext(); j.sub = subId; j.code = code; j.cb = cb;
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
            try { job.cb.done(reply, err); } catch (RuntimeException e) { Log.w(TAG, "cb", e); }
            finish.run();
        };
        h.postDelayed(() -> once.done(null, "الشركة ما ردتش في الوقت"), TIMEOUT_MS);
        sent.add(j.sub + "|" + j.code);
        Fake f = fake;
        if (f != null) {
            h.postDelayed(() -> {
                String r = f.reply(job.sub, job.code);
                once.done(r, r == null ? "فشل الطلب" : null);
            }, 250);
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
                    once.done(null, code == TelephonyManager.USSD_ERROR_SERVICE_UNAVAIL
                            ? "الخدمة مش متاحة على هالخط توا" : "الشركة رفضت الطلب (" + code + ")");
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
