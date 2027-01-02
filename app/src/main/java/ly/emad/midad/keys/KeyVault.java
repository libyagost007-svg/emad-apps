package ly.emad.midad.keys;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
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
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** 3.1.18 «المحفوظات»: his numbers and passwords, on the phone only, apart from everything else مِداد keeps (settings, words he
 *  wrote, clipboard, saved profiles). One file outside every backup, encrypted by a key inside the phone's key store; each
 *  password in it is encrypted a second time by its own key and opened only for the moment it is typed. Nothing here is
 *  ever logged, and no class outside this package and its page sees a password. */
public final class KeyVault {
    public static final class Phone { public String id, name = "", number = ""; public boolean fixed; }
    public static final class Pass {
        public String id, name = "", box = ""; public int len;
        /** 3.1.22 «رمز العمليات»: the code the app asks for inside itself, not the sign-in password; auto = typed by itself in its field. */
        public boolean code, auto = true;
    }
    /** An app he picked: its package, its signing certificate on that day, and what shows in it. */
    public static final class App { public String pkg, cert, label = ""; public final List<String> ids = new ArrayList<>();
        /** 3.1.22: the code fields seen in it, by what they look like (KeyRules.look). Never a digit. */
        public final java.util.LinkedHashMap<String, CodeMark> marks = new java.util.LinkedHashMap<>();
    }

    private static final String META = "midad_keys_file", PASS = "midad_keys_pass", KS = "AndroidKeyStore";
    private static KeyVault one;
    private static final List<Runnable> listeners = new ArrayList<>();

    public final List<Phone> phones = new ArrayList<>();
    public final List<Pass> passes = new ArrayList<>();
    public final List<App> apps = new ArrayList<>();
    /** «اطلب البصمة قبل كتابة كلمة المرور»: off by default, his words «نبش بصمة». */
    public boolean ask;
    public boolean warned;
    /** The file is there and can't be opened: never written over without asking. */
    public boolean broken;
    private final Context c;

    private KeyVault(Context c) { this.c = c.getApplicationContext() == null ? c : c.getApplicationContext(); load(); }

    private static File file(Context c) { return new File(c.getNoBackupFilesDir(), "keys.bin"); }

    /** Opens the file (some ms with the key store): the settings page. */
    public static synchronized KeyVault get(Context c) { if (one == null) one = new KeyVault(c); return one; }

    /** For the keyboard: what is in memory now, or null. The file is read once, off the main thread, and only if there is one. */
    public static synchronized KeyVault now(Context c) { return one; }

    private static boolean warming;
    public static void warm(Context c) {
        synchronized (KeyVault.class) {
            if (one != null || warming || !file(c).exists()) return;
            warming = true;
        }
        new Thread(() -> {
            get(c);
            synchronized (KeyVault.class) { warming = false; }
            tell();
        }, "midad-keys").start();
    }

    public static void listen(Runnable r) { synchronized (listeners) { listeners.add(r); } }
    public static void unlisten(Runnable r) { synchronized (listeners) { listeners.remove(r); } }
    private static void tell() {
        new Handler(Looper.getMainLooper()).post(() -> {
            List<Runnable> l;
            synchronized (listeners) { l = new ArrayList<>(listeners); }
            for (Runnable r : l) r.run();
        });
    }

