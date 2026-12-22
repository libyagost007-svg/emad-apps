package ly.emad.midad;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** التخزين: كلمات المستخدم وتتابعها، الاختصارات، وسجل الحافظة القديم. Owner: kb. */
public final class Store extends SQLiteOpenHelper {
    private static Store inst;
    private static Dict ar, en;

    public static synchronized Store get(Context c) {
        if (inst == null) inst = new Store(c.getApplicationContext());
        return inst;
    }

    private Store(Context c) { super(c, "midad.db", null, 1); }

    @Override public void onCreate(SQLiteDatabase d) {
        d.execSQL("CREATE TABLE words(lang TEXT, word TEXT, count INTEGER, PRIMARY KEY(lang, word))");
        d.execSQL("CREATE TABLE bigrams(lang TEXT, prev TEXT, word TEXT, count INTEGER, PRIMARY KEY(lang, prev, word))");
        d.execSQL("CREATE TABLE shortcuts(key TEXT PRIMARY KEY, phrase TEXT)");
        d.execSQL("CREATE TABLE clips(_id INTEGER PRIMARY KEY, text TEXT, at INTEGER, pinned INTEGER DEFAULT 0)");
        for (String[] s : Text.DEFAULT_SHORTCUTS) {
            ContentValues v = new ContentValues(); v.put("key", s[0]); v.put("phrase", s[1]); d.insert("shortcuts", null, v);
        }
    }

    @Override public void onUpgrade(SQLiteDatabase d, int o, int n) { }

    /** Picks from the suggestion bar per first letters (2.3); made here too so an older database or a restored backup gets it. */
    @Override public void onOpen(SQLiteDatabase d) {
        super.onOpen(d);
        if (!d.isReadOnly()) d.execSQL("CREATE TABLE IF NOT EXISTS picks(lang TEXT, prefix TEXT, word TEXT, count INTEGER, PRIMARY KEY(lang, prefix, word))");
    }

    // ---------------- القاموس ----------------
    /** Dictionary for a typing language, or null when there is none (only ar and en are bundled). */
    public static Dict dictFor(Context c, String lang) {
        if ("ar".equals(lang)) return dict(c, true);
        if ("en".equals(lang)) return dict(c, false);
        return null;
    }

    /** True once the dictionary of lang is in memory. */
    public static synchronized boolean loaded(String lang) { return "ar".equals(lang) ? ar != null : "en".equals(lang) && en != null; }

    public static synchronized Dict dict(Context c, boolean arabic) {
        Dict d = arabic ? ar : en;
        if (d != null) return d;
        try {
            d = Dict.load(new InputStreamReader(c.getAssets().open(arabic ? "dict_ar.txt" : "dict_en.txt"), StandardCharsets.UTF_8));
        } catch (Exception e) {
            try { d = Dict.load(new java.io.StringReader("")); } catch (Exception ignored) { }
        }
        String lang = arabic ? "ar" : "en";
        SQLiteDatabase db = get(c).getReadableDatabase();
        try (Cursor cur = db.query("words", new String[]{"word", "count"}, "lang=?", new String[]{lang}, null, null, null)) {
            while (cur.moveToNext()) d.user.put(cur.getString(0), cur.getInt(1));
        }
        try (Cursor cur = db.query("bigrams", new String[]{"prev", "word", "count"}, "lang=?", new String[]{lang}, null, null, null)) {
            while (cur.moveToNext()) d.next.computeIfAbsent(cur.getString(0), k -> new java.util.HashMap<>()).put(cur.getString(1), cur.getInt(2));
        }
        // words the user added by hand in the app («القاموس الشخصي», pref my_dict_words) are always known
        for (String w : myWords(c)) {
            String n = Dict.norm(w);
            if (n.isEmpty() || Text.isArabic(w) != arabic) continue;
            Integer cur = d.user.get(n);
            if (cur == null || cur < 3) d.user.put(n, 3);
        }
        // Libyan dialect words (east / west, prefs libyan_east and libyan_west, both on by default)
        if (arabic) {
            try { d.loadDialect(new InputStreamReader(c.getAssets().open("dict_ly.txt"), StandardCharsets.UTF_8)); } catch (Exception ignored) { }
            d.setDialects(dialectMask(c));
        }
        try (Cursor cur = db.query("picks", new String[]{"prefix", "word", "count"}, "lang=?", new String[]{lang}, null, null, null)) {
            while (cur.moveToNext()) d.picks.computeIfAbsent(cur.getString(0), k -> new java.util.concurrent.ConcurrentHashMap<>()).put(cur.getString(1), cur.getInt(2));
        } catch (Exception ignored) { }
        d.setKeep(keepWords(c));
        d.pickFirst = settings(c).getBoolean(PREFIX_LEARN, true);
        watch(c);
        if (arabic) ar = d; else en = d;
        return d;
    }

