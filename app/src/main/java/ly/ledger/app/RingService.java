package ly.ledger.app;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.VibrationEffect;
import android.os.Vibrator;

import androidx.core.app.NotificationCompat;
import androidx.core.app.Person;

import org.json.JSONObject;

/**
 * Rings for an incoming call while the app is closed or in the background, like WhatsApp:
 * full-screen call screen on a locked phone, call notification with Answer / Decline otherwise.
 * Stops by itself when the caller hangs up, when another device answers, or after 45 seconds.
 */
public class RingService extends Service {
    public static final String EXTRA_ID = "callId", EXTRA_MODE = "callMode", EXTRA_NAME = "callerName";
    public static final String ACTION_STOP = "ly.ledger.RING_STOP";
    public static final String ACTION_RING_ENDED = "ly.ledger.RING_ENDED";
    static final long RING_MS = 45_000, POLL_MS = 2_000;

    static volatile String ringingId;
    private Ringtone ringtone; private Vibrator vibrator; private ToneGenerator waitTone;
    private HandlerThread thread; private Handler bg; private long startedAt; private String callId, caller; private boolean byPhone;

    /** Called from the push. Falls back to an insistent notification when Android does not let the service start. */
    public static String start(Context c, String id, String mode, String name) {
        if (id == null || id.isEmpty()) return "none";
        if (id.equals(ringingId)) return "ring";                                         // the page and the push both bring the same call: one ring
        if (CallService.isRunning()) { if (id.equals(CallService.currentId())) return "none"; markBusy(c, id); return "busy"; }   // already in a call: the caller hears «busy»
        Intent i = new Intent(c, RingService.class).putExtra(EXTRA_ID, id).putExtra(EXTRA_MODE, mode).putExtra(EXTRA_NAME, name);
        // Not allowed for a normal-priority push (exception), nor when the app is «Restricted» in the battery settings (refused silently: null).
        try { if (!backgroundRestricted(c) && c.startForegroundService(i) != null) return "ring"; } catch (Exception ignored) { }
        fallback(c, id, mode, name);
        return "fallback";
    }

    static boolean backgroundRestricted(Context c) {
        try { return !MainActivity.isForeground() && c.getSystemService(android.app.ActivityManager.class).isBackgroundRestricted(); } catch (Exception e) { return false; }
    }

    /** Without the service: a call notification that keeps ringing by itself until he touches it, the call ends, or 45 seconds pass. */
    static void fallback(Context c, String id, String mode, String name) {
        Notification n = builder(c, id, mode, name, Notify.CH_RING_SOUND, true).build();
        n.flags |= Notification.FLAG_INSISTENT;
        fallbackId = id;
        try { c.getSystemService(NotificationManager.class).notify(Notify.id("call", id), n); } catch (SecurityException ignored) { }
    }
    private static volatile String fallbackId;

    /** Runs on the push thread while the fallback rings, so it stops when the caller hangs up or another phone answers. */
    static void watchFallback(Context c, String id, String name) {
        long end = android.os.SystemClock.elapsedRealtime() + RING_MS;
        while (id.equals(fallbackId)) {
            android.os.SystemClock.sleep(POLL_MS);
            String st = "ringing"; boolean over = android.os.SystemClock.elapsedRealtime() > end;
            if (!over && Session.has(c)) try { JSONObject d = Session.get(c, "calls/" + id, 4000); st = d == null ? "missing" : d.optString("status"); } catch (Exception ignored) { }
            if (!id.equals(fallbackId)) return;                                    // answered or declined here
            if (over || !("ringing".equals(st) || "preparing".equals(st))) {
                stop(c, id);
                c.sendBroadcast(new Intent(ACTION_RING_ENDED).setPackage(c.getPackageName()).putExtra(EXTRA_ID, id));
                if (over || !("active".equals(st) || "declined".equals(st))) Notify.missed(c, id, name);
                return;
            }
        }
    }

    public static void stop(Context c, String id) {
        c.getSystemService(NotificationManager.class).cancel(Notify.id("call", id));
        if (id != null && id.equals(fallbackId)) fallbackId = null;
        if (id != null && id.equals(ringingId)) c.startService(new Intent(c, RingService.class).setAction(ACTION_STOP));
    }

