package ly.emad.rasaili;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * حساب ملخص المصارف بدقة: المصروف بس للي فيها «لصالح»، تجميع حسب الجهة، والحركات اللي ما تنحسبش:
 * المكررة، والتحويل بين حساباتك، والإيداع اللي جاي من حسابك الثاني. كود جافا خالص قابل للاختبار.
 */
final class Ledger {
    private Ledger() { }

    static final int COUNTED = 0, DUPLICATE = 1, OWN_OUT = 2, OWN_IN = 3;
    static final long DUP_WINDOW = 10L * 60 * 1000, PAIR_WINDOW = 3L * 24 * 3600 * 1000;

    static final class Tx {
        long id, thread, date; String bank, address, body, payee; double amount = Double.NaN; int dir; int state = COUNTED;
        boolean salary;
        /** الرسالة الأصلية المقروءة مرة واحدة؛ prepare يعطي نسخاً منها فلا تتغير قائمة معروضة على الشاشة. */
        private Tx src; private boolean parsed; private Double bal;
        Tx(long id, long thread, long date, String bank, String address, String body) {
            this.id = id; this.thread = thread; this.date = date; this.bank = bank; this.address = address; this.body = body == null ? "" : body;
        }
        private void parse() {
            if (parsed) return;
            dir = Parse.summaryDirection(body);
            amount = Parse.amount(body);
            payee = dir < 0 ? Parse.payee(body) : null;
            parsed = true;
        }
        private Tx fresh() {
            Tx o = src == null ? this : src;
            o.parse();
            Tx t = new Tx(o.id, o.thread, o.date, o.bank, o.address, o.body);
            t.src = o; t.dir = o.dir; t.amount = o.amount; t.payee = o.payee;
            return t;
        }
        /** الرصيد المذكور في الرسالة، يُقرأ مرة واحدة. */
        double balance() {
            Tx o = src == null ? this : src;
            Double b = o.bal;
            if (b == null) o.bal = b = Parse.balance(body);
            return b;
        }
        boolean movement() { return dir != 0 && !Double.isNaN(amount); }
        boolean counted() { return movement() && state == COUNTED; }
    }

    private static final Pattern RUN = Pattern.compile("\\d{4,}"), FROM = Pattern.compile("(?:^|\\s)(?:من|from)\\s");

    /** حساباتي: أسماء كما تطلع في رسائل المصرف، وأرقام حسابات (كاملة أو آخر أرقام). */
    static final class Own {
        final List<String> names = new ArrayList<>(), accounts = new ArrayList<>();
        private final List<String> keys = new ArrayList<>();
        Own add(String s) {
            if (s == null || s.trim().isEmpty()) return this;
            String clean = Parse.norm(s).replaceAll("(?i)(الحساب|حساب|رقم|account|acc|no\\.?)", " ").trim();
            String d = clean.replaceAll("[^0-9]", "");
            if (d.length() >= 4 && !clean.matches("(?s).*\\p{L}.*")) accounts.add(d);
            else { names.add(s.trim()); keys.add(ArSearch.key(s.trim())); }
            return this;
        }
        boolean isEmpty() { return names.isEmpty() && accounts.isEmpty(); }

        /** هل النص فيه اسم من أسمائي أو رقم من حساباتي؟ */
        boolean matches(String text) {
            if (text == null || text.isEmpty()) return false;
            String k = ArSearch.key(text);
            for (String nk : keys) if (!nk.isEmpty() && k.contains(nk)) return true;
            if (accounts.isEmpty()) return false;
            Matcher m = RUN.matcher(Parse.norm(text).replaceAll("(?<=\\d)[ -](?=\\d)", ""));
            while (m.find()) {
                String run = m.group();
                for (String a : accounts) if (sameAccount(run, a)) return true;
            }
            return false;
        }
    }