    // ---------------- Libyan words, protected words, picks (smart typing, 2.3) ----------------
    /** Prefs (file "settings"): Libyan dictionary regions, picks first, the words auto-correct leaves alone, restore counts. */
    public static final String LY_EAST = "libyan_east", LY_WEST = "libyan_west", PREFIX_LEARN = "prefix_learn", KEEP_WORDS = "ac_keep_words",
            RESTORES = "ac_restores";

    static SharedPreferences settings(Context c) { return c.getApplicationContext().getSharedPreferences("settings", Context.MODE_PRIVATE); }

    static int dialectMask(Context c) {
        SharedPreferences p = settings(c);
        return (p.getBoolean(LY_EAST, true) ? Dict.EAST : 0) | (p.getBoolean(LY_WEST, true) ? Dict.WEST : 0);
    }

    private static SharedPreferences.OnSharedPreferenceChangeListener watcher; // held here: prefs keep listeners weakly

    /** Settings changed in the app reach the loaded dictionaries at once (rebuilt off the main thread). */
    private static synchronized void watch(Context c) {
        if (watcher != null) return;
        final Context app = c.getApplicationContext();
        watcher = (sp, key) -> {
            if (key == null) return;
            if (LY_EAST.equals(key) || LY_WEST.equals(key)) {
                final Dict d = ar;
                if (d != null) new Thread(() -> d.setDialects(dialectMask(app)), "midad-dialect").start();
            } else if (KEEP_WORDS.equals(key)) {
                List<String> k = keepWords(app);
                Dict a = ar, e = en;
                if (a != null) a.setKeep(k);
                if (e != null) e.setKeep(k);
            } else if (PREFIX_LEARN.equals(key)) {
                boolean on = sp.getBoolean(PREFIX_LEARN, true);
                Dict a = ar, e = en;
                if (a != null) a.pickFirst = on;
                if (e != null) e.pickFirst = on;
            }
        };
        settings(app).registerOnSharedPreferenceChangeListener(watcher);
    }

    /** «كلمات ما يلمسهاش»: words auto-correct never changes (pref ac_keep_words, a word a line). */
    public static List<String> keepWords(Context c) {
        List<String> l = new ArrayList<>();
        String s;
        try { s = settings(c).getString(KEEP_WORDS, ""); } catch (ClassCastException e) { s = ""; }
        if (s != null) for (String w : s.split("\n")) { w = w.trim(); if (!w.isEmpty() && !l.contains(w)) l.add(w); }
        return l;
    }

    public static void saveKeepWords(Context c, List<String> words) {
        StringBuilder b = new StringBuilder();
        for (String w : words) { w = w.trim(); if (!w.isEmpty()) { if (b.length() > 0) b.append('\n'); b.append(w); } }
        settings(c).edit().putString(KEEP_WORDS, b.toString()).apply();
        Dict a, e;
        synchronized (Store.class) { a = ar; e = en; }
        if (a != null) a.setKeep(words);
        if (e != null) e.setKeep(words);
    }

    /** Adds a word to «كلمات ما يلمسهاش»; false when it was there already. */
    public static boolean addKeepWord(Context c, String word) {
        if (word == null || word.trim().isEmpty()) return false;
        List<String> l = keepWords(c);
        for (String w : l) if (Dict.norm(w).equals(Dict.norm(word.trim()))) return false;
        l.add(word.trim());
        saveKeepWords(c, l);
        return true;
    }

