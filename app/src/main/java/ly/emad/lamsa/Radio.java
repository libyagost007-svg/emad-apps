package ly.emad.lamsa;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.net.wifi.WifiManager;

/** قراءة حالة الواي فاي والبلوتوث وتبديلها مباشرة. */
final class Radio {
    private Radio() { }

    static WifiManager wifi(Context c) { return (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE); }

    static BluetoothAdapter bt(Context c) {
        BluetoothManager m = c.getApplicationContext().getSystemService(BluetoothManager.class);
        return m == null ? null : m.getAdapter();
    }

    static boolean available(Context c, int kind) { return kind == Cfg.WIFI ? wifi(c) != null : bt(c) != null; }

    static boolean isOn(Context c, int kind) {
        try {
            if (kind == Cfg.WIFI) {
                WifiManager w = wifi(c);
                if (w == null) return false;
                int s = w.getWifiState();
                return s == WifiManager.WIFI_STATE_ENABLED || s == WifiManager.WIFI_STATE_ENABLING;
            }
            BluetoothAdapter a = bt(c);
            if (a == null) return false;
            int s = a.getState();
            return s == BluetoothAdapter.STATE_ON || s == BluetoothAdapter.STATE_TURNING_ON;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** يطلب التبديل من النظام. يعيد false إن رفض النظام الطلب فورًا. */
    @SuppressWarnings("deprecation")
    static boolean set(Context c, int kind, boolean on) {
        try {
            if (kind == Cfg.WIFI) {
                WifiManager w = wifi(c);
                return w != null && w.setWifiEnabled(on);
            }
            BluetoothAdapter a = bt(c);
            if (a == null) return false;
            return on ? a.enable() : a.disable();
        } catch (RuntimeException e) {
            return false;
        }
    }
}
