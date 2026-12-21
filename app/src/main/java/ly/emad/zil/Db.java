package ly.emad.zil;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

/** أرشيف «ظِل»: الرسائل، المحادثات، الأرقام الجديدة، والوسائط المحفوظة. كله داخل التلفون. */
final class Db extends SQLiteOpenHelper {

    static final class Msg {
        long id, ts; String pkg, conv, sender, text, kind, dur; boolean me, deleted, unseen;
    }

    static final class Conv {
        String pkg, conv; boolean group; long lastTs, lastInTs, lastMeTs, handledTs;
        String lastText, lastSender; int deleted, count;
        boolean unreplied() { return lastInTs > Math.max(lastMeTs, handledTs); }
    }

    static final class Num { String number, region, conv; long firstTs; }

    static final class Media {
        String path, src, kind, pkg, transcript; long ts, size;
    }

    static final class In {
        final String sender, text; final long ts; final boolean me;
        In(String sender, String text, long ts, boolean me) { this.sender = sender; this.text = text; this.ts = ts; this.me = me; }
    }

    private static Db one;

    static synchronized Db get(Context c) {
        if (one == null) one = new Db(c.getApplicationContext());
        return one;
    }

    private Db(Context c) { super(c, "zil.db", null, 1); }

    @Override public void onCreate(SQLiteDatabase d) {
        d.execSQL("CREATE TABLE msg(_id INTEGER PRIMARY KEY, pkg TEXT, conv TEXT, sender TEXT, text TEXT, ts INTEGER,"
                + " me INTEGER, deleted INTEGER DEFAULT 0, unseen INTEGER DEFAULT 0, kind TEXT, dur TEXT,"
                + " UNIQUE(pkg, conv, sender, ts))");
        d.execSQL("CREATE INDEX msg_conv ON msg(pkg, conv, ts)");
        d.execSQL("CREATE TABLE conv(pkg TEXT, conv TEXT, grp INTEGER, lastTs INTEGER, lastInTs INTEGER DEFAULT 0,"
                + " lastMeTs INTEGER DEFAULT 0, handledTs INTEGER DEFAULT 0, PRIMARY KEY(pkg, conv))");
        d.execSQL("CREATE TABLE nums(number TEXT PRIMARY KEY, region TEXT, conv TEXT, firstTs INTEGER)");
        d.execSQL("CREATE TABLE media(path TEXT PRIMARY KEY, src TEXT UNIQUE, kind TEXT, pkg TEXT, ts INTEGER,"
                + " size INTEGER, transcript TEXT)");
        d.execSQL("CREATE TABLE summary(pkg TEXT, conv TEXT, text TEXT, ts INTEGER, PRIMARY KEY(pkg, conv))");
    }

    @Override public void onUpgrade(SQLiteDatabase d, int a, int b) { }

