package ly.emad.rasaili;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** بيانات التطبيق الخاصة: سلة المحذوفات، الرسائل المجدولة، خصائص المحادثات، الردود السريعة، أزرار الشركات. */
final class Db extends SQLiteOpenHelper {
    private static Db inst;

    static synchronized Db get(Context c) {
        if (inst == null) inst = new Db(c.getApplicationContext());
        return inst;
    }

    private Db(Context c) { super(c, "rasaili.db", null, 4); }

    @Override public void onCreate(SQLiteDatabase d) {
        d.execSQL("CREATE TABLE trash(_id INTEGER PRIMARY KEY, address TEXT, body TEXT, date INTEGER, type INTEGER, sub INTEGER, deleted INTEGER)");
        d.execSQL("CREATE TABLE scheduled(_id INTEGER PRIMARY KEY, addresses TEXT, body TEXT, at INTEGER, repeat INTEGER, sub INTEGER, enabled INTEGER DEFAULT 1)");
        d.execSQL("CREATE TABLE flags(address TEXT PRIMARY KEY, locked INTEGER DEFAULT 0, hidden INTEGER DEFAULT 0, pinned INTEGER DEFAULT 0, favorite INTEGER DEFAULT 0, sub INTEGER DEFAULT -1, cat TEXT)");
        d.execSQL("CREATE TABLE quick(_id INTEGER PRIMARY KEY, text TEXT)");
        d.execSQL("CREATE TABLE commands(_id INTEGER PRIMARY KEY, label TEXT, number TEXT, text TEXT)");
        v2(d);
        DLog.create(d);
        v4(d);
        for (String q : new String[]{"تمام", "حاضر، شوية ونكلمك", "مشغول توا، نرجعلك", "وصلت", "شكراً"}) {
            ContentValues v = new ContentValues(); v.put("text", q); d.insert("quick", null, v);
        }
    }

    @Override public void onUpgrade(SQLiteDatabase d, int o, int n) { if (o < 2) v2(d); if (o < 3) DLog.create(d); if (o < 4) v4(d); }

    /** 1.11: التذكير بالرسائل، ومرساة التكرار (يوم الشهر أو اليوم الهجري). */
    private static void v4(SQLiteDatabase d) {
        d.execSQL("CREATE TABLE IF NOT EXISTS reminders(_id INTEGER PRIMARY KEY, msg INTEGER, thread INTEGER, address TEXT, body TEXT, at INTEGER)");
        try { d.execSQL("ALTER TABLE scheduled ADD COLUMN anchor INTEGER DEFAULT -1"); } catch (Exception ignored) { }
    }

    private static void v2(SQLiteDatabase d) {
        d.execSQL("CREATE TABLE IF NOT EXISTS starred(msg INTEGER PRIMARY KEY, thread INTEGER, address TEXT, body TEXT, date INTEGER)");
        d.execSQL("CREATE TABLE IF NOT EXISTS blocked(_id INTEGER PRIMARY KEY, address TEXT, body TEXT, date INTEGER)");
    }

    boolean isStarred(long msg) {
        try (Cursor c = getReadableDatabase().query("starred", new String[]{"msg"}, "msg=" + msg, null, null, null, null)) { return c.moveToFirst(); }
    }

