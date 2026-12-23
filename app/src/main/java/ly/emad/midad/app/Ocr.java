package ly.emad.midad.app;

import android.content.Context;
import android.graphics.Bitmap;

import java.io.File;

/** Text from a photo, on the phone. The only implementation is {@code app.MlOcr} (ML Kit for English and other Latin
 *  letters, Tesseract for Arabic), loaded by name so everything else compiles without those libraries. */
interface Ocr {
    interface Cb { void ok(String text); void err(String msg); }

    /** Latin letters (ML Kit, built in). Main-thread callbacks. */
    void latin(Context c, Bitmap b, Cb cb);

    /** Arabic (Tesseract); parent holds tessdata/ara.traineddata. Runs off the main thread, main-thread callbacks. */
    void arabic(File parent, Bitmap b, Cb cb);

    static Ocr get() {
        try { return (Ocr) Class.forName("ly.emad.midad.app.MlOcr").getDeclaredConstructor().newInstance(); }
        catch (Throwable t) { return null; }
    }
}
