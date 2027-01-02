package ly.emad.midad.kb;

import java.io.File;

/** Where the keyboard's text goes: the IME's InputConnection (MidadIME) or the app's live test field (app.LiveDock).
 *  The keyboard engine talks only to this, so the test keyboard in the settings behaves exactly like the real one. */
public interface Editor {
    /** Up to n chars before the cursor ("" when none). */
    CharSequence before(int n);
    /** Up to n chars after the cursor. */
    CharSequence after(int n);
    /** Selected text, or "" . */
    CharSequence selected();
    /** Types s (replacing the selection). */
    void commit(CharSequence s);
    /** Deletes the selection, or n chars before the cursor. */
    void deleteBefore(int n);
    /** Replaces the n chars before the cursor with s (suggestions, phrases). */
    void replaceBefore(int n, CharSequence s);
    /** 3.1.18: takes out b chars before and a after the cursor (all the field holds), before a saved number or password goes in. */
    default void clearAround(int b, int a) { if (select(0, b + a)) commit(""); }
    /** 3.1.18: false when the field reports its cursor still at the start (or never reported one): what was typed didn't land. */
    default boolean tookSome() { return true; }
    /** 3.1.22: the field answers, and holds nothing (a field that doesn't answer is never taken for an empty one). */
    default boolean surelyEmpty() { return before(1).length() == 0 && after(1).length() == 0; }
    /** 3.1.19 «الطيران»: asks the field's app to tell where its cursor is (onUpdateCursorAnchorInfo), only while a value flies. */
    default void watchCaret(boolean on) { }
    /** Where the cursor is on the screen {x, y}, when it can be read at once (the settings' test field); else null. */
    default float[] caret() { return null; }
    /** Enter: the field's action (search/send/next) or a new line. */
    void enter();
    /** Moves the cursor by chars (negative = left in memory order). */
    void moveCursor(int chars);
    /** Selects [start, end) of the field (absolute). Returns false when the field can't. */
    boolean select(int start, int end);
    /** {selStart, selEnd} absolute, or {-1,-1}. */
    int[] selection();
    /** android.R.id.copy / cut / paste / selectAll through the field. */
    boolean contextAction(int id);
    /** Sends an image (clipboard screenshot) when the field takes images; false otherwise. */
    boolean commitImage(File f, String mime);
}
