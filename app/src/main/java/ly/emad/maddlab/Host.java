package ly.emad.maddlab;
import android.accessibilityservice.*; import android.content.*; import android.graphics.*; import android.os.*; import android.view.*;
/** One touch strip in a window of the given kind; logs all it hears. */
final class Host {
    static Host fg, a11y;
    final Context c; final int type; final WindowManager wm; View v; WindowManager.LayoutParams p; boolean replay; long down;
    Host(Context c, boolean acc) { this.c = c; type = acc ? WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY : WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY; wm = c.getSystemService(WindowManager.class); }
    int dp(float x) { return Math.round(x * c.getResources().getDisplayMetrics().density); }
    void strip(int grav, int w, int h, int x, int y, boolean excl, boolean replay, boolean alt) {
        off(); this.replay = replay;
        p = new WindowManager.LayoutParams(w < 0 ? -1 : dp(w), dp(h), type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS | (alt ? WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM : 0), PixelFormat.TRANSLUCENT);
        p.gravity = grav; p.x = dp(x); p.y = dp(y); p.setTitle("maddlab-strip"); p.layoutInDisplayCutoutMode = 3;
        if (Build.VERSION.SDK_INT >= 30) p.setFitInsetsTypes(0);
        v = new View(c); v.setBackgroundColor(0x5500AAFF);
        v.setOnTouchListener((q, e) -> { touch(e); return true; });
        if (Build.VERSION.SDK_INT >= 30) v.setOnApplyWindowInsetsListener((q, i) -> {
            L.i("INSETS ime=" + i.isVisible(WindowInsets.Type.ime()) + "/" + i.getInsets(WindowInsets.Type.ime()).bottom + " nav=" + i.isVisible(WindowInsets.Type.navigationBars()) + "/" + i.getInsets(WindowInsets.Type.navigationBars()).bottom
                + " status=" + i.isVisible(WindowInsets.Type.statusBars()) + " mand=" + i.getInsets(WindowInsets.Type.mandatorySystemGestures()).bottom + " tap=" + i.getInsets(WindowInsets.Type.tappableElement()).bottom); return i; });
        if (excl) v.addOnLayoutChangeListener((q, l, t, r, b, a1, a2, a3, a4) -> v.setSystemGestureExclusionRects(java.util.List.of(new Rect(0, 0, r - l, b - t))));
        try { wm.addView(v, p); L.i("STRIP on"); } catch (RuntimeException e) { v = null; L.i("STRIP failed " + e); }
        if (v != null) v.postDelayed(() -> { if (v != null) { int[] a = new int[2]; v.getLocationOnScreen(a); L.i("STRIP at " + a[0] + "," + a[1] + " " + v.getWidth() + "x" + v.getHeight()); } }, 400);
    }
    void off() { if (v != null) { try { wm.removeView(v); } catch (RuntimeException ignored) { } v = null; } }
    float dy; int moves;
    void touch(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == 0) { down = SystemClock.uptimeMillis(); dy = e.getRawY(); moves = 0; L.i("S DOWN " + (int) e.getRawX() + "," + (int) e.getRawY()); }
        else if (a == 2) moves++;
        else { L.i("S " + (a == 1 ? "UP" : a == 3 ? "CANCEL" : "A" + a) + " moves=" + moves + " dy=" + (int) (dy - e.getRawY()));
            if (a == 1 && replay && Math.abs(dy - e.getRawY()) < dp(8) && c instanceof AccessibilityService) tap((AccessibilityService) c, e.getRawX(), e.getRawY()); }
    }
    void tap(AccessibilityService s, float x, float y) {
        p.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE; wm.updateViewLayout(v, p);
        long t0 = SystemClock.uptimeMillis(); Path q = new Path(); q.moveTo(x, y); q.lineTo(x + 1, y);
        Handler h = new Handler(Looper.getMainLooper());
        h.postDelayed(() -> s.dispatchGesture(new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(q, 0, 30)).build(), new AccessibilityService.GestureResultCallback() {
            void back(String r) { L.i("REPLAY " + r + " " + (SystemClock.uptimeMillis() - t0) + "ms"); p.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE; if (v != null) wm.updateViewLayout(v, p); }
            @Override public void onCompleted(GestureDescription g) { back("done"); } @Override public void onCancelled(GestureDescription g) { back("cancelled"); } }, null), 40);
    }
}
