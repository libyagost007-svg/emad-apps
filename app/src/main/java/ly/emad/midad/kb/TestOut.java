package ly.emad.midad.kb;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.Base64;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/** Writes keys.tsv / state.tsv (the dock: dock_keys.tsv / dock_state.tsv) in getExternalFilesDir(null) ~50 ms after every
 *  visible change, off the main thread, and logs each as «MidadTest <kind> <seq> <base64>». */
final class TestOut {
    interface Source {
        /** Builds both files' content on the main thread: out[0] = keys.tsv, out[1] = state.tsv. */
        String[] build();
    }

    static final int CHUNK = 3000;
    private static HandlerThread thread;
    private static Handler io;

    private final Context ctx;
    private final boolean live;
    private final Source src;
    private final Handler main = new Handler(Looper.getMainLooper());
    private int seq;
    private boolean stopped;
    private final Runnable task = this::writeNow;

    TestOut(Context ctx, boolean live, Source src) {
        this.ctx = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        this.live = live;
        this.src = src;
        synchronized (TestOut.class) {
            if (thread == null) {
                thread = new HandlerThread("midad-testout");
                thread.start();
                io = new Handler(thread.getLooper());
            }
        }
    }

    void schedule() {
        if (stopped || !ly.emad.midad.core.TestMode.on(ctx)) return;
        main.removeCallbacks(task);
        main.postDelayed(task, 50);
    }

    void stop() { stopped = true; main.removeCallbacks(task); }

    private void writeNow() {
        if (stopped) return;
        String[] c;
        try { c = src.build(); } catch (Throwable t) { Log.w("MidadTest", "build failed", t); return; }
        if (c == null) return;
        final int s = ++seq;
        final String keys = c[0], state = c[1];
        final String pre = live ? "dock_" : "";
        io.post(() -> {
            write(pre + "keys.tsv", keys, pre + "keys", s);
            write(pre + "state.tsv", state, pre + "state", s);
        });
    }

    private void write(String name, String content, String kind, int s) {
        byte[] b = content.getBytes(StandardCharsets.UTF_8);
        try {
            File dir = ctx.getExternalFilesDir(null);
            if (dir != null) {
                if (!dir.exists()) dir.mkdirs();
                File tmp = new File(dir, name + ".tmp");
                try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(b); }
                File f = new File(dir, name);
                if (!tmp.renameTo(f)) {
                    try (FileOutputStream o = new FileOutputStream(f)) { o.write(b); }
                    tmp.delete();
                }
            }
        } catch (Throwable ignored) { }
        try {
            String enc = Base64.encodeToString(b, Base64.NO_WRAP);
            if (enc.length() <= CHUNK) Log.i("MidadTest", kind + " " + s + " " + enc);
            else {
                // logcat cuts lines near 4 KB: long content goes in parts «<kind> <seq>.<i>/<n> <base64 part>»
                int n = (enc.length() + CHUNK - 1) / CHUNK;
                for (int i = 0; i < n; i++)
                    Log.i("MidadTest", kind + " " + s + "." + (i + 1) + "/" + n + " "
                            + enc.substring(i * CHUNK, Math.min(enc.length(), (i + 1) * CHUNK)));
            }
        } catch (Throwable ignored) { }
    }
}
