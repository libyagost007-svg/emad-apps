package ly.emad.roam.rased;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

/** منطق «رصيد» بدون جهاز: قراية ردود الشركات، الأكواد، الكرت من الكاميرا، الصرف اليومي، والتنبيهات. */
public class LogicTest {
    static final TimeZone TRIPOLI = TimeZone.getTimeZone("Africa/Tripoli");

    @Test public void balanceArabicWithCurrency() {
        Parser.Reading r = Parser.parse("رصيدك الحالي هو 18.750 د.ل صالح حتى 31/12/2026");
        assertEquals(18.75, r.balance, 1e-9);
        assertEquals("2026-12-31", r.expiry);
        assertNull(r.dataMb);
    }

    @Test public void balanceArabicIndicDigits() {
        Parser.Reading r = Parser.parse("رصيدك ١٨٫٧٥٠ دينار");
        assertEquals(18.75, r.balance, 1e-9);
    }

    @Test public void balanceEnglish() {
        Parser.Reading r = Parser.parse("Your balance is 4.200 LYD. Valid until 2027-01-03");
        assertEquals(4.2, r.balance, 1e-9);
        assertEquals("2027-01-03", r.expiry);
    }

    @Test public void balanceKeywordNoCurrency() {
        Parser.Reading r = Parser.parse("الرصيد: 12.5");
        assertEquals(12.5, r.balance, 1e-9);
    }

    @Test public void dataRemainingIsNotBalance() {
        Parser.Reading r = Parser.parse("الرصيد المتبقي من باقتك 7.4GB صالحة حتى 31/12/2026");
        assertNull(r.balance);
        assertEquals(7.4 * 1024, r.dataMb, 1e-6);
        assertEquals("2026-12-31", r.expiry);
    }

    @Test public void dataOfTotal() {
        Parser.Reading r = Parser.parse("باقة نت بلس: متبقي 7.4 GB من 20 GB، تنتهي في 31-12-2026");
        assertEquals(7.4 * 1024, r.dataMb, 1e-6);
        assertEquals(20 * 1024, r.dataTotalMb, 1e-6);
        assertEquals("2026-12-31", r.expiry);
    }

    @Test public void dataSlashTotal() {
        Parser.Reading r = Parser.parse("Internet: 512/1024 MB left");
        assertEquals(512, r.dataMb, 1e-6);
        assertEquals(1024, r.dataTotalMb, 1e-6);
    }

    @Test public void dataArabicUnits() {
        assertEquals(3 * 1024, Parser.parse("باقي لك 3 قيقا").dataMb, 1e-6);
        assertEquals(850, Parser.parse("المتبقي 850 ميقا").dataMb, 1e-6);
        assertEquals(2.5 * 1024, Parser.parse("المتبقي 2.5 جيجابايت").dataMb, 1e-6);
    }

    @Test public void dataPicksRemainingNotUsed() {
        Parser.Reading r = Parser.parse("استهلكت 12.6 GB والمتبقي 7.4 GB");
        assertEquals(7.4 * 1024, r.dataMb, 1e-6);
    }

    @Test public void minutesAndSms() {
        Parser.Reading r = Parser.parse("المتبقي: 140 دقيقة و 50 رسالة حتى 31/12/2026");
        assertEquals(Long.valueOf(140), r.minutes);
        assertEquals(Long.valueOf(50), r.sms);
        assertEquals("2026-12-31", r.expiry);
    }

    @Test public void everythingInOne() {
        Parser.Reading r = Parser.parse("رصيدك 18.750 د.ل\nالإنترنت: 7.4 GB متبقية\nالدقائق: 140 min\nصالحة حتى 31.12.2026");
        assertEquals(18.75, r.balance, 1e-9);
        assertEquals(7.4 * 1024, r.dataMb, 1e-6);
        assertEquals(Long.valueOf(140), r.minutes);
        assertEquals("2026-12-31", r.expiry);
    }

    @Test public void shortYearAndKeywordDatePicked() {
        Parser.Reading r = Parser.parse("آخر شحن 01/12/26، الباقة تنتهي 05/01/27");
        assertEquals("2027-01-05", r.expiry);
    }

