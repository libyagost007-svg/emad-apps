package ly.emad.sada;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.telephony.PhoneStateListener;
import android.telephony.TelephonyManager;
import android.text.TextUtils;

import androidx.core.app.NotificationCompat;

/**
 * خدمة أمامية بنوع «ميكروفون». وجودها يمنح التطبيق حقّ التقاط صوت المكالمة في الخلفية
 * (بدونها يرجع التسجيل صامتًا على أندرويد 14+). تراقب أيضًا حالة مكالمات الخط.
 */
public class MicService extends Service {

    public static final String CHANNEL = "sada_mic";
    private static final int NOTIF_ID = 7701;

    private Store store;
    private TelephonyManager tm;
    private PhoneStateListener listener;
    private boolean lineRecording;
    private String lastNumber;
    private boolean lastIncoming;

    // تسجيل المكالمة بالمحرك الأصلي (native)
    private Thread nativeRecThread;
    private String nativeRecPath, nativeRecName, nativeRecResult;
    private boolean nativeRecIncoming;
    private long nativeRecStart;

    @Override
    public void onCreate() {
        super.onCreate();
        store = new Store(this);
        store.migrateV80();
        createChannel();
        inst = this;
        // 0.91: مع «الموصّل» مفعّل ما فيش أي إشعار — النظام نفسه يبقي التطبيق شغّال ويعفيه من كتم المايك.
        // بدون الموصّل نحتاجوا خدمة أمامية (وإشعارها) وإلا أندرويد يوقف المراقبة.
        if (!CallConnectorService.connected) startAsForeground();
        Diag.log(this, "خدمة", CallConnectorService.connected ? "المراقبة شغالة بدون إشعار (الموصّل مفعّل)" : "المراقبة شغالة بإشعار (الموصّل مش مفعّل)");
        watchPhone();
        try { if (store.useShizuku()) ShizukuMgr.get(this).bind(); } catch (Throwable ignore) {}
        // بعد الإقلاع: إن فُعّل التشغيل التلقائي، شغّل التصحيح اللاسلكي بنفسه ثم اتصل، وراقب الاتصال باستمرار
        if (store.useAdbLine()) startAdbWatcher();
    }

