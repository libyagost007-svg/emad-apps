package ly.emad.rasaili;

import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * سجل التسليم: لكل رسالة مرسلة وقت الضغط على إرسال، ووقت خروجها من الجوال،
 * ووقت التسليم أو الفشل وسببه. محفوظ في قاعدة التطبيق، فيبقى حتى لو انمسحت الرسالة.
 */
final class DLog {
    private DLog() { }

    static final int QUEUED = 0, PENDING = 1, DELIVERED = 2, FAILED = 3, SEND_FAILED = 4, SENT = 5;
    /** تبويبات السجل. */
    static final int ALL = 0, TAB_OK = 1, TAB_WAIT = 2, TAB_FAIL = 3;

    static final class E {
        long id = -1, msg = -1, queued, sent, done;
        String address, body;
        int sub = -1, parts = 1, status, code;
        boolean legacy;

        boolean failed() { return status == FAILED || status == SEND_FAILED; }
        boolean waiting() { return status == PENDING || status == QUEUED; }
    }

    static void create(SQLiteDatabase d) {
        d.execSQL("CREATE TABLE IF NOT EXISTS dlog(_id INTEGER PRIMARY KEY AUTOINCREMENT, msg INTEGER, address TEXT, body TEXT, "
                + "sub INTEGER, parts INTEGER, queued INTEGER, sent INTEGER, done INTEGER, status INTEGER, code INTEGER)");
        d.execSQL("CREATE INDEX IF NOT EXISTS dlog_queued ON dlog(queued)");
        d.execSQL("CREATE INDEX IF NOT EXISTS dlog_msg ON dlog(msg)");
    }

    private static SQLiteDatabase w(Context c) { return Db.get(c).getWritableDatabase(); }

    /** لحظة الضغط على إرسال. */
    static long start(Context c, Uri uri, String address, String body, int sub, int parts) {
        try {
            ContentValues v = new ContentValues();
            v.put("msg", uri != null && "content".equals(uri.getScheme()) ? parseId(uri) : -1);
            v.put("address", address); v.put("body", body); v.put("sub", sub); v.put("parts", parts);
            v.put("queued", System.currentTimeMillis()); v.put("sent", 0); v.put("done", 0);
            v.put("status", QUEUED); v.put("code", 0);
            return w(c).insert("dlog", null, v);
        } catch (Exception e) { return -1; }
    }

    private static long parseId(Uri u) { try { return ContentUris.parseId(u); } catch (Exception e) { return -1; } }

    /** نتيجة الإرسال من الجوال. ترجع true لو تغيّرت الحالة لأول مرة (عشان ما نكرر الإشعار في الرسائل الطويلة). */
    static boolean sent(Context c, long id, boolean ok, boolean reportRequested, int code) {
        if (id < 0) return false;
        E e = get(c, id);
        if (e == null) return false;
        if (e.status == SEND_FAILED || e.status == DELIVERED || e.status == FAILED) return false;
        ContentValues v = new ContentValues();
        long now = System.currentTimeMillis();
        if (ok) { v.put("sent", now); v.put("status", reportRequested ? PENDING : SENT); }
        else { v.put("done", now); v.put("status", SEND_FAILED); v.put("code", code); }
        try { w(c).update("dlog", v, "_id=" + id, null); } catch (Exception ex) { return false; }
        return true;
    }

    /** تقرير الشبكة. tp = رمز الحالة GSM. ترجع الحالة الجديدة. */
    static int delivered(Context c, long id, int tp) {
        if (id < 0) return -1;
        E e = get(c, id);
        if (e == null) return -1;
        ContentValues v = new ContentValues();
        long now = System.currentTimeMillis();
        int st = tp < 0x20 ? DELIVERED : tp >= 0x40 ? FAILED : PENDING;
        v.put("status", st);
        v.put("code", tp);
        if (st != PENDING) v.put("done", now);
        if (e.sent == 0) v.put("sent", e.queued); // جاء التقرير قبل نتيجة الإرسال (نادر)
        try { w(c).update("dlog", v, "_id=" + id, null); } catch (Exception ignored) { }
        return st;
    }

