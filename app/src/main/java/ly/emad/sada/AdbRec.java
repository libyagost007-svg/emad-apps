package ly.emad.sada;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.muntashirakon.adb.AdbStream;

/**
 * تسجيل مكالمة الخط عبر جسر ADB داخل التطبيق (shell → VOICE_CALL لالتقاط الطرفين).
 *
 * درس مهم من الاختبار: بعض اتصالات libadb/سامسونج تجعل أول تيار فقط موثوقًا، لذا:
 *  - لا نفحص (probe) قبل الاستخدام حتى لا نستهلك التيار الأول.
 *  - تيار التسجيل هو أول عملية على الاتصال، مع إعادة محاولة واحدة (إغلاق + إعادة اتصال) عند الفشل.
 */
public class AdbRec {

    private static AdbStream stream;
    private static String outPath, stopFlag;
    private static volatile boolean connected;
    private static volatile boolean lastViaTcp;
    private static final int TCP_PORT = 5555;

    // ---------- اتصال ----------
    /** يتصل إن لم يكن متصلًا (بدون فحص يستهلك تيارًا). */
    public static synchronized boolean ensureConnected(Context ctx) {
        if (connected) return true;
        return reconnect(ctx);
    }

    /** يتجاهل الجلسة المخزّنة ويعيد الاتصال من الصفر (للجلسات العالقة رغم ظهور «متصل» في أندرويد). */
    public static synchronized boolean forceReconnect(Context ctx) {
        connected = false;
        return reconnect(ctx);
    }

    /** متصل حاليًا عبر الوضع الدائم (127.0.0.1) — أي يعمل بدون واي فاي. */
    public static boolean isViaTcp() { return connected && lastViaTcp; }
    /** متصل حاليًا عبر واي فاي (mDNS) وليس الوضع الدائم بعد. */
    public static boolean isViaWifi() { return connected && !lastViaTcp; }

    // ===== مسح loopback: اكتشاف بورت adbd على 127.0.0.1 بدون أي شبكة =====
    // الفكرة (من مشاريع adb-auto-enable / self-adb): بعد الريستارت، التصحيح اللاسلكي
    // بورته عشوائي ويُكتشف عادةً بـ mDNS (يحتاج واي فاي). لكن على بعض الأجهزة يستمع adbd
    // أيضًا على 127.0.0.1، فنكتشف البورت بمسح سريع للمنافذ المفتوحة محليًا — بدون واي فاي.

    /** يمسح نطاق بورتات على 127.0.0.1 ويعيد قائمة المفتوحة (تحقق TCP غير متزامن سريع). */
    private static List<Integer> scanOpenLoopbackPorts(int from, int to, int timeoutMs) {
        final ConcurrentLinkedQueue<Integer> open = new ConcurrentLinkedQueue<>();
        final AtomicInteger next = new AtomicInteger(from);
        final int workers = 256;
        final CountDownLatch done = new CountDownLatch(workers);
        for (int w = 0; w < workers; w++) {
            new Thread(() -> {
                int p;
                while ((p = next.getAndIncrement()) <= to) {
                    try (Socket s = new Socket()) {
                        s.connect(new InetSocketAddress("127.0.0.1", p), timeoutMs);
                        open.add(p);
                    } catch (Throwable ignore) {}
                }
                done.countDown();
            }).start();
        }
        try { done.await(); } catch (InterruptedException ignore) {}
        return new ArrayList<>(open);
    }

    /**
     * يحاول الاتصال بـ adbd عبر loopback دون واي فاي: يمسح البورتات المفتوحة ثم يجرّب
     * مصافحة ADB على كل واحدة حتى ينجح (uid=2000). يعيد true عند النجاح.
     */
    public static synchronized boolean connectViaLoopbackSweep(Context ctx) {
        try { AdbMgr.get(ctx).safeClose(); } catch (Throwable ignore) {}
        connected = false;
        // نطاق البورتات الديناميكية في أندرويد (ephemeral) — نبدأ بالأشيع ثم نوسّع.
        int[][] ranges = { {30000, 50000}, {50001, 60999}, {20000, 29999} };
        for (int[] rg : ranges) {
            List<Integer> openPorts = scanOpenLoopbackPorts(rg[0], rg[1], 60);
            Diag.log(ctx, "خط", "مسح loopback " + rg[0] + "-" + rg[1] + ": " + openPorts.size() + " منفذ مفتوح");
            for (int port : openPorts) {
                final int fp = port;
                final boolean[] ok = {false};
                runWithTimeout(() -> {
                    try { ok[0] = AdbMgr.get(ctx).connect("127.0.0.1", fp); } catch (Throwable ignore) {}
                }, 6000);
                if (ok[0]) {
                    // تأكيد: shell حقيقي؟
                    try {
                        AdbStream s = AdbMgr.get(ctx).openStream("shell:id");
                        StringBuilder sb = new StringBuilder();
                        try (InputStream in = s.openInputStream()) { byte[] b = new byte[256]; int n; while ((n = in.read(b)) > 0) sb.append(new String(b, 0, n)); } catch (java.io.IOException eof) {}
                        if (sb.toString().contains("uid=2000") || sb.toString().contains("uid=")) {
                            connected = true; lastViaTcp = false;
                            Diag.log(ctx, "خط", "✓ اتصال loopback بدون واي فاي على 127.0.0.1:" + fp + " (" + sb.toString().trim() + ")");
                            return true;
                        }
                    } catch (Throwable ignore) {}
                    try { AdbMgr.get(ctx).safeClose(); } catch (Throwable ignore) {}
                }
            }
        }
        Diag.log(ctx, "خط", "✗ لم أجد adbd على loopback — يحتاج واي فاي لحظةً لإعادة التفعيل");
        return false;
    }

