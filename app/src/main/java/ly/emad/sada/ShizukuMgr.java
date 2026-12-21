package ly.emad.sada;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.IBinder;

import rikka.shizuku.Shizuku;

/** يدير اتصال Shizuku وربط خدمة التسجيل بصلاحيات shell. */
public class ShizukuMgr {

    private static ShizukuMgr INSTANCE;
    private final Context ctx;
    private IShizukuRecorder service;
    private boolean binding;

    private ShizukuMgr(Context c) { this.ctx = c.getApplicationContext(); }

    public static synchronized ShizukuMgr get(Context c) {
        if (INSTANCE == null) INSTANCE = new ShizukuMgr(c);
        return INSTANCE;
    }

    public boolean shizukuRunning() {
        try { return Shizuku.pingBinder(); } catch (Throwable t) { return false; }
    }

    public boolean hasPermission() {
        try {
            if (!Shizuku.pingBinder()) return false;
            if (Shizuku.isPreV11()) return false;
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) { return false; }
    }

    public void requestPermission(int code) {
        try { Shizuku.requestPermission(code); } catch (Throwable ignore) {}
    }

    public boolean ready() { return service != null; }

    private final ServiceConnection conn = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            service = IShizukuRecorder.Stub.asInterface(binder);
            binding = false;
            Diag.log(ctx, "Shizuku", "تم ربط خدمة التسجيل");
        }
        @Override public void onServiceDisconnected(ComponentName name) {
            service = null;
            Diag.log(ctx, "Shizuku", "انقطع ربط الخدمة");
        }
    };

    public void bind() {
        if (service != null || binding) return;
        if (!hasPermission()) return;
        binding = true;
        try {
            Shizuku.UserServiceArgs args = new Shizuku.UserServiceArgs(
                    new ComponentName(ctx.getPackageName(), ShizukuRecorderService.class.getName()))
                    .daemon(false)
                    .processNameSuffix("rec")
                    .debuggable(false)
                    .version(1);
            Shizuku.bindUserService(args, conn);
        } catch (Throwable t) {
            binding = false;
            Diag.log(ctx, "Shizuku", "فشل الربط: " + t);
        }
    }

    public boolean start(String path) {
        if (service == null) { bind(); return false; }
        try {
            service.start(path, 44100);
            Diag.log(ctx, "Shizuku", "بدأ التسجيل عبر shell");
            return true;
        } catch (Throwable t) {
            Diag.log(ctx, "Shizuku", "فشل البدء: " + t);
            return false;
        }
    }

    public int stopAndReport() {
        if (service == null) return -1;
        try {
            service.stop();
            int pk = service.peak();
            String err = service.lastError();
            Diag.log(ctx, "Shizuku", "انتهى: أعلى_صوت=" + pk + (err != null && !err.isEmpty() ? (" خطأ=" + err) : ""));
            return pk;
        } catch (Throwable t) {
            Diag.log(ctx, "Shizuku", "فشل الإيقاف: " + t);
            return -1;
        }
    }

    public boolean isRecording() {
        try { return service != null && service.isRecording(); } catch (Throwable t) { return false; }
    }
}
