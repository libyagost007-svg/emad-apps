package ly.ledger.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Iterator;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * The signed-in user, kept so the app can answer a call, stop the ringing when the caller hangs up,
 * send a chat reply from the notification and back up to Drive while the app is closed.
 * The refresh token is encrypted with a key that never leaves the phone's keystore.
 * Every request goes to Firebase with the user's own sign-in, so the same Firebase rules apply as in the app.
 */
public final class Session {
    private static final String PREFS = "ledger_session";
    private static final String KEY_ALIAS = "ledger_session_key";
    private static String idToken; private static long idTokenExp;
    static java.util.function.UnaryOperator<String> testUrl;   // only the test build sets this

    private Session() {}

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    public static synchronized void save(Context c, JSONObject s) {
        try {
            JSONObject rec = s.optJSONObject("record");
            SharedPreferences p = prefs(c);
            boolean sameUser = s.optString("uid").equals(p.getString("uid", ""));
            SharedPreferences.Editor e = p.edit();
            if (rec != null) e.putString("rec", encrypt(rec.toString())); else if (!sameUser) e.remove("rec");
            // 2.1.4: the number is remembered with every sign-in, so later only the password is asked
            String mail = rec == null ? "" : rec.optString("email", "");
            if (!mail.isEmpty() && !mail.equalsIgnoreCase(String.valueOf(decrypt(p.getString("lu", null))))) { e.putString("lu", encrypt(mail)).remove("lp").remove("ld"); dropPin(e); }
            e.putString("rt", encrypt(s.getString("refreshToken")))
                .putString("uid", s.optString("uid"))
                .putString("apiKey", s.optString("apiKey"))
                .putString("projectId", s.optString("projectId"))
                .putBoolean("admin", s.optBoolean("admin"))
                .putString("name", s.optString("name"))
                .commit();                                        // on disk before anything can close the app
            idToken = null;
        } catch (Exception e) { LedgerApplication.saveCrash(c, e); }
    }

    /** The logout button: the sign-in and the open password go. The number stays, and with a 4-digit code also the password locked under that code. */
    public static synchronized void clear(Context c) {
        SharedPreferences p = prefs(c); SharedPreferences.Editor e = p.edit().clear();
        for (String k : new String[]{"lu", "ps", "pv", "pw"}) if (p.contains(k)) e.putString(k, p.getString(k, null));
        if (p.contains("lu") && p.contains("ld")) e.putBoolean("ld", p.getBoolean("ld", true));
        if (p.contains("pv")) e.putInt("pf", p.getInt("pf", 0));
        if (p.getBoolean("pb", false)) e.putBoolean("pb", true);
        e.commit(); idToken = null; pinKey = null;
    }
    public static synchronized void clearAll(Context c) { prefs(c).edit().clear().commit(); idToken = null; pinKey = null; }

    /** For the password screen: the remembered number, whether a password is kept, and whether it is six digits (null when not known). */
    public static synchronized JSONObject lockInfo(Context c) {
        JSONObject o = new JSONObject(); SharedPreferences p = prefs(c);
        try {
            String u = decrypt(p.getString("lu", null));
            o.put("number", u == null ? "" : u).put("hasPass", p.contains("lp"));
            if (p.contains("ld")) o.put("digits", p.getBoolean("ld", true));
            o.put("pinSet", p.contains("pv")).put("pin", p.contains("pv") && (hasLogin(c) || p.contains("pw"))).put("pinBlocked", p.getBoolean("pb", false));
        } catch (Exception ignored) { }
        return o;
    }
    public static synchronized boolean checkPassword(Context c, String typed) {
        String kept = decrypt(prefs(c).getString("lp", null));
        return kept != null && typed != null && java.security.MessageDigest.isEqual(kept.getBytes(StandardCharsets.UTF_8), typed.getBytes(StandardCharsets.UTF_8));
    }