    private static boolean reconnect(Context ctx) {
        try { AdbMgr.get(ctx).safeClose(); } catch (Throwable ignore) {}
        connected = false;
        // 1) الوضع الدائم: 127.0.0.1:5555 — يعمل بدون واي فاي (حتى إعادة التشغيل)
        if (new Store(ctx).tcpMode()) {
            try {
                if (AdbMgr.get(ctx).connect("127.0.0.1", TCP_PORT)) {
                    connected = true; lastViaTcp = true;
                    Diag.log(ctx, "خط", "اتصال عبر الوضع الدائم 127.0.0.1:" + TCP_PORT + " (بدون واي فاي)");
                    return true;
                }
            } catch (Throwable ignore) {}
            Diag.log(ctx, "خط", "الوضع الدائم غير متاح (ريستارت؟) — أحتاج واي فاي لإعادة التفعيل");
        }
        // 2) التصحيح اللاسلكي عبر mDNS (يحتاج واي فاي)
        try {
            Mdns.Result cr = Mdns.discover(ctx, Mdns.CONNECT, 12);
            if (cr != null) {
                String ch = wifiIp();
                if (ch == null && cr.host != null) ch = cr.host;
                if (ch == null) ch = "127.0.0.1";
                if (AdbMgr.get(ctx).connect(ch, cr.port)) {
                    connected = true; lastViaTcp = false;
                    Diag.log(ctx, "خط", "اتصال ADB على " + ch + ":" + cr.port);
                    return true;
                }
            } else if (AdbMgr.get(ctx).autoConnect(ctx, 8000)) {
                connected = true; lastViaTcp = false; Diag.log(ctx, "خط", "اتصال ADB عبر autoConnect"); return true;
            } else {
                Diag.log(ctx, "خط", "لم أجد خدمة اتصال ADB (التصحيح اللاسلكي مفعّل؟)");
            }
        } catch (Throwable t) {
            Diag.log(ctx, "خط", "فشل اتصال ADB: " + t);
        }
        return connected;
    }

    /**
     * يفعّل «الوضع الدائم»: يرسل tcpip:5555 فتعيد adbd الاستماع على كل الواجهات (منها 127.0.0.1)،
     * ثم يتصل على 127.0.0.1:5555. بعدها يعمل التسجيل بدون واي فاي حتى إعادة تشغيل الهاتف.
     * يحتاج اتصالًا قائمًا (عبر الواي فاي) أول مرة.
     */
    public static synchronized boolean enableTcpMode(Context ctx) {
        if (!ensureConnected(ctx)) { Diag.log(ctx, "خط", "الوضع الدائم: لا يوجد اتصال — فعّل التصحيح اللاسلكي أولًا"); return false; }
        // إن كنا أصلًا على الوضع الدائم (127.0.0.1:5555) فلا داعي لإعادة تشغيل adbd
        if (lastViaTcp && new Store(ctx).tcpMode()) { Diag.log(ctx, "خط", "الوضع الدائم مفعّل أصلًا"); return true; }
        try {
            // أرسل tcpip مع مهلة صارمة حتى لا يعلّق إن لم يستجب adbd
            final Context fctx = ctx;
            runWithTimeout(() -> {
                try {
                    AdbStream s = AdbMgr.get(fctx).openStream("tcpip:" + TCP_PORT);
                    try (InputStream in = s.openInputStream()) { byte[] b = new byte[256]; while (in.read(b) > 0) {} } catch (java.io.IOException eof) {}
                } catch (Throwable ignore) {}
            }, 4000);
            connected = false;
            try { AdbMgr.get(ctx).safeClose(); } catch (Throwable ignore) {}
            Thread.sleep(2800); // إعادة تشغيل adbd
            // جرّب الاتصال على 5555 مع مهلة (fail سريع إن لم يستمع)
            final boolean[] ok = {false};
            runWithTimeout(() -> {
                try { ok[0] = AdbMgr.get(fctx).connect("127.0.0.1", TCP_PORT); } catch (Throwable ignore) {}
            }, 5000);
            if (ok[0]) {
                connected = true; lastViaTcp = true;
                new Store(ctx).setTcpMode(true);
                Diag.log(ctx, "خط", "✓ فُعّل الوضع الدائم (127.0.0.1:" + TCP_PORT + ") — يعمل بدون واي فاي");
                return true;
            }
            Diag.log(ctx, "خط", "الوضع الدائم غير مدعوم على هذا الجهاز — سأبقى على التصحيح اللاسلكي");
        } catch (Throwable t) {
            Diag.log(ctx, "خط", "فشل تفعيل الوضع الدائم: " + t);
        }
        // استعد الاتصال العادي حتى لا يبقى مكسورًا
        new Store(ctx).setTcpMode(false);
        reconnect(ctx);
        return false;
    }

