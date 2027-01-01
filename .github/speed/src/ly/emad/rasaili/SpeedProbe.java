package ly.emad.rasaili;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ContentProviderOperation;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.ContactsContract;
import android.util.Log;
import android.view.Choreographer;
import android.widget.AutoCompleteTextView;
import android.widget.EditText;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/** يشتغل داخل التطبيق نفسه على المحاكي: يعبّي بيانات مخترعة، ويقيس البحث بالاسم حرف بحرف. */
public class SpeedProbe extends Instrumentation {
    private Bundle args;
    private final StringBuilder out = new StringBuilder();
    private Context c;

    @Override public void onCreate(Bundle b) { super.onCreate(b); args = b; start(); }

    void say(String s) {
        out.append(s).append('\n'); Log.i("SPEED", s);
        Bundle r = new Bundle(); r.putString(REPORT_KEY_STREAMRESULT, s + "\n"); sendStatus(0, r);
    }

    String str(String k, String d) { return args.getString(k, d); }
    int num(String k, int d) { return args.containsKey(k) ? Integer.parseInt(args.getString(k)) : d; }

    @Override public void onStart() {
        c = getTargetContext();
        try {
            String m = args.getString("mode", "ui");
            if (m.equals("counts")) say("messages " + count(Sms.ALL) + ", contacts " + count(ContactsContract.CommonDataKinds.Phone.CONTENT_URI) + ", threads " + Sms.threads(c).size());
            else if (m.equals("seed")) seed(num("contacts", 4000), num("messages", 40000));
            else if (m.equals("micro")) micro();
            else if (m.equals("ui")) ui();
            else if (m.equals("cases")) new SpeedCases(this, c).run();
            else if (m.startsWith("money")) new MoneyProbe(this, c).run(m);
            else if (m.startsWith("copy")) new CopyCases(this, c).run(m);
            else if (m.equals("noperm")) new SpeedCases(this, c).noPermission();
            say("DONE " + m);
        } catch (Throwable t) { say("ERROR " + Log.getStackTraceString(t)); }
        finish(Activity.RESULT_OK, new Bundle());
    }