    // 2.1.3: the phone's own copy of the sign-in, so the page can sign in again by itself when its storage or Firebase loses it.
    // Phone number, password and Firebase record are encrypted with the keystore key; the logout button erases the password and the sign-in, the number stays.
    public static synchronized void saveLogin(Context c, String user, String pass) {
        try {
            SharedPreferences p = prefs(c); SharedPreferences.Editor e = p.edit();
            if (!user.equalsIgnoreCase(String.valueOf(decrypt(p.getString("lu", null))))) dropPin(e);   // the code belongs to one account
            else if (p.contains("pv")) { if (pinKey != null) e.putString("pw", wrap(pinKey, user, pass)); else if (!checkPassword(c, pass)) e.remove("pw"); }
            e.putString("lu", encrypt(user)).putString("lp", encrypt(pass)).putBoolean("ld", pass.matches("\\d{6}")).commit();
        } catch (Exception e) { LedgerApplication.saveCrash(c, e); }
    }

    // ---------- 2.1.5: the 4-digit code of this phone ----------
    // The account keeps its full password at Google; the code never leaves this phone and opens nothing anywhere else.
    // ps: salt. pv: proof of the code, made with a keystore key that cannot be copied out, so the stored file alone cannot be used to try codes.
    // pw: the password, locked under the code and the keystore together: after signing out nobody can read it without the four digits.
    // pf: wrong tries, written before each check, so closing the app does not give a try back. At 5 the code and the locked password are erased.
    static final int PIN_TRIES = 5;
    private static final String PIN_ALIAS = "ledger_pin_key";
    private static byte[] pinKey;                                 // while the app is open after the right code: a changed password is locked again under it

    private static SharedPreferences.Editor dropPin(SharedPreferences.Editor e) { pinKey = null; return e.remove("ps").remove("pv").remove("pw").remove("pf").remove("pb"); }