    @Test public void menuDetected() {
        Parser.Reading r = Parser.parse("1. باقات الإنترنت\n2. الرصيد\n3. خدمات أخرى\n0. خروج");
        assertTrue(r.menu);
        assertFalse(r.error);
    }

    @Test public void errorDetected() {
        Parser.Reading r = Parser.parse("UNKNOWN APPLICATION");
        assertTrue(r.error);
        assertTrue(r.empty());
    }

    @Test public void phoneNumberIsNotBalance() {
        Parser.Reading r = Parser.parse("الرقم 0916595174 رصيده 3.5 د.ل");
        assertEquals(3.5, r.balance, 1e-9);
    }

    @Test public void rechargeReplyPicksNewBalanceNotCardValue() {
        assertEquals(38.75, Parser.parse("تم شحن رصيدك بقيمة 20 د.ل بنجاح. رصيدك الآن 38.750 د.ل").balance, 1e-9);
        assertEquals(12.5, Parser.parse("تم خصم 2.5 د.ل، رصيدك 12.5 د.ل").balance, 1e-9);
        assertEquals(41.0, Parser.parse("تم شحن 10 LYD. Your balance is 41 LYD").balance, 1e-9);
    }

    @Test public void thousandsSeparator() {
        assertEquals(1250.5, Parser.parse("Balance 1,250.500 LYD").balance, 1e-9);
    }

    @Test public void mergeKeepsOldValues() {
        Parser.Reading a = Parser.parse("رصيدك 10 د.ل");
        a.merge(Parser.parse("المتبقي 2 GB"));
        assertEquals(10, a.balance, 1e-9);
        assertEquals(2048, a.dataMb, 1e-6);
    }

    @Test public void rechargeResult() {
        assertEquals(Boolean.TRUE, Parser.rechargeOk("تم شحن رصيدك بقيمة 20 د.ل بنجاح"));
        assertEquals(Boolean.TRUE, Parser.rechargeOk("Recharge successful"));
        assertEquals(Boolean.FALSE, Parser.rechargeOk("الرقم السري غير صحيح"));
        assertEquals(Boolean.FALSE, Parser.rechargeOk("هذا الكرت مستخدم مسبقا"));
        assertNull(Parser.rechargeOk("مرحبا"));
    }

    // ------------------------------------------------------------- الأكواد

    @Test public void defaultsAreValid() {
        for (int op = 0; op < 2; op++)
            for (int k = 0; k < 4; k++) assertTrue(op + "/" + k, Codes.valid(Codes.def(op, k), k));
        // من مواقع الشركتين الرسمية
        assertEquals("120V", Codes.def(Codes.LIBYANA, Codes.RECH));
        assertTrue(Codes.isCall(Codes.def(Codes.LIBYANA, Codes.RECH)));
        assertEquals("*112*V#", Codes.def(Codes.MADAR, Codes.RECH));
        assertFalse(Codes.isCall(Codes.def(Codes.MADAR, Codes.RECH)));
        assertEquals("*111#", Codes.def(Codes.MADAR, Codes.BAL));
        assertEquals("*000#", Codes.def(Codes.MADAR, Codes.DATA));
        assertEquals("", Codes.menuFallback(Codes.MADAR, Codes.DATA));
        // *000*0# يفتح قائمة شراء في جوال حقيقي (24 ديسمبر): ما ينطلبش، وخيار *000# ما يتسلسلش
        assertTrue(Codes.forbidden("*000*0#"));
        assertTrue(Codes.neverChain("*000#"));
        assertFalse(Codes.neverChain("*121#"));
        assertEquals("*140#", Codes.menuFallback(Codes.MADAR, Codes.BAL));
        assertEquals("*121#", Codes.def(Codes.LIBYANA, Codes.BAL));
        assertEquals("*222#", Codes.def(Codes.LIBYANA, Codes.DATA));
        assertEquals("*131#", Codes.def(Codes.LIBYANA, Codes.MIN));
        assertEquals("1209876543210123", Codes.build("120V", "9876543210123"));
    }

