package ly.emad.midad.tools;

import android.util.Base64;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** Secret messages: PBKDF2-HMAC-SHA256 (120,000 rounds, 16-byte salt) → AES-256-GCM (12-byte IV).
 *  Text form: header line + "MDD1." + base64url(salt ‖ iv ‖ ciphertext+tag). Our own format. */
final class Secret {
    private Secret() { }

    static final String HEADER = "🔐 رسالة سرية، تُفتح بكيبورد مِداد:";
    private static final String TAG = "MDD1.";
    private static final int ITER = 120_000;
    private static final Pattern PAYLOAD = Pattern.compile("MDD1\\.([A-Za-z0-9_-]{40,})");

    static boolean isSecret(String s) { return s != null && PAYLOAD.matcher(s).find(); }

    private static byte[] key(String pw, byte[] salt) throws Exception {
        SecretKeyFactory f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
        return f.generateSecret(new PBEKeySpec(pw.toCharArray(), salt, ITER, 256)).getEncoded();
    }

    static String lock(String text, String pw) throws Exception {
        SecureRandom r = new SecureRandom();
        byte[] salt = new byte[16], iv = new byte[12];
        r.nextBytes(salt); r.nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key(pw, salt), "AES"), new GCMParameterSpec(128, iv));
        byte[] ct = c.doFinal(text.getBytes(StandardCharsets.UTF_8));
        ByteBuffer b = ByteBuffer.allocate(salt.length + iv.length + ct.length);
        b.put(salt).put(iv).put(ct);
        return HEADER + "\n" + TAG + Base64.encodeToString(b.array(), Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
    }

    /** Plain text, or null when the password is wrong. */
    static String unlock(String msg, String pw) throws Exception {
        Matcher m = PAYLOAD.matcher(msg);
        if (!m.find()) throw new IllegalArgumentException("no payload");
        byte[] all = Base64.decode(m.group(1), Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
        if (all.length < 16 + 12 + 16) throw new IllegalArgumentException("short");
        byte[] salt = new byte[16], iv = new byte[12], ct = new byte[all.length - 28];
        System.arraycopy(all, 0, salt, 0, 16);
        System.arraycopy(all, 16, iv, 0, 12);
        System.arraycopy(all, 28, ct, 0, ct.length);
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key(pw, salt), "AES"), new GCMParameterSpec(128, iv));
            return new String(c.doFinal(ct), StandardCharsets.UTF_8);
        } catch (javax.crypto.AEADBadTagException e) {
            return null;
        }
    }
}
