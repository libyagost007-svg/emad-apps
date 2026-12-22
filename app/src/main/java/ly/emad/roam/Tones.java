package ly.emad.roam;

import android.content.Context;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;

/**
 * تنبيهات رَصَد: صوتان مختلفان تمامًا — هابط عند فقدان التغطية، صاعد عند عودتها.
 * يُشغَّل على مجرى المنبّه ليُسمع، مع اهتزاز مميّز لكل حالة.
 */
final class Tones {
    private static final Handler H = new Handler(Looper.getMainLooper());

    static void loss(Context c) { alert(c, true); }
    static void back(Context c) { alert(c, false); }

    /** يشغّل الصوت و/أو الاهتزاز حسب الخيارين المنفصلين. */
    static void alert(Context c, boolean loss) {
        if (MonitorStore.vibrateOn(c)) vibrate(c, loss);
        if (MonitorStore.soundOn(c)) playTones(loss);
    }

    private static void vibrate(Context c, boolean loss) {
        try {
            Vibrator v = c.getSystemService(Vibrator.class);
            if (v == null || !v.hasVibrator()) return;
            long[] t = loss ? new long[]{0, 220, 120, 220} : new long[]{0, 90, 80, 90, 80, 90};
            v.vibrate(VibrationEffect.createWaveform(t, -1));
        } catch (RuntimeException ignored) { }
    }

    /** نغمتان هابطتان للفقدان، وثلاث صاعدة للعودة — سهلتا التمييز دون النظر للهاتف. */
    private static void playTones(boolean loss) {
        try {
            final ToneGenerator tg = new ToneGenerator(AudioManager.STREAM_ALARM, 100);
            final int[] seq = loss
                    ? new int[]{ToneGenerator.TONE_SUP_ERROR, ToneGenerator.TONE_CDMA_LOW_L}
                    : new int[]{ToneGenerator.TONE_PROP_BEEP, ToneGenerator.TONE_PROP_BEEP2, ToneGenerator.TONE_CDMA_HIGH_L};
            play(tg, seq, 0, loss ? 320 : 180);
        } catch (RuntimeException ignored) { }
    }

    private static void play(ToneGenerator tg, int[] seq, int i, int dur) {
        if (i >= seq.length) { H.postDelayed(() -> { try { tg.release(); } catch (RuntimeException ignored) { } }, dur + 150); return; }
        try { tg.startTone(seq[i], dur); } catch (RuntimeException ignored) { }
        H.postDelayed(() -> play(tg, seq, i + 1, dur), dur + 60);
    }
}
