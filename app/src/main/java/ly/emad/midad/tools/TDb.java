package ly.emad.midad.tools;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The tools' own data ("tools.db"): clipboard history, clipboard folders and text shortcuts. */
final class TDb extends SQLiteOpenHelper {
    static final int MAX_UNPINNED = 500;
    static final long EXPIRE_MS = 259_200_000L; // 3 days

    private static TDb inst;
    private static volatile Map<String, Sc> scCache;

    static synchronized TDb get(Context c) {
        if (inst == null) inst = new TDb(c.getApplicationContext());
        return inst;
    }

    private TDb(Context c) { super(c, "tools.db", null, 1); }

    static final String[][] DEFAULT_SHORTCUTS = {
            {"سع", "السلام عليكم ورحمة الله وبركاته"},
            {"وع", "وعليكم السلام ورحمة الله وبركاته"},
            {"صخ", "صباح الخير"},
            {"مخ", "مساء الخير"},
            {"جخ", "جزاك الله خيراً"},
            {"ان", "إن شاء الله"},
            {"مش", "ما شاء الله تبارك الله"},
            {"حل", "الحمد لله"},
            {"بف", "بارك الله فيك"},
            {"شج", "شكراً جزيلاً"},
            {"brb", "Be right back"},
            {"omw", "On my way!"},
    };
    static final String[] DEFAULT_FOLDERS = {"العمل", "العناوين", "الدراسة"};

    @Override public void onCreate(SQLiteDatabase d) {
        d.execSQL("CREATE TABLE clips(_id INTEGER PRIMARY KEY AUTOINCREMENT, text TEXT NOT NULL, at INTEGER, pinned INTEGER DEFAULT 0, pos INTEGER DEFAULT 0, folder INTEGER DEFAULT 0)");
        d.execSQL("CREATE TABLE folders(_id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT UNIQUE, pos INTEGER)");
        d.execSQL("CREATE TABLE shortcuts(key TEXT PRIMARY KEY, phrase TEXT, template INTEGER DEFAULT 0, at INTEGER)");
        for (int i = 0; i < DEFAULT_FOLDERS.length; i++) {
            ContentValues v = new ContentValues(); v.put("name", DEFAULT_FOLDERS[i]); v.put("pos", i); d.insert("folders", null, v);
        }
        insertDefaults(d);
    }

    private static void insertDefaults(SQLiteDatabase d) {
        long now = System.currentTimeMillis();
        for (String[] s : DEFAULT_SHORTCUTS) {
            ContentValues v = new ContentValues(); v.put("key", s[0]); v.put("phrase", s[1]); v.put("template", 0); v.put("at", now);
            d.insertWithOnConflict("shortcuts", null, v, SQLiteDatabase.CONFLICT_IGNORE);
        }
    }

    @Override public void onUpgrade(SQLiteDatabase d, int o, int n) { }

    // ======================================================== clips
    static final class Clip { long id, at, folder; String text; boolean pinned; int pos; }

    synchronized void addClip(String text) {
        if (text == null || text.trim().isEmpty()) return;
        if (text.length() > 20000) text = text.substring(0, 20000);
        SQLiteDatabase d = getWritableDatabase();
        long now = System.currentTimeMillis();
        try (Cursor c = d.query("clips", new String[]{"_id", "pinned"}, "text=?", new String[]{text}, null, null, null)) {
            if (c.moveToFirst()) {
                if (c.getInt(1) == 0) {
                    ContentValues v = new ContentValues(); v.put("at", now);
                    d.update("clips", v, "_id=?", new String[]{"" + c.getLong(0)});
                }
                return;
            }
        }
        ContentValues v = new ContentValues(); v.put("text", text); v.put("at", now);
        d.insert("clips", null, v);
        d.execSQL("DELETE FROM clips WHERE pinned=0 AND _id NOT IN (SELECT _id FROM clips WHERE pinned=0 ORDER BY at DESC LIMIT " + MAX_UNPINNED + ")");
    }