    /**
     * يفعّل «التشغيل التلقائي بعد الريستارت»: يمنح صدى صلاحية WRITE_SECURE_SETTINGS عبر shell
     * (تبقى بعد إعادة التشغيل)، فيستطيع صدى تشغيل التصحيح اللاسلكي بنفسه عند الإقلاع.
     */
    public static synchronized boolean grantAutoStart(Context ctx) {
        String pkg = ctx.getPackageName();
        String out = shellOut(ctx, "shell:pm grant " + pkg + " android.permission.WRITE_SECURE_SETTINGS");
        // تحقّق: جرّب كتابة إعداد آمن
        boolean ok = enableWirelessDebugging(ctx);
        if (ok) { new Store(ctx).setAutoStart(true); Diag.log(ctx, "خط", "✓ فُعّل التشغيل التلقائي (WRITE_SECURE_SETTINGS)"); }
        else Diag.log(ctx, "خط", "تعذّر منح WRITE_SECURE_SETTINGS: " + out);
        return ok;
    }

    /** يحاول تشغيل التصحيح اللاسلكي برمجيًا (يتطلب WRITE_SECURE_SETTINGS). قد تتجاهله سامسونج بصمت. */
    public static boolean enableWirelessDebugging(Context ctx) {
        try {
            android.content.ContentResolver cr = ctx.getContentResolver();
            android.provider.Settings.Global.putInt(cr, "adb_enabled", 1);
            android.provider.Settings.Global.putInt(cr, "adb_wifi_enabled", 1);
            return true;
        } catch (Throwable t) {
            Diag.log(ctx, "خط", "كتابة adb_wifi_enabled فشلت (لا صلاحية؟): " + t);
            return false;
        }
    }

    private static void runWithTimeout(Runnable r, long ms) {
        Thread t = new Thread(r);
        t.setDaemon(true);
        t.start();
        try { t.join(ms); } catch (InterruptedException ignore) {}
    }

    /** ينفّذ أمر shell ويعيد مخرجاته، بمهلة صارمة (لا يتعلّق) وإعادة اتصال طازجة عند الفشل/التعلّق. */
    public static synchronized String shellOut(Context ctx, String service) {
        return shellOut(ctx, service, 9000);
    }

    public static synchronized String shellOut(Context ctx, String service, int timeoutMs) {
        for (int attempt = 0; attempt < 2; attempt++) {
            if (!connected && !reconnect(ctx)) { if (attempt == 0) continue; return ""; }
            final StringBuilder sb = new StringBuilder();
            final boolean[] done = {false};
            final Context fctx = ctx;
            runWithTimeout(() -> {
                try {
                    AdbStream s = AdbMgr.get(fctx).openStream(service);
                    try (InputStream in = s.openInputStream()) {
                        byte[] b = new byte[1024]; int n;
                        while ((n = in.read(b)) > 0) sb.append(new String(b, 0, n));
                    } catch (java.io.IOException eof) {}
                    done[0] = true;
                } catch (Throwable ignore) {}
            }, timeoutMs);
            if (done[0]) return sb.toString();
            // تعلّق أو فشل: أغلق وأعد الاتصال طازجًا ليكون الأمر التالي أول تيار
            connected = false;
            try { AdbMgr.get(ctx).safeClose(); } catch (Throwable ignore) {}
            reconnect(ctx);
        }
        return "";
    }

    // ---------- تسجيل ----------
    /** مكالمة خط: VOICE_CALL المفرد — الأكثر موثوقية (dual كان يعطي ملفات فارغة/صامتة أحيانًا). */
    public static synchronized boolean start(Context ctx, String deviceOutPath) {
        return start(ctx, deviceOutPath, "4");
    }

    /** مكالمة تطبيق (واتساب…): مصدر VOICE_COMMUNICATION — يستبعد الرنين ويلتقط صوت المكالمة بوضوح. */
    public static synchronized boolean startApp(Context ctx, String deviceOutPath) {
        return start(ctx, deviceOutPath, "7");
    }

    // ===== الخادم الدائم (daemon) — يظل حيًّا كـ shell حتى بعد موت adbd/الواي فاي =====
    public static final String SADA_DIR = "/sdcard/Sada";
    public static final String CTRL_DIR = SADA_DIR + "/.ctrl";
    public static final String LINE_DIR = SADA_DIR + "/line";

