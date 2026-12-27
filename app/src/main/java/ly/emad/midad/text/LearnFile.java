package ly.emad.midad.text;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/** learn.json on disk (pure Java): written whole to a temp file, synced, then renamed over the old one, so a crash never leaves
 *  a half-written file. */
final class LearnFile {
    private LearnFile() { }

    static void write(File f, String json) throws IOException { write(f, json.getBytes(StandardCharsets.UTF_8)); }

    static synchronized void write(File f, byte[] data) throws IOException {
        File dir = f.getParentFile();
        if (dir != null && !dir.exists()) dir.mkdirs();
        File tmp = new File(dir, f.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(data);
            out.flush();
            out.getFD().sync();
        }
        if (!tmp.renameTo(f)) {
            // some file systems refuse to rename over an existing file
            if (!f.delete() || !tmp.renameTo(f)) throw new IOException("rename " + tmp);
        }
    }

    /** The file's text, or null when there is none (a leftover temp file from a crash is ignored). */
    static String read(File f) throws IOException {
        byte[] b = bytes(f);
        return b == null ? null : new String(b, StandardCharsets.UTF_8);
    }

    static synchronized byte[] bytes(File f) throws IOException {
        if (!f.isFile()) return null;
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return b.toByteArray();
        }
    }
}
