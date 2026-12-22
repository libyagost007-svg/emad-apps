package ly.emad.midad.kb;

import android.view.inputmethod.EditorInfo;

import ly.emad.midad.theme.Col;
import ly.emad.midad.theme.KTheme;

/** Which colours a key is drawn with (pure, JVM-tested). A key's own colours (KeyDef.bg / fg from the key editor) win over the
 *  look or theme for that key only; a label without its own colour is kept readable on its key. */
public final class KeyColors {
    private KeyColors() { }

    /** How the theme colours a key. numRow = the key is in the number row; enterAction = the field's Enter action. */
    public static int role(KeyDef k, boolean numRow, int enterAction) {
        if (!k.isCmd()) return numRow ? KTheme.ROLE_DIGIT : KTheme.ROLE_LETTER;
        switch (k.cmd) {
            case Cmd.SPACE: return KTheme.ROLE_SPACE;
            case Cmd.TASHKEEL: return KTheme.ROLE_LETTER;
            case Cmd.ENTER:
                return enterAction != EditorInfo.IME_ACTION_NONE && enterAction != EditorInfo.IME_ACTION_UNSPECIFIED
                        ? KTheme.ROLE_ACCENT : KTheme.ROLE_FN;
            case Cmd.SHIFT: return KTheme.ROLE_SHIFT;
            case Cmd.DELETE: return KTheme.ROLE_DELETE;
            case Cmd.SYMBOLS: case Cmd.NUMPAD: case Cmd.LETTERS: return KTheme.ROLE_MODE;
            case Cmd.EMOJI: return KTheme.ROLE_EMOJI;
            case Cmd.LANG: return KTheme.ROLE_LANG;
            default: return KTheme.ROLE_FN;
        }
    }

    /** Key-picture slot of a key for themes with pictures on keys (row/col counted in the letter rows). */
    public static String picSlot(KeyDef k, int letterRow, int col) {
        if (!k.isCmd()) return letterRow >= 0 ? "r" + letterRow + "c" + col : null;
        switch (k.cmd) {
            case Cmd.SHIFT: return "shift";
            case Cmd.DELETE: return "delete";
            case Cmd.SYMBOLS: case Cmd.NUMPAD: return "symbols";
            case Cmd.EMOJI: return "emoji";
            case Cmd.LANG: return "lang";
            case Cmd.SPACE: return "space";
            case Cmd.ENTER: return "enter";
            default: return null;
        }
    }

    /**
     * Colours of a key in the default look: {body, label, hint, own}. activeShift = shift key while shift is on (accent).
     * keyBg/keyFg = {@link #keyBg}/{@link #keyFg} of the key.
     */
    public static int[] plainColours(KeyDef k, boolean activeShift, int keyBg, int keyFg, int hint, int accent, int accentText, int bg) {
        int body = keyBg, fg = keyFg;
        if (activeShift) { body = accent; if (k.fg == 0) fg = accentText; }
        int h = k.fg != 0 ? (k.fg & 0x00FFFFFF) | 0xA0000000
                : k.bg != 0 ? Col.readable(hint, Col.over(k.bg, bg), KTheme.HINT_MIN) : hint;
        return new int[]{body, fg, h, 0};
    }

    /**
     * Colours of a key drawn by theme t: {body, label, hint, own}. body = the colour written to keys.tsv (the key's own colour
     * exactly when it has one, else the theme's key colour made opaque); own = the colour that replaces the theme's for this key
     * (KeyDef.bg, or the accent on an active shift), 0 = theme colours. The key's own text colour wins; without one the label is
     * the theme's, kept readable on the key.
     */
    public static int[] themedColours(KTheme t, KeyDef k, int role, int row, int col, boolean activeShift, int accent, int accentText) {
        int own = k.bg != 0 ? k.bg : activeShift ? accent : 0;
        int bodyOpaque = own != 0 ? Col.over(own, t.bg | 0xFF000000) : t.keyBody(role, row, col);
        int body = own != 0 ? own : bodyOpaque;
        int fg;
        if (k.fg != 0) fg = k.fg;
        else if (k.bg != 0) fg = t.labelOnOwn(role, row, col, k.bg);
        else if (activeShift) fg = accentText;
        else fg = t.label(role, row, col);
        int h = k.fg != 0 ? (k.fg & 0x00FFFFFF) | 0xA0000000 : t.hintOn(bodyOpaque);
        return new int[]{body, fg, h, own};
    }

}
