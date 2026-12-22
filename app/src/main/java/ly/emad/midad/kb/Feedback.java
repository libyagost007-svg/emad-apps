package ly.emad.midad.kb;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.SoundPool;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;

import java.io.File;
import java.io.FileOutputStream;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import ly.emad.midad.core.Prefs;

/** Key haptics and our own synthesized click sounds (generated at runtime, nothing bundled). Owner: kb.
 *  Prefs: vibrate(true), vibrate_system(true unless vibrate_ms/strength set), vibrate_ms(8), vibrate_strength(60),
 *  vibrate_only_silent(false), sound(true), sound_style(0), sound_vol(13), muted(false), sound_events, vibrate_events. */
public final class Feedback {
    public static final String KEYS = "keys", FUNCTION = "function", TOOLBAR = "toolbar", SPACE = "space", ENTER = "enter", DELETE = "delete",
            DELETE_REPEAT = "delete_repeat", WORD_DELETE = "word_delete", AUTOCORRECT = "autocorrect", LONG_PRESS = "long_press";
    static final String DEF_SOUND = "keys,function,toolbar,space,enter,delete", DEF_VIB = "keys,function,toolbar,space,enter,delete,word_delete";
    /** Sound styles: 0 نقرة, 1 كاتبة, 2 فقاعة, 3 خشبي, 4 النظام, 5 آيفون. */
    public static final String[] STYLE_NAMES = {"نقرة", "كاتبة", "فقاعة", "خشبي", "النظام", "آيفون"};

    private final Context ctx;
    private final Vibrator vib;
    private final AudioManager am;
    private SoundPool pool;
    private final int[] ids = new int[3]; // normal, space, delete/enter
    private int loadedStyle = -1;
    private boolean vibrate, vSystem, onlySilent, sound, muted;
    private int vMs, vStrength, style, vol;
    private final Set<String> sEvents = new HashSet<>(), vEvents = new HashSet<>();
    private VibrationEffect effect;
    private VibrationAttributes attrs;

    public Feedback(Context c) {
        ctx = c;
        vib = c.getSystemService(Vibrator.class);
        am = c.getSystemService(AudioManager.class);
        reload();
    }