    /**
     * يحفظ رسائل إشعار واحد. واتساب يعيد إرسال كل رسائل المحادثة في كل تحديث،
     * فالتكرار يُتجاهل. الرسالة اللي تتحول لـ«تم حذف هذه الرسالة» تبقى بنصها الأصلي وتنعلم محذوفة.
     * يرجع عدد الرسائل الجديدة.
     */
    synchronized int ingest(String pkg, String conv, boolean group, List<In> items) {
        SQLiteDatabase d = getWritableDatabase();
        int added = 0;
        long lastIn = 0, lastMe = 0, last = 0;
        d.beginTransaction();
        try {
            for (In m : items) {
                if (m.text == null || Parse.isSummary(m.text)) continue;
                String sender = m.me ? "" : (m.sender == null ? conv : m.sender);
                boolean del = Parse.isDeleted(m.text);
                if (del) {
                    ContentValues v = new ContentValues();
                    v.put("deleted", 1);
                    int n = 0;
                    // نفس الرسالة بنفس الوقت، أو أقرب رسالة لنفس المرسل خلال ثانيتين
                    try (Cursor k = d.rawQuery("SELECT _id FROM msg WHERE pkg=? AND conv=? AND sender=?"
                            + " AND ts BETWEEN ? AND ? ORDER BY abs(ts - ?) LIMIT 1",
                            new String[]{pkg, conv, sender, String.valueOf(m.ts - 2000),
                                    String.valueOf(m.ts + 2000), String.valueOf(m.ts)})) {
                        if (k.moveToFirst()) n = d.update("msg", v, "_id=?", new String[]{String.valueOf(k.getLong(0))});
                    }
                    if (n == 0) {
                        // ما شفناش الأصل (وصل والتلفون طافي مثلاً): نسجلها محذوفة بدون نص
                        v.put("pkg", pkg); v.put("conv", conv); v.put("sender", sender); v.put("ts", m.ts);
                        v.put("me", m.me ? 1 : 0); v.put("text", ""); v.put("unseen", 1); v.put("kind", Parse.TEXT);
                        if (d.insertWithOnConflict("msg", null, v, SQLiteDatabase.CONFLICT_IGNORE) != -1) added++;
                    }
                } else {
                    ContentValues v = new ContentValues();
                    v.put("pkg", pkg); v.put("conv", conv); v.put("sender", sender); v.put("ts", m.ts);
                    v.put("me", m.me ? 1 : 0); v.put("text", m.text);
                    String kind = Parse.kindOf(m.text);
                    v.put("kind", kind);
                    if (Parse.VOICE.equals(kind)) v.put("dur", Parse.duration(m.text));
                    if (d.insertWithOnConflict("msg", null, v, SQLiteDatabase.CONFLICT_IGNORE) != -1) added++;
                }
                last = Math.max(last, m.ts);
                if (m.me) lastMe = Math.max(lastMe, m.ts); else lastIn = Math.max(lastIn, m.ts);
            }
            if (last > 0) {
                ContentValues c = new ContentValues();
                c.put("pkg", pkg); c.put("conv", conv); c.put("grp", group ? 1 : 0);
                c.put("lastTs", last);
                d.insertWithOnConflict("conv", null, c, SQLiteDatabase.CONFLICT_IGNORE);
                d.execSQL("UPDATE conv SET grp=?, lastTs=max(lastTs, ?), lastInTs=max(lastInTs, ?), lastMeTs=max(lastMeTs, ?)"
                        + " WHERE pkg=? AND conv=?", new Object[]{group ? 1 : 0, last, lastIn, lastMe, pkg, conv});
                if (!group && Parse.isPhoneTitle(conv)) noteNumber(d, Parse.phoneFromTitle(conv), conv, last);
            }
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
        return added;
    }

    private static void noteNumber(SQLiteDatabase d, String number, String conv, long ts) {
        ContentValues v = new ContentValues();
        v.put("number", number); v.put("conv", conv); v.put("firstTs", ts);
        v.put("region", Phones.region(number));
        d.insertWithOnConflict("nums", null, v, SQLiteDatabase.CONFLICT_IGNORE);
    }

    synchronized void markHandled(String pkg, String conv) {
        getWritableDatabase().execSQL("UPDATE conv SET handledTs=? WHERE pkg=? AND conv=?",
                new Object[]{System.currentTimeMillis(), pkg, conv});
    }

    /** filter: all | unreplied | deleted */
    List<Conv> convs(String filter, String search) {
        String q = "SELECT c.pkg, c.conv, c.grp, c.lastTs, c.lastInTs, c.lastMeTs, c.handledTs,"
                + " (SELECT text FROM msg m WHERE m.pkg=c.pkg AND m.conv=c.conv ORDER BY ts DESC LIMIT 1),"
                + " (SELECT sender FROM msg m WHERE m.pkg=c.pkg AND m.conv=c.conv ORDER BY ts DESC LIMIT 1),"
                + " (SELECT count(*) FROM msg m WHERE m.pkg=c.pkg AND m.conv=c.conv AND m.deleted=1),"
                + " (SELECT count(*) FROM msg m WHERE m.pkg=c.pkg AND m.conv=c.conv AND m.me=0 AND m.ts > max(c.lastMeTs, c.handledTs))"
                + " FROM conv c";
        List<String> args = new ArrayList<>();
        List<String> where = new ArrayList<>();
        if ("deleted".equals(filter)) where.add("EXISTS(SELECT 1 FROM msg m WHERE m.pkg=c.pkg AND m.conv=c.conv AND m.deleted=1)");
        if ("unreplied".equals(filter)) where.add("c.lastInTs > max(c.lastMeTs, c.handledTs)");
        if (search != null && !search.trim().isEmpty()) {
            where.add("(c.conv LIKE ? OR EXISTS(SELECT 1 FROM msg m WHERE m.pkg=c.pkg AND m.conv=c.conv AND m.text LIKE ?))");
            String s = "%" + search.trim() + "%";
            args.add(s); args.add(s);
        }
        if (!where.isEmpty()) q += " WHERE " + String.join(" AND ", where);
        q += " ORDER BY c.lastTs DESC LIMIT 500";
        List<Conv> out = new ArrayList<>();
        try (Cursor k = getReadableDatabase().rawQuery(q, args.toArray(new String[0]))) {
            while (k.moveToNext()) {
                Conv c = new Conv();
                c.pkg = k.getString(0); c.conv = k.getString(1); c.group = k.getInt(2) == 1;
                c.lastTs = k.getLong(3); c.lastInTs = k.getLong(4); c.lastMeTs = k.getLong(5); c.handledTs = k.getLong(6);
                c.lastText = k.getString(7); c.lastSender = k.getString(8); c.deleted = k.getInt(9); c.count = k.getInt(10);
                out.add(c);
            }
        }
        return out;
    }

    int unrepliedCount() {
        try (Cursor k = getReadableDatabase().rawQuery(
                "SELECT count(*) FROM conv WHERE lastInTs > max(lastMeTs, handledTs)", null)) {
            return k.moveToFirst() ? k.getInt(0) : 0;
        }
    }

    List<Msg> messages(String pkg, String conv, int limit) {
        List<Msg> out = new ArrayList<>();
        try (Cursor k = getReadableDatabase().rawQuery(
                "SELECT _id, ts, sender, text, kind, dur, me, deleted, unseen FROM msg WHERE pkg=? AND conv=?"
                        + " ORDER BY ts DESC LIMIT " + limit, new String[]{pkg, conv})) {
            while (k.moveToNext()) {
                Msg m = new Msg();
                m.pkg = pkg; m.conv = conv;
                m.id = k.getLong(0); m.ts = k.getLong(1); m.sender = k.getString(2); m.text = k.getString(3);
                m.kind = k.getString(4); m.dur = k.getString(5); m.me = k.getInt(6) == 1;
                m.deleted = k.getInt(7) == 1; m.unseen = k.getInt(8) == 1;
                out.add(0, m);
            }
        }
        return out;
    }

    List<Num> numbers() {
        List<Num> out = new ArrayList<>();
        try (Cursor k = getReadableDatabase().rawQuery("SELECT number, region, conv, firstTs FROM nums ORDER BY firstTs DESC", null)) {
            while (k.moveToNext()) {
                Num n = new Num();
                n.number = k.getString(0); n.region = k.getString(1); n.conv = k.getString(2); n.firstTs = k.getLong(3);
                out.add(n);
            }
        }
        return out;
    }

    // ———— الوسائط ————

    synchronized boolean addMedia(String path, String src, String kind, String pkg, long ts, long size) {
        ContentValues v = new ContentValues();
        v.put("path", path); v.put("src", src); v.put("kind", kind); v.put("pkg", pkg); v.put("ts", ts); v.put("size", size);
        return getWritableDatabase().insertWithOnConflict("media", null, v, SQLiteDatabase.CONFLICT_IGNORE) != -1;
    }

    boolean hasSource(String src) {
        try (Cursor k = getReadableDatabase().rawQuery("SELECT 1 FROM media WHERE src=?", new String[]{src})) {
            return k.moveToFirst();
        }
    }

    List<Media> media(String kind, int limit) {
        List<Media> out = new ArrayList<>();
        String q = "SELECT path, src, kind, pkg, ts, size, transcript FROM media"
                + (kind == null ? "" : " WHERE kind=?") + " ORDER BY ts DESC LIMIT " + limit;
        try (Cursor k = getReadableDatabase().rawQuery(q, kind == null ? null : new String[]{kind})) {
            while (k.moveToNext()) out.add(readMedia(k));
        }
        return out;
    }

    /** أقرب ملف من نفس النوع لوقت الرسالة (الملف يتنزل بعد الإشعار بثواني). */
    Media nearest(String pkg, String kind, long ts) {
        try (Cursor k = getReadableDatabase().rawQuery(
                "SELECT path, src, kind, pkg, ts, size, transcript FROM media WHERE pkg=? AND kind=?"
                        + " AND ts BETWEEN ? AND ? ORDER BY abs(ts - ?) LIMIT 1",
                new String[]{pkg, kind, String.valueOf(ts - 120_000), String.valueOf(ts + 600_000), String.valueOf(ts + 5_000)})) {
            return k.moveToFirst() ? readMedia(k) : null;
        }
    }

    private static Media readMedia(Cursor k) {
        Media m = new Media();
        m.path = k.getString(0); m.src = k.getString(1); m.kind = k.getString(2); m.pkg = k.getString(3);
        m.ts = k.getLong(4); m.size = k.getLong(5); m.transcript = k.getString(6);
        return m;
    }

    synchronized void setTranscript(String path, String t) {
        ContentValues v = new ContentValues();
        v.put("transcript", t);
        getWritableDatabase().update("media", v, "path=?", new String[]{path});
    }

    synchronized void deleteMedia(String path) {
        getWritableDatabase().delete("media", "path=?", new String[]{path});
    }

    long mediaBytes() {
        try (Cursor k = getReadableDatabase().rawQuery("SELECT coalesce(sum(size),0) FROM media", null)) {
            return k.moveToFirst() ? k.getLong(0) : 0;
        }
    }

    // ———— الملخص ————

    synchronized void saveSummary(String pkg, String conv, String text) {
        ContentValues v = new ContentValues();
        v.put("pkg", pkg); v.put("conv", conv); v.put("text", text); v.put("ts", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("summary", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    String[] summary(String pkg, String conv) {
        try (Cursor k = getReadableDatabase().rawQuery("SELECT text, ts FROM summary WHERE pkg=? AND conv=?", new String[]{pkg, conv})) {
            return k.moveToFirst() ? new String[]{k.getString(0), String.valueOf(k.getLong(1))} : null;
        }
    }

    // ———— الإحصائيات ————

    /** عدد الرسائل الواردة في كل يوم من آخر 7 أيام، الأقدم أولاً. */
    int[] perDay(long todayStart) {
        int[] out = new int[7];
        long from = todayStart - 6 * 86_400_000L;
        try (Cursor k = getReadableDatabase().rawQuery(
                "SELECT (ts - ?) / 86400000, count(*) FROM msg WHERE me=0 AND ts>=? GROUP BY 1",
                new String[]{String.valueOf(from), String.valueOf(from)})) {
            while (k.moveToNext()) {
                int i = k.getInt(0);
                if (i >= 0 && i < 7) out[i] = k.getInt(1);
            }
        }
        return out;
    }

    /** أكثر من يراسلك خلال الأيام الماضية: [اسم، عدد]. */
    List<String[]> top(long since, int n) {
        List<String[]> out = new ArrayList<>();
        try (Cursor k = getReadableDatabase().rawQuery(
                "SELECT conv, count(*) c FROM msg WHERE me=0 AND ts>=? GROUP BY pkg, conv ORDER BY c DESC LIMIT " + n,
                new String[]{String.valueOf(since)})) {
            while (k.moveToNext()) out.add(new String[]{k.getString(0), String.valueOf(k.getInt(1))});
        }
        return out;
    }

    /** الرسائل الواردة حسب ساعة اليوم (0–23). */
    int[] perHour(long since) {
        int[] out = new int[24];
        try (Cursor k = getReadableDatabase().rawQuery(
                "SELECT ts FROM msg WHERE me=0 AND ts>=?", new String[]{String.valueOf(since)})) {
            java.util.Calendar c = java.util.Calendar.getInstance();
            while (k.moveToNext()) {
                c.setTimeInMillis(k.getLong(0));
                out[c.get(java.util.Calendar.HOUR_OF_DAY)]++;
            }
        }
        return out;
    }

    int count(String where, String... args) {
        try (Cursor k = getReadableDatabase().rawQuery("SELECT count(*) FROM msg WHERE " + where, args)) {
            return k.moveToFirst() ? k.getInt(0) : 0;
        }
    }
}
