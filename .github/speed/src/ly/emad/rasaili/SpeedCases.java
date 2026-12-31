package ly.emad.rasaili;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ContentProviderOperation;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.provider.ContactsContract;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/** «شن يصير لو…» لشاشة البحث على المخزن الحقيقي: كل نتيجة تتقارن بقاعدة 1.21 مكتوبة هنا بالحرف. */
final class SpeedCases {
    private final SpeedProbe p; private final Context c;
    private Activity a; private EditText q; private TextView sum; private List<?> res;

    SpeedCases(SpeedProbe p, Context c) { this.p = p; this.c = c; }

    void check(boolean ok, String what) { p.say((ok ? "PASS: " : "FAIL: ") + what); }

    /** قاعدة 1.21. */
    static boolean old(SearchQuery q, String body, String sender, long date) {
        String t = Parse.norm(body);
        if (!q.text.isEmpty()) {
            String low = (t + " " + (sender == null ? "" : sender)).toLowerCase(Locale.ROOT);
            for (String w : q.text.split(" ")) if (!low.contains(w)) return false;
        }
        if (q.month >= 0 || q.year >= 0) {
            Calendar k = Calendar.getInstance(); k.setTimeInMillis(date);
            if (q.month >= 0 && k.get(Calendar.MONTH) != q.month) return false;
            if (q.year >= 0 && k.get(Calendar.YEAR) != q.year) return false;
        }
        if (q.direction != 0 || !Double.isNaN(q.min) || !Double.isNaN(q.max)) {
            double v = Parse.amount(t);
            if (Double.isNaN(v)) return false;
            if (q.direction != 0 && Parse.direction(t) != q.direction) return false;
            if (!Double.isNaN(q.min) && v <= q.min) return false;
            if (!Double.isNaN(q.max) && v >= q.max) return false;
        }
        return true;
    }

    TreeSet<Long> want(String text) {
        SearchQuery sq = SearchQuery.parse(text); Map<String, Db.Flags> flags = Db.get(c).allFlags(); TreeSet<Long> ids = new TreeSet<>();
        for (Sms.Msg m : Sms.all(c, false)) {
            Db.Flags f = flags.get(Db.key(m.address));
            if (f != null && (f.hidden || f.locked)) continue;
            if (old(sq, m.body, Contacts.display(c, m.address), m.date)) ids.add(m.id);
        }
        return ids;
    }

