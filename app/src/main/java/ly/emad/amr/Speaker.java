package ly.emad.amr;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.Locale;
import java.util.UUID;

/** الصوت: قراءة الكلام بالعربي (بدون نت بصوت الجهاز) ونغمات خفيفة. */
final class Speaker {
    private static TextToSpeech tts;
    private static boolean ready, arabic;
    private static final Handler H = new Handler(Looper.getMainLooper());

    private Speaker() {}

    static void warm(Context c) {
        if (tts != null) return;
        tts = new TextToSpeech(c.getApplicationContext(), status -> {
            ready = status == TextToSpeech.SUCCESS;
            if (ready) {
                int r = tts.setLanguage(new Locale("ar"));
                arabic = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED;
                tts.setSpeechRate(1.05f);
            }
        });
    }

    static boolean hasArabic() { return ready && arabic; }

    /** يقرا الجملة، وبعد ما يكمل (أو لو ما فيش صوت) ينادي done. */
    static void say(Context c, String text, Runnable done) {
        warm(c);
        final boolean[] fired = {false};
        Runnable once = () -> { if (!fired[0]) { fired[0] = true; if (done != null) done.run(); } };
        if (text == null || text.isEmpty()) { H.post(once); return; }
        // لو المحرك مش جاهز بعد، نستنى شوية
        long wait = ready ? 0 : 900;
        H.postDelayed(() -> {
            if (!ready || tts == null) { once.run(); return; }
            String id = UUID.randomUUID().toString();
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String u) { }
                @Override public void onDone(String u) { if (id.equals(u)) H.post(once); }
                @Override public void onError(String u) { if (id.equals(u)) H.post(once); }
            });
            Bundle b = new Bundle();
            b.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1f);
            int r = tts.speak(text, TextToSpeech.QUEUE_FLUSH, b, id);
            if (r != TextToSpeech.SUCCESS) { once.run(); return; }
            // حد أقصى عشان ما نعلقش لو المحرك ما بلغش
            H.postDelayed(once, 2500 + text.length() * 110L);
        }, wait);
    }

    static void stop() { if (tts != null) try { tts.stop(); } catch (RuntimeException ignored) { } }

    // ------------------------------------------------ نغمات

    static final int START = 0, EXECUTE = 1, DONE = 2, CANCEL = 3, FAIL = 4;

    /** نغمة قصيرة ناعمة (جرس) تتولد بالكود. */
    static void chime(Context c, int kind) {
        if (!Prefs.on(c, Prefs.SOUNDS)) return;
        double[][] notes;
        switch (kind) {
            case START: notes = new double[][]{{880, 90}, {1318.5, 140}}; break;
            case EXECUTE: notes = new double[][]{{1318.5, 80}, {987.8, 80}, {1568, 160}}; break;
            case DONE: notes = new double[][]{{1046.5, 90}, {1568, 200}}; break;
            case FAIL: notes = new double[][]{{392, 160}, {311, 220}}; break;
            default: notes = new double[][]{{987.8, 90}, {659.3, 160}};
        }
        new Thread(() -> play(notes), "chime").start();
    }

    private static void play(double[][] notes) {
        int rate = 44100;
        int total = 0;
        for (double[] n : notes) total += (int) (rate * n[1] / 1000);
        short[] buf = new short[total + rate / 20];
        int pos = 0;
        for (double[] n : notes) {
            int len = (int) (rate * n[1] / 1000);
            for (int i = 0; i < len; i++) {
                double t = i / (double) rate;
                double env = Math.min(1, i / (rate * 0.006)) * Math.exp(-t * 9);
                double v = Math.sin(2 * Math.PI * n[0] * t) * 0.7 + Math.sin(2 * Math.PI * n[0] * 2 * t) * 0.18;
                buf[pos + i] += (short) (v * env * 9000);
            }
            pos += len;
        }
        try {
            AudioTrack at = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(buf.length * 2).setTransferMode(AudioTrack.MODE_STATIC).build();
            at.write(buf, 0, buf.length);
            at.play();
            Thread.sleep(buf.length * 1000L / rate + 50);
            at.release();
        } catch (Exception ignored) { }
    }
}
