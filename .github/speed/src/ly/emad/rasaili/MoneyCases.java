package ly.emad.rasaili;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.SystemClock;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.TreeSet;

import ly.emad.rasaili.v122.Ref;

/** 1.23: «شن يصير لو…» لكل صفحة أرقام على المخزن الحقيقي. كل جواب يتقارن بحساب 1.22 المكتوب في v122. */
final class MoneyCases {
    private final MoneyProbe m; private final SpeedProbe p; private final Context c;
    MoneyCases(MoneyProbe m) { this.m = m; p = m.p; c = m.c; }

    void check(boolean ok, String what) { p.say((ok ? "PASS: " : "FAIL: ") + what); }

    static final String WORDS = "راتب\nمرتب\nرواتب\nمرتبات";
    String own() { return Prefs.get(c).getString("own_list", ""); }
    String words() { return Prefs.get(c).getString("salary_words", WORDS); }

    static long[][] months(int n) { long[][] r = new long[n][]; for (int i = 0; i < n; i++) r[i] = Money.monthRange(-i); return r; }

    /** أول سطر مختلف بين حساب 1.22 والنسخة الحالية، أو null. */
    String diff(int n) {
        List<Ref.M> all = MoneyProbe.all(c); long[][] mo = months(n); String sb = Money.salaryBank(c);
        String d = first(Ref.money(all, own(), words(), sb, mo), MoneyDump.money(Money.prepared(c), sb, mo));
        if (d != null) return "money " + d;
        List<Sims.Line> sl = Sims.lines(c); int[] subs = new int[sl.size()]; for (int i = 0; i < subs.length; i++) subs[i] = sl.get(i).id;
        List<String> got = new ArrayList<>();
        for (Lines.L l : Lines.compute(c)) {
            Integer op = null; // الشركة من نص الرسائل: نفس قاعدة 1.22
            for (Inbox.Tel t : Inbox.now(c).tel) { int s = t.sub; if (subs.length == 1) s = subs[0]; if (s != l.line.id) continue; int o = Parse.operator(t.address + " " + t.body); if (o >= 0) { op = o; break; } }
            MoneyDump.info(got, l.line.id, l.info, l.last, op);
        }
        d = first(Ref.lines(all, subs), got);
        return d == null ? null : "lines " + d;
    }

    static String first(List<String> a, List<String> b) {
        for (int i = 0; i < Math.max(a.size(), b.size()); i++) { String x = i < a.size() ? a.get(i) : "(none)", y = i < b.size() ? b.get(i) : "(none)"; if (!x.equals(y)) return "line " + i + ": 1.22 " + x + " | now " + y; }
        return null;
    }

    void same(String what) { String d = diff(30); check(d == null, what + ": every total, balance, payee, salary and line balance as in 1.22" + (d == null ? "" : " — " + d)); }

    /** مجاميع الشهر كما يحسبها 1.22 الآن. */
    String[] want(int off) {
        String s = Ref.money(MoneyProbe.all(c), own(), words(), "", new long[][]{Money.monthRange(off)}).get(0); String[] x = s.split(" ");
        double in = Double.parseDouble(x[1]), out = Double.parseDouble(x[2]); return new String[]{"+" + Ui.money(in), "−" + Ui.money(out), Ui.money(in - out)};
    }

    /** ينتظر الشاشة المفتوحة حتى تعرض هذه المجاميع وتثبت. الوقت، أو -1. */
    long shows(String[] w, long max) {
        long t0 = SystemClock.elapsedRealtime(), ok = -1; int stable = 0;
        while (SystemClock.elapsedRealtime() - t0 < max) {
            List<String> l = m.read(m.last); if (l.containsAll(Arrays.asList(w))) { if (ok < 0) ok = SystemClock.elapsedRealtime() - t0; if (++stable > 15) return ok; } else { ok = -1; stable = 0; }
            SystemClock.sleep(15);
        }
        return -1;
    }

