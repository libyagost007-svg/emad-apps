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
            if (!mail.isEmpty() && !mail.equalsIgnoreCase(String.valueOf(decrypt(p.getString("lu", null))))) e.putString("lu", encrypt(mail)).remove("lp").remove("ld");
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

    /** The logout button: everything goes except the number (he asked to type only the password next time). */
    public static synchronized void clear(Context c) {
        SharedPreferences p = prefs(c); String number = p.getString("lu", null); boolean known = p.contains("ld"), digits = p.getBoolean("ld", true);
        SharedPreferences.Editor e = p.edit().clear();
        if (number != null) { e.putString("lu", number); if (known) e.putBoolean("ld", digits); }
        e.commit(); idToken = null;
    }
    public static synchronized void clearAll(Context c) { prefs(c).edit().clear().commit(); idToken = null; }

    /** For the password screen: the remembered number, whether a password is kept, and whether it is six digits (null when not known). */
    public static synchronized JSONObject lockInfo(Context c) {
        JSONObject o = new JSONObject(); SharedPreferences p = prefs(c);
        try {
            String u = decrypt(p.getString("lu", null));
            o.put("number", u == null ? "" : u).put("hasPass", p.contains("lp"));
            if (p.contains("ld")) o.put("digits", p.getBoolean("ld", true));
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
        try { prefs(c).edit().putString("lu", encrypt(user)).putString("lp", encrypt(pass)).putBoolean("ld", pass.matches("\\d{6}")).commit(); }
        catch (Exception e) { LedgerApplication.saveCrash(c, e); }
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
    public static synchronized void forgetPassword(Context c) { prefs(c).edit().remove("lp").commit(); }
    /** Google says this sign-in is over: only the number stays. */
    public static synchronized void forgetLogin(Context c) { prefs(c).edit().remove("lp").remove("rt").remove("rec").commit(); idToken = null; }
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
    public static JSONArray list(Context c, String collection) throws Exception {
        JSONArray out = new JSONArray(); String page = null;
        do {
            String u = docUrl(c, collection) + "?pageSize=300" + (page != null ? "&pageToken=" + URLEncoder.encode(page, "UTF-8") : "");
            JSONObject r = new JSONObject(http("GET", u, null, null, token(c)));
            JSONArray docs = r.optJSONArray("documents");
            if (docs != null) for (int i = 0; i < docs.length(); i++) {
                JSONObject d = docs.getJSONObject(i); JSONObject o = fromFields(d.optJSONObject("fields"));
                String n = d.getString("name"); o.put("id", n.substring(n.lastIndexOf('/') + 1)); out.put(o);
            }
            page = r.optString("nextPageToken", null); if (page != null && page.isEmpty()) page = null;
        } while (page != null);
        return out;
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