    private void startAsForeground() {
        Notification n = new NotificationCompat.Builder(this, CHANNEL)
                .setContentTitle("صدى")
                .setContentText("مراقبة المكالمات للتسجيل التلقائي")
                .setSmallIcon(R.drawable.ic_launcher_fg)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setOngoing(true)
                .build();
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            } else {
                startForeground(NOTIF_ID, n);
            }
        } catch (Exception ignore) {}
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "مراقبة المكالمات",
                    NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    @SuppressWarnings("deprecation")
    private void watchPhone() {
        tm = (TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
        if (tm == null) return;
        listener = new PhoneStateListener() {
            @Override public void onCallStateChanged(int state, String number) {
                handleLine(state, number);
            }
        };
        try { tm.listen(listener, PhoneStateListener.LISTEN_CALL_STATE); } catch (Exception ignore) {}
    }

    private void handleLine(int state, String number) {
        switch (state) {
            case TelephonyManager.CALL_STATE_RINGING:
                lastNumber = number;
                lastIncoming = true;
                break;
            case TelephonyManager.CALL_STATE_OFFHOOK:
                if (!store.recordLine()) return;
                if (number != null && !number.isEmpty()) lastNumber = number;
                boolean incoming = lastIncoming && lastNumber != null;
                lineRecording = true;
                // الوضع الأصلي: سجّل المكالمة كاملة بالمحرك الأصلي (native) وتجاهل المسجلات القديمة
                if (store.autoNativeProbe()) {
                    final boolean inc0 = incoming;
                    nativeRecName = lastNumber;
                    nativeRecIncoming = inc0;
                    nativeRecStart = System.currentTimeMillis();
                    nativeRecResult = "";
                    String stamp = (String) android.text.format.DateFormat.format("yyyyMMdd_HHmmss", nativeRecStart);
                    nativeRecPath = new java.io.File(store.recDir(), "rec_nat_" + stamp + ".wav").getAbsolutePath();
                    nativeRecThread = new Thread(() -> {
                        String r;
                        try { r = NativeProbe.recordLineCall(MicService.this, nativeRecPath); }
                        catch (Throwable t) { r = "فشل: " + t; }
                        nativeRecResult = r;
                        Diag.log(MicService.this, "NATIVE-تسجيل", r);
                    });
                    nativeRecThread.start();
                    break;
                }
                // المسار المفضّل: جسر ADB داخلي (shell → VOICE_CALL) لالتقاط الطرفين
                if (store.useAdbLine()) {
                    // للصادر يبدأ هنا؛ للوارد بدأ عند الرنين (الحارس يمنع التكرار)
                    startAdbLine(lastNumber, incoming);
                    break;
                }
                // المسار البديل: Shizuku (shell) لالتقاط الطرفين
                if (store.useShizuku() && ShizukuMgr.get(this).hasPermission()) {
                    ShizukuMgr.get(this).bind();
                    String stamp = (String) android.text.format.DateFormat.format("yyyyMMdd_HHmmss", System.currentTimeMillis());
                    shizukuPath = new java.io.File(store.recDir(), "rec_shz_" + stamp + ".wav").getAbsolutePath();
                    shizukuName = lastNumber;
                    shizukuIncoming = incoming;
                    shizukuStart = System.currentTimeMillis();
                    Diag.log(this, "خط", "بدأت مكالمة خط عبر Shizuku");
                    boolean ok = ShizukuMgr.get(this).start(shizukuPath);
                    if (ok) { shizukuActive = true; break; }
                    Diag.log(this, "خط", "تعذّر Shizuku، الرجوع للطريقة العادية");
                }
                // الطريقة العادية (سبيكر + مايك)
                boolean speaker = store.speakerForLine();
                Diag.log(this, "خط", "بدأت مكالمة خط (سبيكر=" + speaker + ")");
                if (!incoming) CallWatch.beginOutgoing(); else CallWatch.end();
                String who = Contacts.nameFor(this, lastNumber);
                CallEngine.get(this).onCallStart("line", TextUtils.isEmpty(who) ? lastNumber : who, lastNumber, "خط", "خط التجوال", incoming, speaker);
                break;
            case TelephonyManager.CALL_STATE_IDLE:
                // إنهاء تسجيل المحرك الأصلي وحفظه
                if (nativeRecThread != null) {
                    NativeProbe.stopRecord();
                    final Thread t = nativeRecThread;
                    final String path = nativeRecPath, name = nativeRecName;
                    final boolean inc = nativeRecIncoming; final long start = nativeRecStart;
                    nativeRecThread = null;
                    new Thread(() -> {
                        try { t.join(8000); } catch (InterruptedException ignore) {}
                        saveNativeRec(path, name, inc, start);
                    }).start();
                    lineRecording = false; lastNumber = null; lastIncoming = false;
                    break;
                }
                if (store.useAdbLine() && adbViaDaemon) {
                    final String out = daemonOutPath;
                    final String name = adbName; final String num = adbNumber;
                    final boolean inc = adbIncoming; final long start = adbStart;
                    adbActive = false;
                    new Thread(() -> {
                        int peak = AdbRec.daemonStop(MicService.this, 6000);
                        java.io.File src = new java.io.File(out);
                        java.io.File lf = new java.io.File(store.recDir(), "rec_dmn_" + start + ".wav");
                        long bytes = copyFile(src, lf);
                        try { src.delete(); } catch (Throwable ignore) {}
                        if (bytes < 2048) Diag.log(MicService.this, "خط", "الخادم: ملف فارغ (peak=" + peak + ")");
                        saveAdbRec(lf, bytes, name, num, inc, start);
                        resetAdb(); adbViaDaemon = false;
                    }).start();
                    break;
                }
                if (store.useAdbLine() && (adbStarting || adbActive || adbStarted)) {
                    final Thread st = adbStartThread;
                    final String localPath = adbLocalPath;
                    final String name = adbName;
                    final String num = adbNumber;
                    final boolean inc = adbIncoming;
                    final long start = adbStart;
                    new Thread(() -> {
                        try { if (st != null) st.join(15000); } catch (InterruptedException ignore) {}
                        if (!adbActive) { Diag.log(MicService.this, "خط", "ADB لم يكن نشطًا عند الإنهاء"); resetAdb(); return; }
                        adbActive = false;
                        java.io.File lf = new java.io.File(localPath);
                        long bytes = AdbRec.stopAndPull(MicService.this, lf);
                        saveAdbRec(lf, bytes, name, num, inc, start);
                        resetAdb();
                    }).start();
                    lineRecording = false;
                    lastNumber = null;
                    lastIncoming = false;
                    break;
                }
                if (shizukuActive) {
                    shizukuActive = false;
                    int pk = ShizukuMgr.get(this).stopAndReport();
                    saveShizukuRec(pk);
                } else if (lineRecording) {
                    lineRecording = false;
                    CallEngine.get(this).onCallEnd("line");
                }
                lineRecording = false;
                lastNumber = null;
                lastIncoming = false;
                break;
        }
    }

    private boolean shizukuActive;
    private String shizukuPath, shizukuName;
    private boolean shizukuIncoming;
    private long shizukuStart;

    // ----- مسار جسر ADB -----
    private volatile boolean adbStarting, adbActive, adbStarted;
    private volatile boolean adbViaDaemon;
    private volatile Thread adbStartThread;
    private String adbDevicePath, adbLocalPath, adbName, adbNumber, daemonOutPath;
    private boolean adbIncoming;
    private long adbStart;

    /** يبدأ تسجيل الخط عبر ADB مرة واحدة لكل مكالمة (يُستدعى من الرنين للوارد ومن الرد للصادر). */
    private void startAdbLine(String number, boolean incoming) {
        if (adbStarting || adbStarted || adbActive) return;
        adbStarting = true;
        adbNumber = number;
        adbName = Contacts.nameFor(this, number); // اسم جهة الاتصال إن وُجد، وإلا الرقم
        adbIncoming = incoming; adbStart = System.currentTimeMillis();
        String stamp = (String) android.text.format.DateFormat.format("yyyyMMdd_HHmmss", adbStart);
        // المسار المفضّل: الخادم الدائم — يسجّل بصلاحية shell بدون أي اتصال/واي فاي
        if (AdbRec.daemonAlive(this)) {
            daemonOutPath = AdbRec.daemonStart(this, "line_" + stamp);
            if (daemonOutPath != null) {
                adbViaDaemon = true; adbActive = true; adbStarted = true; adbStarting = false;
                Diag.log(this, "خط", "بدء تسجيل عبر الخادم الدائم (" + (incoming ? "وارد" : "صادر") + ")");
                return;
            }
        }
        // المسار البديل: تيار ADB لكل مكالمة (يحتاج اتصالًا حيًّا)
        adbViaDaemon = false;
        adbDevicePath = "/data/local/tmp/sada_line_" + stamp + ".wav";
        adbLocalPath = new java.io.File(store.recDir(), "rec_adb_" + stamp + ".wav").getAbsolutePath();
        adbActive = false;
        Diag.log(this, "خط", "بدء تسجيل مكالمة عبر ADB (" + (incoming ? "وارد" : "صادر") + ")");
        adbStartThread = new Thread(() -> {
            boolean ok = AdbRec.start(MicService.this, adbDevicePath);
            adbActive = ok; adbStarted = ok; adbStarting = false;
            Diag.log(MicService.this, "خط", ok ? "بدأ التسجيل عبر ADB" : "تعذّر ADB — لم يبدأ التسجيل");
        });
        adbStartThread.start();
    }

    private static long copyFile(java.io.File src, java.io.File dst) {
        long tot = 0;
        try (java.io.FileInputStream in = new java.io.FileInputStream(src);
             java.io.FileOutputStream out = new java.io.FileOutputStream(dst)) {
            byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) > 0) { out.write(b, 0, n); tot += n; }
        } catch (Throwable ignore) {}
        return tot;
    }

    private void resetAdb() { adbStarting = false; adbActive = false; adbStarted = false; }

    /** مراقب يبقي اتصال ADB حيًّا: يشغّل التصحيح اللاسلكي تلقائيًا (إن مُنحت الصلاحية) ويعيد الاتصال حتى ينجح. */
    private volatile boolean watcherRunning;
    private void startAdbWatcher() {
        if (watcherRunning) return;
        watcherRunning = true;
        new Thread(() -> {
            if (store.autoStart()) {
                for (int i = 0; i < 2; i++) { AdbRec.enableWirelessDebugging(this); try { Thread.sleep(2500); } catch (InterruptedException ignore) {} }
                // محاولة loopback مرة واحدة عند الإقلاع: لو نجحت نثبّت الوضع الدائم بدون أي واي فاي
                if (!AdbRec.ensureConnected(this)) {
                    if (AdbRec.connectViaLoopbackSweep(this)) AdbRec.enableTcpMode(this);
                }
            }
            int fails = 0;
            while (watcherRunning) {
                try {
                    boolean ok = AdbRec.ensureConnected(this);
                    // انتهاز لحظة الواي فاي: لو اتصلنا عبر واي فاي ولسنا على الوضع الدائم،
                    // فعّله تلقائيًا الآن حتى يكمل التسجيل على الخط بعد قطع الواي فاي.
                    if (ok && AdbRec.isViaWifi() && store.autoStart()) {
                        AdbRec.enableTcpMode(this);
                    }
                    // شغّل الخادم الدائم ما دمنا متصلين وليس حيًّا — فيبقى يسجّل بعد انقطاع الواي فاي
                    if (ok && !AdbRec.daemonAlive(this)) {
                        AdbRec.startDaemon(this);
                    }
                    long sleep;
                    if (ok) { fails = 0; sleep = 60000; }
                    else {
                        fails++;
                        if (store.autoStart() && fails <= 2) AdbRec.enableWirelessDebugging(this);
                        // تهدئة تصاعدية: 20ث ← 60ث ← حتى 5 دقائق، فلا نُغرق السجل
                        sleep = Math.min(300000, 20000L * fails);
                    }
                    Thread.sleep(sleep);
                } catch (Throwable ignore) {
                    try { Thread.sleep(60000); } catch (InterruptedException e) { break; }
                }
            }
        }).start();
    }

    /** يحفظ تسجيل المحرك الأصلي إن كان فيه صوت فعلي. */
    private void saveNativeRec(String path, String name, boolean incoming, long start) {
        try {
            java.io.File f = new java.io.File(path);
            String res = nativeRecResult != null ? nativeRecResult : "";
            if (!f.exists() || f.length() < 44 + 2048) {
                Diag.log(this, "NATIVE-تسجيل", "لا ملف/صغير — " + res);
                try { f.delete(); } catch (Throwable ignore) {}
                return;
            }
            int peak = AdbRec.wavPeak(f);
            if (peak >= 0 && peak < 450) {
                Diag.log(this, "NATIVE-تسجيل", "صامت (peak=" + peak + ") — لم يُحفظ. " + res);
                try { f.delete(); } catch (Throwable ignore) {}
                return;
            }
            long dataBytes = Math.max(0, f.length() - 44);
            Rec r = new Rec();
            r.file = f.getAbsolutePath();
            r.name = name != null ? name : "مكالمة خط";
            r.number = name;
            r.source = "خط";
            r.line = "خط التجوال";
            r.incoming = incoming;
            r.time = start;
            r.durationMs = dataBytes / (16000 * 2 / 1000); // 16kHz mono 16-bit
            r.sizeBytes = f.length();
            r.silent = false;
            new Store(this).add(r);
            Diag.log(this, "NATIVE-تسجيل", "✅ حُفظت مكالمة أصلية (peak=" + peak + ", " + f.length() + " بايت). " + res);
        } catch (Exception e) {
            Diag.log(this, "NATIVE-تسجيل", "خطأ حفظ: " + e);
        }
    }

    private void saveAdbRec(java.io.File f, long bytes, String name, String number, boolean incoming, long start) {
        try {
            if (!f.exists() || f.length() < 2048) { Diag.log(this, "خط", "ملف ADB فارغ/صغير (" + bytes + " بايت)"); return; }
            // قصّ صمت الرنين/الاتصال الأول مع هامش 200ms قبل أول كلمة
            AdbRec.trimLeadingSilence(f, 300, 200);
            int peak = AdbRec.wavPeak(f);
            // مكالمة غير مردودة/صامتة — لا تُحفظ حتى لا تزحم المكتبة
            if (peak >= 0 && peak < 450) {
                Diag.log(this, "خط", "مكالمة صامتة/غير مردودة — لم تُحفظ (peak=" + peak + ")");
                try { f.delete(); } catch (Throwable ignore) {}
                return;
            }
            long dataBytes = Math.max(0, f.length() - 44);
            Rec r = new Rec();
            r.file = f.getAbsolutePath();
            r.name = name != null ? name : "مكالمة خط";
            r.number = number;
            r.source = "خط";
            r.line = "خط التجوال";
            r.incoming = incoming;
            r.time = start;
            r.durationMs = dataBytes / (44100 * 2 / 1000); // 44.1kHz mono 16-bit
            r.sizeBytes = f.length();
            r.silent = peak >= 0 && peak < 450;
            new Store(this).add(r);
            Diag.log(this, "خط", "حُفظت مكالمة ADB (peak=" + peak + ", " + f.length() + " بايت)");
        } catch (Exception e) {
            Diag.log(this, "خط", "خطأ حفظ ADB: " + e);
        }
    }

    private void saveShizukuRec(int peak) {
        try {
            java.io.File f = new java.io.File(shizukuPath);
            if (!f.exists() || f.length() < 1024) { Diag.log(this, "خط", "ملف Shizuku فارغ"); return; }
            Rec r = new Rec();
            r.file = shizukuPath;
            r.name = shizukuName != null ? shizukuName : "مكالمة خط";
            r.number = shizukuName;
            r.source = "خط";
            r.line = "خط التجوال";
            r.incoming = shizukuIncoming;
            r.time = shizukuStart;
            r.durationMs = System.currentTimeMillis() - shizukuStart;
            r.sizeBytes = f.length();
            r.silent = peak >= 0 && peak < 450;
            new Store(this).add(r);
        } catch (Exception ignore) {}
    }

    static volatile MicService inst;
    private static volatile boolean fgRequested;

    public static void start(Context c) {
        try {
            Intent it = new Intent(c, MicService.class);
            boolean ok = false;
            if (CallConnectorService.connected || Build.VERSION.SDK_INT < 26) {
                try { c.startService(it); ok = true; } catch (Exception e) { Diag.log(c, "خدمة", "تشغيل بدون إشعار ما زبطش: " + e.getClass().getSimpleName()); }
            }
            if (!ok) { fgRequested = true; c.startForegroundService(it); }
        } catch (Exception ignore) {}
        quietIfConnector(c);
    }

    /** لو «الموصّل» اشتغل والخدمة كانت بإشعار: نشيلوا الإشعار. */
    static void quietIfConnector(Context c) {
        MicService s = inst;
        if (s != null && CallConnectorService.connected) {
            try {
                if (Build.VERSION.SDK_INT >= 24) s.stopForeground(STOP_FOREGROUND_REMOVE); else s.stopForeground(true);
            } catch (Throwable ignore) {}
        }
    }

    /** «الموصّل» انطفى: نرجعوا للإشعار حتى ما يوقفش أندرويد المراقبة. */
    static void loudIfNoConnector() {
        MicService s = inst;
        if (s != null && !CallConnectorService.connected) { try { s.startAsForeground(); } catch (Throwable ignore) {} }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        // بدأت كخدمة أمامية: لازم إشعار خلال ثواني وإلا أندرويد يقفل التطبيق، وبعدها نشيلوه لو الموصّل مفعّل
        if (fgRequested) { fgRequested = false; startAsForeground(); quietIfConnector(this); }
        return START_STICKY;
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onDestroy() {
        inst = null;
        watcherRunning = false;
        try { if (tm != null && listener != null) tm.listen(listener, PhoneStateListener.LISTEN_NONE); } catch (Exception ignore) {}
        super.onDestroy();
    }
}
