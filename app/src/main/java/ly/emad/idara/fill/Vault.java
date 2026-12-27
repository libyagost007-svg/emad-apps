package ly.emad.idara.fill;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
import javax.crypto.spec.SecretKeySpec;

/**
 * المحفوظات: أرقام الهاتف وكلمات المرور، في الهاتف فقط.
 * الملف كله مشفّر بمفتاح داخل مخزن مفاتيح أندرويد. وكلمة المرور نفسها مشفّرة مرة ثانية بمفتاح لا يفتح إلا
 * بعد البصمة أو قفل الهاتف، كل مرة. الملف خارج النسخ الاحتياطي، ولا تُكتب أي قيمة في سجل ولا إشعار ولا حافظة.
 */
public final class Vault {
    public static final class Phone { public String id, name = "", number = ""; public boolean fixed; }
    /** تطبيق مربوط: الحزمة وبصمة توقيعها، والموقع لو كانت الخانة في صفحة ويب. */
    public static final class Link { public String pkg = "", cert = "", domain = "", app = ""; public boolean asked; }
    public static final class Secret {
        public String id, name = "", box = "", tag = "";
        public int len;
        public final List<Link> links = new ArrayList<>();
    }

    private static final String META = "idara_vault_meta", LOCK = "idara_vault_secret", SAME = "idara_vault_same", KS = "AndroidKeyStore";
    private static final OAEPParameterSpec OAEP = new OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA1, PSource.PSpecified.DEFAULT);
    private static Vault one;

    public final List<Phone> phones = new ArrayList<>();
    public final List<Secret> secrets = new ArrayList<>();
    public final List<String> never = new ArrayList<>();
    /** الملف موجود ولم ينفتح (تلف): لا نكتب فوقه. */
    public boolean broken;
    private final Context c;

    private Vault(Context c) { this.c = c.getApplicationContext(); load(); }
    public static synchronized Vault get(Context c) { if (one == null) one = new Vault(c); return one; }
    /** للاختبارات: كأن التطبيق فُتح من جديد. */
    static synchronized void forget() { one = null; }

    private File file() { return new File(c.getNoBackupFilesDir(), "vault.bin"); }

    // ===== الملف =====
    private void load() {
        File f = file();
        if (!f.exists()) return;
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] b = in.readAllBytes();
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.DECRYPT_MODE, meta(), new GCMParameterSpec(128, b, 0, 12));
            JSONObject o = new JSONObject(new String(ci.doFinal(b, 12, b.length - 12), StandardCharsets.UTF_8));
            JSONArray a = o.getJSONArray("phones");
            for (int i = 0; i < a.length(); i++) {
                JSONObject x = a.getJSONObject(i);
                Phone p = new Phone();
                p.id = x.getString("id"); p.name = x.optString("name"); p.number = x.getString("number"); p.fixed = x.optBoolean("fixed");
                phones.add(p);
            }
            a = o.getJSONArray("secrets");
            for (int i = 0; i < a.length(); i++) {
                JSONObject x = a.getJSONObject(i);
                Secret s = new Secret();
                s.id = x.getString("id"); s.name = x.optString("name"); s.box = x.getString("box"); s.tag = x.optString("tag"); s.len = x.optInt("len");
                JSONArray l = x.getJSONArray("links");
                for (int j = 0; j < l.length(); j++) {
                    JSONObject y = l.getJSONObject(j);
                    Link k = new Link();
                    k.pkg = y.getString("pkg"); k.cert = y.getString("cert"); k.domain = y.optString("domain"); k.app = y.optString("app"); k.asked = y.optBoolean("asked");
                    s.links.add(k);
                }
                secrets.add(s);
            }
            a = o.optJSONArray("never");
            for (int i = 0; a != null && i < a.length(); i++) never.add(a.getString(i));
        } catch (GeneralSecurityException | IOException | JSONException | RuntimeException e) {
            phones.clear(); secrets.clear(); never.clear(); broken = true;
        }
    }

    public synchronized boolean save() {
        if (broken) return false;
        try {
            JSONObject o = new JSONObject();
            JSONArray a = new JSONArray();
            for (Phone p : phones) a.put(new JSONObject().put("id", p.id).put("name", p.name).put("number", p.number).put("fixed", p.fixed));
            o.put("phones", a);
            a = new JSONArray();
            for (Secret s : secrets) {
                JSONArray l = new JSONArray();
                for (Link k : s.links) l.put(new JSONObject().put("pkg", k.pkg).put("cert", k.cert).put("domain", k.domain).put("app", k.app).put("asked", k.asked));
                a.put(new JSONObject().put("id", s.id).put("name", s.name).put("box", s.box).put("tag", s.tag).put("len", s.len).put("links", l));
            }
            o.put("secrets", a).put("never", new JSONArray(never));
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.ENCRYPT_MODE, meta());
            byte[] body = ci.doFinal(o.toString().getBytes(StandardCharsets.UTF_8));
            File t = new File(file().getPath() + ".new");
            try (FileOutputStream out = new FileOutputStream(t)) { out.write(ci.getIV()); out.write(body); out.getFD().sync(); }
            return t.renameTo(file());
        } catch (GeneralSecurityException | IOException | JSONException | RuntimeException e) { return false; }
    }

    /** ملف تالف: نبدأ من جديد (بعد سؤال صاحبه فقط). */
    public synchronized void startOver() { file().delete(); phones.clear(); secrets.clear(); never.clear(); broken = false; }

    // ===== المفاتيح =====
    private static KeyStore ks() throws GeneralSecurityException {
        try { KeyStore k = KeyStore.getInstance(KS); k.load(null); return k; } catch (IOException e) { throw new GeneralSecurityException(e); }
    }

    private static SecretKey meta() throws GeneralSecurityException {
        KeyStore k = ks();
        if (k.getKey(META, null) == null) {
            KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KS);
            g.init(new KeyGenParameterSpec.Builder(META, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build());
            g.generateKey();
        }
        return (SecretKey) k.getKey(META, null);
    }

    /** بصمة تعرف أن كلمة المرور نفسها محفوظة من قبل، بلا فتحها. */
    static String tag(String v) throws GeneralSecurityException {
        KeyStore k = ks();
        if (k.getKey(SAME, null) == null) {
            KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, KS);
            g.init(new KeyGenParameterSpec.Builder(SAME, KeyProperties.PURPOSE_SIGN).build());
            g.generateKey();
        }
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(k.getKey(SAME, null));
        return b64(m.doFinal(v.getBytes(StandardCharsets.UTF_8)));
    }

    /** للهاتف قفل شاشة؟ بلا قفل لا نحفظ كلمات مرور. */
    public static boolean locked(Context c) { KeyguardManager k = c.getSystemService(KeyguardManager.class); return k != null && k.isDeviceSecure(); }

    private static PublicKey lockKey() throws GeneralSecurityException {
        KeyStore k = ks();
        if (!k.containsAlias(LOCK) || k.getCertificate(LOCK) == null) {
            KeyPairGenerator g = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, KS);
            g.initialize(new KeyGenParameterSpec.Builder(LOCK, KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(2048).setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA1)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
                    .setUserAuthenticationRequired(true)
                    .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG | KeyProperties.AUTH_DEVICE_CREDENTIAL)
                    .build());
            g.generateKeyPair();
        }
        return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(ks().getCertificate(LOCK).getPublicKey().getEncoded()));
    }

    /** القفل بلا بصمة (المفتاح العام فقط)، والفتح بالبصمة. */
    public void seal(Secret s, String value) throws GeneralSecurityException {
        byte[] k = new byte[32], iv = new byte[12];
        SecureRandom r = new SecureRandom();
        r.nextBytes(k); r.nextBytes(iv);
        Cipher a = Cipher.getInstance("AES/GCM/NoPadding");
        a.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(k, "AES"), new GCMParameterSpec(128, iv));
        byte[] body = a.doFinal(value.getBytes(StandardCharsets.UTF_8));
        Cipher w = Cipher.getInstance("RSA/ECB/OAEPPadding");
        w.init(Cipher.ENCRYPT_MODE, lockKey(), OAEP);
        s.box = b64(w.doFinal(k)) + "." + b64(iv) + "." + b64(body);
        s.tag = tag(value);
        s.len = value.length();
        java.util.Arrays.fill(k, (byte) 0);
    }

    /**
     * المفتاح جاهز لنافذة البصمة. يرمي KeyPermanentlyInvalidatedException لو أُلغي قفل الشاشة بعد الحفظ:
     * عندها لا يستطيع أحد فتح ما حُفظ، ولا نحن.
     */
    public static Cipher opener() throws GeneralSecurityException {
        PrivateKey p = (PrivateKey) ks().getKey(LOCK, null);
        if (p == null) throw new java.security.InvalidKeyException("no key");
        Cipher w = Cipher.getInstance("RSA/ECB/OAEPPadding");
        w.init(Cipher.DECRYPT_MODE, p, OAEP);
        return w;
    }

    public static String open(Secret s, Cipher unlocked) throws GeneralSecurityException {
        String[] p = s.box.split("\\.");
        byte[] k = unlocked.doFinal(un(p[0]));
        Cipher a = Cipher.getInstance("AES/GCM/NoPadding");
        a.init(Cipher.DECRYPT_MODE, new SecretKeySpec(k, "AES"), new GCMParameterSpec(128, un(p[1])));
        String v = new String(a.doFinal(un(p[2])), StandardCharsets.UTF_8);
        java.util.Arrays.fill(k, (byte) 0);
        return v;
    }

    /** في المحفوظات كلمات مات مفتاحها (أُلغي قفل الشاشة بعد حفظها)؟ */
    public boolean dead() {
        boolean any = false;
        for (Secret s : secrets) if (!s.box.isEmpty()) any = true;
        if (!any) return false;
        if (!locked(c)) return true;
        try { opener(); return false; } catch (java.security.InvalidKeyException e) { return true; } catch (GeneralSecurityException | RuntimeException e) { return e instanceof java.security.UnrecoverableKeyException; }
    }

    /** بعد إلغاء قفل الشاشة: كلمات المرور القديمة ضاعت، ونبدأ بمفتاح جديد. الأرقام تبقى. */
    public synchronized void dropDead() {
        try { ks().deleteEntry(LOCK); } catch (GeneralSecurityException | RuntimeException ignored) { }
        for (Secret s : secrets) { s.box = ""; s.tag = ""; s.len = 0; }
        save();
    }

    // ===== القوائم =====
    static String newId() { return Long.toHexString(new SecureRandom().nextLong()); }

    /** الثابت أول، ثم بترتيب الإضافة. */
    public List<Phone> ordered() {
        List<Phone> o = new ArrayList<>();
        for (Phone p : phones) if (p.fixed) o.add(p);
        for (Phone p : phones) if (!p.fixed) o.add(p);
        return o;
    }

    public Phone phoneOf(String number) {
        String n = same(number);
        for (Phone p : phones) if (same(p.number).equals(n)) return p;
        return null;
    }
    private static String same(String n) { String l = Fields.local(n); return l != null ? l : Fields.digits(n); }

    public Secret secret(String id) { for (Secret s : secrets) if (s.id.equals(id)) return s; return null; }

    /** يثبّت رقمًا واحدًا فقط. */
    public void fix(Phone p, boolean on) { for (Phone x : phones) x.fixed = false; p.fixed = on; save(); }

    /** كلمات المرور المربوطة بهذا التطبيق نفسه: الحزمة، وتوقيعها الآن هو توقيعها يوم الربط، والموقع. */
    public List<Secret> forApp(String pkg, String domain) {
        List<Secret> o = new ArrayList<>();
        for (Secret s : secrets) if (!s.box.isEmpty() && linkOf(s, pkg, domain) != null) o.add(s);
        return o;
    }

    public Link linkOf(Secret s, String pkg, String domain) {
        for (Link k : s.links) if (k.pkg.equals(pkg) && k.domain.equals(domain == null ? "" : domain) && signedBy(c, pkg, k.cert)) return k;
        return null;
    }

    /** في المحفوظات ربط بهذه الحزمة لكن بتوقيع آخر: تطبيق يقلّد الأصلي أو نسخة من مكان آخر. */
    public boolean impostor(String pkg) {
        for (Secret s : secrets) for (Link k : s.links) if (k.pkg.equals(pkg) && !signedBy(c, pkg, k.cert)) return true;
        return false;
    }

    /** يربط، أو null لو لم نقدر نقرأ توقيع التطبيق. */
    public Link link(Secret s, String pkg, String domain) {
        Link old = linkOf(s, pkg, domain);
        if (old != null) return old;
        String cert = cert(c, pkg);
        if (cert == null) return null;
        Link k = new Link();
        k.pkg = pkg; k.cert = cert; k.domain = domain == null ? "" : domain; k.app = appName(c, pkg);
        s.links.add(k);
        return k;
    }

    // ===== هوية التطبيقات =====
    static String cert(Context c, String pkg) {
        try {
            PackageInfo p = c.getPackageManager().getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES);
            Signature[] s = p.signingInfo.getApkContentsSigners();
            if (s == null || s.length == 0) return null;
            return b64(MessageDigest.getInstance("SHA-256").digest(s[0].toByteArray()));
        } catch (PackageManager.NameNotFoundException | GeneralSecurityException | RuntimeException e) { return null; }
    }

    static boolean signedBy(Context c, String pkg, String cert) {
        try { return !cert.isEmpty() && c.getPackageManager().hasSigningCertificate(pkg, un(cert), PackageManager.CERT_INPUT_SHA256); }
        catch (RuntimeException e) { return false; }
    }

    public static String appName(Context c, String pkg) {
        try { PackageManager m = c.getPackageManager(); return m.getApplicationLabel(m.getApplicationInfo(pkg, 0)).toString(); }
        catch (PackageManager.NameNotFoundException | RuntimeException e) { return pkg; }
    }

    static String b64(byte[] b) { return Base64.encodeToString(b, Base64.NO_WRAP | Base64.URL_SAFE | Base64.NO_PADDING); }
    static byte[] un(String s) { return Base64.decode(s, Base64.NO_WRAP | Base64.URL_SAFE | Base64.NO_PADDING); }
}
