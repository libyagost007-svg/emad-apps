package ly.emad.midad.text;

import java.util.List;

import ly.emad.midad.core.Prefs;

/** Suggestions for the bar above the keys. Implemented by {@link Suggest}; the keyboard calls it on the main thread, so every
 *  call must return within a few ms (dictionaries load once in the background; before that, return what you have). */
public interface Suggester {
    final class Sug {
        /** EMOJI_X = the emoji just typed, ×n (one tap types n of it); CLIP = the newest copy, with a × to close it. */
        /** CORRECTION (3.1.16): the right spelling, only offered. data = null while the word is being typed; after it was ended,
         *  data = the word as he left it and full = what ended it (a space, a full stop, both): one tap swaps the word. */
        public static final int WORD = 0, PHRASE = 1, CORRECTION = 2, TYPED = 3, EMOJI_X = 4, CLIP = 5;
        /** 3.1.6: an emoji or a flag for the word just typed (tap adds it after the word). */
        public static final int EMOJI = 6;
        /** 3.1.6: a verification code from رسائلي (data = the code; tap types it). Kept in memory only. */
        public static final int OTP = 7;
        /** 3.1.9: the newest picture (copied or a screenshot) in the bar's chip (data = its id; tap sends it). */
        public static final int PIC = 8;
        /** 3.1.10: a code he copied himself that was marked secret (data = the code; memory only, gone once used or after 5 minutes). */
        public static final int SECRET = 9;
        /** 3.1.18: a saved number (n 0) or password (n 1) of «المحفوظات» (data = its id, never a password; tap types it). */
        public static final int KEEP = 10;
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

    /** He tapped word in the bar while typed was the word being written: learn it (prefix learning, user words). */
    void picked(Prefs.Src src, String typed, String word, String lang);

    /** He finished typing word himself (space after it): count it as a known word. False = it looks like a slip of a common word,
     *  so it waits: it becomes one of his words when he writes it a second time (3.1.16, nothing is corrected by itself now). */
    boolean typed(String word, String lang);

    /** 3.1.3: he long-pressed one of his words in the bar: it leaves his words until he types it again. */
    default void forget(String word) { }

    // ---- 3.1.15 next word from the sentences he wrote (see SentenceTracker) ----
    /** A field opened: does what he writes there teach sentences? */
    default void field(boolean learn) { }

    /** The text before the cursor now (already read for the suggestions). */
    default void seen(CharSequence before) { }

    /** Was there text in the field when last seen? */
    default boolean hasText() { return false; }

    /** The same field opened again with the same text still there: the sentence goes on. */
    default boolean goesOn(CharSequence before) { return false; }

    /** He finished a word: before = the text up to and with it; taught = typed()/picked() was called for it too. */
    default void word(CharSequence before, boolean taught) { }

    /** The message went out (before = its text, null = as last seen); typing = its last word is his and no space ended it. */
    default void sent(CharSequence before, boolean typing) { }

    /** The field was left. */
    default void left(boolean typing) { }

    /** He emptied the field himself. */
    default void drop() { }

    /** The keyboard closed: a good moment to save. */
    default void save() { }

    /** 3.1.6 smart touch: does a known word (dictionary or his own) start with prefix? */
    default boolean knownPrefix(String prefix) { return true; }
}
