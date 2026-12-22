package ly.emad.cards;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.SoundPool;

/** صوت «تأكيد مصرفي»: نقرة لكل حرف ونغمة تأكيد في الآخر. يسكت إذا الجوال صامت أو اهتزاز. */
final class Sounds {
    private final SoundPool pool;
    private final int tick, confirm, coin, marimba, vaultClick, vaultLock;
    private final AudioManager am;

    Sounds(Context c) {
        pool = new SoundPool.Builder().setMaxStreams(6).setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
        tick = pool.load(c, R.raw.tick, 1);
        confirm = pool.load(c, R.raw.confirm, 1);
        coin = pool.load(c, R.raw.coin, 1);
        marimba = pool.load(c, R.raw.marimba, 1);
        vaultClick = pool.load(c, R.raw.vault_click, 1);
        vaultLock = pool.load(c, R.raw.vault_lock, 1);
        am = c.getSystemService(AudioManager.class);
    }

    private boolean audible() {
        return am == null || am.getRingerMode() == AudioManager.RINGER_MODE_NORMAL;
    }

    void tick() { if (audible()) pool.play(tick, .35f, .35f, 1, 0, 0.92f + (float) Math.random() * 0.16f); }

    void confirm() { if (audible()) pool.play(confirm, .55f, .55f, 1, 0, 1f); }

    /** نقرة عملة لكل حرف/صف. */
    void coin() { if (audible()) pool.play(coin, .45f, .45f, 1, 0, 0.94f + (float) Math.random() * 0.12f); }

    /** نقرة عملة أعلى نبرة للمعة الصف. */
    void coinShine() { if (audible()) pool.play(coin, .3f, .3f, 1, 0, 1.5f); }

    /** نغمة مارِمبا لظهور علامة التأكيد. */
    void marimba() { if (audible()) pool.play(marimba, .7f, .7f, 1, 0, 1f); }

    /** نقرة قرص الخزنة: مع كل صف يدخل في قائمة الاستعلام. */
    void vaultClick() { if (audible()) pool.play(vaultClick, .55f, .55f, 1, 0, 0.97f + (float) Math.random() * 0.06f); }

    /** «طَق» قفل الخزنة: لما تستقر القائمة. */
    void vaultLock() { if (audible()) pool.play(vaultLock, .6f, .6f, 1, 0, 1f); }

    void release() { pool.release(); }
}
