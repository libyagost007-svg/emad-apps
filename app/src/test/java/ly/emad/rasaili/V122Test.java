package ly.emad.rasaili;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** 1.22: البحث السريع يعطي نفس نتائج 1.21 بالضبط، ويترك الحرف القديم، ويقرأ المخزن مرة واحدة. */
public class V122Test {
    /** قاعدة 1.21 كما كانت، حرفياً: المرجع الذي نقارن به. */
    static boolean old(SearchQuery q, String body, String sender, long date) {
        String t = Parse.norm(body);
        if (!q.text.isEmpty()) {
            String low = (t + " " + (sender == null ? "" : sender)).toLowerCase(Locale.ROOT);
            for (String w : q.text.split(" ")) if (!low.contains(w)) return false;
        }
        if (q.month >= 0 || q.year >= 0) {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(date);
            if (q.month >= 0 && c.get(Calendar.MONTH) != q.month) return false;
            if (q.year >= 0 && c.get(Calendar.YEAR) != q.year) return false;
        }
        if (q.direction != 0 || !Double.isNaN(q.min) || !Double.isNaN(q.max)) {
            double a = Parse.amount(t);
            if (Double.isNaN(a)) return false;
            if (q.direction != 0 && Parse.direction(t) != q.direction) return false;
            if (!Double.isNaN(q.min) && a <= q.min) return false;
            if (!Double.isNaN(q.max) && a >= q.max) return false;
        }
        return true;
    }

    static final String[] NAMES = {"محمد علي الورفلي", "أحمد سالم", "Khaled Alsharif", "Wahda Bank", "0912345678", "فاطمة ٣", "Sara ΣΑΣ", "İbrahim", "آمال المغربي", ""};
    static final String[] BODIES = {"تم خصم ١٢٠٫٥٠٠ د.ل من حسابكم لصالح محمد. رصيدكم 1120.000 د.ل", "Your account was debited 750.000 LYD. Balance 1240.500 LYD",
            "السلام عليكم يا أحمد\nكيف الحال", "رمز التحقق: 482913", "تم إيداع 500 د.ل في حسابكم", "MEETING at 5 İSTANBUL ΟΔΟΣ", "", "\u200Fمح\u200Eمد\u061C وصل", "😀 مبروك MOHAMED", "رقم ۰۹۱۲۳"};

    @Test public void sameAnswersAsBefore() {
        String[] qs = {"م", "مح", "محمد", "محمد علي", "علي محمد", "الورفلي خصم", "khaled", "KHALED", "bank", "0912", "٠٩١٢", "٣", "3", "σας", "i", "İ", "i̇b", "اسطنبول",
                "خصم فوق 100 ديسمبر", "إيداع", "فوق 400", "تحت 200", "2026", "أكتوبر 2026", "mohamed", "120.500", "🙂", "😀", "احمد", "أحمد", "xyz", "اَحمد", "meeting 5", "."};
        long dec = 1797000000000L, oct = 1791000000000L;
        for (String t : qs) {
            SearchQuery q = SearchQuery.parse(t);
            for (String n : NAMES) for (String b : BODIES) for (long d : new long[]{dec, oct})
                assertEquals("«" + t + "» in «" + b + "» from «" + n + "»", old(q, b, n, d), q.matches(b, n, d));
        }
    }

    @Test public void letterMatcherEqualsStringSearch() {
        Random r = new Random(3);
        char[] pool = "ابتمحدأإآةىءئ٠١٥۲٫٬ \u200F\u200E\u061CabZAİΣσςßéÉIi09.,\n-\u0640\u064B".toCharArray();
        for (int k = 0; k < 200000; k++) {
            StringBuilder b = new StringBuilder(), w = new StringBuilder();
            for (int i = r.nextInt(14); i > 0; i--) b.append(pool[r.nextInt(pool.length)]);
            for (int i = 1 + r.nextInt(3); i > 0; i--) w.append(pool[r.nextInt(pool.length)]);
            String word = Parse.norm(w.toString()).toLowerCase(Locale.ROOT);
            assertEquals("«" + word + "» in «" + b + "»", Parse.norm(b.toString()).toLowerCase(Locale.ROOT).contains(word), SearchQuery.has(b.toString(), word));
        }
    }

