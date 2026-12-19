package ly.emad.subat;

import android.content.Context;
import android.os.Build;

import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.asn1.x500.X500Name;

import java.io.File;
import java.math.BigInteger;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Date;

import io.github.muntashirakon.adb.AbsAdbConnectionManager;

/** مدير اتصال ADB داخل التطبيق: يولّد مفتاح/شهادة ويقرن ويتصل بالتصحيح اللاسلكي محليًا. */
final class AdbMgr extends AbsAdbConnectionManager {

    private static AdbMgr INSTANCE;
    private PrivateKey privateKey;
    private Certificate certificate;

    static synchronized AdbMgr get(Context c) throws Exception {
        if (INSTANCE == null) INSTANCE = new AdbMgr(c.getApplicationContext());
        return INSTANCE;
    }

    private AdbMgr(Context c) throws Exception {
        setApi(Build.VERSION.SDK_INT);
        File dir = c.getFilesDir();
        File keyF = new File(dir, "adb_key.pk8");
        File certF = new File(dir, "adb_cert.der");
        if (keyF.exists() && certF.exists()) {
            byte[] kb = java.nio.file.Files.readAllBytes(keyF.toPath());
            byte[] cb = java.nio.file.Files.readAllBytes(certF.toPath());
            privateKey = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(kb));
            certificate = CertificateFactory.getInstance("X.509").generateCertificate(new java.io.ByteArrayInputStream(cb));
        } else {
            generate();
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(keyF)) { o.write(privateKey.getEncoded()); }
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(certF)) { o.write(certificate.getEncoded()); }
        }
    }

    private void generate() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KeyPair kp = kpg.generateKeyPair();
        privateKey = kp.getPrivate();
        X500Name subject = new X500Name("CN=Subat");
        Date from = new Date(System.currentTimeMillis() - 86400000L);
        Date to = new Date(System.currentTimeMillis() + 3650L * 86400000L);
        JcaX509v3CertificateBuilder b = new JcaX509v3CertificateBuilder(
                subject, BigInteger.valueOf(System.currentTimeMillis()), from, to, subject, kp.getPublic());
        ContentSigner signer = new JcaContentSignerBuilder("SHA512withRSA")
                .setProvider(new BouncyCastleProvider()).build(privateKey);
        X509CertificateHolder holder = b.build(signer);
        certificate = new JcaX509CertificateConverter().setProvider(new BouncyCastleProvider()).getCertificate(holder);
    }

    @Override
    protected PrivateKey getPrivateKey() { return privateKey; }

    @Override
    protected Certificate getCertificate() { return certificate; }

    @Override
    protected String getDeviceName() { return "Subat"; }
}
