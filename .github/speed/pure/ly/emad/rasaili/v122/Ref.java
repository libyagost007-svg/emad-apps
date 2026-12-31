package ly.emad.rasaili.v122;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** المرجع: حساب 1.22 بالحرف (Parse وLedger وLineParse منسوخة من 1.22 بدون أي تعديل)، للمقارنة مع النسخة الجديدة رقماً برقم. */
public final class Ref {
    private Ref() { }

    public static final class M {
        public long id, thread, date; public String address, body, name; public int sub; public boolean known;
        public M(long id, long thread, long date, String address, String body, int sub, boolean known, String name) {
            this.id = id; this.thread = thread; this.date = date; this.address = address; this.body = body; this.sub = sub; this.known = known; this.name = name;
        }
    }

    static String n(double v) { return Double.isNaN(v) ? "-" : String.format(Locale.US, "%.6f", v); }

    /** bankTx من 1.22. الرسائل بنفس ترتيب Sms.all: الأحدث أولاً. */
    static List<Ledger.Tx> tx(List<M> all) {
        List<Ledger.Tx> l = new ArrayList<>();
        for (M m : all) if (Parse.bankTx(m.address, m.body, m.known)) l.add(new Ledger.Tx(m.id, m.thread, m.date, m.name, m.address, m.body));
        return l;
    }

    static Ledger.Own own(String list) { Ledger.Own o = new Ledger.Own(); for (String s : list.split("\n")) if (!s.trim().isEmpty()) o.add(s.trim()); return o; }

    static List<Ledger.Tx> prepared(List<M> all, String own, String words) { return Ledger.prepare(tx(all), own(own), words.split("\n")); }

    public static String[] micro(List<M> all, String own, String words, long from, long to) {
        long t = System.nanoTime(); List<Ledger.Tx> l = tx(all); long a = System.nanoTime() - t;
        t = System.nanoTime(); List<Ledger.Tx> p = Ledger.prepare(l, own(own), words.split("\n")); long b = System.nanoTime() - t;
        t = System.nanoTime(); Ledger.month(p, from, to); long d = System.nanoTime() - t;
        return new String[]{"classify " + a / 1000000 + " ms", "prepare " + b / 1000000 + " ms", "month " + d / 1000000 + " ms", "bank messages " + l.size()};
    }

    /** كل أرقام الملخص لكل الشهور المطلوبة، والرواتب، سطر لكل قيمة. */
    public static List<String> money(List<M> all, String own, String words, String salaryBank, long[][] months) {
        List<Ledger.Tx> p = prepared(all, own, words);
        List<String> out = new ArrayList<>();
        for (long[] r : months) {
            Ledger.Month m = Ledger.month(p, r[0], r[1]);
            out.add("M " + n(m.in) + " " + n(m.out));
            for (Ledger.Tx x : m.counted) out.add("C " + x.id + " " + x.dir + " " + n(x.amount) + " " + x.payee + " " + x.bank);
            for (Ledger.Tx x : m.excluded) out.add("X " + x.id + " " + x.state + " " + n(x.amount));
            for (Ledger.Bank b : m.banks.values()) out.add("B " + b.name + " " + n(b.balance) + " " + n(b.in) + " " + n(b.out));
            for (Ledger.Payee y : m.payees) out.add("P " + y.key + " " + y.name + " " + y.count + " " + n(y.sum));
        }
        for (Ledger.Salary s : Ledger.salaries(p, salaryBank)) out.add("S " + s.year + "/" + s.month + " " + n(s.amount) + " " + s.date + " " + s.bank);
        return out;
    }

    /** رصيد وباقات كل خط (Lines.compute من 1.22). */
    public static List<String> lines(List<M> all, int[] subs) {
        Map<Integer, List<String>> bodies = new HashMap<>(); Map<Integer, List<Long>> dates = new HashMap<>(); Map<Integer, Integer> ops = new HashMap<>();
        for (M m : all) {
            if (Parse.category(m.address, m.body, false) != Parse.TELECOM) continue;
            int sub = m.sub; boolean known = false;
            for (int x : subs) if (x == sub) known = true;
            if (!known) { if (subs.length == 1) sub = subs[0]; else continue; }
            bodies.computeIfAbsent(sub, k -> new ArrayList<>()).add(m.body);
            dates.computeIfAbsent(sub, k -> new ArrayList<>()).add(m.date);
            if (!ops.containsKey(sub)) { int op = Parse.operator(m.address + " " + m.body); if (op >= 0) ops.put(sub, op); }
        }
        List<String> out = new ArrayList<>();
        for (int x : subs) {
            List<String> b = bodies.get(x);
            LineParse.Info i = b == null ? new LineParse.Info() : LineParse.latest(b, dates.get(x));
            out.add("L " + x + " " + n(i.balance) + " " + i.balanceExpiry + " " + i.balanceAt + " " + i.expiry + " last " + (b == null ? -1 : dates.get(x).get(0)) + " op " + ops.get(x));
            for (LineParse.Bundle k : i.bundles) out.add("K " + k.kind + " " + n(k.left) + " " + n(k.total) + " " + k.expiry + " " + k.at);
        }
        return out;
    }

    public static int category(String address, String body, boolean known) { return Parse.category(address, body, known); }
    public static boolean bankTx(String address, String body, boolean known) { return Parse.bankTx(address, body, known); }
}
