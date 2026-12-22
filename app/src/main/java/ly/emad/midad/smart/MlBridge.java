package ly.emad.midad.smart;

import android.content.Context;
import android.graphics.Bitmap;

import java.io.File;
import java.util.List;

/** On-device ML features. Implemented in smart.ml (compiled on CI, needs Google Maven); loaded by reflection through {@link Ml}. */
public interface MlBridge {
    /** Results are delivered on the main thread. */
    interface Cb<T> { void ok(T v); void err(String msg); }

    /** Translates on device; downloads the two packs first when missing. src may not be "auto". */
    void translate(Context c, String text, String src, String dst, Cb<String> cb);
    /** BCP-47 code of the text's language, or "und". */
    void identify(Context c, String text, Cb<String> cb);
    /** Languages whose offline translation pack is on the phone (English is always there). */
    void translateModels(Context c, Cb<List<String>> cb);
    void downloadTranslateModel(Context c, String lang, Cb<Boolean> cb);
    void deleteTranslateModel(Context c, String lang, Cb<Boolean> cb);

    /** Latin text recognition. */
    void ocrLatin(Context c, Bitmap b, Cb<String> cb);
    /** Arabic text recognition with Tesseract; tessParent is the folder that holds tessdata/ara.traineddata. Runs off the main thread. */
    void ocrArabic(Context c, Bitmap b, File tessParent, Cb<String> cb);

    /** Background removal: returns the foreground on a transparent background, same size as b. */
    void removeBackground(Context c, Bitmap b, Cb<Bitmap> cb);

    /** Digital ink. tag = "ar" or "en-US". */
    void inkReady(Context c, String tag, Cb<Boolean> cb);
    void inkDownload(Context c, String tag, Cb<Boolean> cb);
    /** strokes: each stroke is a list of {x, y, tMillis}. */
    void inkRecognize(Context c, String tag, List<List<float[]>> strokes, float w, float h, String preContext, Cb<List<String>> cb);
}
