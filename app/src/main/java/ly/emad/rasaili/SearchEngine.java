package ly.emad.rasaili;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 1.22: محرك شاشة البحث. يقرأ الرسائل من مخزن الجوال مرة واحدة أول ما تنفتح الشاشة، وكل حرف بعدها يبحث في الذاكرة.
 * قبله كان كل حرف يعيد قراءة كل الرسائل من المخزن من جديد، والأحرف تقف في طابور وراء بعضها.
 * خيط واحد خاص به: يقرأ دفعة، ويبحث فيها، ويلاحظ الحرف الجديد بين كل دفعة وأخرى فيترك القديم فوراً.
 * لا يعمل شيئاً في الخلفية: ينتهي ويفرّغ الذاكرة مع إغلاق الشاشة. كود جافا خالص قابل للاختبار.
 */
final class SearchEngine {
    /** المرسل: الاسم المعروض محسوب مرة واحدة لكل رقم، لا لكل رسالة. */
    static final class Who {
        String address, name; boolean known, skip;
        private String low; private int seen = -1; private boolean[] has;
    }

    static final class Row {
        final Sms.Msg m; final Who who;
        Row(Sms.Msg m, Who who) { this.m = m; this.who = who; }
    }

    static final class Result {
        final List<Row> rows; final double sum; final boolean smart, done; final int gen;
        Result(List<Row> rows, double sum, boolean smart, boolean done, int gen) { this.rows = rows; this.sum = sum; this.smart = smart; this.done = done; this.gen = gen; }
    }

    /** مصدر الرسائل. next: الدفعة التالية، وقائمة فارغة معناها انتهت. */
    interface Source {
        void open();
        List<Sms.Msg> next();
        void close();
        Who who(String address);
    }

    interface Sink { void show(Result r); }

    private static final int SLICE = 2000;
    private static final long PARTIAL_NS = 120_000_000L;

    private final Source src;
    private final Sink sink;
    private final Object lock = new Object();
    // تحت القفل
    private String wanted;
    private int gen;
    private boolean reload, quiet, stale, closed;
    // لخيط المحرك فقط
    private List<Row> all = new ArrayList<>();
    private Map<String, Who> people = new HashMap<>();
    private boolean loaded, opened;

    SearchEngine(Source src, Sink sink) { this.src = src; this.sink = sink; }

    void start() {
        Thread t = new Thread(this::loop, "search");
        t.setPriority(Thread.NORM_PRIORITY);
        t.start();
    }

    /** النص المطلوب الآن (null = لا شيء). يرجع رقم الطلب، والنتائج تحمل نفس الرقم. */
    int query(String text) {
        synchronized (lock) {
            wanted = text; gen++;
            if (stale && text != null) { stale = false; reload = true; quiet = false; }
            lock.notifyAll();
            return gen;
        }
    }

    /** تغيّر المخزن أو الأسماء: نقرأ من جديد مع أول حرف بعدها، لا مع كل تغيير. */
    void changed() { synchronized (lock) { stale = true; } }

    /** رجع المستخدم لشاشة البحث: نقرأ من جديد، والنتائج المعروضة تبقى مكانها حتى تجهز الجديدة. */
    void refresh() { synchronized (lock) { reload = true; quiet = true; stale = false; lock.notifyAll(); } }

    void close() { synchronized (lock) { closed = true; lock.notifyAll(); } }

    private void loop() {
        int cur = -1, pos = 0;
        boolean reported = true, still = false;
        SearchQuery q = null; String[] words = null;
        List<Row> found = new ArrayList<>();
        double sum = 0;
        long last = 0;
        try {
            while (true) {
                String text; int g; boolean again;
                synchronized (lock) {
                    while (!closed && !reload && gen == cur && loaded && reported) lock.wait();
                    if (closed) return;
                    again = reload; reload = false;
                    if (gen != cur) still = false; else if (again) still = quiet;
                    text = wanted; g = gen;
                }
                if (again) { shut(); all = new ArrayList<>(); people = new HashMap<>(); loaded = false; }
                if (again || g != cur) {
                    cur = g; pos = 0; sum = 0; last = System.nanoTime(); // نتيجة جزئية فقط لو طال البحث
                    found = new ArrayList<>();
                    q = text == null ? null : SearchQuery.parse(text);
                    words = q == null ? null : q.words();
                    reported = q == null;
                }
                if (!loaded) page();
                if (q == null) continue;
                int end = Math.min(all.size(), pos + SLICE);
                for (; pos < end; pos++) {
                    Row r = all.get(pos);
                    if (r.who.skip || !text(r, words, cur) || !q.rest(r.m.body, r.m.date)) continue;
                    found.add(r);
                    if (q.isSmart()) { double a = Parse.amount(r.m.body); if (!Double.isNaN(a)) sum += a; }
                }
                boolean done = loaded && pos == all.size();
                long now = System.nanoTime();
                if (done || (!still && !found.isEmpty() && now - last > PARTIAL_NS)) {
                    last = now;
                    if (done) reported = true;
                    sink.show(new Result(newestFirst(found), sum, q.isSmart(), done, cur));
                }
            }
        } catch (InterruptedException ignored) {
        } finally { shut(); all = null; people = null; }
    }

    private void shut() { if (opened) { opened = false; src.close(); } }

    private void page() {
        if (!opened) { opened = true; src.open(); }
        List<Sms.Msg> p = src.next();
        if (p.isEmpty()) { loaded = true; shut(); return; }
        for (Sms.Msg m : p) {
            String a = m.address == null ? "" : m.address;
            Who w = people.get(a);
            if (w == null) {
                w = src.who(a);
                w.address = a;
                w.low = w.name == null ? "" : w.name.toLowerCase(java.util.Locale.ROOT);
                people.put(a, w);
            }
            m.address = w.address; // نسخة واحدة من الرقم في الذاكرة
            all.add(new Row(m, w));
        }
    }

    /** كل كلمة موجودة في نص الرسالة أو في اسم صاحبها (نفس قاعدة SearchQuery.matches). */
    private static boolean text(Row r, String[] words, int gen) {
        Who w = r.who;
        if (w.seen != gen) {
            w.seen = gen; w.has = new boolean[words.length];
            for (int i = 0; i < words.length; i++) w.has[i] = w.low.contains(words[i]);
        }
        for (int i = 0; i < words.length; i++) if (!w.has[i] && !SearchQuery.has(r.m.body, words[i])) return false;
        return true;
    }

    /** الأحدث أولاً. الرسائل المستوردة من نسخة احتياطية تاريخها أقدم من ترتيب دخولها. */
    private static List<Row> newestFirst(List<Row> found) {
        List<Row> out = new ArrayList<>(found);
        out.sort((a, b) -> Long.compare(b.m.date, a.m.date));
        return out;
    }
}
