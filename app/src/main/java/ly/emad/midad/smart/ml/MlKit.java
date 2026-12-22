package ly.emad.midad.smart.ml;

import android.content.Context;
import android.graphics.Bitmap;

import com.google.mlkit.common.MlKitException;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.common.model.RemoteModelManager;
import com.google.mlkit.nl.languageid.LanguageIdentification;
import com.google.mlkit.nl.languageid.LanguageIdentifier;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.TranslateRemoteModel;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.digitalink.DigitalInkRecognition;
import com.google.mlkit.vision.digitalink.DigitalInkRecognitionModel;
import com.google.mlkit.vision.digitalink.DigitalInkRecognitionModelIdentifier;
import com.google.mlkit.vision.digitalink.DigitalInkRecognizer;
import com.google.mlkit.vision.digitalink.DigitalInkRecognizerOptions;
import com.google.mlkit.vision.digitalink.Ink;
import com.google.mlkit.vision.digitalink.RecognitionCandidate;
import com.google.mlkit.vision.digitalink.RecognitionContext;
import com.google.mlkit.vision.digitalink.WritingArea;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenter;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import ly.emad.midad.smart.MlBridge;
import ly.emad.midad.smart.Net;

/** ML Kit implementation (needs Google Maven; compiled on CI). Loaded by reflection from smart.Ml. */
public final class MlKit implements MlBridge {
    private LanguageIdentifier langId;
    private TextRecognizer latin;
    private SubjectSegmenter segmenter;
    private final Map<String, DigitalInkRecognizer> ink = new HashMap<>();

    public MlKit() { }

    static String msg(Exception e) {
        if (e instanceof MlKitException) {
            int code = ((MlKitException) e).getErrorCode();
            if (code == MlKitException.NETWORK_ISSUE) return "تحتاج الإنترنت لتنزيل الحزمة مرة واحدة";
            if (code == MlKitException.NOT_ENOUGH_SPACE) return "لا توجد مساحة كافية في الجوال";
            if (code == MlKitException.MODEL_INCOMPATIBLE_WITH_TFLITE) return "الحزمة غير متاحة الآن";
        }
        String m = e.getMessage();
        return m == null ? "تعذّر الإكمال" : m;
    }

    static void close(Translator t) { try { t.close(); } catch (Exception ignored) { } }

    // ---------------------------------------------------------------- translation
    @Override public void translate(Context c, String text, String src, String dst, Cb<String> cb) {
        String s = TranslateLanguage.fromLanguageTag(src), d = TranslateLanguage.fromLanguageTag(dst);
        if (s == null || d == null) { cb.err("هذه اللغة غير متاحة للترجمة بدون إنترنت"); return; }
        Translator tr = Translation.getClient(new TranslatorOptions.Builder().setSourceLanguage(s).setTargetLanguage(d).build());
        tr.downloadModelIfNeeded(new DownloadConditions.Builder().build())
                .addOnSuccessListener(v -> tr.translate(text)
                        .addOnSuccessListener(r -> { close(tr); cb.ok(r); })
                        .addOnFailureListener(e -> { close(tr); cb.err(msg(e)); }))
                .addOnFailureListener(e -> { close(tr); cb.err(msg(e)); });
    }

    @Override public void identify(Context c, String text, Cb<String> cb) {
        if (langId == null) langId = LanguageIdentification.getClient();
        langId.identifyLanguage(text)
                .addOnSuccessListener(cb::ok)
                .addOnFailureListener(e -> cb.err(msg(e)));
    }

