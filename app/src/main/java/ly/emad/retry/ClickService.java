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
    @Override public boolean onUnbind(Intent i) { self = null; keepAwake(false); return false; }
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

    Retry.Screen screen(String pkg, String busy, String button, Runnable tick) {
        return new Retry.Screen() {
            @Override public Retry.Found look() throws Exception {
                if (self != ClickService.this) throw new Exception("أُطفئ إذن «إمكانية الوصول» لمُعاوِد.");
                if (Build.VERSION.SDK_INT >= 33) clearCache();
                return Nodes.scan(getWindows(), pkg, busy, button);
            }
            @Override public void press(Object b, boolean tap) {
                AccessibilityNodeInfo n = (AccessibilityNodeInfo) b;
                if (!tap && Nodes.click(n)) return;
                Rect r = new Rect();
                n.getBoundsInScreen(r);
                if (r.isEmpty() || r.left < 0 || r.top < 0) return;
                Path p = new Path();
                p.moveTo(r.exactCenterX(), r.exactCenterY());
                dispatchGesture(new GestureDescription.Builder()
                        .addStroke(new GestureDescription.StrokeDescription(p, 0, 60)).build(), null, null);
            }
            @Override public void idle(long ms) throws InterruptedException { tick.run(); Thread.sleep(ms); }
            @Override public long now() { return SystemClock.elapsedRealtime(); }
        };
    }
}
