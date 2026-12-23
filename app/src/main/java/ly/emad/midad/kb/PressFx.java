package ly.emad.midad.kb;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** How strongly each key shows its press right now (0..1), for the press effect and its speed (his words: «تاثيرات الضغط على
 *  الازرار» and «سرعة ظهور تاثير الضغط علي الحرف»). The press grows in over {@link #ms} and fades out over the same time after
 *  the finger leaves. Typing never waits for it: the key acts as before, only the drawing follows. Pure (unit-tested). */
public final class PressFx {
    /** Effects in the settings; "dark" is the 3.0 look and the default. */
    public static final String[] EFFECTS = {"dark", "glow", "grow", "ripple", "lift", "none"};
    public static final String[] NAMES = {"تغميق", "توهّج ذهبي", "تكبير خفيف", "موجة", "رفعة", "بدون"};
    /** Base time of the effect at 100 %. */
    public static final int BASE_MS = 90;

    public String effect = "dark";
    public int ms = BASE_MS;

    private final Map<Integer, long[]> keys = new HashMap<>(); // key → {downAt, upAt, amountAtUp×1000}

    /** Speed in percent (25..300): more = faster. */
    public void setSpeed(int pct) {
        int p = Math.max(25, Math.min(300, pct));
        ms = Math.round(BASE_MS * 100f / p);
    }

    public void setEffect(String e) {
        effect = "dark";
        for (String x : EFFECTS) if (x.equals(e)) effect = e;
    }

    /** Called each frame with the keys pressed now. */
    public void update(List<Integer> pressed, long now) {
        for (Integer k : pressed) {
            long[] s = keys.get(k);
            if (s == null || s[1] != 0) keys.put(k, new long[]{now, 0, 0});
        }
        for (Map.Entry<Integer, long[]> e : keys.entrySet()) {
            long[] s = e.getValue();
            if (s[1] == 0 && !pressed.contains(e.getKey())) {
                s[2] = Math.round(rising(s, now) * 1000);
                s[1] = now;
            }
        }
        keys.values().removeIf(s -> s[1] != 0 && fading(s, now) <= 0f);
    }

    private float rising(long[] s, long now) { return ms <= 0 ? 1f : Math.min(1f, (now - s[0]) / (float) ms); }

    private float fading(long[] s, long now) {
        float at = s[2] / 1000f;
        return ms <= 0 ? 0f : Math.max(0f, at - (now - s[1]) / (float) ms);
    }

    /** 0..1: how much key i shows its press. */
    public float amount(int key, long now) {
        if ("none".equals(effect)) return 0f;
        long[] s = keys.get(key);
        if (s == null) return 0f;
        return s[1] == 0 ? rising(s, now) : fading(s, now);
    }

    /** Ripple progress 0..1 since the key went down (the circle keeps spreading after a quick tap). */
    public float spread(int key, long now) {
        long[] s = keys.get(key);
        if (s == null) return 1f;
        return Math.min(1f, (now - s[0]) / (float) Math.max(1, ms * 3));
    }

    /** True while some key is still animating (keep drawing frames). */
    public boolean busy(long now) {
        for (long[] s : keys.values()) {
            if (s[1] == 0 ? rising(s, now) < 1f : fading(s, now) > 0f) return true;
            if ("ripple".equals(effect) && (now - s[0]) < ms * 3L) return true;
        }
        return false;
    }

    public void clear() { keys.clear(); }
}
