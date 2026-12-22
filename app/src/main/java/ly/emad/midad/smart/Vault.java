package ly.emad.midad.smart;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.security.keystore.KeyPermanentlyInvalidatedException;
import android.security.keystore.UserNotAuthenticatedException;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import javax.crypto.AEADBadTagException;
import javax.crypto.SecretKey;

import ly.emad.midad.core.Prefs;

/** Passwords vault: items encrypted with AES-256-GCM under a Keystore key that needs the fingerprint or screen lock.
 *  File files/vault.bin; never in backup or sync; plain items live only in memory for a few minutes after unlocking. */
public final class Vault {
    private Vault() { }

    public static final int ACCOUNT = 0, CARD = 1, IBAN = 2, ID = 3, ADDRESS = 4, TEXT = 5;
    public static final String[] KINDS = {"حساب وكلمة مرور", "بطاقة دفع", "آيبان أو رقم حساب", "رقم هوية أو جواز", "عنوان", "نص آخر"};
    public static final String[] ICONS = {"key", "bank", "bank", "user", "home", "text"};

    public static final class Item {
        public String id = UUID.randomUUID().toString(), title = "", user = "", secret = "", extra = "";
        public int kind;
        public final List<String> apps = new ArrayList<>();
        public int used;
        public long last;

        JSONObject json() throws Exception {
            JSONObject o = new JSONObject();
            o.put("id", id).put("kind", kind).put("title", title).put("user", user).put("secret", secret).put("extra", extra).put("used", used).put("last", last);
            JSONArray a = new JSONArray();
            for (String s : apps) a.put(s);
            o.put("apps", a);
            return o;
        }

        static Item from(JSONObject o) {
            Item i = new Item();
            i.id = o.optString("id", i.id);
            i.kind = o.optInt("kind");
            i.title = o.optString("title");
            i.user = o.optString("user");
            i.secret = o.optString("secret");
            i.extra = o.optString("extra");
            i.used = o.optInt("used");
            i.last = o.optLong("last");
            JSONArray a = o.optJSONArray("apps");
            if (a != null) for (int k = 0; k < a.length(); k++) i.apps.add(a.optString(k));
            return i;
        }

        /** Short line under the title, never the secret itself. */
        public String subtitle() {
            switch (kind) {
                case ACCOUNT: return user.isEmpty() ? "••••••••" : user;
                case CARD: return "•••• " + last4(secret) + (extra.isEmpty() ? "" : "  ·  " + extra);
                case IBAN: return "•••• " + last4(secret);
                case ID: return "•••• " + last4(secret);
                default: return secret.length() > 32 ? secret.substring(0, 32).replace('\n', ' ') + "…" : secret.replace('\n', ' ');
            }
        }
    }

    static String last4(String s) {
        String d = s.replaceAll("\\s", "");
        return d.length() <= 4 ? d : d.substring(d.length() - 4);
    }

    private static List<Item> items;
    private static long until;
    private static final List<Runnable> waiting = new ArrayList<>(), cancels = new ArrayList<>();

    public static File file(Context c) { return new File(c.getFilesDir(), "vault.bin"); }

    public static boolean deviceSecure(Context c) {
        KeyguardManager km = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        return km != null && km.isDeviceSecure();
    }

    public static boolean unlocked() { return items != null && System.currentTimeMillis() < until; }
    public static void lock() { items = null; until = 0; }
    public static List<Item> items() { return items == null ? new ArrayList<>() : items; }

    public interface Launcher { void launch(Intent i); }

    /** Runs then once the vault is open; shows the fingerprint / screen-lock check when needed. */
    public static void unlock(Context c, Launcher launcher, Runnable then) { unlock(c, launcher, then, null); }

