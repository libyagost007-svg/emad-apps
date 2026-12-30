package ly.emad.retry;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Intent;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

/** الطريقة بلا خيارات مطور: تضغط في التطبيق وهو ظاهر في نافذة عائمة أو نصف الشاشة. */
public class ClickService extends AccessibilityService {
    static volatile ClickService self;
    private final Handler h = new Handler(Looper.getMainLooper());
    private View awake;

    @Override protected void onServiceConnected() { self = this; }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {}
    @Override public void onInterrupt() {}
    @Override public boolean onUnbind(Intent i) { self = null; keepAwake(false); cover(false); return false; }
    @Override public void onDestroy() { self = null; }

    /** نقطة شفافة تمنع انطفاء الشاشة أثناء العمل. */
    void keepAwake(boolean on) {
        h.post(() -> {
            WindowManager wm = getSystemService(WindowManager.class);
            try {
                if (on && awake == null) {
                    View v = new View(this);
                    wm.addView(v, new WindowManager.LayoutParams(1, 1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                    | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT));
                    awake = v;
                } else if (!on && awake != null) { wm.removeView(awake); awake = null; }
            } catch (RuntimeException ignored) { awake = null; }
        });
    }

    // ───────────── غطاء القفز: شاشة مُعاوِد فوق التطبيق، فما تشوفش بريستو والضغط يصير من تحتها ─────────────
    private View cover;
    /** كم مرة ظهر الغطاء (للاختبار). */
    static volatile int covers;
    static volatile boolean coverUp;

