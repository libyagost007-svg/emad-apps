package ly.emad.roam;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.telephony.NetworkRegistrationInfo;
import android.telephony.ServiceState;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * يلاحظ لما خط مثبّت (زي المدار على 3G) يتبدّل نوعه من برّا حارس، ويبعث إشعار بضغطة وحدة ترجّعه.
 * البطارية: ما يسمع شي إلا لو فيه خط مثبّت ينلاحظ تبديله، والشاشة مفتوحة. لما تطفى الشاشة يبطل، ولما تنفتح
 * أندرويد يعطيه الحالة مرة وحدة. ما فيش مؤقت يدور: مؤقت واحد للنظرة الثانية وقت الشك بس.
 */
final class NetWatch {
    static final String CH = "roam_pin_v1";

    private final Context c;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final List<TelephonyCallback> cbs = new ArrayList<>();
    private final List<TelephonyManager> tms = new ArrayList<>();
    private BroadcastReceiver screen;
    private int late;

    NetWatch(Context c) { this.c = c; }

    /** حالة كل خط مثبّت (بالاسم). */
    private static final Map<String, PinLogic.State> states = new HashMap<>();
    /** للاختبار: كم مستمع شغال توا. */
    static volatile int listeners;
    /** للاختبار: على شن مسجّل كل خط. */
    static volatile java.util.function.IntFunction<String> fakeNow;

    static boolean needed(Context c) {
        for (String t : Lines.pins(c).values()) if (PinLogic.visible(t)) return true;
        return false;
    }