    /** يرسل أمر تشغيل الخادم. يكتب السكربت عبر base64 (يتفادى الاقتباس) ويستخدم setsid أو nohup. */
    public static synchronized String launchDaemon(Context ctx) {
        String apk = ctx.getPackageCodePath();
        String script = "trap '' HUP\n"
                + "for cg in /sys/fs/cgroup/cgroup.procs /acct/cgroup.procs /dev/cpuctl/cgroup.procs /dev/cpuset/cgroup.procs ; do echo $$ > $cg 2>/dev/null && break ; done\n"
                + "exec </dev/null >" + CTRL_DIR + "/daemon.log 2>&1\n"
                + "CLASSPATH=" + apk + " exec app_process /system/bin ly.emad.sada.ShellRecorder daemon " + CTRL_DIR + " 4\n";
        String b64 = android.util.Base64.encodeToString(script.getBytes(), android.util.Base64.NO_WRAP);
        String sh = "/data/local/tmp/sada_d.sh";
        // ملاحظة: لا نستخدم pkill باسم الكلاس لأنه يطابق أمر الـshell نفسه فيقتله!
        // بدلًا: أنهِ النسخة القديمة عبر ملف pid، والسكربت يعيد توجيه إخراجه داخليًا.
        String cmd = "mkdir -p " + LINE_DIR + " " + CTRL_DIR + " ; "
                + "OLD=$(cat " + CTRL_DIR + "/pid 2>/dev/null) ; [ -n \"$OLD\" ] && kill $OLD 2>/dev/null ; "
                + "echo " + b64 + " | base64 -d > " + sh + " ; chmod 755 " + sh + " ; "
                + "rm -f " + CTRL_DIR + "/daemon.log ; "
                + "setsid sh " + sh + " >/dev/null 2>&1 </dev/null & echo launched";
        return shellOut(ctx, "exec:" + cmd, 9000);
    }

    /** ينشر البرنامج الـnative (من assets) إلى /data/local/tmp عبر /sdcard ويجعله تنفيذيًا. */
    private static boolean deployNativeLauncher(Context ctx) {
        try {
            // التطبيق يكتب البرنامج على /sdcard (يقدر)
            File sd = new File(CTRL_DIR, "sada_launcher");
            new File(CTRL_DIR).mkdirs();
            java.io.InputStream in = ctx.getAssets().open("sada_launcher");
            FileOutputStream fo = new FileOutputStream(sd);
            byte[] b = new byte[8192]; int n; while ((n = in.read(b)) > 0) fo.write(b, 0, n);
            fo.close(); in.close();
            // الـshell ينسخه إلى مجلده (قابل للتنفيذ، عكس /sdcard) ويعطيه صلاحية
            shellOut(ctx, "exec:cp " + CTRL_DIR + "/sada_launcher /data/local/tmp/sada_launcher ; chmod 755 /data/local/tmp/sada_launcher ; echo ok", 7000);
            return true;
        } catch (Throwable t) { Diag.log(ctx, "خط", "نشر البرنامج الـnative فشل: " + t); return false; }
    }

    /**
     * الحل النهائي (native): برنامج C يهرب لحظيًا من cgroup + setsid + يتجاهل SIGHUP ثم يشغّل app_process.
     * أسرع من سكربت shell فينجو من قتل جلسة ADB.
     */
    public static synchronized String startDaemonNative(Context ctx) {
        forceReconnect(ctx);
        String apk = ctx.getPackageCodePath();
        // أنهِ نسخة قديمة
        try {
            File pf = new File(CTRL_DIR, "pid");
            if (pf.exists()) { String old = new String(Io.readAll(new java.io.FileInputStream(pf))).trim();
                if (!old.isEmpty()) shellOut(ctx, "shell:kill " + old + " 2>/dev/null ; echo k", 5000); }
        } catch (Throwable ignore) {}
        try { new File(CTRL_DIR, "alive").delete(); new File(CTRL_DIR, "pid").delete(); } catch (Throwable ignore) {}
        if (!deployNativeLauncher(ctx)) return "فشل نشر البرنامج الـnative (صلاحية كل الملفات؟)";
        // شغّل البرنامج الـnative — يهرب من cgroup ويشغّل app_process ذرّيًّا
        shellOut(ctx, "exec:/data/local/tmp/sada_launcher '" + apk + "' '" + CTRL_DIR + "' ; echo go", 7000);
        // اختبار البقاء: النبضة تتقدّم بعد إغلاق التيار؟
        long beat1 = 0, beat2 = 0; String pidVal = null;
        for (int i = 0; i < 16; i++) {
            try { Thread.sleep(600); } catch (InterruptedException ignore) {}
            File a = new File(CTRL_DIR, "alive");
            if (a.exists()) { long m = a.lastModified(); if (beat1 == 0) beat1 = m; beat2 = m; }
            if (pidVal == null) { String p = readCtrlFile("pid"); if (p != null && !p.trim().isEmpty()) pidVal = p.trim(); }
        }
        boolean beating = beat1 != 0 && beat2 > beat1;
        StringBuilder r = new StringBuilder("🔧 البرنامج الـnative (C)\n");
        r.append("pid الخادم: ").append(pidVal == null ? "✗ لم يُكتب" : pidVal).append("\n");
        r.append("النبضة تتقدّم بعد إغلاق التيار؟: ").append(beating ? "✓✓ نعم — نجا! 🎉" : (beat1 != 0 ? "⚠️ ظهرت ثم توقفت" : "✗ لا نبضة"));
        return r.toString();
    }

