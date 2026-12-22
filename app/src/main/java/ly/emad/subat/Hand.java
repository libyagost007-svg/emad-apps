package ly.emad.subat;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.graphics.Path;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * «الموصّل»: خدمة إمكانية الوصول التي تحل محل التصحيح اللاسلكي.
 * تفتح صفحة «معلومات التطبيق» لكل تطبيق مختار، تضغط «فرض الإيقاف» ثم «موافق»، وتنتقل للتالي.
 * التطبيق الموقوف إجباريًا يبقى نائمًا (بلا خلفية ولا منبهات ولا إشعارات) لين تفتحه أنت.
 */
public class Hand extends AccessibilityService {
    static volatile Hand self;
    /** آخر خطوات الدفعة (للتشخيص). */
    static volatile String trace = "";

    private static void t(String x) {
        String s = trace + x + " | ";
        trace = s.length() > 1500 ? s.substring(s.length() - 1500) : s;
        android.util.Log.i("SubatHand", x);
    }

    /** نتيجة دفعة: كم توقف، كم كان موقوفًا أصلًا، كم فشل، وآخر سبب. */
    static final class Out { int done, already, failed; String err; final List<String> ok = new ArrayList<>(); }

    interface Done { void done(Out o); }

    private final Handler h = new Handler(Looper.getMainLooper());
    private final ArrayDeque<String[]> queue = new ArrayDeque<>(); // {pkg, label}
    private boolean running, enable, lock, toSubat;
    private Done cb;
    private Out out;
    private String[] cur;
    private int phase;
    private long phaseAt;
    private String settingsPkg = "com.android.settings";

