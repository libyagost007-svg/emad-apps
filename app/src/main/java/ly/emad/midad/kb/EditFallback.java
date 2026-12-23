package ly.emad.midad.kb;

import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;

/** Copy / cut / paste / select all that work in every app. The field's own context-menu action is asked first (it keeps the
 *  app's behaviour, like the selection handles); many fields (custom editors, some chat apps) ignore it, so afterwards the
 *  field is read back and, where nothing happened, the same edit is made through the InputConnection itself and the
 *  system clipboard. */
public final class EditFallback {
    private EditFallback() { }

    /** The system clipboard, as text. */
    public interface Clip {
        CharSequence get();
        void set(CharSequence text);
    }

    /** The field's text and selection as far as the InputConnection lets us see it. */
    static final class Snap {
        String text = "";
        int s, e;

        String selected() { return text.substring(Math.max(0, Math.min(s, e)), Math.min(text.length(), Math.max(s, e))); }
    }

    static final int MAX = 100000;

    static Snap snap(InputConnection ic) {
        Snap n = new Snap();
        try {
            ExtractedTextRequest r = new ExtractedTextRequest();
            r.hintMaxChars = MAX;
            ExtractedText et = ic.getExtractedText(r, 0);
            if (et != null && et.text != null && et.selectionStart >= 0 && et.startOffset == 0) {
                n.text = et.text.toString();
                n.s = Math.min(et.selectionStart, et.selectionEnd);
                n.e = Math.max(et.selectionStart, et.selectionEnd);
                return n;
            }
        } catch (Throwable ignored) { }
        CharSequence b = ic.getTextBeforeCursor(MAX, 0), sel = ic.getSelectedText(0), a = ic.getTextAfterCursor(MAX, 0);
        String bs = b == null ? "" : b.toString(), ss = sel == null ? "" : sel.toString(), as = a == null ? "" : a.toString();
        n.text = bs + ss + as;
        n.s = bs.length();
        n.e = bs.length() + ss.length();
        return n;
    }

    /** Runs one of android.R.id.selectAll / copy / cut / paste on the field. */
    public static void run(InputConnection ic, int id, Clip clip) {
        if (ic == null) return;
        Snap before = snap(ic);
        String sel = before.selected();
        CharSequence clipBefore = clip == null ? null : clip.get();
        boolean asked = false;
        try { asked = ic.performContextMenuAction(id); } catch (Throwable ignored) { }
        Snap after = snap(ic);
        if (id == android.R.id.selectAll) {
            if (!(after.s == 0 && after.e == after.text.length()) && after.text.length() > 0)
                ic.setSelection(0, after.text.length());
        } else if (id == android.R.id.copy) {
            if (!sel.isEmpty() && clip != null && !same(clip.get(), sel)) clip.set(sel);
        } else if (id == android.R.id.cut) {
            if (sel.isEmpty()) return;
            if (clip != null && !same(clip.get(), sel)) clip.set(sel);
            // still there: take it out ourselves
            if (after.text.equals(before.text)) ic.commitText("", 1);
        } else if (id == android.R.id.paste) {
            CharSequence c = clip == null ? null : clip.get();
            if (c == null || c.length() == 0) c = clipBefore;
            if (c == null || c.length() == 0) return;
            if (after.text.equals(before.text)) ic.commitText(c, 1);
        }
    }

    static boolean same(CharSequence a, CharSequence b) {
        return a != null && b != null && a.toString().equals(b.toString());
    }
}
