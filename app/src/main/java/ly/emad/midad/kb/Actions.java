package ly.emad.midad.kb;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;

/** Text-editing actions shared by gestures, the quick row and hardware shortcuts (ids as the original's action list). Owner: kb. */
public final class Actions {
    private Actions() { }

    public static final String[] IDS = {"none", "delete_word", "select_all", "select_word", "copy_word", "cut_word", "copy", "copy_all", "cut_all",
            "delete_all", "cut", "paste", "undo", "redo", "start", "end", "hide"};
    public static final String[] NAMES = {"لا شيء", "حذف كلمة", "تحديد الكل", "تحديد الكلمة", "نسخ الكلمة", "قص الكلمة", "نسخ", "نسخ الكل", "قص الكل",
            "حذف الكل", "قص", "لصق", "تراجع", "إعادة", "المؤشر إلى بداية النص", "المؤشر إلى نهاية النص", "إخفاء الكيبورد"};

    public static String name(String id) { for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return NAMES[i]; return id; }

    /** Runs an action; returns false for unknown ids ("hide" must be handled by the caller). */
    public static boolean run(Context c, InputConnection ic, String id) {
        if (ic == null || id == null) return false;
        ic.finishComposingText();
        switch (id) {
            case "select_all": return ic.performContextMenuAction(android.R.id.selectAll);
            case "copy": return ic.performContextMenuAction(android.R.id.copy);
            case "cut": return ic.performContextMenuAction(android.R.id.cut);
            case "paste": return ic.performContextMenuAction(android.R.id.paste);
            case "undo": return key(ic, KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON);
            case "redo": return key(ic, KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON | KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON);
            case "start": ic.setSelection(0, 0); return true;
            case "end": { int n = length(ic); ic.setSelection(n, n); return true; }
            case "copy_all": { String t = all(ic); if (t != null) clip(c, t); return true; }
            case "cut_all": { String t = all(ic); if (t != null) { clip(c, t); ic.performContextMenuAction(android.R.id.selectAll); ic.commitText("", 1); } return true; }
            case "delete_all": ic.performContextMenuAction(android.R.id.selectAll); ic.commitText("", 1); return true;
            case "delete_word": {
                CharSequence b = ic.getTextBeforeCursor(64, 0);
                int n = wordBack(b);
                if (n > 0) ic.deleteSurroundingText(n, 0);
                return true;
            }
            case "select_word": case "copy_word": case "cut_word": {
                int[] r = wordAround(ic);
                if (r == null) return true;
                ic.setSelection(r[0], r[1]);
                if (!"select_word".equals(id)) {
                    CharSequence s = ic.getSelectedText(0);
                    if (s != null) clip(c, s.toString());
                    if ("cut_word".equals(id)) ic.commitText("", 1);
                    else ic.setSelection(r[1], r[1]);
                }
                return true;
            }
            default: return false;
        }
    }

    static boolean key(InputConnection ic, int code, int meta) {
        long t = SystemClock.uptimeMillis();
        ic.sendKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, meta));
        ic.sendKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0, meta));
        return true;
    }

    static int length(InputConnection ic) {
        ExtractedText et = ic.getExtractedText(new ExtractedTextRequest(), 0);
        if (et != null && et.text != null) return et.startOffset + et.text.length();
        CharSequence b = ic.getTextBeforeCursor(100000, 0), a = ic.getTextAfterCursor(100000, 0);
        return (b == null ? 0 : b.length()) + (a == null ? 0 : a.length());
    }

    static String all(InputConnection ic) {
        ExtractedText et = ic.getExtractedText(new ExtractedTextRequest(), 0);
        if (et != null && et.text != null) return et.text.toString();
        CharSequence b = ic.getTextBeforeCursor(100000, 0), a = ic.getTextAfterCursor(100000, 0);
        CharSequence s = ic.getSelectedText(0);
        return (b == null ? "" : b) + (s == null ? "" : s.toString()) + (a == null ? "" : a);
    }

    static void clip(Context c, String t) {
        ClipboardManager cm = c.getSystemService(ClipboardManager.class);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("text", t));
    }

    /** Length of the word (plus trailing spaces) before the cursor. */
    public static int wordBack(CharSequence b) {
        if (b == null) return 0;
        int i = b.length();
        while (i > 0 && Character.isWhitespace(b.charAt(i - 1))) i--;
        if (i > 0 && !isWord(b.charAt(i - 1))) { i--; }
        else while (i > 0 && isWord(b.charAt(i - 1))) i--;
        return b.length() - i;
    }

    static boolean isWord(char c) { return Character.isLetterOrDigit(c) || c == '\'' || c == '_' || (c >= 0x064B && c <= 0x0652) || c == 0x0640 || c == 0x200C; }

    static int[] wordAround(InputConnection ic) {
        ExtractedText et = ic.getExtractedText(new ExtractedTextRequest(), 0);
        CharSequence b = ic.getTextBeforeCursor(64, 0), a = ic.getTextAfterCursor(64, 0);
        if (b == null || a == null) return null;
        int pos = et != null ? et.startOffset + et.selectionStart : b.length();
        int s = b.length(), e = 0;
        while (s > 0 && isWord(b.charAt(s - 1))) s--;
        while (e < a.length() && isWord(a.charAt(e))) e++;
        if (s == b.length() && e == 0) return null;
        return new int[]{pos - (b.length() - s), pos + e};
    }
}
