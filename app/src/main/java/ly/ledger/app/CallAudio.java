package ly.ledger.app;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Build;
import android.os.PowerManager;

import java.util.List;

/**
 * The one place that changes the phone's audio for a call, and the one place that puts it back.
 * end() is idempotent and runs on every way a call can finish: hang-up, failure, logout,
 * the app being closed or swiped away, and the watchdog when the call screen stops answering.
 */
public final class CallAudio {
    private static boolean active;
    private static AudioFocusRequest focus;
    private static PowerManager.WakeLock proximity;

    private CallAudio() {}

    public static synchronized boolean isActive() { return active; }

    public static synchronized void begin(Context c) {
        AudioManager am = c.getSystemService(AudioManager.class);
        if (am == null) return;
        if (!active) {
            focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).build();
            am.requestAudioFocus(focus);
        }
        am.setMode(AudioManager.MODE_IN_COMMUNICATION);
        active = true;
    }

    /** speaker=true: loudspeaker. false: earpiece, or a Bluetooth / wired headset when one is connected. */
    public static synchronized void route(Context c, boolean speaker) {
        AudioManager am = c.getSystemService(AudioManager.class);
        if (am == null) return;
        if (!active) begin(c);
        if (Build.VERSION.SDK_INT >= 31) {
            AudioDeviceInfo pick = null;
            List<AudioDeviceInfo> devs = am.getAvailableCommunicationDevices();
            int[] order = speaker ? new int[]{AudioDeviceInfo.TYPE_BUILTIN_SPEAKER}
                    : new int[]{AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE};
            for (int t : order) { for (AudioDeviceInfo d : devs) if (d.getType() == t) { pick = d; break; } if (pick != null) break; }
            if (pick != null) am.setCommunicationDevice(pick);
        } else {
            am.setSpeakerphoneOn(speaker);
        }
    }

    public static synchronized void proximity(Context c, boolean on) {
        PowerManager pm = c.getSystemService(PowerManager.class);
        if (pm == null) return;
        if (on) {
            if (proximity == null) proximity = pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "ledger:call_proximity");
            if (!proximity.isHeld()) proximity.acquire(3 * 60 * 60 * 1000L);
        } else if (proximity != null && proximity.isHeld()) {
            proximity.release();
        }
    }

    /** Puts the phone's audio back exactly as it was before the call. Safe to call any number of times. */
    public static synchronized void end(Context c) {
        AudioManager am = c.getSystemService(AudioManager.class);
        proximity(c, false);
        if (am == null) { active = false; return; }
        if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice();
        else am.setSpeakerphoneOn(false);
        am.setMode(AudioManager.MODE_NORMAL);
        if (focus != null) { am.abandonAudioFocusRequest(focus); focus = null; }
        active = false;
    }
}
