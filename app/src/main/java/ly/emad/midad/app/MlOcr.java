package ly.emad.midad.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.googlecode.tesseract.android.TessBaseAPI;

import java.io.File;

/** {@link Ocr} with ML Kit (Latin, model inside the app) and Tesseract (Arabic, data downloaded once). */
public final class MlOcr implements Ocr {
    private static final Handler UI = new Handler(Looper.getMainLooper());

    public MlOcr() { }

    @Override public void latin(Context c, Bitmap b, Cb cb) {
        try {
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(InputImage.fromBitmap(b, 0))
                    .addOnSuccessListener(t -> cb.ok(t.getText()))
                    .addOnFailureListener(e -> cb.err("ما قدرتش نقرا الصورة"));
        } catch (Throwable t) { cb.err("ما قدرتش نقرا الصورة"); }
    }

    @Override public void arabic(File parent, Bitmap b, Cb cb) {
        new Thread(() -> {
            String out = null;
            TessBaseAPI api = new TessBaseAPI();
            try {
                if (api.init(parent.getAbsolutePath() + File.separator, "ara", TessBaseAPI.OEM_TESSERACT_ONLY)) {
                    api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO);
                    api.setImage(b.getConfig() == Bitmap.Config.ARGB_8888 ? b : b.copy(Bitmap.Config.ARGB_8888, false));
                    out = api.getUTF8Text();
                }
            } catch (Throwable ignored) {
            } finally {
                try { api.end(); } catch (Throwable ignored) { }
            }
            final String r = out;
            UI.post(() -> { if (r == null) cb.err("ما قدرتش نشغّل قارئ العربي"); else cb.ok(r); });
        }, "midad-ocr").start();
    }
}
