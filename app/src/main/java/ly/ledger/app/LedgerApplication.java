package ly.ledger.app;

import android.app.Application;
import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.Date;

public class LedgerApplication extends Application {
    private static final String CRASH_FILE = "last_crash.txt";

    @Override public void onCreate() {
        super.onCreate();
        Notify.channels(this);
        Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try { saveCrash(this, e); CallAudio.end(this); } catch (Throwable ignored) { }   // never leave the phone in call mode
            if (prev != null) prev.uncaughtException(t, e); else android.os.Process.killProcess(android.os.Process.myPid());
        });
    }

    public static File crashFile(Context c) { return new File(c.getFilesDir(), CRASH_FILE); }

    public static void saveCrash(Context c, Throwable t) {
        if (t == null) return;
        StringWriter w = new StringWriter(); t.printStackTrace(new PrintWriter(w));
        try (FileOutputStream o = c.openFileOutput(CRASH_FILE, Context.MODE_PRIVATE)) {
            o.write(("وقت الخطأ: " + new Date() + "\n\n" + w).getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) { }
    }
}
