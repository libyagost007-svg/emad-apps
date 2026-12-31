package ly.emad.rasaili;

import android.app.PendingIntent;
import android.app.role.RoleManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.Telephony;
import android.telephony.SmsManager;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** قراءة الرسائل وكتابتها وإرسالها من مخزن رسائل أندرويد. */
final class Sms {
    private Sms() { }

    static final Uri ALL = Telephony.Sms.CONTENT_URI;
    static final int INBOX = 1, SENT = 2, OUTBOX = 4, FAILED = 5, QUEUED = 6;

    static final class Msg {
        long id, thread, date; String address, body; int type, sub, status; boolean read;
        boolean incoming() { return type == INBOX; }
    }

    static final class Thread {
        long id, date; String address, name, snippet; int unread, category, lastType; boolean known;
        Db.Flags flags;
    }

    static boolean isDefault(Context c) {
        if (Build.VERSION.SDK_INT >= 29) {
            RoleManager rm = c.getSystemService(RoleManager.class);
            return rm != null && rm.isRoleHeld(RoleManager.ROLE_SMS);
        }
        return c.getPackageName().equals(Telephony.Sms.getDefaultSmsPackage(c));
    }

    static boolean canRead(Context c) {
        return c.checkSelfPermission(android.Manifest.permission.READ_SMS) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    private static final String[] COLS = {"_id", "thread_id", "address", "body", "date", "type", "read", "sub_id", "status"};

    private static Msg msg(Cursor c) {
        Msg m = new Msg();
        m.id = c.getLong(0); m.thread = c.getLong(1); m.address = c.getString(2); m.body = c.getString(3);
        m.date = c.getLong(4); m.type = c.getInt(5); m.read = c.getInt(6) == 1;
        m.sub = c.isNull(7) ? -1 : c.getInt(7); m.status = c.isNull(8) ? -1 : c.getInt(8);
        if (m.body == null) m.body = "";
        return m;
    }

    private static Cursor query(Context c, String sel, String[] args, String order) {
        try {
            return c.getContentResolver().query(ALL, COLS, sel, args, order);
        } catch (Exception e) {
            // بعض الأجهزة لا تعرف عمود sub_id
            String[] cols = {"_id", "thread_id", "address", "body", "date", "type", "read", "-1 AS sub_id", "status"};
            try { return c.getContentResolver().query(ALL, cols, sel, args, order); } catch (Exception e2) { return null; }
        }
    }

    /** كل المحادثات، الأحدث أولاً. */
    /** طريقة سريعة: جدول المحادثات الجاهز في أندرويد بدل قراءة كل الرسائل. */
    private static List<Thread> threadsFast(Context c) {
        Map<Long, String> addr = new java.util.HashMap<>();
        try (Cursor cur = c.getContentResolver().query(Uri.parse("content://mms-sms/canonical-addresses"), new String[]{"_id", "address"}, null, null, null)) {
            while (cur != null && cur.moveToNext()) addr.put(cur.getLong(0), cur.getString(1));
        }
        Map<Long, Integer> unread = new java.util.HashMap<>();
        try (Cursor cur = c.getContentResolver().query(ALL, new String[]{"thread_id"}, "type=1 AND read=0", null, null)) {
            while (cur != null && cur.moveToNext()) unread.merge(cur.getLong(0), 1, Integer::sum);
        }
        Map<Long, Long> failed = new java.util.HashMap<>();
        try (Cursor cur = c.getContentResolver().query(ALL, new String[]{"thread_id", "date"}, "type=5", null, null)) {
            while (cur != null && cur.moveToNext()) failed.merge(cur.getLong(0), cur.getLong(1), Math::max);
        }
        List<Thread> out = new ArrayList<>();
        try (Cursor cur = c.getContentResolver().query(Uri.parse("content://mms-sms/conversations?simple=true"),
                new String[]{"_id", "date", "recipient_ids", "snippet", "message_count"}, null, null, "date DESC")) {
            if (cur == null) return null;
            while (cur.moveToNext()) {
                if (cur.getInt(4) <= 0) continue;
                Thread t = new Thread();
                t.id = cur.getLong(0); t.date = cur.getLong(1); t.snippet = cur.getString(3);
                String ids = cur.getString(2);
                String a0 = null;
                if (ids != null) {
                    StringBuilder b = new StringBuilder();
                    for (String id : ids.trim().split(" ")) {
                        try { String x = addr.get(Long.parseLong(id)); if (x != null) { if (b.length() > 0) b.append(", "); b.append(x); if (a0 == null) a0 = x; } } catch (Exception ignored) { }
                    }
                }
                t.address = a0 == null ? "" : a0;
                if (t.snippet == null) t.snippet = "";
                Integer u = unread.get(t.id);
                t.unread = u == null ? 0 : u;
                Long fd = failed.get(t.id);
                t.lastType = fd != null && fd >= t.date ? FAILED : INBOX;
                out.add(t);
            }
        }
        return out;
    }

    static List<Thread> threads(Context c) {
        if (!canRead(c)) return new ArrayList<>();
        Map<String, Db.Flags> flags = Db.get(c).allFlags();
        List<Thread> fast = null;
        try { fast = threadsFast(c); } catch (Exception ignored) { }
        if (fast != null && !fast.isEmpty()) return finish(c, fast, flags);
        Map<Long, Thread> map = new LinkedHashMap<>();
        try (Cursor cur = query(c, "type IN (1,2,4,5,6)", null, "date DESC")) {
            while (cur != null && cur.moveToNext()) {
                long tid = cur.getLong(1);
                Thread t = map.get(tid);
                boolean unread = cur.getInt(5) == INBOX && cur.getInt(6) == 0;
                if (t == null) {
                    t = new Thread();
                    t.id = tid; t.address = cur.getString(2); t.snippet = cur.getString(3); t.date = cur.getLong(4);
                    t.lastType = cur.getInt(5);
                    if (t.address == null) t.address = "";
                    if (t.snippet == null) t.snippet = "";
                    map.put(tid, t);
                }
                if (unread) t.unread++;
            }
        }
        return finish(c, new ArrayList<>(map.values()), flags);
    }

    private static List<Thread> finish(Context c, List<Thread> out, Map<String, Db.Flags> flags) {
        Contacts.preload(c);
        for (Thread t : out) {
            String n = Contacts.name(c, t.address);
            t.known = n != null;
            t.name = n != null ? n : t.address;
            t.category = Parse.category(t.address, t.snippet, t.known);
            Db.Flags f = flags.get(Db.key(t.address));
            t.flags = f != null ? f : new Db.Flags();
        }
        // المثبتة أولاً
        List<Thread> pinned = new ArrayList<>(), rest = new ArrayList<>();
        for (Thread t : out) (t.flags.pinned ? pinned : rest).add(t);
        pinned.addAll(rest);
        return pinned;
    }

    /** آخر limit رسالة فقط (للعرض الفوري عند فتح المحادثة). */
    static List<Msg> messages(Context c, long thread, int limit) {
        List<Msg> l = new ArrayList<>();
        try (Cursor cur = query(c, "thread_id=? AND type IN (1,2,4,5,6)", new String[]{"" + thread}, "date DESC LIMIT " + limit)) {
            while (cur != null && cur.moveToNext()) l.add(0, msg(cur));
        } catch (Exception ignored) { }
        return l;
    }

    static List<Msg> messages(Context c, long thread) {
        List<Msg> l = new ArrayList<>();
        try (Cursor cur = query(c, "thread_id=? AND type IN (1,2,4,5,6)", new String[]{"" + thread}, "date ASC")) {
            while (cur != null && cur.moveToNext()) l.add(msg(cur));
        }
        return l;
    }

    /** رسائل لبحث أو ملخص: كل الرسائل الواردة (أو الكل). */
    static List<Msg> all(Context c, boolean inboxOnly) {
        List<Msg> l = new ArrayList<>();
        try (Cursor cur = query(c, inboxOnly ? "type=1" : "type IN (1,2,4,5,6)", null, "date DESC")) {
            while (cur != null && cur.moveToNext()) l.add(msg(cur));
        }
        return l;
    }

    /**
     * لشاشة البحث: كل الرسائل بترتيب دخولها، الأحدث أولاً. الترتيب بالتاريخ كان يجبر المخزن على فرز كل الرسائل بنصوصها
     * من جديد مع كل دفعة يعطيها؛ الترتيب برقم الرسالة جاهز عنده، والفرز بالتاريخ يصير على النتائج فقط.
     */
    static Cursor scan(Context c, long thread) {
        return thread >= 0 ? query(c, "thread_id=?", new String[]{"" + thread}, "_id DESC") : query(c, null, null, "_id DESC");
    }

    /** لفهرس Inbox: أرقام الرسائل الواردة وتواريخها فقط، بترتيب الرقم. */
    static Cursor numbers(Context c) {
        try { return c.getContentResolver().query(ALL, new String[]{"_id", "date"}, "type=1", null, "_id ASC"); }
        catch (SecurityException e) { return null; } // بدون إذن قراءة الرسائل: لا رسائل
    }

    /** لفهرس Inbox: الرسائل الواردة بنصوصها. الترتيب بالرقم جاهز عند المخزن، والفرز بالتاريخ يصير في الذاكرة. */
    static Cursor bodies(Context c, String only) {
        String sel = only == null ? "type=1" : "type=1 AND " + only;
        try { return c.getContentResolver().query(ALL, new String[]{"_id", "thread_id", "address", "body", "date", "sub_id"}, sel, null, "_id ASC"); }
        catch (SecurityException e) { return null; }
        catch (Exception e) { return c.getContentResolver().query(ALL, new String[]{"_id", "thread_id", "address", "body", "date", "-1 AS sub_id"}, sel, null, "_id ASC"); }
    }

    /** صف من scan، أو null لو كان مسودة أو نوعاً لا يظهر في المحادثات. */
    static Msg row(Cursor cur) {
        int t = cur.getInt(5);
        return t == INBOX || t == SENT || t == OUTBOX || t == FAILED || t == QUEUED ? msg(cur) : null;
    }

    static long threadId(Context c, String address) {
        try { return Telephony.Threads.getOrCreateThreadId(c, address); } catch (Exception e) { return -1; }
    }

    static long threadOf(Context c, Uri msg) {
        if (msg == null) return -1;
        try (Cursor cur = c.getContentResolver().query(msg, new String[]{"thread_id"}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) return cur.getLong(0);
        } catch (Exception ignored) { }
        return -1;
    }

    static Uri insertIncoming(Context c, String address, String body, long date, long sent, int sub, boolean read) {
        ContentValues v = new ContentValues();
        v.put("address", address); v.put("body", body); v.put("date", date); v.put("date_sent", sent);
        v.put("read", read ? 1 : 0); v.put("seen", read ? 1 : 0); v.put("type", INBOX);
        if (sub >= 0) v.put("sub_id", sub);
        try { return c.getContentResolver().insert(Telephony.Sms.Inbox.CONTENT_URI, v); }
        catch (Exception e) { v.remove("sub_id"); try { return c.getContentResolver().insert(Telephony.Sms.Inbox.CONTENT_URI, v); } catch (Exception e2) { return null; } }
    }

    static void markRead(Context c, long thread) {
        ContentValues v = new ContentValues(); v.put("read", 1); v.put("seen", 1);
        try { c.getContentResolver().update(ALL, v, "thread_id=? AND read=0", new String[]{"" + thread}); } catch (Exception ignored) { }
    }

    static void markAllRead(Context c) {
        ContentValues v = new ContentValues(); v.put("read", 1); v.put("seen", 1);
        try { c.getContentResolver().update(ALL, v, "read=0", null); } catch (Exception ignored) { }
    }

    /** إرسال رسالة نصية من خط معيّن، وتسجيلها في المرسلة. يرجع رقم المحادثة. */
    static long send(Context c, String address, String body, int sub) { return send(c, address, body, sub, false); }

    /** callReply: الرد على مكالمة رفضتها من زر «رفض مع رسالة»؛ يتعلّم في السجل والمحادثة. */
    static long send(Context c, String address, String body, int sub, boolean callReply) {
        ContentValues v = new ContentValues();
        v.put("address", address); v.put("body", body); v.put("date", System.currentTimeMillis());
        v.put("read", 1); v.put("seen", 1); v.put("type", OUTBOX);
        if (sub >= 0) v.put("sub_id", sub);
        Uri uri = null;
        try { uri = c.getContentResolver().insert(Telephony.Sms.Sent.CONTENT_URI, v); } catch (Exception ignored) { }
        if (uri == null) {
            v.remove("sub_id");
            try { uri = c.getContentResolver().insert(ALL, v); } catch (Exception ignored) { }
        }
        if (uri != null) {
            ContentValues t = new ContentValues(); t.put("type", OUTBOX);
            try { c.getContentResolver().update(uri, t, null, null); } catch (Exception ignored) { }
        }
        long lid = -1;
        try {
            SmsManager sm;
            if (Build.VERSION.SDK_INT >= 31) {
                sm = c.getSystemService(SmsManager.class);
                if (sub >= 0) sm = sm.createForSubscriptionId(sub);
            } else {
                sm = sub >= 0 ? SmsManager.getSmsManagerForSubscriptionId(sub) : SmsManager.getDefault();
            }
            ArrayList<String> parts = sm.divideMessage(body);
            boolean report = Prefs.on(c, Tones.DELIVERY, true) && uri != null;
            lid = DLog.start(c, uri, address, body, sub, parts.size());
            if (callReply) CallReply.mark(c, lid, uri);
            ArrayList<PendingIntent> sentPi = new ArrayList<>();
            for (int i = 0; i < parts.size(); i++) {
                Intent si = new Intent(c, Receivers.Sent.class).setAction("ly.emad.rasaili.SENT")
                        .setData(uri != null ? uri : Uri.parse("rasaili://nouri/" + System.nanoTime()))
                        .putExtra("part", i).putExtra("parts", parts.size()).putExtra("address", address)
                        .putExtra("log", lid).putExtra("report", report).putExtra("sub", sub);
                sentPi.add(PendingIntent.getBroadcast(c, (int) (System.nanoTime() & 0xffffff) + i, si,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE));
            }
            ArrayList<PendingIntent> dlvPi = null;
            if (report) {
                dlvPi = new ArrayList<>();
                for (int i = 0; i < parts.size(); i++) {
                    Intent di = new Intent(c, Receivers.Delivered.class).setAction("ly.emad.rasaili.DELIVERED")
                            .setData(uri).putExtra("part", i).putExtra("parts", parts.size()).putExtra("address", address).putExtra("sub", sub).putExtra("log", lid);
                    dlvPi.add(PendingIntent.getBroadcast(c, (int) (System.nanoTime() & 0xffffff) + 100 + i, di,
                            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE));
                }
                ContentValues st = new ContentValues(); st.put("status", 32); // بانتظار التسليم
                try { c.getContentResolver().update(uri, st, null, null); } catch (Exception ignored) { }
            }
            if (parts.size() == 1) sm.sendTextMessage(address, null, body, sentPi.get(0), dlvPi == null ? null : dlvPi.get(0));
            else sm.sendMultipartTextMessage(address, null, parts, sentPi, dlvPi);
        } catch (Exception e) {
            if (uri != null) setType(c, uri, FAILED);
            if (lid < 0) lid = DLog.start(c, uri, address, body, sub, 1);
            if (DLog.sent(c, lid, false, false, -1)) Tones.failNotice(c, lid, true);
        }
        long tid = threadOf(c, uri);
        return tid >= 0 ? tid : threadId(c, address);
    }

    static void setType(Context c, Uri uri, int type) {
        ContentValues v = new ContentValues(); v.put("type", type);
        try { c.getContentResolver().update(uri, v, null, null); } catch (Exception ignored) { }
    }

    /** حذف رسالة (إلى سلة المحذوفات إن كانت مفعلة). */
    static void delete(Context c, Msg m) {
        if (Prefs.on(c, Prefs.TRASH, true)) Db.get(c).trash(m.address, m.body, m.date, m.type, m.sub);
        try { c.getContentResolver().delete(Uri.withAppendedPath(ALL, "" + m.id), null, null); } catch (Exception ignored) { }
    }

    static void deleteThread(Context c, long thread) {
        if (Prefs.on(c, Prefs.TRASH, true)) for (Msg m : messages(c, thread)) Db.get(c).trash(m.address, m.body, m.date, m.type, m.sub);
        try { c.getContentResolver().delete(ALL, "thread_id=?", new String[]{"" + thread}); } catch (Exception ignored) { }
    }

    /** إرجاع رسالة من السلة. */
    static void restore(Context c, String address, String body, long date, int type, int sub) {
        ContentValues v = new ContentValues();
        v.put("address", address); v.put("body", body); v.put("date", date); v.put("type", type); v.put("read", 1); v.put("seen", 1);
        if (sub >= 0) v.put("sub_id", sub);
        try { c.getContentResolver().insert(ALL, v); } catch (Exception e) { v.remove("sub_id"); try { c.getContentResolver().insert(ALL, v); } catch (Exception ignored) { } }
    }

    static boolean exists(Context c, String address, long date, String body) {
        try (Cursor cur = c.getContentResolver().query(ALL, new String[]{"_id"}, "address=? AND date=? AND body=?",
                new String[]{address, "" + date, body}, null)) {
            return cur != null && cur.moveToFirst();
        } catch (Exception e) { return false; }
    }
}
