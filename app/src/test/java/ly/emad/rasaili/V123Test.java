package ly.emad.rasaili;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import ly.emad.rasaili.v122.Ref;

/** 1.23: الفرز والحساب أسرع، ولازم يعطي نفس جواب 1.22 بالحرف (v122 نسخة من كود 1.22 بدون تعديل). */
public class V123Test {
    static final String[] BITS = {"خصم", "إيداع", "ايداع", "راتب", "رمز التحقق", "كود", "OTP", "otp 4455", "password 9911", "لصالح", "سالم المخترع التجريبي", "من ", "حساب", "رصيدك", "الرصيد",
            "balance 50.5", "د.ل", "120.500 د.ل", "1,250.000 LYD", "٣٥٠٫٥٠٠ دينار", "باقة", "باقتك تنتهي بعد 3 أيام", "متبقي 4.2 جيجا من 10 جيجا", "45 دقيقة", "تم تعبئة", "عرض", "خصم 20%",
            "لديك مكالمة فائتة", "\n", "\u200F", ".", "،", "G-552299", "123-456", "verification code", "credited", "debited", "account", "win", "شركة ش.م.ل", "2026-12-20", "0012345521", "بمبلغ 30.000",
            "تحويل وارد", "تم تحويل 500 د.ل", "سحب", "استلام", "دقائق", "ميجابايت", "مرتب شهر", "100 رسالة", "صالحة حتى 28/12/2027", "تنتهي 5 يناير", "\u061C", "بطاقة", "حوالة", "رصيدك الأساسي هو 7.500 دينار", "سنة 2026"};
    static final String[] ADDR = {"Wahda Bank", "WAHDA", "NCB", "AlWaha", "Wahda-SMS", "WahaOil", "Alnaba", "16666", "19564", "0912345678", "+218925112349", "0911151234", "Libyana", "Almadar-CVM", "LTT",
            "151", "1515", "Google", "Edfali", "", "Home", "رسالة", "\u200E+218 92-511 2349", "mobicash", "Aman Info", "218911112222", null};

    static String bits(Random r, int max) { StringBuilder b = new StringBuilder(); for (int k = 0, n = 1 + r.nextInt(max); k < n; k++) { b.append(BITS[r.nextInt(BITS.length)]); if (r.nextInt(4) > 0) b.append(' '); } return b.toString(); }

    @Test public void sortsEveryMessageExactlyAs122() {
        Random r = new Random(5); int bank = 0, tel = 0;
        for (int i = 0; i < 60000; i++) {
            String s = bits(r, 7), a = ADDR[r.nextInt(ADDR.length)]; boolean known = r.nextInt(3) == 0, name = known && a != null && Parse.isPhoneNumber(a);
            assertEquals(a + " | " + s, Ref.category(a, s, known), Parse.category(a, s, known));
            boolean b = Ref.bankTx(a, s, name), t = Ref.category(a, s, false) == Parse.TELECOM; // الاسم للأرقام فقط
            assertEquals(a + " | " + s, b, Parse.kind(a, s) == Parse.BANK);
            assertEquals(a + " | " + s, t, Parse.kind(a, s) == Parse.TELECOM);
            if (b) bank++; if (t) tel++;
        }
        assertTrue(bank > 5000 && tel > 3000);
    }

    static List<Ref.M> store(Random r, int n, int days) {
        List<Ref.M> all = new ArrayList<>(); String[] banks = {"Wahda Bank", "NCB", "ATIB", "16666", "AlWaha"}; String pa = null, pb = null; long pt = 0, base = 1790000000000L;
        for (int i = 0; i < n; i++) {
            long t = base + (long) (r.nextDouble() * days * 86400000L); String a = banks[r.nextInt(banks.length)], s; int k = r.nextInt(10);
            if (k == 0 && pa != null) { a = pa; s = r.nextBoolean() ? pb : pb + " "; t = pt + r.nextInt(4) * 300000L; }
            else if (k < 3) s = bits(r, 6);
            else if (k == 3) s = MoneyData.salary(r);
            else if (k == 4) s = "تم إيداع " + (100 + 50 * r.nextInt(4)) + ".000 د.ل في حسابكم";
            else if (k == 5) s = "تم تحويل " + (100 + 50 * r.nextInt(4)) + ".000 د.ل لصالح سالم المخترع التجريبي";
            else s = MoneyData.body(r, a);
            pa = a; pb = s; pt = t; all.add(new Ref.M(i + 1, 1, t, a, s, 1, false, a));
        }
        Collections.sort(all, (x, y) -> x.date != y.date ? Long.compare(y.date, x.date) : Long.compare(x.id, y.id));
        return all;
    }

    static List<Ledger.Tx> bank(List<Ref.M> all) {
        List<Ledger.Tx> l = new ArrayList<>();
        for (int i = all.size() - 1; i >= 0; i--) { Ref.M m = all.get(i); if (Parse.kind(m.address, m.body) == Parse.BANK) l.add(new Ledger.Tx(m.id, m.thread, m.date, m.name, m.address, m.body)); }
        Collections.sort(l, (x, y) -> x.date != y.date ? Long.compare(x.date, y.date) : Long.compare(x.id, y.id));
        return l;
    }