    @Test public void codeValidation() {
        assertTrue(Codes.valid("*111#", Codes.BAL));
        assertTrue(Codes.valid("", Codes.DATA));
        assertFalse(Codes.valid("", Codes.RECH));
        assertFalse(Codes.valid("111", Codes.BAL));
        assertFalse(Codes.valid("*1V1#", Codes.BAL));
        assertFalse(Codes.valid("*112#", Codes.RECH));
        assertFalse(Codes.valid("*112*V*V#", Codes.RECH));
        assertTrue(Codes.valid("120V", Codes.RECH));
        assertFalse("رقم مكالمة بس للشحن", Codes.valid("120V", Codes.BAL));
        assertFalse(Codes.valid("120", Codes.RECH));
        assertEquals("*112*V#", Codes.clean(" *١١٢*x# "));
    }

    @Test public void buildRecharge() {
        assertEquals("*112*1234567890123#", Codes.build("*112*V#", "1234567890123"));
        assertTrue(Codes.validCard("1234567890123"));
        assertFalse(Codes.validCard("12345"));
        assertFalse(Codes.validCard("12345678901a3"));
    }

    @Test public void cardFromCameraText() {
        assertEquals("1234567890123", Codes.cardFromText("ليبيانا\nالرقم السري\n1234 5678 90123\nالقيمة 10"));
        assertEquals("4719036618254", Codes.cardFromText("SERIAL 0098\n4719-0366-1825-4"));
        assertEquals("1234567890123", Codes.cardFromText("١٢٣٤٥٦٧٨٩٠١٢٣"));
        assertEquals("1000567890123", Codes.cardFromText("1OOO 5678 9O123"));
        assertNull(Codes.cardFromText("no digits here 12"));
    }

    @Test public void operatorDetection() {
        assertEquals(Codes.LIBYANA, Codes.operatorOf("606", "00", ""));
        assertEquals(Codes.MADAR, Codes.operatorOf("606", "01", ""));
        assertEquals(Codes.MADAR, Codes.operatorOf("", "", "ALMADAR"));
        assertEquals(Codes.LIBYANA, Codes.operatorOf(null, null, "Libyana eSIM"));
        assertEquals(-1, Codes.operatorOf("605", "02", "Orange"));
        assertEquals(Codes.MADAR, Codes.operatorOfNumber("0916595174"));
        assertEquals(Codes.LIBYANA, Codes.operatorOfNumber("+218 92 000 0001"));
    }

    // ------------------------------------------------------------- الصرف والتنبيهات

    static long day(int d, int h) {
        java.util.Calendar c = java.util.Calendar.getInstance(TRIPOLI);
        c.clear();
        c.set(2026, 11, d, h, 0);
        return c.getTimeInMillis();
    }

    @Test public void dailyUsageIgnoresTopUps() {
        List<Usage.Sample> s = new ArrayList<>();
        s.add(new Usage.Sample(day(20, 9), 10000));
        s.add(new Usage.Sample(day(20, 21), 9000));   // 20: 1000
        s.add(new Usage.Sample(day(21, 10), 8500));   // 21: 500
        s.add(new Usage.Sample(day(21, 12), 20000));  // شحن باقة: ما ينحسبش
        s.add(new Usage.Sample(day(22, 9), 19000));   // 22: 1000
        double[] d = Usage.daily(s, day(22, 22), 7, TRIPOLI);
        assertEquals(1000, d[6], 1e-6);
        assertEquals(500, d[5], 1e-6);
        assertEquals(1000, d[4], 1e-6);
        assertEquals(0, d[3], 1e-6);
        assertEquals(2500.0 / 3, Usage.average(s, day(22, 22), 7, TRIPOLI), 1e-6);
        assertEquals(19000 / (2500.0 / 3), Usage.daysLeft(19000, 2500.0 / 3), 1e-6);
        assertNull(Usage.daysLeft(100, 0));
    }

    @Test public void addSampleDedupes() {
        List<Usage.Sample> s = Usage.add(new ArrayList<>(), new Usage.Sample(1000, 50));
        s = Usage.add(s, new Usage.Sample(2000, 50));
        assertEquals(1, s.size());
        s = Usage.add(s, new Usage.Sample(3000, 40));
        assertEquals(2, s.size());
    }