    void star(Sms.Msg m, boolean on) {
        if (!on) { getWritableDatabase().delete("starred", "msg=" + m.id, null); return; }
        ContentValues v = new ContentValues();
        v.put("msg", m.id); v.put("thread", m.thread); v.put("address", m.address); v.put("body", m.body); v.put("date", m.date);
        getWritableDatabase().insertWithOnConflict("starred", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    void blockedMsg(String address, String body, long date) {
        ContentValues v = new ContentValues();
        v.put("address", address); v.put("body", body); v.put("date", date);
        getWritableDatabase().insert("blocked", null, v);
    }

    static String key(String address) {
        if (address == null) return "";
        String a = Parse.norm(address).replaceAll("[\\s\\-()]", "");
        if (a.matches("\\+?\\d{9,15}")) {
            if (a.startsWith("+218")) a = "0" + a.substring(4);
            else if (a.startsWith("00218")) a = "0" + a.substring(5);
            else if (a.startsWith("218") && a.length() == 12) a = "0" + a.substring(3);
        }
        return a.toLowerCase(java.util.Locale.ROOT);
    }

    // ---------- خصائص المحادثات ----------
    static final class Flags { boolean locked, hidden, pinned, favorite; int sub = -1; String cat; }

    Map<String, Flags> allFlags() {
        Map<String, Flags> m = new HashMap<>();
        try (Cursor c = getReadableDatabase().query("flags", null, null, null, null, null, null)) {
            while (c.moveToNext()) {
                Flags f = new Flags();
                f.locked = c.getInt(1) == 1; f.hidden = c.getInt(2) == 1; f.pinned = c.getInt(3) == 1; f.favorite = c.getInt(4) == 1;
                f.sub = c.getInt(5); f.cat = c.getString(6);
                m.put(c.getString(0), f);
            }
        }
        return m;
    }

    Flags flags(String address) {
        Flags f = allFlags().get(key(address));
        return f == null ? new Flags() : f;
    }

    void setFlag(String address, String col, Object val) {
        String k = key(address);
        ContentValues v = new ContentValues();
        v.put("address", k);
        getWritableDatabase().insertWithOnConflict("flags", null, v, SQLiteDatabase.CONFLICT_IGNORE);
        ContentValues u = new ContentValues();
        if (val == null) u.putNull(col);
        else if (val instanceof Boolean) u.put(col, (Boolean) val ? 1 : 0);
        else if (val instanceof Integer) u.put(col, (Integer) val);
        else u.put(col, val.toString());
        getWritableDatabase().update("flags", u, "address=?", new String[]{k});
    }

    List<String> customCategories(Context c) {
        List<String> l = new ArrayList<>();
        for (String s : Prefs.get(c).getString("custom_cats", "").split("\n")) if (!s.trim().isEmpty()) l.add(s.trim());
        return l;
    }

    // ---------- سلة المحذوفات ----------
    void trash(String address, String body, long date, int type, int sub) {
        ContentValues v = new ContentValues();
        v.put("address", address); v.put("body", body); v.put("date", date); v.put("type", type); v.put("sub", sub);
        v.put("deleted", System.currentTimeMillis());
        getWritableDatabase().insert("trash", null, v);
    }

    void purgeTrash(long olderThan) { getWritableDatabase().delete("trash", "deleted<?", new String[]{"" + olderThan}); }

    // ---------- الرسائل المجدولة ----------
    static final class Sched { long id, at; String addresses, body; int repeat, sub, anchor = -1; boolean enabled; }

    List<Sched> scheduled() {
        List<Sched> l = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("scheduled", null, null, null, null, null, "at")) {
            while (c.moveToNext()) {
                Sched s = new Sched();
                s.id = c.getLong(0); s.addresses = c.getString(1); s.body = c.getString(2); s.at = c.getLong(3);
                s.repeat = c.getInt(4); s.sub = c.getInt(5); s.enabled = c.getInt(6) == 1;
                int ai = c.getColumnIndex("anchor");
                s.anchor = ai >= 0 && !c.isNull(ai) ? c.getInt(ai) : -1;
                l.add(s);
            }
        }
        return l;
    }

    Sched sched(long id) {
        for (Sched s : scheduled()) if (s.id == id) return s;
        return null;
    }

    long addSched(String addresses, String body, long at, int repeat, int sub) { return addSched(addresses, body, at, repeat, sub, -1); }

    long addSched(String addresses, String body, long at, int repeat, int sub, int anchor) {
        ContentValues v = new ContentValues();
        v.put("addresses", addresses); v.put("body", body); v.put("at", at); v.put("repeat", repeat); v.put("sub", sub); v.put("anchor", anchor);
        return getWritableDatabase().insert("scheduled", null, v);
    }

    void updateSchedAt(long id, long at) {
        ContentValues v = new ContentValues(); v.put("at", at);
        getWritableDatabase().update("scheduled", v, "_id=" + id, null);
    }

    void deleteSched(long id) { getWritableDatabase().delete("scheduled", "_id=" + id, null); }

    // ---------- ذكّرني بعدين ----------
    static final class Rem { long id, msg, thread, at; String address, body; }

    long addReminder(long msg, long thread, String address, String body, long at) {
        getWritableDatabase().delete("reminders", "msg=?", new String[]{"" + msg});
        ContentValues v = new ContentValues();
        v.put("msg", msg); v.put("thread", thread); v.put("address", address); v.put("body", body); v.put("at", at);
        return getWritableDatabase().insert("reminders", null, v);
    }

    List<Rem> reminders() {
        List<Rem> l = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("reminders", new String[]{"_id", "msg", "thread", "address", "body", "at"}, null, null, null, null, "at")) {
            while (c.moveToNext()) {
                Rem r = new Rem(); r.id = c.getLong(0); r.msg = c.getLong(1); r.thread = c.getLong(2); r.address = c.getString(3); r.body = c.getString(4); r.at = c.getLong(5);
                l.add(r);
            }
        }
        return l;
    }

