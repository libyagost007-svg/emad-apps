package ly.emad.rasad;

import android.accessibilityservice.AccessibilityService;
import android.app.Notification;
import android.app.NotificationManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.List;

/**
 * الإرجاع التلقائي بدون ADB: يفتح لوحة الإعدادات السريعة، يشغّل وضع الطيران،
 * ينتظر ثواني، ثم يطفئه — فيضطر المودم لإعادة التسجيل في الشبكة.
 * أهم قاعدة: لا يترك الجوال أبدًا على وضع الطيران.
 */
public class FixService extends AccessibilityService {
    static volatile FixService self;
    static volatile Result last;

    static final String[] AIRPLANE = {"وضع الطيران", "الطيران", "airplane", "aeroplane", "flight mode", "flight"};

    static final class Result {
        boolean ok;
        String msg = "";
        StringBuilder trail = new StringBuilder();
        long ms;
    }

    interface Done { void done(Result r); }

    private final Handler h = new Handler(Looper.getMainLooper());
    private volatile boolean busy;

    @Override protected void onServiceConnected() { self = this; }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }
    @Override public void onInterrupt() { }
    @Override public void onDestroy() { if (self == this) self = null; super.onDestroy(); }

    static boolean ready() { return self != null; }
    boolean busy() { return busy; }

    static void cycle(long holdMs, Done done) {
        FixService s = self;
        if (s == null) {
            Result r = new Result();
            r.msg = "خدمة الإرجاع غير مفعّلة في إمكانية الوصول";
            done.done(r);
            return;
        }
        s.run(holdMs, done);
    }

    private boolean airplane() {
        return Settings.Global.getInt(getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) == 1;
    }

    private void run(long holdMs, Done done) {
        if (busy) { Result r = new Result(); r.msg = "محاولة سابقة ما زالت جارية"; done.done(r); return; }
        busy = true;
        final Result r = new Result();
        final long t0 = SystemClock.uptimeMillis();
        new Thread(() -> {
            try {
                if (airplane()) { r.msg = "وضع الطيران شغّال من قبل، لم ألمسه"; return; }
                step(r, "فتح اللوحة");
                if (!toggle(r, true)) {
                    closePanel(r);
                    if (airplane()) ensureOff(r); // احتياط
                    return;
                }
                closePanel(r);
                step(r, "انتظار " + holdMs / 1000 + " ث");
                SystemClock.sleep(holdMs);
                if (!ensureOff(r)) return;
                r.ok = true;
                r.msg = "تمت الدورة: شُغّل وضع الطيران ثم أُطفئ";
            } catch (RuntimeException e) {
                r.msg = "خطأ: " + e.getMessage();
                if (airplane()) ensureOff(r);
            } finally {
                r.ms = SystemClock.uptimeMillis() - t0;
                last = r;
                busy = false;
                h.post(() -> done.done(r));
            }
        }, "rasad-fix").start();
    }

    /** يطفئ وضع الطيران مهما حصل: ٤ محاولات، ثم إشعار عاجل للمستخدم. */
    private boolean ensureOff(Result r) {
        for (int i = 0; i < 4 && airplane(); i++) {
            step(r, "إطفاء الطيران (محاولة " + (i + 1) + ")");
            toggle(r, false);
            closePanel(r);
            if (airplane()) SystemClock.sleep(1500);
        }
        if (airplane()) {
            r.msg = "تعذّر إطفاء وضع الطيران — أطفئه يدويًا";
            urgent();
            return false;
        }
        return true;
    }

    /** يضغط زر الطيران وينتظر حتى يصبح بالحالة المطلوبة. */
    private boolean toggle(Result r, boolean wantOn) {
        AccessibilityNodeInfo n = null;
        for (int attempt = 0; attempt < 3 && n == null; attempt++) {
            performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS);
            // ننتظر حتى تنفتح اللوحة (قد تتأخر على جوال مشغول)
            long until = SystemClock.uptimeMillis() + 3000;
            while (n == null && SystemClock.uptimeMillis() < until) {
                SystemClock.sleep(250);
                n = find();
            }
            if (n == null) {
                // قد يكون الزر في صفحة ثانية من اللوحة
                AccessibilityNodeInfo sc = scrollable();
                if (sc != null) {
                    sc.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
                    SystemClock.sleep(600);
                    n = find();
                }
            }
        }
        if (n == null) {
            r.msg = "لم أجد زر «وضع الطيران» في اللوحة السريعة";
            step(r, "الزر غير موجود؛ ما ظهر: " + seen());
            return false;
        }
        AccessibilityNodeInfo c = n;
        while (c != null && !c.isClickable()) c = c.getParent();
        if (c == null) c = n;
        step(r, "ضغط «" + label(n) + "»");
        c.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        long end = SystemClock.uptimeMillis() + 6000;
        while (airplane() != wantOn && SystemClock.uptimeMillis() < end) SystemClock.sleep(150);
        boolean ok = airplane() == wantOn;
        step(r, ok ? (wantOn ? "الطيران شغّال" : "الطيران مطفأ") : "لم تتغير الحالة");
        if (!ok && wantOn) r.msg = "ضُغط الزر لكن وضع الطيران لم يتغير";
        return ok;
    }

    private void closePanel(Result r) {
        performGlobalAction(GLOBAL_ACTION_BACK);
        SystemClock.sleep(350);
        if (systemUiInFront()) { performGlobalAction(GLOBAL_ACTION_BACK); SystemClock.sleep(300); }
        step(r, "إغلاق اللوحة");
    }

    private boolean systemUiInFront() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        return root != null && root.getPackageName() != null && root.getPackageName().toString().contains("systemui");
    }

    private AccessibilityNodeInfo find() {
        for (AccessibilityNodeInfo root : roots()) {
            AccessibilityNodeInfo n = search(root);
            if (n != null) return n;
        }
        return null;
    }

    /** نصوص اللوحة الظاهرة — تُكتب في التقرير لو لم نجد الزر. */
    private String seen() {
        StringBuilder sb = new StringBuilder();
        for (AccessibilityNodeInfo root : roots()) collect(root, sb);
        String t = sb.toString();
        return t.length() > 400 ? t.substring(0, 400) + "…" : (t.isEmpty() ? "(لا شيء)" : t);
    }

    private static void collect(AccessibilityNodeInfo n, StringBuilder sb) {
        if (n == null || sb.length() > 450) return;
        CharSequence t = n.getText() != null ? n.getText() : n.getContentDescription();
        if (t != null && t.length() > 0) sb.append(t).append(" | ");
        for (int i = 0; i < n.getChildCount(); i++) collect(n.getChild(i), sb);
    }

    private java.util.ArrayList<AccessibilityNodeInfo> roots() {
        java.util.ArrayList<AccessibilityNodeInfo> out = new java.util.ArrayList<>();
        try {
            List<AccessibilityWindowInfo> ws = getWindows();
            for (AccessibilityWindowInfo w : ws) {
                AccessibilityNodeInfo r = w.getRoot();
                if (r != null && r.getPackageName() != null && r.getPackageName().toString().contains("systemui")) out.add(r);
            }
        } catch (RuntimeException ignored) { }
        if (out.isEmpty()) { AccessibilityNodeInfo r = getRootInActiveWindow(); if (r != null) out.add(r); }
        return out;
    }

    static boolean isAirplaneLabel(CharSequence s) {
        if (s == null) return false;
        String t = s.toString().toLowerCase(java.util.Locale.ROOT);
        for (String k : AIRPLANE) if (t.contains(k)) return true;
        return false;
    }

    private static String label(AccessibilityNodeInfo n) {
        CharSequence t = n.getText() != null ? n.getText() : n.getContentDescription();
        return t == null ? "?" : t.toString();
    }

    private static AccessibilityNodeInfo search(AccessibilityNodeInfo n) {
        if (n == null) return null;
        if (n.isVisibleToUser() && (isAirplaneLabel(n.getText()) || isAirplaneLabel(n.getContentDescription()))) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo f = search(n.getChild(i));
            if (f != null) return f;
        }
        return null;
    }

    private AccessibilityNodeInfo scrollable() {
        for (AccessibilityNodeInfo root : roots()) {
            AccessibilityNodeInfo s = findScrollable(root);
            if (s != null) return s;
        }
        return null;
    }

    private static AccessibilityNodeInfo findScrollable(AccessibilityNodeInfo n) {
        if (n == null) return null;
        if (n.isScrollable()) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo f = findScrollable(n.getChild(i));
            if (f != null) return f;
        }
        return null;
    }

    private static void step(Result r, String s) {
        if (r.trail.length() > 0) r.trail.append(" ← ");
        r.trail.append(s);
    }

    private void urgent() {
        try {
            Notification n = new Notification.Builder(this, Alerts.CH_ALERT)
                    .setSmallIcon(R.drawable.ic_stat).setColor(Ui.RED)
                    .setContentTitle("وضع الطيران ما زال شغّالًا")
                    .setContentText("رَصَد لم يستطع إطفاءه — أطفئه من اللوحة السريعة الآن")
                    .setContentIntent(Alerts.open(this)).build();
            getSystemService(NotificationManager.class).notify(3, n);
            Alerts.play(Tones.loss(), true);
        } catch (RuntimeException ignored) { }
    }
}
