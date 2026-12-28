package ly.emad.midad.kb;

import android.content.Context;

import ly.emad.midad.core.Prefs;

/** What a panel may use: the keyboard's context, settings source, editor, colours, and a way back to the keys. */
public interface PanelHost {
    Context ctx();
    Prefs.Src src();
    Editor editor();
    /** Back to the letters. */
    void close();
    /** Keyboard colours: {background, key, keyText, accent}. */
    int[] colors();
    /** Tells the test files something changed inside the panel (writes state.tsv again). */
    void changed();
    /** The emoji panel typed one emoji (the bar then offers it ×10 and ×20). */
    default void typedEmoji(String e) { }
    /** 3.1.6: the emoji panel's search («بحث»): the letters come back and type into the search, not the app's field. */
    default void emojiSearch() { }
    /** 3.1.21: the clipboard's search («بحث»): the letters come back and type into the search line. */
    default void clipSearch() { }
    /** 3.1.21: the buttons a copied text gets, {id, label} (read away from the main thread: null until it is ready, then
     *  {@link #changed()} and done run). */
    default java.util.List<String[]> clipChips(String itemId, String text, Runnable done) { return new java.util.ArrayList<>(); }
    /** 3.1.21: one of those buttons («clean» too) was pressed for this copy. */
    default void clipAct(String itemId, String text, String act) { }
    /** 3.1.21: the field holds one line only (a new line would be lost in it). */
    default boolean oneLine() { return false; }
    /** Lines the panel adds to state.tsv (e.g. "clip 1 <x> <y> <text>"). Called on every state write. */
    default void stateLines(StringBuilder out) { }
    /** Puts the keyboard's font on the texts inside v (after a panel builds new rows). */
    default void restyle(android.view.View v) { }
}