    @Test public void alertsFire() {
        Parser.Reading r = Parser.parse("رصيدك 3.200 د.ل، المتبقي 900 MB، 12 دقيقة، صالحة حتى 23/12/2026");
        List<Alerts.Alert> a = Alerts.check("المدار · 091", r, new Alerts.Limits(), 1200, day(22, 10), TRIPOLI);
        assertEquals(4, a.size());
        assertEquals("bal", a.get(0).key);
        assertTrue(a.get(1).body.contains("لن تكفي يومًا"));
        assertTrue(a.get(2).title.contains("غدًا"));
        assertEquals("min", a.get(3).key);
        assertTrue(a.get(2).body.contains("23 ديسمبر"));
    }

    @Test public void alertsQuietWhenFine() {
        Parser.Reading r = Parser.parse("رصيدك 18.750 د.ل، المتبقي 7.4 GB، صالحة حتى 31/12/2026");
        assertTrue(Alerts.check("x", r, new Alerts.Limits(), 1000, day(22, 10), TRIPOLI).isEmpty());
        assertEquals(Long.valueOf(9), Alerts.daysTo("2026-12-31", day(22, 10), TRIPOLI));
    }

    // ------------------------------------------------------------- القوائم

    @Test public void menuOptionsParsed() {
        java.util.List<Menu.Opt> o = Menu.options("1. شحن الرصيد\n2- تحويل رصيد\n٣) استعلام عن الرصيد\n4: سلفني");
        assertEquals(4, o.size());
        assertEquals(3, o.get(2).n);
        assertEquals("استعلام عن الرصيد", o.get(2).label);
    }

    @Test public void menuPicksInquiryNeverMoney() {
        java.util.List<Menu.Opt> o = Menu.options("1. شحن الرصيد\n2. تحويل رصيد\n3. استعلام عن الرصيد\n4. سلفني");
        assertEquals(3, Menu.pick(o, Codes.BAL));
        assertEquals(0, Menu.pick(Menu.options(MADAR_000), Codes.DATA));
        assertEquals(-1, Menu.pick(Menu.options("1. شحن\n2. تحويل رصيد\n3. سلفني\n4. اشتراك باقة"), Codes.BAL));
        assertEquals(-1, Menu.pick(Menu.options("1. تفعيل خدمة الرصيد\n2. تمديد الصلاحية"), Codes.BAL));
        // قائمة فيها «استعلام» كمدخل لقائمة ثانية
        assertEquals(2, Menu.pick(Menu.options("1. الباقات\n2. الاستعلامات\n3. شحن"), Codes.BAL));
        for (String bad : new String[]{"شحن الرصيد", "تحويل رصيد", "سلفني", "رصيد في وقته", "اشتراك نت", "عبي لغيرك", "تمديد الصلاحية", "نت في وقته", "ترقية 4G", "نت لغيرك"})
            assertTrue(bad, Menu.blocked(bad));
        assertFalse(Menu.blocked("استعلام عن الرصيد"));
        assertFalse(Menu.blocked("الحصة الحالية"));
    }

    /** قائمة *000# كما تطلع في نافذة المدار (24 ديسمبر 2026): «الحصة الحالية» هي الخيار 0. */
    static final String MADAR_000 = "1:باقات\n2:بجوك\n3:نت لغيرك\n4:ترقية 4G\n5:نت في وقته\n6:الإعدادات\n0:الحصة الحالية";

