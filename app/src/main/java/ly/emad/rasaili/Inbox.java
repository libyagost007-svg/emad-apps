package ly.emad.rasaili;

import android.content.Context;
import android.database.Cursor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 1.23: رسائل المصارف والشركات جاهزة في الذاكرة لكل شاشة فيها حسابات أو أرصدة.
 * قبله كانت كل شاشة، وكل تغيير شهر، تقرأ كل الرسائل الواردة من مخزن الجوال وتفرزها رسالة رسالة من جديد.
 * الآن: قراءة كاملة مرة واحدة، وبعدها مع كل فتح نقرأ أرقام الرسائل وتواريخها فقط، ثم نصوص الجديدة وحدها، ونشيل المحذوفة.
 * لا شيء يُحفظ في ملف، ولا يعمل شيء في الخلفية.
 */
final class Inbox {
    private Inbox() { }

    /** رسالة شركة (رصيد أو باقة). */
    static final class Tel {
        final long id, date; final int sub; final String address, body;
        private LineParse.Info info; private String infoKey; private int may = -1;
        Tel(long id, long date, int sub, String address, String body) { this.id = id; this.date = date; this.sub = sub; this.address = address; this.body = body; }

        int may() { int m = may; if (m < 0) may = m = LineParse.may(body); return m; }

        /** قراءة الرسالة مرة واحدة. day: السنة والمنطقة الزمنية، لأن التاريخ بدون سنة يُحسب بالسنة الحالية. */
        synchronized LineParse.Info info(String key) {
            if (info == null || !key.equals(infoKey)) { info = LineParse.parse(body, date); infoKey = key; }
            return info;
        }
    }

    /** لقطة ثابتة لا تتغير بعد نشرها. bank من الأقدم للأحدث، وtel من الأحدث للأقدم. */
    static final class Snap {
        final List<Ledger.Tx> bank; final List<Tel> tel;
        Snap(List<Ledger.Tx> bank, List<Tel> tel) { this.bank = bank; this.tel = tel; }
    }

    // تحت القفل: كل الرسائل الواردة المعروفة (مرتبة بالرقم) وتواريخها
    private static long[] ids = new long[0], dates = new long[0];
    private static Snap snap;

    private static final int BATCH = 400, FULL = 1200;

    /** اللقطة بعد التأكد من المخزن. نفس الكائن يرجع لو لم يتغير شيء. */
    static synchronized Snap now(Context c) {
        RuntimeException err = null;
        for (int k = 0; k < 3; k++) {
            try { return read(c); }
            catch (RuntimeException e) { // المخزن انقطع وسط القراءة: نعيدها
                err = e;
                try { Thread.sleep(250); } catch (InterruptedException x) { break; }
            }
        }
        throw err;
    }

    private static Snap read(Context c) {
        long[][] now = list(c);
        long[] ni = now[0], nd = now[1];
        if (snap != null && Arrays.equals(ni, ids) && Arrays.equals(nd, dates)) return snap;
        // المحذوف والجديد: القائمتان مرتبتان بالرقم. رقم رجع بتاريخ آخر = رسالة ثانية
        Set<Long> gone = new HashSet<>();
        LongList added = new LongList();
        int i = 0, j = 0;
        while (i < ids.length || j < ni.length) {
            if (j == ni.length || i < ids.length && ids[i] < ni[j]) gone.add(ids[i++]);
            else if (i == ids.length || ni[j] < ids[i]) added.add(ni[j++]);
            else { if (dates[i] != nd[j]) { gone.add(ids[i]); added.add(ni[j]); } i++; j++; }
        }
        List<Ledger.Tx> bank = new ArrayList<>(); List<Tel> tel = new ArrayList<>();
        if (snap != null) {
            for (Ledger.Tx t : snap.bank) if (!gone.contains(t.id)) bank.add(t);
            for (Tel t : snap.tel) if (!gone.contains(t.id)) tel.add(t);
        }
        long[] want = added.array();
        boolean[] seen = new boolean[want.length];
        if (want.length > FULL) take(c, Sms.bodies(c, null), want, seen, bank, tel);
        // الباقي (أو كل الجديد لو قليل) بأرقامه
        LongList rest = new LongList();
        for (int k = 0; k < want.length; k++) if (!seen[k]) rest.add(want[k]);
        long[] r = rest.array();
        for (int k = 0; k < r.length; k += BATCH) {
            StringBuilder b = new StringBuilder("_id IN (");
            for (int x = k; x < Math.min(r.length, k + BATCH); x++) b.append(x > k ? "," : "").append(r[x]);
            take(c, Sms.bodies(c, b.append(')').toString()), want, seen, bank, tel);
        }
        // انحذفت بين القراءتين: لا نسجلها، والفتح القادم يتأكد من جديد
        int lost = 0;
        for (boolean s : seen) if (!s) lost++;
        if (lost > 0) {
            LongList ki = new LongList(), kd = new LongList();
            for (int k = 0; k < ni.length; k++) { int w = Arrays.binarySearch(want, ni[k]); if (w < 0 || seen[w]) { ki.add(ni[k]); kd.add(nd[k]); } }
            ni = ki.array(); nd = kd.array();
        }
        Collections.sort(bank, (x, y) -> x.date != y.date ? Long.compare(x.date, y.date) : Long.compare(x.id, y.id));
        Collections.sort(tel, (x, y) -> x.date != y.date ? Long.compare(y.date, x.date) : Long.compare(x.id, y.id));
        ids = ni; dates = nd;
        return snap = new Snap(bank, tel);
    }

    private static long[][] list(Context c) {
        LongList a = new LongList(), b = new LongList();
        try (Cursor cur = Sms.numbers(c)) {
            long last = Long.MIN_VALUE;
            while (cur != null && cur.moveToNext()) {
                long id = cur.getLong(0);
                if (id <= last) continue; // صف انزاح وسط القراءة
                last = id; a.add(id); b.add(cur.getLong(1));
            }
        }
        return new long[][]{a.array(), b.array()};
    }

    private static void take(Context c, Cursor from, long[] want, boolean[] seen, List<Ledger.Tx> bank, List<Tel> tel) {
        try (Cursor cur = from) {
            while (cur != null && cur.moveToNext()) {
                int k = Arrays.binarySearch(want, cur.getLong(0));
                if (k < 0 || seen[k]) continue;
                seen[k] = true;
                String address = cur.getString(2), body = cur.getString(3);
                if (body == null) body = "";
                int kind = Parse.kind(address, body);
                if (kind == Parse.BANK) bank.add(new Ledger.Tx(want[k], cur.getLong(1), cur.getLong(4), Contacts.display(c, address), address, body));
                else if (kind == Parse.TELECOM) tel.add(new Tel(want[k], cur.getLong(4), cur.isNull(5) ? -1 : cur.getInt(5), address, body));
            }
        }
    }

    /** للاختبار: كأن التطبيق انفتح من الصفر. */
    static synchronized void forget() { ids = new long[0]; dates = new long[0]; snap = null; }

    private static final class LongList {
        private long[] a = new long[256]; private int n;
        void add(long v) { if (n == a.length) a = Arrays.copyOf(a, n * 2); a[n++] = v; }
        long[] array() { return Arrays.copyOf(a, n); }
    }
}
