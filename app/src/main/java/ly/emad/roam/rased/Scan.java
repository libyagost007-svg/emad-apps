package ly.emad.roam.rased;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

/** يقرا رقم الكرت من صورة الكاميرا داخل الجوال (ML Kit، بلا نت). */
final class Scan {
    private Scan() { }

    interface Cb { void done(String card, String allText); }

    private static TextRecognizer rec;

    private static TextRecognizer rec() {
        if (rec == null) rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        return rec;
    }

    static void fromUri(Context c, Uri uri, Cb cb) {
        try {
            run(InputImage.fromFilePath(c, uri), cb);
        } catch (Exception e) {
            cb.done(null, "");
        }
    }

    static void fromBitmap(Bitmap b, Cb cb) { run(InputImage.fromBitmap(b, 0), cb); }

    private static void run(InputImage img, Cb cb) {
        rec().process(img)
                .addOnSuccessListener(t -> cb.done(Codes.cardFromText(t.getText()), t.getText()))
                .addOnFailureListener(e -> cb.done(null, ""));
    }
}
