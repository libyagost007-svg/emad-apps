package ly.emad.subat;

import android.content.Context;
import android.content.pm.PackageManager;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;

import rikka.shizuku.Shizuku;

/**
 * تشغيل أوامر بصلاحية النظام (shell).
 * المحرك الداخلي (ADB المدمج) أولًا، وتطبيق Shizuku الخارجي بديلًا إن كان مثبّتًا ومشغّلًا.
 */
final class Shell {
    private Shell() { }

    interface Lines { boolean line(String s); }

    static final int REQ = 7;

    // ───── Shizuku (اختياري) ─────
    static boolean shizukuRunning() {
        try { return Shizuku.pingBinder(); } catch (Throwable t) { return false; }
    }

    static boolean shizukuGranted() {
        try {
            return shizukuRunning() && !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) { return false; }
    }

    static void askShizuku() {
        try { if (shizukuRunning() && !Shizuku.shouldShowRequestPermissionRationale()) Shizuku.requestPermission(REQ); }
        catch (Throwable ignored) { }
    }

    // ───── الحالة العامة ─────
    /** سريع وبدون شبكة: يصلح للواجهة. */
    static boolean ready() { return Adb.live || shizukuGranted(); }

    static String engineName() {
        if (Adb.live) return "المحرك الداخلي";
        if (shizukuGranted()) return "Shizuku";
        return null;
    }

    /** يجهّز الاتصال (قد يستغرق ثواني): لا يُستدعى من الواجهة الرئيسية. */
    static boolean ensure(Context c) {
        if (Adb.ensure(c)) return true;
        for (int i = 0; i < 6 && !shizukuGranted(); i++) {
            if (!shizukuRunning() && i > 1) break;
            try { Thread.sleep(250); } catch (InterruptedException e) { break; }
        }
        return shizukuGranted();
    }

    static String run(Context c, String cmd) throws Exception {
        if (Adb.live) {
            try { return Adb.exec(c, cmd); } catch (Exception e) { if (!shizukuGranted()) throw e; }
        }
        if (shizukuGranted()) {
            Process p = shizukuStart(cmd);
            String out = read(p.getInputStream());
            String err = read(p.getErrorStream());
            p.waitFor();
            p.destroy();
            return err.isEmpty() ? out : out + "\n" + err;
        }
        throw new IllegalStateException("المحرك غير متصل");
    }

    static void stream(Context c, String cmd, Lines sink) throws Exception {
        stream(c, cmd, sink, 20000);
    }

    static void stream(Context c, String cmd, Lines sink, long timeoutMs) throws Exception {
        if (Adb.live) {
            try { Adb.stream(c, cmd, sink, timeoutMs); return; } catch (Exception e) { if (!shizukuGranted()) throw e; }
        }
        if (!shizukuGranted()) throw new IllegalStateException("المحرك غير متصل");
        Process p = shizukuStart(cmd);
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String l;
            while ((l = r.readLine()) != null) if (!sink.line(l)) break;
        } finally {
            p.destroy();
        }
    }

    private static Process shizukuStart(String cmd) throws Exception {
        Method m = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
        m.setAccessible(true);
        return (Process) m.invoke(null, new String[]{"sh", "-c", cmd}, null, null);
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
