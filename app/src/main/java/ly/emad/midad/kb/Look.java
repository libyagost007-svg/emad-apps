package ly.emad.midad.kb;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.core.Prefs;
import ly.emad.midad.theme.Col;
import ly.emad.midad.theme.KTheme;
import ly.emad.midad.theme.Painter;
import ly.emad.midad.theme.Themes;

/** Keyboard colours. Setting {@code theme} = "" → the default «مِداد» look (light grey like Gboard in light mode, dark in dark
 *  mode, blue accent chosen in setting {@code accent}); a theme id → that built-in theme ({@link #theme} + {@link #painter} draw keys, background, popups, bar).
 *  A key's own colours (KeyDef.bg / fg, from the key editor) win over the theme for that key only. */
public final class Look {
    public final boolean dark;
    public final int bg, key, cmdKey, keyText, cmdText, hint, pressed, shadow, accent, accentText, popup, popupSel, popupText,
            barText, barSep, lens, lensText, barAccent, popupSelText;
    public final float density;
    /** 3.1.4: the theme «تمام» (id {@link #TAMAM}): the Tamam keyboard's sizes and colours (TamamGeo). */
    public final boolean tamam;
    public static final String TAMAM = "tamam";
    /** مِداد's font (setting {@code font}): plain and bold. */
    public final android.graphics.Typeface font, fontBold;
    /** The theme in use, or null for the default look. */
    public final KTheme theme;
    /** Draws the theme (null for the default look). Main thread only. */
    public final Painter painter;
    private final String stateKey;
    private final List<WeakReference<View>> views = new ArrayList<>();
    private final List<WeakReference<Bg>> bgs = new ArrayList<>();

    /** The default look (no theme). */
    public Look(Context c) { this(c, null); }