    @Override protected void onServiceConnected() {
        self = this;
        try {
            ResolveInfo r = getPackageManager().resolveActivity(
                    new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())), 0);
            if (r != null && r.activityInfo != null) settingsPkg = r.activityInfo.packageName;
        } catch (RuntimeException ignored) { }
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (running && e != null && e.getPackageName() != null) { h.removeCallbacks(tick); h.postDelayed(tick, 120); }
    }

    @Override public void onInterrupt() { }

    @Override public boolean onUnbind(Intent i) {
        self = null;
        if (running) { if (out != null) out.err = "أُطفئ الموصّل أثناء العمل"; finish(); }
        return false;
    }

    @Override public void onDestroy() { self = null; super.onDestroy(); }

    // ───────────── واجهة لبقية التطبيق ─────────────

    /** مفعّل في إعدادات إمكانية الوصول؟ */
    static boolean on() { return self != null; }

    /**
     * ينفذ دفعة وينتظر نهايتها (لا يُستدعى من الخيط الرئيسي).
     * enable=false: فرض إيقاف. enable=true: تفعيل تطبيق معطّل من النسخ القديمة.
     */
    static Out runBlocking(List<String[]> apps, boolean enable, boolean lock, boolean toSubat) {
        Out res = new Out();
        Hand s = self;
        if (s == null) { res.err = "فعّل «الموصّل» من إعدادات إمكانية الوصول"; res.failed = apps.size(); return res; }
        if (apps.isEmpty()) return res;
        CountDownLatch done = new CountDownLatch(1);
        final Out[] box = {res};
        s.h.post(() -> s.start(apps, enable, lock, toSubat, o -> { box[0] = o; done.countDown(); }));
        try { done.await(10_000L * apps.size() + 15_000L, TimeUnit.MILLISECONDS); } catch (InterruptedException ignored) { }
        return box[0];
    }

    // ───────────── الآلة ─────────────

    private void start(List<String[]> apps, boolean en, boolean lk, boolean back, Done d) {
        if (running) { Out o = new Out(); o.err = "فيه عملية شغالة، استنى شوية"; o.failed = apps.size(); d.done(o); return; }
        KeyguardManager km = getSystemService(KeyguardManager.class);
        if (km != null && km.isKeyguardLocked()) { Out o = new Out(); o.err = "الشاشة مقفولة: افتح القفل وعاود"; o.failed = apps.size(); d.done(o); return; }
        running = true; enable = en; lock = lk; toSubat = back; cb = d; out = new Out();
        t("بدء " + apps.size() + (en ? " تمكين" : " إيقاف"));
        queue.clear();
        queue.addAll(apps);
        if (Build.VERSION.SDK_INT >= 31) performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE);
        next();
    }

    private void next() {
        h.removeCallbacks(tick);
        cur = queue.poll();
        if (cur == null) { finish(); return; }
        phase = 0;
        phaseAt = SystemClock.uptimeMillis();
        t("فتح " + cur[0]);
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + cur[0]))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK
                            | Intent.FLAG_ACTIVITY_NO_ANIMATION | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS));
        } catch (RuntimeException e) {
            fail("تعذر فتح صفحة " + cur[1]);
            return;
        }
        h.postDelayed(tick, 450);
    }

    private final Runnable tick = this::step;

    private void step() {
        if (!running || cur == null || phase == 2) return;
        long el = SystemClock.uptimeMillis() - phaseAt;
        List<AccessibilityNodeInfo> roots = roots();
        if (phase == 0) {
            boolean page = false, mine = false;
            AccessibilityNodeInfo btn = null;
            for (AccessibilityNodeInfo r : roots) {
                if (!settingsPkg.contentEquals(String.valueOf(r.getPackageName()))) continue;
                page = true;
                Find f = new Find(enable ? Steps.ENABLE : Steps.STOP, cur[1]);
                walk(r, f, 0);
                mine |= f.label;
                if (btn == null) btn = f.hit;
            }
            // نتأكد أن الصفحة لهذا التطبيق (اسمه ظاهر) قبل الضغط، ونقبل بعد ثانيتين لو الاسم مقصوص
            if (btn != null && (mine || el > 2000)) {
                if (!btn.isEnabled()) {
                    if (el < 1500) { later(tick, 200); return; } // الصفحة أحيانًا تعرض الزر معطّلًا لحظة قبل ما تتحقق
                    t("الزر معطّل (موقوف أصلًا) mine=" + mine + " el=" + el);
                    out.already++; out.ok.add(cur[0]); phase = 2; later(this::next, 150); return; }
                if (!press(btn)) { fail("ما قدرتش نضغط الزر في " + cur[1]); return; }
                t("ضغطت «" + btn.getText() + "» mine=" + mine + " el=" + el);
                phase = 1;
                phaseAt = SystemClock.uptimeMillis();
                later(tick, enable ? 700 : 300);
                return;
            }
            if (el > 6000) {
                if (!page) fail("ما انفتحتش صفحة معلومات " + cur[1]);
                else if (enable) fail("ما لقيتش زر «تمكين» في صفحة " + cur[1] + ". فكّه من الإعدادات ← التطبيقات");
                else fail("ما لقيتش زر «فرض الإيقاف» في صفحة " + cur[1]);
                return;
            }
            later(tick, 200);
            return;
        }
        // phase 1: نافذة التأكيد
        if (enable) {
            int es;
            try { es = getPackageManager().getApplicationEnabledSetting(cur[0]); } catch (Throwable t) { es = -1; }
            boolean off = es == android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
                    || es == android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
            if (!off) { out.done++; out.ok.add(cur[0]); phase = 2; later(this::next, 150); return; }
            if (el > 3000) { fail("ما تمكّنش " + cur[1] + ". فكّه من الإعدادات ← التطبيقات"); return; }
            later(tick, 250);
            return;
        }
        AccessibilityNodeInfo ok = null;
        // أولًا زر الموافقة القياسي في أي نافذة، وبعدها بالنص (أزرار فقط، مش عنوان النافذة)
        for (AccessibilityNodeInfo r : roots) {
            List<AccessibilityNodeInfo> b1 = r.findAccessibilityNodeInfosByViewId("android:id/button1");
            if (b1 != null) for (AccessibilityNodeInfo n : b1) if (n.isVisibleToUser()) { ok = n; break; }
            if (ok != null) break;
        }
        if (ok == null) for (AccessibilityNodeInfo r : roots) {
            Find f = new Find(Steps.CONFIRM, null);
            f.buttonsOnly = true;
            walk(r, f, 0);
            if (f.hit != null) { ok = f.hit; break; }
        }
        if (ok != null && ok.isEnabled()) {
            t("تأكيد «" + ok.getText() + "» " + ok.getViewIdResourceName() + " pkg=" + ok.getPackageName());
            press(ok);
            out.done++; out.ok.add(cur[0]);
            phase = 2;
            later(this::next, 250);
            return;
        }
        if (el > 3500) {
            // بعض الأجهزة توقف بدون نافذة تأكيد: الزر يصير معطّلًا
            AccessibilityNodeInfo again = null;
            for (AccessibilityNodeInfo r : roots) { Find f = new Find(Steps.STOP, null); walk(r, f, 0); if (f.hit != null) { again = f.hit; break; } }
            if (again != null && !again.isEnabled()) { out.done++; out.ok.add(cur[0]); next(); }
            else fail("ما ظهرتش نافذة تأكيد الإيقاف لـ " + cur[1]);
            return;
        }
        later(tick, 200);
    }

    private void later(Runnable r, long ms) { h.removeCallbacks(tick); h.postDelayed(r, ms); }

    private void fail(String why) {
        t("فشل: " + why);
        phase = 2;
        out.failed++;
        out.err = why;
        later(this::next, 150);
    }

    private void finish() {
        h.removeCallbacks(tick);
        boolean wasRunning = running;
        running = false;
        cur = null;
        Out o = out == null ? new Out() : out;
        Done d = cb;
        cb = null;
        if (wasRunning) {
            if (toSubat) {
                try { startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)); }
                catch (RuntimeException e) { performGlobalAction(GLOBAL_ACTION_HOME); }
            } else performGlobalAction(GLOBAL_ACTION_HOME);
            if (lock) h.postDelayed(() -> performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN), 600);
        }
        if (d != null) d.done(o);
    }

    // ───────────── قراءة الشاشة والضغط ─────────────

    private List<AccessibilityNodeInfo> roots() {
        List<AccessibilityNodeInfo> l = new ArrayList<>();
        try {
            List<AccessibilityWindowInfo> ws = getWindows();
            if (ws != null) for (AccessibilityWindowInfo w : ws) {
                AccessibilityNodeInfo r = w.getRoot();
                if (r != null) l.add(r);
            }
        } catch (RuntimeException ignored) { }
        if (l.isEmpty()) {
            AccessibilityNodeInfo r = getRootInActiveWindow();
            if (r != null) l.add(r);
        }
        return l;
    }

    private static final class Find {
        final String[] keys; final String labelText;
        AccessibilityNodeInfo hit; boolean label, buttonsOnly; int n;
        Find(String[] keys, String labelText) { this.keys = keys; this.labelText = labelText; }
    }

    private static void walk(AccessibilityNodeInfo n, Find f, int depth) {
        if (n == null || depth > 45 || f.n > 2500) return;
        f.n++;
        CharSequence t = n.getText(), d = n.getContentDescription();
        if (n.isVisibleToUser()) {
            boolean m = f.buttonsOnly ? (Steps.isButton(t, f.keys) || Steps.isButton(d, f.keys)) && clickableNear(n)
                    : Steps.is(t, f.keys) || Steps.is(d, f.keys);
            if (f.hit == null && m) f.hit = n;
            if (f.labelText != null && (Steps.sameLabel(t, f.labelText) || Steps.sameLabel(d, f.labelText))) f.label = true;
        }
        for (int i = 0; i < n.getChildCount(); i++) walk(n.getChild(i), f, depth + 1);
    }

    private static boolean clickableNear(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo x = n;
        for (int i = 0; x != null && i < 2; i++, x = x.getParent()) if (x.isClickable()) return true;
        return false;
    }

    /** ضغط الزر أو أقرب حاوية قابلة للضغط، وإن لم ينجح فلمسة على مكانه. */
    private boolean press(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo x = n;
        for (int i = 0; x != null && i < 5; i++, x = x.getParent())
            if (x.isClickable() && x.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        if (r.isEmpty()) return false;
        Path p = new Path();
        p.moveTo(r.exactCenterX(), r.exactCenterY());
        return dispatchGesture(new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, 60)).build(), null, null);
    }

    /** يقفل الشاشة (يُستعمل من اختصار «نوّم واقفل» حتى لو ما في شي للتنويم). */
    static void lockNow() {
        Hand s = self;
        if (s != null) s.h.post(() -> s.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN));
    }

    /** يفتح إعدادات إمكانية الوصول لتفعيل الموصّل. */
    static void openSettings(Context c) {
        try { c.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (RuntimeException ignored) { }
    }
}