    public static void removeKeepWord(Context c, String word) {
        List<String> l = keepWords(c);
        List<String> out = new ArrayList<>();
        for (String w : l) if (!Dict.norm(w).equals(Dict.norm(word))) out.add(w);
        saveKeepWords(c, out);
    }

    /**
     * He pressed delete right after auto-correct changed «typed» and got it back. The second time for the same word it goes into
     * «كلمات ما يلمسهاش» and true is returned (the keyboard tells him).
     */
    public static boolean restored(Context c, String typed) {
        String w = Dict.norm(typed == null ? "" : typed.trim());
        if (w.length() < 2) return false;
        SharedPreferences p = settings(c);
        String s;
        try { s = p.getString(RESTORES, ""); } catch (ClassCastException e) { s = ""; }
        Map<String, Integer> m = new LinkedHashMap<>();
        if (s != null) for (String line : s.split("\n")) {
            int t = line.indexOf('\t');
            if (t <= 0) continue;
            try { m.put(line.substring(0, t), Integer.parseInt(line.substring(t + 1))); } catch (NumberFormatException ignored) { }
        }
        int n = m.getOrDefault(w, 0) + 1;
        m.remove(w);
        boolean added = false;
        if (n >= 2) added = addKeepWord(c, typed.trim());
        else m.put(w, n);
        while (m.size() > 200) m.remove(m.keySet().iterator().next()); // oldest first
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Integer> e : m.entrySet()) b.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        p.edit().putString(RESTORES, b.toString()).apply();
        return added;
    }

    /** He tapped word in the suggestion bar while typed was written: next time the same first two letters show it first. */
    public static void picked(Context c, String lang, String typed, String word) {
        if (word == null || lang == null || (!"ar".equals(lang) && !"en".equals(lang))) return;
        Dict d = "ar".equals(lang) ? ar : en;
        if (d == null) return;
        String w = Dict.norm(word);
        if (w.length() < 3 || w.matches(".*\\d.*")) return;
        d.pick(typed, word);
        SQLiteDatabase db = get(c).getWritableDatabase();
        for (String k : Dict.pickKeys(typed, word))
            db.execSQL("INSERT INTO picks(lang,prefix,word,count) VALUES(?,?,?,1) ON CONFLICT(lang,prefix,word) DO UPDATE SET count=count+1", new Object[]{lang, k, w});
    }

    /**
     * Long-press on a suggestion: forgets the picks of the word and, when the keyboard learned it from his typing, the word itself
     * (words in «القاموس الشخصي» stay). Returns true when something was forgotten.
     */
    public static boolean forgetSuggestion(Context c, String lang, String word) {
        if (word == null) return false;
        String w = Dict.norm(word);
        Dict d = "ar".equals(lang) ? ar : "en".equals(lang) ? en : null;
        boolean any = d != null && d.unpick(w);
        SQLiteDatabase db = get(c).getWritableDatabase();
        any |= db.delete("picks", "word=?", new String[]{w}) > 0;
        boolean mine = false;
        for (String m : myWords(c)) if (Dict.norm(m).equals(w)) mine = true;
        if (!mine) {
            boolean learned = d != null && d.user.containsKey(w);
            try (Cursor cur = db.rawQuery("SELECT 1 FROM words WHERE word=?", new String[]{w})) { learned |= cur.moveToFirst(); }
            if (learned) { get(c).forget(w); any = true; }
        }
        return any;
    }

    /** Clears every pick (the settings page button). */
    public static void clearPicks(Context c) {
        get(c).getWritableDatabase().delete("picks", null, null);
        Dict a, e;
        synchronized (Store.class) { a = ar; e = en; }
        if (a != null) a.picks.clear();
        if (e != null) e.picks.clear();
    }

    public static int pickCount(Context c) {
        try (Cursor cur = get(c).getReadableDatabase().rawQuery("SELECT COUNT(DISTINCT word) FROM picks", null)) {
            return cur.moveToFirst() ? cur.getInt(0) : 0;
        } catch (Exception e) { return 0; }
    }

    static List<String> myWords(Context c) {
        List<String> l = new ArrayList<>();
        String s;
        try { s = c.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("my_dict_words", ""); } catch (ClassCastException e) { s = ""; }
        if (s != null) for (String w : s.split("\n")) { w = w.trim(); if (!w.isEmpty() && !l.contains(w)) l.add(w); }
        return l;
    }

    // ---------------- personal dictionary (used by the app's «القاموس الشخصي» page) ----------------
    /** Adds a word the user typed in by hand: it shows in suggestions and auto-correct leaves it alone. No dictionary load. */
    public static void addUserWord(Context c, String word) {
        if (word == null || word.trim().isEmpty()) return;
        String w = Dict.norm(word.trim());
        String lang = Text.isArabic(w) ? "ar" : "en";
        get(c).getWritableDatabase().execSQL("INSERT INTO words(lang,word,count) VALUES(?,?,3) ON CONFLICT(lang,word) DO UPDATE SET count=MAX(count,3)",
                new Object[]{lang, w});
        synchronized (Store.class) {
            Dict d = "ar".equals(lang) ? ar : en;
            if (d != null) { Integer cur = d.user.get(w); if (cur == null || cur < 3) d.user.put(w, 3); }
        }
    }

    /** Forgets a word (learned or added) everywhere. */
    public static void removeUserWord(Context c, String word) { if (word != null) get(c).forget(Dict.norm(word.trim())); }

    /** Number of learned words. */
    public static int learnedCount(Context c) {
        try (Cursor cur = get(c).getReadableDatabase().rawQuery("SELECT COUNT(*) FROM words", null)) {
            return cur.moveToFirst() ? cur.getInt(0) : 0;
        } catch (Exception e) { return 0; }
    }

    /** Learned words, most used first. */
    public static List<String> learnedWords(Context c, int max) {
        List<String> l = new ArrayList<>();
        try (Cursor cur = get(c).getReadableDatabase().query("words", new String[]{"word"}, null, null, null, null, "count DESC", String.valueOf(max))) {
            while (cur.moveToNext()) l.add(cur.getString(0));
        } catch (Exception ignored) { }
        return l;
    }

    /** Clears every learned word and the word pairs (the words added by hand come back from my_dict_words on next load). */
    public static void clearLearned(Context c) { get(c).clearUserWords(); }

    public void learn(Context c, boolean arabic, String word, String prev) {
        Dict d = dict(c, arabic);
        String w = Dict.norm(word);
        if (w.length() < 2 || w.matches(".*\\d.*")) return;
        d.learn(w, prev);
        String lang = arabic ? "ar" : "en";
        SQLiteDatabase db = getWritableDatabase();
        db.execSQL("INSERT INTO words(lang,word,count) VALUES(?,?,1) ON CONFLICT(lang,word) DO UPDATE SET count=count+1", new Object[]{lang, w});
        if (prev != null && !prev.isEmpty())
            db.execSQL("INSERT INTO bigrams(lang,prev,word,count) VALUES(?,?,?,1) ON CONFLICT(lang,prev,word) DO UPDATE SET count=count+1", new Object[]{lang, Dict.norm(prev), w});
    }

    public List<String[]> userWords() {
        List<String[]> l = new ArrayList<>();
        try (Cursor cur = getReadableDatabase().query("words", new String[]{"word", "count", "lang"}, null, null, null, null, "count DESC", "300")) {
            while (cur.moveToNext()) l.add(new String[]{cur.getString(0), "" + cur.getInt(1), cur.getString(2)});
        }
        return l;
    }

    public void forget(String word) {
        getWritableDatabase().delete("words", "word=?", new String[]{word});
        getWritableDatabase().delete("bigrams", "word=? OR prev=?", new String[]{word, word});
        getWritableDatabase().delete("picks", "word=?", new String[]{word});
        if (ar != null) { ar.user.remove(word); ar.unpick(word); }
        if (en != null) en.unpick(word);
        if (en != null) en.user.remove(word);
    }

    public void clearUserWords() {
        getWritableDatabase().delete("words", null, null);
        getWritableDatabase().delete("bigrams", null, null);
        getWritableDatabase().delete("picks", null, null);
        synchronized (Store.class) { ar = null; en = null; }
    }

    public void addWord(Context c, String word) {
        boolean arabic = Text.isArabic(word);
        for (int i = 0; i < 3; i++) learn(c, arabic, word, null);
    }

    // ---------------- الاختصارات ----------------
    public Map<String, String> shortcuts() {
        Map<String, String> m = new LinkedHashMap<>();
        try (Cursor cur = getReadableDatabase().query("shortcuts", null, null, null, null, null, "key")) {
            while (cur.moveToNext()) m.put(cur.getString(0), cur.getString(1));
        }
        return m;
    }

    public void putShortcut(String key, String phrase) {
        ContentValues v = new ContentValues(); v.put("key", key); v.put("phrase", phrase);
        getWritableDatabase().insertWithOnConflict("shortcuts", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public void deleteShortcut(String key) { getWritableDatabase().delete("shortcuts", "key=?", new String[]{key}); }

    // ---------------- الحافظة ----------------
    static final class Clip { long id, at; String text; boolean pinned; }

    void addClip(String text) {
        if (text == null || text.trim().isEmpty() || text.length() > 5000) return;
        SQLiteDatabase db = getWritableDatabase();
        db.delete("clips", "text=? AND pinned=0", new String[]{text});
        try (Cursor cur = db.query("clips", new String[]{"_id"}, "text=?", new String[]{text}, null, null, null)) {
            if (cur.moveToFirst()) { ContentValues v = new ContentValues(); v.put("at", System.currentTimeMillis()); db.update("clips", v, "_id=" + cur.getLong(0), null); return; }
        }
        ContentValues v = new ContentValues(); v.put("text", text); v.put("at", System.currentTimeMillis());
        db.insert("clips", null, v);
        db.execSQL("DELETE FROM clips WHERE pinned=0 AND _id NOT IN (SELECT _id FROM clips WHERE pinned=0 ORDER BY at DESC LIMIT 60)");
    }

    List<Clip> clips() {
        purgeClips();
        List<Clip> l = new ArrayList<>();
        try (Cursor cur = getReadableDatabase().query("clips", null, null, null, null, null, "pinned DESC, at DESC")) {
            while (cur.moveToNext()) {
                Clip x = new Clip(); x.id = cur.getLong(0); x.text = cur.getString(1); x.at = cur.getLong(2); x.pinned = cur.getInt(3) == 1;
                l.add(x);
            }
        }
        return l;
    }

    void pinClip(long id, boolean pin) {
        ContentValues v = new ContentValues(); v.put("pinned", pin ? 1 : 0);
        getWritableDatabase().update("clips", v, "_id=" + id, null);
    }

    void deleteClip(long id) { getWritableDatabase().delete("clips", "_id=" + id, null); }

    void clearClips() { getWritableDatabase().delete("clips", "pinned=0", null); }

    /** المقاطع غير المثبتة تُحذف بعد 3 أيام. */
    void purgeClips() {
        getWritableDatabase().delete("clips", "pinned=0 AND at<?", new String[]{"" + (System.currentTimeMillis() - 3L * 24 * 3600 * 1000)});
    }
}

/** الإعدادات. */
final class P {
    private P() { }

    static SharedPreferences get(Context c) { return c.getSharedPreferences("midad", Context.MODE_PRIVATE); }

    static boolean on(Context c, String k, boolean def) { return get(c).getBoolean(k, def); }

    static int i(Context c, String k, int def) { return get(c).getInt(k, def); }

    static final String THEME = "theme", HEIGHT = "height", NUM_ROW = "num_row", AR_DIGITS = "ar_digits", IPHONE = "iphone",
            SUGGEST = "suggest", AUTOCORRECT = "autocorrect", LEARN = "learn", AUTOCAP = "autocap", DOUBLE_SPACE = "double_space",
            SOUND = "sound", VIBRATE = "vibrate", VIB_MS = "vib_ms", POPUP = "popup", CLIP_HISTORY = "clip_history",
            SPACE_CURSOR = "space_cursor", ONE_HAND = "one_hand", LONGPRESS_MS = "longpress_ms", HINTS = "hints", INCOGNITO = "incognito",
            OTP_SMS = "otp_sms", LAST_LANG = "last_lang";
}