    static E get(Context c, long id) {
        try (Cursor k = Db.get(c).getReadableDatabase().query("dlog", null, "_id=" + id, null, null, null, null)) {
            return k.moveToFirst() ? row(k) : null;
        } catch (Exception e) { return null; }
    }

    private static E row(Cursor k) {
        E e = new E();
        e.id = k.getLong(k.getColumnIndexOrThrow("_id"));
        e.msg = k.getLong(k.getColumnIndexOrThrow("msg"));
        e.address = k.getString(k.getColumnIndexOrThrow("address"));
        e.body = k.getString(k.getColumnIndexOrThrow("body"));
        e.sub = k.getInt(k.getColumnIndexOrThrow("sub"));
        e.parts = k.getInt(k.getColumnIndexOrThrow("parts"));
        e.queued = k.getLong(k.getColumnIndexOrThrow("queued"));
        e.sent = k.getLong(k.getColumnIndexOrThrow("sent"));
        e.done = k.getLong(k.getColumnIndexOrThrow("done"));
        e.status = k.getInt(k.getColumnIndexOrThrow("status"));
        e.code = k.getInt(k.getColumnIndexOrThrow("code"));
        return e;
    }

    static boolean matches(E e, int tab) {
        switch (tab) {
            case TAB_OK: return e.status == DELIVERED;
            case TAB_WAIT: return e.waiting();
            case TAB_FAIL: return e.failed();
            default: return true;
        }
    }

    /**
     * رسائل الفترة من الأحدث للأقدم. الرسائل المرسلة قبل السجل (أو من تطبيق ثاني) تنضاف من
     * قاعدة رسائل الجوال بوقت الإرسال والحالة بس.
     */
    static List<E> range(Context c, long from, long to, int tab, int limit) {
        List<E> out = new ArrayList<>();
        Set<Long> known = new HashSet<>();
        try (Cursor k = Db.get(c).getReadableDatabase().query("dlog", null, "queued BETWEEN " + from + " AND " + to,
                null, null, null, "queued DESC", String.valueOf(Math.max(limit, 1) * 2))) {
            while (k.moveToNext()) {
                E e = row(k);
                if (e.msg >= 0) known.add(e.msg);
                if (matches(e, tab)) out.add(e);
            }
        } catch (Exception ignored) { }
        try (Cursor k = c.getContentResolver().query(Uri.parse("content://sms"),
                new String[]{"_id", "address", "body", "date", "type", "status", "sub_id"},
                "type IN (2,5) AND date BETWEEN " + from + " AND " + to, null, "date DESC LIMIT " + Math.max(limit, 1) * 2)) {
            while (k != null && k.moveToNext()) {
                long id = k.getLong(0);
                if (known.contains(id)) continue;
                E e = new E();
                e.legacy = true;
                e.msg = id;
                e.address = k.getString(1);
                e.body = k.getString(2);
                e.queued = e.sent = k.getLong(3);
                int type = k.getInt(4), st = k.isNull(5) ? -1 : k.getInt(5);
                try { e.sub = k.getInt(6); } catch (Exception ex) { e.sub = -1; }
                e.status = type == 5 ? SEND_FAILED : st == 0 ? DELIVERED : st == 32 ? PENDING : st >= 64 ? FAILED : SENT;
                if (matches(e, tab)) out.add(e);
            }
        } catch (Exception ignored) { }
        out.sort((a, b) -> Long.compare(b.queued, a.queued));
        return out.size() > limit ? new ArrayList<>(out.subList(0, limit)) : out;
    }

    /** رسالة من قاعدة رسائل الجوال (قبل السجل). */
    static E legacy(Context c, long mid) {
        if (mid < 0) return null;
        try (Cursor k = c.getContentResolver().query(Uri.parse("content://sms"),
                new String[]{"_id", "address", "body", "date", "type", "status", "sub_id"}, "_id=" + mid, null, null)) {
            if (k == null || !k.moveToFirst()) return null;
            E e = new E();
            e.legacy = true;
            e.msg = mid;
            e.address = k.getString(1);
            e.body = k.getString(2);
            e.queued = e.sent = k.getLong(3);
            int type = k.getInt(4), st = k.isNull(5) ? -1 : k.getInt(5);
            try { e.sub = k.getInt(6); } catch (Exception ex) { e.sub = -1; }
            e.status = type == 5 ? SEND_FAILED : st == 0 ? DELIVERED : st == 32 ? PENDING : st >= 64 ? FAILED : SENT;
            return e;
        } catch (Exception e) { return null; }
    }