    /**
     * يشغّل الخادم: الـshell يكتب السكربت في /data/local/tmp (مجلده — مضمون القراءة)،
     * والسكربت يكتب daemon.log + النبضة على /sdcard (اتجاه shell→تطبيق المثبت).
     */
    public static synchronized String startDaemonAndReport(Context ctx) {
        forceReconnect(ctx);
        String apk = ctx.getPackageCodePath();
        // أنهِ نسخة قديمة عبر pidfile
        try {
            File pf = new File(CTRL_DIR, "pid");
            if (pf.exists()) {
                String old = new String(Io.readAll(new java.io.FileInputStream(pf))).trim();
                if (!old.isEmpty()) shellOut(ctx, "shell:kill " + old + " 2>/dev/null ; echo k", 5000);
            }
        } catch (Throwable ignore) {}
        try { new File(CTRL_DIR, "daemon.log").delete(); new File(CTRL_DIR, "alive").delete(); } catch (Throwable ignore) {}
        String sh = "/data/local/tmp/sada_d.sh";
        // 1) الـshell يكتب السكربت: يتجاهل SIGHUP + يهرب من cgroup الجلسة ثم يشغّل app_process
        //    (الحل من Shizuku+: العمليات في cgroup الخاص بـadbd تُقتل بـSIGHUP عند إغلاق الجلسة)
        String script = "trap '' HUP\n"
                + "for cg in /sys/fs/cgroup/cgroup.procs /acct/cgroup.procs /dev/cpuctl/cgroup.procs /dev/cpuset/cgroup.procs ; do echo $$ > $cg 2>/dev/null && break ; done\n"
                + "exec </dev/null >" + CTRL_DIR + "/daemon.log 2>&1\n"
                + "echo \"CGROUP=$(cat /proc/$$/cgroup 2>/dev/null | head -1)\"\n"
                + "CLASSPATH=" + apk + " exec app_process /system/bin ly.emad.sada.ShellRecorder daemon " + CTRL_DIR + " 4\n";
        String b64 = android.util.Base64.encodeToString(script.getBytes(), android.util.Base64.NO_WRAP);
        String wrOut = shellOut(ctx, "exec:mkdir -p " + LINE_DIR + " " + CTRL_DIR + " ; echo " + b64 + " | base64 -d > " + sh + " ; chmod 755 " + sh + " ; wc -c < " + sh, 8000);
        // 2) تشغيل الخادم الحقيقي بحل البقاء (trap HUP + هروب cgroup + setsid) — أمر قصير
        try { new File(CTRL_DIR, "daemon.log").delete(); new File(CTRL_DIR, "alive").delete(); new File(CTRL_DIR, "pid").delete(); } catch (Throwable ignore) {}
        shellOut(ctx, "exec:setsid sh " + sh + " >/dev/null 2>&1 </dev/null & echo go", 7000);
        // 3) اختبار البقاء الحقيقي: اقرأ النبضة من /sdcard عبر الزمن (التيار مغلق الآن)
        //    لو mtime للنبضة يتقدّم بعد إغلاق التيار → العملية نجت من قتل cgroup
        long t0 = 0; boolean sawReady = false; long beat1 = 0, beat2 = 0;
        for (int i = 0; i < 16; i++) {
            try { Thread.sleep(600); } catch (InterruptedException ignore) {}
            File a = new File(CTRL_DIR, "alive");
            if (a.exists()) {
                long m = a.lastModified();
                if (beat1 == 0) beat1 = m;
                beat2 = m;
            }
            if (!sawReady) { String dl = readCtrlFile("daemon.log"); if (dl != null && dl.contains("DAEMON_READY")) sawReady = true; }
        }
        boolean beating = beat1 != 0 && beat2 > beat1; // النبضة تقدّمت بعد الإغلاق
        String dlog = readCtrlFile("daemon.log");
        StringBuilder r = new StringBuilder();
        r.append("كتابة السكربت (بايت): ").append(wrOut == null || wrOut.trim().isEmpty() ? "(فارغ!)" : wrOut.trim()).append("\n");
        r.append("DAEMON_READY ظهر؟: ").append(sawReady ? "✓ نعم (الخادم أقلع)" : "✗ لا").append("\n");
        r.append("النبضة تتقدّم بعد إغلاق التيار؟: ").append(beating ? "✓✓ نعم — نجا من cgroup! 🎉" : (beat1 != 0 ? "⚠️ ظهرت ثم توقفت (قُتل عند الإغلاق)" : "✗ لا نبضة")).append("\n");
        r.append("daemon.log: ").append(dlog == null ? "(غير موجود)" : dlog.trim());
        return r.toString();
    }