    Rem reminder(long id) { for (Rem r : reminders()) if (r.id == id) return r; return null; }

    Rem reminderForMsg(long msg) { for (Rem r : reminders()) if (r.msg == msg) return r; return null; }

    void deleteReminder(long id) { getWritableDatabase().delete("reminders", "_id=" + id, null); }

    void setReminderAt(long id, long at) { ContentValues v = new ContentValues(); v.put("at", at); getWritableDatabase().update("reminders", v, "_id=" + id, null); }

    // ---------- الردود السريعة ----------
    List<String> quick() {
        List<String> l = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("quick", new String[]{"text"}, null, null, null, null, "_id")) {
            while (c.moveToNext()) l.add(c.getString(0));
        }
        return l;
    }

    void setQuick(List<String> items) {
        SQLiteDatabase d = getWritableDatabase();
        d.delete("quick", null, null);
        for (String s : items) { ContentValues v = new ContentValues(); v.put("text", s); d.insert("quick", null, v); }
    }

    // ---------- أزرار الشركات ----------
    static final class Cmd { long id; String label, number, text; }

    List<Cmd> commands() {
        List<Cmd> l = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("commands", null, null, null, null, null, "_id")) {
            while (c.moveToNext()) { Cmd m = new Cmd(); m.id = c.getLong(0); m.label = c.getString(1); m.number = c.getString(2); m.text = c.getString(3); l.add(m); }
        }
        return l;
    }

    void addCommand(String label, String number, String text) {
        ContentValues v = new ContentValues(); v.put("label", label); v.put("number", number); v.put("text", text);
        getWritableDatabase().insert("commands", null, v);
    }

    void deleteCommand(long id) { getWritableDatabase().delete("commands", "_id=" + id, null); }

    static String sha(String s) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(("rasaili:" + s).getBytes("UTF-8"));
            StringBuilder b = new StringBuilder();
            for (byte x : h) b.append(String.format("%02x", x));
            return b.toString();
        } catch (Exception e) { return s; }
    }
}

/** الإعدادات البسيطة. */
final class Prefs {
    private Prefs() { }

    static SharedPreferences get(Context c) { return c.getSharedPreferences("rasaili", Context.MODE_PRIVATE); }

    static boolean on(Context c, String k, boolean def) { return get(c).getBoolean(k, def); }

    static void set(Context c, String k, boolean v) { get(c).edit().putBoolean(k, v).apply(); }

    // مفاتيح الضبط
    static final String CATS = "cats", AUTO_COPY = "auto_copy", PURGE_CODES = "purge_codes", MUTE_PROMO = "mute_promo",
            HIDE_BANK = "hide_bank", BIG_ALERT = "big_alert", BUBBLES = "bubbles", TRASH = "trash", BACKUP_AUTO = "backup_auto";
}