    private static byte[] mac(String what, String salt, String pin) throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
        if (!ks.containsAlias(PIN_ALIAS)) {
            KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore");
            g.init(new KeyGenParameterSpec.Builder(PIN_ALIAS, KeyProperties.PURPOSE_SIGN).build()); g.generateKey();
        }
        javax.crypto.Mac m = javax.crypto.Mac.getInstance("HmacSHA256"); m.init(ks.getKey(PIN_ALIAS, null));
        return m.doFinal((what + "|" + salt + "|" + pin).getBytes(StandardCharsets.UTF_8));
    }
    private static String wrap(byte[] k, String user, String pass) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, new javax.crypto.spec.SecretKeySpec(k, "AES"));
        byte[] ct = c.doFinal(new JSONObject().put("user", user).put("pass", pass).toString().getBytes(StandardCharsets.UTF_8));
        return encrypt(Base64.encodeToString(c.getIV(), Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP));
    }
    private static JSONObject unwrap(byte[] k, String stored) {
        try {
            String[] p = decrypt(stored).split(":"); Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new javax.crypto.spec.SecretKeySpec(k, "AES"), new GCMParameterSpec(128, Base64.decode(p[0], Base64.NO_WRAP)));
            return new JSONObject(new String(c.doFinal(Base64.decode(p[1], Base64.NO_WRAP)), StandardCharsets.UTF_8));
        } catch (Exception e) { return null; }
    }

    public static synchronized boolean setPin(Context c, String pin) {
        if (pin == null || !pin.matches("\\d{4}")) return false;
        try {
            byte[] r = new byte[16]; new java.security.SecureRandom().nextBytes(r); String salt = Base64.encodeToString(r, Base64.NO_WRAP);
            SharedPreferences p = prefs(c); byte[] k = mac("open", salt, pin);
            SharedPreferences.Editor e = dropPin(p.edit()).putString("ps", salt).putString("pv", Base64.encodeToString(mac("check", salt, pin), Base64.NO_WRAP));
            String u = decrypt(p.getString("lu", null)), pw = decrypt(p.getString("lp", null));
            if (u != null && pw != null) e.putString("pw", wrap(k, u, pw));
            boolean ok = e.commit(); if (ok) pinKey = k; return ok;
        } catch (Exception e) { LedgerApplication.saveCrash(c, e); return false; }
    }

    /** ok: right code. left: tries still allowed. user/pass: only for the right code, to sign in again after a sign-out. */
    public static synchronized JSONObject pinUnlock(Context c, String pin) {
        JSONObject o = new JSONObject(); SharedPreferences p = prefs(c);
        try {
            String salt = p.getString("ps", null), kept = p.getString("pv", null); int used = p.getInt("pf", 0);
            if (salt == null || kept == null) return o.put("ok", false).put("left", 0);
            if (!p.edit().putInt("pf", used + 1).commit()) return o.put("ok", false).put("left", Math.max(0, PIN_TRIES - used));
            boolean ok = used < PIN_TRIES && pin != null && java.security.MessageDigest.isEqual(Base64.decode(kept, Base64.NO_WRAP), mac("check", salt, pin));
            if (ok) {
                pinKey = mac("open", salt, pin); SharedPreferences.Editor e = p.edit().putInt("pf", 0);
                String u = decrypt(p.getString("lu", null)), pw = decrypt(p.getString("lp", null));
                if (pw == null) { JSONObject w = p.contains("pw") ? unwrap(pinKey, p.getString("pw", null)) : null; if (w != null) o.put("user", w.getString("user")).put("pass", w.getString("pass")); }
                else if (u != null && !p.contains("pw")) e.putString("pw", wrap(pinKey, u, pw));
                e.commit(); return o.put("ok", true).put("left", PIN_TRIES);
            }
            int left = Math.max(0, PIN_TRIES - used - 1);
            if (left == 0) dropPin(p.edit()).putBoolean("pb", true).commit();
            return o.put("ok", false).put("left", left);
        } catch (Exception e) { LedgerApplication.saveCrash(c, e); try { return o.put("ok", false).put("left", 1).put("error", true); } catch (Exception x) { return o; } }
    }

    public static boolean hasLogin(Context c) { SharedPreferences p = prefs(c); return p.contains("rt") || p.contains("lp"); }
    public static synchronized String login(Context c) {
        JSONObject o = new JSONObject();
        try {
            SharedPreferences p = prefs(c);
            String rt = decrypt(p.getString("rt", null)), rec = decrypt(p.getString("rec", null)), u = decrypt(p.getString("lu", null)), pw = decrypt(p.getString("lp", null));
            if (rt != null) o.put("refreshToken", rt).put("uid", p.getString("uid", "")).put("admin", p.getBoolean("admin", false));
            if (rec != null) o.put("record", new JSONObject(rec));
            if (u != null && pw != null) o.put("user", u).put("pass", pw);
        } catch (Exception ignored) { }
        return o.toString();
    }
    public static synchronized void forgetPassword(Context c) { prefs(c).edit().remove("lp").remove("pw").commit(); }
    /** Google says this sign-in is over: only the number stays. */
    public static synchronized void forgetLogin(Context c) { prefs(c).edit().remove("lp").remove("pw").remove("rt").remove("rec").commit(); idToken = null; }
    public static boolean has(Context c) { return prefs(c).contains("rt"); }
    public static String uid(Context c) { return prefs(c).getString("uid", ""); }
    public static boolean admin(Context c) { return prefs(c).getBoolean("admin", false); }
    public static String name(Context c) { return prefs(c).getString("name", ""); }

    static synchronized String token(Context c) throws Exception {
        if (idToken != null && System.currentTimeMillis() < idTokenExp - 60_000) return idToken;
        SharedPreferences p = prefs(c);
        String rt = decrypt(p.getString("rt", null));
        if (rt == null) throw new IllegalStateException("no session");
        String body = "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(rt, "UTF-8");
        JSONObject r = new JSONObject(http("POST", "https://securetoken.googleapis.com/v1/token?key=" + p.getString("apiKey", ""),
                "application/x-www-form-urlencoded", body, null));
        idToken = r.getString("id_token");
        idTokenExp = System.currentTimeMillis() + Long.parseLong(r.optString("expires_in", "3600")) * 1000L;
        String newRt = r.optString("refresh_token", rt);
        if (!newRt.equals(rt)) p.edit().putString("rt", encrypt(newRt)).apply();
        return idToken;
    }

    static String docUrl(Context c, String path) {
        return "https://firestore.googleapis.com/v1/projects/" + prefs(c).getString("projectId", "") + "/databases/(default)/documents/" + path;
    }

    /** Reads a Firestore document as plain JSON (null when it does not exist). */
    public static JSONObject get(Context c, String path) throws Exception { return get(c, path, 10000); }
    public static JSONObject get(Context c, String path, int timeoutMs) throws Exception {
        String raw = http("GET", docUrl(c, path), null, null, token(c), timeoutMs);
        if (raw == null) return null;
        JSONObject d = new JSONObject(raw);
        return fromFields(d.optJSONObject("fields"));
    }

    /** Lists a collection as plain JSON objects, each with its document id under "id". */
    /** All accounts for the backup. The receipts are kept beside them under names that start with "~", and stay out of it. */
    public static JSONArray accounts(Context c) throws Exception {
        JSONArray out = new JSONArray(); String base = docUrl(c, ""), after = null; final int page = 100;
        base = base.substring(0, base.length() - 1);                                             // …/documents
        String ref = base.substring(base.indexOf("projects/")) + "/accounts/";
        while (true) {
            JSONObject q = new JSONObject().put("from", new JSONArray().put(new JSONObject().put("collectionId", "accounts")))
                    .put("orderBy", new JSONArray().put(new JSONObject().put("field", new JSONObject().put("fieldPath", "__name__"))))
                    .put("endAt", cursor(ref + "~", true)).put("limit", page);
            if (after != null) q.put("startAt", cursor(ref + after, false));
            JSONArray r = new JSONArray(http("POST", base + ":runQuery", "application/json", new JSONObject().put("structuredQuery", q).toString(), token(c), 30000));
            int n = 0;
            for (int i = 0; i < r.length(); i++) {
                JSONObject d = r.getJSONObject(i).optJSONObject("document"); if (d == null) continue;
                String name = d.getString("name"); after = name.substring(name.lastIndexOf('/') + 1); n++;
                out.put(fromFields(d.optJSONObject("fields")).put("id", after));
            }
            if (n < page) return out;
        }
    }
    private static JSONObject cursor(String ref, boolean before) throws Exception {
        return new JSONObject().put("before", before).put("values", new JSONArray().put(new JSONObject().put("referenceValue", ref)));
    }

    /** Updates only the given fields of a document. */
    public static void patch(Context c, String path, JSONObject values) throws Exception {
        StringBuilder mask = new StringBuilder();
        for (Iterator<String> it = values.keys(); it.hasNext(); ) mask.append(mask.length() == 0 ? "?" : "&").append("updateMask.fieldPaths=").append(it.next());
        http("PATCH", docUrl(c, path) + mask + "&currentDocument.exists=true", "application/json", new JSONObject().put("fields", toFields(values)).toString(), token(c));
    }

    /** The phone's push address changed while the app is closed: same record the page writes, and the server is told. */
    static void registerPushToken(Context c, String token) throws Exception {
        if (!token.matches("[\\w:.\\-]+")) return;
        JSONObject entry = new JSONObject().put("updated", System.currentTimeMillis()).put("device", "android");
        http("PATCH", docUrl(c, "fcmTokens/" + uid(c)) + "?updateMask.fieldPaths=" + URLEncoder.encode("tokens.`" + token + "`", "UTF-8") + "&updateMask.fieldPaths=updated", "application/json",
                new JSONObject().put("fields", toFields(new JSONObject().put("updated", System.currentTimeMillis()).put("tokens", new JSONObject().put(token, entry)))).toString(), token(c));
        http("POST", MainActivity.NOTIFY_URL, "application/json", new JSONObject().put("type", "registerToken").put("token", token).put("idToken", token(c)).toString(), null);
    }

    /** Adds a new document with an automatic id. */
    public static void add(Context c, String collection, JSONObject values) throws Exception {
        http("POST", docUrl(c, collection), "application/json", new JSONObject().put("fields", toFields(values)).toString(), token(c));
    }

    static String http(String method, String url, String type, String body, String bearer) throws Exception { return http(method, url, type, body, bearer, 10000); }
    static String http(String method, String url, String type, String body, String bearer, int timeoutMs) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(testUrl == null ? url : testUrl.apply(url)).openConnection();
        h.setConnectTimeout(Math.min(8000, timeoutMs)); h.setReadTimeout(timeoutMs);
        if ("PATCH".equals(method)) { h.setRequestMethod("POST"); h.setRequestProperty("X-HTTP-Method-Override", "PATCH"); }
        else h.setRequestMethod(method);
        if (bearer != null) h.setRequestProperty("Authorization", "Bearer " + bearer);
        if (body != null) {
            h.setDoOutput(true); h.setRequestProperty("Content-Type", type);
            try (OutputStream o = h.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
        }
        int code = h.getResponseCode();
        if (code == 404 && "GET".equals(method)) return null;
        InputStream in = code < 400 ? h.getInputStream() : h.getErrorStream();
        String s = read(in);
        if (code >= 400) throw new IllegalStateException("HTTP " + code + " " + s);
        return s;
    }

    static String read(InputStream in) throws Exception {
        if (in == null) return "";
        ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        in.close();
        return b.toString("UTF-8");
    }

    // ---------- Firestore REST values <-> plain JSON ----------
    public static JSONObject fromFields(JSONObject f) throws Exception {
        JSONObject o = new JSONObject();
        if (f == null) return o;
        for (Iterator<String> it = f.keys(); it.hasNext(); ) { String k = it.next(); o.put(k, fromValue(f.getJSONObject(k))); }
        return o;
    }

    static Object fromValue(JSONObject v) throws Exception {
        if (v.has("stringValue")) return v.getString("stringValue");
        if (v.has("integerValue")) return Long.parseLong(v.getString("integerValue"));
        if (v.has("doubleValue")) return v.getDouble("doubleValue");
        if (v.has("booleanValue")) return v.getBoolean("booleanValue");
        if (v.has("nullValue")) return JSONObject.NULL;
        if (v.has("timestampValue")) return v.getString("timestampValue");
        if (v.has("mapValue")) return fromFields(v.getJSONObject("mapValue").optJSONObject("fields"));
        if (v.has("arrayValue")) {
            JSONArray a = new JSONArray(); JSONArray vals = v.getJSONObject("arrayValue").optJSONArray("values");
            if (vals != null) for (int i = 0; i < vals.length(); i++) a.put(fromValue(vals.getJSONObject(i)));
            return a;
        }
        return JSONObject.NULL;
    }

    public static JSONObject toFields(JSONObject o) throws Exception {
        JSONObject f = new JSONObject();
        for (Iterator<String> it = o.keys(); it.hasNext(); ) { String k = it.next(); f.put(k, toValue(o.get(k))); }
        return f;
    }

    static JSONObject toValue(Object x) throws Exception {
        JSONObject v = new JSONObject();
        if (x == null || x == JSONObject.NULL) v.put("nullValue", JSONObject.NULL);
        else if (x instanceof Boolean) v.put("booleanValue", x);
        else if (x instanceof Integer || x instanceof Long) v.put("integerValue", String.valueOf(x));
        else if (x instanceof Number) v.put("doubleValue", ((Number) x).doubleValue());
        else if (x instanceof JSONObject) v.put("mapValue", new JSONObject().put("fields", toFields((JSONObject) x)));
        else if (x instanceof JSONArray) {
            JSONArray a = (JSONArray) x, vals = new JSONArray();
            for (int i = 0; i < a.length(); i++) vals.put(toValue(a.get(i)));
            v.put("arrayValue", new JSONObject().put("values", vals));
        } else v.put("stringValue", String.valueOf(x));
        return v;
    }

    // ---------- keystore encryption ----------
    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
        if (ks.containsAlias(KEY_ALIAS)) return ((KeyStore.SecretKeyEntry) ks.getEntry(KEY_ALIAS, null)).getSecretKey();
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return g.generateKey();
    }

    static String encrypt(String plain) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key());
        byte[] iv = c.getIV(), ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
        return Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP);
    }

    static String decrypt(String stored) {
        if (stored == null) return null;
        try {
            String[] p = stored.split(":");
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(p[0], Base64.NO_WRAP)));
            return new String(c.doFinal(Base64.decode(p[1], Base64.NO_WRAP)), StandardCharsets.UTF_8);
        } catch (Exception e) { return null; }
    }
}