    static void clear(Context c) { try { w(c).delete("dlog", null, null); } catch (Exception ignored) { } }

    // ---------------- الأسباب بالعربي ----------------

    /** سبب فشل الإرسال من الجوال (نتيجة SmsManager). */
    static String sendReason(int code) {
        switch (code) {
            case 2: return "الإرسال متوقف (وضع الطيران أو الخط مغلق)";
            case 4: return "لا توجد تغطية";
            case 9: return "الشبكة غير متاحة";
            case 3: return "خطأ في الرسالة";
            case 5: return "تم بلوغ الحد المسموح من الرسائل";
            case 7: case 8: return "الرقم القصير غير مسموح";
            case 10: return "الشبكة رفضت الإرسال";
            case 1: return "الشبكة رفضت الإرسال (رصيد أو خدمة)";
            case -1: return "تعذّر الإرسال من الجوال";
            default: return "تعذّر الإرسال (رمز " + code + ")";
        }
    }

    /** سبب فشل التسليم من الشبكة (رمز الحالة GSM 03.40). */
    static String netReason(int tp) {
        switch (tp) {
            case 0x20: case 0x60: return "الشبكة مزدحمة";
            case 0x21: case 0x61: return "جوال الطرف الثاني مشغول";
            case 0x22: case 0x62: return "لا يوجد رد من جوال الطرف الثاني";
            case 0x23: case 0x63: return "الخدمة مرفوضة";
            case 0x24: case 0x64: case 0x44: return "الخدمة غير متاحة";
            case 0x25: case 0x65: return "خطأ في جوال الطرف الثاني";
            case 0x41: return "الرقم لا يستقبل الرسائل";
            case 0x42: return "جوال الطرف الثاني رفض الرسالة";
            case 0x43: return "الرقم غير متاح";
            case 0x45: return "لا يوجد ربط بين الشبكتين";
            case 0x46: return "انتهت مدة صلاحية الرسالة (كان الجوال مغلقاً)";
            case 0x47: case 0x48: return "حُذفت الرسالة من مركز الرسائل";
            case 0x49: return "الرسالة غير موجودة في مركز الرسائل";
            case 0x40: return "خطأ في الشبكة";
            default: return "أفادت الشبكة بأن الرسالة لم تصل";
        }
    }

    static String reason(E e) {
        if (e.status == SEND_FAILED) return e.legacy ? "لم تخرج الرسالة من الجوال" : sendReason(e.code);
        if (e.status == FAILED) return e.legacy ? "أفادت الشبكة بأن الرسالة لم تصل" : netReason(e.code);
        return null;
    }

    static String statusName(E e) {
        switch (e.status) {
            case DELIVERED: return "تم التسليم";
            case PENDING: return "قيد التسليم";
            case QUEUED: return "قيد الإرسال";
            case FAILED: return "فشل التسليم";
            case SEND_FAILED: return "لم يتم الإرسال";
            default: return "أُرسلت بدون تقرير";
        }
    }

    // ---------------- أوقات ومدد ----------------

    static String dur(long ms) {
        long s = Math.max(0, ms / 1000);
        if (s < 60) return plural(s, "ثانية", "ثانيتين", "ثوانٍ", "ثانية");
        long m = s / 60;
        if (m < 60) return plural(m, "دقيقة", "دقيقتين", "دقائق", "دقيقة");
        long h = m / 60, rm = m % 60;
        String hs = plural(h, "ساعة", "ساعتين", "ساعات", "ساعة");
        if (h >= 48) return plural(h / 24, "يوم", "يومين", "أيام", "يوم");
        return rm == 0 ? hs : hs + " و" + plural(rm, "دقيقة", "دقيقتين", "دقائق", "دقيقة");
    }

    static String plural(long n, String one, String two, String few, String many) {
        if (n == 1) return one;
        if (n == 2) return two;
        if (n >= 3 && n <= 10) return n + " " + few;
        return n + " " + many;
    }
}