    /** يشغّل الخادم منفصلًا (setsid) فيبقى حيًّا بعد إغلاق التيار وموت الاتصال. يحتاج اتصالًا مرة واحدة. */
    public static synchronized boolean startDaemon(Context ctx) {
        if (!connected && !reconnect(ctx)) { Diag.log(ctx, "خط", "الخادم: لا يوجد اتصال — فعّل الواي فاي مرة واحدة"); return false; }
        String apk = ctx.getPackageCodePath();
        // اقتل أي خادم قديم ثم شغّل واحدًا منفصلًا عن الجلسة
        String kill = "pkill -f ly.emad.sada.ShellRecorder 2>/dev/null ; ";
        String launch = "mkdir -p " + LINE_DIR + " " + CTRL_DIR + " ; " + kill
                + "setsid sh -c 'CLASSPATH=" + apk + " exec app_process /system/bin ly.emad.sada.ShellRecorder daemon " + CTRL_DIR + " 4' </dev/null >" + CTRL_DIR + "/daemon.log 2>&1 &";
        try {
            AdbStream s = AdbMgr.get(ctx).openStream("exec:" + launch);
            try (InputStream in = s.openInputStream()) { byte[] b = new byte[256]; while (in.read(b) > 0) {} } catch (java.io.IOException eof) {}
        } catch (Throwable t) { Diag.log(ctx, "خط", "تشغيل الخادم فشل: " + t); return false; }
        // app_process يحتاج وقتًا ليقوم — انتظر النبضة حتى 10 ثوانٍ
        boolean up = false;
        for (int i = 0; i < 20; i++) {
            try { Thread.sleep(500); } catch (InterruptedException ignore) {}
            if (daemonAlive(ctx)) { up = true; break; }
        }
        if (up) { Diag.log(ctx, "خط", "✓ الخادم الدائم يعمل (يسجّل بدون واي فاي)"); return true; }
        // فشل: اقرأ daemon.log لنعرف السبب الحقيقي
        String log = readCtrlFile("daemon.log");
        String ls  = shellOut(ctx, "shell:ls -la " + CTRL_DIR + " 2>&1 ; echo --- ; ps -A 2>/dev/null | grep ShellRecorder");
        Diag.log(ctx, "خط", "⚠️ الخادم لم يُنبض. daemon.log=[" + (log == null ? "غير مقروء" : log.trim()) + "]");
        if (ls != null && !ls.trim().isEmpty()) Diag.log(ctx, "خط", "تشخيص: " + ls.trim());
        return false;
    }

    /** تشخيص حاسم: هل الـ shell والتطبيق يشتركان /sdcard؟ وهل الخادم قام؟ */
    public static String daemonDiag(Context ctx) {
        // 1) الـ shell يكتب ملف اختبار على /sdcard
        String probe = "SADA_PROBE_" + System.currentTimeMillis();
        shellOut(ctx, "shell:mkdir -p " + CTRL_DIR + " ; echo " + probe + " > " + CTRL_DIR + "/probe_shell.txt ; echo done");
        // 2) هل يراه التطبيق؟
        boolean appSees;
        String appRead = null;
        try {
            File pf = new File(CTRL_DIR, "probe_shell.txt");
            if (pf.exists()) { appRead = new String(Io.readAll(new java.io.FileInputStream(pf))).trim(); }
            appSees = probe.equals(appRead);
        } catch (Throwable t) { appSees = false; }
        // 3) daemon.log من جهة الـ shell (يتجاوز مشكلة المساحات)
        String shLog = shellOut(ctx, "shell:cat " + CTRL_DIR + "/daemon.log 2>&1 | head -20");
        // 4) حالة العملية + setsid
        String info = shellOut(ctx, "shell:ps -A 2>/dev/null | grep -i ShellRecorder ; echo '—setsid—' ; which setsid toybox 2>&1 ; echo '—dir—' ; ls -la " + CTRL_DIR + " 2>&1");
        return "اختبار المشاركة: الـshell كتب [" + probe + "]\n"
                + "التطبيق قرأ: [" + (appRead == null ? "لا شيء" : appRead) + "] → "
                + (appSees ? "✓ يشتركان /sdcard" : "✗ مساحات مختلفة! (قناة الملفات لا تصلح)") + "\n\n"
                + "daemon.log(shell):\n" + (shLog == null ? "(فارغ)" : shLog.trim()) + "\n\n"
                + "العملية/الأدوات:\n" + (info == null ? "(تعذّر)" : info.trim());
    }

    /** يقرأ ملفًا نصيًّا صغيرًا من مجلد التحكم على /sdcard (يحتاج صلاحية كل الملفات). */
    private static String readCtrlFile(String name) {
        try {
            File f = new File(CTRL_DIR, name);
            if (!f.exists()) return null;
            byte[] b = Io.readAll(new java.io.FileInputStream(f));
            return new String(b);
        } catch (Throwable t) { return null; }
    }

    /** هل الخادم حيّ؟ يقرأ نبضة /sdcard/Sada/.ctrl/alive مباشرةً — بدون أي اتصال ADB. */
    public static boolean daemonAlive(Context ctx) {
        try {
            File a = new File(CTRL_DIR, "alive");
            return a.exists() && (System.currentTimeMillis() - a.lastModified()) < 8000;
        } catch (Throwable t) { return false; }
    }