    synchronized List<Clip> clips() {
        List<Clip> l = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("clips", new String[]{"_id", "text", "at", "pinned", "pos", "folder"}, null, null, null, null, "at DESC")) {
            while (c.moveToNext()) {
                Clip x = new Clip();
                x.id = c.getLong(0); x.text = c.getString(1); x.at = c.getLong(2); x.pinned = c.getInt(3) == 1; x.pos = c.getInt(4); x.folder = c.getLong(5);
                l.add(x);
            }
        }
        return l;
    }

    synchronized Clip latest() {
        try (Cursor c = getReadableDatabase().query("clips", new String[]{"_id", "text", "at"}, null, null, null, null, "at DESC", "1")) {
            if (c.moveToFirst()) { Clip x = new Clip(); x.id = c.getLong(0); x.text = c.getString(1); x.at = c.getLong(2); return x; }
        }
        return null;
    }

    synchronized void pin(long id, boolean pin) {
        ContentValues v = new ContentValues(); v.put("pinned", pin ? 1 : 0);
        if (pin) {
            int min = 0;
            try (Cursor c = getReadableDatabase().rawQuery("SELECT MIN(pos) FROM clips WHERE pinned=1", null)) { if (c.moveToFirst()) min = c.getInt(0); }
            v.put("pos", min - 1);
        }
        getWritableDatabase().update("clips", v, "_id=?", new String[]{"" + id});
    }

    /** Moves a pinned clip one place earlier (dir -1) or later (+1) in the pinned order. */
    synchronized void movePinned(long id, int dir) {
        List<Clip> p = new ArrayList<>();
        for (Clip c : clips()) if (c.pinned) p.add(c);
        p.sort((a, b) -> a.pos != b.pos ? Integer.compare(a.pos, b.pos) : Long.compare(b.at, a.at));
        int i = -1;
        for (int k = 0; k < p.size(); k++) if (p.get(k).id == id) i = k;
        int j = i + dir;
        if (i < 0 || j < 0 || j >= p.size()) return;
        Clip a = p.remove(i); p.add(j, a);
        SQLiteDatabase d = getWritableDatabase();
        for (int k = 0; k < p.size(); k++) {
            ContentValues v = new ContentValues(); v.put("pos", k);
            d.update("clips", v, "_id=?", new String[]{"" + p.get(k).id});
        }
    }

    synchronized void updateClip(long id, String text) {
        ContentValues v = new ContentValues(); v.put("text", text);
        getWritableDatabase().update("clips", v, "_id=?", new String[]{"" + id});
    }

    synchronized void setFolder(long id, long folder) {
        ContentValues v = new ContentValues(); v.put("folder", folder);
        getWritableDatabase().update("clips", v, "_id=?", new String[]{"" + id});
    }

    synchronized void deleteClip(long id) { getWritableDatabase().delete("clips", "_id=?", new String[]{"" + id}); }
    synchronized void clearUnpinned() { getWritableDatabase().delete("clips", "pinned=0", null); }
    synchronized void clearAll() { getWritableDatabase().delete("clips", null, null); }
    synchronized void purgeOld() { getWritableDatabase().delete("clips", "pinned=0 AND at<?", new String[]{"" + (System.currentTimeMillis() - EXPIRE_MS)}); }

    // ======================================================== folders
    static final class Folder { long id; String name; }

    synchronized List<Folder> folders() {
        List<Folder> l = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("folders", new String[]{"_id", "name"}, null, null, null, null, "pos, _id")) {
            while (c.moveToNext()) { Folder f = new Folder(); f.id = c.getLong(0); f.name = c.getString(1); l.add(f); }
        }
        return l;
    }

    /** Returns the new id, or -1 when the name is already used. */
    synchronized long addFolder(String name) {
        name = name.trim();
        if (name.isEmpty()) return -1;
        for (Folder f : folders()) if (f.name.equals(name)) return -1;
        ContentValues v = new ContentValues(); v.put("name", name); v.put("pos", folders().size());
        return getWritableDatabase().insert("folders", null, v);
    }

    synchronized boolean renameFolder(long id, String name) {
        name = name.trim();
        for (Folder f : folders()) if (f.name.equals(name) && f.id != id) return false;
        ContentValues v = new ContentValues(); v.put("name", name);
        getWritableDatabase().update("folders", v, "_id=?", new String[]{"" + id});
        return true;
    }

    synchronized void deleteFolder(long id) {
        SQLiteDatabase d = getWritableDatabase();
        d.delete("folders", "_id=?", new String[]{"" + id});
        ContentValues v = new ContentValues(); v.put("folder", 0);
        d.update("clips", v, "folder=?", new String[]{"" + id});
    }

    // ======================================================== shortcuts
    static final class Sc { String key, phrase; boolean template; }

    synchronized List<Sc> shortcuts() {
        List<Sc> l = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("shortcuts", new String[]{"key", "phrase", "template"}, null, null, null, null, "at DESC, key")) {
            while (c.moveToNext()) { Sc s = new Sc(); s.key = c.getString(0); s.phrase = c.getString(1); s.template = c.getInt(2) == 1; l.add(s); }
        }
        return l;
    }

    Map<String, Sc> shortcutMap() {
        Map<String, Sc> m = scCache;
        if (m != null) return m;
        m = new HashMap<>();
        for (Sc s : shortcuts()) m.put(s.key, s);
        scCache = m;
        return m;
    }

    synchronized void putShortcut(String oldKey, String key, String phrase, boolean template) {
        SQLiteDatabase d = getWritableDatabase();
        if (oldKey != null && !oldKey.equals(key)) d.delete("shortcuts", "key=?", new String[]{oldKey});
        ContentValues v = new ContentValues(); v.put("key", key); v.put("phrase", phrase); v.put("template", template ? 1 : 0); v.put("at", System.currentTimeMillis());
        d.insertWithOnConflict("shortcuts", null, v, SQLiteDatabase.CONFLICT_REPLACE);
        scCache = null;
    }

    synchronized void deleteShortcut(String key) { getWritableDatabase().delete("shortcuts", "key=?", new String[]{key}); scCache = null; }

    synchronized void restoreDefaultShortcuts() { insertDefaults(getWritableDatabase()); scCache = null; }
}
