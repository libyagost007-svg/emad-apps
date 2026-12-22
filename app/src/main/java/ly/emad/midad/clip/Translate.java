package ly.emad.midad.clip;

import android.content.Context;

/** The floating button's translator. The only implementation is {@code clip.MlTranslate} (ML Kit), loaded by name so that
 *  everything else compiles without ML Kit on the classpath. */
public interface Translate {
    interface Cb {
        /** A line to show while working, e.g. «نحمّل الترجمة أول مرة…». Main thread. */
        void progress(String line);
        /** The translation. Main thread. */
        void ok(String text);
        /** A short Arabic message. Main thread. */
        void err(String msg);
    }

    /** Translates text into {@code to} ("en", "ar", "fr", "it", "tr"); the source language is detected. */
    void run(Context c, String text, String to, Cb cb);

    /** The ML Kit translator, or null when it isn't in the app. */
    static Translate get() {
        try {
            return (Translate) Class.forName("ly.emad.midad.clip.MlTranslate").getDeclaredConstructor().newInstance();
        } catch (Throwable t) {
            return null;
        }
    }
}