    public void reload() {
        vibrate = Prefs.b(ctx, "vibrate", true);
        boolean custom = Prefs.get(ctx).contains("vibrate_ms") || Prefs.get(ctx).contains("vibrate_strength");
        vSystem = Prefs.b(ctx, "vibrate_system", !custom);
        vMs = Math.max(1, Prefs.i(ctx, "vibrate_ms", 8));
        vStrength = Prefs.i(ctx, "vibrate_strength", 60);
        onlySilent = Prefs.b(ctx, "vibrate_only_silent", false);
        sound = Prefs.b(ctx, "sound", true);
        style = Prefs.i(ctx, "sound_style", 0);
        vol = Prefs.i(ctx, "sound_vol", 13);
        muted = Prefs.b(ctx, "muted", false);
        sEvents.clear(); vEvents.clear();
        for (String s : Prefs.s(ctx, "sound_events", DEF_SOUND).split(",")) sEvents.add(s.trim());
        for (String s : Prefs.s(ctx, "vibrate_events", DEF_VIB).split(",")) vEvents.add(s.trim());
        effect = null;
        try {
            if (vSystem) effect = VibrationEffect.createPredefined(vStrength < 40 ? VibrationEffect.EFFECT_TICK : vStrength < 80 ? VibrationEffect.EFFECT_CLICK : VibrationEffect.EFFECT_HEAVY_CLICK);
            else effect = VibrationEffect.createOneShot(vMs, vib != null && vib.hasAmplitudeControl() ? Math.max(1, Math.min(255, vStrength * 255 / 100)) : VibrationEffect.DEFAULT_AMPLITUDE);
            if (android.os.Build.VERSION.SDK_INT >= 33) attrs = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH);
        } catch (Throwable ignored) { }
        if (sound && style != 4 && style != loadedStyle) loadSounds();
    }

    public void setMuted(boolean m) { muted = m; }

    /** Plays haptic + click for an event id. */
    public void key(String event) {
        if (muted) return;
        if (vibrate && vEvents.contains(event)) vibrate();
        if (sound && sEvents.contains(event)) click(event);
    }

    public void vibrate() {
        if (vib == null || effect == null) return;
        if (onlySilent && am != null && am.getRingerMode() == AudioManager.RINGER_MODE_NORMAL) return;
        try {
            if (attrs != null && android.os.Build.VERSION.SDK_INT >= 33) vib.vibrate(effect, attrs);
            else vib.vibrate(effect);
        } catch (Throwable ignored) { }
    }

    private void click(String event) {
        if (am == null || am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) return;
        float v = Math.max(0.02f, Math.min(1f, vol / 100f));
        if (style == 4) {
            int fx = SPACE.equals(event) ? AudioManager.FX_KEYPRESS_SPACEBAR : DELETE.equals(event) ? AudioManager.FX_KEYPRESS_DELETE
                    : ENTER.equals(event) ? AudioManager.FX_KEYPRESS_RETURN : AudioManager.FX_KEYPRESS_STANDARD;
            am.playSoundEffect(fx, v);
            return;
        }
        if (pool == null) return;
        int i = SPACE.equals(event) ? 1 : (DELETE.equals(event) || ENTER.equals(event) || DELETE_REPEAT.equals(event)) ? 2 : 0;
        if (ids[i] != 0) pool.play(ids[i], v, v, 1, 0, 1f);
    }

    public void release() { if (pool != null) { pool.release(); pool = null; } loadedStyle = -1; }

    // ---------------------------------------------------------------- synthesis
    private void loadSounds() {
        try {
            if (pool == null) pool = new SoundPool.Builder().setMaxStreams(4).setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
            for (int v = 0; v < 3; v++) {
                File f = new File(ctx.getCacheDir(), "click1_" + style + "_" + v + ".wav");
                if (!f.exists()) writeWav(f, synth(style, v));
                ids[v] = pool.load(f.getAbsolutePath(), 1);
            }
            loadedStyle = style;
        } catch (Throwable ignored) { }
    }

    static final int RATE = 44100;

    /** Our own click sounds. variant 0 = letter, 1 = space (lower), 2 = delete/enter (deeper). */
    static short[] synth(int style, int variant) {
        float pitch = variant == 0 ? 1f : variant == 1 ? 0.82f : 0.7f;
        int n;
        float[] o;
        Random rnd = new Random(1234 + style * 10 + variant);
        switch (style) {
            case 1: { // typewriter: sharp noise strike + low body
                n = (int) (RATE * 0.045f); o = new float[n];
                float lp = 0;
                for (int i = 0; i < n; i++) {
                    float t = i / (float) RATE;
                    float noise = rnd.nextFloat() * 2 - 1;
                    lp += 0.55f * (noise - lp);
                    float hit = (noise - lp) * (float) Math.exp(-t * 260);
                    float body = (float) Math.sin(2 * Math.PI * 180 * pitch * t) * (float) Math.exp(-t * 90) * 0.6f;
                    o[i] = hit * 0.9f + body;
                }
                break;
            }
            case 2: { // bubble: quick rising sine
                n = (int) (RATE * 0.06f); o = new float[n];
                double ph = 0;
                for (int i = 0; i < n; i++) {
                    float t = i / (float) RATE;
                    double f = (520 + 2600 * t / 0.06) * pitch;
                    ph += 2 * Math.PI * f / RATE;
                    float env = (float) (Math.min(1, t / 0.003) * Math.exp(-t * 70));
                    o[i] = (float) Math.sin(ph) * env;
                }
                break;
            }
            case 3: { // wood: damped resonances
                n = (int) (RATE * 0.07f); o = new float[n];
                for (int i = 0; i < n; i++) {
                    float t = i / (float) RATE;
                    float a = (float) (Math.sin(2 * Math.PI * 720 * pitch * t) * Math.exp(-t * 85));
                    float b = (float) (Math.sin(2 * Math.PI * 1490 * pitch * t) * Math.exp(-t * 140)) * 0.5f;
                    float c = (float) (Math.sin(2 * Math.PI * 2780 * pitch * t) * Math.exp(-t * 260)) * 0.25f;
                    o[i] = (a + b + c) * (float) Math.min(1, t / 0.0008);
                }
                break;
            }
            case 5: { // iPhone-like crisp tick: very short band-passed click
                n = (int) (RATE * 0.02f); o = new float[n];
                float lp = 0, prev = 0;
                for (int i = 0; i < n; i++) {
                    float t = i / (float) RATE;
                    float noise = rnd.nextFloat() * 2 - 1;
                    lp += 0.35f * (noise - lp);
                    float hp = lp - prev; prev = lp;
                    float tone = (float) Math.sin(2 * Math.PI * 3200 * pitch * t) * 0.35f;
                    o[i] = (hp * 2.2f + tone) * (float) Math.exp(-t * 520);
                }
                break;
            }
            default: { // 0 click: soft filtered noise tap with a short tonal body
                n = (int) (RATE * 0.03f); o = new float[n];
                float lp = 0;
                for (int i = 0; i < n; i++) {
                    float t = i / (float) RATE;
                    float noise = rnd.nextFloat() * 2 - 1;
                    lp += 0.28f * (noise - lp);
                    float tone = (float) Math.sin(2 * Math.PI * 1150 * pitch * t) * 0.55f;
                    o[i] = (lp * 1.6f + tone) * (float) Math.exp(-t * 300);
                }
            }
        }
        float peak = 0;
        for (float v : o) peak = Math.max(peak, Math.abs(v));
        short[] s = new short[o.length];
        float g = peak > 0 ? 0.9f / peak : 0;
        for (int i = 0; i < o.length; i++) {
            float fade = i > o.length - 64 ? (o.length - i) / 64f : 1f;
            s[i] = (short) (o[i] * g * fade * 32767);
        }
        return s;
    }

    static void writeWav(File f, short[] pcm) throws Exception {
        int dataLen = pcm.length * 2;
        byte[] b = new byte[44 + dataLen];
        put(b, 0, "RIFF"); le32(b, 4, 36 + dataLen); put(b, 8, "WAVE"); put(b, 12, "fmt ");
        le32(b, 16, 16); le16(b, 20, 1); le16(b, 22, 1); le32(b, 24, RATE); le32(b, 28, RATE * 2); le16(b, 32, 2); le16(b, 34, 16);
        put(b, 36, "data"); le32(b, 40, dataLen);
        for (int i = 0; i < pcm.length; i++) le16(b, 44 + i * 2, pcm[i]);
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(b); }
    }

    private static void put(byte[] b, int at, String s) { for (int i = 0; i < 4; i++) b[at + i] = (byte) s.charAt(i); }
    private static void le32(byte[] b, int at, int v) { b[at] = (byte) v; b[at + 1] = (byte) (v >> 8); b[at + 2] = (byte) (v >> 16); b[at + 3] = (byte) (v >> 24); }
    private static void le16(byte[] b, int at, int v) { b[at] = (byte) v; b[at + 1] = (byte) (v >> 8); }
}
