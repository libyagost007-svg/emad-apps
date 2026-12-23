package ly.ledger.app;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import androidx.core.app.NotificationCompat;
import androidx.core.app.Person;

import org.json.JSONObject;

/**
 * Keeps a call alive when the user leaves the app or locks the screen (Android silences the microphone
 * of apps in the background otherwise), shows the ongoing-call notification with a Hang up button,
 * and cleans the audio up whatever way the call ends.
 */
public class CallService extends Service {
    static final String ACTION_HEARTBEAT = "hb", ACTION_STOP = "stop";
    static final long WATCHDOG_MS = 20_000;
    private static volatile boolean running; private static volatile String currentId;
    private static volatile long lastBeat;
    private final Handler h = new Handler(Looper.getMainLooper());
    private String callId, name; private boolean video;

    public static boolean isRunning() { return running; }
    public static String currentId() { return currentId; }

    public static void start(Context c, String id, String name, boolean video) {
        lastBeat = System.currentTimeMillis();
        Intent i = new Intent(c, CallService.class).putExtra("id", id).putExtra("name", name).putExtra("video", video);
        try { c.startForegroundService(i); } catch (Exception e) { LedgerApplication.saveCrash(c, e); }
    }

    public static void heartbeat() { lastBeat = System.currentTimeMillis(); }

    public static void stop(Context c) {
        CallAudio.end(c);
        if (running) c.startService(new Intent(c, CallService.class).setAction(ACTION_STOP));
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) { shutdown(); return START_NOT_STICKY; }
        if (intent == null) { shutdown(); return START_NOT_STICKY; }
        callId = intent.getStringExtra("id"); name = intent.getStringExtra("name"); video = intent.getBooleanExtra("video", false);
        Notification n = notification();
        int type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
        if (video && checkSelfPermission(android.Manifest.permission.CAMERA) == 0) type |= ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA;
        try {
            if (Build.VERSION.SDK_INT >= 30) startForeground(Notify.id("ongoing", "call"), n, type);
            else startForeground(Notify.id("ongoing", "call"), n);
        } catch (Exception e) { LedgerApplication.saveCrash(this, e); stopSelf(); return START_NOT_STICKY; }
        running = true; currentId = callId; lastBeat = System.currentTimeMillis();
        h.removeCallbacksAndMessages(null);
        h.postDelayed(this::watchdog, 5_000);
        return START_NOT_STICKY;
    }

    private Notification notification() {
        String who = name == null || name.isEmpty() ? "مكالمة" : name;
        PendingIntent open = PendingIntent.getActivity(this, 11, new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent hang = PendingIntent.getBroadcast(this, 12, new Intent(this, ActionReceiver.class).setAction(ActionReceiver.HANG_UP).putExtra("id", callId),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new NotificationCompat.Builder(this, Notify.CH_ONGOING).setSmallIcon(R.drawable.ic_stat).setOngoing(true)
                .setContentTitle(who).setContentText(video ? "مكالمة فيديو جارية" : "مكالمة صوتية جارية").setUsesChronometer(true)
                .setCategory(NotificationCompat.CATEGORY_CALL).setContentIntent(open)
                .setStyle(NotificationCompat.CallStyle.forOngoingCall(new Person.Builder().setName(who).build(), hang)).build();
    }

    /** If the call screen stops reporting (WebView gone, app frozen), end the call and give the audio back. */
    private void watchdog() {
        if (!running) return;
        if (System.currentTimeMillis() - lastBeat > WATCHDOG_MS) { endRemote(this, callId); shutdown(); return; }
        h.postDelayed(this::watchdog, 5_000);
    }

    /** Tells the other side the call is over, when the app itself can no longer do it. */
    static void endRemote(Context c, String id) {
        if (id == null || !Session.has(c)) return;
        new Thread(() -> {
            try { Session.patch(c, "calls/" + id, new JSONObject().put("status", "ended").put("endedAt", System.currentTimeMillis())); }
            catch (Exception ignored) { }
        }).start();
    }

    private void shutdown() {
        h.removeCallbacksAndMessages(null);
        CallAudio.end(this);
        running = false; currentId = null;
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    /** Swiped away from recents during a call: end it properly instead of leaving the phone in call mode. */
    @Override public void onTaskRemoved(Intent rootIntent) {
        endRemote(this, callId);
        shutdown();
        super.onTaskRemoved(rootIntent);
    }

    @Override public void onDestroy() { CallAudio.end(this); running = false; currentId = null; h.removeCallbacksAndMessages(null); super.onDestroy(); }
    @Override public IBinder onBind(Intent i) { return null; }
}