    void open() throws Exception {
        a = p.startActivitySync(new Intent(c, SearchActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); bind();
    }

    void bind() throws Exception { q = (EditText) SpeedProbe.field(a, "q"); sum = (TextView) SpeedProbe.field(a, "summary"); res = (List<?>) SpeedProbe.field(a, "results"); }

    void type(String s) { p.runOnMainSync(() -> q.setText(s)); }

    void close() { p.runOnMainSync(a::finish); SystemClock.sleep(800); }

    long id(Object row) throws Exception { return ((SearchEngine.Row) row).m.id; }

    /** يستنى لين تثبت النتيجة على المطلوب. يرجع الوقت، أو -1. */
    long settle(TreeSet<Long> want, long max) throws Exception {
        long t0 = SystemClock.elapsedRealtime(), ok = -1; int stable = 0;
        while (SystemClock.elapsedRealtime() - t0 < max) {
            List<Object> now = new ArrayList<>(); String[] s = {""};
            p.runOnMainSync(() -> { now.addAll(res); s[0] = sum.getText().toString(); });
            boolean same = now.size() == want.size() && (want.isEmpty() ? s[0].startsWith("لا توجد") : s[0].startsWith(want.size() + " "));
            if (same) for (Object o : now) if (!want.contains(id(o))) { same = false; break; }
            if (same) { if (ok < 0) ok = SystemClock.elapsedRealtime() - t0; if (++stable >= 12) return ok; } else { ok = -1; stable = 0; }
            SystemClock.sleep(15);
        }
        return -1;
    }

    static int threads() { int n = 0; for (Thread t : Thread.getAllStackTraces().keySet()) if (t.getName().equals("search") && t.isAlive()) n++; return n; }

    void run() throws Exception {
        c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); SystemClock.sleep(400);
        // خانة المستقبل على طول بعد فتح التطبيق من الصفر: الاسم المكتوب قبل ما تجهز الأسماء لازم تطلع اقتراحاته بروحها
        long t0 = SystemClock.elapsedRealtime(); a = p.startActivitySync(new Intent(c, ComposeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        android.widget.AutoCompleteTextView to = (android.widget.AutoCompleteTextView) SpeedProbe.field(a, "to");
        boolean[] early = {false}; int[] shown = {-1};
        p.runOnMainSync(() -> { early[0] = to.getAdapter() == null; to.setText("محمد"); to.setSelection(4); });
        while (shown[0] <= 0 && SystemClock.elapsedRealtime() - t0 < 30000) { p.runOnMainSync(() -> shown[0] = to.isPopupShowing() ? to.getAdapter().getCount() : -1); SystemClock.sleep(15); }
        long took = SystemClock.elapsedRealtime() - t0;
        check(shown[0] > 0 && took <= 4000, "recipient names right after a cold start: " + shown[0] + " suggestions in " + took + " ms (typed before the names were ready: " + early[0] + ")");
        close(); SystemClock.sleep(4000);
        SpeedData d = new SpeedData(p.num("contacts", 4000));
        int limit = p.num("limit", 1500);
        open();
        String month = new String[]{"يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"}[Calendar.getInstance().get(Calendar.MONTH)];
        String num = d.contacts.get(3)[1];
        settle(want(d.contacts.get(0)[0]), 1); type("م"); settle(want("م"), 30000); // القراءة الأولى
        for (String t : new String[]{"محمد", "محمد علي", "علي محمد", "أحمد", "احمد", "إبراهيم", "Khaled", "KHALED als", "الورفلي", num, d.unknown.get(2), num.substring(4), "Wahda", "خصم", "خصم فوق 500", "إيداع " + month, "تحت 100", "رمز", "السوق", "لا يوجد هذا الاسم"}) {
            TreeSet<Long> w = want(t); Runtime.getRuntime().gc();
            // النتيجة لازم تكون صح في كل مرة. الوقت: الأوسط من ثلاث مرات (المحاكي المزحوم يقف أحياناً ثانية لوحده)
            int times = SearchQuery.parse(t).isSmart() ? 1 : 3; long[] all = new long[times]; boolean right = true;
            for (int k = 0; k < times; k++) { if (k > 0) { type(""); SystemClock.sleep(250); } type(t); all[k] = settle(w, 20000); if (all[k] < 0) right = false; }
            String each = java.util.Arrays.toString(all); java.util.Arrays.sort(all); long ms = right ? all[times / 2] : -1;
            boolean none = t.startsWith("لا يوجد") || t.equals("احمد") || t.equals(num) || t.equals(num.substring(4)); /* 1.21 يفرّق الهمزة، وصاحب الاسم يُبحث باسمه لا برقمه */ int max = SearchQuery.parse(t).isSmart() ? 8000 : limit; /* المبلغ: يُقرأ من نص كل رسالة، والنتائج الأولى تبان قبله */ check(ms >= 0 && ms <= max && w.isEmpty() == none, "same results as 1.21 for «" + t + "» (" + w.size() + "), " + ms + " ms " + each);
        }
        // الأحدث أولاً
        type("محمد"); settle(want("محمد"), 20000);
        boolean sorted = true; for (int i = 1; i < res.size(); i++) if (((SearchEngine.Row) res.get(i - 1)).m.date < ((SearchEngine.Row) res.get(i)).m.date) sorted = false;
        check(sorted, "newest message first");
        // كتابة سريعة جداً ثم مسح
        String w0 = "محمد علي الورفلي"; TreeSet<Long> w4 = want("محمد");
        for (int k = 0; k < 3; k++) { for (int i = 1; i <= w0.length(); i++) { type(w0.substring(0, i)); SystemClock.sleep(25); } for (int i = w0.length(); i >= 4; i--) { type(w0.substring(0, i)); SystemClock.sleep(15); } }
        long ms = settle(w4, 20000); check(ms >= 0 && ms <= limit, "very fast typing and deleting ends on the right results, " + ms + " ms");
        type(""); SystemClock.sleep(500); int[] n = {-1}; String[] s = {"x"}; p.runOnMainSync(() -> { n[0] = res.size(); s[0] = sum.getText().toString(); });
        check(n[0] == 0 && s[0].isEmpty(), "an emptied field shows nothing");
        // محادثات مخفية ومقفلة
        String a1 = d.contacts.get(0)[1], a2 = d.contacts.get(1)[1];
        Db.get(c).setFlag(a1, "hidden", true); Db.get(c).setFlag(a2, "locked", true);
        close(); open();
        TreeSet<Long> h = want(a1); type(a1); check(h.isEmpty() && settle(h, 20000) >= 0, "a hidden chat never shows");
        h = want(d.contacts.get(1)[0]); type(d.contacts.get(1)[0]); check(settle(h, 20000) >= 0, "a locked chat never shows");
        for (Object o : new ArrayList<>(res)) if (((SearchEngine.Row) o).m.address.equals(a2)) check(false, "locked chat message in results");
        Db.get(c).setFlag(a1, "hidden", false); Db.get(c).setFlag(a2, "locked", false);
        close(); open(); type("محمد"); settle(want("محمد"), 20000);
        // رسالة وصلت والشاشة مفتوحة
        Sms.insertIncoming(c, d.unknown.get(5), "كلمة زمردة الجديدة", System.currentTimeMillis(), System.currentTimeMillis(), -1, true); SystemClock.sleep(700);
        TreeSet<Long> z = want("زمردة"); type("زمردة"); check(z.size() == 1 && settle(z, 20000) >= 0, "a message that arrives while searching is found with the next letter");
        // جهة اتصال جديدة والشاشة مفتوحة
        p.getUiAutomation().adoptShellPermissionIdentity("android.permission.READ_CONTACTS", "android.permission.WRITE_CONTACTS");
        ArrayList<ContentProviderOperation> ops = new ArrayList<>();
        ops.add(ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI).withValue("account_type", null).withValue("account_name", null).build());
        ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI).withValueBackReference("raw_contact_id", 0).withValue("mimetype", "vnd.android.cursor.item/name").withValue("data1", "زبرجد التجريبي").build());
        ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI).withValueBackReference("raw_contact_id", 0).withValue("mimetype", "vnd.android.cursor.item/phone_v2").withValue("data1", d.unknown.get(6)).withValue("data2", 2).build());
        c.getContentResolver().applyBatch(ContactsContract.AUTHORITY, ops);
        p.getUiAutomation().dropShellPermissionIdentity(); SystemClock.sleep(1500);
        Contacts.clear(); TreeSet<Long> y = want("زبرجد"); type("زبرجد"); check(!y.isEmpty() && settle(y, 20000) >= 0, "a contact added while searching is found with the next letter (" + y.size() + ")");
        // الضغط على نتيجة يفتح المحادثة، والرجوع يخلي النتائج مكانها
        TreeSet<Long> one = want("زمردة"); type("زمردة"); settle(one, 20000);
        Instrumentation.ActivityMonitor mon = p.addMonitor(ChatActivity.class.getName(), null, false);
        ListView lv = find(a.getWindow().getDecorView());
        p.runOnMainSync(() -> lv.performItemClick(lv.getChildAt(0), 0, 0));
        Activity chat = p.waitForMonitorWithTimeout(mon, 10000); check(chat != null, "a tap on a result opens its chat"); p.removeMonitor(mon);
        if (chat != null) { SystemClock.sleep(1500); p.runOnMainSync(chat::finish); SystemClock.sleep(1500); }
        check(settle(one, 10000) >= 0, "coming back keeps the results");
        // تدوير وسط البحث
        Instrumentation.ActivityMonitor m2 = p.addMonitor(SearchActivity.class.getName(), null, false);
        type("محمد"); Activity was = a; p.runOnMainSync(was::recreate);
        Activity again = p.waitForMonitorWithTimeout(m2, 10000); p.removeMonitor(m2); SystemClock.sleep(1500);
        check(again != null && again != was, "rotation in the middle of a search does not crash");
        if (again != null) { a = again; bind(); type("محمد"); check(settle(want("محمد"), 20000) >= 0, "search works after the rotation"); }
        // إغلاق الشاشة وسط القراءة
        close(); for (int k = 0; k < 6; k++) { open(); type("م"); SystemClock.sleep(60L * k); p.runOnMainSync(a::finish); }
        SystemClock.sleep(4000); check(threads() == 0, "nothing keeps running after the screen closes (" + threads() + ")");
    }

    private static ListView find(android.view.View v) {
        if (v instanceof ListView) return (ListView) v;
        if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) { ListView l = find(((android.view.ViewGroup) v).getChildAt(i)); if (l != null) return l; }
        return null;
    }

    /** بدون إذن جهات الاتصال: البحث بالرقم والنص يعمل. */
    void noPermission() throws Exception {
        SpeedData d = new SpeedData(p.num("contacts", 4000));
        check(!Contacts.can(c), "contacts permission is off");
        open(); String num = d.contacts.get(3)[1];
        for (String t : new String[]{num, "السوق", d.contacts.get(3)[0]}) { TreeSet<Long> w = want(t); type(t); long ms = settle(w, 30000); check(ms >= 0, "without the contacts permission: «" + t + "» (" + w.size() + "), " + ms + " ms"); }
        close();
    }
}
