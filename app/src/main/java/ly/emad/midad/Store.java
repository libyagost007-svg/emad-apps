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
        if (arabic) ar = d; else en = d;
        return d;
    }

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
        if (ar != null) ar.user.remove(word);
        if (en != null) en.user.remove(word);
    }

    public void clearUserWords() {
        getWritableDatabase().delete("words", null, null);
        getWritableDatabase().delete("bigrams", null, null);
        ar = null; en = null;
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
