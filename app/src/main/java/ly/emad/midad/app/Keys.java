package ly.emad.midad.app;

import java.util.LinkedHashMap;
import java.util.Map;

import ly.emad.midad.core.Prefs;

/** Every settings key of core/Prefs with its type and default (the default comments of Prefs, as values). A profile is a copy of
 *  all of them; the draft and the profiles only ever touch these keys. Pure Java (unit-tested). */
public final class Keys {
    private Keys() { }

    public static final int BOOL = 0, INT = 1, STR = 2;

    /** Name of the first profile («إعداداتي»). */
    public static final String DEFAULT_PROFILE = "إعداداتي";

    public static final class K {
        public final String key;
        public final int type;
        /** Default value (Boolean / Integer / String), or null = missing (phrases: missing means his one example). */
        public final Object def;
        K(String key, int type, Object def) { this.key = key; this.type = type; this.def = def; }
    }

    /** All keys in a stable order. {@link Prefs#PROFILE} is the name of the profile in use (kept outside the profile values). */
    public static final Map<String, K> ALL = new LinkedHashMap<>();

    static {
        s(Prefs.DESIGN, "");
        b(Prefs.NUMBER_ROW, true);
        s(Prefs.KEEP_FX, "1");
        b(Prefs.KEEP_FX_ALWAYS, false);
        b(Prefs.SYMBOL_HINTS, true);
        s(Prefs.LANG_SWITCH, "both");
        s(Prefs.LENS_SPEED, "calm");
        s(Prefs.LANGS, "ar,en");
        i(Prefs.SUG_COUNT, 3);
        b(Prefs.LY_EAST, true);
        b(Prefs.LY_WEST, true);
        b(Prefs.SUGGEST_FIX, true);
        b(Prefs.PREFIX_LEARN, true);
        b(Prefs.NEXT_WORD, true);
        b(Prefs.EMOJI_SUG, true);
        b(Prefs.SMART_TOUCH, false);
        b(Prefs.INLINE_AUTOFILL, true);
        b(Prefs.OTP_STRIP, true);
        b(Prefs.OTP_AUTO, true);
        s(Prefs.PHRASES, null);
        s(Prefs.CLIP_KEEP, "7d");
        i(Prefs.CLIP_MAX, 50);
        b(Prefs.CLIP_SCREENS, true);
        s(Prefs.PIC_KEEP, ly.emad.midad.clip.PicShelf.DEFAULT_KEEP);
        b(Prefs.CLIP_LAST_TOP, false);
        b(Prefs.CLIP_CHIP, true);
        b(Prefs.CLIP_SEARCH, true);
        for (String k : Prefs.CLIP_ACTS) b(k, true);
        // 3.1.6 (his «لما نحفظ تغيير يقولي لايوجد شي للحفظ»): these four were missing here, so the draft ignored their switches
        // and choices on the settings pages: the pills, the clipboard lock, the settings font and the app's colour.
        b(Prefs.EDIT_ROW, true);
        b(Prefs.CLIP_LOCK, false);
        s(Prefs.FONT, ly.emad.midad.core.Style.DEFAULT_FONT);
        s(Prefs.ACCENT, ly.emad.midad.core.Style.DEFAULT_ACCENT);
        s(Prefs.EMOJI_STYLE, "system");
        b(Prefs.PREVIEW, true);
        i(Prefs.PREVIEW_SPEED, 100);
        i(Prefs.LONG_MS, 350);
        i(Prefs.POPUP_SPEED, 100);
        s(Prefs.POPUP_EFFECT, "expand");
        s(Prefs.LANG_EFFECT, "slide");
        i(Prefs.LANG_SPEED, 100);
        s(Prefs.PRESS_EFFECT, "dark");
        i(Prefs.PRESS_SPEED, 100);
        b(Prefs.LENS, true);
        b(Prefs.FLOAT_TRANSLATE, false);
        s(Prefs.TRANSLATE_TO, "en");
        s(Prefs.TRANSLATE_DIR, null);
        b(Prefs.SOUND, false);
        b(Prefs.VIBRATE, true);
        s(Prefs.THEME, "");
        s(Prefs.TAMAM_PREV, null);
        s(Prefs.PROFILE, DEFAULT_PROFILE);
    }


    private static void s(String k, String d) { ALL.put(k, new K(k, STR, d)); }
    private static void i(String k, int d) { ALL.put(k, new K(k, INT, d)); }
    private static void b(String k, boolean d) { ALL.put(k, new K(k, BOOL, d)); }

    public static boolean known(String k) { return ALL.containsKey(k); }

    /** The value coerced to the key's type, or null when it can't be (wrong type / unknown key). */
    public static Object coerce(String k, Object v) {
        K d = ALL.get(k);
        if (d == null || v == null) return null;
        switch (d.type) {
            case BOOL:
                if (v instanceof Boolean) return v;
                if ("true".equals(String.valueOf(v))) return Boolean.TRUE;
                if ("false".equals(String.valueOf(v))) return Boolean.FALSE;
                return null;
            case INT:
                if (v instanceof Integer) return v;
                if (v instanceof Number) return ((Number) v).intValue();
                try { return Integer.parseInt(String.valueOf(v).trim()); } catch (NumberFormatException e) { return null; }
            default:
                return String.valueOf(v);
        }
    }
}