    /** يشتغل ولا يبطل حسب الخطوط المثبّتة. ينادى لما الخدمة تشتغل، ولما يتبدّل تثبيت، وبعد أي عملية. */
    void sync() {
        boolean need = Build.VERSION.SDK_INT >= 31 && needed(c) && Lines.canRead(c);
        if (need && screen == null) {
            screen = new BroadcastReceiver() {
                @Override public void onReceive(Context x, Intent i) {
                    if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) unhook(); else { late = 0; hook(); }
                }
            };
            IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
            f.addAction(Intent.ACTION_USER_PRESENT);
            c.registerReceiver(screen, f);          // رسائل النظام بس
        }
        if (!need) { stop(); return; }
        late = 0;
        PowerManager pm = c.getSystemService(PowerManager.class);
        if (pm == null || pm.isInteractive()) hook(); else unhook();
    }

    void stop() {
        unhook();
        if (screen != null) { try { c.unregisterReceiver(screen); } catch (RuntimeException ignored) { } screen = null; }
    }

    private void unhook() {
        h.removeCallbacksAndMessages(null);
        for (int i = 0; i < cbs.size(); i++) try { tms.get(i).unregisterTelephonyCallback(cbs.get(i)); } catch (RuntimeException ignored) { }
        cbs.clear(); tms.clear();
        listeners = 0;
        synchronized (states) { for (PinLogic.State s : states.values()) s.since = 0; }
    }

    private void hook() {
        unhook();
        if (Build.VERSION.SDK_INT < 31) return;
        Map<String, String> pins = Lines.pins(c);
        TelephonyManager base = c.getSystemService(TelephonyManager.class);
        if (base == null) return;
        for (Lines.Line l : Lines.load(c)) {
            String pin = pins.get(l.name);
            if (!PinLogic.visible(pin)) continue;
            if (!l.on() || l.id < 0) continue;
            try {
                TelephonyManager tm = base.createForSubscriptionId(l.id);
                Cb cb = new Cb(this, l.name);
                tm.registerTelephonyCallback(c.getMainExecutor(), cb);
                tms.add(tm); cbs.add(cb);
            } catch (RuntimeException ignored) { }
        }
        listeners = cbs.size();
        // بعد إعادة التشغيل الشرائح تاخذ شوية لين تبان: نعاودوا مرتين بس (الخط اللي قفله حارس ما نستنوهش)
        boolean missing = false;
        for (Map.Entry<String, String> e : pins.entrySet())
            if (PinLogic.visible(e.getValue()) && !Lines.offMarked(c, e.getKey()) && !hooked(e.getKey())) missing = true;
        if (missing && late < 2) { late++; h.postDelayed(this::hook, 20_000); }
    }

    private boolean hooked(String line) {
        for (TelephonyCallback cb : cbs) if (cb instanceof Cb && ((Cb) cb).line.equals(line)) return true;
        return false;
    }

    private static final class Cb extends TelephonyCallback implements TelephonyCallback.ServiceStateListener {
        private final NetWatch w; private final String line;
        Cb(NetWatch w, String line) { this.w = w; this.line = line; }
        @Override public void onServiceStateChanged(ServiceState ss) { w.look(line, rankOf(ss), ss != null && ss.getRoaming()); }
    }

    /** أعلى نوع الخط مسجّل عليه على الشبكة الخلوية (الواي فاي ما ينحسبش). */
    static int rankOf(ServiceState ss) {
        if (ss == null || Build.VERSION.SDK_INT < 30) return 0;
        int best = 0;
        for (NetworkRegistrationInfo n : ss.getNetworkRegistrationInfoList())
            if (n.isRegistered() && n.getTransportType() == 1 /* WWAN */) best = Math.max(best, PinLogic.rank(n.getAccessNetworkTechnology()));
        return best;
    }

    /** الخط على شن مسجّل توا؟ «5G» ولا «LTE» ولا «3G» ولا «2G»، ولا null. */
    static String now(Context c, int subId) {
        if (fakeNow != null) return fakeNow.apply(subId);
        try { return PinLogic.name(rankOf(c.getSystemService(TelephonyManager.class).createForSubscriptionId(subId).getServiceState())); }
        catch (RuntimeException e) { return null; }
    }

    private void look(String line, int rank, boolean roaming) {
        long wait = judge(c, line, rank, roaming || busy(), SystemClock.elapsedRealtime());
        if (wait <= 0) return;
        // النظرة الثانية: نسألوا النظام من جديد، ما نعتمدوش على اللي وصل قبل
        h.postDelayed(() -> {
            Lines.Line l = Lines.find(c, line);
            if (l == null || l.id < 0) return;
            try {
                ServiceState ss = c.getSystemService(TelephonyManager.class).createForSubscriptionId(l.id).getServiceState();
                look(line, rankOf(ss), ss != null && ss.getRoaming());
            } catch (RuntimeException ignored) { }
        }, wait);
    }

    private boolean busy() {
        GuardService g = GuardService.self;
        if (g != null && g.busy()) return true;
        AudioManager am = c.getSystemService(AudioManager.class);
        return am != null && am.getMode() != AudioManager.MODE_NORMAL;
    }

    /** يحكم على حالة خط ويبعث الإشعار ولا يشيله. يرجع بعد كم ننظروا ثاني (0 = لا). */
    static long judge(Context c, String line, int rank, boolean busy, long now) {
        String pin = Lines.pin(c, line);
        PinLogic.State s;
        synchronized (states) { s = states.get(line); if (s == null) states.put(line, s = new PinLogic.State()); }
        int r = PinLogic.step(s, pin, rank, busy, now);
        if (r == PinLogic.ALERT) tell(c, line, pin, PinLogic.name(rank));
        else if (r == PinLogic.BACK) clear(c, line);
        return PinLogic.nextLook(s, now);
    }

    /** النوع ترجّع (من حارس ولا انشال التثبيت): الإشعار ينشال والحساب يبدا من أول. */
    static void settled(Context c, String line) {
        synchronized (states) { PinLogic.State s = states.get(line); if (s != null) { s.since = 0; s.told = false; } }
        clear(c, line);
    }

    static int id(String line) { return ("pin:" + line).hashCode(); }

    private static void clear(Context c, String line) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm != null) nm.cancel(id(line));
    }

    static void tell(Context c, String line, String pin, String now) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return;
        if (nm.getNotificationChannel(CH) == null) {
            NotificationChannel ch = new NotificationChannel(CH, "نوع الشبكة المثبّت", NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("عندما يتغيّر نوع شبكة خط ثبّتّه");
            ch.setSound(null, null);
            nm.createNotificationChannel(ch);
        }
        PendingIntent fix = PendingIntent.getActivity(c, id(line),
                new Intent("ly.emad.roam.RUN").setClass(c, ActionActivity.class).setData(android.net.Uri.parse("roam-pin:" + android.net.Uri.encode(line)))
                        .putExtra("target", line).putExtra("op", GuardService.SET_NET).putExtra("mode", pin)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        String body = "الخط متصل الآن بـ" + now + "، والمثبّت " + pin + ". اضغط لإعادته.";
        nm.notify(id(line), new Notification.Builder(c, CH)
                .setSmallIcon(R.drawable.ic_tile).setColor(0xFFC79A3E)
                .setContentTitle("تغيّر نوع الشبكة على " + line)
                .setContentText(body).setStyle(new Notification.BigTextStyle().bigText(body))
                .setContentIntent(fix)
                .addAction(new Notification.Action.Builder(null, "إعادة " + pin, fix).build())
                .setAutoCancel(true).setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_STATUS)
                .build());
    }
}
