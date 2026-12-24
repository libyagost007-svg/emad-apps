package ly.emad.roam;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.database.ContentObserver;
import android.graphics.PixelFormat;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.telephony.ServiceState;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyDisplayInfo;
import android.telephony.TelephonyManager;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityWindowInfo;

/** معمل فقط: هل خدمة إمكانية الوصول تقدر تفتح الإعدادات من الخلفية، وشن يشوف التطبيق من نوع الشبكة. */
public class ProbeReceiver extends BroadcastReceiver {
    static final String T = "RoamProbe";
    static final Handler h = new Handler(Looper.getMainLooper());

    @Override public void onReceive(Context c, Intent i) {
        String m = String.valueOf(i.getStringExtra("m"));
        GuardService g = GuardService.self;
        Log.i(T, "got " + m + " service=" + (g != null));
        if (m.equals("watch")) { watch(c.getApplicationContext()); return; }
        if (m.equals("state")) { state(c); return; }
        if (g == null) return;
        // أكثر من مهلة العشر ثواني اللي يعطيها أندرويد بعد آخر ظهور للتطبيق
        h.postDelayed(() -> go(g, m), 15000);
    }

    static void go(GuardService g, String m) {
        Log.i(T, "start " + m + " top=" + top(g));
        if (m.equals("plain")) { open(g, m); return; }
        if (m.equals("snap")) { snap(g); return; }
        View v = new View(g);
        v.setBackgroundColor(0xFF0B0F1A);
        WindowManager wm = g.getSystemService(WindowManager.class);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.OPAQUE);
        wm.addView(v, lp);
        long wait = m.equals("covernow") ? 0 : 300;
        h.postDelayed(() -> open(g, m), wait);
        h.postDelayed(() -> wm.removeView(v), 4000);
    }

    static void open(GuardService g, String m) {
        try {
            g.startActivity(new Intent("android.settings.NETWORK_OPERATOR_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        } catch (RuntimeException e) { Log.i(T, "threw " + e); }
        h.postDelayed(() -> Log.i(T, "RESULT " + m + " top=" + top(g)), 3000);
    }

    static String top(GuardService g) {
        StringBuilder b = new StringBuilder();
        for (AccessibilityWindowInfo w : g.getWindows()) if (w.getType() == AccessibilityWindowInfo.TYPE_APPLICATION)
            b.append(w.getRoot() == null ? "?" : w.getRoot().getPackageName()).append(' ');
        return b.toString();
    }

    /** نفس الشاشة صورة فوق كل شي، والإعدادات تنفتح وتتسكر وراها. */
    static void snap(GuardService g) {
        final long t0 = android.os.SystemClock.elapsedRealtime();
        g.takeScreenshot(android.view.Display.DEFAULT_DISPLAY, g.getMainExecutor(), new android.accessibilityservice.AccessibilityService.TakeScreenshotCallback() {
            @Override public void onFailure(int e) { Log.i(T, "RESULT snap failed " + e); }
            @Override public void onSuccess(android.accessibilityservice.AccessibilityService.ScreenshotResult r) {
                android.graphics.Bitmap b = android.graphics.Bitmap.wrapHardwareBuffer(r.getHardwareBuffer(), r.getColorSpace());
                android.widget.ImageView v = new android.widget.ImageView(g);
                v.setScaleType(android.widget.ImageView.ScaleType.FIT_XY);
                v.setImageBitmap(b);
                v.setBackgroundColor(0xFF000000);
                WindowManager wm = g.getSystemService(WindowManager.class);
                WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.OPAQUE);
                lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
                lp.setFitInsetsTypes(0);
                lp.windowAnimations = 0;
                android.view.WindowMetrics wmx = wm.getMaximumWindowMetrics();
                lp.width = wmx.getBounds().width(); lp.height = wmx.getBounds().height();
                lp.gravity = android.view.Gravity.TOP | android.view.Gravity.LEFT;
                wm.addView(v, lp);
                Log.i(T, "snap up after " + (android.os.SystemClock.elapsedRealtime() - t0) + " ms, " + b.getWidth() + "x" + b.getHeight());
                h.postDelayed(() -> {
                    try {
                        g.startActivity(new Intent("android.settings.NETWORK_OPERATOR_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK
                                | Intent.FLAG_ACTIVITY_NO_ANIMATION | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS));
                    } catch (RuntimeException e) { Log.i(T, "threw " + e); }
                }, 150);
                h.postDelayed(() -> { Log.i(T, "RESULT snap top=" + top(g)); g.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME); }, 2600);
                h.postDelayed(() -> { Log.i(T, "snap home top=" + top(g)); wm.removeView(v); r.getHardwareBuffer().close(); Log.i(T, "snap done after " + (android.os.SystemClock.elapsedRealtime() - t0) + " ms"); }, 3800);
            }
        });
    }

    static void state(Context c) {
        for (String k : new String[]{"preferred_network_mode", "preferred_network_mode0", "preferred_network_mode1", "preferred_network_mode2"})
            try { Log.i(T, "key " + k + "=" + Settings.Global.getString(c.getContentResolver(), k)); } catch (RuntimeException e) { Log.i(T, "key " + k + " " + e); }
        TelephonyManager tm = c.getSystemService(TelephonyManager.class);
        try { Log.i(T, "allowed=" + tm.getAllowedNetworkTypesForReason(TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_USER)); } catch (Throwable e) { Log.i(T, "allowed " + e); }
        try { Log.i(T, "data=" + tm.getDataNetworkType() + " voice=" + tm.getVoiceNetworkType()); } catch (Throwable e) { Log.i(T, "types " + e); }
    }

    static void watch(Context c) {
        c.getContentResolver().registerContentObserver(Settings.Global.CONTENT_URI, true, new ContentObserver(h) {
            @Override public void onChange(boolean self, Uri u) { if (String.valueOf(u).contains("network_mode")) Log.i(T, "OBS " + u + "=" + Settings.Global.getString(c.getContentResolver(), u.getLastPathSegment())); }
        });
        SubscriptionManager sm = c.getSystemService(SubscriptionManager.class);
        TelephonyManager base = c.getSystemService(TelephonyManager.class);
        try {
            for (SubscriptionInfo s : sm.getActiveSubscriptionInfoList()) {
                TelephonyManager tm = base.createForSubscriptionId(s.getSubscriptionId());
                tm.registerTelephonyCallback(c.getMainExecutor(), new Cb(tm, s.getSubscriptionId()));
                Log.i(T, "watching sub " + s.getSubscriptionId());
            }
        } catch (RuntimeException e) { Log.i(T, "watch " + e); }
    }

    static final class Cb extends TelephonyCallback implements TelephonyCallback.ServiceStateListener, TelephonyCallback.DisplayInfoListener {
        final TelephonyManager tm; final int sub;
        Cb(TelephonyManager tm, int sub) { this.tm = tm; this.sub = sub; }
        @Override public void onServiceStateChanged(ServiceState s) {
            StringBuilder b = new StringBuilder();
            for (android.telephony.NetworkRegistrationInfo n : s.getNetworkRegistrationInfoList())
                b.append(" [dom").append(n.getDomain()).append(" tr").append(n.getTransportType()).append(" reg").append(n.isRegistered()).append(" tech").append(n.getAccessNetworkTechnology()).append(']');
            Log.i(T, "SS sub" + sub + " state=" + s.getState() + b + " data=" + tm.getDataNetworkType() + " voice=" + tm.getVoiceNetworkType());
        }
        @Override public void onDisplayInfoChanged(TelephonyDisplayInfo d) { Log.i(T, "DI sub" + sub + " type=" + d.getNetworkType() + " over=" + d.getOverrideNetworkType()); }
    }
}
