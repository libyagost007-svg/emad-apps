package ly.emad.midad.app;

import android.content.Context;

import java.util.List;

import ly.emad.midad.Store;

/** Bridge to the keyboard's word store (ly.emad.midad.Store, owned by kb): the personal dictionary page adds, removes and counts
 *  words through Store's public methods, so a word added here reaches the keyboard's suggestions at once. Owner: app. */
final class Words {
    private Words() { }

    /** Learned words, most used first. */
    static List<String> userWords(Context c) { return Store.learnedWords(c, 2000); }

    /** Number of learned words. */
    static int learnedCount(Context c) { return Store.learnedCount(c); }

    static boolean add(Context c, String word) {
        try { Store.addUserWord(c, word); return true; } catch (Throwable e) { return false; }
    }

    static boolean remove(Context c, String word) {
        try { Store.removeUserWord(c, word); return true; } catch (Throwable e) { return false; }
    }

    static boolean clearLearned(Context c) {
        try { Store.clearLearned(c); return true; } catch (Throwable e) { return false; }
    }
}
