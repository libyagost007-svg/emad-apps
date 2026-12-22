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

/** خدمة أمامية تشغّل حلقة المحاولة عبر «إمكانية الوصول» وتعرض الحالة وتنبّه عند الانتهاء. بلا ADB ولا تصحيح لاسلكي. */
public class RunnerService extends Service {
    static final String STOP = "stop";
    static volatile boolean running;
    static volatile String line = "";

    private final Handler h = new Handler(Looper.getMainLooper());
    private NotificationManager nm;
    private PowerManager.WakeLock wake;
    private SharedPreferences sp;
    private final Retry retry = new Retry();
    private boolean started, warned, jump;
    private long pausedAt;
    private volatile boolean finished;

    /** بلا خيارات مطور: التطبيق ظاهر في نافذة عائمة أو نصف الشاشة. */
    private void visibleSession() {
        String[] r;
        ClickService c = ClickService.self;
        try {
            if (c == null) throw new Exception("فعّل إذن «إمكانية الوصول» لمُعاوِد من الخطوة 1.");
            c.keepAwake(true);
            r = retry.loop(c.screen(sp.getString("pkg", ""), sp.getString("comp", ""), sp.getString("busy", MainActivity.BUSY),
                    sp.getString("button", MainActivity.BUTTON), this::tickVisible, jump, retry), true, sp.getString("accept", MainActivity.ACCEPT),
                    Math.max(3, sp.getInt("interval", 20)) * 1000L, sp.getInt("max", 60) * 60_000L, sp.getInt("tries", 0));
        } catch (Throwable t) {
            r = new String[]{"error", t.getMessage() == null ? t.toString() : t.getMessage()};
        } finally { if (c != null) c.keepAwake(false); }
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
        String t = describe(st, retry.count, Math.max(0, (retry.nextAt - now) / 1000));
        if (!t.equals(line)) say(t);
    }

    private String describe(String st, int n, long next) {
        switch (st) {
            case "waiting": return "المحاولات: " + n + of() + " • التالية بعد " + next + " ث";
            case "checking": return "المحاولات: " + n + of() + " • بانتظار الرد…";
            case "ready": return "بانتظار ظهور رسالة الانشغال…";
            case "paused":
                if (!jump) return "متوقف مؤقتًا: أظهر التطبيق في نافذة عائمة أو نصف الشاشة.";
                ClickService cs = ClickService.self;
                if (cs != null && !cs.usable()) return "المحاولات: " + n + of() + " • الشاشة مطفأة أو مقفولة: يكمل لما تفتحها";
                return "المحاولات: " + n + of() + " • في الخلفية، التالية بعد " + next + " ث";
            default: return "جارٍ التشغيل…";
        }
    }

    private void say(String s) {
        h.post(() -> { if (!finished) { line = s; nm.notify(1, note()); } });
    }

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
            if (!finished) finish("stopped", "أوقفته أنت.");
            return START_NOT_STICKY;
        }
        if (started) return START_NOT_STICKY;
        started = true;
        line = "جارٍ التشغيل…";
        startForeground(1, note(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        running = true;
        wake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "muawid:run");
        wake.acquire((sp.getInt("max", 60) + 5) * 60_000L);
        jump = sp.getBoolean("jump", false);
        new Thread(this::visibleSession, "session").start();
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
        finished = true; running = false;
        h.removeCallbacksAndMessages(null);
        retry.stop = true;
        if (wake != null && wake.isHeld()) wake.release();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