    public static void unlock(Context c, Launcher launcher, Runnable then, Runnable onCancel) {
        if (unlocked()) { then.run(); return; }
        waiting.add(then);
        if (onCancel != null) cancels.add(onCancel);
        Intent i = new Intent(c, VaultUnlockActivity.class);
        if (launcher != null) launcher.launch(i);
        else c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    static void opened() {
        List<Runnable> l = new ArrayList<>(waiting);
        waiting.clear();
        cancels.clear();
        for (Runnable r : l) r.run();
    }

    static void cancelled() {
        List<Runnable> l = new ArrayList<>(cancels);
        waiting.clear();
        cancels.clear();
        for (Runnable r : l) r.run();
    }

    /** Decrypts the vault (call right after a successful check). Returns null or an Arabic error. */
    public static String load(Context c) {
        File f = file(c);
        try {
            if (!f.exists()) {
                KeyBox.key(KeyBox.VAULT, true);
                items = new ArrayList<>();
            } else {
                SecretKey k = KeyBox.key(KeyBox.VAULT, true);
                JSONArray a = new JSONArray(new String(KeyBox.open(k, KeyBox.read(f)), StandardCharsets.UTF_8));
                List<Item> l = new ArrayList<>();
                for (int i = 0; i < a.length(); i++) l.add(Item.from(a.getJSONObject(i)));
                items = l;
            }
            until = System.currentTimeMillis() + (KeyBox.VAULT_SECONDS - 10) * 1000L;
            return null;
        } catch (UserNotAuthenticatedException e) {
            return "انتهت مهلة التحقق، حاول مجدداً";
        } catch (KeyPermanentlyInvalidatedException | AEADBadTagException e) {
            unreadable(c);
            return null;
        } catch (Exception e) {
            if (e.getCause() instanceof KeyPermanentlyInvalidatedException) { unreadable(c); return null; }
            if (f.exists() && e instanceof org.json.JSONException) { unreadable(c); return null; }
            return "تعذّر فتح كلمات المرور";
        }
    }

    /** The saved vault can't be opened any more (screen lock removed, or damaged file): keep it aside and start a new one. */
    static void unreadable(Context c) {
        File f = file(c);
        f.renameTo(new File(c.getFilesDir(), "vault.bin.unreadable"));
        KeyBox.deleteKey(KeyBox.VAULT);
        Prefs.put(c, "vault_notice", true);
        try { KeyBox.key(KeyBox.VAULT, true); } catch (Exception ignored) { }
        items = new ArrayList<>();
        until = System.currentTimeMillis() + (KeyBox.VAULT_SECONDS - 10) * 1000L;
    }

    /** Encrypts and writes the vault. False when the check expired (unlock again). */
    public static boolean save(Context c) {
        if (items == null) return false;
        try {
            JSONArray a = new JSONArray();
            for (Item i : items) a.put(i.json());
            KeyBox.atomic(file(c), KeyBox.seal(KeyBox.key(KeyBox.VAULT, true), a.toString().getBytes(StandardCharsets.UTF_8)));
            return true;
        } catch (Exception e) { return false; }
    }

    public static void put(Item it) {
        if (items == null) return;
        for (int i = 0; i < items.size(); i++) if (items.get(i).id.equals(it.id)) { items.set(i, it); return; }
        items.add(it);
    }

    public static void remove(Item it) { if (items != null) items.remove(it); }

    public static void used(Context c, Item it, String pkg) {
        it.used++;
        it.last = System.currentTimeMillis();
        if (pkg != null && !pkg.isEmpty() && !it.apps.contains(pkg)) it.apps.add(pkg);
        save(c);
    }

    // ---------------------------------------------------------------- helpers
    public static String generate(int len) {
        String lower = "abcdefghijkmnopqrstuvwxyz", upper = "ABCDEFGHJKLMNPQRSTUVWXYZ", digits = "23456789", sym = "!@#$%&*?-_+=";
        String all = lower + upper + digits + sym;
        SecureRandom r = new SecureRandom();
        char[] out = new char[len];
        String[] sets = {lower, upper, digits, sym};
        for (int i = 0; i < len; i++) { String s = i < 4 ? sets[i] : all; out[i] = s.charAt(r.nextInt(s.length())); }
        for (int i = len - 1; i > 0; i--) { int j = r.nextInt(i + 1); char t = out[i]; out[i] = out[j]; out[j] = t; }
        return new String(out);
    }

    public static boolean luhn(String number) {
        String d = number.replaceAll("[\\s-]", "");
        if (!d.matches("\\d{12,19}")) return false;
        int sum = 0;
        boolean dbl = false;
        for (int i = d.length() - 1; i >= 0; i--) {
            int n = d.charAt(i) - '0';
            if (dbl) { n *= 2; if (n > 9) n -= 9; }
            sum += n;
            dbl = !dbl;
        }
        return sum % 10 == 0;
    }

    public static boolean expiryOk(String e) { return e.matches("(0[1-9]|1[0-2])/\\d{2}"); }

    // ---------------------------------------------------------------- CSV import
    static List<List<String>> csv(String text) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean q = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (q) {
                if (ch == '"') { if (i + 1 < text.length() && text.charAt(i + 1) == '"') { cell.append('"'); i++; } else q = false; }
                else cell.append(ch);
            } else if (ch == '"') q = true;
            else if (ch == ',') { row.add(cell.toString()); cell.setLength(0); }
            else if (ch == '\n' || ch == '\r') {
                if (ch == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                row.add(cell.toString()); cell.setLength(0);
                if (!(row.size() == 1 && row.get(0).isEmpty())) rows.add(row);
                row = new ArrayList<>();
            } else cell.append(ch);
        }
        if (cell.length() > 0 || !row.isEmpty()) { row.add(cell.toString()); rows.add(row); }
        return rows;
    }

