package ly.emad.rasaili;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** نفس سطور v122.Ref لكن من كود النسخة الحالية، للمقارنة سطر بسطر. */
final class MoneyDump {
    private MoneyDump() { }
    static String n(double v) { return Double.isNaN(v) ? "-" : String.format(Locale.US, "%.6f", v); }

    static List<String> money(List<Ledger.Tx> p, String salaryBank, long[][] months) {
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

    static void info(List<String> out, int sub, LineParse.Info i, long last, Integer op) {
        out.add("L " + sub + " " + n(i.balance) + " " + i.balanceExpiry + " " + i.balanceAt + " " + i.expiry + " last " + last + " op " + op);
        for (LineParse.Bundle k : i.bundles) out.add("K " + k.kind + " " + n(k.left) + " " + n(k.total) + " " + k.expiry + " " + k.at);
    }
}