    static Ledger.Own own(String s) { Ledger.Own o = new Ledger.Own(); for (String x : s.split("\n")) o.add(x); return o; }

    @Test public void everyTotalBalanceAndSalaryAs122() {
        Random r = new Random(9); long d = 86400000L, b = 1790000000000L; long[][] months = {{b, b + 10 * d}, {b + 10 * d, b + 20 * d}, {0, Long.MAX_VALUE}};
        for (int round = 0; round < 40; round++) {
            List<Ref.M> all = store(r, round < 38 ? 300 : 5000, round < 38 ? 20 : 300); List<Ledger.Tx> raw = bank(all);
            // نفس الرسائل المقروءة مرة واحدة، مع ضبط يتغير: حساباتي، كلمات الراتب، مصرفه
            for (String own : new String[]{"", MoneyData.OWN, "0012345521"}) for (String words : new String[]{"راتب\nمرتب\nرواتب\nمرتبات", "إيداع"}) for (String sb : new String[]{"", "wahda bank"})
                assertEquals("round " + round, Ref.money(all, own, words, sb, months), MoneyDump.money(Ledger.prepare(raw, own(own), words.split("\n")), sb, months));
        }
    }

    @Test public void aShownListNeverChanges() {
        List<Ledger.Tx> raw = bank(store(new Random(3), 400, 20)); long[][] m = {{0, Long.MAX_VALUE}};
        List<Ledger.Tx> shown = Ledger.prepare(raw, own(MoneyData.OWN), new String[]{"راتب"}); List<String> before = MoneyDump.money(shown, "", m);
        Ledger.prepare(raw, own(""), new String[]{"إيداع"}); // الضبط تغيّر والصفحة معروضة
        assertEquals(before, MoneyDump.money(shown, "", m));
    }

    @Test public void lineBalancesAs122() {
        Random r = new Random(4); Map<Ref.M, LineParse.Info> once = new IdentityHashMap<>();
        for (int round = 0; round < 150; round++) {
            List<Ref.M> all = new ArrayList<>(); long base = 1790000000000L;
            for (int i = 0, n = 1 + r.nextInt(80); i < n; i++) { String a = MoneyData.SVC[6 + r.nextInt(3)]; all.add(new Ref.M(i, 1, base + r.nextInt(50) * 3600000L, a, r.nextInt(3) == 0 ? bits(r, 5) : MoneyData.body(r, a), r.nextInt(3), false, a)); }
            Collections.sort(all, (x, y) -> x.date != y.date ? Long.compare(y.date, x.date) : Long.compare(x.id, y.id));
            int[] subs = round % 2 == 0 ? new int[]{1} : new int[]{1, 2}; List<String> want = Ref.lines(all, subs);
            for (int again = 0; again < 2; again++) { // القراءة المحفوظة ما تتغيرش من مرة لمرة
                Map<Integer, List<Ref.M>> by = new HashMap<>(); Map<Integer, Integer> ops = new HashMap<>(); List<String> got = new ArrayList<>();
                for (Ref.M m : all) {
                    if (Parse.kind(m.address, m.body) != Parse.TELECOM) continue;
                    int s = m.sub; if (subs.length == 1) s = 1; else if (s != 1 && s != 2) continue;
                    by.computeIfAbsent(s, k -> new ArrayList<>()).add(m);
                    if (!ops.containsKey(s)) { int op = Parse.operator(m.address + " " + m.body); if (op >= 0) ops.put(s, op); }
                }
                for (int s : subs) {
                    List<Ref.M> l = by.get(s);
                    LineParse.Info i = l == null ? new LineParse.Info() : LineParse.latest(l.size(), k -> l.get(k).date, k -> once.computeIfAbsent(l.get(k), m -> LineParse.parse(m.body, m.date)), k -> LineParse.may(l.get(k).body));
                    MoneyDump.info(got, s, i, l == null ? -1 : l.get(0).date, ops.get(s));
                }
                assertEquals("round " + round, want, got);
            }
        }
    }

    @Test public void cleanTextIsNotCopied() {
        String s = "تم خصم 120.500 د.ل"; assertSame(s, Parse.norm(s)); assertEquals("120.5,", Parse.norm("\u200F١٢٠٫٥٬")); assertEquals("", Parse.norm(null));
        assertNotNull(Parse.sender(null)); assertTrue(Parse.sender("0912345678").phone); assertTrue(Parse.sender("AlWaha").bankName);
    }

    @Test public void datesKeepTheirShape() {
        long t = 1790000000000L; java.util.Locale ar = new java.util.Locale("ar");
        for (String p : new String[]{"dd MMMM", "d MMMM", "MMMM yyyy", "EEEE d MMMM yyyy", "h:mm:ss a"})
            for (int k = 0; k < 3; k++) assertEquals(Rows.latinDigits(new java.text.SimpleDateFormat(p, ar).format(new java.util.Date(t + k * 86400000L * 40))), Rows.fmt(p, Rows.AR, t + k * 86400000L * 40));
    }
}
