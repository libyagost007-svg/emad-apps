package ly.emad.subat;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;
import io.github.muntashirakon.adb.AbsAdbConnectionManager;
import io.github.muntashirakon.adb.AdbStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.concurrent.TimeUnit;

/** اتصال ADB بالهاتف نفسه للقياس الدقيق فقط. المفتاح محفوظ في ملفات التطبيق الخاصة ولا يغادر الهاتف. */
final class Adb extends AbsAdbConnectionManager {
    private static final String WIFI = "adb_wifi_enabled";
    private static Adb one;
    private final PrivateKey key;
    private final Certificate cert;

    static synchronized Adb get(Context c) throws Exception {
        if (one == null) one = new Adb(c.getApplicationContext());
        return one;
    }

    private Adb(Context c) throws Exception {
        setApi(Build.VERSION.SDK_INT);
        setTimeout(15, TimeUnit.SECONDS);
        File kf = new File(c.getFilesDir(), "adb.key"), cf = new File(c.getFilesDir(), "adb.crt");
        if (!kf.exists() || !cf.exists()) {
            KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
            g.initialize(2048);
            KeyPair p = g.generateKeyPair();
            Files.write(cf.toPath(), Cert.selfSigned(p, "subat").getEncoded());
            Files.write(kf.toPath(), p.getPrivate().getEncoded());
        }
        key = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(kf.toPath())));
        try (InputStream in = new FileInputStream(cf)) {
            cert = CertificateFactory.getInstance("X.509").generateCertificate(in);
        }
    }

    @Override protected PrivateKey getPrivateKey() { return key; }
    @Override protected Certificate getCertificate() { return cert; }
    @Override protected String getDeviceName() { return "subat"; }

    /** أمر قصير؛ يعيد كل ما طُبع. */
    String exec(String cmd) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (AdbStream s = openStream("shell:" + cmd)) {
            InputStream in = s.openInputStream();
            byte[] b = new byte[4096];
            try { for (int n; (n = in.read(b, 0, b.length)) >= 0; ) o.write(b, 0, n); }
            catch (IOException end) { /* أُغلق المجرى بانتهاء الأمر */ }
        }
        return o.toString("UTF-8");
    }

    static boolean canToggle(Context c) {
        return c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED;
    }
    static boolean developer(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1;
    }
    static boolean wireless(Context c) {
        try { return Settings.Global.getInt(c.getContentResolver(), WIFI, 0) == 1; } catch (RuntimeException e) { return false; }
    }
    static void setWireless(Context c, boolean on) {
        Settings.Global.putInt(c.getContentResolver(), WIFI, on ? 1 : 0);
    }
    static void setDeveloper(Context c, boolean on) {
        Settings.Global.putInt(c.getContentResolver(), Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, on ? 1 : 0);
    }
    /** التصحيح بالـ USB: المصارف تشوفه برضه. */
    static boolean usb(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), Settings.Global.ADB_ENABLED, 0) == 1;
    }
}
