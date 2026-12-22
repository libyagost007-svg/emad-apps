package ly.emad.midad.smart;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** AES-256-GCM with Android Keystore keys. Files: [1 version][12 iv][ciphertext+tag]. */
public final class KeyBox {
    private KeyBox() { }
    private static final String KS = "AndroidKeyStore";
    public static final String AI = "midad_ai", CLOUD = "midad_cloud_translation", VAULT = "midad_vault";
    /** Seconds the vault key stays usable after the fingerprint / screen lock check. */
    public static final int VAULT_SECONDS = 300;

    public static SecretKey key(String alias, boolean userAuth) throws GeneralSecurityException, IOException {
        KeyStore ks = KeyStore.getInstance(KS);
        ks.load(null);
        Key k = ks.getKey(alias, null);
        if (k instanceof SecretKey) return (SecretKey) k;
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KS);
        KeyGenParameterSpec.Builder b = new KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256);
        if (userAuth) {
            b.setUserAuthenticationRequired(true);
            b.setUserAuthenticationParameters(VAULT_SECONDS, KeyProperties.AUTH_BIOMETRIC_STRONG | KeyProperties.AUTH_DEVICE_CREDENTIAL);
            b.setInvalidatedByBiometricEnrollment(false);
        }
        g.init(b.build());
        return g.generateKey();
    }

    public static void deleteKey(String alias) {
        try { KeyStore ks = KeyStore.getInstance(KS); ks.load(null); ks.deleteEntry(alias); } catch (Exception ignored) { }
    }

    public static byte[] seal(SecretKey k, byte[] plain) throws GeneralSecurityException {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, k);
        byte[] iv = c.getIV(), ct = c.doFinal(plain);
        byte[] out = new byte[1 + iv.length + ct.length];
        out[0] = 1;
        System.arraycopy(iv, 0, out, 1, iv.length);
        System.arraycopy(ct, 0, out, 1 + iv.length, ct.length);
        return out;
    }

    public static byte[] open(SecretKey k, byte[] blob) throws GeneralSecurityException {
        if (blob == null || blob.length < 1 + 12 + 16 || blob[0] != 1) throw new GeneralSecurityException("format");
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, k, new GCMParameterSpec(128, blob, 1, 12));
        return c.doFinal(blob, 13, blob.length - 13);
    }

    /** Saves a short secret (API key) encrypted in files/<name>. Empty value deletes it. */
    public static boolean saveSecret(Context c, String name, String alias, String value) {
        File f = new File(c.getFilesDir(), name);
        if (value == null || value.trim().isEmpty()) { f.delete(); return true; }
        try { atomic(f, seal(key(alias, false), value.trim().getBytes(StandardCharsets.UTF_8))); return true; }
        catch (Exception e) { return false; }
    }

    public static String loadSecret(Context c, String name, String alias) {
        File f = new File(c.getFilesDir(), name);
        if (!f.exists()) return null;
        try { return new String(open(key(alias, false), read(f)), StandardCharsets.UTF_8); }
        catch (Exception e) { return null; }
    }

    public static void atomic(File f, byte[] data) throws IOException {
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(data); o.getFD().sync(); }
        if (!tmp.renameTo(f)) { tmp.delete(); throw new IOException("rename"); }
    }

    public static byte[] read(File f) throws IOException {
        try (FileInputStream in = new FileInputStream(f)) { return Net.readAll(in); }
    }
}
