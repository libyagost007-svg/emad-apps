package ly.emad.subat;

import android.Manifest;
import android.content.ContentResolver;
import android.content.pm.PackageManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** بحث: هل سُبات يقدر يشعّل خيارات المطور والتصحيح اللاسلكي ويطفيهم وحده، وهل الإذن يقعد بعد ما تنطفي. */
@RunWith(AndroidJUnit4.class)
public class LabTest {
    static void lab(String s) { Log.i("LAB", s); System.out.println("LAB " + s); }

    static String g(ContentResolver r, String k) { return String.valueOf(Settings.Global.getString(r, k)); }

    static String state(ContentResolver r) {
        return "dev=" + g(r, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED) + " usb=" + g(r, Settings.Global.ADB_ENABLED)
                + " wifi=" + g(r, "adb_wifi_enabled") + " grant=" + (DeviceTest.c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED)
                + " adbd=" + DeviceTest.sh("getprop init.svc.adbd") + " tls=" + DeviceTest.sh("getprop service.adb.tls.port")
                + " timeout=" + g(r, "adb_allowed_connection_time");
    }

    @Test public void devOptionsToggleByApp() {
        DeviceTest.setUp();
        ContentResolver r = DeviceTest.c.getContentResolver();
        String p = DeviceTest.c.getPackageName();
        DeviceTest.sh("pm grant " + p + " android.permission.WRITE_SECURE_SETTINGS");
        DeviceTest.sh("settings put global adb_wifi_enabled 0");
        DeviceTest.sh("settings put global development_settings_enabled 0");
        SystemClock.sleep(1500);
        lab("0 start (shell set dev=0) " + state(r));
        boolean ok1 = Settings.Global.putInt(r, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 1);
        SystemClock.sleep(800);
        lab("1 app dev=1 put=" + ok1 + " " + state(r));
        boolean ok2 = Settings.Global.putInt(r, "adb_wifi_enabled", 1);
        SystemClock.sleep(300);
        lab("2 app wifi=1 put=" + ok2 + " after300ms " + state(r));
        SystemClock.sleep(3000);
        lab("3 after 3s " + state(r) + " wifiInfo=" + DeviceTest.sh("dumpsys wifi | grep -m1 -E 'mWifiInfo|SSID'").replace('\n', ' '));
        Settings.Global.putInt(r, "adb_wifi_enabled", 0);
        Settings.Global.putInt(r, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0);
        SystemClock.sleep(1500);
        lab("4 app wifi=0 dev=0 " + state(r));
        // ثاني مرة: الإذن لازال؟
        boolean ok3 = false;
        try { ok3 = Settings.Global.putInt(r, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 1); } catch (SecurityException e) { lab("5 SecurityException " + e.getMessage()); }
        SystemClock.sleep(800);
        lab("5 app dev=1 again put=" + ok3 + " " + state(r));
        Settings.Global.putInt(r, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0);
        SystemClock.sleep(800);
        lab("6 final " + state(r));
        // تجربة سياسة الاختبار عبر واجهة الإعدادات: إطفاء من الإعدادات نفسها (كيف يدير المستخدم)
        DeviceTest.sh("settings put global development_settings_enabled 1");
        DeviceTest.sh("am start -W -a android.settings.APPLICATION_DEVELOPMENT_SETTINGS");
        SystemClock.sleep(2500);
        lab("7 dev screen opened " + state(r));
        DeviceTest.sh("input keyevent KEYCODE_HOME");
        Settings.Global.putInt(r, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0);
        SystemClock.sleep(1500);
        lab("8 app dev=0 while settings app ran " + state(r));
    }
}