    static int col(List<String> head, String... names) {
        for (String n : names) for (int i = 0; i < head.size(); i++) if (head.get(i).trim().toLowerCase(Locale.ROOT).replace("\ufeff", "").equals(n)) return i;
        return -1;
    }

    static String at(List<String> r, int i) { return i >= 0 && i < r.size() ? r.get(i).trim() : ""; }

    /** Imports a password CSV (Chrome/Google, Bitwarden, 1Password, LastPass, Firefox). Returns count, or -1 when no password column. */
    public static int importCsv(String text) {
        if (items == null) return 0;
        List<List<String>> rows = csv(text);
        if (rows.isEmpty()) return -1;
        List<String> h = rows.get(0);
        int pw = col(h, "password", "login_password", "pass", "كلمة المرور");
        if (pw < 0) return -1;
        int name = col(h, "name", "title", "الاسم"), url = col(h, "url", "login_uri", "website", "origin", "hostname"),
                user = col(h, "username", "login_username", "user", "email", "login", "اسم المستخدم"), note = col(h, "note", "notes", "extra");
        int n = 0;
        for (int r = 1; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            String p = at(row, pw);
            if (p.isEmpty()) continue;
            Item it = new Item();
            it.kind = ACCOUNT;
            it.user = at(row, user);
            it.secret = p;
            String u = at(row, url);
            it.title = at(row, name);
            if (it.title.isEmpty()) it.title = host(u);
            if (it.title.isEmpty()) it.title = it.user;
            it.extra = !u.isEmpty() ? u : at(row, note);
            boolean dup = false;
            for (Item x : items) if (x.kind == ACCOUNT && x.title.equals(it.title) && x.user.equals(it.user) && x.secret.equals(it.secret)) { dup = true; break; }
            if (dup) continue;
            items.add(it);
            n++;
        }
        return n;
    }

