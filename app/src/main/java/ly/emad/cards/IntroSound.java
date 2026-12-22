package ly.emad.cards;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;

/** صوت الدخول السينمائي، متزامن مع تجمّع الشعار. يسكت لو الجوال صامت أو اهتزاز. */
final class IntroSound {
    private static MediaPlayer mp;

    private IntroSound() {}

    static void play(Context c) {
        AudioManager am = c.getSystemService(AudioManager.class);
        if (am != null && am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) return;
        try {
            if (mp != null) mp.release();
            mp = MediaPlayer.create(c.getApplicationContext(), R.raw.intro_cine, new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(), 0);
            if (mp == null) return;
            mp.setVolume(.112f, .112f); // أقل بـ30% من 8.1
            mp.setOnCompletionListener(p -> { p.release(); if (mp == p) mp = null; });
            mp.start();
        } catch (Exception ignored) { }
    }
}