    // ---------------- التعبئة ----------------
    void seed(int nc, int nm) throws Exception {
        SpeedData d = new SpeedData(nc);
        long t0 = SystemClock.elapsedRealtime();
        getUiAutomation().adoptShellPermissionIdentity("android.permission.READ_CONTACTS", "android.permission.WRITE_CONTACTS");
        ArrayList<ContentProviderOperation> ops = new ArrayList<>();
        int batch = 0;
        for (String[] e : d.contacts) {
            int back = ops.size();
            ops.add(ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI).withValue("account_type", null).withValue("account_name", null).withValue("aggregation_mode", 3).withYieldAllowed(true).build());
            ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI).withValueBackReference("raw_contact_id", back)
                    .withValue("mimetype", "vnd.android.cursor.item/name").withValue("data1", e[0]).build());
            ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI).withValueBackReference("raw_contact_id", back)
                    .withValue("mimetype", "vnd.android.cursor.item/phone_v2").withValue("data1", e[1]).withValue("data2", 2).build());
            if (ops.size() >= 300) { c.getContentResolver().applyBatch(ContactsContract.AUTHORITY, ops); ops.clear(); if (++batch % 8 == 0) say("contacts batch " + batch + " at " + (SystemClock.elapsedRealtime() - t0) + " ms"); }
        }
        if (!ops.isEmpty()) c.getContentResolver().applyBatch(ContactsContract.AUTHORITY, ops);
        getUiAutomation().dropShellPermissionIdentity();
        say("contacts " + d.contacts.size() + " in " + (SystemClock.elapsedRealtime() - t0) + " ms");
        t0 = SystemClock.elapsedRealtime();
        Random r = new Random(11);
        List<String> from = new ArrayList<>();
        for (int i = 0; i < Math.min(700, d.contacts.size()); i++) from.add(d.contacts.get(i)[1]);
        from.addAll(d.unknown);
        boolean money = "money".equals(args.getString("kind"));
        String[] svc = money ? MoneyData.SVC : SpeedData.SVC;
        for (String s : svc) from.add(s);
        Map<String, Long> tid = new HashMap<>();
        for (String s : from) tid.put(s, Sms.threadId(c, s));
        say("threads " + tid.size() + " at " + (SystemClock.elapsedRealtime() - t0) + " ms");
        // الرسائل نفسها يكتبها seed.sh في قاعدة المحاكي مباشرة (إدخال 40 ألف رسالة وحدة وحدة ياخذ ربع ساعة)
        long now = System.currentTimeMillis();
        // رقم الخط اللي يسجله أندرويد لرسالة عادية: صف برقم خط آخر يخفيه المخزن عن التطبيقات
        Uri u1 = Sms.insertIncoming(c, from.get(0), "أول رسالة", now - (nm + 5) * 600000L, 0, -1, true); int sub = -1;
        try (Cursor q = c.getContentResolver().query(u1, new String[]{"sub_id"}, null, null, null)) { if (q.moveToFirst()) sub = q.getInt(0); }
        say("sub_id " + sub);
        java.io.File f = new java.io.File(c.getExternalFilesDir(null), "seed.sql");
        if (money) { seedMoney(f, from, tid, nm, now, sub); return; }
        try (java.io.Writer w = new java.io.BufferedWriter(new java.io.OutputStreamWriter(new java.io.FileOutputStream(f), "UTF-8"))) {
            for (int i = 0; i < nm; i++) {
                String a;
                int k = r.nextInt(100);
                if (k < 30) a = SpeedData.SVC[r.nextInt(SpeedData.SVC.length)];
                else if (k < 35) a = from.get(0); // محادثة طويلة وحدة
                else a = from.get((int) (Math.pow(r.nextDouble(), 2) * (from.size() - SpeedData.SVC.length)));
                boolean in = !a.startsWith("0") || r.nextBoolean();
                w.write("INSERT INTO sms(thread_id,address,body,date,date_sent,type,read,seen,status,sub_id) VALUES(" + tid.get(a) + ",'" + a + "','" + SpeedData.body(r, a).replace("'", "''")
                        + "'," + (now - (nm - i) * 600000L) + ",0," + (in ? 1 : 2) + ",1,1,-1," + sub + ");\n");
            }
        }
        say("file " + f + " " + f.length());
    }

    /** مخزن الحسابات: الرسائل على 30 شهراً، 40% منها من مصارف وشركات، ومعها رواتب ومكررة وتواريخ متطابقة. */
    void seedMoney(java.io.File f, List<String> from, Map<String, Long> tid, int nm, long now, int sub) throws Exception {
        Random r = new Random(23); long step = 30L * 30 * 24 * 3600 * 1000 / nm; int people = from.size() - MoneyData.SVC.length; String prevA = null, prevB = null; long prevT = 0, sal = 0;
        try (java.io.Writer w = new java.io.BufferedWriter(new java.io.OutputStreamWriter(new java.io.FileOutputStream(f), "UTF-8"))) {
            for (int i = 0; i < nm; i++) {
                long t = now - (nm - i) * step + r.nextInt(1000);
                String a, b; boolean in = true;
                int k = r.nextInt(100);
                if (t - sal > 30L * 24 * 3600 * 1000) { sal = t; a = "Wahda Bank"; b = MoneyData.salary(r); }
                else if (k < 2 && prevA != null) { a = prevA; b = prevB; t = prevT + r.nextInt(4) * 60000L; } // مكررة، ومرات بنفس الثانية
                else if (k < 40) { a = MoneyData.SVC[r.nextInt(MoneyData.SVC.length)]; b = MoneyData.body(r, a); if (a.indexOf('a') >= 0 || a.equals("NCB") || a.equals("16666")) { prevA = a; prevB = b; prevT = t; } }
                else { a = from.get((int) (Math.pow(r.nextDouble(), 2) * people)); in = r.nextInt(3) > 0; b = r.nextInt(400) == 0 ? "متبقي عندي 5 دقائق ونوصل، والباقة خلصت" : SpeedData.sentence(r, 4 + r.nextInt(28)); }
                w.write("INSERT INTO sms(thread_id,address,body,date,date_sent,type,read,seen,status,sub_id) VALUES(" + tid.get(a) + ",'" + a + "','" + b.replace("'", "''")
                        + "'," + t + ",0," + (in ? 1 : r.nextInt(60) == 0 ? 5 : 2) + ",1,1," + (in ? -1 : 0) + "," + sub + ");\n");
            }
        }
        // قاعدة التطبيق: سلة، نجوم، محظورة، مجدولة
        android.database.sqlite.SQLiteDatabase d = Db.get(c).getWritableDatabase(); d.beginTransaction();
        for (int i = 0; i < 400; i++) {
            String a = from.get(r.nextInt(people)), b = SpeedData.sentence(r, 4 + r.nextInt(28)); android.content.ContentValues v = new android.content.ContentValues();
            v.put("address", a); v.put("body", b); v.put("date", now - i * 3600000L); v.put("type", 1); v.put("sub", sub); v.put("deleted", now - i * 1000L); d.insert("trash", null, v);
            v = new android.content.ContentValues(); v.put("msg", 900000 + i); v.put("thread", tid.get(a)); v.put("address", a); v.put("body", b); v.put("date", now - i * 7200000L); d.insert("starred", null, v);
            v = new android.content.ContentValues(); v.put("address", from.get(r.nextInt(people))); v.put("body", b); v.put("date", now - i * 5400000L); d.insert("blocked", null, v);
            if (i < 60) { v = new android.content.ContentValues(); v.put("addresses", a + "," + from.get(r.nextInt(people))); v.put("body", b); v.put("at", now + (i + 1) * 86400000L); v.put("repeat", i % 5); v.put("sub", sub); v.put("enabled", 1); d.insert("scheduled", null, v); }
        }
        d.setTransactionSuccessful(); d.endTransaction();
        say("file " + f + " " + f.length() + " (money)");
    }

    int count(Uri u) { try (Cursor q = c.getContentResolver().query(u, new String[]{"_id"}, null, null, null)) { return q.getCount(); } }

    // ---------------- تكلفة كل خطوة ----------------
    static double ms(long ns) { return Math.round(ns / 1e4) / 100.0; }

    void micro() throws Exception {
        Contacts.clear();
        long t = System.nanoTime(); Contacts.preload(c); say("MICRO contacts.preload " + ms(System.nanoTime() - t));
        for (int k = 0; k < 3; k++) {
            t = System.nanoTime(); List<Sms.Msg> l = Sms.all(c, false); long read = System.nanoTime() - t;
            long chars = 0; for (Sms.Msg m : l) chars += m.body.length();
            Map<String, Db.Flags> fl = Db.get(c).allFlags();
            t = System.nanoTime(); int z = 0; for (Sms.Msg m : l) if (fl.get(Db.key(m.address)) != null) z++; long key = System.nanoTime() - t;
            t = System.nanoTime(); for (Sms.Msg m : l) z += Contacts.display(c, m.address).length(); long name = System.nanoTime() - t;
            SearchQuery q = SearchQuery.parse("محمد");
            t = System.nanoTime(); int hit = 0; for (Sms.Msg m : l) if (q.matches(m.body, Contacts.display(c, m.address), m.date)) hit++; long match = System.nanoTime() - t;
            say("MICRO msgs " + l.size() + " chars " + chars + " | read all " + ms(read) + " | flag key " + ms(key) + " | names " + ms(name) + " | match " + ms(match) + " | hits " + hit + " (" + (z & 1) + ")");
        }
    }

    // ---------------- الواجهة حرف بحرف ----------------
    static Object field(Object o, String n) throws Exception { Field f = o.getClass().getDeclaredField(n); f.setAccessible(true); return f.get(o); }

    /** المرجع: نفس قاعدة 1.21 بالضبط. */
    int reference(String text) {
        SearchQuery sq = SearchQuery.parse(text);
        Map<String, Db.Flags> flags = Db.get(c).allFlags();
        int n = 0;
        for (Sms.Msg m : Sms.all(c, false)) {
            Db.Flags f = flags.get(Db.key(m.address));
            if (f != null && (f.hidden || f.locked)) continue;
            if (sq.matches(m.body, Contacts.display(c, m.address), m.date)) n++;
        }
        return n;
    }

    final class Frames implements Choreographer.FrameCallback {
        long last; volatile boolean on = true; int n, over32, over100; long max;
        public void doFrame(long t) {
            if (last != 0) { long g = (t - last) / 1000000; n++; if (g > 32) over32++; if (g > 100) over100++; max = Math.max(max, g); }
            last = t; if (on) Choreographer.getInstance().postFrameCallback(this);
        }
        public String toString() { return "frames " + n + " >32ms " + over32 + " >100ms " + over100 + " worst " + max + " ms"; }
    }

    Frames frames() { Frames f = new Frames(); runOnMainSync(() -> Choreographer.getInstance().postFrameCallback(f)); return f; }

    void ui() throws Exception {
        String[][] typed = {{"م", "مح", "محم", "محمد", "محمد ", "محمد ع", "محمد عل", "محمد علي"}, {"K", "Kh", "Kha", "Khal", "Khale", "Khaled"}, {"ا", "ال", "الو", "الور", "الورف", "الورفل", "الورفلي"}};
        c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); SystemClock.sleep(400);
        // رسالة جديدة على طول بعد فتح التطبيق من الصفر: متى تجهز أسماء المستقبلين؟
        long cold = SystemClock.elapsedRealtime(); Activity ca = startActivitySync(new Intent(c, ComposeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        AutoCompleteTextView ct = (AutoCompleteTextView) field(ca, "to"); boolean[] rdy = {false};
        while (!rdy[0] && SystemClock.elapsedRealtime() - cold < 60000) { runOnMainSync(() -> rdy[0] = ct.getAdapter() != null); SystemClock.sleep(10); }
        say("UI compose right after a cold start: names ready " + (SystemClock.elapsedRealtime() - cold) + " ms");
        runOnMainSync(ca::finish); SystemClock.sleep(6000);
        for (int gap : new int[]{180, 350}) for (String[] keys : typed) {
            int want = reference(keys[keys.length - 1]);
            Runtime.getRuntime().gc(); SystemClock.sleep(1500);
            long o0 = SystemClock.elapsedRealtime();
            Activity a = startActivitySync(new Intent(c, SearchActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            SystemClock.sleep(900); // يفتح البحث ويبدا يكتب
            EditText q = (EditText) field(a, "q"); TextView sum = (TextView) field(a, "summary"); List<?> res = (List<?>) field(a, "results");
            Frames f = frames();
            long first = -1, start = SystemClock.elapsedRealtime(), lastKey = 0;
            String[] seen = {""};
            for (String k : keys) {
                runOnMainSync(() -> q.setText(k)); lastKey = SystemClock.elapsedRealtime();
                long until = k == keys[keys.length - 1] ? 0 : lastKey + gap; // آخر حرف: نقيس من لحظته
                while (SystemClock.elapsedRealtime() < until) {
                    if (first < 0) { runOnMainSync(() -> seen[0] = sum.getText().toString()); if (!seen[0].isEmpty()) first = SystemClock.elapsedRealtime() - start; }
                    SystemClock.sleep(8);
                }
            }
            String last = keys[keys.length - 1];
            boolean[] ok = {false}; int[] got = {0};
            long done = -1, quiet = 0;
            while (SystemClock.elapsedRealtime() - lastKey < 60000) {
                runOnMainSync(() -> { got[0] = res.size(); ok[0] = res.size() == want && (sum.getText().toString().startsWith(want + " ") || want == 0 && sum.getText().toString().startsWith("لا")); });
                if (first < 0 && got[0] > 0) first = SystemClock.elapsedRealtime() - start;
                if (ok[0]) { if (done < 0) done = SystemClock.elapsedRealtime() - lastKey; if (++quiet > 60) break; } else { done = -1; quiet = 0; }
                SystemClock.sleep(8);
            }
            f.on = false;
            Runtime rt = Runtime.getRuntime(); long mem = (rt.totalMemory() - rt.freeMemory()) >> 20;
            say("UI search «" + last + "» gap " + gap + ": results " + got[0] + "/" + want + " | from last letter " + done + " ms | first results after first letter " + first + " ms | " + f + " | heap " + mem + " MB");
            runOnMainSync(a::finish); SystemClock.sleep(1500);
        }
        // خانة المستقبل في رسالة جديدة
        for (String[] keys : typed) {
            Activity a = startActivitySync(new Intent(c, ComposeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            AutoCompleteTextView to = (AutoCompleteTextView) field(a, "to");
            long t0 = SystemClock.elapsedRealtime(); boolean[] ready = {false};
            while (!ready[0] && SystemClock.elapsedRealtime() - t0 < 30000) { runOnMainSync(() -> ready[0] = to.getAdapter() != null); SystemClock.sleep(5); }
            long rd = SystemClock.elapsedRealtime() - t0;
            SystemClock.sleep(500);
            Frames f = frames(); long[] key = {0}; long worst = 0;
            StringBuilder per = new StringBuilder();
            for (String k : keys) {
                long t = System.nanoTime();
                runOnMainSync(() -> to.setText(k)); // يشغّل الفلتر والقائمة
                long main = System.nanoTime() - t;
                SystemClock.sleep(200);
                int[] n = {0}; long t2 = System.nanoTime(); runOnMainSync(() -> n[0] = to.isPopupShowing() ? to.getAdapter().getCount() : -1); long wait = System.nanoTime() - t2;
                per.append(' ').append(n[0]).append('/').append(ms(main)).append('+').append(ms(wait));
                worst = Math.max(worst, wait);
            }
            f.on = false;
            say("UI compose «" + keys[keys.length - 1] + "»: names ready " + rd + " ms | shown/setText+mainwait" + per + " | " + f);
            runOnMainSync(a::finish); SystemClock.sleep(1500);
        }
        // البحث داخل أطول محادثة
        long tid = Sms.threadId(c, new SpeedData(num("contacts", 4000)).contacts.get(0)[1]);
        Activity a = startActivitySync(new Intent(c, ChatActivity.class).putExtra("thread", tid).putExtra("address", new SpeedData(num("contacts", 4000)).contacts.get(0)[1]).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        SystemClock.sleep(4000);
        java.lang.reflect.Method en = a.getClass().getDeclaredMethod("enterSearch", String.class), ds = a.getClass().getDeclaredMethod("doSearch");
        en.setAccessible(true); ds.setAccessible(true);
        runOnMainSync(() -> { try { en.invoke(a, ""); } catch (Exception e) { throw new RuntimeException(e); } });
        EditText sf = (EditText) field(a, "searchField");
        for (String k : new String[]{"ا", "ال", "الس", "السو", "السوق"}) {
            long[] t = {0};
            runOnMainSync(() -> { try { sf.setText(k); long s = System.nanoTime(); ds.invoke(a); t[0] = System.nanoTime() - s; } catch (Exception e) { throw new RuntimeException(e); } });
            say("UI in-chat «" + k + "»: main thread " + ms(t[0]) + " ms, hits " + ((List<?>) field(a, "hits")).size() + ", messages " + Sms.messages(c, tid).size());
            SystemClock.sleep(400);
        }
        runOnMainSync(a::finish);
    }
}