    static void markBusy(Context c, String id) {
        new Thread(() -> { try { Session.patch(c, "calls/" + id, new JSONObject().put("status", "busy").put("endedAt", System.currentTimeMillis())); } catch (Exception ignored) { } }).start();
    }

    static NotificationCompat.Builder builder(Context c, String id, String mode, String name, String channel, boolean insistentFallback) {
        String who = name == null || name.isEmpty() ? "مدير الحسابات" : name;
        Intent full = new Intent(c, IncomingCallActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION)
                .putExtra(EXTRA_ID, id).putExtra(EXTRA_MODE, mode).putExtra(EXTRA_NAME, who);
        PendingIntent fullPi = PendingIntent.getActivity(c, Notify.id("full", id), full, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent answer = PendingIntent.getActivity(c, Notify.id("answer", id), MainActivity.callIntent(c, id, mode, who, "accept"),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent decline = PendingIntent.getBroadcast(c, Notify.id("decline", id),
                new Intent(c, ActionReceiver.class).setAction(ActionReceiver.DECLINE).putExtra(EXTRA_ID, id).putExtra(EXTRA_MODE, mode).putExtra(EXTRA_NAME, who),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder b = new NotificationCompat.Builder(c, channel).setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(who).setContentText("video".equals(mode) ? "مكالمة فيديو · دفتر الحسابات" : "مكالمة صوتية · دفتر الحسابات")
                .setCategory(NotificationCompat.CATEGORY_CALL).setPriority(NotificationCompat.PRIORITY_MAX)
                .setOngoing(true).setAutoCancel(false).setFullScreenIntent(fullPi, true).setContentIntent(fullPi)
                .setTimeoutAfter(RING_MS).setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setStyle(NotificationCompat.CallStyle.forIncomingCall(new Person.Builder().setName(who).setImportant(true).build(), decline, answer));
        if (insistentFallback) b.setOnlyAlertOnce(false);
        return b;
    }

    private int lastStart;
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        lastStart = startId;
        if (intent != null && ACTION_STOP.equals(intent.getAction())) { finish(false); return START_NOT_STICKY; }
        if (intent == null) { stopSelf(); return START_NOT_STICKY; }
        String before = callId; boolean same = before != null && before.equals(intent.getStringExtra(EXTRA_ID));   // the page and the push at the same moment
        if (before != null && !same) {                                  // the caller hung up and called again at once: the new call takes the place of the old one
            silence(); getSystemService(NotificationManager.class).cancel(Notify.id("call", before));
            sendBroadcast(new Intent(ACTION_RING_ENDED).setPackage(getPackageName()).putExtra(EXTRA_ID, before));
        }
        callId = intent.getStringExtra(EXTRA_ID); caller = intent.getStringExtra(EXTRA_NAME);
        String mode = intent.getStringExtra(EXTRA_MODE);
        // Do Not Disturb: only Android knows whether this caller may ring, so the notification itself rings and Android decides. Otherwise we ring.
        byPhone = getSystemService(NotificationManager.class).getCurrentInterruptionFilter() > NotificationManager.INTERRUPTION_FILTER_ALL;
        Notification n = builder(this, callId, mode, caller, byPhone ? Notify.CH_RING_SOUND : Notify.CH_RING, byPhone).build();
        if (byPhone) n.flags |= Notification.FLAG_INSISTENT;
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(Notify.id("call", callId), n, ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL);
            else startForeground(Notify.id("call", callId), n);
        } catch (Exception e) { LedgerApplication.saveCrash(this, e); fallback(this, callId, mode, caller); callId = null; stopSelf(startId); return START_NOT_STICKY; }
        if (same) return START_NOT_STICKY;                       // already ringing for it
        ringingId = callId; startedAt = System.currentTimeMillis();
        alert();
        if (thread == null) { thread = new HandlerThread("ring-poll"); thread.start(); bg = new Handler(thread.getLooper()); }
        bg.removeCallbacksAndMessages(null);
        bg.postDelayed(this::poll, 300);                       // the first check at once: the caller may have hung up already
        return START_NOT_STICKY;
    }

    /** Rings the way the phone is set: ring + vibrate, vibrate only, silent, Do Not Disturb, or a soft beep during another call. */
    private void alert() {
        AudioManager am = getSystemService(AudioManager.class);
        int mode = am.getRingerMode();
        boolean inOtherCall = am.getMode() == AudioManager.MODE_IN_CALL || am.getMode() == AudioManager.MODE_IN_COMMUNICATION;
        if (byPhone || mode == AudioManager.RINGER_MODE_SILENT) return;
        if (inOtherCall) {
            try { waitTone = new ToneGenerator(AudioManager.STREAM_VOICE_CALL, 60); waitTone.startTone(ToneGenerator.TONE_SUP_CALL_WAITING, 3000); } catch (Exception ignored) { }
            return;
        }
        vibrator = getSystemService(Vibrator.class);
        if (vibrator != null) vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 900, 700}, 0),
                new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build());
        if (mode == AudioManager.RINGER_MODE_NORMAL) {
            ringtone = RingtoneManager.getRingtone(this, RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_RINGTONE));
            if (ringtone == null) ringtone = RingtoneManager.getRingtone(this, android.provider.Settings.System.DEFAULT_RINGTONE_URI);
            if (ringtone != null) {
                ringtone.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
                ringtone.setLooping(true); ringtone.play();
            }
        }
    }

    /** Do Not Disturb: rings only when the user lets calls from anyone through. */
    static boolean dndBlocksCalls(NotificationManager nm) {
        int f = nm.getCurrentInterruptionFilter();
        if (f == NotificationManager.INTERRUPTION_FILTER_ALL || f == NotificationManager.INTERRUPTION_FILTER_UNKNOWN) return false;
        if (f != NotificationManager.INTERRUPTION_FILTER_PRIORITY) return true;
        try {
            NotificationManager.Policy p = nm.getNotificationPolicy();
            return (p.priorityCategories & NotificationManager.Policy.PRIORITY_CATEGORY_CALLS) == 0
                    || p.priorityCallSenders != NotificationManager.Policy.PRIORITY_SENDERS_ANY;
        } catch (Exception e) { return true; }
    }

    /** Checks the call every 2 seconds while ringing (only while ringing), so the ring stops when the caller hangs up. */
    private void poll() {
        String id = callId;
        if (id == null) return;
        if (System.currentTimeMillis() - startedAt > RING_MS) { Notify.missed(this, id, caller); finish(true); return; }
        try {
            if (Session.has(this)) {
                JSONObject d = Session.get(this, "calls/" + id);
                if (!id.equals(callId)) return;                                          // a newer call took over meanwhile, it has its own check
                String st = d == null ? "missing" : d.optString("status");
                if (!"ringing".equals(st) && !"preparing".equals(st)) {
                    if (!"active".equals(st) && !"declined".equals(st)) Notify.missed(this, id, caller);
                    finish(true); return;
                }
            }
        } catch (Exception ignored) { }                                                  // no network: keep ringing until the 45 s end
        if (bg != null && id.equals(callId)) bg.postDelayed(this::poll, POLL_MS);
    }

    private void silence() {
        if (ringtone != null) { try { ringtone.stop(); } catch (Exception ignored) { } ringtone = null; }
        if (vibrator != null) { vibrator.cancel(); vibrator = null; }
        if (waitTone != null) { waitTone.release(); waitTone = null; }
    }

    private void finish(boolean tellScreen) {
        silence();
        if (bg != null) bg.removeCallbacksAndMessages(null);
        String id = callId; ringingId = null; callId = null;
        if (id != null) getSystemService(NotificationManager.class).cancel(Notify.id("call", id));
        if (tellScreen || id != null) sendBroadcast(new Intent(ACTION_RING_ENDED).setPackage(getPackageName()).putExtra(EXTRA_ID, id));
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf(lastStart);                                     // a new call that is starting right now is not stopped with the old one
    }

    @Override public void onDestroy() {
        if (ringtone != null) try { ringtone.stop(); } catch (Exception ignored) { }
        if (vibrator != null) vibrator.cancel();
        if (thread != null) thread.quitSafely();
        ringingId = null;
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
