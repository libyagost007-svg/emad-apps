package ly.emad.zil;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

/**
 * قراءة النص من الصور بدون إنترنت (Google ML Kit داخل التطبيق): الأرقام والإنجليزي بدقة عالية.
 * العربي يحتاج Ai.
 */
final class Ocr {
    private static TextRecognizer rec;

    private Ocr() {}

    private static synchronized TextRecognizer rec() {
        if (rec == null) rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        return rec;
    }

    /** يُستدعى من خيط خلفي. */
    static String offline(Bitmap bmp) throws Exception {
        Text t = Tasks.await(rec().process(InputImage.fromBitmap(bmp, 0)), 60, TimeUnit.SECONDS);
        StringBuilder out = new StringBuilder();
        for (Text.TextBlock b : t.getTextBlocks()) {
            if (out.length() > 0) out.append('\n');
            out.append(b.getText());
        }
        return out.toString();
    }

    /** يفتح الصورة مصغّرة (أطول ضلع ≤ 2000) ومعدولة حسب الكاميرا. */
    static Bitmap load(String path) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, o);
        int sample = 1;
        while (Math.max(o.outWidth, o.outHeight) / sample > 2000) sample *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        Bitmap b = BitmapFactory.decodeFile(path, o);
        if (b == null) throw new IOException("ما قدرناش نفتح الصورة");
        int deg = 0;
        try {
            int r = new ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            deg = r == ExifInterface.ORIENTATION_ROTATE_90 ? 90 : r == ExifInterface.ORIENTATION_ROTATE_180 ? 180
                    : r == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
        } catch (IOException ignored) { }
        if (deg != 0) {
            Matrix m = new Matrix();
            m.postRotate(deg);
            b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        }
        return b;
    }

    static byte[] jpeg(Bitmap b) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 88, out);
        return out.toByteArray();
    }
}
