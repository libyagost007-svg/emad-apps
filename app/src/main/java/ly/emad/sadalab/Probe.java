package ly.emad.sadalab;
import android.content.*; import android.media.*; import android.util.Log; import java.util.List;
/** يفتح AudioRecord بمصدر معيّن، ويسأل النظام نفسه: هل كتم هذا التسجيل؟ (isClientSilenced) */
public class Probe {
    static void log(String s) { Log.i("SADALAB", s); }
    static synchronized void run(Context ctx, String where, Intent in) {
        String tag = in.getStringExtra("tag"); int src = in.getIntExtra("src", 1);
        boolean comm = in.getBooleanExtra("comm", false); boolean params = in.getBooleanExtra("params", false);
        AudioManager am = ctx.getSystemService(AudioManager.class);
        int modeBefore = am.getMode(); int savedMode = modeBefore;
        if (params) { am.setParameters("INCALL_RECORDING_MODE=ON"); am.setParameters("VOICE_RECORDING_MODE=ON"); }
        if (comm) { try { am.setMode(AudioManager.MODE_IN_COMMUNICATION); } catch (Exception e) { log("setMode err " + e); } }
        int sr = 16000; int buf = Math.max(AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), 3200) * 2;
        String res; AudioRecord ar = null;
        try {
            ar = new AudioRecord(src, sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, buf);
            if (ar.getState() != AudioRecord.STATE_INITIALIZED) { res = "init=FAIL"; }
            else {
                ar.startRecording();
                short[] b = new short[sr / 10]; int peak = 0; long total = 0; String silenced = "notfound"; String cfgSrc = "-";
                long end = System.currentTimeMillis() + 3500; boolean asked = false; long t0 = System.currentTimeMillis();
                while (System.currentTimeMillis() < end) {
                    int n = ar.read(b, 0, b.length);
                    if (n < 0) { res = "readErr=" + n; break; }
                    total += n; for (int k = 0; k < n; k++) { int v = Math.abs(b[k]); if (v > peak) peak = v; }
                    if (!asked && System.currentTimeMillis() - t0 > 1200) {
                        asked = true;
                        List<AudioRecordingConfiguration> cs = am.getActiveRecordingConfigurations();
                        for (AudioRecordingConfiguration c : cs) if (c.getClientAudioSessionId() == ar.getAudioSessionId()) {
                            silenced = String.valueOf(c.isClientSilenced()); cfgSrc = String.valueOf(c.getClientAudioSource());
                        }
                        log("STATE tag=" + tag + " where=" + where + " src=" + src + " silenced=" + silenced + " recState=" + ar.getRecordingState() + " mode=" + am.getMode());
                    }
                }
                res = "init=OK silenced=" + silenced + " cfgSrc=" + cfgSrc + " peak=" + peak + " frames=" + total + " recState=" + ar.getRecordingState();
                ar.stop();
            }
        } catch (Throwable t) { res = "EXC=" + t.getClass().getSimpleName() + ":" + t.getMessage(); }
        finally { if (ar != null) ar.release(); }
        int modeDuring = am.getMode();
        if (comm) { try { am.setMode(savedMode); } catch (Exception ignore) {} }
        if (params) { am.setParameters("INCALL_RECORDING_MODE=OFF"); am.setParameters("VOICE_RECORDING_MODE=OFF"); }
        log("RESULT tag=" + tag + " where=" + where + " src=" + src + " comm=" + comm + " params=" + params + " modeBefore=" + modeBefore + " modeDuring=" + modeDuring + " " + res);
    }
    static void runAsync(Context ctx, String where, Intent in) { new Thread(() -> run(ctx, where, in)).start(); }
}