    /** يطلب من الخادم بدء تسجيل مكالمة إلى ملف على /sdcard (بدون اتصال). يعيد مسار الملف. */
    public static String daemonStart(Context ctx, String tag) {
        try {
            new File(LINE_DIR).mkdirs();
            String out = LINE_DIR + "/" + tag + ".wav";
            File done = new File(CTRL_DIR, "done"); done.delete();
            File start = new File(CTRL_DIR, "start");
            FileOutputStream fo = new FileOutputStream(start); fo.write((out + "\n").getBytes()); fo.close();
            return out;
        } catch (Throwable t) { Diag.log(ctx, "خط", "أمر بدء الخادم فشل: " + t); return null; }
    }

    /** يوقف تسجيل الخادم وينتظر جاهزية الملف. يعيد أعلى سعة، أو -1 إن لم يجهز. */
    public static int daemonStop(Context ctx, int waitMs) {
        try {
            File stop = new File(CTRL_DIR, "stop");
            new FileOutputStream(stop).close();
            File done = new File(CTRL_DIR, "done");
            long end = System.currentTimeMillis() + waitMs;
            while (System.currentTimeMillis() < end) {
                if (done.exists()) {
                    try {
                        java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(done));
                        r.readLine(); String pk = r.readLine(); r.close();
                        return pk != null ? Integer.parseInt(pk.trim()) : 0;
                    } catch (Throwable ignore) { return 0; }
                }
                try { Thread.sleep(120); } catch (InterruptedException ignore) {}
            }
        } catch (Throwable t) { Diag.log(ctx, "خط", "إيقاف الخادم فشل: " + t); }
        return -1;
    }

    /** يبدأ التسجيل إلى outPath بالمصدر المحدد. تيار واحد؛ إعادة محاولة واحدة عند الفشل. */
    public static synchronized boolean start(Context ctx, String deviceOutPath, String srcMode) {
        outPath = deviceOutPath;
        stopFlag = deviceOutPath + ".stop";
        String apk = ctx.getPackageCodePath();
        int boost = new Store(ctx).micBoost();
        String cmd = "exec:rm -f '" + stopFlag + "' '" + outPath + "' ; CLASSPATH=" + apk
                + " app_process /system/bin ly.emad.sada.ShellRecorder 7200 " + srcMode + " '" + outPath + "' '" + stopFlag + "' " + boost;
        for (int attempt = 0; attempt < 2; attempt++) {
            if (!connected && !reconnect(ctx)) return false;
            try {
                stream = AdbMgr.get(ctx).openStream(cmd);
                final AdbStream s = stream;
                new Thread(() -> {
                    try (InputStream in = s.openInputStream()) {
                        byte[] b = new byte[2048];
                        while (in.read(b) > 0) { /* استنزاف مخرجات */ }
                    } catch (Throwable ignore) {}
                }).start();
                return true;
            } catch (Throwable t) {
                Diag.log(ctx, "خط", "فتح تيار التسجيل فشل (محاولة " + (attempt + 1) + "): " + t);
                connected = false;
                if (attempt == 0) reconnect(ctx);
            }
        }
        return false;
    }

    /** يوقف التسجيل ويسحب الملف إلى localFile. يُرجع عدد البايتات. */
    public static synchronized long stopAndPull(Context ctx, File localFile) {
        long tot = 0;
        try {
            execWait(ctx, "touch '" + stopFlag + "'");
            try { Thread.sleep(1200); } catch (InterruptedException ignore) {}
            AdbStream c = AdbMgr.get(ctx).openStream("exec:cat '" + outPath + "'");
            try (InputStream in = c.openInputStream();
                 FileOutputStream fo = new FileOutputStream(localFile)) {
                byte[] b = new byte[8192]; int n;
                while ((n = in.read(b)) > 0) { fo.write(b, 0, n); tot += n; }
            } catch (java.io.IOException eof) {}
            execWait(ctx, "rm -f '" + outPath + "' '" + stopFlag + "'");
        } catch (Throwable t) {
            connected = false;
            Diag.log(ctx, "خط", "سحب ADB فشل: " + t);
        }
        stream = null;
        return tot;
    }

    private static void execWait(Context ctx, String shellCmd) {
        try {
            AdbStream s = AdbMgr.get(ctx).openStream("exec:" + shellCmd);
            try (InputStream in = s.openInputStream()) {
                byte[] b = new byte[256];
                while (in.read(b) > 0) { /* استنزاف */ }
            } catch (java.io.IOException eof) {}
        } catch (Throwable ignore) { connected = false; }
    }

    private static String wifiIp() {
        try {
            java.util.Enumeration<java.net.NetworkInterface> ifs = java.net.NetworkInterface.getNetworkInterfaces();
            while (ifs.hasMoreElements()) {
                java.net.NetworkInterface ni = ifs.nextElement();
                java.util.Enumeration<java.net.InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    java.net.InetAddress a = addrs.nextElement();
                    if (!a.isLoopbackAddress() && a instanceof java.net.Inet4Address) {
                        String ip = a.getHostAddress();
                        if (ip != null && (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172."))) return ip;
                    }
                }
            }
        } catch (Throwable ignore) {}
        return null;
    }

    /** قصّ الصمت الأول من WAV مع هامش preRollMs. يُرجع أجزاء الثانية المقصوصة. */
    public static int trimLeadingSilence(File f, int threshold, int preRollMs) {
        final int SR = 44100, BPS = 2;
        try {
            long len = f.length();
            if (len <= 44 + 4096) return 0;
            long firstLoudByte = -1;
            try (InputStream in = new java.io.FileInputStream(f)) {
                in.skip(44);
                byte[] b = new byte[8192];
                long pos = 44; int n;
                outer:
                while ((n = in.read(b)) > 0) {
                    for (int i = 0; i + 1 < n; i += 2) {
                        int s = (short) ((b[i] & 0xff) | (b[i + 1] << 8));
                        if (Math.abs(s) > threshold) { firstLoudByte = pos + i; break outer; }
                    }
                    pos += n;
                }
            }
            if (firstLoudByte < 0) return 0;
            long preRollBytes = (long) preRollMs * SR * BPS / 1000;
            long startByte = firstLoudByte - preRollBytes;
            if (startByte < 44) startByte = 44;
            startByte -= (startByte - 44) % BPS;
            long dropped = startByte - 44;
            if (dropped < SR * BPS / 2) return 0;

            long dataLen = len - startByte;
            File tmp = new File(f.getParentFile(), f.getName() + ".trim");
            try (java.io.RandomAccessFile src = new java.io.RandomAccessFile(f, "r");
                 FileOutputStream out = new FileOutputStream(tmp)) {
                writeWav(out, SR, (int) dataLen);
                src.seek(startByte);
                byte[] b = new byte[1 << 16]; int n;
                while ((n = src.read(b)) > 0) out.write(b, 0, n);
            }
            if (tmp.length() > 44) { if (f.delete()) tmp.renameTo(f); }
            return (int) (dropped * 10 / (SR * BPS));
        } catch (Throwable t) { return 0; }
    }

    private static void writeWav(java.io.OutputStream o, int sr, int dataLen) throws java.io.IOException {
        int byteRate = sr * 2;
        o.write(new byte[]{'R','I','F','F'});
        wInt(o, 36 + dataLen);
        o.write(new byte[]{'W','A','V','E','f','m','t',' '});
        wInt(o, 16); wShort(o, 1); wShort(o, 1);
        wInt(o, sr); wInt(o, byteRate); wShort(o, 2); wShort(o, 16);
        o.write(new byte[]{'d','a','t','a'});
        wInt(o, dataLen);
    }
    private static void wInt(java.io.OutputStream o, int v) throws java.io.IOException {
        o.write(v & 0xff); o.write((v>>8)&0xff); o.write((v>>16)&0xff); o.write((v>>24)&0xff);
    }
    private static void wShort(java.io.OutputStream o, int v) throws java.io.IOException {
        o.write(v & 0xff); o.write((v>>8)&0xff);
    }

    /** يقصّ الرنين/الصمت، يفحص، ويحفظ تسجيلًا في المكتبة. يُرجع true إن حُفظ (ليس صامتًا). */
    public static boolean saveRec(Context ctx, File f, String name, String number,
                                  String source, String line, boolean incoming, long startMs) {
        try {
            if (!f.exists() || f.length() < 2048) { Diag.log(ctx, source, "ملف فارغ/صغير"); return false; }
            trimLeadingSilence(f, 300, 200);
            int peak = wavPeak(f);
            if (peak >= 0 && peak < 450) {
                Diag.log(ctx, source, "تسجيل صامت/غير مردود — لم يُحفظ (peak=" + peak + ")");
                try { f.delete(); } catch (Throwable ignore) {}
                return false;
            }
            long dataBytes = Math.max(0, f.length() - 44);
            Rec r = new Rec();
            r.file = f.getAbsolutePath();
            r.name = name != null ? name : "مكالمة";
            r.number = number;
            r.source = source;
            r.line = line;
            r.incoming = incoming;
            r.time = startMs;
            r.durationMs = dataBytes / (44100 * 2 / 1000);
            r.sizeBytes = f.length();
            new Store(ctx).add(r);
            Diag.log(ctx, source, "حُفظ (peak=" + peak + ", " + f.length() + " بايت)");
            return true;
        } catch (Exception e) {
            Diag.log(ctx, source, "خطأ حفظ: " + e);
            return false;
        }
    }

    /** أعلى سعة في WAV (PCM16) لتحديد الصمت. */
    public static int wavPeak(File f) {
        try (InputStream in = new java.io.FileInputStream(f)) {
            in.skip(44);
            byte[] b = new byte[8192]; int n, peak = 0;
            while ((n = in.read(b)) > 0) {
                for (int i = 0; i + 1 < n; i += 2) {
                    int s = (short) ((b[i] & 0xff) | (b[i + 1] << 8));
                    int a = Math.abs(s);
                    if (a > peak) peak = a;
                }
            }
            return peak;
        } catch (Throwable t) { return -1; }
    }
}
