package ly.emad.midad.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import ly.emad.midad.core.Prefs;

/** {@link Saver.Store} on the real settings file (core/Prefs "midad3") and filesDir/profiles.json. */
final class AndroidStore implements Saver.Store {
    private final Context c;

    AndroidStore(Context c) { this.c = c.getApplicationContext(); }

    @Override public Map<String, Object> readPrefs() {
        Map<String, Object> m = new HashMap<>();
        Map<String, ?> all = Prefs.get(c).getAll();
        for (String k : Keys.ALL.keySet()) {
            Object v = Keys.coerce(k, all.get(k));
            if (v != null) m.put(k, v);
        }
        return m;
    }

    @Override public void writePrefs(Map<String, Object> all) {
        SharedPreferences.Editor e = Prefs.get(c).edit();
        for (String k : Keys.ALL.keySet()) Prefs.putRaw(e, k, Keys.coerce(k, all.get(k)));
        e.commit();
    }

    private File file() { return new File(c.getFilesDir(), Profiles.FILE); }

    @Override public String readProfiles() {
        File f = file();
        if (!f.isFile()) return null;
        try (FileInputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return new String(bo.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    @Override public void writeProfiles(String json) {
        File f = file(), tmp = new File(c.getFilesDir(), Profiles.FILE + ".tmp");
        try {
            try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(json.getBytes(StandardCharsets.UTF_8)); o.getFD().sync(); }
            if (!tmp.renameTo(f)) {
                try (FileOutputStream o = new FileOutputStream(f)) { o.write(json.getBytes(StandardCharsets.UTF_8)); }
                tmp.delete();
            }
        } catch (Exception ignored) { }
    }
}
