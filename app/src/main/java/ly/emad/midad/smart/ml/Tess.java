package ly.emad.midad.smart.ml;

import android.graphics.Bitmap;

import com.googlecode.tesseract.android.TessBaseAPI;

import java.io.File;

/** Arabic OCR with Tesseract (tess-two, Maven Central com.rmtheis:tess-two). Blocking; call off the main thread. */
final class Tess {
    private Tess() { }

    static synchronized String arabic(File parent, Bitmap b) throws Exception {
        TessBaseAPI api = new TessBaseAPI();
        try {
            if (!api.init(parent.getAbsolutePath() + File.separator, "ara", TessBaseAPI.OEM_TESSERACT_ONLY)) throw new Exception("init");
            api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO);
            Bitmap g = b.getConfig() == Bitmap.Config.ARGB_8888 ? b : b.copy(Bitmap.Config.ARGB_8888, false);
            api.setImage(g);
            String t = api.getUTF8Text();
            return t == null ? "" : t;
        } finally {
            api.end();
        }
    }
}