    private WindowManager.LayoutParams coverLp(boolean touchable) {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | (touchable ? 0 : WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),
                PixelFormat.OPAQUE);
        return lp;
    }

    /** يظهر الغطاء أو يشيله، وينتظر لين يتم (حتى لا يبان التطبيق ولا لحظة). */
    void cover(boolean on) {
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        h.post(() -> {
            WindowManager wm = getSystemService(WindowManager.class);
            try {
                if (on && cover == null) {
                    android.widget.LinearLayout v = new android.widget.LinearLayout(this);
                    v.setOrientation(android.widget.LinearLayout.VERTICAL);
                    v.setGravity(android.view.Gravity.CENTER);
                    v.setBackgroundColor(0xFF0B1220);
                    android.widget.TextView t = new android.widget.TextView(this);
                    t.setText("مُعاوِد يعيد المحاولة");
                    t.setTextColor(0xFFF3EAD6);
                    t.setTextSize(22);
                    t.setGravity(android.view.Gravity.CENTER);
                    android.widget.TextView s2 = new android.widget.TextView(this);
                    s2.setText("ستعود إلى تطبيقك بعد لحظات");
                    s2.setTextColor(0xFF8F9BB5);
                    s2.setTextSize(14);
                    s2.setGravity(android.view.Gravity.CENTER);
                    s2.setPadding(0, 18, 0, 0);
                    v.addView(t); v.addView(s2);
                    wm.addView(v, coverLp(true));
                    cover = v; covers++; coverUp = true;
                } else if (!on && cover != null) { wm.removeView(cover); cover = null; coverUp = false; }
            } catch (RuntimeException e) { cover = null; coverUp = false; }
            done.countDown();
        });
        try { done.await(2, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
    }

    /** لمسة حقيقية لازم تعدّي الغطاء: نخليه شفاف للمس لحظتها. */
    private void coverTouch(boolean touchable) {
        h.post(() -> {
            if (cover == null) return;
            try { getSystemService(WindowManager.class).updateViewLayout(cover, coverLp(touchable)); } catch (RuntimeException ignored) { }
        });
    }

    // ───────────── طريقة الخلفية: يقفز للتطبيق وقت المحاولة ثم يرجعك ─────────────
    private static final long JUMP_EARLY = 2500, STAY_AFTER_PRESS = 2200, GIVE_UP = 6000;
    /** بين قفزة وأخرى حتى يبقى الهاتف صالحًا للاستعمال، ومدة تكرار الضغط داخل القفزة الواحدة حين يكون الزمن المختار أقصر منها. */
    static final long MIN_GAP = 12_000, BURST = 2000;
    static volatile String jumpLine = "";
    /** كم مرة رجّعنا المستخدم لتطبيقه (للاختبار والتشخيص). */
    static volatile int backs;

    /** الشاشة مفتوحة وغير مقفولة؟ (إمكانية الوصول ما تقدرش تخدم والشاشة مطفأة أو مقفولة). */
    boolean usable() {
        android.os.PowerManager pm = getSystemService(android.os.PowerManager.class);
        android.app.KeyguardManager km = getSystemService(android.app.KeyguardManager.class);
        return (pm == null || pm.isInteractive()) && (km == null || !km.isKeyguardLocked());
    }

    /** التطبيق اللي قدام المستخدم الآن (غير واجهة النظام). */
    String front() {
        try {
            java.util.List<android.view.accessibility.AccessibilityWindowInfo> ws = getWindows();
            if (ws != null) for (android.view.accessibility.AccessibilityWindowInfo w : ws) {
                if (w.getType() != android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION || !w.isActive()) continue;
                AccessibilityNodeInfo r = w.getRoot();
                if (r != null && r.getPackageName() != null) return r.getPackageName().toString();
            }
            AccessibilityNodeInfo r = getRootInActiveWindow();
            return r == null || r.getPackageName() == null ? null : r.getPackageName().toString();
        } catch (RuntimeException e) { return null; }
    }

    private String home() {
        try {
            android.content.pm.ResolveInfo ri = getPackageManager().resolveActivity(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0);
            return ri == null || ri.activityInfo == null ? "" : ri.activityInfo.packageName;
        } catch (RuntimeException e) { return ""; }
    }

    /** يجيب مهمة التطبيق المختار لقدّام كما هي (بدون ما يبدّأ من جديد). */
    void bringFront(String pkg, String comp) {
        Intent i = null;
        if (comp != null && comp.contains("/")) {
            android.content.ComponentName cn = android.content.ComponentName.unflattenFromString(comp);
            if (cn != null) i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(cn);
        }
        if (i == null) i = getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) return;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try { startActivity(i); } catch (RuntimeException ignored) { }
    }

    /** يرجّع المستخدم للتطبيق اللي كان فيه. */
    void goBack(String prev) {
        backs++;
        String hm = home();
        if (prev == null || prev.equals(hm) || prev.equals(getPackageName())) {
            if (prev != null && prev.equals(getPackageName())) {
                try { startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return; }
                catch (RuntimeException ignored) { }
            }
            performGlobalAction(GLOBAL_ACTION_HOME);
            return;
        }
        Intent i = getPackageManager().getLaunchIntentForPackage(prev);
        if (i == null) { performGlobalAction(GLOBAL_ACTION_HOME); return; }
        try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)); }
        catch (RuntimeException e) { performGlobalAction(GLOBAL_ACTION_HOME); }
    }

    Retry.Screen screen(String pkg, String busy, String button, Runnable tick) {
        return screen(pkg, null, busy, button, tick, false, null);
    }

    /**
     * jump=false: التطبيق ظاهر في نافذة عائمة أو نصف الشاشة.
     * jump=true: لو خرجت من التطبيق، قبل كل محاولة يجيبه لقدّام لثانيتين تقريبًا، يضغط، ويرجعك لتطبيقك.
     */
    Retry.Screen screen(String pkg, String comp, String busy, String button, Runnable tick, boolean jump, Retry r) {
        return new Retry.Screen() {
            boolean fronted;
            long jumpAt, lastJump = -MIN_GAP, firstPress;
            String prev;

            private final Nodes.Eye eye = new Nodes.Eye();

            private Retry.Found scan() throws Exception {
                if (self != ClickService.this) throw new Exception("أُطفئ إذن «إمكانية الوصول» لمُعاوِد.");
                return eye.look(() -> {
                    if (Build.VERSION.SDK_INT >= 33) clearCache();
                    return getWindows();
                }, pkg, busy, button, r != null && r.fast);
            }

            @Override public Retry.Found look() throws Exception {
                Retry.Found f = scan();
                if (!jump || r == null) return f;
                long now = SystemClock.elapsedRealtime();
                if (fronted) {
                    boolean pressed = r.lastPress > jumpAt;
                    if (pressed && firstPress < jumpAt) firstPress = r.lastPress;
                    // انتهت دفعة هذه القفزة: المحاولة التالية في القفزة القادمة، وإلا بقي الغطاء على شاشتك
                    if (pressed && now - firstPress >= BURST && r.nextAt < jumpAt + MIN_GAP) r.nextAt = jumpAt + MIN_GAP;
                    boolean waitPress = f.busy && f.button != null && r.nextAt - now < 1500;
                    if ((pressed && now - r.lastPress > STAY_AFTER_PRESS) || (!pressed && !waitPress && now - jumpAt > GIVE_UP)) {
                        fronted = false;
                        jumpLine = "أعادك إلى تطبيقك";
                        if (!pkg.equals(prev)) goBack(prev);
                        Thread.sleep(500); // نخلي تطبيقك يرجع تحت الغطاء قبل ما نشيله
                        cover(false);
                    }
                    return f;
                }
                if (f.nodes > 3 || !usable()) return f; // ظاهر قدامك، أو الشاشة مطفأة/مقفولة: نستنى
                boolean due = !r.everSeen ? now - lastJump > 15_000 : r.nextAt - now <= JUMP_EARLY;
                if (!due || now - lastJump < MIN_GAP) return f;
                prev = front();
                fronted = true;
                jumpAt = now;
                lastJump = now;
                jumpLine = "انتقل إلى التطبيق للمحاولة";
                cover(true); // الغطاء قبل ما يطلع التطبيق، فما يبانش
                bringFront(pkg, comp);
                for (int i = 0; i < 15; i++) {
                    Thread.sleep(200);
                    f = scan();
                    if (f.nodes > 3) break;
                }
                return f;
            }
            @Override public void press(Object b, boolean tap) {
                AccessibilityNodeInfo n = (AccessibilityNodeInfo) b;
                if (!tap && Nodes.click(n)) return;
                Rect rc = new Rect();
                n.getBoundsInScreen(rc);
                if (rc.isEmpty() || rc.left < 0 || rc.top < 0) return;
                Path p = new Path();
                p.moveTo(rc.exactCenterX(), rc.exactCenterY());
                boolean covered = cover != null;
                if (covered) { coverTouch(false); try { Thread.sleep(150); } catch (InterruptedException ignored) { } }
                dispatchGesture(new GestureDescription.Builder()
                        .addStroke(new GestureDescription.StrokeDescription(p, 0, 60)).build(), null, null);
                if (covered) h.postDelayed(() -> coverTouch(true), 300);
            }
            @Override public void idle(long ms) throws InterruptedException { tick.run(); Thread.sleep(ms); }
            @Override public long now() { return SystemClock.elapsedRealtime(); }
        };
    }
}