    // ---------------- المحرك ----------------
    static final class Fake implements SearchEngine.Source {
        final List<Sms.Msg> db = new ArrayList<>(); final Set<String> hidden = new HashSet<>();
        final AtomicInteger opens = new AtomicInteger(), closes = new AtomicInteger(), names = new AtomicInteger();
        volatile long delay; private int at;
        public void open() { opens.incrementAndGet(); at = 0; }
        public List<Sms.Msg> next() {
            try { Thread.sleep(delay); } catch (InterruptedException ignored) { }
            List<Sms.Msg> l;
            synchronized (db) { l = new ArrayList<>(db.subList(Math.min(at, db.size()), Math.min(db.size(), at + 1000))); }
            at += l.size(); return l;
        }
        public void close() { closes.incrementAndGet(); }
        public SearchEngine.Who who(String a) {
            names.incrementAndGet();
            SearchEngine.Who w = new SearchEngine.Who(); w.name = a.startsWith("0") ? NAMES[a.charAt(1) - '0'] : a; w.known = a.startsWith("0"); w.skip = hidden.contains(a); return w;
        }
    }

    static Fake fake(int n) {
        Fake f = new Fake(); Random r = new Random(5);
        for (int i = 0; i < n; i++) {
            Sms.Msg m = new Sms.Msg(); m.id = n - i; m.address = new String("0" + r.nextInt(10)); m.body = BODIES[r.nextInt(BODIES.length)] + " " + i;
            m.date = 1797000000000L - (long) r.nextInt(1000000) * 60000; f.db.add(m); // تواريخ مخلوطة: نسخة احتياطية رجعت
        }
        return f;
    }

    static int expected(Fake f, String t) {
        SearchQuery q = SearchQuery.parse(t); int n = 0;
        for (Sms.Msg m : f.db) if (!f.hidden.contains(m.address) && old(q, m.body, NAMES[m.address.charAt(1) - '0'], m.date)) n++;
        return n;
    }

    static SearchEngine.Result last(LinkedBlockingQueue<SearchEngine.Result> out, int gen) throws Exception {
        while (true) {
            SearchEngine.Result r = out.poll(20, TimeUnit.SECONDS);
            assertNotNull("no answer for " + gen, r);
            if (r.gen == gen && r.done) return r;
        }
    }

    @Test public void readsOnceAndAnswersEveryLetter() throws Exception {
        Fake f = fake(30000); f.hidden.add("03");
        LinkedBlockingQueue<SearchEngine.Result> out = new LinkedBlockingQueue<>();
        SearchEngine e = new SearchEngine(f, out::add); e.start();
        for (String t : new String[]{"م", "مح", "محم", "محمد", "محمد ع", "محمد", "مح", "912", "خصم", "فوق 400", "لا يوجد هذا"}) {
            SearchEngine.Result r = last(out, e.query(t));
            assertEquals(t, expected(f, t), r.rows.size());
            for (int i = 1; i < r.rows.size(); i++) assertTrue("newest first", r.rows.get(i - 1).m.date >= r.rows.get(i).m.date);
            for (SearchEngine.Row x : r.rows) assertNotEquals("hidden chat in results", "03", x.m.address);
        }
        assertEquals("the store is read once", 1, f.opens.get());
        assertEquals("each sender's name is asked once", 10, f.names.get());
        e.close();
    }

    @Test public void fastTypingDropsTheOldLetters() throws Exception {
        Fake f = fake(40000); f.delay = 5;
        LinkedBlockingQueue<SearchEngine.Result> out = new LinkedBlockingQueue<>();
        SearchEngine e = new SearchEngine(f, out::add); e.start();
        int g = 0; String w = "محمد علي الورفلي";
        for (int k = 0; k < 5; k++) for (int i = 1; i <= w.length(); i++) g = e.query(w.substring(0, i));
        for (int i = w.length(); i > 3; i--) g = e.query(w.substring(0, i)); // مسح
        SearchEngine.Result r = last(out, g);
        assertEquals(expected(f, "محمد"), r.rows.size());
        assertTrue("old letters are dropped", out.isEmpty());
        e.close();
    }

