package ly.emad.subat;

import android.content.pm.PackageManager;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;

import rikka.shizuku.Shizuku;

/** تشغيل أوامر بصلاحية النظام (shell) عبر Shizuku. */
final class Shell {
    private Shell() { }

    interface Lines { boolean line(String s); }

    static final int REQ = 7;

    static boolean running() {
        try { return Shizuku.pingBinder(); } catch (Throwable t) { return false; }
    }

    static boolean granted() {
        try {
            return running() && !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) { return false; }
    }

    static void ask() {
        try { if (running() && !Shizuku.shouldShowRequestPermissionRationale()) Shizuku.requestPermission(REQ); }
        catch (Throwable ignored) { }
    }

    private static Process start(String cmd) throws Exception {
        Method m = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
        m.setAccessible(true);
        return (Process) m.invoke(null, new String[]{"sh", "-c", cmd}, null, null);
    }

    /** يشغّل الأمر وينتظر انتهاءه. يرجع المخرجات (stdout ثم stderr). */
    static String run(String cmd) throws Exception {
        Process p = start(cmd);
        String out = read(p.getInputStream());
        String err = read(p.getErrorStream());
        p.waitFor();
        p.destroy();
        return err.isEmpty() ? out : out + "\n" + err;
    }

    /** يقرأ المخرجات سطرًا سطرًا ويتوقف حين يطلب المستهلك ذلك. */
    static void stream(String cmd, Lines sink) throws Exception {
        Process p = start(cmd);
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String l;
            while ((l = r.readLine()) != null) if (!sink.line(l)) break;
        } finally {
            p.destroy();
        }
    }

    private static String read(InputStream in) throws Exception {
        StringBuilder b = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String l;
            while ((l = r.readLine()) != null) b.append(l).append('\n');
        }
        return b.toString().trim();
    }
}
