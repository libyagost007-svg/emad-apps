package ly.emad.madd;

import android.app.NotificationManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.location.LocationManager;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.nfc.NfcAdapter;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.telephony.TelephonyManager;

/**
 * أزرار التحكم. نوعان: ما يبدله التطبيق مباشرة، وما لا يسمح أندرويد لتطبيق بتبديله فيفتح صفحته (page).
 * لا يراقب شيئًا إلا والستارة مفتوحة.
 */
final class Ctl {
    enum Do { DONE, PAGE, NEED_WRITE, NEED_DND, NEED_FULL, REFUSED }

    static final class Item {
        final String id, name; final int icon; final boolean page, full; final String action;
        Item(String id, String name, int icon, boolean page, boolean full, String action) { this.id = id; this.name = name; this.icon = icon; this.page = page; this.full = full; this.action = action; }
    }

    static final Item[] ALL = {
        new Item("wifi", "واي فاي", R.drawable.i_wifi, false, false, Settings.ACTION_WIFI_SETTINGS),
        new Item("bt", "بلوتوث", R.drawable.i_bt, false, false, Settings.ACTION_BLUETOOTH_SETTINGS),
        new Item("torch", "الكشاف", R.drawable.i_torch, false, false, null),
        new Item("dnd", "عدم الإزعاج", R.drawable.i_dnd, false, false, "android.settings.ZEN_MODE_SETTINGS"),
        new Item("ring", "الرنين", R.drawable.i_ring, false, false, Settings.ACTION_SOUND_SETTINGS),
        new Item("rot", "الدوران", R.drawable.i_rot, false, false, Settings.ACTION_DISPLAY_SETTINGS),
        new Item("awake", "إبقاء الشاشة", R.drawable.i_awake, false, false, Settings.ACTION_DISPLAY_SETTINGS),
        new Item("data", "البيانات", R.drawable.i_data, true, false, "android.settings.panel.action.INTERNET_CONNECTIVITY"),
        new Item("hot", "نقطة اتصال", R.drawable.i_hot, true, false, "android.settings.TETHER_SETTINGS"),
        new Item("plane", "وضع الطيران", R.drawable.i_plane, true, false, Settings.ACTION_AIRPLANE_MODE_SETTINGS),
        new Item("loc", "الموقع", R.drawable.i_loc, true, false, Settings.ACTION_LOCATION_SOURCE_SETTINGS),
        new Item("saver", "توفير الطاقة", R.drawable.i_saver, true, false, Settings.ACTION_BATTERY_SAVER_SETTINGS),
        new Item("nfc", "NFC", R.drawable.i_nfc, true, false, Settings.ACTION_NFC_SETTINGS),
        new Item("shot", "لقطة الشاشة", R.drawable.i_shot, false, true, null),
        new Item("lock", "قفل الشاشة", R.drawable.i_lock, false, true, null),
    };

    static Item of(String id) { for (Item i : ALL) if (i.id.equals(id)) return i; return null; }

    /** يفتح صفحته: لا وضع كاملًا يضغطه عنك. */
    static boolean arrow(Item i) { return i.page && !(Dock.full != null && Hand.IDS.contains(i.id)); }

    interface Watcher { void changed(); }

    final Context c;
    final Handler h = new Handler(Looper.getMainLooper());
    private final AudioManager audio;
    private final CameraManager cams;
    private Watcher watcher;
    private String torchId;
    private boolean torch, torchThere;
    /** حالة طلبها المستخدم وما زال النظام ينفذها (الواي فاي والبلوتوث يأخذان ثانية أو أكثر). */
    private final java.util.HashMap<String, Object[]> pending = new java.util.HashMap<>();

    Ctl(Context c) {
        this.c = c;
        audio = c.getSystemService(AudioManager.class);
        cams = c.getSystemService(CameraManager.class);
    }

    // ---------------------------------------------------------------- مراقبة الحالة والستارة مفتوحة

