package ly.emad.retry;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.Signature;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;

/** شهادة X.509 موقّعة ذاتيًا بترميز DER، وهي كل ما يطلبه اتصال ADB المشفّر. */
final class Cert {
    private Cert() {}

    static Certificate selfSigned(KeyPair k, String name) throws Exception {
        byte[] alg = tlv(0x30, hex("06092A864886F70D01010B"), hex("0500")); // sha256WithRSA
        byte[] cn = tlv(0x30, tlv(0x31, tlv(0x30, hex("0603550403"), tlv(0x0C, name.getBytes(StandardCharsets.UTF_8)))));
        byte[] valid = tlv(0x30, tlv(0x17, ascii("200101000000Z")), tlv(0x17, ascii("490101000000Z")));
        byte[] tbs = tlv(0x30, tlv(0xA0, hex("020102")), tlv(0x02, BigInteger.valueOf(System.currentTimeMillis()).toByteArray()),
                alg, cn, valid, cn, k.getPublic().getEncoded());
        Signature s = Signature.getInstance("SHA256withRSA");
        s.initSign(k.getPrivate());
        s.update(tbs);
        byte[] der = tlv(0x30, tbs, alg, tlv(0x03, new byte[]{0}, s.sign()));
        return CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(der));
    }

    private static byte[] ascii(String s) { return s.getBytes(StandardCharsets.US_ASCII); }
    private static byte[] hex(String s) {
        byte[] b = new byte[s.length() / 2];
        for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        return b;
    }
    private static byte[] tlv(int tag, byte[]... parts) {
        int n = 0;
        for (byte[] p : parts) n += p.length;
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(tag);
        if (n < 128) o.write(n);
        else if (n < 256) { o.write(0x81); o.write(n); }
        else { o.write(0x82); o.write(n >> 8); o.write(n); }
        for (byte[] p : parts) o.write(p, 0, p.length);
        return o.toByteArray();
    }
}
