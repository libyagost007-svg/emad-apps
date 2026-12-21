package ly.emad.sada;

import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;

/**
 * يرفع «واجهة واي فاي محلية» (Local-Only Hotspot) تعطي الجهاز واجهة شبكة وعنوان IP
 * بدون الاتصال بأي واي فاي خارجي — تجربة لتمكين جسر ADB بلا واي فاي.
 */
public class LocalNet {

    public interface Cb { void done(boolean ok, String info); }

    private static WifiManager.LocalOnlyHotspotReservation res;

    public static void startHotspot(Context ctx, Cb cb) {
        try {
            WifiManager wm = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm == null) { cb.done(false, "لا مدير واي فاي"); return; }
            if (res != null) { cb.done(true, "الواجهة المحلية مرفوعة أصلًا"); return; }
            wm.startLocalOnlyHotspot(new WifiManager.LocalOnlyHotspotCallback() {
                @Override public void onStarted(WifiManager.LocalOnlyHotspotReservation r) { res = r; cb.done(true, "رُفعت الواجهة المحلية"); }
                @Override public void onFailed(int reason) { cb.done(false, "فشل الرفع (" + reason + ") — فعّل خدمة الموقع"); }
                @Override public void onStopped() { res = null; }
            }, new Handler(Looper.getMainLooper()));
        } catch (Throwable t) {
            cb.done(false, String.valueOf(t));
        }
    }

    public static boolean isUp() { return res != null; }

    public static void stop() {
        try { if (res != null) res.close(); } catch (Throwable ignore) {}
        res = null;
    }
}
