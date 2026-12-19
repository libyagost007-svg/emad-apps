package ly.emad.rasaili;

import android.content.Context;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * النسخ الاحتياطي إلى ملف يختاره المستخدم (يمكن اختيار Google Drive من نافذة الحفظ)،
 * ثم يُحدَّث نفس الملف تلقائياً كل يوم.
 */
final class Backup {
    private Backup() { }

    static String json(Context c) throws Exception {
        JSONArray a = new JSONArray();
        for (Sms.Msg m : Sms.all(c, false)) {
            JSONObject o = new JSONObject();
            o.put("a", m.address); o.put("b", m.body); o.put("d", m.date); o.put("t", m.type); o.put("s", m.sub);
            a.put(o);
        }
        JSONObject root = new JSONObject();
        root.put("app", "rasaili"); root.put("v", 1); root.put("at", System.currentTimeMillis()); root.put("messages", a);
        return root.toString();
    }

    static int write(Context c, Uri uri) throws Exception {
        String s = json(c);
        try (OutputStream os = c.getContentResolver().openOutputStream(uri, "wt")) {
            if (os == null) throw new Exception("no stream");
            os.write(s.getBytes(StandardCharsets.UTF_8));
        }
        Prefs.get(c).edit().putLong("backup_at", System.currentTimeMillis()).apply();
        return new JSONObject(s).getJSONArray("messages").length();
    }

    static void auto(Context c) {
        String u = Prefs.get(c).getString("backup_uri", null);
        if (u == null) return;
        try { write(c, Uri.parse(u)); } catch (Exception ignored) { }
    }

    /** استرجاع: يضيف فقط الرسائل غير الموجودة. يرجع عدد المضاف. */
    static int restore(Context c, Uri uri) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (InputStream is = c.getContentResolver().openInputStream(uri);
             BufferedReader r = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
        }
        JSONArray a = new JSONObject(sb.toString()).getJSONArray("messages");
        int added = 0;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            String addr = o.optString("a"), body = o.optString("b");
            long d = o.optLong("d");
            if (Sms.exists(c, addr, d, body)) continue;
            Sms.restore(c, addr, body, d, o.optInt("t", 1), o.optInt("s", -1));
            added++;
        }
        return added;
    }
}