    // ------------------------------------------------------------------ the file
    private void load() {
        File f = file(c);
        if (!f.exists()) return;
        try (FileInputStream in = new FileInputStream(f)) {
            JSONObject o = new JSONObject(open(META, readAll(in)));
            JSONArray a = o.getJSONArray("phones");
            for (int i = 0; i < a.length(); i++) {
                JSONObject x = a.getJSONObject(i);
                Phone p = new Phone();
                p.id = x.getString("id"); p.name = x.optString("name"); p.number = x.getString("number"); p.fixed = x.optBoolean("fixed");
                phones.add(p);
            }
            a = o.getJSONArray("passes");
            for (int i = 0; i < a.length(); i++) {
                JSONObject x = a.getJSONObject(i);
                Pass p = new Pass();
                p.id = x.getString("id"); p.name = x.optString("name"); p.box = x.getString("box"); p.len = x.optInt("len"); p.code = x.optBoolean("code"); p.auto = x.optBoolean("auto", true);
                passes.add(p);
            }
            a = o.getJSONArray("apps");
            for (int i = 0; i < a.length(); i++) {
                JSONObject x = a.getJSONObject(i);
                App p = new App();
                p.pkg = x.getString("pkg"); p.cert = x.getString("cert"); p.label = x.optString("label");
                JSONArray ids = x.getJSONArray("ids");
                for (int j = 0; j < ids.length(); j++) p.ids.add(ids.getString(j));
                JSONObject ms = x.optJSONObject("marks");
                if (ms != null) for (java.util.Iterator<String> it = ms.keys(); it.hasNext(); ) {
                    String k = it.next();
                    JSONObject o2 = ms.getJSONObject(k);
                    CodeMark m = new CodeMark();
                    m.code = o2.has("code") ? o2.getString("code") : null;
                    m.other = o2.optBoolean("other"); m.saved = o2.optBoolean("saved"); m.self = o2.optBoolean("self");
                    m.old = o2.optBoolean("old"); m.allow = o2.optBoolean("allow");
                    p.marks.put(k, m);
                }
                apps.add(p);
            }
            ask = o.optBoolean("ask"); warned = o.optBoolean("warned");
        } catch (GeneralSecurityException | IOException | JSONException | RuntimeException e) {
            phones.clear(); passes.clear(); apps.clear();
            broken = true;
        }
    }

    private static byte[] readAll(FileInputStream in) throws IOException {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        byte[] b = new byte[8192];
        for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        return o.toByteArray();
    }

    public synchronized boolean save() {
        if (broken) return false;
        try {
            JSONObject o = new JSONObject().put("ask", ask).put("warned", warned);
            JSONArray a = new JSONArray();
            for (Phone p : phones) a.put(new JSONObject().put("id", p.id).put("name", p.name).put("number", p.number).put("fixed", p.fixed));
            o.put("phones", a);
            a = new JSONArray();
            for (Pass p : passes) a.put(new JSONObject().put("id", p.id).put("name", p.name).put("box", p.box).put("len", p.len).put("code", p.code).put("auto", p.auto));
            o.put("passes", a);
            a = new JSONArray();
            for (App p : apps) {
                JSONObject ms = new JSONObject();
                for (java.util.Map.Entry<String, CodeMark> e : p.marks.entrySet()) {
                    CodeMark m = e.getValue();
                    ms.put(e.getKey(), new JSONObject().put("code", m.code).put("other", m.other).put("saved", m.saved).put("self", m.self).put("old", m.old).put("allow", m.allow));
                }
                a.put(new JSONObject().put("pkg", p.pkg).put("cert", p.cert).put("label", p.label).put("ids", new JSONArray(p.ids)).put("marks", ms));
            }
            o.put("apps", a);
            byte[] body = seal(META, o.toString());
            File t = new File(file(c).getPath() + ".new");
            try (FileOutputStream out = new FileOutputStream(t)) { out.write(body); out.getFD().sync(); }
            boolean ok = t.renameTo(file(c));
            tell();
            return ok;
        } catch (GeneralSecurityException | IOException | JSONException | RuntimeException e) { return false; }
    }

    /** Only after he says so on the page. */
    public synchronized void startOver() {
        file(c).delete();
        for (String k : new String[]{META, PASS}) try { ks().deleteEntry(k); } catch (GeneralSecurityException | RuntimeException ignored) { }
        phones.clear(); passes.clear(); apps.clear();
        broken = false; ask = false; warned = false;
        tell();
    }

    // ------------------------------------------------------------------ encryption
    private static KeyStore ks() throws GeneralSecurityException {
        try { KeyStore k = KeyStore.getInstance(KS); k.load(null); return k; } catch (IOException e) { throw new GeneralSecurityException(e); }
    }

