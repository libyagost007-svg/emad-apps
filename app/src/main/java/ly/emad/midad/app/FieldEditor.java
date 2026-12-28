package ly.emad.midad.app;

import android.content.Context;
import android.text.Editable;
import android.text.Selection;
import android.widget.EditText;

import java.io.File;

import ly.emad.midad.kb.Editor;

/** The test field of the live dock: an EditText that never opens the phone's keyboard; the dock's {@link ly.emad.midad.kb.Keyboard}
 *  types into it through this {@link Editor}, exactly like the real keyboard types into an app. */
final class FieldEditor implements Editor {
    interface SelListener { void onSel(int oldS, int oldE, int s, int e); }

    /** The field itself: reports every selection change (the keyboard's onUpdateSelection). */
    static final class Field extends EditText {
        SelListener sel;
        private int ls = -1, le = -1;

        Field(Context c) {
            super(c);
            setShowSoftInputOnFocus(false);
        }

        @Override protected void onSelectionChanged(int s, int e) {
            super.onSelectionChanged(s, e);
            int os = ls, oe = le;
            ls = s;
            le = e;
            if (sel != null) sel.onSel(os, oe, s, e);
        }
    }

    private final Field f;

    FieldEditor(Field f) { this.f = f; }

    private Editable ed() { return f.getText(); }

    private int start() {
        int a = Selection.getSelectionStart(ed()), b = Selection.getSelectionEnd(ed());
        if (a < 0 || b < 0) return ed().length();
        return Math.min(a, b);
    }

    private int end() {
        int a = Selection.getSelectionStart(ed()), b = Selection.getSelectionEnd(ed());
        if (a < 0 || b < 0) return ed().length();
        return Math.max(a, b);
    }

    @Override public float[] caret() {
        android.text.Layout l = f.getLayout();
        if (l == null) return null;
        int[] at = new int[2];
        f.getLocationOnScreen(at);
        int o = end(), n = l.getLineForOffset(o);
        return new float[]{at[0] + f.getCompoundPaddingLeft() + l.getPrimaryHorizontal(o) - f.getScrollX(),
                at[1] + f.getExtendedPaddingTop() + (l.getLineTop(n) + l.getLineBottom(n)) / 2f - f.getScrollY()};
    }

    @Override public CharSequence before(int n) {
        int s = start();
        return ed().subSequence(Math.max(0, s - Math.max(0, n)), s).toString();
    }

    @Override public CharSequence after(int n) {
        int e = end();
        return ed().subSequence(e, Math.min(ed().length(), e + Math.max(0, n))).toString();
    }

    @Override public CharSequence selected() { return ed().subSequence(start(), end()).toString(); }

    @Override public void commit(CharSequence s) {
        if (s == null) return;
        int a = start(), b = end();
        ed().replace(a, b, s);
        Selection.setSelection(ed(), Math.min(ed().length(), a + s.length()));
    }

    @Override public void deleteBefore(int n) {
        int a = start(), b = end();
        if (a != b) { ed().delete(a, b); return; }
        if (n <= 0 || a == 0) return;
        int from = Math.max(0, a - n);
        ed().delete(from, a);
    }

    @Override public void replaceBefore(int n, CharSequence s) {
        int a = start();
        int from = Math.max(0, a - Math.max(0, n));
        CharSequence t = s == null ? "" : s;
        ed().replace(from, end(), t);
        Selection.setSelection(ed(), Math.min(ed().length(), from + t.length()));
    }

    @Override public void enter() { commit("\n"); }

    @Override public void moveCursor(int chars) {
        if (chars == 0) return;
        int base = chars < 0 ? start() : end();
        int t = Math.max(0, Math.min(ed().length(), base + chars));
        Selection.setSelection(ed(), t);
    }

    @Override public boolean select(int start, int end) {
        int len = ed().length();
        if (start < 0 || end < 0 || start > len || end > len) return false;
        Selection.setSelection(ed(), start, end);
        return true;
    }

    @Override public int[] selection() { return new int[]{start(), end()}; }

    @Override public boolean contextAction(int id) {
        try { return f.onTextContextMenuItem(id); } catch (Throwable t) { return false; }
    }

    /** The test field takes no images. */
    @Override public boolean commitImage(File file, String mime) { return false; }
}
