package ly.emad.midad.kb;

import android.content.ClipDescription;
import android.inputmethodservice.InputMethodService;
import android.net.Uri;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputContentInfo;

import java.io.File;

/** The real keyboard's {@link Editor}: everything goes through the focused field's InputConnection. Plain commitText (no
 *  composing text). The selection comes from onUpdateSelection; when an edit of ours has not been reported yet it is read
 *  from the field (getExtractedText). */
public final class ImeEditor implements Editor {
    private final InputMethodService ims;
    private int selS = -1, selE = -1, pending;

    public ImeEditor(InputMethodService ims) { this.ims = ims; }

    private InputConnection ic() { return ims.getCurrentInputConnection(); }

    private EditorInfo info() { return ims.getCurrentInputEditorInfo(); }

    /** From MidadIME.onUpdateSelection. */
    public void onSelection(int s, int e) {
        selS = s;
        selE = e;
        if (pending > 0) pending--;
    }

    /** A new field: forget the cached selection. */
    public void reset(EditorInfo ei) {
        pending = 0;
        selS = ei == null ? -1 : ei.initialSelStart;
        selE = ei == null ? -1 : ei.initialSelEnd;
    }

    @Override public void watchCaret(boolean on) {
        try {
            InputConnection ic = ic();
            if (ic != null) ic.requestCursorUpdates(on ? InputConnection.CURSOR_UPDATE_IMMEDIATE | InputConnection.CURSOR_UPDATE_MONITOR : 0);
        } catch (Throwable ignored) { }
    }

    @Override public boolean tookSome() { return selS > 0; }

    @Override public boolean surelyEmpty() {
        InputConnection ic = ic();
        if (ic == null) return false;
        CharSequence b = ic.getTextBeforeCursor(1, 0), a = ic.getTextAfterCursor(1, 0);
        return b != null && a != null && b.length() + a.length() == 0;
    }

    private static CharSequence nz(CharSequence s) { return s == null ? "" : s; }

    @Override public CharSequence before(int n) {
        InputConnection ic = ic();
        return ic == null ? "" : nz(ic.getTextBeforeCursor(n, 0));
    }

    @Override public CharSequence after(int n) {
        InputConnection ic = ic();
        return ic == null ? "" : nz(ic.getTextAfterCursor(n, 0));
    }

    @Override public CharSequence selected() {
        InputConnection ic = ic();
        return ic == null ? "" : nz(ic.getSelectedText(0));
    }

    @Override public void commit(CharSequence s) {
        InputConnection ic = ic();
        if (ic == null || s == null) return;
        ic.commitText(s, 1);
        pending++;
    }

    @Override public void deleteBefore(int n) {
        InputConnection ic = ic();
        if (ic == null) return;
        if (selected().length() > 0) { ic.commitText("", 1); pending++; return; }
        if (before(1).length() == 0) {
            // nothing before the cursor that we can see (e.g. a terminal): send the key itself
            ims.sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
            return;
        }
        if (n <= 0) return;
        ic.deleteSurroundingText(n, 0);
        pending++;
    }

    @Override public void replaceBefore(int n, CharSequence s) {
        InputConnection ic = ic();
        if (ic == null) return;
        ic.beginBatchEdit();
        if (n > 0) ic.deleteSurroundingText(n, 0);
        ic.commitText(s == null ? "" : s, 1);
        ic.endBatchEdit();
        pending++;
    }

    @Override public void clearAround(int b, int a) {
        InputConnection ic = ic();
        if (ic == null) return;
        ic.deleteSurroundingText(b, a);
        pending++;
    }

    /** Like Gboard: the field's action (search / send / go / next / done) unless the field asks for no enter action;
     *  otherwise a new line in a multi-line field, or the Enter key. */
    @Override public void enter() {
        InputConnection ic = ic();
        if (ic == null) return;
        EditorInfo ei = info();
        int opts = ei == null ? 0 : ei.imeOptions;
        int action = opts & EditorInfo.IME_MASK_ACTION;
        boolean noAction = (opts & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0;
        int type = ei == null ? 0 : ei.inputType;
        if (!noAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(action);
            return;
        }
        boolean multi = (type & InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT
                && (type & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0;
        if (multi) { ic.commitText("\n", 1); pending++; }
        else ims.sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
    }

    @Override public void moveCursor(int chars) {
        InputConnection ic = ic();
        if (ic == null || chars == 0) return;
        int[] s = selection();
        if (s[0] < 0) {
            int code = chars < 0 ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT;
            for (int i = 0; i < Math.abs(chars); i++) ims.sendDownUpKeyEvents(code);
            return;
        }
        int base = chars < 0 ? Math.min(s[0], s[1]) : Math.max(s[0], s[1]);
        int t = Math.max(0, base + chars);
        select(t, t);
    }

    @Override public boolean select(int start, int end) {
        InputConnection ic = ic();
        if (ic == null || start < 0 || end < 0) return false;
        boolean ok = ic.setSelection(start, end);
        if (ok) {
            if (start != selS || end != selE) pending++;
            selS = start;
            selE = end;
        }
        return ok;
    }

    @Override public int[] selection() {
        if (pending == 0 && selS >= 0) return new int[]{selS, selE};
        InputConnection ic = ic();
        if (ic != null) {
            try {
                ExtractedText et = ic.getExtractedText(new ExtractedTextRequest(), 0);
                if (et != null && et.selectionStart >= 0) {
                    selS = et.startOffset + et.selectionStart;
                    selE = et.startOffset + et.selectionEnd;
                    return new int[]{Math.min(selS, selE), Math.max(selS, selE)};
                }
            } catch (Throwable ignored) { }
        }
        return new int[]{selS, selE};
    }

    @Override public boolean contextAction(int id) {
        InputConnection ic = ic();
        if (ic == null) return false;
        EditFallback.run(ic, id, clip);
        pending++;
        return true;
    }

    private final EditFallback.Clip clip = new EditFallback.Clip() {
        private android.content.ClipboardManager cm() {
            return (android.content.ClipboardManager) ims.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
        }

        @Override public CharSequence get() {
            try {
                android.content.ClipboardManager cm = cm();
                android.content.ClipData d = cm == null ? null : cm.getPrimaryClip();
                if (d == null || d.getItemCount() == 0) return null;
                return d.getItemAt(0).coerceToText(ims);
            } catch (Throwable t) { return null; }
        }

        @Override public void set(CharSequence text) {
            try {
                android.content.ClipboardManager cm = cm();
                if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("مِداد", text));
            } catch (Throwable ignored) { }
        }
    };

    @Override public boolean commitImage(File f, String mime) {
        InputConnection ic = ic();
        EditorInfo ei = info();
        if (ic == null || ei == null || f == null || !f.isFile()) return false;
        String m = mime == null || mime.isEmpty() ? "image/png" : mime;
        String[] types = ei.contentMimeTypes;
        boolean ok = false;
        if (types != null) for (String t : types) if (ClipDescription.compareMimeTypes(m, t)) { ok = true; break; }
        if (!ok) return false;
        Uri uri = ClipFiles.uriFor(ims, f);
        if (uri == null) return false;
        InputContentInfo info = new InputContentInfo(uri, new ClipDescription("صورة", new String[]{m}), null);
        try {
            return ic.commitContent(info, InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null);
        } catch (Throwable t) {
            return false;
        }
    }
}