    private final BroadcastReceiver rx = new BroadcastReceiver() { @Override public void onReceive(Context x, Intent i) { ping(); } };
    private final ContentObserver obs = new ContentObserver(h) { @Override public void onChange(boolean self) { ping(); } };
    private final CameraManager.TorchCallback torchCb = new CameraManager.TorchCallback() {
        @Override public void onTorchModeChanged(String id, boolean on) { if (id.equals(torchId)) { torch = on; torchThere = true; ping(); } }
        @Override public void onTorchModeUnavailable(String id) { if (id.equals(torchId)) { torch = false; torchThere = false; ping(); } }
    };
    private final ConnectivityManager.NetworkCallback net = new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(Network n) { ping(); }
        @Override public void onLost(Network n) { ping(); }
    };
    private final Runnable tell = () -> { if (watcher != null) watcher.changed(); };
    private void ping() { h.removeCallbacks(tell); h.postDelayed(tell, 30); }

    void watch(Watcher w) {
        if (watcher != null) { watcher = w; return; }
        watcher = w;
        IntentFilter f = new IntentFilter();
        for (String a : new String[]{WifiManager.WIFI_STATE_CHANGED_ACTION, BluetoothAdapter.ACTION_STATE_CHANGED, Intent.ACTION_AIRPLANE_MODE_CHANGED,
            AudioManager.RINGER_MODE_CHANGED_ACTION, NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED, LocationManager.MODE_CHANGED_ACTION,
            PowerManager.ACTION_POWER_SAVE_MODE_CHANGED, NfcAdapter.ACTION_ADAPTER_STATE_CHANGED, "android.net.wifi.WIFI_AP_STATE_CHANGED",
            "android.media.VOLUME_CHANGED_ACTION", Intent.ACTION_BATTERY_CHANGED, Intent.ACTION_TIME_TICK}) f.addAction(a);
        c.registerReceiver(rx, f);
        for (String s : new String[]{Settings.System.ACCELEROMETER_ROTATION, Settings.System.SCREEN_BRIGHTNESS, Settings.System.SCREEN_BRIGHTNESS_MODE})
            c.getContentResolver().registerContentObserver(Settings.System.getUriFor(s), false, obs);
        try { findTorch(); if (torchId != null) cams.registerTorchCallback(torchCb, h); } catch (RuntimeException ignored) { }
        try { c.getSystemService(ConnectivityManager.class).registerDefaultNetworkCallback(net, h); } catch (RuntimeException ignored) { }
    }

    void unwatch() {
        if (watcher == null) return;
        watcher = null;
        h.removeCallbacks(tell);
        pending.clear();
        try { c.unregisterReceiver(rx); } catch (RuntimeException ignored) { }
        c.getContentResolver().unregisterContentObserver(obs);
        try { cams.unregisterTorchCallback(torchCb); } catch (RuntimeException ignored) { }
        try { c.getSystemService(ConnectivityManager.class).unregisterNetworkCallback(net); } catch (RuntimeException ignored) { }
    }

    // ---------------------------------------------------------------- الحالة

    boolean has(Item i) {
        switch (i.id) {
            case "torch": findTorch(); return torchId != null;
            case "bt": return bt() != null;
            case "nfc": return nfc() != null;
            default: return true;
        }
    }

    boolean on(Item i) {
        Object[] p = pending.get(i.id);
        boolean now = real(i.id);
        if (p != null) {
            if (now == (Boolean) p[0] || android.os.SystemClock.uptimeMillis() > (Long) p[1]) pending.remove(i.id);
            else return (Boolean) p[0];
        }
        return now;
    }

    boolean real(String id) {
        try {
            switch (id) {
                case "wifi": { int s = c.getSystemService(WifiManager.class).getWifiState(); return s == WifiManager.WIFI_STATE_ENABLED || s == WifiManager.WIFI_STATE_ENABLING; }
                case "bt": { BluetoothAdapter a = bt(); int s = a == null ? 0 : a.getState(); return s == BluetoothAdapter.STATE_ON || s == BluetoothAdapter.STATE_TURNING_ON; }
                case "torch": return torch;
                case "dnd": { int f = c.getSystemService(NotificationManager.class).getCurrentInterruptionFilter(); return f != NotificationManager.INTERRUPTION_FILTER_ALL && f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN; }
                case "ring": return audio.getRingerMode() == AudioManager.RINGER_MODE_NORMAL;
                case "rot": return Settings.System.getInt(c.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0) == 1;
                case "awake": return Dock.awake;
                case "data": return c.getSystemService(TelephonyManager.class).isDataEnabled();
                case "hot": return hotspot();
                case "plane": return Settings.Global.getInt(c.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) == 1;
                case "loc": return c.getSystemService(LocationManager.class).isLocationEnabled();
                case "saver": return c.getSystemService(PowerManager.class).isPowerSaveMode();
                case "nfc": { NfcAdapter n = nfc(); return n != null && n.isEnabled(); }
            }
        } catch (RuntimeException ignored) { }
        return false;
    }

    /** الخبر الملتصق لا يصل في كل الإصدارات، فنسأل خدمة الواي فاي نفسها، ثم واجهات الشبكة. */
    private boolean hotspot() {
        try { int w = (Integer) WifiManager.class.getMethod("getWifiApState").invoke(c.getSystemService(WifiManager.class)); return w == 12 || w == 13; } catch (Exception ignored) { }
        Intent s = c.registerReceiver(null, new IntentFilter("android.net.wifi.WIFI_AP_STATE_CHANGED"));
        int w = s == null ? 0 : s.getIntExtra("wifi_state", 0);
        if (w != 0) return w == 12 || w == 13;
        try { for (java.net.NetworkInterface n : java.util.Collections.list(java.net.NetworkInterface.getNetworkInterfaces())) if (n.isUp() && n.getName().matches("(swlan|ap|softap|wlan_ap).*")) return true; } catch (Exception ignored) { }
        return false;
    }

    /** الاسم تحت الزر: الرنين يقول حاله. */
    String name(Item i) {
        if (!i.id.equals("ring")) return i.name;
        int m = audio.getRingerMode();
        return m == AudioManager.RINGER_MODE_NORMAL ? "رنين" : m == AudioManager.RINGER_MODE_VIBRATE ? "اهتزاز" : "صامت";
    }

    int icon(Item i) {
        if (!i.id.equals("ring")) return i.icon;
        int m = audio.getRingerMode();
        return m == AudioManager.RINGER_MODE_NORMAL ? R.drawable.i_ring : m == AudioManager.RINGER_MODE_VIBRATE ? R.drawable.i_vibrate : R.drawable.i_mute;
    }

    // ---------------------------------------------------------------- الضغط

    @SuppressWarnings("deprecation")
    Do press(Item i) {
        if (i.page) return Do.PAGE;
        try {
            switch (i.id) {
                case "wifi": { boolean to = !on(i); if (!c.getSystemService(WifiManager.class).setWifiEnabled(to)) return Do.REFUSED; wait(i.id, to); return Do.DONE; }
                case "bt": { boolean to = !on(i); BluetoothAdapter a = bt(); if (a == null || !(to ? a.enable() : a.disable())) return Do.REFUSED; wait(i.id, to); return Do.DONE; }
                case "torch": if (torchId == null || !torchThere) return Do.REFUSED; cams.setTorchMode(torchId, !torch); return Do.DONE;
                case "rot": if (!canWrite(c)) return Do.NEED_WRITE;
                    Settings.System.putInt(c.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, real("rot") ? 0 : 1); return Do.DONE;
                case "dnd": { NotificationManager n = c.getSystemService(NotificationManager.class); if (!n.isNotificationPolicyAccessGranted()) return Do.NEED_DND;
                    boolean to = !on(i); n.setInterruptionFilter(to ? NotificationManager.INTERRUPTION_FILTER_PRIORITY : NotificationManager.INTERRUPTION_FILTER_ALL); wait(i.id, to); return Do.DONE; }
                case "ring": { int m = audio.getRingerMode(), to = nextRinger(m, c.getSystemService(android.os.Vibrator.class).hasVibrator());
                    // الدخول إلى الصامت والخروج منه يحتاجان إذن «عدم الإزعاج»
                    if ((to == AudioManager.RINGER_MODE_SILENT || m == AudioManager.RINGER_MODE_SILENT) && !c.getSystemService(NotificationManager.class).isNotificationPolicyAccessGranted()) {
                        if (m == AudioManager.RINGER_MODE_SILENT) return Do.NEED_DND;
                        to = AudioManager.RINGER_MODE_NORMAL;
                    }
                    audio.setRingerMode(to); return Do.DONE; }
                case "awake": Dock.awake(!Dock.awake); return Do.DONE;
            }
        } catch (SecurityException e) { return i.id.equals("dnd") || i.id.equals("ring") ? Do.NEED_DND : Do.REFUSED;
        } catch (Exception e) { return Do.REFUSED; }
        return i.full ? Do.NEED_FULL : Do.REFUSED;
    }

    static int nextRinger(int m, boolean vibrates) {
        if (m == AudioManager.RINGER_MODE_NORMAL) return vibrates ? AudioManager.RINGER_MODE_VIBRATE : AudioManager.RINGER_MODE_SILENT;
        return m == AudioManager.RINGER_MODE_VIBRATE ? AudioManager.RINGER_MODE_SILENT : AudioManager.RINGER_MODE_NORMAL;
    }

    /** مكالمة عادية أو عبر تطبيق: وضع الطيران يقطعها. */
    boolean calling() { int m = audio.getMode(); return m == AudioManager.MODE_IN_CALL || m == AudioManager.MODE_IN_COMMUNICATION || m == AudioManager.MODE_RINGTONE; }

    private void wait(String id, boolean to) {
        pending.put(id, new Object[]{to, android.os.SystemClock.uptimeMillis() + 6000});
        h.postDelayed(tell, 6100);   // إن لم ينفذ النظام الطلب عاد الزر إلى الحالة الحقيقية
    }

    /** يفتح صفحة الزر من النظام؛ إن لم توجد فالإعدادات. */
    static boolean page(Context c, Item i) { return page(c, i, 0); }
    static boolean page(Context c, Item i, int flags) {
        if (i.action == null) return false;
        String[] tries = i.id.equals("data") ? new String[]{i.action, Settings.ACTION_DATA_ROAMING_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS, Settings.ACTION_SETTINGS}
            : i.id.equals("hot") ? new String[]{i.action, "android.settings.WIFI_TETHERING_SETTING", Settings.ACTION_WIRELESS_SETTINGS, Settings.ACTION_SETTINGS}
            : new String[]{i.action, Settings.ACTION_SETTINGS};
        for (String a : tries) if (go(c, new Intent(a).addFlags(flags))) return true;
        return false;
    }

    /** صفحة أخرى فيها المفتاح نفسه في بعض الهواتف. */
    static Intent second(String id) { return id.equals("data") ? new Intent(Settings.ACTION_DATA_USAGE_SETTINGS) : null; }

    static boolean go(Context c, Intent i) {
        try { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true; }
        catch (ActivityNotFoundException | SecurityException e) { return false; }
    }

    static boolean canWrite(Context c) { return Settings.System.canWrite(c); }
    static Uri me(Context c) { return Uri.parse("package:" + c.getPackageName()); }

    // ---------------------------------------------------------------- السطوع والصوت

    /** السطوع يُحس بالعين على منحنى: نصف الشريط يعطي ربع الطاقة تقريبًا. */
    static int toLevel(float p) { p = Math.max(0, Math.min(1, p)); return Math.max(1, Math.round(1 + 254 * p * p)); }
    static float toPart(int level) { return (float) Math.sqrt(Math.max(0, Math.min(255, level) - 1) / 254f); }

    float bright() { return toPart(Settings.System.getInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128)); }
    boolean auto() { return Settings.System.getInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, 0) == 1; }
    boolean bright(float p) {
        if (!canWrite(c)) return false;
        try { return Settings.System.putInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, toLevel(p)); } catch (RuntimeException e) { return false; }
    }
    boolean auto(boolean on) {
        if (!canWrite(c)) return false;
        try { return Settings.System.putInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, on ? 1 : 0); } catch (RuntimeException e) { return false; }
    }

    int max(int stream) { return Math.max(1, audio.getStreamMaxVolume(stream)); }
    int min(int stream) { return audio.getStreamMinVolume(stream); }
    int vol(int stream) { return audio.getStreamVolume(stream); }
    /** false إن احتاج إذن «عدم الإزعاج» (الرنين يصل إلى الصفر أو الهاتف صامت). */
    boolean vol(int stream, int v) {
        try { audio.setStreamVolume(stream, Math.max(min(stream), Math.min(max(stream), v)), 0); return true; }
        catch (SecurityException e) { return false; }
    }
    boolean music() { return audio.isMusicActive(); }
    void key(int code) {
        long t = android.os.SystemClock.uptimeMillis();
        audio.dispatchMediaKeyEvent(new android.view.KeyEvent(t, t, android.view.KeyEvent.ACTION_DOWN, code, 0));
        audio.dispatchMediaKeyEvent(new android.view.KeyEvent(t, t, android.view.KeyEvent.ACTION_UP, code, 0));
    }

    // ----------------------------------------------------------------

    private void findTorch() {
        if (torchId != null || cams == null) return;
        try {
            for (String s : cams.getCameraIdList()) {
                CameraCharacteristics k = cams.getCameraCharacteristics(s);
                if (Boolean.TRUE.equals(k.get(CameraCharacteristics.FLASH_INFO_AVAILABLE)) && Integer.valueOf(CameraCharacteristics.LENS_FACING_BACK).equals(k.get(CameraCharacteristics.LENS_FACING))) { torchId = s; return; }
            }
        } catch (Exception ignored) { }
    }

    private BluetoothAdapter bt() { BluetoothManager m = c.getSystemService(BluetoothManager.class); return m == null ? null : m.getAdapter(); }
    private NfcAdapter nfc() { try { return NfcAdapter.getDefaultAdapter(c.getApplicationContext()); } catch (RuntimeException e) { return null; } }
}