    /** نفس الحساب: متطابق، أو واحد ينتهي بالثاني (رقم مخفي ****4521 أو آخر الأرقام). */
    static boolean sameAccount(String a, String b) {
        if (a.equals(b)) return true;
        String lo = a.length() <= b.length() ? a : b, hi = a.length() <= b.length() ? b : a;
        if (lo.length() < 4) return false;
        if (lo.length() >= 8) return hi.endsWith(lo);
        return hi.endsWith(lo); // آخر 4 لين 7 أرقام
    }

    /** الإيداع «من» اسمي أو حسابي (تحويل وارد من حسابي الثاني). */
    static boolean fromOwn(String body, Own own) {
        if (own.isEmpty()) return false;
        String t = Parse.norm(body);
        Matcher m = FROM.matcher(t);
        while (m.find()) {
            String after = t.substring(m.end(), Math.min(t.length(), m.end() + 48));
            if (after.startsWith("حسابكم") || after.startsWith("حسابك ")) continue;
            if (own.matches(after)) return true;
        }
        return false;
    }

    /** تحضير الحركات: الاتجاه والمبلغ والجهة، ثم تعليم المكررة وحركات حساباتي. الترتيب الناتج من الأقدم للأحدث. */
    static List<Tx> prepare(List<Tx> in, Own own, String[] salaryWords) {
        List<Tx> l = new ArrayList<>(in.size());
        for (Tx t : in) {
            Tx f = t.fresh();
            f.salary = f.dir > 0 && Parse.hasWord(f.body, salaryWords); // dir > 0 = إيداع أكيد
            l.add(f);
        }
        Collections.sort(l, (x, y) -> Long.compare(x.date, y.date));
        // 1) المكررة: نفس المصرف ونفس نص الرسالة خلال دقائق
        for (int i = 0; i < l.size(); i++) {
            Tx t = l.get(i);
            if (!t.movement()) continue;
            String k = null;
            for (int j = i - 1; j >= 0; j--) {
                Tx p = l.get(j);
                if (t.date - p.date > DUP_WINDOW) break;
                if (p.state == DUPLICATE || !p.movement() || !eq(p.bank, t.bank)) continue;
                if (!p.body.equals(t.body)) {
                    if (k == null) k = ArSearch.key(t.body);
                    if (!ArSearch.key(p.body).equals(k)) continue;
                }
                t.state = DUPLICATE; break;
            }
        }
        if (own == null || own.isEmpty()) return l;
        // 2) تحويل لحسابي: الجهة بعد «لصالح» هي أنا أو حسابي
        for (Tx t : l) if (t.state == COUNTED && t.dir < 0 && !Double.isNaN(t.amount) && own.matches(t.payee)) t.state = OWN_OUT;
        // 3) إيداع من حسابي: «من» اسمي/حسابي، أو نفس مبلغ تحويل لحسابي خلال 3 أيام (من مصرف ثاني أو نفسه)
        List<Tx> outs = new ArrayList<>();
        for (Tx t : l) if (t.state == OWN_OUT) outs.add(t);
        boolean[] used = new boolean[outs.size()];
        int lo = 0; // القائمة بالتاريخ: لا ننظر إلا في التحويلات القريبة
        for (Tx t : l) {
            if (t.state != COUNTED || t.dir <= 0 || Double.isNaN(t.amount)) continue;
            if (fromOwn(t.body, own)) { t.state = OWN_IN; continue; }
            while (lo < used.length && t.date - outs.get(lo).date > PAIR_WINDOW) lo++;
            for (int i = lo; i < used.length; i++) {
                Tx o = outs.get(i);
                if (o.date - t.date > PAIR_WINDOW) break;
                if (!used[i] && Math.abs(o.amount - t.amount) < 0.0005) { t.state = OWN_IN; used[i] = true; break; }
            }
        }
        return l;
    }

    private static boolean eq(String a, String b) { return a == null ? b == null : a.equals(b); }

    // ---------------- ملخص شهر ----------------
    static final class Payee {
        String name, key; double sum; int count; final List<Tx> tx = new ArrayList<>();
    }

    static final class Bank { String name; double balance = Double.NaN, out, in; }

