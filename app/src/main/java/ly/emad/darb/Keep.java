package ly.emad.darb;

import android.content.Context;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;

/** What the app remembers, on the disk at once. The web page's own memory is written some seconds late, and Android may close the app before that. */
final class Keep {
    private static Keep one; private final File dir; private final ConcurrentHashMap<String, String> m = new ConcurrentHashMap<>(); private final ExecutorService disk = Executors.newSingleThreadExecutor();
    static synchronized Keep get(Context c) { return one == null ? one = new Keep(c.getApplicationContext()) : one; }
    private Keep(Context c) {
        dir = new File(c.getFilesDir(), "keep"); dir.mkdirs(); File[] l = dir.listFiles();
        if (l != null) for (File f : l) { if (f.getName().endsWith("~")) { f.delete(); continue; } try (DataInputStream i = new DataInputStream(new FileInputStream(f))) { byte[] b = new byte[(int) f.length()]; i.readFully(b); m.put(f.getName(), new String(b, StandardCharsets.UTF_8)); } catch (IOException ignored) { } }
    }
    String read(String k) { return m.get(k); }
    void write(String k, String v) {
        if (!k.matches("[a-z.]{1,40}")) return; if (v == null ? m.remove(k) == null : v.equals(m.put(k, v))) return;
        if (v != null && v.length() > 20000) disk.execute(() -> save(k)); else save(k);   // small things are in the phone's hands before the page goes on; the slow part, down to the chip, follows
    }
    private synchronized void save(String k) {
        String w = m.get(k); File f = new File(dir, k), t = new File(dir, k + "~"); if (w == null) { f.delete(); return; }
        try { FileOutputStream o = new FileOutputStream(t); try { o.write(w.getBytes(StandardCharsets.UTF_8)); } catch (IOException e) { o.close(); t.delete(); return; } t.renameTo(f); disk.execute(() -> { try { o.getFD().sync(); } catch (IOException ignored) { } try { o.close(); } catch (IOException ignored) { } }); } catch (IOException ignored) { }
    }
}
