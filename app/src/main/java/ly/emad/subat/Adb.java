package ly.emad.subat;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.provider.Settings;

import java.io.IOException;
import java.io.InputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;

import io.github.muntashirakon.adb.AdbStream;

/**
 * المحرك الداخلي (بديل Shizuku المدمج): عميل ADB داخل سُبات يتصل بـ«تصحيح الأخطاء اللاسلكي»
 * في الجوال نفسه فيحصل على صلاحية shell بدون روت وبدون تطبيق خارجي.
 * الإقران مرة واحدة، وبعدها يعيد الاتصال وحده، ويشغّل التصحيح اللاسلكي بنفسه بعد إعادة التشغيل.
 */
final class Adb {
    private Adb() { }

    /** آخر حالة معروفة للاتصال (لا تتطلب شبكة لقراءتها). */
    static volatile boolean live;

    static boolean paired(Context c) { return Engine.prefs(c).getBoolean("adb_paired", false); }

    static boolean canAutoEnable(Context c) {
        return c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED;
    }

    private static String host(String fallback) {
        List<String> ips = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> ifs = NetworkInterface.getNetworkInterfaces();
            while (ifs != null && ifs.hasMoreElements()) {
                Enumeration<InetAddress> a = ifs.nextElement().getInetAddresses();
                while (a.hasMoreElements()) {
                    InetAddress x = a.nextElement();
                    if (!x.isLoopbackAddress() && x instanceof Inet4Address) ips.add(x.getHostAddress());
                }
            }
        } catch (Throwable ignored) { }
        String ip = Cmds.lanIp(ips);
        if (ip != null) return ip;
        return fallback != null ? fallback : "127.0.0.1";
    }

    /** يقرن مع نافذة «إقران الجهاز برمز إقران» المفتوحة الآن. */
    static synchronized String pair(Context c, String code) {
        String k = Cmds.pairCode(code);
        if (k == null) return "اكتب رمز الإقران المكوّن من ستة أرقام";
        Mdns.Result r = Mdns.discover(c, Mdns.PAIRING, 12);
        if (r == null) return "لم أجد نافذة الإقران. أبقِ «إقران الجهاز برمز إقران» مفتوحة ثم أرسل الرمز";
        try {
            boolean ok = AdbMgr.get(c).pair(host(r.host), r.port, k);
            if (!ok) return "الرمز غير صحيح أو انتهت صلاحيته. افتح نافذة إقران جديدة";
        } catch (Throwable t) {
            return "فشل الإقران: " + t.getMessage();
        }
        Engine.prefs(c).edit().putBoolean("adb_paired", true).apply();
        return null;
    }

    /** يتصل إن لم يكن متصلًا. يرجع true إذا صارت صلاحية shell متاحة. */
    static synchronized boolean ensure(Context c) {
        if (live && probe(c)) { setup(c); return true; }
        if (!paired(c)) return false;
        if (canAutoEnable(c)) {
            try {
                if (Settings.Global.getInt(c.getContentResolver(), "adb_wifi_enabled", 0) != 1) {
                    Settings.Global.putInt(c.getContentResolver(), "adb_wifi_enabled", 1);
                    Thread.sleep(1500);
                }
            } catch (Throwable ignored) { }
        }
        Mdns.Result r = Mdns.discover(c, Mdns.CONNECT, 10);
        if (r == null) { live = false; return false; }
        try {
            AdbMgr.get(c).connect(host(r.host), r.port);
        } catch (Throwable t) { live = false; return false; }
        if (!probe(c)) return false;
        setup(c);
        return true;
    }

    private static volatile boolean setupDone;

    /**
     * مرة في كل تشغيل: صلاحيات يمنحها سُبات لنفسه عبر المحرك —
     * تشغيل التصحيح اللاسلكي تلقائيًا، معرفة التطبيق الظاهر (للفتح المؤقت)،
     * الإشعارات، والاستثناء من تحسين البطارية حتى تعمل المراقبة والشاشة مطفأة.
     */
    static void setup(Context c) {
        if (setupDone) return;
        String p = c.getPackageName();
        try {
            exec(c, "pm grant " + p + " android.permission.WRITE_SECURE_SETTINGS"
                    + "; appops set " + p + " GET_USAGE_STATS allow"
                    + "; pm grant " + p + " android.permission.POST_NOTIFICATIONS"
                    + "; dumpsys deviceidle whitelist +" + p);
            setupDone = true;
        } catch (Throwable ignored) { }
    }

    private static boolean probe(Context c) {
        try {
            live = Cmds.isShell(exec(c, "id"));
        } catch (Throwable t) { live = false; }
        return live;
    }

    static String exec(Context c, String cmd) throws Exception {
        StringBuilder b = new StringBuilder();
        stream(c, cmd, l -> { b.append(l).append('\n'); return true; });
        return b.toString().trim();
    }

    /** يشغّل الأمر بصلاحية shell ويمرّر المخرجات سطرًا سطرًا (مهلة افتراضية ٢٠ ثانية). */
    static void stream(Context c, String cmd, Shell.Lines sink) throws Exception {
        stream(c, cmd, sink, 20000);
    }

    /**
     * يقرأ كل المخرجات حتى نهايتها حتى لو اكتفى المستهلك، لأن قطع القناة والجوال ما زال يرسل
     * يعلّق مكتبة ADB. ومراقب يغلق القناة إن تجاوز الأمر المهلة، فلا يعلق شيء للأبد.
     */
    static void stream(Context c, String cmd, Shell.Lines sink, long timeoutMs) throws Exception {
        final AdbStream s;
        try {
            s = AdbMgr.get(c).openStream("exec:" + cmd);
        } catch (Throwable t) {
            live = false;
            throw t instanceof Exception ? (Exception) t : new Exception(t);
        }
        final java.util.concurrent.atomic.AtomicBoolean done = new java.util.concurrent.atomic.AtomicBoolean(false);
        final java.util.concurrent.atomic.AtomicBoolean timedOut = new java.util.concurrent.atomic.AtomicBoolean(false);
        Thread dog = new Thread(() -> {
            try { Thread.sleep(timeoutMs); } catch (InterruptedException e) { return; }
            if (!done.get()) {
                timedOut.set(true);
                try { s.close(); } catch (Throwable ignored) { }
            }
        });
        dog.setDaemon(true);
        dog.start();
        boolean go = true;
        java.io.ByteArrayOutputStream pending = new java.io.ByteArrayOutputStream();
        try (InputStream in = s.openInputStream()) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                if (!go) continue; // نستمر في التفريغ دون معالجة
                for (int i = 0; i < n && go; i++) {
                    if (buf[i] == '\n') {
                        go = sink.line(pending.toString("UTF-8"));
                        pending.reset();
                    } else pending.write(buf[i]);
                }
            }
        } catch (IOException eof) {
            // libadb يغلق القناة عند نهاية الأمر بدل إرجاع -1: نهاية طبيعية
        } finally {
            done.set(true);
            dog.interrupt();
            try { s.close(); } catch (Throwable ignored) { }
        }
        if (go && pending.size() > 0) sink.line(pending.toString("UTF-8"));
        if (timedOut.get()) throw new java.util.concurrent.TimeoutException("انتهت مهلة الأمر (" + (timeoutMs / 1000) + " ث)");
        live = true;
    }
}