    /** Samsung Pass export (.spass): base64 text; bytes 0-19 salt, 20-35 IV, the rest AES-256-CBC under a PBKDF2-HMAC-SHA256
     *  key (70,000 rounds) of the file's password. Inside: tables split by «next_table» lines; the logins table has a header
     *  row of ';'-separated (possibly base64) column names with password_value, then one ';'-separated base64 row per login.
     *  Adds the logins that are not already in the vault and returns how many; throws with an Arabic message. */
    public static int importSamsungPass(String fileText, char[] password) throws Exception {
        if (items == null) return 0;
        byte[] all;
        try { all = android.util.Base64.decode(fileText.trim(), android.util.Base64.DEFAULT); } catch (Exception e) { all = null; }
        if (all == null || all.length <= 36) throw new Exception("هذا ليس ملف Samsung Pass");
        String plain;
        try {
            byte[] salt = java.util.Arrays.copyOfRange(all, 0, 20), iv = java.util.Arrays.copyOfRange(all, 20, 36);
            javax.crypto.SecretKeyFactory f = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            byte[] key = f.generateSecret(new javax.crypto.spec.PBEKeySpec(password, salt, 70000, 256)).getEncoded();
            javax.crypto.Cipher ci = javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding");
            ci.init(javax.crypto.Cipher.DECRYPT_MODE, new javax.crypto.spec.SecretKeySpec(key, "AES"), new javax.crypto.spec.IvParameterSpec(iv));
            plain = new String(ci.doFinal(all, 36, all.length - 36), java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) { throw new Exception("كلمة مرور الملف غير صحيحة"); }
        List<List<String>> tables = new ArrayList<>();
        tables.add(new ArrayList<>());
        for (String line : plain.split("\n")) {
            String l = line.replace("\r", "");
            if (l.trim().equals("next_table")) tables.add(new ArrayList<>());
            else if (!l.trim().isEmpty()) tables.get(tables.size() - 1).add(l);
        }
        int added = 0, found = 0;
        for (List<String> t : tables) {
            int start = -1;
            for (int i = 0; i < t.size(); i++) if (t.get(i).indexOf(';') >= 0) { start = i; break; }
            if (start < 0 || t.size() - start < 2) continue;
            List<String> head = new ArrayList<>();
            for (String h : t.get(start).split(";", -1)) head.add(h.trim());
            if (!head.contains("password_value")) { List<String> dec = new ArrayList<>(); for (String h : head) dec.add(b64(h)); head = dec; }
            int pw = head.indexOf("password_value");
            if (pw < 0) continue;
            int user = head.indexOf("username_value"), url = head.indexOf("origin_url"), title = head.indexOf("title");
            for (int r = start + 1; r < t.size(); r++) {
                String[] cells = t.get(r).split(";", -1);
                String p = cell(cells, pw);
                if (p.isEmpty()) continue;
                found++;
                Item it = new Item();
                it.kind = ACCOUNT;
                it.secret = p;
                it.user = cell(cells, user).trim();
                String u = cell(cells, url).trim();
                it.title = cell(cells, title).trim();
                if (it.title.isEmpty()) it.title = host(u);
                if (it.title.isEmpty()) it.title = it.user.isEmpty() ? "حساب" : it.user;
                it.extra = u;
                boolean dup = false;
                for (Item x : items) if (x.kind == ACCOUNT && x.user.equals(it.user) && x.secret.equals(it.secret) && (x.title.equals(it.title) || x.extra.equals(it.extra))) { dup = true; break; }
                if (dup) continue;
                items.add(it);
                added++;
            }
        }
        if (found == 0) throw new Exception("لم يُعثر على حسابات في الملف");
        return added;
    }

    static String b64(String s) {
        try {
            String v = new String(android.util.Base64.decode(s.trim(), android.util.Base64.DEFAULT), java.nio.charset.StandardCharsets.UTF_8);
            return v.equals("&&&NULL&&&") ? "" : v;
        } catch (Exception e) { return s.equals("&&&NULL&&&") ? "" : s; }
    }

    static String cell(String[] cells, int i) { return i >= 0 && i < cells.length ? b64(cells[i]) : ""; }

    public static String host(String url) {
        if (url == null || url.isEmpty()) return "";
        try {
            String h = android.net.Uri.parse(url.contains("://") ? url : "https://" + url).getHost();
            if (h == null) return "";
            return h.startsWith("www.") ? h.substring(4) : h;
        } catch (Exception e) { return ""; }
    }

    /** Items that match an app package or a web domain, best first; then the rest of that kind. */
    public static List<Item> matching(String pkg, String domain, int... kinds) {
        List<Item> hit = new ArrayList<>(), rest = new ArrayList<>();
        String dom = domain == null ? null : domain.toLowerCase(Locale.ROOT).replaceFirst("^www\\.", "");
        for (Item i : items()) {
            boolean kindOk = false;
            for (int k : kinds) if (i.kind == k) kindOk = true;
            if (!kindOk) continue;
            boolean m = pkg != null && i.apps.contains(pkg);
            if (!m && dom != null && !dom.isEmpty()) {
                String ex = host(i.extra).toLowerCase(Locale.ROOT), t = i.title.toLowerCase(Locale.ROOT);
                m = !ex.isEmpty() && (dom.endsWith(ex) || ex.endsWith(dom)) || t.contains(dom.split("\\.")[0]);
            }
            if (!m && pkg != null) {
                String[] parts = pkg.split("\\.");
                String key = parts.length > 1 ? parts[1] : pkg;
                m = key.length() > 2 && i.title.toLowerCase(Locale.ROOT).contains(key);
            }
            (m ? hit : rest).add(i);
        }
        java.util.Comparator<Item> byUse = (a, b) -> Long.compare(b.last, a.last);
        hit.sort(byUse);
        rest.sort(byUse);
        hit.addAll(rest);
        return hit;
    }
}