    /** The look chosen in src (setting {@code theme}); null src = default look. */
    public Look(Context c, Prefs.Src src) {
        density = c.getResources().getDisplayMetrics().density;
        String id = src == null ? "" : src.s(Prefs.THEME, "");
        // 3.1.2, his words «خلي خط السابق … نقصد تغيير خط اعدادات التطبيق»: the keys keep the phone's font as 3.1 drew
        // them; «خط مِداد» is for the settings pages only
        font = android.graphics.Typeface.DEFAULT;
        fontBold = android.graphics.Typeface.DEFAULT_BOLD;
        int blue = ly.emad.midad.core.Style.accent(src);
        tamam = TAMAM.equals(id);
        KTheme t = null;
        try { if (!tamam) t = Themes.resolve(c, id); } catch (Throwable ignored) { }
        theme = t;
        stateKey = t == null ? "" : Themes.stateKey(c, id);
        if (t != null) {
            painter = new Painter(t, density, this::redraw);
            dark = t.dark;
            bg = t.bg | 0xFF000000;
            key = t.keyBody(KTheme.ROLE_LETTER, 1, 0);
            cmdKey = t.keyBody(KTheme.ROLE_FN, 1, 0);
            keyText = t.label(KTheme.ROLE_LETTER, 1, 0);
            cmdText = t.label(KTheme.ROLE_FN, 1, 0);
            hint = t.hint(KTheme.ROLE_LETTER, 1, 0);
            pressed = Col.over(t.keyPressed, bg);
            shadow = Col.darken(bg, 0.25f);
            accent = Col.over(t.accent, bg);
            accentText = Col.readable(t.accentText, accent, 4.5);
            popup = t.popupBg();
            popupText = t.popupText();
            popupSel = t.selectedBg();
            popupSelText = t.selectedText();
            barText = t.barText();
            barAccent = t.barAccent();
            barSep = Col.alpha(barText, 0.25f);
            lens = popup;
            lensText = popupText;
            return;
        }
        painter = null;
        // «تمام» is a light theme like his screenshot, in the day and at night
        dark = !tamam && (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        if (tamam) {
            bg = TamamGeo.BG;
            key = TamamGeo.KEY;
            cmdKey = TamamGeo.FN_KEY;
            keyText = TamamGeo.TEXT;
            cmdText = TamamGeo.TEXT;
            hint = TamamGeo.HINT_COL;
            pressed = TamamGeo.PRESSED;
            shadow = TamamGeo.SHADOW_COL;
            accent = blue;
            accentText = 0xFFFFFFFF;
            popup = 0xFFFFFFFF;
            popupSel = blue;
            popupText = TamamGeo.TEXT;
            barText = 0xFF2A2C30;
            barSep = 0xFFB9BDC4;
            lens = 0xFFFFFFFF;
            lensText = TamamGeo.TEXT;
        } else if (dark) {
            bg = 0xFF1B1C1F;
            key = 0xFF3A3C41;
            cmdKey = 0xFF2B2D31;
            keyText = 0xFFF1F3F4;
            cmdText = 0xFFE3E5E8;
            hint = 0xFF9AA0A6;
            pressed = 0xFF55585E;
            shadow = 0xFF111214;
            accent = blue;
            accentText = 0xFFFFFFFF;
            popup = 0xFF44474D;
            popupSel = blue;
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
            accent = blue;
            accentText = 0xFFFFFFFF;
            popup = 0xFFFFFFFF;
            popupSel = blue;
            popupText = 0xFF1F2023;
            barText = 0xFF2A2C30;
            barSep = 0xFFC9CED6;
            lens = 0xFFFFFFFF;
            lensText = 0xFF1F2023;
        }
        barAccent = accent;
        popupSelText = accentText;
    }

    public float dp(float v) { return v * density; }

    /** True when a theme (not the default look) draws the keyboard. */
    public boolean themed() { return theme != null; }

    /** A field started in app pkg: true when the theme would now resolve differently (day/night, time of day, the app's colour
     *  for «لون التطبيق») so the keyboard should build a new Look. */
    public boolean outdated(Context c, Prefs.Src src, String pkg) {
        Themes.targetPackage = pkg;
        String id = src.s(Prefs.THEME, "");
        if (theme == null) return id != null && !id.isEmpty() && Themes.exists(c, id);
        return !Themes.stateKey(c, id).equals(stateKey);
    }

    // ================================================================== default look
    /** Command keys (delete, enter, shift, ?123 …) are a little darker than letter keys. */
    public int keyBg(KeyDef k) {
        if (k.bg != 0) return k.bg;
        if (k.isCmd() && !Cmd.SPACE.equals(k.cmd) && !Cmd.TASHKEEL.equals(k.cmd)
                && !(tamam && Cmd.TATWEEL.equals(k.cmd))) return cmdKey;
        return key;
    }

    /** Text colour of a key in the default look: the key's own, else the look's (made readable on a key colour of its own). */
    public int keyFg(KeyDef k) {
        if (k.fg != 0) return k.fg;
        int c = k.isCmd() ? cmdText : keyText;
        if (k.bg != 0) c = Col.readable(c, Col.over(k.bg, bg), KTheme.LABEL_MIN);
        return c;
    }

    // ================================================================== surfaces
    /** {background, key, keyText, accent} for panels (opaque colours). */
    public int[] colors() { return new int[]{bg, key, keyText, accent}; }

    /** Background of the whole keyboard (bar + keys): a colour, or the theme's background (picture, glow, animated scene). */
    public Drawable background() {
        if (painter == null) return new ColorDrawable(bg);
        Bg d = new Bg(painter);
        bgs.add(new WeakReference<>(d));
        return d;
    }

    /** Views drawn with this look (redrawn when a theme picture finished loading in the background). */
    public void track(View v) { views.add(new WeakReference<>(v)); }

    private void redraw() {
        for (WeakReference<View> r : views) { View v = r.get(); if (v != null) v.invalidate(); }
        for (WeakReference<Bg> r : bgs) { Bg d = r.get(); if (d != null) d.invalidateSelf(); }
    }

    /** a → b by t (0..1), each channel. */
    public static int blend(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int r = 0;
        for (int sh = 0; sh <= 24; sh += 8) {
            int x = (a >>> sh) & 255, y = (b >>> sh) & 255;
            r |= (Math.round(x + (y - x) * t) & 255) << sh;
        }
        return r;
    }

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

    /** The theme background as a drawable; animated scenes redraw at ~30 fps only while visible. */
    private static final class Bg extends Drawable {
        private final Painter p;
        private final RectF r = new RectF();
        private boolean ticking;
        private final Runnable tick = () -> { ticking = false; invalidateSelf(); };

        Bg(Painter p) { this.p = p; }

        @Override public void draw(Canvas c) {
            r.set(getBounds());
            if (r.isEmpty()) return;
            p.drawBackground(c, r, SystemClock.uptimeMillis());
            if (p.t.animatedBackground() && isVisible() && !ticking) {
                ticking = true;
                scheduleSelf(tick, SystemClock.uptimeMillis() + 33);
            }
        }

        @Override public boolean setVisible(boolean visible, boolean restart) {
            boolean changed = super.setVisible(visible, restart);
            if (!visible && ticking) { unscheduleSelf(tick); ticking = false; }
            if (visible) invalidateSelf();
            return changed;
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }
}