    @Override public void translateModels(Context c, Cb<List<String>> cb) {
        RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel.class)
                .addOnSuccessListener(set -> {
                    List<String> l = new ArrayList<>();
                    for (TranslateRemoteModel m : set) l.add(m.getLanguage());
                    cb.ok(l);
                })
                .addOnFailureListener(e -> cb.err(msg(e)));
    }

    @Override public void downloadTranslateModel(Context c, String lang, Cb<Boolean> cb) {
        String l = TranslateLanguage.fromLanguageTag(lang);
        if (l == null) { cb.err("هذه اللغة غير متاحة"); return; }
        RemoteModelManager.getInstance().download(new TranslateRemoteModel.Builder(l).build(), new DownloadConditions.Builder().build())
                .addOnSuccessListener(v -> cb.ok(true))
                .addOnFailureListener(e -> cb.err(msg(e)));
    }

    @Override public void deleteTranslateModel(Context c, String lang, Cb<Boolean> cb) {
        String l = TranslateLanguage.fromLanguageTag(lang);
        if (l == null) { cb.err("هذه اللغة غير متاحة"); return; }
        RemoteModelManager.getInstance().deleteDownloadedModel(new TranslateRemoteModel.Builder(l).build())
                .addOnSuccessListener(v -> cb.ok(true))
                .addOnFailureListener(e -> cb.err(msg(e)));
    }

    // ---------------------------------------------------------------- OCR
    @Override public void ocrLatin(Context c, Bitmap b, Cb<String> cb) {
        if (latin == null) latin = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        latin.process(InputImage.fromBitmap(b, 0))
                .addOnSuccessListener(t -> cb.ok(t.getText()))
                .addOnFailureListener(e -> cb.err(msg(e)));
    }

    @Override public void ocrArabic(Context c, Bitmap b, File tessParent, Cb<String> cb) {
        Net.io(() -> {
            try {
                String t = Tess.arabic(tessParent, b);
                Net.ui(() -> cb.ok(t));
            } catch (Throwable e) {
                Net.ui(() -> cb.err("تعذّر تشغيل قارئ العربية"));
            }
        });
    }

    // ---------------------------------------------------------------- background removal
    @Override public void removeBackground(Context c, Bitmap b, Cb<Bitmap> cb) {
        if (segmenter == null) segmenter = SubjectSegmentation.getClient(new SubjectSegmenterOptions.Builder().enableForegroundBitmap().build());
        segmenter.process(InputImage.fromBitmap(b, 0))
                .addOnSuccessListener(r -> {
                    Bitmap fg = r.getForegroundBitmap();
                    if (fg == null) cb.err("لم يُعثر على شيء واضح في الصورة");
                    else cb.ok(fg);
                })
                .addOnFailureListener(e -> cb.err(msg(e)));
    }

    // ---------------------------------------------------------------- digital ink
    static DigitalInkRecognitionModel model(String tag) throws MlKitException {
        DigitalInkRecognitionModelIdentifier id = DigitalInkRecognitionModelIdentifier.fromLanguageTag(tag);
        if (id == null) throw new MlKitException("unsupported", MlKitException.INVALID_ARGUMENT);
        return DigitalInkRecognitionModel.builder(id).build();
    }

    @Override public void inkReady(Context c, String tag, Cb<Boolean> cb) {
        try {
            RemoteModelManager.getInstance().isModelDownloaded(model(tag))
                    .addOnSuccessListener(cb::ok)
                    .addOnFailureListener(e -> cb.err(msg(e)));
        } catch (MlKitException e) { cb.err(msg(e)); }
    }

    @Override public void inkDownload(Context c, String tag, Cb<Boolean> cb) {
        try {
            RemoteModelManager.getInstance().download(model(tag), new DownloadConditions.Builder().build())
                    .addOnSuccessListener(v -> cb.ok(true))
                    .addOnFailureListener(e -> cb.err(msg(e)));
        } catch (MlKitException e) { cb.err(msg(e)); }
    }

    @Override public void inkRecognize(Context c, String tag, List<List<float[]>> strokes, float w, float h, String pre, Cb<List<String>> cb) {
        try {
            DigitalInkRecognizer r = ink.get(tag);
            if (r == null) {
                r = DigitalInkRecognition.getClient(DigitalInkRecognizerOptions.builder(model(tag)).build());
                ink.put(tag, r);
            }
            Ink.Builder ib = Ink.builder();
            for (List<float[]> s : strokes) {
                Ink.Stroke.Builder sb = Ink.Stroke.builder();
                for (float[] p : s) sb.addPoint(Ink.Point.create(p[0], p[1], (long) p[2]));
                ib.addStroke(sb.build());
            }
            RecognitionContext ctx = RecognitionContext.builder()
                    .setPreContext(pre == null ? "" : pre)
                    .setWritingArea(new WritingArea(Math.max(1, w), Math.max(1, h)))
                    .build();
            r.recognize(ib.build(), ctx)
                    .addOnSuccessListener(res -> {
                        List<String> out = new ArrayList<>();
                        for (RecognitionCandidate cand : res.getCandidates()) out.add(cand.getText());
                        cb.ok(out);
                    })
                    .addOnFailureListener(e -> cb.err(msg(e)));
        } catch (MlKitException e) { cb.err(msg(e)); }
    }
}
