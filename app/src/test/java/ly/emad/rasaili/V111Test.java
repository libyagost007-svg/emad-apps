package ly.emad.rasaili;

import static org.junit.Assert.*;

import org.junit.Test;

import java.time.LocalDate;
import java.time.chrono.HijrahChronology;
import java.time.chrono.HijrahDate;
import java.time.temporal.ChronoField;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;

/** اختبارات مزايا 1.11: الجهة، الراتب، ملخص أدق، رصيد الخطوط، النسخ بلمسة، البحث، الموقع، التكرار السنوي والهجري. */
public class V111Test {

    // ---------- البحث العربي ----------
    @Test public void arabicSearchFindsWordInsideWords() {
        List<int[]> r = ArSearch.find("ابعتلي رقم حسابك في الواحة", "حساب");
        assertEquals(1, r.size());
        assertEquals("حساب", "ابعتلي رقم حسابك في الواحة".substring(r.get(0)[0], r.get(0)[1]));
        assertEquals(2, ArSearch.find("الحساب وكشف الحساب", "حساب").size());
    }

    @Test public void arabicSearchIgnoresHamzaAndDiacritics() {
        assertTrue(ArSearch.contains("سلّم على أسامة", "اسامة"));
        assertTrue(ArSearch.contains("سلم على اسامه", "أسامة"));
        String t = "مُحَمَّد وصل";
        List<int[]> r = ArSearch.find(t, "محمد");
        assertEquals(1, r.size());
        assertEquals("مُحَمَّد", t.substring(r.get(0)[0], r.get(0)[1]));
        assertTrue(ArSearch.contains("المبلغ ٢٥٠ دينار", "250"));
        assertFalse(ArSearch.contains("وصل، مشكور", "حساب"));
        assertTrue(ArSearch.find("نص", "  ").isEmpty());
    }

    // ---------- الجهة بعد «لصالح» ----------
    @Test public void payeeAfterLasalih() {
        assertEquals("شركة ليبيانا", Parse.payee("تم خصم 120.500 د.ل من حسابكم لصالح شركة ليبيانا. رصيدكم 1120.000 د.ل"));
        assertEquals("محطة وقود الهواري", Parse.payee("تم خصم مبلغ 30.000 د.ل لصالح: محطة وقود الهواري بتاريخ 2026-12-20"));
        assertEquals("شركة ليبيانا للهاتف المحمول ش.م.ل", Parse.payee("خصم 25 د.ل لصالح شركة ليبيانا للهاتف المحمول ش.م.ل. رصيدكم 10 د.ل"));
        assertEquals("صيدلية الشفاء", Parse.payee("تم خصم 55.250 دينار لصالح صيدلية الشفاء، الرصيد 400"));
        assertEquals("حساب رقم 0021-1234567", Parse.payee("تم تحويل 500.000 د.ل لصالح حساب رقم 0021-1234567 بتاريخ 20/12/2026"));
        assertNull(Parse.payee("تم إيداع 100 د.ل في حسابكم"));
    }

    @Test public void salaryDetection() {
        assertTrue(Parse.isSalary("تم إيداع راتبك في حساب 112216200401341 بقيمة 1891.581 LYD رصيدك الحالي: 6397.017LYD", null));
        assertTrue(Parse.isSalary("تم إيداع مرتب شهر 12 بقيمة 3250 د.ل", null));
        assertFalse(Parse.isSalary("تم خصم 50 د.ل لصالح شركة الراتب", null));
        assertFalse(Parse.isSalary("تم إيداع 500 د.ل في حسابكم", null));
        assertTrue(Parse.isSalary("تم إيداع مستحقات بقيمة 900 د.ل", new String[]{"مستحقات"}));
    }

    // ---------- ملخص أدق ----------
    private static long at(int y, int m, int d, int h, int min) {
        Calendar c = Calendar.getInstance(); c.clear(); c.set(y, m - 1, d, h, min, 0); return c.getTimeInMillis();
    }

