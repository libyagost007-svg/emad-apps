package ly.emad.lamsa;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayList;
import java.util.List;

/** الطريق الاحتياطي: يفتح صفحة الواي فاي أو البلوتوث تحت واجهة «لمسة» ويضغط المفتاح. */
public class FlipService extends AccessibilityService {
    static volatile FlipService self;

    private final Handler h = new Handler(Looper.getMainLooper());
    private FlipView ov;
    private boolean busy, want;
    private int kind, clicks;
    private long start, clickedAt;

    @Override protected void onServiceConnected() { self = this; }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }
    @Override public void onInterrupt() { }
    @Override public boolean onUnbind(Intent i) { self = null; return false; }
    @Override public void onDestroy() { self = null; super.onDestroy(); }

    static boolean enabled(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (s == null) return false;
        String me = new ComponentName(c, FlipService.class).flattenToString();
        String shortMe = new ComponentName(c, FlipService.class).flattenToShortString();
        for (String x : s.split(":")) if (x.equalsIgnoreCase(me) || x.equalsIgnoreCase(shortMe)) return true;
        return false;
    }

    void flip(int k, boolean on) {
        h.post(() -> {
            if (busy) return;
            busy = true; kind = k; want = on; clicks = 0; clickedAt = 0;
            start = SystemClock.elapsedRealtime();
            if (Build.VERSION.SDK_INT >= 31) performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE);
            showOverlay();
            Intent i = new Intent(k == Cfg.WIFI ? Settings.ACTION_WIFI_SETTINGS : Settings.ACTION_BLUETOOTH_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            try { startActivity(i); } catch (RuntimeException e) { done(false); return; }
            h.postDelayed(this::tick, 600);
        });
    }

    private void tick() {
        if (!busy) return;
        if (Radio.isOn(this, kind) == want) { done(true); return; }
        long t = SystemClock.elapsedRealtime() - start;
        if (t > 9000) { done(false); return; }
        AccessibilityNodeInfo sw = findSwitch();
        long now = SystemClock.elapsedRealtime();
        if (sw != null && sw.isChecked() != want && now - clickedAt > 2500 && clicks < 3) {
            click(sw);
            clicks++;
            clickedAt = now;
        }
        h.postDelayed(this::tick, 250);
    }

    private void done(boolean ok) {
        Widgets.refresh(this, kind);
        Ui.buzz(this, true);
        if (ov != null) ov.finish(ok);
        h.postDelayed(() -> performGlobalAction(GLOBAL_ACTION_HOME), ok ? 650 : 1300);
        h.postDelayed(() -> { removeOverlay(); busy = false; }, ok ? 1000 : 1700);
    }

    private void showOverlay() {
        removeOverlay();
        ov = new FlipView(this, kind, want);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        if (Build.VERSION.SDK_INT >= 28)
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        try { getSystemService(WindowManager.class).addView(ov, lp); } catch (RuntimeException e) { ov = null; }
    }

    private void removeOverlay() {
        if (ov == null) return;
        try { getSystemService(WindowManager.class).removeView(ov); } catch (RuntimeException ignored) { }
        ov = null;
    }

    private List<AccessibilityNodeInfo> roots() {
        List<AccessibilityNodeInfo> out = new ArrayList<>();
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                AccessibilityNodeInfo r = w.getRoot();
                if (r != null) out.add(r);
            }
        } catch (RuntimeException ignored) { }
        if (out.isEmpty()) {
            AccessibilityNodeInfo r = getRootInActiveWindow();
            if (r != null) out.add(r);
        }
        return out;
    }

    /** أول مفتاح تشغيل ظاهر في أعلى الصفحة. */
    private AccessibilityNodeInfo findSwitch() {
        AccessibilityNodeInfo best = null;
        int bestTop = Integer.MAX_VALUE;
        Rect r = new Rect();
        for (AccessibilityNodeInfo root : roots()) {
            if (getPackageName().contentEquals(String.valueOf(root.getPackageName()))) continue;
            List<AccessibilityNodeInfo> found = new ArrayList<>();
            collect(root, found, 0);
            for (AccessibilityNodeInfo n : found) {
                n.getBoundsInScreen(r);
                if (r.height() > 0 && r.top < bestTop) { bestTop = r.top; best = n; }
            }
        }
        return best;
    }

    private static void collect(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> out, int depth) {
        if (n == null || depth > 40) return;
        CharSequence cls = n.getClassName();
        String c = cls == null ? "" : cls.toString();
        if (n.isCheckable() && n.isVisibleToUser() && (c.contains("Switch") || c.contains("Toggle") || c.contains("CompoundButton")))
            out.add(n);
        for (int i = 0; i < n.getChildCount(); i++) collect(n.getChild(i), out, depth + 1);
    }

    private static void click(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo x = n;
        for (int i = 0; i < 4 && x != null; i++) {
            if (x.isClickable() && x.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return;
            x = x.getParent();
        }
        n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }
}
