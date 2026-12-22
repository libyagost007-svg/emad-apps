package ly.emad.midad.text;

import java.util.List;

import ly.emad.midad.core.Prefs;

/** Suggestions for the bar above the keys. Implemented by {@link Suggest}; the keyboard calls it on the main thread, so every
 *  call must return within a few ms (dictionaries load once in the background; before that, return what you have). */
public interface Suggester {
    final class Sug {
        public static final int WORD = 0, PHRASE = 1, CORRECTION = 2, TYPED = 3;
        public final String text;
        public final int kind;
        public Sug(String text, int kind) { this.text = text; this.kind = kind; }
        @Override public String toString() { return text; }
    }

    /** Suggestions for the word being typed (the letters before the cursor after the last space), or the next word after a space.
     *  Phrases whose shortcut equals the typed word come first. At most src.i(SUG_COUNT, 3) items. lang = "ar" | "en". */
    List<Sug> suggest(Prefs.Src src, CharSequence before, String lang);

    /** The correction for word when space or punctuation ends it, or null. Never changes a Libyan word, a word he picked or typed
     *  before, a phrase shortcut, or a word with digits/latin in Arabic. Only when src.b(AUTOCORRECT, true). */
    String autocorrect(Prefs.Src src, String word, CharSequence before, String lang);

    /** He tapped word in the bar while typed was the word being written: learn it (prefix learning, user words). */
    void picked(Prefs.Src src, String typed, String word, String lang);

    /** He finished typing word himself (space after it): count it as a known word. */
    void typed(String word, String lang);

    /** He undid an autocorrect right after it (delete): never correct that word again. */
    void rejected(String word, String lang);
}
