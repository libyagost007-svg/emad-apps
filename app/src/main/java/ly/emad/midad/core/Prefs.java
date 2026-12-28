package ly.emad.midad.core;

import android.content.Context;
import android.content.SharedPreferences;

/** مِداد 3: every setting lives in one SharedPreferences file "midad3" (2.x used "settings"; it is never read).
 *  Keys and defaults: see docs/m3/SPEC.md §Settings. Read through a {@link Src} so the app's live test keyboard can see unsaved values. */
public final class Prefs {
    private Prefs() { }

    public static final String FILE = "midad3";

    public static SharedPreferences get(Context c) { return c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE); }

    /** A read-only view of the settings. {@link #real(Context)} reads the saved file; the app's draft reads unsaved edits first. */
    public interface Src {
        String s(String k, String d);
        int i(String k, int d);
        boolean b(String k, boolean d);
    }

    public static Src real(Context c) {
        final SharedPreferences p = get(c);
        return new Src() {
            @Override public String s(String k, String d) { try { return p.getString(k, d); } catch (ClassCastException e) { return d; } }
            @Override public int i(String k, int d) { try { return p.getInt(k, d); } catch (ClassCastException e) { return d; } }
            @Override public boolean b(String k, boolean d) { try { return p.getBoolean(k, d); } catch (ClassCastException e) { return d; } }
        };
    }

    public static boolean b(Context c, String k, boolean d) { return real(c).b(k, d); }
    public static int i(Context c, String k, int d) { return real(c).i(k, d); }
    public static String s(Context c, String k, String d) { return real(c).s(k, d); }

    public static void put(Context c, String k, Object v) {
        SharedPreferences.Editor e = get(c).edit();
        putRaw(e, k, v);
        e.apply();
    }

    public static void putRaw(SharedPreferences.Editor e, String k, Object v) {
        if (v == null) e.remove(k);
        else if (v instanceof Boolean) e.putBoolean(k, (Boolean) v);
        else if (v instanceof Integer) e.putInt(k, (Integer) v);
        else e.putString(k, String.valueOf(v));
    }

    // ---------------------------------------------------------------- keys (all of them; nothing else is stored)
    public static final String DESIGN = "design";                 // JSON of the keyboard design (kb.Design), "" = built-in default
    public static final String KEEP_FX = "keep_fx";               // "1" (default) .. "12": the effect while a saved number or password is typed
    public static final String KEEP_FX_ALWAYS = "keep_fx_always"; // bool, default false: shown even with the phone's animations taken off
    public static final String NUMBER_ROW = "number_row";         // bool, default true
    public static final String SYMBOL_HINTS = "symbol_hints";     // bool, default true: corner symbols on Arabic letters
    public static final String LANG_SWITCH = "lang_switch";       // "both" (default) | "swipe" | "key"
    public static final String LANGS = "langs";                   // "ar,en" (default) | "ar"
    public static final String SUG_COUNT = "sug_count";           // int 1..7, default 3
    public static final String LY_EAST = "ly_east";               // bool true
    public static final String LY_WEST = "ly_west";               // bool true
    public static final String SUGGEST_FIX = "suggest_fix";       // bool true: the right spelling is offered in the bar (3.1.16; before it «autocorrect» replaced the word)
    public static final String PREFIX_LEARN = "prefix_learn";     // bool true
    public static final String NEXT_WORD = "next_word";           // bool true  3.1.15 the next word, learned from the sentences he writes
    public static final String EMOJI_SUG = "emoji_sug";           // bool true  3.1.6 emoji and flags in the bar
    public static final String INLINE_AUTOFILL = "inline_autofill"; // bool true 3.1.6 the phone's autofill suggestions in the bar
    public static final String OTP_STRIP = "otp_strip";           // bool true  3.1.6 codes from رسائلي in the bar
    // 3.1.11 his words «نبي بعد يجي الكود يتعبي تلقاي في تطبيق المعني»: on by default, under a new key so an old «off» from
    // 3.1.6 (when it was off by default) doesn't hide what he asked for now
    public static final String OTP_AUTO = "otp_auto2";            // bool true: type a code that arrives while its code field is open
    public static final String SMART_TOUCH = "smart_touch";       // bool false 3.1.6 a tap between two keys takes the letter that completes a word
    public static final String PHRASES = "phrases";               // JSON array [{"k":"سع","v":"السلام عليكم ورحمة الله وبركاته"}]
    public static final String CLIP_KEEP = "clip_keep";           // "1h" | "1d" | "3d" | "7d" (default) | "30d" | "forever"
    public static final String CLIP_LAST_TOP = "clip_last_top";   // bool false: «آخر نسخ» above the clipboard panel's top bar
    public static final String CLIP_CHIP = "clip_chip";           // bool true: the newest copy shows in the suggestions bar with ×
    public static final String CLIP_SEARCH = "clip_search";       // bool true: 3.1.21 the search button in the clipboard («خليها خيار تفعيل والغاء»)
    // 3.1.21 his «المنسوخ معاه واتس واتصال ورمز دولة خلي نظام تفعيل وايقاف»: one switch for each button beside the pill, all on (bool)
    public static final String ACT_CALL = "act_call", ACT_WA = "act_wa", ACT_CODE = "act_code", ACT_OPEN = "act_open", ACT_CLEAN = "act_clean";
    public static final String[] CLIP_ACTS = {ACT_CALL, ACT_WA, ACT_CODE, ACT_OPEN, ACT_CLEAN};
    public static final String CLIP_SEP = "clip_sep";             // 3.1.21 between merged copies: "line" (default) | "space" | "comma"
    public static final String CLIP_MAX = "clip_max";             // int 10..200, default 50 (oldest unpinned item overwritten)
    public static final String PIC_KEEP = "pic_keep";             // 3.1.13 «الصور»: "10m" | "1h" (default) | "1d"
    public static final String CLIP_LAST_TAB = "clip_last_tab";   // 3.1.13: the clipboard opens on the tab he used last
    public static final String CLIP_SCREENS = "clip_screens";     // bool true: new screenshots show in the clipboard
    public static final String EMOJI_STYLE = "emoji_style";       // "system" (default) | "noto" | "twemoji" | "openmoji" | "fluent" | "blob"
    public static final String PREVIEW = "preview";               // bool true: letter preview above the key
    public static final String PREVIEW_SPEED = "preview_speed";   // int % 25..300, default 100 (how fast the preview appears/leaves)
    public static final String LONG_MS = "long_ms";               // int ms 150..900, default 350 (long-press delay)
    public static final String POPUP_SPEED = "popup_speed";       // int % 25..300, default 100 (long-press popup animation)
    public static final String PRESS_EFFECT = "press_effect";     // "dark" (default, 3.0) | "glow" | "grow" | "ripple" | "lift" | "none"
    public static final String PRESS_SPEED = "press_speed";       // int % 25..300, default 100 (how fast the press effect shows)
    public static final String POPUP_EFFECT = "popup_effect";     // "expand" (default) | "slide" | "fade" | "bounce" | "none"
    public static final String LANG_EFFECT = "lang_effect";       // "slide" (default) | "fade" | "flip" | "zoom" | "cube" | "none"
    public static final String LANG_SPEED = "lang_speed";         // int % 25..300, default 100
    public static final String LENS = "lens";                     // bool true: space long-press magnifier
    public static final String LENS_SPEED = "lens_speed";         // 3.1.12 calm|normal|fast, default calm («هي سريعة تسبب ف لخبطة»)
    public static final String FLOAT_TRANSLATE = "float_translate"; // bool false: floating translate button after copying
    /** 3.1.3: "auto" (default: Arabic → English, any other language → Arabic) | "en" | "ar" | "fr" | "it" | "tr".
     *  Read it with clip.Translate.target(src): an older translate_to of "en" (3.1's default) becomes "auto". */
    public static final String TRANSLATE_DIR = "translate_dir";
    public static final String TRANSLATE_TO = "translate_to";     // "en" (default) | "ar" | "fr" | "it" | "tr"
    public static final String SOUND = "sound";                   // bool false
    public static final String VIBRATE = "vibrate";               // bool true
    public static final String ACCENT = "accent";                 // "0A84FF" (default) | "007AFF" | "3478F6" | "409CFF" (core.Style.BLUES)
    public static final String FONT = "font";                     // "ios" (default) | "arial" | "tajawal" | "phone" (core.Style.FONTS)
    public static final String EDIT_ROW = "edit_row";             // bool true: «تحديد الكل / نسخ / لصق» row above the bar
    public static final String CLIP_LOCK = "clip_lock";           // bool false: the clipboard opens only after fingerprint / phone lock
    public static final String THEME = "theme";
    public static final String TAMAM_PREV = "tamam_prev";         // 3.1.4: the theme he had before «تمام» («رجّع شكلي قبل تمام»)                   // "" (default) = the «مِداد» look; else a built-in theme id (theme.Themes.list)
    public static final String PROFILE = "profile";               // name of the saved settings in use, default "إعداداتي"
}
