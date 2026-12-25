package ly.emad.maddlab;
import android.app.*; import android.bluetooth.*; import android.content.*; import android.hardware.camera2.*; import android.media.AudioManager; import android.net.wifi.WifiManager; import android.os.*; import android.provider.Settings;
public class Cmd extends BroadcastReceiver {
    @Override public void onReceive(Context r, Intent i) {
        Context c = r.getApplicationContext(); String k = i.getStringExtra("cmd"); Host h = "a11y".equals(i.getStringExtra("host")) ? Host.a11y : Host.fg;
        try {
            switch (k) {
                case "strip": if (h == null) { L.i("no host"); break; } h.strip(i.getIntExtra("g", 80), i.getIntExtra("w", -1), i.getIntExtra("h", 90), i.getIntExtra("x", 0), i.getIntExtra("y", 0), i.getBooleanExtra("excl", false), i.getBooleanExtra("replay", false), i.getBooleanExtra("alt", false)); break;
                case "off": if (h != null) h.off(); break;
                case "disable": ((A11y) Host.a11y.c).disableSelf(); break;
                case "global": L.i("GLOBAL " + ((A11y) Host.a11y.c).performGlobalAction(i.getIntExtra("n", 0))); break;
                case "open": (h != null ? h.c : c).startActivity(new Intent(i.getStringExtra("a")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); L.i("OPEN sent"); break;
                case "ctl": ctl(c, i.getStringExtra("n"), i.getIntExtra("v", 0)); break;
            }
        } catch (Throwable e) { L.i("CMD " + k + " " + i.getStringExtra("n") + " threw " + e); }
    }
    static Boolean torch;
    void ctl(Context c, String n, int v) throws Exception {
        Handler h = new Handler(Looper.getMainLooper()); ContentResolver q = c.getContentResolver(); AudioManager a = c.getSystemService(AudioManager.class); NotificationManager m = c.getSystemService(NotificationManager.class);
        java.util.function.Supplier<Object> get; Object ret = "-";
        switch (n) {
            case "wifi": { WifiManager w = c.getSystemService(WifiManager.class); get = w::isWifiEnabled; Object b = get.get(); ret = w.setWifiEnabled(v == 1) + " was " + b; break; }
            case "bt": { BluetoothAdapter b = c.getSystemService(BluetoothManager.class).getAdapter(); if (b == null) { L.i("CTL bt none"); return; } get = b::getState; Object o = get.get(); ret = (v == 1 ? b.enable() : b.disable()) + " was " + o; break; }
            case "torch": { CameraManager k = c.getSystemService(CameraManager.class); torch = null; String id = null; for (String s : k.getCameraIdList()) if (Boolean.TRUE.equals(k.getCameraCharacteristics(s).get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) { id = s; break; }
                if (id == null) { L.i("CTL torch none"); return; } k.registerTorchCallback(new CameraManager.TorchCallback() { @Override public void onTorchModeChanged(String s, boolean on) { torch = on; } }, h); k.setTorchMode(id, v == 1); get = () -> torch; break; }
            case "bright": ret = Settings.System.putInt(q, "screen_brightness", v); get = () -> Settings.System.getInt(q, "screen_brightness", -1); break;
            case "auto": ret = Settings.System.putInt(q, "screen_brightness_mode", v); get = () -> Settings.System.getInt(q, "screen_brightness_mode", -1); break;
            case "rot": ret = Settings.System.putInt(q, "accelerometer_rotation", v); get = () -> Settings.System.getInt(q, "accelerometer_rotation", -1); break;
            case "timeout": ret = Settings.System.putInt(q, "screen_off_timeout", v); get = () -> Settings.System.getInt(q, "screen_off_timeout", -1); break;
            case "ringer": ret = "was " + a.getRingerMode(); a.setRingerMode(v); get = a::getRingerMode; break;
            case "dnd": ret = "was " + m.getCurrentInterruptionFilter(); m.setInterruptionFilter(v); get = m::getCurrentInterruptionFilter; break;
            case "key": a.dispatchMediaKeyEvent(new android.view.KeyEvent(0, v)); a.dispatchMediaKeyEvent(new android.view.KeyEvent(1, v)); get = () -> "sent"; break;
            default: { int s = Integer.parseInt(n.substring(3)); ret = "was " + a.getStreamVolume(s) + "/" + a.getStreamMaxVolume(s); a.setStreamVolume(s, v, 0); get = () -> a.getStreamVolume(s); }
        }
        Object rr = ret; h.postDelayed(() -> L.i("CTL " + n + "=" + v + " now " + get.get() + " ret " + rr), 1800);
    }
}