    void launch(String screen) {
        Instrumentation.ActivityMonitor mon = p.addMonitor(MoreActivity.class.getName(), null, false);
        c.startActivity(new Intent(c, MoreActivity.class).putExtra("screen", screen).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        long t0 = SystemClock.elapsedRealtime(); while (mon.getLastActivity() == null && SystemClock.elapsedRealtime() - t0 < 20000) SystemClock.sleep(4);
        m.last = mon.getLastActivity(); p.removeMonitor(mon);
    }

    Sms.Msg find(Uri u) { long id = Long.parseLong(u.getLastPathSegment()); for (Sms.Msg x : Sms.all(c, true)) if (x.id == id) return x; return null; }
    static int dataThreads() { int n = 0; for (Thread t : Thread.getAllStackTraces().keySet()) if (t.getName().equals("data") && t.isAlive()) n++; return n; }
    void files(File d, TreeSet<String> out) { File[] l = d.listFiles(); if (l != null) for (File f : l) { if (f.isDirectory()) files(f, out); else out.add(f.getPath()); } }

    void run() throws Exception {
        Contacts.preload(c); TreeSet<String> f0 = new TreeSet<>(); files(c.getDataDir(), f0);
        same("first reading of the whole store");
        // السرعة: أول أرقام والصفحة كاملة، الأوسط من ثلاث مرات
        m.main(); SystemClock.sleep(3000);
        int limit = p.num("limit", 1500);
        for (String[] s : MoneyProbe.SCREENS) {
            String key = s[0].equals("payee") ? ArSearch.key("سوق المدينة") : null; long[] a = new long[3], b = new long[3]; int views = 0; boolean ok = true;
            for (int k = 0; k < 3; k++) { MoneyProbe.R r = m.open(s[0], s[1], key); a[k] = r.first; b[k] = r.done; views = r.views; if (r.first < 0) ok = false; m.close(); }
            String each = Arrays.toString(a) + " / " + Arrays.toString(b); Arrays.sort(a); Arrays.sort(b); check(ok && a[1] <= limit && b[1] <= limit * 2, "page " + s[0] + " opens fast: first figures and whole page " + each + " ms, " + views + " texts");
        }
        TreeSet<String> f1 = new TreeSet<>(); files(c.getDataDir(), f1); f1.removeAll(f0); List<String> odd = new ArrayList<>();
        for (String f : f1) if (!f.contains("/cache/") && !f.contains("/code_cache/") && !f.endsWith("threads.json") && !f.contains("/app_webview") && !f.contains("/shared_prefs/") && !f.endsWith("-journal") && !f.endsWith("-wal") && !f.endsWith("-shm")) odd.add(f);
        check(odd.isEmpty(), "opening the pages writes no new file on the phone " + odd);
        Runtime.getRuntime().gc();

        // تغيير الشهر
        launch("summary"); check(shows(want(0), 20000) >= 0, "summary shows this month's totals");
        for (int k = 1; k <= 3; k++) { String[] w = want(-k); m.tap(m.last, "‹ السابق"); long ms = shows(w, 20000); check(ms >= 0 && ms <= limit, k + " month(s) back: right totals in " + ms + " ms"); }
        for (int k = 0; k < 9; k++) { m.tap(m.last, "‹ السابق"); SystemClock.sleep(40); }
        long ms = shows(want(-12), 20000); check(ms >= 0 && ms <= limit, "nine very quick presses end on the right month, " + ms + " ms");
        for (int k = 0; k < 12; k++) { m.tap(m.last, "التالي ›"); SystemClock.sleep(25); }
        ms = shows(want(0), 20000); check(ms >= 0 && ms <= limit, "twelve quick presses forward come back to this month, " + ms + " ms");

        // رسالة مصرف وصلت والصفحة مفتوحة
        long now = System.currentTimeMillis(); if (Money.monthRange(0)[0] > now - 600000L) now = Money.monthRange(0)[0] + 600000L; // ليلة أول الشهر
        String body = "تم خصم 777.250 د.ل من حسابكم لصالح متجر الزمرد التجريبي. رصيدكم 4,321.000 د.ل"; String[] was = want(0);
        Uri u = Sms.insertIncoming(c, "Wahda Bank", body, now, now, -1, true); String[] w = want(0);
        ms = shows(w, 10000); check(!Arrays.equals(was, w) && ms >= 0 && m.read(m.last).contains("متجر الزمرد التجريبي"), "a bank message that arrives while the page is open shows on it, " + ms + " ms");
        Uri u2 = Sms.insertIncoming(c, "Wahda Bank", body, now + 60000, now, -1, true); String[] w2 = want(0); SystemClock.sleep(1500);
        check(Arrays.equals(w, w2) && shows(w, 10000) >= 0 && Money.prepared(c).stream().anyMatch(t -> t.state == Ledger.DUPLICATE && t.body.equals(body)), "the same message again within minutes is not counted twice");
        same("after two new messages");
        // انحذفت والصفحة مفتوحة، ورجعت من السلة
        Sms.Msg x1 = find(u), x2 = find(u2); Sms.delete(c, x1); Sms.delete(c, x2);
        check(shows(was, 10000) >= 0, "deleted messages leave the open page"); same("after deleting");
        Sms.restore(c, x1.address, x1.body, x1.date, x1.type, x1.sub); check(shows(w, 10000) >= 0, "a message restored from the trash comes back to the totals"); same("after restoring");
        // نفس الرقم لرسالة ثانية: آخر رسالة انحذفت ووصلت غيرها
        long top = 0; for (Sms.Msg x : Sms.all(c, true)) top = Math.max(top, x.id);
        c.getContentResolver().delete(Uri.withAppendedPath(Sms.ALL, "" + top), null, null); Uri u3 = Sms.insertIncoming(c, "NCB", "تم إيداع 55.125 د.ل في حسابكم. رصيدكم 99.000 د.ل", now + 120000, now, -1, true);
        same("the last message deleted and another arrives (number " + top + " then " + u3.getLastPathSegment() + ")");
        // حساباتي وكلمات الراتب ومصرفه، والصفحة تنرسم من جديد
        Money.setOwnList(c, new ArrayList<>()); p.runOnMainSync(() -> ((MoreActivity) m.last).show()); check(shows(want(0), 10000) >= 0, "my accounts emptied: the page follows"); same("no own accounts");
        Money.setOwnList(c, new ArrayList<>(Arrays.asList(MoneyData.OWN.split("\n")))); p.runOnMainSync(() -> ((MoreActivity) m.last).show()); check(shows(want(0), 10000) >= 0, "my accounts put back: the page follows"); same("own accounts again");
        Prefs.get(c).edit().putString("salary_words", "تحويل وارد\nإيداع").putString("salary_bank", "NCB").apply(); same("other salary words and bank");
        Prefs.get(c).edit().remove("salary_words").remove("salary_bank").apply(); same("salary settings back");
        m.close();
        // أسماء جهات الاتصال تغيّرت: لا تدخل في حساب المصارف
        Contacts.clear(); same("contact names forgotten and read again");
        // السنة والمنطقة الزمنية
        TimeZone tz = TimeZone.getDefault(); TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo")); same("another time zone"); TimeZone.setDefault(tz); same("time zone back");
        // رسائل توصل وتنحذف وسط القراءة الأولى
        for (int k = 0; k < 3; k++) {
            Inbox.forget(); Money.forget(); Thread t = new Thread(() -> Money.prepared(c)); t.start(); SystemClock.sleep(60 + 120 * k);
            List<Uri> in = new ArrayList<>(); for (int i = 0; i < 6; i++) in.add(Sms.insertIncoming(c, "ATIB", "تم خصم " + (10 + i) + ".000 د.ل من حسابكم لصالح مطعم البحر", now + i * 1000L + k * 100000L, now, -1, true));
            for (int i = 0; i < 3; i++) c.getContentResolver().delete(in.get(i), null, null);
            t.join(); same("messages arriving and leaving during the first reading, try " + (k + 1));
        }
        // الخروج والتدوير وسط التحميل، والرجوع
        for (int k = 0; k < 6; k++) { Inbox.forget(); Money.forget(); launch(k % 2 == 0 ? "summary" : "salary"); SystemClock.sleep(40L * k); p.runOnMainSync(m.last::finish); }
        launch("summary"); check(shows(want(0), 30000) >= 0, "leaving in the middle of loading, then opening again");
        Inbox.forget(); Money.forget(); Instrumentation.ActivityMonitor mon = p.addMonitor(MoreActivity.class.getName(), null, false);
        p.runOnMainSync(() -> { ((MoreActivity) m.last).show(); m.last.recreate(); }); Activity again = p.waitForMonitorWithTimeout(mon, 10000); p.removeMonitor(mon);
        check(again != null, "rotation in the middle of loading"); if (again != null) { m.last = again; check(shows(want(0), 30000) >= 0, "right totals after the rotation"); } m.close();
        // كل الصفوف توصل في القوائم الطويلة
        for (String[] s : new String[][]{{"trash", "300"}, {"blocked", "300"}, {"starred", "400"}, {"scheduled", "60"}}) {
            launch(s[0]); int want = Integer.parseInt(s[1]), n = 0; long t0 = SystemClock.elapsedRealtime();
            while (SystemClock.elapsedRealtime() - t0 < 15000) { n = m.read(m.last).size(); if (n >= want * 2) break; SystemClock.sleep(50); }
            SystemClock.sleep(500); n = m.read(m.last).size(); check(n >= want * 2 && n <= want * 2 + 14, "page " + s[0] + " shows every row (" + want + " rows, " + n + " texts)"); m.close();
        }
        // التقارير: نفس العدّ المباشر من المخزن
        for (int off : new int[]{0, -1, -7}) {
            Stats.Summary s = Stats.load(c, Lines.monthStart(off), Lines.monthStart(off + 1)); int in = 0, out = 0, bad = 0; Map<String, Integer> day = new HashMap<>(); java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("yyyy/MM/dd", java.util.Locale.ENGLISH);
            for (Sms.Msg x : Sms.all(c, false)) { if (x.date < Lines.monthStart(off) || x.date >= Lines.monthStart(off + 1)) continue; if (x.type == 1) in++; else if (x.type == 5) bad++; else out++; day.merge(df.format(new java.util.Date(x.date)), 1, Integer::sum); }
            boolean days = s.days.size() == day.size(); for (Stats.Row r : s.days) if (!Integer.valueOf(r.total()).equals(day.get(r.name))) days = false;
            check(s.recv == in && s.sent == out && s.failed == bad && days, "reports of month " + off + ": " + s.sent + " sent, " + s.recv + " received, " + s.failed + " failed, " + s.days.size() + " days");
        }
        // إشعار الراتب من نفس الحساب
        long t = SystemClock.elapsedRealtime(); Money.onBankSms(c, "Wahda Bank", "تم إيداع راتبك بقيمة 3,000.000 د.ل", now); check(SystemClock.elapsedRealtime() - t < 3000, "salary notice in " + (SystemClock.elapsedRealtime() - t) + " ms");
        // مراقبة الرسائل: والصفحة على الشاشة فقط
        launch("summary"); SystemClock.sleep(1500); boolean on = SpeedProbe.field(m.last, "watch") != null; Activity page = m.last;
        launch("trash"); SystemClock.sleep(1500); boolean off = SpeedProbe.field(page, "watch") == null && SpeedProbe.field(m.last, "watch") == null;
        check(on && off, "the messages are watched only while a page of figures is on the screen (open " + on + ", covered " + !off + ")"); m.close(); p.runOnMainSync(page::finish);
        SystemClock.sleep(14000); check(dataThreads() == 0, "no reading thread stays alive after leaving (" + dataThreads() + ")");
    }

    /** بدون إذن جهات الاتصال. */
    void noPermission() {
        check(!Contacts.can(c), "contacts permission is off"); same("without the contacts permission");
        launch("summary"); check(shows(want(0), 20000) >= 0, "summary without the contacts permission"); m.close();
        launch("starred"); long t0 = SystemClock.elapsedRealtime(); int n = 0; while (n < 800 && SystemClock.elapsedRealtime() - t0 < 15000) { n = m.read(m.last).size(); SystemClock.sleep(50); } check(n >= 800, "starred list without the contacts permission"); m.close();
    }

    /** أول فتح بعد تشغيل الجوال من جديد. */
    void afterReboot() {
        m.main(); SystemClock.sleep(900); MoneyProbe.R r = m.open("summary", "مجموع الشهر", null);
        check(r.first >= 0 && r.first <= p.num("limit", 1500) * 6L, "summary right after a restart of the phone: " + MoneyProbe.line(r)); check(shows(want(0), 20000) >= 0, "right totals after the restart"); m.close(); same("after the restart");
    }
}
