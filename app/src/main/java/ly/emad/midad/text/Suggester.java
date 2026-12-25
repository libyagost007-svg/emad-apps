package ly.emad.midad.text;

import java.util.List;

import ly.emad.midad.core.Prefs;

/** Suggestions for the bar above the keys. Implemented by {@link Suggest}; the keyboard calls it on the main thread, so every
 *  call must return within a few ms (dictionaries load once in the background; before that, return what you have). */
public interface Suggester {
    final class Sug {
        /** EMOJI_X = the emoji just typed, ×n (one tap types n of it); CLIP = the newest copy, with a × to close it. */
        public static final int WORD = 0, PHRASE = 1, CORRECTION = 2, TYPED = 3, EMOJI_X = 4, CLIP = 5;
        /** 3.1.6: an emoji or a flag for the word just typed (tap adds it after the word). */
        public static final int EMOJI = 6;
        /** 3.1.6: a verification code from رسائلي (data = the code; tap types it). Kept in memory only. */
        public static final int OTP = 7;
        /** 3.1.9: the newest picture (copied or a screenshot) in the bar's chip (data = its id; tap sends it). */
        public static final int PIC = 8;
        /** 3.1.10: a code he copied himself that was marked secret (data = the code; memory only, gone once used or after 5 minutes). */
        public static final int SECRET = 9;
        public final String text;
        public final int kind;
        /** EMOJI_X: the emoji and its count; CLIP: the item id and the full text. */
        public final String data, full;
        public final int n;
        public Sug(String text, int kind) { this(text, kind, null, null, 0); }
        public Sug(String text, int kind, String data, String full, int n) {
            this.text = text; this.kind = kind; this.data = data; this.full = full; this.n = n;
        }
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

    /** 3.1.3: he long-pressed one of his words in the bar: it leaves his words until he types it again. */
    default void forget(String word) { }

    /** 3.1.6 smart touch: does a known word (dictionary or his own) start with prefix? */
    default boolean knownPrefix(String prefix) { return true; }
}
