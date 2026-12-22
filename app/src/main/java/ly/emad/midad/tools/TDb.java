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

import ly.emad.midad.core.Prefs;

/** The tools' own data ("tools.db"): clipboard history, clipboard folders and text shortcuts. */
final class TDb extends SQLiteOpenHelper {
    /** «مدة بقاء المنسوخ» (pref clip_keep): values and labels in the order shown in settings. */
    static final String[] KEEP_VALUES = {"1h", "1d", "3d", "7d", "30d", "forever"};
    static final String[] KEEP_LABELS = {"ساعة", "يوم", "3 أيام", "أسبوع", "شهر", "ديما"};
    private static final long[] KEEP_MS = {3_600_000L, 86_400_000L, 259_200_000L, 604_800_000L, 2_592_000_000L, 0};
    /** «أقصى عدد للمقاطع» (pref clip_max, default 100): when full, the newest copy takes the place of the oldest unpinned one. */
    static final int[] MAX_VALUES = {20, 50, 100, 200, 500};
    static final String[] MAX_LABELS = {"20", "50", "100", "200", "500"};
    static final int MAX_DEFAULT = 100;
    /** Id of the latest copied clip while it is not pasted yet (shown on top as «آخر نسخ»); -1 when none. */
    static final String TOP = "tools_clip_top";

    private static TDb inst;
    private final Context ctx;
    private static volatile Map<String, Sc> scCache;

    static synchronized TDb get(Context c) {
        if (inst == null) inst = new TDb(c.getApplicationContext());
        return inst;
    }

    private TDb(Context c) { super(c, "tools.db", null, 1); ctx = c; }

    /** clip_keep, migrated once from the old switch clip_expire («حذف تلقائي بعد 3 أيام»): on → 3 days, off → ديما. */
    static String keep(Context c) {
        String v = Prefs.s(c, "clip_keep", null);
        if (v == null || indexOf(KEEP_VALUES, v) < 0) {
            v = Prefs.b(c, "clip_expire", false) ? "3d" : "forever";
            Prefs.put(c, "clip_keep", v);
        }
        return v;
    }

    static void setKeep(Context c, String v) {
        Prefs.put(c, "clip_keep", v);
        Prefs.put(c, "clip_expire", !"forever".equals(v)); // the old switch follows, for older readers and backups
    }

    static long keepMs(Context c) { return KEEP_MS[indexOf(KEEP_VALUES, keep(c))]; }

    static int maxCount(Context c) {
        int m = Prefs.i(c, "clip_max", MAX_DEFAULT);
        return m < 5 ? MAX_DEFAULT : m;
    }

    static int indexOf(String[] a, String v) { for (int i = 0; i < a.length; i++) if (a[i].equals(v)) return i; return -1; }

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
    static final String[] DEFAULT_FOLDERS = {"الشغل", "عناوين", "دراسة"};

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
                long id = c.getLong(0);
                if (c.getInt(1) == 0) {
                    ContentValues v = new ContentValues(); v.put("at", now);
                    d.update("clips", v, "_id=?", new String[]{"" + id});
                    Prefs.put(ctx, TOP, id);
                } else Prefs.put(ctx, TOP, -1L); // a pinned text copied again stays in its pinned place
                return;
            }
        }
        ContentValues v = new ContentValues(); v.put("text", text); v.put("at", now);
        long id = d.insert("clips", null, v);
        Prefs.put(ctx, TOP, id);
        purgeOld();
        trimToMax();
    }

    /** Rolling overwrite: keeps the newest clip_max unpinned clips (pinned ones never count and are never removed). */
    synchronized void trimToMax() {
        getWritableDatabase().execSQL("DELETE FROM clips WHERE pinned=0 AND _id NOT IN (SELECT _id FROM clips WHERE pinned=0 ORDER BY at DESC, _id DESC LIMIT "
                + maxCount(ctx) + ")");
    }

    /** The latest copied clip while it is not pasted yet and not pinned, else null. */
    synchronized Clip top() {
        long id = Prefs.get(ctx).getLong(TOP, -1L);
        if (id < 0) return null;
        try (Cursor c = getReadableDatabase().query("clips", new String[]{"_id", "text", "at", "pinned", "pos", "folder"}, "_id=?", new String[]{"" + id}, null, null, null)) {
            if (c.moveToFirst() && c.getInt(3) == 0) {
                Clip x = new Clip();
                x.id = c.getLong(0); x.text = c.getString(1); x.at = c.getLong(2); x.pinned = false; x.pos = c.getInt(4); x.folder = c.getLong(5);
                return x;
            }
        }
        return null;
    }

    /** A clip was pasted: when it is the «آخر نسخ» one it drops into its normal place in the list. */
    void pasted(long id) {
        try { if (Prefs.get(ctx).getLong(TOP, -1L) == id) Prefs.put(ctx, TOP, -1L); } catch (ClassCastException ignored) { }
    }

    /** Same, by text (paste from the bar's copied-text chip or the paste action). */
    void pastedText(String text) {
        if (text == null) return;
        Clip x = top();
        if (x != null && x.text.equals(text)) Prefs.put(ctx, TOP, -1L);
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
            pasted(id); // a pinned clip lives in the pinned section, not on top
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

    /** Saves the pinned order given by the panel after a drag (ids first to last). */
    synchronized void setPinnedOrder(List<Long> ids) {
        SQLiteDatabase d = getWritableDatabase();
        d.beginTransaction();
        try {
            for (int k = 0; k < ids.size(); k++) {
                ContentValues v = new ContentValues(); v.put("pos", k);
                d.update("clips", v, "_id=? AND pinned=1", new String[]{"" + ids.get(k)});
            }
            d.setTransactionSuccessful();
        } finally { d.endTransaction(); }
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
    /** Removes unpinned clips older than «مدة بقاء المنسوخ» (nothing when it is ديما). */
    synchronized void purgeOld() {
        long ms = keepMs(ctx);
        if (ms <= 0) return;
        getWritableDatabase().delete("clips", "pinned=0 AND at<?", new String[]{"" + (System.currentTimeMillis() - ms)});
    }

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