    private static Ledger.Tx tx(long id, String bank, long date, String body) { return new Ledger.Tx(id, 1, date, bank, bank, body); }

    @Test public void duplicatesCountedOnce() {
        String b = "تم خصم 95.000 د.ل من حسابكم لصالح محطة وقود الهواري. رصيدكم 905.000 د.ل";
        List<Ledger.Tx> l = Ledger.prepare(Arrays.asList(
                tx(1, "Wahda", at(2026, 12, 5, 10, 0), b),
                tx(2, "Wahda", at(2026, 12, 5, 10, 3), b),          // نفس الرسالة بعد 3 دقائق
                tx(3, "Wahda", at(2026, 12, 6, 10, 0), b)), null, null); // نفس النص بعد يوم: حركة جديدة
        Ledger.Month m = Ledger.month(l, at(2026, 12, 1, 0, 0), at(2027, 1, 1, 0, 0));
        assertEquals(190.0, m.out, 0.001);
        assertEquals(1, m.excludedCount(Ledger.DUPLICATE));
        assertEquals(1, m.payees.size());
        assertEquals(2, m.payees.get(0).count);
    }

    @Test public void ownTransfersExcluded() {
        Ledger.Own own = new Ledger.Own().add("عماد سالم بكار").add("****4521");
        List<Ledger.Tx> l = Ledger.prepare(Arrays.asList(
                tx(1, "Wahda", at(2026, 12, 10, 9, 0), "تم خصم 500.000 د.ل لصالح عماد سالم بكار. رصيدكم 100 د.ل"),
                tx(2, "AlwahaBank", at(2026, 12, 10, 9, 20), "تم إيداع 500.000 د.ل في حسابكم 1122162004521. رصيدكم 900 د.ل"),
                tx(3, "Wahda", at(2026, 12, 11, 9, 0), "تم خصم 60.000 د.ل لصالح حساب رقم 0011004521"),
                tx(4, "AlwahaBank", at(2026, 12, 12, 9, 0), "تم إيداع 75.000 د.ل من حساب 0011004521 إلى حسابكم"),
                tx(5, "AlwahaBank", at(2026, 12, 13, 9, 0), "تم إيداع 1,500.000 د.ل في حسابكم 1122162004521"),
                tx(6, "Wahda", at(2026, 12, 14, 9, 0), "تم خصم 40.000 د.ل لصالح سوق الواحة")), own, null);
        Ledger.Month m = Ledger.month(l, at(2026, 12, 1, 0, 0), at(2027, 1, 1, 0, 0));
        assertEquals(40.0, m.out, 0.001);                 // بس سوق الواحة
        assertEquals(1500.0, m.in, 0.001);                // إيداع حسابي نفسه ما يلغيش الدخل العادي
        assertEquals(2, m.excludedCount(Ledger.OWN_OUT));
        assertEquals(2, m.excludedCount(Ledger.OWN_IN));
        assertEquals(560.0, m.excludedSum(Ledger.OWN_OUT), 0.001);
    }

    @Test public void ownAccountMatching() {
        assertTrue(Ledger.sameAccount("1122162004521", "4521"));
        assertTrue(Ledger.sameAccount("0011004521", "11004521"));
        assertFalse(Ledger.sameAccount("1122162004521", "9921"));
        Ledger.Own o = new Ledger.Own().add("حساب 4521");
        assertEquals(1, o.accounts.size());
        assertEquals(0, o.names.size());
        assertTrue(o.matches("حساب رقم ****4521"));
        assertFalse(new Ledger.Own().add("عماد").matches(null));
    }