    @Test public void showsNewestWhileStillReading() throws Exception {
        Fake f = fake(20000); f.delay = 60; // مخزن بطيء
        LinkedBlockingQueue<SearchEngine.Result> out = new LinkedBlockingQueue<>();
        SearchEngine e = new SearchEngine(f, out::add); e.start();
        int g = e.query("م");
        SearchEngine.Result first = out.poll(10, TimeUnit.SECONDS);
        assertFalse(first.done); assertTrue(first.rows.size() > 0);
        assertEquals(expected(f, "م"), last(out, g).rows.size());
        e.close();
    }

    @Test public void emptyTextAndClosing() throws Exception {
        Fake f = fake(5000);
        LinkedBlockingQueue<SearchEngine.Result> out = new LinkedBlockingQueue<>();
        SearchEngine e = new SearchEngine(f, out::add); e.start();
        e.query("م"); e.query(null);
        int g = e.query("محمد");
        last(out, g); out.clear();
        e.query(null);
        assertNull("nothing for an empty field", out.poll(300, TimeUnit.MILLISECONDS));
        e.close();
        e.query("م");
        assertNull("nothing after closing", out.poll(300, TimeUnit.MILLISECONDS));
        for (Thread t : Thread.getAllStackTraces().keySet()) if (t.getName().equals("search")) t.join(2000);
        assertEquals("the store is released", f.opens.get(), f.closes.get());
    }

    @Test public void changesInTheStore() throws Exception {
        Fake f = fake(3000);
        LinkedBlockingQueue<SearchEngine.Result> out = new LinkedBlockingQueue<>();
        SearchEngine e = new SearchEngine(f, out::add); e.start();
        int before = last(out, e.query("جديدة")).rows.size();
        assertEquals(0, before);
        Sms.Msg m = new Sms.Msg(); m.id = 9999; m.address = "00"; m.body = "رسالة جديدة"; m.date = 1799000000000L;
        synchronized (f.db) { f.db.add(0, m); }
        e.changed();
        assertNull("a change alone reads nothing", out.poll(200, TimeUnit.MILLISECONDS));
        assertEquals(1, f.opens.get());
        assertEquals(1, last(out, e.query("جديدة")).rows.size());
        assertEquals(2, f.opens.get());
        // رجع للشاشة بعد ما أخفى المحادثة: النتائج نفسها تتحدث، من غير نتائج جزئية
        f.hidden.add("00");
        int g = e.query("جديدة"); last(out, g);
        f.delay = 50; e.refresh();
        SearchEngine.Result r = out.poll(10, TimeUnit.SECONDS);
        assertTrue(r.done); assertEquals(0, r.rows.size());
        e.close();
    }

    @Test public void emptyStore() throws Exception {
        LinkedBlockingQueue<SearchEngine.Result> out = new LinkedBlockingQueue<>();
        SearchEngine e = new SearchEngine(fake(0), out::add); e.start();
        assertEquals(0, last(out, e.query("محمد")).rows.size());
        e.close();
    }

    @Test public void smartSumUnchanged() throws Exception {
        Fake f = fake(4000);
        LinkedBlockingQueue<SearchEngine.Result> out = new LinkedBlockingQueue<>();
        SearchEngine e = new SearchEngine(f, out::add); e.start();
        SearchQuery q = SearchQuery.parse("خصم فوق 100"); double sum = 0;
        for (Sms.Msg m : f.db) if (old(q, m.body, NAMES[m.address.charAt(1) - '0'], m.date)) { double a = Parse.amount(m.body); if (!Double.isNaN(a)) sum += a; }
        SearchEngine.Result r = last(out, e.query("خصم فوق 100"));
        assertTrue(r.smart); assertEquals(sum, r.sum, 0.01); assertTrue(sum > 0);
        assertEquals(Arrays.asList(true, true), Arrays.asList(r.done, r.rows.size() > 0));
        e.close();
    }
}
