package ly.emad.retry;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.view.WindowManager;
import io.github.muntashirakon.adb.AdbPairingRequiredException;
import io.github.muntashirakon.adb.AdbStream;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/** خدمة أمامية: الخلفية المخفية (محرّك shell عبر ADB داخلي)، أو القفز، أو النافذة الظاهرة بإمكانية الوصول. */
public class RunnerService extends Service {
    static final String STOP = "stop";
    static volatile boolean running;
    static volatile String line = "";
    static volatile Bitmap shot;
    private static volatile OutputStream toEngine;
    private static final ExecutorService io = Executors.newSingleThreadExecutor();

    private final Handler h = new Handler(Looper.getMainLooper());
    private NotificationManager nm;
    private PowerManager.WakeLock wake;
    private SharedPreferences sp;
    private final Retry retry = new Retry();
    private boolean started, warned, jump, hidden, fellBack;
    /** آخر مرة رجع فيها للقفز بدل المخفي، وليش (للواجهة والاختبار). */
    static volatile String fallback = "";

    static boolean wifi(android.content.Context c) {
        try {
            android.net.ConnectivityManager cm = c.getSystemService(android.net.ConnectivityManager.class);
            android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            return nc != null && nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI);
        } catch (RuntimeException e) { return false; }
    }

    /** المخفي يقدر يخدم توا: مقترن، ويقدر يشعّل التصحيح وحده أو مشعول، وعلى واي فاي. */
    static boolean hiddenReady(android.content.Context c) {
        SharedPreferences p = c.getSharedPreferences("s", MODE_PRIVATE);
        return p.getBoolean("paired", false) && (Adb.canToggle(c) || Adb.wireless(c)) && wifi(c);
    }
    private long pausedAt;
    private volatile boolean finished;

    /** الزمن المختار بالميلي ثانية. */
    static int interval(SharedPreferences p) { return Gap.stored(p.getInt("interval_ms", 0), p.getInt("interval", 20)); }

    /** المعدّل الفعلي في التشغيل الحالي أو الأخير (0 = غير معروف)، وسببه إن كان أبطأ من المختار. */
    static volatile long real;
    static volatile int attempts;
    static volatile boolean late, jumping;

    /** أمر للمحرّك، خارج الخيط الرئيسي. */
    static void send(String cmd) {
        io.execute(() -> {
            OutputStream o = toEngine;
            if (o != null) try { o.write((cmd + "\n").getBytes(StandardCharsets.UTF_8)); o.flush(); } catch (Exception ignored) {}
        });
    }

    /** بلا خيارات مطور: التطبيق ظاهر في نافذة عائمة أو نصف الشاشة. */
    private void visibleSession() {
        String[] r;
        ClickService c = ClickService.self;
        try {
            if (c == null) throw new Exception("فعّل إذن «إمكانية الوصول» لمُعاوِد من صفحة «الإعداد».");
            c.keepAwake(true);
            retry.countAway = jumping = jump;
            r = retry.loop(c.screen(sp.getString("pkg", ""), sp.getString("comp", ""), sp.getString("busy", MainActivity.BUSY),
                    sp.getString("button", MainActivity.BUTTON), this::tickVisible, jump, retry), true, sp.getString("accept", MainActivity.ACCEPT),
                    interval(sp), sp.getInt("max", 60) * 60_000L, sp.getInt("tries", 0));
        } catch (Throwable t) {
            r = new String[]{"error", t.getMessage() == null ? t.toString() : t.getMessage()};
        } finally {
            // آخر محاولة تنتهي والتطبيق قدام (مثلًا انقبل الطلب): نشيل الغطاء باش تشوف النتيجة
            if (c != null) { c.keepAwake(false); c.cover(false); }
        }
        String st = r[0], why = r[1] + (retry.count > 0 ? " (المحاولات: " + retry.count + ")" : "");
        h.post(() -> finish(st, why));
    }

    private void tickVisible() {
        long now = SystemClock.elapsedRealtime();
        String st = retry.state;
        if ("paused".equals(st)) {
            if (pausedAt == 0) pausedAt = now;
            // نبّه مرة واحدة إن غاب التطبيق بعد أن بدأ الضغط
            if (!jump && !warned && retry.count > 0 && now - pausedAt > 15_000) {
                warned = true;
                h.post(() -> { if (!finished) nm.notify(5, new Notification.Builder(this, "alert").setSmallIcon(R.drawable.ic_note)
                        .setContentTitle("⏸ توقف مؤقتًا").setContentText("التطبيق غير ظاهر. أعد فتح نافذته ليكمل الضغط.")
                        .setAutoCancel(true).setContentIntent(target()).build()); });
            }
        } else { pausedAt = 0; if (warned) { warned = false; nm.cancel(5); } }
        real = retry.realMs; late = retry.appLate; attempts = retry.count;
        String t = describe(st, retry.count, Math.max(0, (retry.nextAt - now) / 1000));
        if (!t.equals(line)) say(t);
    }

    private String describe(String st, int n, long next) {
        switch (st) {
            case "waiting": return "المحاولات: " + n + of() + after(next);
            case "checking": return "المحاولات: " + n + of() + (interval(sp) < Gap.FAST && real > 0 ? after(0) : " • بانتظار الرد…");
            case "ready": return "بانتظار ظهور رسالة الانشغال…";
            case "paused":
                if (!jump) return "متوقف مؤقتًا: أظهر التطبيق في نافذة عائمة أو نصف الشاشة.";
                ClickService cs = ClickService.self;
                if (cs != null && !cs.usable()) return "المحاولات: " + n + of() + " • الشاشة مطفأة أو مقفلة، ويكمل عند فتحها";
                return "المحاولات: " + n + of() + " • في الخلفية" + (next > 0 ? "، التالية بعد " + next + " ث" : "");
            default: return hidden ? "جارٍ نقل التطبيق إلى الخلفية…" : "جارٍ التشغيل…";
        }
    }

    /** زمن قصير: المعدّل الفعلي أنفع من عدّاد لا يتجاوز الصفر. */
    private String after(long next) {
        if (interval(sp) >= Gap.FAST) return " • التالية بعد " + next + " ث";
        return real > 0 ? " • فعليًا " + Gap.every(real) : "";
    }

    private volatile boolean jumpAfter;

    private void session() {
        session0();
        if (jumpAfter && !finished) { hidden = false; jump = true; fallback = "تعذر الاتصال، فأكمل بالقفز تحت الغطاء"; visibleSession(); }
    }

    private void session0() {
        boolean turnedOn = false;
        String state = "error", why = null, stray = "";
        try {
            Adb adb = Adb.get(this);
            if (!Adb.wireless(this) && Adb.canToggle(this)) { Adb.setWireless(this, true); turnedOn = true; }
            say("جارٍ الاتصال بالهاتف…");
            adb.disconnect();
            try { adb.connectTls(this, 20_000); }
            catch (AdbPairingRequiredException e) {
                sp.edit().putBoolean("paired", false).apply();
                throw new Exception("نسي الهاتف الاقتران. أعد الإعداد من صفحة «الإعداد».");
            } catch (InterruptedException | IOException e) {
                if (ClickService.self != null) { fellBack = true; jumpAfter = true; return; }
                throw new Exception("تعذر الاتصال. تأكد أن الواي فاي متصل وأن «تصحيح الأخطاء اللاسلكي» مفعّل، ووافق إن سألك الهاتف عن الشبكة.");
            }
            if (finished) return; // أُوقف أثناء الاتصال
            Rect r = getSystemService(WindowManager.class).getMaximumWindowMetrics().getBounds();
            JSONObject o = new JSONObject().put("pkg", sp.getString("pkg", "")).put("comp", sp.getString("comp", ""))
                    .put("busy", sp.getString("busy", MainActivity.BUSY)).put("button", sp.getString("button", MainActivity.BUTTON))
                    .put("accept", sp.getString("accept", MainActivity.ACCEPT)).put("interval_ms", interval(sp))
                    .put("max", sp.getInt("max", 60)).put("tries", sp.getInt("tries", 0))
                    .put("w", Math.min(r.width(), r.height())).put("h", Math.max(r.width(), r.height()))
                    .put("dpi", getResources().getConfiguration().densityDpi);
            String arg = Base64.getEncoder().encodeToString(o.toString().getBytes(StandardCharsets.UTF_8));
            try (AdbStream s = adb.openStream("exec:CLASSPATH=" + getApplicationInfo().sourceDir
                    + " exec app_process /system/bin --nice-name=muawid_engine " + Engine.class.getName() + " " + arg + " 2>&1")) {
                toEngine = s.openOutputStream();
                BufferedReader in = new BufferedReader(new InputStreamReader(s.openInputStream(), StandardCharsets.UTF_8));
                try {
                    for (String l; why == null && (l = in.readLine()) != null; ) {
                        if (l.startsWith("P ")) {
                            byte[] d = Base64.getDecoder().decode(l.substring(2).trim());
                            shot = BitmapFactory.decodeByteArray(d, 0, d.length);
                        } else if (l.startsWith("S ")) {
                            JSONObject j = new JSONObject(l.substring(2));
                            String st = j.optString("state");
                            int n = j.optInt("count");
                            if (!Logic.running(st)) { state = st; why = j.optString("msg") + (n > 0 ? " (المحاولات: " + n + ")" : ""); }
                            else {
                                real = j.optLong("real"); late = j.optBoolean("late"); attempts = n;
                                say(describe(st, n, j.optInt("next")));
                            }
                        } else if (!l.trim().isEmpty()) stray = l.trim();
                    }
                } catch (IOException ignored) { /* انقطع المجرى */ }
            }
            if (why == null) why = "انقطع الاتصال. تأكد من بقاء الواي فاي متصلًا. " + stray;
        } catch (Throwable t) {
            why = t.getMessage() == null ? t.toString() : t.getMessage();
        } finally {
            toEngine = null;
            try { Adb.get(this).disconnect(); } catch (Throwable ignored) {}
            if (turnedOn) try { Adb.setWireless(this, false); } catch (RuntimeException ignored) {}
        }
        String st = state, w = why;
        h.post(() -> finish(st, w));
    }

    private void say(String s) {
        h.post(() -> {
            if (finished) return;
            line = s;
            // الإشعار مرة في الثانية على الأكثر مهما قصر الزمن: أندرويد يرفض التحديث المتلاحق، والبطارية أولى
            long left = noted + 1000 - SystemClock.elapsedRealtime();
            h.removeCallbacks(post);
            if (left <= 0) post.run(); else h.postDelayed(post, left);
        });
    }

    private long noted;
    private final Runnable post = () -> {
        if (finished) return;
        noted = SystemClock.elapsedRealtime();
        nm.notify(1, note());
    };

    @Override public void onCreate() {
        nm = getSystemService(NotificationManager.class);
        sp = getSharedPreferences("s", MODE_PRIVATE);
        nm.createNotificationChannel(new NotificationChannel("run", "حالة التشغيل", NotificationManager.IMPORTANCE_LOW));
        NotificationChannel a = new NotificationChannel("alert", "تعليق أو توقف", NotificationManager.IMPORTANCE_HIGH);
        a.enableVibration(true);
        a.setVibrationPattern(new long[]{0, 600, 300, 600, 300, 900});
        a.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build());
        nm.createNotificationChannel(a);
        NotificationChannel ok = new NotificationChannel("accepted", "قبول الطلب", NotificationManager.IMPORTANCE_HIGH);
        ok.enableVibration(true);
        ok.setVibrationPattern(new long[]{0, 200, 120, 200, 120, 200});
        ok.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build());
        nm.createNotificationChannel(ok);
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (i != null && STOP.equals(i.getAction())) {
            if (!started) { stopSelf(); return START_NOT_STICKY; }
            retry.stop = true;
            if (toEngine != null) send("stop");
            else if (!finished) finish("stopped", "أوقفته أنت.");
            return START_NOT_STICKY;
        }
        if (started) return START_NOT_STICKY;
        started = true;
        shot = null; real = 0; attempts = 0; late = jumping = false;
        line = "جارٍ التشغيل…";
        startForeground(1, note(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        running = true;
        wake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "muawid:run");
        wake.acquire((sp.getInt("max", 60) + 5) * 60_000L);
        hidden = sp.getBoolean("hidden", true);
        jump = !hidden && sp.getBoolean("jump", false);
        // المخفي هو الأساسي؛ لو مش جاهز (بلا اقتران أو بلا واي فاي) يكمّل بالقفز تحت الغطاء بدل ما يوقف
        if (hidden && !hiddenReady(this) && ClickService.self != null) {
            hidden = false; jump = true; fellBack = true;
            fallback = !wifi(this) ? "لا يوجد واي فاي، فأكمل بالقفز تحت الغطاء" : "الطريقة المخفية لم تُجهَّز بعد، فأكمل بالقفز تحت الغطاء";
        } else fallback = "";
        new Thread(hidden ? this::session : this::visibleSession, "session").start();
        return START_NOT_STICKY;
    }

    private String of() {
        int t = sp.getInt("tries", 0);
        return t > 0 ? " من " + t : "";
    }

    private Notification note() {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, RunnerService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, "run").setSmallIcon(R.drawable.ic_note).setContentTitle("مُعاوِد يعمل")
                .setContentText(line).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
                .addAction(new Notification.Action.Builder(null, "إيقاف", stop).build()).build();
    }

    private PendingIntent target() {
        Intent t = getPackageManager().getLaunchIntentForPackage(sp.getString("pkg", ""));
        if (t == null) t = new Intent(this, MainActivity.class);
        return PendingIntent.getActivity(this, 2, t.setPackage(null), PendingIntent.FLAG_IMMUTABLE);
    }

    private void finish(String state, String why) {
        if (finished) return;
        finished = true;
        line = why;
        // يُحفظ آخر معدّل فعلي ليظهر عند اختيار الزمن
        if (real > 0) sp.edit().putLong("real", real).putInt("real_for", interval(sp)).putBoolean("real_late", late).putBoolean("real_jump", jump).apply();
        nm.cancel(5);
        if (!"stopped".equals(state)) {
            String title;
            switch (state) {
                case "accepted": title = "✅ قُبل الطلب"; break;
                case "changed": title = "تغيّرت الشاشة، راجع الطلب"; break;
                case "stuck": title = "⚠️ التطبيق معلّق"; break;
                case "limit": title = "اكتمل عدد المحاولات"; break;
                case "timeout": title = "انتهت المدة"; break;
                default: title = "توقف مُعاوِد";
            }
            nm.notify(2, new Notification.Builder(this, "accepted".equals(state) ? "accepted" : "alert").setSmallIcon(R.drawable.ic_note)
                    .setContentTitle(title).setContentText(why)
                    .setStyle(new Notification.BigTextStyle().bigText(why)).setAutoCancel(true)
                    .setCategory(Notification.CATEGORY_ALARM)
                    .setContentIntent(target()).build());
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override public void onDestroy() {
        finished = true; running = false; shot = null;
        h.removeCallbacksAndMessages(null);
        retry.stop = true;
        // إغلاق الاتصال يوقف المحرّك ويعيد التطبيق إلى الشاشة، ثم يطفئ التصحيح اللاسلكي لو شعّلناه
        if (hidden) io.execute(() -> { try { Adb.get(this).disconnect(); } catch (Throwable ignored) {} });
        if (wake != null && wake.isHeld()) wake.release();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