    @Test public void payeesSortedBySum() {
        List<Ledger.Tx> l = Ledger.prepare(Arrays.asList(
                tx(1, "W", at(2026, 12, 1, 9, 0), "خصم 20 د.ل لصالح سوق الواحة"),
                tx(2, "W", at(2026, 12, 2, 9, 0), "خصم 120.500 د.ل لصالح شركة ليبيانا. رصيدكم 1 د.ل"),
                tx(3, "W", at(2026, 12, 3, 9, 0), "خصم 35 د.ل لصالح سوق الواحة"),
                tx(4, "W", at(2026, 11, 3, 9, 0), "خصم 999 د.ل لصالح شركة ليبيانا")), null, null);
        Ledger.Month m = Ledger.month(l, at(2026, 12, 1, 0, 0), at(2027, 1, 1, 0, 0));
        assertEquals("شركة ليبيانا", m.payees.get(0).name);
        assertEquals(120.5, m.payees.get(0).sum, 0.001);
        assertEquals("سوق الواحة", m.payees.get(1).name);
        assertEquals(55.0, m.payees.get(1).sum, 0.001);
        assertEquals(1.0, m.banks.get("W").balance, 0.001);
    }

    @Test public void salaryMonthsAndDifference() {
        List<Ledger.Tx> l = Ledger.prepare(Arrays.asList(
                tx(1, "AlwahaBank", at(2026, 10, 21, 8, 0), "تم إيداع راتبك بقيمة 3100.000 LYD"),
                tx(2, "AlwahaBank", at(2026, 11, 21, 8, 0), "تم إيداع راتبك بقيمة 3100.000 LYD"),
                tx(3, "AlwahaBank", at(2026, 12, 21, 8, 5), "تم إيداع راتبك بقيمة 3,250.000 LYD"),
                tx(4, "Wahda", at(2026, 12, 22, 8, 5), "تم إيداع 50 LYD")), null, null);
        List<Ledger.Salary> s = Ledger.salaries(l, "");
        assertEquals(3, s.size());
        Ledger.Salary last = s.get(2);
        assertEquals(3250.0, last.amount, 0.001);
        assertEquals(150.0, last.amount - Ledger.previous(s, last).amount, 0.001);
        assertEquals(0, Ledger.salaries(l, "Wahda").size());
    }

    // ---------- رصيد الخطوط ----------
    @Test public void telecomBalanceAndBundles() {
        long now = at(2026, 12, 21, 9, 40);
        LineParse.Info a = LineParse.parse("عزيزي المشترك، تم تعبئة 10.000 دينار بتاريخ 19-12-2026 02:19:37 رصيدك الأساسي هو 75.967 دينار", now);
        assertEquals(75.967, a.balance, 0.0001);
        assertTrue(a.bundles.isEmpty());
        assertEquals(-1, a.expiry);

        LineParse.Info b = LineParse.parse("متبقي في باقتك 4.2 جيجا من 10 جيجا، تنتهي بتاريخ 28/12/2026", now);
        assertEquals(1, b.bundles.size());
        assertEquals(LineParse.DATA, b.bundles.get(0).kind);
        assertEquals(4.2 * 1024, b.bundles.get(0).left, 0.01);
        assertEquals(10 * 1024, b.bundles.get(0).total, 0.01);
        Calendar e = Calendar.getInstance(); e.setTimeInMillis(b.bundles.get(0).expiry);
        assertEquals(28, e.get(Calendar.DAY_OF_MONTH));
        assertEquals(Calendar.DECEMBER, e.get(Calendar.MONTH));
        assertTrue(Double.isNaN(b.balance));

        LineParse.Info c = LineParse.parse("لديك 45 دقيقة متبقية من 300 دقيقة. الباقة صالحة حتى 2026-12-22", now);
        assertEquals(LineParse.MIN, c.bundles.get(0).kind);
        assertEquals(45, c.bundles.get(0).left, 0.01);
        assertEquals(300, c.bundles.get(0).total, 0.01);

        LineParse.Info d = LineParse.parse("متبقي 45 دقيقة من 300", now);
        assertEquals(300, d.bundles.get(0).total, 0.01);

        LineParse.Info f = LineParse.parse("تم الاشتراك في باقة 10 جيجا بنجاح، صالحة لمدة 30 يوم", now);
        assertEquals(10 * 1024, f.bundles.get(0).total, 0.01);
        assertEquals(10 * 1024, f.bundles.get(0).left, 0.01);
        assertTrue(f.bundles.get(0).expiry > now + 29L * 24 * 3600 * 1000);

        LineParse.Info g = LineParse.parse("رصيدك الحالي 12.350 د.ل. رصيدك من الإنترنت 512 ميجا", now);
        assertEquals(12.35, g.balance, 0.0001);
        assertEquals(512, g.bundles.get(0).left, 0.01);
    }

