package ly.emad.midad.clip;

import android.content.Context;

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

/** ALL of the app's ML Kit use (translate 17 + language-id 17), in this one file. Loaded by name from {@link Translate#get()}.
 *  The source language is detected with language-id; the models download once (Wi-Fi or mobile data) with a progress line.
 *  ML Kit Task listeners run on the main thread. Not compiled by the local javac check (ML Kit isn't on that classpath). */
public final class MlTranslate implements Translate {

    public MlTranslate() { }

    @Override public void run(Context c, String text, String to, Cb cb) {
        final String target = to == null ? "auto" : to;
        if (!"auto".equals(target) && TranslateLanguage.fromLanguageTag(target) == null) { cb.err("لغة الترجمة هذه غير متاحة"); return; }
        final LanguageIdentifier id;
        try {
            id = LanguageIdentification.getClient();
        } catch (Throwable t) {
            go(text, source(LanguageIdentifier.UNDETERMINED_LANGUAGE_TAG, text), target, cb);
            return;
        }
        id.identifyLanguage(text)
                .addOnSuccessListener(tag -> { close(id); go(text, source(tag, text), target, cb); })
                .addOnFailureListener(e -> { close(id); go(text, source(LanguageIdentifier.UNDETERMINED_LANGUAGE_TAG, text), target, cb); });
    }

    /** The detected language as an ML Kit translate code. Undetermined or romanised ("ar-Latn") text falls back on the script:
     *  Arabic letters → Arabic, otherwise English. Null = a language ML Kit can't translate. */
    static String source(String tag, String text) {
        if (tag == null || tag.isEmpty() || LanguageIdentifier.UNDETERMINED_LANGUAGE_TAG.equals(tag) || tag.endsWith("-Latn"))
            return CopyBubble.hasArabic(text) ? TranslateLanguage.ARABIC : TranslateLanguage.ENGLISH;
        int dash = tag.indexOf('-');
        return TranslateLanguage.fromLanguageTag(Translate.arabicScript(dash > 0 ? tag.substring(0, dash) : tag, text));
    }

    private static void go(String text, String src, String to, Cb cb) {
        if (src == null) { cb.err("لا يمكن الترجمة من لغة هذا النص"); return; }
        final String target = TranslateLanguage.fromLanguageTag(Translate.pick(to, src));
        if (target == null) { cb.err("لغة الترجمة هذه غير متاحة"); return; }
        cb.langs(src, target);
        final Translator tr;
        try {
            tr = Translation.getClient(new TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(target).build());
        } catch (Throwable t) {
            cb.err("تعذّر تشغيل الترجمة");
            return;
        }
        RemoteModelManager mm = RemoteModelManager.getInstance();
        mm.isModelDownloaded(new TranslateRemoteModel.Builder(src).build())
                .continueWithTask(t1 -> {
                    boolean a = t1.isSuccessful() && Boolean.TRUE.equals(t1.getResult());
                    return mm.isModelDownloaded(new TranslateRemoteModel.Builder(target).build())
                            .continueWith(t2 -> {
                                java.util.List<String> miss = new java.util.ArrayList<>();
                                if (!a) miss.add(src);
                                if (!(t2.isSuccessful() && Boolean.TRUE.equals(t2.getResult()))) miss.add(target);
                                return miss;
                            });
                })
                .addOnCompleteListener(ready -> {
                    java.util.List<String> miss = ready.isSuccessful() ? ready.getResult() : null;
                    // 3.1.6: the line names the language packs and their size, and the text translates by itself after
                    String line = Translate.downloadLine(miss);
                    if (line != null) cb.progress(line);
                    // no Wi-Fi condition: the first download may use any network
                    tr.downloadModelIfNeeded(new DownloadConditions.Builder().build())
                            .addOnSuccessListener(v -> tr.translate(text)
                                    .addOnSuccessListener(r -> { close(tr); cb.ok(r); })
                                    .addOnFailureListener(e -> { close(tr); cb.err(msg(e)); }))
                            .addOnFailureListener(e -> { close(tr); cb.err(msg(e)); });
                });
    }

    @Override public void downloaded(Context c, java.util.function.Consumer<java.util.List<String>> out) {
        try {
            RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel.class)
                    .addOnCompleteListener(t -> {
                        java.util.List<String> l = new java.util.ArrayList<>();
                        if (t.isSuccessful() && t.getResult() != null)
                            for (TranslateRemoteModel m : t.getResult()) l.add(m.getLanguage());
                        out.accept(l);
                    });
        } catch (Throwable t) { out.accept(null); }
    }

    static String msg(Exception e) {
        if (e instanceof MlKitException) {
            int code = ((MlKitException) e).getErrorCode();
            if (code == MlKitException.NETWORK_ISSUE) return "يتطلب الإنترنت أول مرة لتنزيل الترجمة";
            if (code == MlKitException.NOT_ENOUGH_SPACE) return "لا توجد مساحة كافية في الهاتف";
        }
        return "تعذّرت الترجمة الآن";
    }

    private static void close(Translator t) { try { t.close(); } catch (Exception ignored) { } }

    private static void close(LanguageIdentifier t) { try { t.close(); } catch (Exception ignored) { } }
}