    @Test public void optionZeroIsAnOptionLikeAnyOther() {
        java.util.List<Menu.Opt> o = Menu.options(MADAR_000);
        assertEquals(7, o.size());
        assertEquals(0, o.get(6).n);
        assertTrue("قائمة، و«4G» مش حصة", Parser.parse(MADAR_000).menu);
        assertNull(Parser.parse(MADAR_000).dataMb);
        assertEquals(0, Menu.pick(o, Codes.DATA));
        assertEquals("الحصة الحالية", Menu.best(o, Codes.DATA).label);
        assertEquals(-1, Menu.pick(o, Codes.BAL));
        assertEquals(-1, Menu.pick(o, Codes.MIN));
        assertEquals(0, Menu.pick(Menu.options(MADAR_000.replace("0:", "٠:")), Codes.DATA));
        assertEquals("0", Ussd.num("0|الحصة الحالية"));
        assertEquals("*000*0#", Menu.chain("*000#", 0));
        assertEquals("*000*0#", Ussd.chained("*000#", java.util.Collections.singletonList("0|الحصة الحالية")));
        // بلا خيار الحصة: ولا واحد من الباقي ينختار، و«0» لما يكون رجوع ما ينختارش
        assertNull(Menu.best(Menu.options(MADAR_000.replace("\n0:الحصة الحالية", "")), Codes.DATA));
        assertNull(Menu.best(Menu.options(MADAR_000.replace("0:الحصة الحالية", "0:رجوع")), Codes.DATA));
        for (int i = 0; i < 6; i++) assertEquals(o.get(i).label, 0, Menu.score(o.get(i).label, Codes.DATA));
        assertTrue("ترقية ما تنختارش حتى لو فيها كلمة حصة", Menu.blocked("ترقية الحصة الحالية"));
    }

    @Test public void packageScanSkipsBackAndLanguage() {
        java.util.List<Menu.Opt> o = Menu.inquiries("للاستفسار عن:\n1.نت للكل\n2.نت بلس\n9.اللغة\n0.رجوع");
        assertEquals("1 نت للكل، 2 نت بلس", Menu.labels(o));
        assertEquals("0 نت للكل، 1 نت بلس", Menu.labels(Menu.inquiries("للاستفسار عن:\n0.نت للكل\n1.نت بلس")));
    }

    @Test public void menuChain() {
        assertEquals("*121*3#", Menu.chain("*121#", 3));
        assertEquals("*140*4*2#", Menu.chain("*140*4#", 2));
        assertNull(Menu.chain("120V", 1));
    }

    @Test public void noPlanReplyIsAnAnswer() {
        for (String ok : new String[]{"عذرا, ليس لديك اشتراك انترنت", "عذراً، ليس لديك اشتراك إنترنت.", "عذرا ليس لديك اي اشتراك في الانترنت",
                "لا يوجد لديك اشتراك في باقة إنترنت", "لايوجد اشتراك", "أنت غير مشترك في أي باقة", "ليس لديك باقة سارية", "ليـس لديكم حصّة",
                "Sorry, you don't have an active internet subscription", "You are not subscribed to any bundle", "No active data plan"})
            assertTrue(ok, Services.noNet(ok));
        for (String no : new String[]{"", null, "خطأ في الاتصال أو رمز MMI غير صالح.", "لا يوجد اتصال بالإنترنت", "ليس لديك رصيد كاف للاشتراك في الباقة",
                "حصتك الحالية: متبقي 5 GB من 20 GB", "ليس لديك باقة ليلية. باقة نت: متبقي 3 GB", "تم الاشتراك في الباقة", "الخدمة غير متاحة حاليا, حاول لاحقا",
                "1:الباقات الاساسية\n2:باقات 5G"})
            assertFalse(String.valueOf(no), Services.noNet(no));
    }

    @Test public void lineValidityAlertSaysLineWhenNoPlan() {
        Parser.Reading r = new Parser.Reading();
        java.util.TimeZone tz = java.util.TimeZone.getTimeZone("UTC");
        r.expiry = "2026-12-25";
        long now = java.time.Instant.parse("2026-12-24T10:00:00Z").toEpochMilli();
        java.util.List<Alerts.Alert> a = Alerts.check("المدار", r, new Alerts.Limits(), 0, now, tz, true);
        assertEquals(1, a.size());
        assertTrue(a.get(0).title, a.get(0).title.contains("صلاحية الخط") && !a.get(0).title.contains("الباقة"));
        assertTrue(Alerts.check("المدار", r, new Alerts.Limits(), 0, now, tz).get(0).title.contains("الباقة"));
        String far = java.time.LocalDate.now().plusDays(400).toString();
        assertTrue(Alerts.dayMonthFar(far, System.currentTimeMillis()).endsWith(far.substring(0, 4)));
        String near = java.time.LocalDate.now().plusDays(20).toString();
        assertFalse(Alerts.dayMonthFar(near, System.currentTimeMillis()).matches(".*\\d{4}$"));
    }
}