    @Test public void lineLatestCombinesMessages() {
        long d1 = at(2026, 12, 10, 9, 0), d2 = at(2026, 12, 18, 9, 0), d3 = at(2026, 12, 20, 9, 0);
        List<String> bodies = new ArrayList<>(Arrays.asList(
                "عزيزي المشترك، باقتك تنتهي بعد 3 أيام",                 // الأحدث
                "رصيدك الحالي هو 12.350 د.ل",
                "تم الاشتراك في باقة 10 جيجا بنجاح"));
        List<Long> dates = new ArrayList<>(Arrays.asList(d3, d2, d1));
        LineParse.Info x = LineParse.latest(bodies, dates);
        assertEquals(12.35, x.balance, 0.0001);
        assertEquals(1, x.bundles.size());
        assertEquals(LineParse.DATA, x.bundles.get(0).kind);
        Calendar e = Calendar.getInstance(); e.setTimeInMillis(x.bundles.get(0).expiry);
        assertEquals(23, e.get(Calendar.DAY_OF_MONTH));
        assertEquals("10 جيجا", LineParse.amount(x.bundles.get(0), x.bundles.get(0).total));
        assertEquals("512 ميجا", LineParse.amount(x.bundles.get(0), 512));
    }

    // ---------- النسخ بلمسة ----------
    @Test public void tappableItems() {
        String t = "حوّل على حسابي 0123456789012 في الواحة، ولو فيه حاجة كلمني على 0925112349";
        List<Find.Item> l = Find.items(t);
        assertEquals(2, l.size());
        assertEquals(Find.ACCOUNT, l.get(0).type);
        assertEquals("0123456789012", l.get(0).value);
        assertEquals(Find.PHONE, l.get(1).type);
        assertEquals("0925112349", l.get(1).value);

        List<Find.Item> m = Find.items("تم خصم 1,240.500 د.ل من حسابكم رقم ****217 بتاريخ 19-12-2026 02:19:37");
        assertEquals(1, m.size());
        assertEquals(Find.AMOUNT, m.get(0).type);
        assertEquals("1240.500", m.get(0).value);

        List<Find.Item> p = Find.items("كلمني +218 92-5112349 أو ٠٩١٦٥٩٥١٧٤");
        assertEquals(2, p.size());
        assertEquals("0925112349", p.get(0).value);
        assertEquals("0916595174", p.get(1).value);

        // كرت الشحن له زره الخاص، والرابط ما ينكسرش
        assertEquals(0, Find.items("تم شراء كرت ليبيانا. رقم الكرت: 1234 5678 9012 3456").size());
        assertEquals(0, Find.items("https://maps.google.com/?q=32.11712,20.06893&x=12345678901").size());
        List<Find.Item> i = Find.items("الآيبان LY38 0210 0100 0000 0012 3456 7");
        assertEquals(Find.IBAN, i.get(0).type);
        assertEquals("LY380210010000000012345 67".replace(" ", ""), i.get(0).value);
    }

    // ---------- الموقع ----------
    @Test public void locationLinks() {
        double[] a = Find.location("موقعي: https://maps.google.com/?q=32.11712,20.06893");
        assertEquals(32.11712, a[0], 1e-9);
        assertEquals(20.06893, a[1], 1e-9);
        assertNotNull(Find.location("https://www.google.com/maps/place/x/@32.1203,20.0811,17z"));
        assertNotNull(Find.location("geo:32.1,20.1"));
        assertNull(Find.location("نتلاقوا في المقهى"));
        assertEquals("https://maps.google.com/?q=32.11712,20.06893", Find.mapsLink(32.117123, 20.068931));
        assertEquals("موقعي: https://maps.google.com/?q=32.11712,20.06893", Find.locationMessage(32.11712, 20.06893));
    }

