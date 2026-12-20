package ly.emad.rasad;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.speech.tts.TextToSpeech;

import java.util.Locale;

/** الإشارتان: صوت + اهتزاز + إشعار. الضياع والعودة مختلفان في كل شيء. */
final class Alerts {
    static final String CH_WATCH = "watch", CH_ALERT = "alert";
    static final int ID_WATCH = 1, ID_ALERT = 2;

    // الضياع: ثلاث نبضات طويلة. العودة: نبضتان قصيرتان.
    static final long[] VIB_LOSS = {0, 450, 180, 450, 180, 450};
    static final long[] VIB_RESTORE = {0, 90, 110, 90};

    private static TextToSpeech tts;
    private static boolean ttsReady, ttsArabic;
    private static final Handler H = new Handler(Looper.getMainLooper());

    static void channels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        NotificationChannel w = new NotificationChannel(CH_WATCH, "المراقبة المستمرة", NotificationManager.IMPORTANCE_LOW);
        w.setShowBadge(false);
        nm.createNotificationChannel(w);
        // الصوت يشغّله رَصَد نفسه، فالقناة صامتة حتى لا يتكرر الصوت
        NotificationChannel a = new NotificationChannel(CH_ALERT, "ضياع وعودة التغطية", NotificationManager.IMPORTANCE_HIGH);
        a.setSound(null, null);
        a.enableVibration(false);
        nm.createNotificationChannel(a);
    }

    static void warmUp(Context c) {
        if (tts != null) return;
        tts = new TextToSpeech(c.getApplicationContext(), status -> {
            ttsReady = status == TextToSpeech.SUCCESS;
            if (ttsReady) {
                int r = tts.setLanguage(new Locale("ar"));
                ttsArabic = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED;
            }
        });
    }

    static boolean voiceAvailable() { return ttsReady && ttsArabic; }

    static void lost(Context c, String line, boolean emergency) {
        String say = "ضاعت التغطية عن " + line;
        signal(c, Tones.loss(), VIB_LOSS, say);
        notify(c, "ضاعت التغطية — " + line, emergency ? "مكالمات الطوارئ فقط" : "لا توجد خدمة", true);
    }

    static void restored(Context c, String line, long durMs) {
        String d = Diagnosis.dur(durMs);
        signal(c, Tones.restore(), VIB_RESTORE, "رجعت التغطية إلى " + line);
        notify(c, "رجعت التغطية — " + line, "بعد انقطاع " + d, false);
    }

    static void test(Context c, boolean loss) {
        if (loss) signal(c, Tones.loss(), VIB_LOSS, "ضاعت التغطية. هذه تجربة");
        else signal(c, Tones.restore(), VIB_RESTORE, "رجعت التغطية. هذه تجربة");
    }

    private static void signal(Context c, short[] pcm, long[] vib, String speech) {
        int mode = Store.sound(c);
        boolean alarm = Store.alarmStream(c);
        if (Store.vibrate(c)) vibrate(c, vib);
        long toneMs = 0;
        if (mode != Store.SOUND_VOICE || !voiceAvailable()) toneMs = play(pcm, alarm);
        if (mode != Store.SOUND_TONE && voiceAvailable()) {
            H.postDelayed(() -> speak(speech, alarm), toneMs + 150);
        }
    }

    /** يشغّل الصوت ويعيد مدته بالمللي ثانية. */
    static long play(short[] pcm, boolean alarm) {
        try {
            AudioAttributes aa = new AudioAttributes.Builder()
                    .setUsage(alarm ? AudioAttributes.USAGE_ALARM : AudioAttributes.USAGE_NOTIFICATION_EVENT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
            AudioFormat af = new AudioFormat.Builder().setSampleRate(Tones.RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build();
            AudioTrack t = new AudioTrack.Builder().setAudioAttributes(aa).setAudioFormat(af)
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.length * 2).build();
            t.write(pcm, 0, pcm.length);
            t.play();
            long ms = pcm.length * 1000L / Tones.RATE;
            H.postDelayed(() -> { try { t.release(); } catch (RuntimeException ignored) { } }, ms + 500);
            return ms;
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private static void speak(String s, boolean alarm) {
        if (tts == null) return;
        tts.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(alarm ? AudioAttributes.USAGE_ALARM : AudioAttributes.USAGE_NOTIFICATION_EVENT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
        tts.speak(s, TextToSpeech.QUEUE_ADD, null, "rasad" + System.nanoTime());
    }

    private static void vibrate(Context c, long[] pattern) {
        try {
            Vibrator v = c.getSystemService(Vibrator.class);
            if (v != null && v.hasVibrator()) v.vibrate(VibrationEffect.createWaveform(pattern, -1));
        } catch (RuntimeException ignored) { }
    }

    static PendingIntent open(Context c) {
        Intent i = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(c, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static void notify(Context c, String title, String text, boolean loss) {
        try {
            Notification n = new Notification.Builder(c, CH_ALERT)
                    .setSmallIcon(R.drawable.ic_stat)
                    .setColor(loss ? Ui.RED : Ui.GREEN)
                    .setContentTitle(title).setContentText(text)
                    .setContentIntent(open(c)).setAutoCancel(true)
                    .setCategory(Notification.CATEGORY_STATUS)
                    .build();
            c.getSystemService(NotificationManager.class).notify(ID_ALERT, n);
        } catch (RuntimeException ignored) { }
    }

    static Notification watching(Context c, String text, boolean bad) {
        return new Notification.Builder(c, CH_WATCH)
                .setSmallIcon(R.drawable.ic_stat)
                .setColor(bad ? Ui.RED : Ui.GOLD2)
                .setContentTitle(bad ? "رَصَد — انقطاع الآن" : "رَصَد يراقب التغطية")
                .setContentText(text)
                .setContentIntent(open(c)).setOngoing(true).setOnlyAlertOnce(true)
                .build();
    }
}
