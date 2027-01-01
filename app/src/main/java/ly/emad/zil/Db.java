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
        long id, ts; String pkg, conv, sender, text, kind, dur; boolean me, deleted, unseen, mention;
        /** دقة الوقت: 0 من الإشعار بالثانية، وما بعدها من الأداة: 1 بالدقيقة، 2 باليوم، 3 غير معروف. */
        int w;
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
        final String sender, text; final long ts; final boolean me, mention;
        In(String sender, String text, long ts, boolean me) { this(sender, text, ts, me, false); }
        In(String sender, String text, long ts, boolean me, boolean mention) { this.sender = sender; this.text = text; this.ts = ts; this.me = me; this.mention = mention; }
    }

    private static Db one;

    static synchronized Db get(Context c) {
        if (one == null) one = new Db(c.getApplicationContext());
        return one;
    }

    private Db(Context c) { this(c, "zil.db"); }
    Db(Context c, String name) { super(c, name, null, 3); }

    // بلا قيد «نفس المرسل ونفس الوقت»: وقت واتساب بالثانية، ورسالتان في ثانية واحدة كانت تضيع إحداهما
    private static final String MSG = "CREATE TABLE msg(_id INTEGER PRIMARY KEY, pkg TEXT, conv TEXT, sender TEXT, text TEXT, ts INTEGER,"
            + " me INTEGER, deleted INTEGER DEFAULT 0, unseen INTEGER DEFAULT 0, kind TEXT, dur TEXT, mention INTEGER DEFAULT 0, w INTEGER DEFAULT 0)";

    @Override public void onCreate(SQLiteDatabase d) {
        d.execSQL(MSG);
        d.execSQL("CREATE INDEX msg_conv ON msg(pkg, conv, ts)");
        d.execSQL("CREATE TABLE conv(pkg TEXT, conv TEXT, grp INTEGER, lastTs INTEGER, lastInTs INTEGER DEFAULT 0,"
                + " lastMeTs INTEGER DEFAULT 0, handledTs INTEGER DEFAULT 0, PRIMARY KEY(pkg, conv))");
        d.execSQL("CREATE TABLE nums(number TEXT PRIMARY KEY, region TEXT, conv TEXT, firstTs INTEGER)");
        d.execSQL("CREATE TABLE media(path TEXT PRIMARY KEY, src TEXT UNIQUE, kind TEXT, pkg TEXT, ts INTEGER,"
                + " size INTEGER, transcript TEXT)");
        d.execSQL("CREATE TABLE summary(pkg TEXT, conv TEXT, text TEXT, ts INTEGER, PRIMARY KEY(pkg, conv))");
    }

    /** من 1.1: كل الرسائل المحفوظة تبقى، ويُصلح اسم المرسل في رسائل الإشارة، وتُجمع الغرفة التي توزعت على أكثر من اسم. */
    @Override public void onUpgrade(SQLiteDatabase d, int a, int b) {
        // 1.2 → 1.3: دقة الوقت للرسائل التي تأتي من أداة واتساب
        if (a == 2) d.execSQL("ALTER TABLE msg ADD COLUMN w INTEGER DEFAULT 0");
        if (a >= 2) return;
        d.execSQL("ALTER TABLE msg RENAME TO msg1");
        d.execSQL(MSG);
        d.execSQL("INSERT INTO msg(_id, pkg, conv, sender, text, ts, me, deleted, unseen, kind, dur)"
                + " SELECT _id, pkg, conv, sender, text, ts, me, deleted, unseen, kind, dur FROM msg1");
        d.execSQL("DROP TABLE msg1");
        d.execSQL("CREATE INDEX IF NOT EXISTS msg_conv ON msg(pkg, conv, ts)");
        try (Cursor k = d.rawQuery("SELECT m._id, m.conv, m.sender, m.text FROM msg m JOIN conv c ON c.pkg=m.pkg AND c.conv=m.conv"
                + " WHERE m.me=0 AND (m.sender LIKE '%ذكر%' OR m.sender LIKE '%mention%' OR m.sender LIKE '📣%' OR m.sender LIKE '📢%')", null)) {
            while (k.moveToNext()) {
                if (!Parse.isMentionLabel(k.getString(2))) continue;
                String[] s = Parse.splitNamed(k.getString(3));
                d.execSQL("UPDATE msg SET sender=?, text=?, mention=1 WHERE _id=?",
                        new Object[]{s == null ? k.getString(1) : s[0], s == null ? k.getString(3) : s[1], k.getLong(0)});
            }
        }
        try (Cursor k = d.rawQuery("SELECT pkg, conv, grp, lastTs, lastInTs, lastMeTs, handledTs FROM conv", null)) {
            while (k.moveToNext()) {
                String pkg = k.getString(0), old = k.getString(1), clean = Parse.cleanTitle(old);
                if (clean.isEmpty() || clean.equals(old)) continue;
                d.execSQL("UPDATE msg SET conv=? WHERE pkg=? AND conv=?", new Object[]{clean, pkg, old});
                d.execSQL("UPDATE msg SET sender=? WHERE pkg=? AND conv=? AND sender=?", new Object[]{clean, pkg, clean, old});
                d.execSQL("INSERT OR IGNORE INTO conv(pkg, conv, grp, lastTs) VALUES(?,?,?,?)", new Object[]{pkg, clean, k.getInt(2), k.getLong(3)});
                d.execSQL("UPDATE conv SET grp=max(grp,?), lastTs=max(lastTs,?), lastInTs=max(lastInTs,?), lastMeTs=max(lastMeTs,?), handledTs=max(handledTs,?)"
                        + " WHERE pkg=? AND conv=?", new Object[]{k.getInt(2), k.getLong(3), k.getLong(4), k.getLong(5), k.getLong(6), pkg, clean});
                d.execSQL("DELETE FROM conv WHERE pkg=? AND conv=?", new Object[]{pkg, old});
                d.execSQL("UPDATE OR REPLACE summary SET conv=? WHERE pkg=? AND conv=?", new Object[]{clean, pkg, old});
                d.execSQL("UPDATE nums SET conv=? WHERE conv=?", new Object[]{clean, old});
            }
        }
    }

    /** صف محفوظ قريب في الوقت من رسائل الإشعار. */
    private static final class Old { long id, ts; String who, key, text; boolean deleted, used, mention; int w; }

    /**
     * يحفظ رسائل إشعار واحد. واتساب يعيد إرسال كل رسائل المحادثة في كل تحديث،
     * فالتكرار يُتجاهل. الرسالة اللي تتحول لـ«تم حذف هذه الرسالة» تبقى بنصها الأصلي وتنعلم محذوفة.
     * يرجع عدد الرسائل الجديدة، أو -1 لو لم يتغير إلا أن رسالة حُذفت.
     */
    synchronized int ingest(String pkg, String conv, boolean group, List<In> items) {
        SQLiteDatabase d = getWritableDatabase();
        int added = 0;
        boolean changed = false;
        long lastIn = 0, lastMe = 0, last = 0;
        d.beginTransaction();
        try {
            long lo = Long.MAX_VALUE, hi = 0;
            for (In m : items) { lo = Math.min(lo, m.ts); hi = Math.max(hi, m.ts); }
            List<Old> old = new ArrayList<>();
            try (Cursor k = d.rawQuery(OLD + " AND (ts BETWEEN ? AND ? OR (w>0 AND ts BETWEEN ? AND ?)) ORDER BY _id",
                    new String[]{pkg, conv, String.valueOf(lo - 2000), String.valueOf(hi + 2000), String.valueOf(lo - DAY), String.valueOf(hi + DAY)})) {
                while (k.moveToNext()) old.add(old(k));
            }
            // أولًا الرسائل الموجودة بنصها: كل واحدة تحجز صفها المحفوظ، وما ليس له صف يُضاف
            for (In m : items) {
                if (m.text == null || Parse.isSummary(m.text)) continue;
                last = Math.max(last, m.ts);
                if (m.me) lastMe = Math.max(lastMe, m.ts); else lastIn = Math.max(lastIn, m.ts);
                if (Parse.isDeleted(m.text)) continue;
                String sender = m.me ? "" : (m.sender == null ? conv : m.sender), who = Parse.senderKey(sender), key = Parse.key(m.text);
                Old hit = null;
                for (Old o : old) if (!o.used && o.ts == m.ts && o.who.equals(who) && o.key.equals(key)) { hit = o; break; }
                if (hit != null) { hit.used = true; continue; }
                ContentValues v = new ContentValues();
                // قرأتها الأداة قبل وصول الإشعار: نفس الصف يأخذ الوقت الدقيق، ولا يُضاف ثانٍ
                for (Old o : old) if (!o.used && o.w > 0 && !m.me && sameTime(o, m.ts) && (o.who.equals(who) || who.equals(Parse.senderKey(conv))) && Parse.sameText(o.text, m.text)) { hit = o; break; }
                if (hit != null) {
                    hit.used = true;
                    v.put("ts", m.ts); v.put("w", 0);
                    if (m.mention) v.put("mention", 1);
                    if (Parse.fuller(m.text, hit.text)) v.put("text", m.text);
                    d.update("msg", v, "_id=?", new String[]{String.valueOf(hit.id)});
                    changed = true;
                    continue;
                }
                v.put("pkg", pkg); v.put("conv", conv); v.put("sender", sender); v.put("ts", m.ts);
                v.put("me", m.me ? 1 : 0); v.put("text", m.text); v.put("mention", m.mention ? 1 : 0);
                String kind = Parse.kindOf(m.text);
                v.put("kind", kind);
                if (Parse.VOICE.equals(kind)) v.put("dur", Parse.duration(m.text));
                if (d.insert("msg", null, v) != -1) added++;
            }
            // ثم المحذوفة: الأقرب وقتًا لنفس المرسل من الصفوف التي اختفى نصها من الإشعار
            for (In m : items) {
                if (m.text == null || !Parse.isDeleted(m.text)) continue;
                String sender = m.me ? "" : (m.sender == null ? conv : m.sender), who = Parse.senderKey(sender);
                Old best = null;
                long cost = Long.MAX_VALUE;
                for (Old o : old) {
                    if (o.used || !o.who.equals(who) || (o.w == 0 ? Math.abs(o.ts - m.ts) > 2000 : o.w > 1 || !sameTime(o, m.ts))) continue;
                    long x = Math.abs(o.ts - m.ts) * 2 + (o.deleted ? 0 : 1); // المعلَّمة من قبل أولى، فلا تُعلَّم غيرها
                    if (x < cost) { cost = x; best = o; }
                }
                ContentValues v = new ContentValues();
                v.put("deleted", 1);
                if (best != null) {
                    best.used = true;
                    if (!best.deleted) { d.update("msg", v, "_id=?", new String[]{String.valueOf(best.id)}); changed = true; }
                    continue;
                }
                // لم نر الأصل (وصل والهاتف مغلق مثلًا): تُسجَّل محذوفة بلا نص
                v.put("pkg", pkg); v.put("conv", conv); v.put("sender", sender); v.put("ts", m.ts);
                v.put("me", m.me ? 1 : 0); v.put("text", ""); v.put("unseen", 1); v.put("kind", Parse.TEXT);
                if (d.insert("msg", null, v) != -1) added++;
            }
            if (last > 0) {
                ContentValues c = new ContentValues();
                c.put("pkg", pkg); c.put("conv", conv); c.put("grp", group ? 1 : 0);
                c.put("lastTs", last);
                d.insertWithOnConflict("conv", null, c, SQLiteDatabase.CONFLICT_IGNORE);
                d.execSQL("UPDATE conv SET grp=max(grp, ?), lastTs=max(lastTs, ?), lastInTs=max(lastInTs, ?), lastMeTs=max(lastMeTs, ?)"
                        + " WHERE pkg=? AND conv=?", new Object[]{group ? 1 : 0, last, lastIn, lastMe, pkg, conv});
                if (!group && Parse.isPhoneTitle(conv)) noteNumber(d, Parse.phoneFromTitle(conv), conv, last);
            }
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
        return added == 0 && changed ? -1 : added;
    }

    private static final long DAY = 86_400_000L;
    private static final String OLD = "SELECT _id, ts, sender, text, deleted, w, mention FROM msg WHERE pkg=? AND conv=?";
    private static Old old(Cursor k) {
        Old o = new Old();
        o.id = k.getLong(0); o.ts = k.getLong(1); o.who = Parse.senderKey(k.getString(2)); o.text = k.getString(3) == null ? "" : k.getString(3);
        o.key = Parse.key(o.text); o.deleted = k.getInt(4) == 1; o.w = k.getInt(5); o.mention = k.getInt(6) == 1;
        return o;
    }
    /** هل يقع وقت الإشعار داخل دقيقة (أو يوم) الصف الذي قرأته الأداة؟ */
    private static boolean sameTime(Old o, long ts) {
        return o.w == 1 ? o.ts / 60_000 == ts / 60_000 : o.w == 2 ? RowTime.dayStart(o.ts) == RowTime.dayStart(ts) : o.w == 3;
    }

    /** صف من أداة واتساب، بعد فهم وقته. */
    static final class W {
        String conv, sender, text; boolean group; RowTime time;
        W(String conv, String sender, String text, boolean group, RowTime time) { this.conv = conv; this.sender = sender; this.text = text; this.group = group; this.time = time; }
    }

    /**
     * يحفظ صفوف الأداة، الأحدث أولًا كما ترتبها. ما وصل بإشعار أو قُرئ من قبل لا يتكرر:
     * كل صف في الأداة يحجز صفًا محفوظًا بنفس الغرفة والمرسل والنص والدقيقة، وما ليس له صف يُضاف.
     * اختفاء صف من الأداة يعني أنه قُرئ في واتساب، فلا يُمس المحفوظ.
     * stale: أول قراءة بعد تشغيل التطبيق، وقد تكون صفوفها مكتوبة بالأمس.
     */
    synchronized int ingestWidget(String pkg, List<W> newestFirst, boolean stale) {
        java.util.LinkedHashMap<String, List<W>> by = new java.util.LinkedHashMap<>();
        for (W r : newestFirst) by.computeIfAbsent(r.conv, x -> new ArrayList<>()).add(r);
        SQLiteDatabase d = getWritableDatabase();
        int added = 0;
        boolean changed = false;
        d.beginTransaction();
        try {
            for (java.util.Map.Entry<String, List<W>> e : by.entrySet()) {
                String conv = e.getKey();
                List<W> rows = e.getValue();
                boolean group = false;
                long lo = Long.MAX_VALUE, hi = 0, top = Long.MAX_VALUE;
                for (W r : rows) {
                    group |= r.group;
                    // الأقدم في القائمة لا يكون أحدث ممن فوقه: «11:50 م» تحت «9:00 ص» هي الأمس
                    r.time = r.time.notAfter(top);
                    if (r.time.prec < RowTime.NONE) top = r.time.to;
                    lo = Math.min(lo, r.time.from); hi = Math.max(hi, r.time.to);
                }
                List<Old> old = new ArrayList<>();
                try (Cursor k = d.rawQuery(OLD + " AND ts BETWEEN ? AND ? ORDER BY ts, _id", new String[]{pkg, conv, String.valueOf(lo - 2 * DAY), String.valueOf(hi + DAY)})) {
                    while (k.moveToNext()) old.add(old(k));
                }
                long prev = 0, last = 0;
                for (int i = rows.size() - 1; i >= 0; i--) { // من الأقدم إلى الأحدث، فيثبت ترتيب الدقيقة الواحدة
                    W r = rows.get(i);
                    String sender = r.sender.isEmpty() ? conv : r.sender, who = Parse.senderKey(sender);
                    boolean gone = Parse.isDeleted(r.text);
                    Old hit = null;
                    if (gone) {
                        int open = 0;
                        Old cand = null;
                        for (Old o : old) if (!o.used && o.who.equals(who) && r.time.has(o.ts) && !shown(rows, o, conv)) {
                            if (o.deleted) { hit = o; break; }
                            open++; cand = o;
                        }
                        if (hit == null && open == 1) {
                            hit = cand;
                            ContentValues v = new ContentValues();
                            v.put("deleted", 1);
                            d.update("msg", v, "_id=?", new String[]{String.valueOf(hit.id)});
                            hit.deleted = changed = true;
                        }
                    } else {
                        for (int pass = 0; pass < 3 && hit == null; pass++) for (Old o : old) {
                            if (o.used || (!o.who.equals(who) && !(o.mention && o.who.equals(Parse.senderKey(conv))))) continue;
                            boolean when = pass == 0 ? r.time.has(o.ts) || o.w == 3
                                    : pass == 1 ? r.text.length() >= 12 && r.time.prec < RowTime.NONE && o.ts >= r.time.from - 90_000 && o.ts <= r.time.to + 90_000
                                    : stale && o.w > 0 && r.time.prec == RowTime.MINUTE && r.time.has(o.ts + DAY);
                            if (when && Parse.sameText(r.text, o.text)) { hit = o; break; }
                        }
                    }
                    if (hit != null) {
                        hit.used = true;
                        prev = Math.max(prev, hit.ts);
                        ContentValues v = new ContentValues();
                        if (!gone && Parse.fuller(r.text, hit.text)) v.put("text", r.text);
                        if (!gone && hit.mention && !hit.who.equals(who)) v.put("sender", sender);
                        if (v.size() > 0) { d.update("msg", v, "_id=?", new String[]{String.valueOf(hit.id)}); changed = true; }
                        continue;
                    }
                    long ts = Math.min(r.time.to, Math.max(r.time.from, prev + 1));
                    prev = ts; last = Math.max(last, ts);
                    ContentValues v = new ContentValues();
                    v.put("pkg", pkg); v.put("conv", conv); v.put("sender", sender); v.put("ts", ts); v.put("me", 0); v.put("w", r.time.prec);
                    String kind = gone ? Parse.TEXT : Parse.kindOf(r.text);
                    v.put("text", gone ? "" : r.text); v.put("kind", kind);
                    if (gone) { v.put("deleted", 1); v.put("unseen", 1); }
                    if (Parse.VOICE.equals(kind)) v.put("dur", Parse.duration(r.text));
                    if (d.insert("msg", null, v) != -1) added++;
                }
                if (last > 0) {
                    // لا تدخل «غير مردود عليها»: الغرفة المكتومة لا تنتظر ردًا، وإلا امتلأت بها القائمة
                    d.execSQL("INSERT OR IGNORE INTO conv(pkg, conv, grp, lastTs) VALUES(?,?,?,?)", new Object[]{pkg, conv, group ? 1 : 0, last});
                    d.execSQL("UPDATE conv SET grp=max(grp,?), lastTs=max(lastTs,?) WHERE pkg=? AND conv=?", new Object[]{group ? 1 : 0, last, pkg, conv});
                    if (!group && Parse.isPhoneTitle(conv)) noteNumber(d, Parse.phoneFromTitle(conv), conv, last);
                }
            }
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
        return added == 0 && changed ? -1 : added;
    }

    /** هل ما زال نص هذا الصف ظاهرًا في الأداة؟ عندها ليس هو الذي حُذف. */
    private static boolean shown(List<W> rows, Old o, String conv) {
        for (W r : rows) if (r.time.has(o.ts) && Parse.senderKey(r.sender.isEmpty() ? conv : r.sender).equals(o.who) && Parse.sameText(r.text, o.text)) return true;
        return false;
    }

    /** كم صفًا من هذه الصفوف محفوظ من قبل؟ {المحفوظ، ومنه ما جاء من الأداة}. */
    int[] known(String pkg, List<W> rows) {
        int n = 0, w = 0;
        for (W r : rows) {
            try (Cursor k = getReadableDatabase().rawQuery(OLD + " AND (ts BETWEEN ? AND ? OR (w>0 AND ts BETWEEN ? AND ?) OR w=3)",
                    new String[]{pkg, r.conv, String.valueOf(r.time.from), String.valueOf(r.time.to), String.valueOf(r.time.from - DAY), String.valueOf(r.time.to - DAY)})) {
                while (k.moveToNext()) {
                    Old o = old(k);
                    if (!Parse.sameText(r.text, o.text) && !(o.deleted && Parse.isDeleted(r.text))) continue;
                    n++;
                    if (o.w > 0) w++;
                    break;
                }
            }
        }
        return new int[]{n, w};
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
                + " (SELECT text FROM msg m WHERE m.pkg=c.pkg AND m.conv=c.conv ORDER BY ts DESC, _id DESC LIMIT 1),"
                + " (SELECT sender FROM msg m WHERE m.pkg=c.pkg AND m.conv=c.conv ORDER BY ts DESC, _id DESC LIMIT 1),"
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
                "SELECT _id, ts, sender, text, kind, dur, me, deleted, unseen, mention, w FROM msg WHERE pkg=? AND conv=?"
                        + " ORDER BY ts DESC, _id DESC LIMIT " + limit, new String[]{pkg, conv})) {
            while (k.moveToNext()) {
                Msg m = new Msg();
                m.pkg = pkg; m.conv = conv;
                m.id = k.getLong(0); m.ts = k.getLong(1); m.sender = k.getString(2); m.text = k.getString(3);
                m.kind = k.getString(4); m.dur = k.getString(5); m.me = k.getInt(6) == 1;
                m.deleted = k.getInt(7) == 1; m.unseen = k.getInt(8) == 1; m.mention = k.getInt(9) == 1; m.w = k.getInt(10);
                out.add(0, m);
            }
        }
        return out;
    }

    /** بصمة المحادثة: تتغير لو وصلت رسالة أو حُذفت، فلا تُعاد كتابة الشاشة بلا سبب. */
    String stamp(String pkg, String conv) {
        try (Cursor k = getReadableDatabase().rawQuery("SELECT coalesce(max(_id),0), count(*), coalesce(sum(deleted),0), coalesce(sum(w),0), coalesce(sum(length(text)),0) FROM msg WHERE pkg=? AND conv=?", new String[]{pkg, conv})) {
            return k.moveToFirst() ? k.getLong(0) + "/" + k.getLong(1) + "/" + k.getLong(2) + "/" + k.getLong(3) + "/" + k.getLong(4) : "";
        }
    }

    boolean isGroup(String pkg, String conv) {
        try (Cursor k = getReadableDatabase().rawQuery("SELECT grp FROM conv WHERE pkg=? AND conv=?", new String[]{pkg, conv})) {
            return k.moveToFirst() && k.getInt(0) == 1;
        }
    }

    /** هل تصل إشعارات من نسخة واتساب المزدوجة؟ */
    boolean hasDual() {
        try (Cursor k = getReadableDatabase().rawQuery("SELECT 1 FROM conv WHERE pkg LIKE '%:dual' LIMIT 1", null)) { return k.moveToFirst(); }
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