    // ---------- التكرار ----------
    static final Repeat.Hijri JDK = new Repeat.Hijri() {
        public int[] toHijri(int y, int m, int d) {
            HijrahDate h = HijrahDate.from(LocalDate.of(y, m, d));
            return new int[]{h.get(ChronoField.YEAR), h.get(ChronoField.MONTH_OF_YEAR), h.get(ChronoField.DAY_OF_MONTH)};
        }
        public int[] toGregorian(int hy, int hm, int hd) {
            LocalDate g = LocalDate.from(HijrahChronology.INSTANCE.date(hy, hm, hd));
            return new int[]{g.getYear(), g.getMonthValue(), g.getDayOfMonth()};
        }
        public int monthLength(int hy, int hm) { return HijrahChronology.INSTANCE.date(hy, hm, 1).lengthOfMonth(); }
    };

    @Test public void monthlyKeepsDayOfMonth() {
        long jan31 = at(2027, 1, 31, 9, 0);
        int anc = Repeat.anchor(Repeat.MONTHLY, jan31, null);
        long feb = Repeat.next(jan31, Repeat.MONTHLY, anc, jan31, null);
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(feb);
        assertEquals(28, c.get(Calendar.DAY_OF_MONTH));
        long mar = Repeat.next(feb, Repeat.MONTHLY, anc, feb, null);
        c.setTimeInMillis(mar);
        assertEquals(31, c.get(Calendar.DAY_OF_MONTH));
        assertEquals(9, c.get(Calendar.HOUR_OF_DAY));
    }

    @Test public void yearlyGregorian() {
        long feb29 = at(2028, 2, 29, 9, 0);
        int anc = Repeat.anchor(Repeat.YEARLY, feb29, null);
        long n1 = Repeat.next(feb29, Repeat.YEARLY, anc, feb29, null);
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(n1);
        assertEquals(2029, c.get(Calendar.YEAR)); assertEquals(28, c.get(Calendar.DAY_OF_MONTH));
        long n4 = Repeat.next(at(2031, 2, 28, 9, 0), Repeat.YEARLY, anc, at(2031, 3, 1, 0, 0), null);
        c.setTimeInMillis(n4);
        assertEquals(2032, c.get(Calendar.YEAR)); assertEquals(29, c.get(Calendar.DAY_OF_MONTH));
    }

    @Test public void yearlyHijriFollowsShawwal() {
        assertEquals("1 شوال 1448", Repeat.hijriLabel(JDK.toHijri(2027, 3, 9)));
        long eid = at(2027, 3, 9, 9, 0);
        int anc = Repeat.anchor(Repeat.HIJRI, eid, JDK);
        assertEquals(1001, anc);
        long next = Repeat.next(eid, Repeat.HIJRI, anc, eid, JDK);
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(next);
        assertEquals(2028, c.get(Calendar.YEAR)); assertEquals(Calendar.FEBRUARY, c.get(Calendar.MONTH)); assertEquals(26, c.get(Calendar.DAY_OF_MONTH));
        assertEquals(9, c.get(Calendar.HOUR_OF_DAY));
        // «أجّلها يوم» هالسنة ما يغيّرش موعد السنة الجاية
        long postponed = eid + 24L * 3600 * 1000;
        assertEquals(next, Repeat.next(postponed, Repeat.HIJRI, anc, postponed, JDK));
        // 30 رمضان في سنة رمضانها 29 يوم: آخر يوم في الشهر
        long t = Repeat.hijriAt(JDK, 1448, 9, 30, 9, 0);
        c.setTimeInMillis(t);
        assertEquals(8, c.get(Calendar.DAY_OF_MONTH)); assertEquals(Calendar.MARCH, c.get(Calendar.MONTH));
        c.setTimeInMillis(Repeat.eveOf(eid));
        assertEquals(8, c.get(Calendar.DAY_OF_MONTH)); assertEquals(21, c.get(Calendar.HOUR_OF_DAY));
    }
}
