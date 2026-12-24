package ly.ledger.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import org.json.JSONObject;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/** Nightly copy of all accounts to the file the manager picked on Google Drive. Runs only on Wi-Fi while charging. */
public class BackupWorker extends Worker {
    static final String PREFS = "ledger_drive", NAME = "drive-backup";

    public BackupWorker(@NonNull Context c, @NonNull WorkerParameters p) { super(c, p); }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    public static void schedule(Context c, boolean on) {
        WorkManager wm = WorkManager.getInstance(c);
        if (!on) { wm.cancelUniqueWork(NAME); return; }
        Constraints k = new Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresCharging(true).build();
        wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP,
                new PeriodicWorkRequest.Builder(BackupWorker.class, 24, TimeUnit.HOURS).setConstraints(k).build());
    }

    /** Writes the given backup text to the picked Drive file. Returns an error message or null. */
    public static String write(Context c, String text) {
        String u = prefs(c).getString("uri", null);
        if (u == null) return "لم تختر ملفًا على درايف";
        try (OutputStream o = c.getContentResolver().openOutputStream(Uri.parse(u), "wt")) {
            if (o == null) throw new IllegalStateException("no stream");
            o.write(text.getBytes(StandardCharsets.UTF_8));
            prefs(c).edit().putLong("lastOk", System.currentTimeMillis()).putString("lastError", "").apply();
            return null;
        } catch (SecurityException e) {
            prefs(c).edit().putString("lastError", "lost").apply();
            return "لم يعد درايف يسمح باستخدام الملف، اختره من جديد";
        } catch (Exception e) {
            String msg = String.valueOf(e.getMessage()).toLowerCase().contains("space") ? "مساحة درايف ممتلئة" : "تعذّر الحفظ على درايف";
            prefs(c).edit().putString("lastError", msg).apply();
            return msg;
        }
    }

    @NonNull @Override public Result doWork() {
        Context c = getApplicationContext();
        if (prefs(c).getString("uri", null) == null) return Result.success();
        try {
            if (!Session.has(c) || !Session.admin(c)) return Result.success();
            JSONObject all = new JSONObject().put("accounts", Session.list(c, "accounts")).put("backupAt", System.currentTimeMillis());
            String err = write(c, "LEDGER1:" + all);
            warnIfStale(c);
            return err == null ? Result.success() : Result.retry();
        } catch (Exception e) {
            warnIfStale(c);
            return Result.retry();
        }
    }

    /** One reminder a day when no backup has worked for 3 days. */
    static void warnIfStale(Context c) {
        SharedPreferences p = prefs(c);
        long last = p.getLong("lastOk", 0), warned = p.getLong("warned", 0), now = System.currentTimeMillis();
        if (last > 0 && now - last > 3 * 86_400_000L && now - warned > 86_400_000L) {
            p.edit().putLong("warned", now).apply();
            Notify.simple(c, Notify.CH_GENERAL, "النسخة على درايف متأخرة", "آخر نسخة ناجحة كانت قبل أكثر من 3 أيام. افتح النسخ الاحتياطي لمعرفة السبب.");
        }
    }
}