    static final class Month {
        double in, out;
        final List<Tx> counted = new ArrayList<>(), excluded = new ArrayList<>();
        final Map<String, Bank> banks = new LinkedHashMap<>();
        final List<Payee> payees = new ArrayList<>();
        double excludedSum(int state) { double s = 0; for (Tx t : excluded) if (t.state == state) s += t.amount; return s; }
        int excludedCount(int state) { int n = 0; for (Tx t : excluded) if (t.state == state) n++; return n; }
    }

    /** ملخص شهر من حركات جاهزة (prepare)، [from, to). آخر رصيد لكل مصرف من كل الرسائل. */
    static Month month(List<Tx> prepared, long from, long to) {
        Month m = new Month();
        for (int i = prepared.size() - 1; i >= 0; i--) { // الأحدث أولاً لآخر رصيد
            Tx t = prepared.get(i);
            Bank b = m.banks.get(t.bank);
            if (b == null) { b = new Bank(); b.name = t.bank; m.banks.put(t.bank, b); }
            if (Double.isNaN(b.balance)) { double bal = t.balance(); if (!Double.isNaN(bal)) b.balance = bal; }
        }
        Map<String, Payee> payees = new LinkedHashMap<>();
        for (int i = prepared.size() - 1; i >= 0; i--) {
            Tx t = prepared.get(i);
            if (t.date < from || t.date >= to || !t.movement()) continue;
            if (t.state != COUNTED) { m.excluded.add(t); continue; }
            m.counted.add(t);
            Bank b = m.banks.get(t.bank);
            if (t.dir < 0) {
                m.out += t.amount; b.out += t.amount;
                String name = t.payee == null ? "جهة غير معروفة" : t.payee;
                String key = ArSearch.key(name);
                Payee p = payees.get(key);
                if (p == null) { p = new Payee(); p.name = name; p.key = key; payees.put(key, p); }
                p.sum += t.amount; p.count++; p.tx.add(t);
            } else { m.in += t.amount; b.in += t.amount; }
        }
        m.payees.addAll(payees.values());
        Collections.sort(m.payees, (x, y) -> Double.compare(y.sum, x.sum));
        return m;
    }

    // ---------------- الراتب ----------------
    static final class Salary { int year, month; double amount; long date; String bank; }

    /** رواتب كل شهر (لو نزل أكثر من إيداع راتب في نفس الشهر ينجمعوا). bank فارغ = أي مصرف. الأقدم أولاً. */
    static List<Salary> salaries(List<Tx> prepared, String bank) {
        Map<Integer, Salary> by = new LinkedHashMap<>();
        for (Tx t : prepared) {
            if (!t.salary || t.state != COUNTED || Double.isNaN(t.amount)) continue;
            if (bank != null && !bank.isEmpty() && !bank.equalsIgnoreCase(t.bank) && !bank.equalsIgnoreCase(t.address)) continue;
            Calendar c = Calendar.getInstance(); c.setTimeInMillis(t.date);
            int k = c.get(Calendar.YEAR) * 12 + c.get(Calendar.MONTH);
            Salary s = by.get(k);
            if (s == null) { s = new Salary(); s.year = c.get(Calendar.YEAR); s.month = c.get(Calendar.MONTH); by.put(k, s); }
            s.amount += t.amount; s.date = Math.max(s.date, t.date); s.bank = t.bank;
        }
        List<Salary> l = new ArrayList<>(by.values());
        Collections.sort(l, (x, y) -> Integer.compare(x.year * 12 + x.month, y.year * 12 + y.month));
        return l;
    }

    /** الراتب قبل هذا (الشهر اللي قبله اللي فيه راتب)، أو null. */
    static Salary previous(List<Salary> l, Salary s) {
        Salary p = null;
        for (Salary x : l) if (x.year * 12 + x.month < s.year * 12 + s.month) p = x;
        return p;
    }

    static long monthStart(int year, int month) {
        Calendar c = Calendar.getInstance();
        c.clear(); c.set(year, month, 1, 0, 0, 0);
        return c.getTimeInMillis();
    }
}
