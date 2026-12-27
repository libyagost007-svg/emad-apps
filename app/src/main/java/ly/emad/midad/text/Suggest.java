package ly.emad.midad.text;

import android.content.Context;
import android.content.res.AssetManager;
import android.util.Log;

import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import ly.emad.midad.core.Prefs;

/** The suggestions of the keyboard bar: a thin Android wrapper around {@link Engine}. One engine per process (the real keyboard
 *  and the app's live test keyboard share it, so they never overwrite each other's learn.json). The word lists (assets
 *  dict_ar.txt + dict_ly.txt, dict_en.txt) and learn.json load once on a background thread; until then the engine answers with
 *  his phrases and what it already learned. Learned data is written to files/learn.json off the main thread, 2 s after the last
 *  change, through a temp file + rename (never half-written). */
public final class Suggest implements Suggester {
    private static final String TAG = "MidadText";
    private static Engine shared;
    private static ScheduledExecutorService io;
    private static final AtomicBoolean pending = new AtomicBoolean();

    /** 3.1.15: next.bin is written when the keyboard closes, or a minute after the first change while it stays open. */
    private static final AtomicBoolean dirty = new AtomicBoolean();
    private static File nextFile;
    private static File learnFile;

    private final Engine e;
    private final SentenceTracker tr;

    public Suggest(Context c) { e = engine(c); tr = new SentenceTracker(e); }

    private static void saveNext(Engine en) {
        if (!dirty.compareAndSet(true, false)) return;
        try { LearnFile.write(nextFile, en.saveSentences()); } catch (Throwable t) { Log.w(TAG, "save next", t); }
    }

    /** 3.1.15 «مسح ما تعلّمه»: gone from memory now, from the files right after. */
    public static void clearLearned(Context c, boolean all) {
        final Engine en = engine(c);
        en.clearLearned(all);
        dirty.set(false);
        io.execute(() -> {
            // once more on this thread: the files may still have been loading when he pressed it
            en.clearLearned(all);
            try { LearnFile.write(learnFile, en.saveJson()); } catch (Throwable t) { Log.w(TAG, "clear", t); }
            nextFile.delete();
        });
    }

    private static synchronized Engine engine(Context c) {
        if (shared != null) return shared;
        Context app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        final Engine en = new Engine();
        final File file = new File(app.getFilesDir(), "learn.json");
        learnFile = file;
        nextFile = new File(app.getFilesDir(), "next.bin");
        final AssetManager assets = app.getAssets();
        io = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "midad-text");
            t.setPriority(Thread.MIN_PRIORITY);
            t.setDaemon(true);
            return t;
        });
        en.setOnChange(() -> {
            if (pending.compareAndSet(false, true)) io.schedule(() -> {
                pending.set(false);
                try { LearnFile.write(file, en.saveJson()); } catch (Throwable t) { Log.w(TAG, "save", t); }
            }, 2, TimeUnit.SECONDS);
        });
        en.setOnSentence(() -> {
            if (dirty.compareAndSet(false, true)) io.schedule(() -> saveNext(en), 60, TimeUnit.SECONDS);
        });
        io.execute(() -> {
            long t0 = System.currentTimeMillis();
            try { en.loadJson(LearnFile.read(file)); } catch (Throwable t) { Log.w(TAG, "learn.json", t); }
            try { en.loadSentences(LearnFile.bytes(nextFile)); } catch (Throwable t) { Log.w(TAG, "next.bin", t); }
            Lex arabic = null, english = null;
            try (InputStreamReader g = open(assets, "dict_ar.txt"); InputStreamReader ly = open(assets, "dict_ly.txt")) {
                arabic = Lex.build(g, ly);
                arabic.warm();
                en.setLists(arabic, null);
            } catch (Throwable t) { Log.w(TAG, "dict_ar", t); }
            try (InputStreamReader g = open(assets, "dict_en.txt")) {
                english = Lex.build(g, null);
                english.warm();
                en.setLists(null, english);
            } catch (Throwable t) { Log.w(TAG, "dict_en", t); }
            try (InputStreamReader kw = open(assets, "tools/emoji_kw.txt"); InputStreamReader em = open(assets, "tools/emoji.txt")) {
                EmojiSuggest es = EmojiSuggest.build(kw, em);
                en.setEmoji(es);
                EmojiSuggest.setShared(es);
            } catch (Throwable t) { Log.w(TAG, "emoji", t); }
            Log.i(TAG, "lists " + (arabic == null ? 0 : arabic.size()) + "+" + (english == null ? 0 : english.size())
                    + " in " + (System.currentTimeMillis() - t0) + " ms");
        });
        shared = en;
        return en;
    }

    private static InputStreamReader open(AssetManager a, String name) throws java.io.IOException {
        return new InputStreamReader(a.open(name), StandardCharsets.UTF_8);
    }

    @Override public List<Sug> suggest(Prefs.Src src, CharSequence before, String lang) { return e.suggest(src, before, lang); }

    @Override public boolean knownPrefix(String prefix) { return e.knownPrefix(prefix); }

    @Override public String autocorrect(Prefs.Src src, String word, CharSequence before, String lang) {
        return e.autocorrect(src, word, before, lang);
    }

    @Override public void picked(Prefs.Src src, String typed, String word, String lang) { e.picked(src, typed, word, lang); }

    @Override public void typed(String word, String lang) { e.typed(word, lang); }

    @Override public void rejected(String word, String lang) { e.rejected(word, lang); }

    @Override public void forget(String word) { e.forget(word); dirty.set(true); }

    @Override public void field(boolean learn) { tr.field(learn); }

    @Override public void seen(CharSequence before) { tr.seen(before); }

    @Override public boolean hasText() { return tr.hasText(); }

    @Override public boolean goesOn(CharSequence before) { return tr.goesOn(before); }

    @Override public void word(CharSequence before, boolean taught) { tr.word(before, taught); }

    @Override public void sent(CharSequence before, boolean typing) { tr.sent(before, typing); }

    @Override public void left(boolean typing) { tr.left(typing); }

    @Override public void drop() { tr.drop(); }

    @Override public void save() { if (dirty.get()) io.execute(() -> saveNext(e)); }
}
