package ly.emad.midad.kb;

import android.content.Context;
import android.content.res.Configuration;

/** Keyboard colours: light grey like Gboard in light mode, dark in dark mode; gold accent (the app's accent). */
public final class Look {
    public final boolean dark;
    public final int bg, key, cmdKey, keyText, cmdText, hint, pressed, shadow, accent, accentText, popup, popupSel, popupText,
            barText, barSep, lens, lensText;
    public final float density;

    public Look(Context c) {
        density = c.getResources().getDisplayMetrics().density;
        dark = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        if (dark) {
            bg = 0xFF1B1C1F;
            key = 0xFF3A3C41;
            cmdKey = 0xFF2B2D31;
            keyText = 0xFFF1F3F4;
            cmdText = 0xFFE3E5E8;
            hint = 0xFF9AA0A6;
            pressed = 0xFF55585E;
            shadow = 0xFF111214;
            accent = 0xFFD4AF37;
            accentText = 0xFF1B1C1F;
            popup = 0xFF44474D;
            popupSel = 0xFFD4AF37;
            popupText = 0xFFF1F3F4;
            barText = 0xFFE8EAED;
            barSep = 0xFF3A3C41;
            lens = 0xFF2E3035;
            lensText = 0xFFF1F3F4;
        } else {
            bg = 0xFFE4E7EB;
            key = 0xFFFFFFFF;
            cmdKey = 0xFFC9CED6;
            keyText = 0xFF1F2023;
            cmdText = 0xFF2A2C30;
            hint = 0xFF7A7F87;
            pressed = 0xFFB8BEC7;
            shadow = 0xFFA9AEB6;
            accent = 0xFFB8892B;
            accentText = 0xFFFFFFFF;
            popup = 0xFFFFFFFF;
            popupSel = 0xFFB8892B;
            popupText = 0xFF1F2023;
            barText = 0xFF2A2C30;
            barSep = 0xFFC9CED6;
            lens = 0xFFFFFFFF;
            lensText = 0xFF1F2023;
        }
    }

    public float dp(float v) { return v * density; }

    /** Command keys (delete, enter, shift, ?123 …) are a little darker than letter keys. */
    public int keyBg(KeyDef k) {
        if (k.bg != 0) return k.bg;
        if (k.isCmd() && !Cmd.SPACE.equals(k.cmd) && !Cmd.TASHKEEL.equals(k.cmd)) return cmdKey;
        return key;
    }

    public int keyFg(KeyDef k) {
        if (k.fg != 0) return k.fg;
        return k.isCmd() ? cmdText : keyText;
    }

    /** {background, key, keyText, accent} for panels. */
    public int[] colors() { return new int[]{bg, key, keyText, accent}; }

    /** A darker (or, on dark colours, lighter) shade of c for the pressed state. */
    public static int pressedOf(int c) {
        int a = c >>> 24, r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        float lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f;
        float f = lum > 0.5f ? 0.82f : 1.35f;
        r = Math.min(255, Math.round(r * f + (f > 1 ? 12 : 0)));
        g = Math.min(255, Math.round(g * f + (f > 1 ? 12 : 0)));
        b = Math.min(255, Math.round(b * f + (f > 1 ? 12 : 0)));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
