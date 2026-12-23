package ly.emad.midad.app;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Base64;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/** Writes the key editor's test files (editor.tsv, editor_state.tsv) in getExternalFilesDir(null), off the main thread, with an
 *  atomic rename; each write is also logged as «MidadTest editor|editor_state <seq> <base64>» like kb.TestOut. */
final class EditorOut {
    private EditorOut() { }

    private static Handler io;
    private static int seq;

    private static synchronized Handler io() {
        if (io == null) {
            HandlerThread t = new HandlerThread("midad-editor-out");
            t.start();
            io = new Handler(t.getLooper());
        }
        return io;
    }

    static void write(Context ctx, String editor, String state) {
        if (!ly.emad.midad.core.TestMode.on(ctx)) return;
        final Context c = ctx.getApplicationContext();
        final int s = ++seq;
        io().post(() -> {
            put(c, "editor.tsv", editor, "editor", s);
            put(c, "editor_state.tsv", state, "editor_state", s);
        });
    }

    private static void put(Context c, String name, String content, String kind, int s) {
        byte[] b = content.getBytes(StandardCharsets.UTF_8);
        try {
            File dir = c.getExternalFilesDir(null);
            if (dir != null) {
                if (!dir.exists()) dir.mkdirs();
                File tmp = new File(dir, name + ".tmp"), f = new File(dir, name);
                try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(b); }
                if (!tmp.renameTo(f)) {
                    try (FileOutputStream o = new FileOutputStream(f)) { o.write(b); }
                    tmp.delete();
                }
            }
        } catch (Throwable ignored) { }
        try {
            String enc = Base64.encodeToString(b, Base64.NO_WRAP);
            int chunk = 3000;
            if (enc.length() <= chunk) Log.i("MidadTest", kind + " " + s + " " + enc);
            else {
                int n = (enc.length() + chunk - 1) / chunk;
                for (int i = 0; i < n; i++)
                    Log.i("MidadTest", kind + " " + s + "." + (i + 1) + "/" + n + " " + enc.substring(i * chunk, Math.min(enc.length(), (i + 1) * chunk)));
            }
        } catch (Throwable ignored) { }
    }
}