    private static SecretKey key(String alias, boolean make) throws GeneralSecurityException {
        SecretKey k = (SecretKey) ks().getKey(alias, null);
        if (k != null) return k;
        if (!make) throw new java.security.InvalidKeyException("no key");
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KS);
        g.init(new KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build());
        return g.generateKey();
    }

    private static byte[] seal(String alias, String v) throws GeneralSecurityException {
        Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
        ci.init(Cipher.ENCRYPT_MODE, key(alias, true));
        byte[] body = ci.doFinal(v.getBytes(StandardCharsets.UTF_8)), iv = ci.getIV(), o = new byte[12 + body.length];
        System.arraycopy(iv, 0, o, 0, 12);
        System.arraycopy(body, 0, o, 12, body.length);
        return o;
    }

    private static String open(String alias, byte[] b) throws GeneralSecurityException {
        Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
        ci.init(Cipher.DECRYPT_MODE, key(alias, false), new GCMParameterSpec(128, b, 0, 12));
        return new String(ci.doFinal(b, 12, b.length - 12), StandardCharsets.UTF_8);
    }

    /** 3.1.22: a saved password that can become a code: digits only, 4 to 8 of them. Opened here only to look, never given out. */
    public boolean canBeCode(Pass p) { return KeyRules.validCode(value(p)); }

    // ------------------------------------------------------------------ 3.1.22 the code's own field in each app
    /** What was seen of this field, or null. */
    public synchronized CodeMark mark(App a, String look) { return a == null || look == null ? null : a.marks.get(look); }

    /** Notes something about a field, and writes the file off the main thread. At most 40 looks for an app. */
    public void note(App a, String look, java.util.function.Consumer<CodeMark> f) {
        if (a == null || look == null) return;
        synchronized (this) {
            CodeMark m = a.marks.get(look);
            boolean fresh = m == null;
            if (fresh) m = new CodeMark();
            String was = m.code + m.other + m.saved + m.self + m.old + m.allow;
            f.accept(m);
            if ((m.code + m.other + m.saved + m.self + m.old + m.allow).equals(was)) return;
            if (fresh) {
                if (a.marks.size() >= 40) for (String k : new ArrayList<>(a.marks.keySet())) if (a.marks.get(k).code == null) { a.marks.remove(k); break; }
                a.marks.put(look, m);
            }
        }
        new Thread(this::save, "midad-mark").start();
    }

    /** The codes kept for this app. */
    public List<Pass> codes(App a) {
        List<Pass> o = new ArrayList<>();
        if (a != null) for (Pass p : passes) if (p.code && a.ids.contains(p.id)) o.add(p);
        return o;
    }

    public Pass pass(String id) { for (Pass p : passes) if (p.id.equals(id)) return p; return null; }

    /** Where a code goes in this app: the field he put it in, or null while he hasn't yet. */
    public synchronized CodeMark place(App a, String id) { for (CodeMark m : a.marks.values()) if (id.equals(m.code)) return m; return null; }

    public synchronized void forget(App a, String id) { a.marks.values().removeIf(m -> id.equals(m.code)); }

    /** A new or changed code: what was learned about the old one's refusal goes. */
    public synchronized void renewed(String id) { for (App a : apps) for (CodeMark m : a.marks.values()) if (id.equals(m.code)) m.old = false; }

    public void set(Pass p, String value) throws GeneralSecurityException { p.box = b64(seal(PASS, value)); p.len = value.length(); }

    /** The password itself, for the moment it is typed; null when the phone is locked, has no screen lock, or the key is gone. */
    String value(Pass p) {
        if (!secure(c) || shut(c)) return null;
        try { return open(PASS, Base64.decode(p.box, Base64.NO_WRAP)); } catch (GeneralSecurityException | RuntimeException e) { return null; }
    }

    // ------------------------------------------------------------------ what shows where
    public static String newId() { return Long.toHexString(new SecureRandom().nextLong()); }

    public App app(String pkg) { for (App a : apps) if (a.pkg.equals(pkg)) return a; return null; }

    /** The app he picked and still the same one: its package and the certificate it was signed with that day. */
    public App here(String pkg) {
        App a = pkg == null ? null : app(pkg);
        return a != null && signedBy(c, a) ? a : null;
    }

    /** What is offered in this app for this kind of field, the fixed number first. */
    public List<Object> items(App a, int kind) {
        List<Object> o = new ArrayList<>();
        if (a == null || shut(c)) return o;
        if (kind == KeyRules.PASS) {
            if (secure(c)) for (Pass p : passes) if (!p.code && a.ids.contains(p.id)) o.add(p);
        } else if (kind != KeyRules.NONE) {
            for (Phone p : phones) if (p.fixed && a.ids.contains(p.id)) o.add(p);
            for (Phone p : phones) if (!p.fixed && a.ids.contains(p.id)) o.add(p);
        }
        return o;
    }

    /** What a tap types: again only in the app it belongs to. */
    public String take(String id, String pkg) {
        App a = here(pkg);
        if (a == null || !a.ids.contains(id) || shut(c)) return null;
        for (Phone p : phones) if (p.id.equals(id)) return p.number;
        for (Pass p : passes) if (p.id.equals(id)) return value(p);
        return null;
    }

    public Phone phone(String number) {
        String n = KeyRules.same(number);
        for (Phone p : phones) if (KeyRules.same(p.number).equals(n)) return p;
        return null;
    }

    public void drop(String id) {
        phones.removeIf(p -> p.id.equals(id));
        passes.removeIf(p -> p.id.equals(id));
        for (App a : apps) { a.ids.remove(id); forget(a, id); }
    }

    public void fix(Phone p, boolean on) { for (Phone x : phones) if (x == p) x.fixed = on; else if (on) x.fixed = false; }

    // ------------------------------------------------------------------ the fingerprint choice: one yes, one field
    private static String granted, grantedPkg;
    private static long grantedAt;
    public static synchronized void grant(String id, String pkg) { granted = id; grantedPkg = pkg; grantedAt = SystemClock.uptimeMillis(); }
    public static synchronized boolean hasGrant(String pkg) { return granted != null && pkg != null && pkg.equals(grantedPkg) && SystemClock.uptimeMillis() - grantedAt < 30_000; }
    public static synchronized String granted(String pkg) {
        String id = granted;
        boolean ok = id != null && pkg != null && pkg.equals(grantedPkg) && SystemClock.uptimeMillis() - grantedAt < 30_000;
        granted = grantedPkg = null;
        return ok ? id : null;
    }

    // ------------------------------------------------------------------ the phone and its apps
    /** The phone has a screen lock (without one no password is kept or offered). */
    public static boolean secure(Context c) { KeyguardManager k = c.getSystemService(KeyguardManager.class); return k != null && k.isDeviceSecure(); }
    private static boolean shut(Context c) { KeyguardManager k = c.getSystemService(KeyguardManager.class); return k == null || k.isKeyguardLocked(); }

    public static String cert(Context c, String pkg) {
        try {
            PackageInfo p = c.getPackageManager().getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES);
            Signature[] s = p.signingInfo.getApkContentsSigners();
            return s == null || s.length == 0 ? null : b64(MessageDigest.getInstance("SHA-256").digest(s[0].toByteArray()));
        } catch (PackageManager.NameNotFoundException | GeneralSecurityException | RuntimeException e) { return null; }
    }

    public static boolean signedBy(Context c, App a) {
        try { return !a.cert.isEmpty() && c.getPackageManager().hasSigningCertificate(a.pkg, Base64.decode(a.cert, Base64.NO_WRAP), PackageManager.CERT_INPUT_SHA256); }
        catch (RuntimeException e) { return false; }
    }

    /** A browser holds every site, the look-alikes too: numbers only, no passwords. */
    public static boolean browser(Context c, String pkg) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(pkg);
        try { return !c.getPackageManager().queryIntentActivities(i, PackageManager.MATCH_ALL).isEmpty(); } catch (RuntimeException e) { return true; }
    }

    private static String b64(byte[] b) { return Base64.encodeToString(b, Base64.NO_WRAP); }
}
