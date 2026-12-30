package ly.emad.darb;

import android.app.*;
import android.content.*;
import android.graphics.drawable.Icon;
import android.media.*;
import android.os.*;

/** A call from the other side of the ride: it rings the way the phone is set, over the lock screen too, and it is the one place that changes the phone's audio and puts it back. */
final class Call {
    static final int NOTE = 14; static String id = "", name = "", side = ""; static boolean on, speaker;
    private static final Handler h = new Handler(Looper.getMainLooper()); private static Ringtone tone; private static Vibrator vib; private static AudioFocusRequest focus; private static PowerManager.WakeLock near; private static Context app;
    private static final Runnable late = () -> quiet(app), watch = Call::watch;

    static void channels(Context c) {
        NotificationManager m = c.getSystemService(NotificationManager.class); NotificationChannel q = new NotificationChannel("call", "مكالمات المشوار", NotificationManager.IMPORTANCE_HIGH); q.setSound(null, null); q.enableVibration(false); q.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC); m.createNotificationChannel(q);
        // when «Do not disturb» is on, only Android knows whether this may ring, so the notification itself rings and Android decides
        NotificationChannel r = new NotificationChannel("callr", "مكالمات المشوار، أثناء عدم الإزعاج", NotificationManager.IMPORTANCE_HIGH); r.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE), usage()); r.enableVibration(true); r.setVibrationPattern(new long[]{0, 900, 700}); r.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC); m.createNotificationChannel(r);
    }
    private static AudioAttributes usage() { return new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(); }

    /** the page and the service may both bring the same call: one ring */
    static void ring(Context c, String k, String who, String sd) {
        app = c.getApplicationContext(); if (k.isEmpty()) { quiet(app); return; } if (on || k.equals(id)) return; quiet(app); AudioManager am = app.getSystemService(AudioManager.class); id = k; name = who; side = sd;
        if (am.getMode() == AudioManager.MODE_IN_CALL) { act(app, "busy"); id = ""; return; }   // he is on a phone call: the other side hears that at once
        boolean seen = Link.get(app).seen, dnd = app.getSystemService(NotificationManager.class).getCurrentInterruptionFilter() > NotificationManager.INTERRUPTION_FILTER_ALL; int mode = am.getRingerMode();
        if (!seen) show(dnd); if (!dnd || seen) {
            if (mode != AudioManager.RINGER_MODE_SILENT && !dnd) { vib = app.getSystemService(Vibrator.class); if (vib != null) vib.vibrate(VibrationEffect.createWaveform(new long[]{0, 900, 700}, 0), usage()); }
            if (mode == AudioManager.RINGER_MODE_NORMAL && !dnd) try { tone = RingtoneManager.getRingtone(app, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)); if (tone != null) { tone.setAudioAttributes(usage()); if (Build.VERSION.SDK_INT >= 28) tone.setLooping(true); tone.play(); } } catch (RuntimeException ignored) { }
        }
        h.removeCallbacks(late); h.postDelayed(late, 45_000);
    }

    private static void show(boolean dnd) {
        PendingIntent open = go("show", 21), yes = go("yes", 22), no = PendingIntent.getService(app, 23, new Intent(app, Work.class).setAction("callno"), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT); String t = "r".equals(side) ? "السائق يتصل بك، داخل دَرب" : "الراكب يتصل بك، داخل دَرب";
        for (int k = 0; k < 2; k++) {
            Notification.Builder b = new Notification.Builder(app, dnd ? "callr" : "call").setSmallIcon(R.drawable.ic_note).setColor(0xff7a1a40).setContentTitle(name).setContentText(t).setCategory(Notification.CATEGORY_CALL).setOngoing(true).setVisibility(Notification.VISIBILITY_PUBLIC).setContentIntent(open).setFullScreenIntent(open, true).setTimeoutAfter(45_000);
            if (k == 0 && Build.VERSION.SDK_INT >= 31) b.setStyle(Notification.CallStyle.forIncomingCall(new Person.Builder().setName(name).setImportant(true).build(), no, yes));
            else b.addAction(new Notification.Action.Builder((Icon) null, "ارفض", no).build()).addAction(new Notification.Action.Builder((Icon) null, "رد", yes).build());
            Notification n = b.build(); if (dnd) n.flags |= Notification.FLAG_INSISTENT; try { app.getSystemService(NotificationManager.class).notify(NOTE, n); return; } catch (RuntimeException ignored) { }
        }
    }
    private static PendingIntent go(String k, int q) { return PendingIntent.getActivity(app, q, new Intent(app, MainActivity.class).putExtra("call", k).putExtra("side", side).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT); }

    /** no more ringing, whatever the reason */
    static void quiet(Context c) { if (c == null) return; app = c.getApplicationContext(); h.removeCallbacks(late); id = ""; if (tone != null) { try { tone.stop(); } catch (RuntimeException ignored) { } tone = null; } if (vib != null) { vib.cancel(); vib = null; } app.getSystemService(NotificationManager.class).cancel(NOTE); }

    /** pressed on the notification, or decided by the phone: the screens do it when they are there, the connection itself when they are not */
    static void act(Context c, String k) { MainActivity a = MainActivity.now; String was = id; if (a != null && a.calls(k)) return; if (!was.isEmpty()) Link.get(c).send("{\"id\":0,\"op\":\"callno\",\"a\":{\"id\":\"" + was + "\",\"why\":\"" + ("busy".equals(k) ? "busy" : "") + "\"}}"); quiet(c); }

    /** the phone's audio for a call; `false` puts everything back, and may be said any number of times */
    static void voice(Context c, boolean o, boolean sp) {
        app = c.getApplicationContext(); AudioManager am = app.getSystemService(AudioManager.class); boolean was = on; on = o; speaker = sp; h.removeCallbacks(watch);
        if (!o) { if (was) { hold(false); if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice(); else am.setSpeakerphoneOn(false); am.setMode(AudioManager.MODE_NORMAL); if (focus != null) { am.abandonAudioFocusRequest(focus); focus = null; } Work.again(); } return; }
        if (!was) { focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).build(); am.requestAudioFocus(focus); am.setMode(AudioManager.MODE_IN_COMMUNICATION); Work.again(); }
        if (Build.VERSION.SDK_INT >= 31) { AudioDeviceInfo d = pick(am, sp ? new int[]{AudioDeviceInfo.TYPE_BUILTIN_SPEAKER} : new int[]{AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE}); if (d != null) am.setCommunicationDevice(d); } else am.setSpeakerphoneOn(sp);
        hold(!sp && !ear(app)); h.postDelayed(watch, 1500);
    }
    private static AudioDeviceInfo pick(AudioManager am, int[] k) { for (int t : k) for (AudioDeviceInfo d : am.getAvailableCommunicationDevices()) if (d.getType() == t) return d; return null; }
    /** a headset or the car's own hands-free is connected */
    static boolean ear(Context c) { AudioManager am = c.getSystemService(AudioManager.class); if (Build.VERSION.SDK_INT >= 31) return pick(am, new int[]{AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET}) != null; return am.isWiredHeadsetOn() || am.isBluetoothScoOn(); }
    private static void hold(boolean b) { if (b) { PowerManager p = app.getSystemService(PowerManager.class); if (near == null && p.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) near = p.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "darb:call"); if (near != null && !near.isHeld()) near.acquire(3_600_000); } else if (near != null && near.isHeld()) near.release(); }
    /** an ordinary phone call was answered in the middle: ours ends, and the other side is told why */
    private static void watch() { if (!on) return; if (app.getSystemService(AudioManager.class).getMode() == AudioManager.MODE_IN_CALL) { act(app, "gsm"); return; } h.postDelayed(watch, 1500); }
}
