package ly.emad.roam.rased;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** خدمات ليبيانا والمدار: القوائم، التأكيد قبل أي حاجة فيها فلوس، والخانات. */
public class ServicesTest {

    static final String HIS_MENU = "للاستفسار عن:\n1.نت للكل\n2.نت للصبح\n3.نت للكل اكسترا\n4.لامحدودة";
    static final String SUB_MENU = "اختر الباقة المطلوبة\n1. نت للكل\n2. لامحدودة\n3. طلاب بلس";
    static final String OFFER = "باقة 10GB بسعر 10 د.ل لمدة 30 يوم\n1.تأكيد\n2.إلغاء";

    @Test public void hisPackageMenuIsInquiryOnly() {
        assertTrue(Services.inquiryMenu(HIS_MENU));
        assertEquals(4, Menu.options(HIS_MENU).size());
        assertFalse(Services.inquiryMenu(SUB_MENU));
        assertFalse(Services.inquiryMenu(OFFER));
        assertFalse(Services.inquiryMenu("للاستفسار عن:\n1.الرصيد\n2.شحن الرصيد"));
    }

    @Test public void confirmBeforeAnythingWithMoney() {
        Services.Svc bal = Services.byCode(Codes.LIBYANA, "*222#");
        Services.Svc sub = Services.byCode(Codes.LIBYANA, "*555#");
        assertNotNull(bal); assertNotNull(sub);
        assertFalse("استعلام: أول كود بلا تأكيد", Services.needsConfirm(bal, true, null, null));
        assertFalse("خيار في قائمة استعلام", Services.needsConfirm(bal, false, "نت للكل", HIS_MENU));
        assertTrue("اشتراك: تأكيد قبل أول كود", Services.needsConfirm(sub, true, null, null));
        assertTrue("اشتراك: تأكيد قبل كل خيار", Services.needsConfirm(sub, false, "نت للكل", SUB_MENU));
        assertTrue("كود مش معروف", Services.needsConfirm(null, true, null, null));
        assertTrue("خيار فيه شحن داخل استعلام", Services.needsConfirm(bal, false, "شحن الرصيد", "1.الرصيد\n2.شحن الرصيد"));
        assertTrue("رد فيه سعر وتأكيد", Services.needsConfirm(bal, false, "تأكيد", OFFER));
    }

    @Test public void transferAmountGoesInDirhams() {
        Services.Svc tr = null;
        for (Services.Svc s : Services.of(Codes.LIBYANA, Services.G_BAL)) if (s.name.equals("تحويل رصيد")) tr = s;
        assertNotNull(tr);
        assertEquals(List.of("NUMBER", "AMOUNT_DH"), tr.fields());
        assertNull(Services.check("NUMBER", "092 123 4567"));
        assertNull(Services.check("NUMBER", "+218921234567"));
        assertNotNull(Services.check("NUMBER", "12345"));
        assertNull(Services.check("AMOUNT_DH", "5"));
        assertNotNull(Services.check("AMOUNT_DH", "70"));
        assertNotNull(Services.check("AMOUNT_DH", "0"));
        Map<String, String> v = new LinkedHashMap<>();
        v.put("NUMBER", "+218 92 1234567");
        v.put("AMOUNT_DH", "٥");
        assertEquals("*122*0921234567*5000#", Services.fill(tr.code, v));
        Map<String, String> p = new LinkedHashMap<>();
        p.put("PRICE", "20");
        assertEquals("*777*20#", Services.fill("*777*PRICE#", p));
    }

    @Test public void typedCodes() {
        assertTrue(Services.validTyped("*555#"));
        assertTrue(Services.validTyped("*222*1#"));
        assertTrue(Services.validTyped("##21#"));
        assertTrue(Services.validTyped("*#43#"));
        assertFalse(Services.validTyped("0921234567"));
        assertFalse(Services.validTyped("*555"));
        assertFalse(Services.validTyped("*ab#"));
    }

    @Test public void packageReplies() {
        assertTrue(Services.notSubscribed("عذرا، لا يوجد لديك اشتراك في هذه الباقة"));
        assertTrue(Services.notSubscribed("أنت غير مشترك"));
        assertFalse(Services.notSubscribed("المتبقي من باقتك 1.1GB صالحة حتى 28/12/2026"));
        assertTrue(Services.unlimited("لامحدودة", "باقتك فعالة حتى 03/01/2027"));
        assertEquals(1.1 * 1024, Parser.parse("المتبقي من باقتك 1.1GB صالحة حتى 28/12/2026").dataMb, 1e-6);
    }

    @Test public void catalogIsSafeAndComplete() {
        Set<String> seen = new HashSet<>();
        for (int op = 0; op < 2; op++) {
            int inq = 0, money = 0;
            for (Services.Svc s : Services.of(op, -1)) {
                assertTrue(s.name + " مكرر", seen.add(s.key()));
                if (s.money()) money++; else inq++;
                // أي اسم فيه كلمة فلوس لازم يكون فيه تأكيد
                if (Menu.blocked(s.name) && !s.code.startsWith("*#") && s.form != Services.CALL) assertTrue(s.name, Services.needsConfirm(s, true, null, null));
                if (s.form == Services.USSD) assertTrue(s.code, s.code.matches("[*#]{1,2}[0-9*#A-Z_]*#"));
                if (s.form == Services.SMS) assertFalse(s.smsTo.isEmpty());
            }
            assertTrue(inq >= 6);
            assertTrue(money >= 10);
            for (int g = 0; g < Services.GROUPS.length; g++) assertFalse(Services.of(op, g).isEmpty());
        }
        assertTrue(Services.byCode(Codes.MADAR, "*000#").money());
        assertFalse(Services.byCode(Codes.MADAR, "*111#").money());
        // *000*0# يفتح قائمة شراء الباقات في جوال حقيقي: ما عادش عندنا كاستعلام
        assertNull(Services.byCode(Codes.MADAR, "*000*0#"));
        for (String[] r : Codes.ALL[Codes.MADAR]) assertFalse(r[0].equals("*000*0#"));
        // من المواقع الرسمية: *626# انشالت صفحته
        assertNull(Services.byCode(Codes.LIBYANA, "*626#"));
        assertNull(Services.byCode(Codes.LIBYANA, "*020#"));
        int smsL = 0;
        for (Services.Svc s : Services.of(Codes.LIBYANA, Services.G_SMS)) { assertEquals(Services.SMS, s.form); assertTrue(s.money()); smsL++; }
        assertTrue(smsL >= 50);
        // أي حاجة تغيّر ولا توصل لحد ثاني فيها تأكيد حتى لو مجانية
        assertTrue(Services.byCode(Codes.LIBYANA, "*135*NUMBER#").money());
        assertEquals("تغيير", Services.byCode(Codes.LIBYANA, "##21#").badge());
    }

    /** أكواد فيديو 25 ديسمبر: كل واحد باسمه الرسمي، واللي ما لقيناهش في موقع ليبيانا معلّم وما يمشيش بلا تأكيد. */
    @Test public void videoCodesAddedAndUnsureAsks() {
        int L = Codes.LIBYANA;
        Services.Svc me = Services.byCode(L, "*121*1*1#");
        assertEquals("رقمك ورصيدك", me.name);
        assertEquals("غير مؤكد", me.badge());
        assertEquals(Services.G_INQ, me.group);
        assertTrue("أول كود", Services.needsConfirm(me, true, null, null));
        assertTrue("وكل خيار بعده", Services.needsConfirm(me, false, "الرصيد", "1.الرصيد\n2.اللغة"));
        for (String c : new String[]{"*121*3*3*1#", "*121*3*3*2#"}) {
            Services.Svc s = Services.byCode(L, c);
            assertEquals(c, "مدفوع", s.badge());
            assertEquals(c, "0.050 د.ل", Services.priceIn(s.note));
            assertTrue(c, Services.needsConfirm(s, true, null, null));
        }
        // موقع ليبيانا: 2 هو «أنا متاح الآن»، مش إلغاء التنبيه
        assertEquals("أنا متاح الآن", Services.byCode(L, "*121*3*3*2#").name);
        Services.Svc g4 = null;
        List<Services.Svc> unsure = new ArrayList<>();
        for (Services.Svc s : Services.of(L, -1)) { if ("130".equals(s.smsTo)) g4 = s; if (s.unsure) unsure.add(s); }
        assertEquals("4", g4.smsBody);
        assertEquals("غير مؤكد", g4.badge());
        assertNull("ما نخترعوش سعر", Services.priceIn(g4.note));
        assertNull("ما نخترعوش سعر", Services.priceIn(me.note));
        assertEquals("الاثنين بس", 2, unsure.size());
        for (Services.Svc s : Services.of(Codes.MADAR, -1)) assertFalse(s.name, s.unsure);
        // ما يدخلوش في «فحص الأكواد» ولا في أي طلب تلقائي
        for (String[] r : Codes.ALL[L]) assertFalse(r[0], r[0].startsWith("*121*1*1") || r[0].startsWith("*121*3*3"));
        // الاستعلامات المعروفة تقعد بلا تأكيد
        for (String c : new String[]{"*121#", "*222#", "*222*4#", "*131#"}) assertFalse(c, Services.needsConfirm(Services.byCode(L, c), true, null, null));
        assertNull(Services.byCode(Codes.MADAR, "*121*1*1#"));
    }

    @Test public void realMenusPickInquiryOnly() {
        // قائمة *121# من شاشة جوال عماد: الرصيد هو 1
        String l121 = "1.الرصيد والصلاحية\n2.الإنترنت\n3.خدمات اخرى\n4.اللغة";
        assertEquals(1, Menu.pick(Menu.options(l121), Codes.BAL));
        // المدار *140# (موقع المدار: 4 الرصيد ثم 2 قيمة الرصيد، و1 تحويل الرصيد ما ينختارش)
        String m140 = "1.كلمني\n2.حولي\n4.الرصيد\n7.اللغة";
        assertEquals(4, Menu.pick(Menu.options(m140), Codes.BAL));
        String m1404 = "1.تحويل الرصيد\n2.قيمة الرصيد\n4.عبي لغيرك";
        assertEquals(2, Menu.pick(Menu.options(m1404), Codes.BAL));
        // المدار *000# من نافذته الحقيقية: «الحصة الحالية» هي 0، والباقي ما ينختارش
        assertEquals(0, Menu.pick(Menu.options(LogicTest.MADAR_000), Codes.DATA));
        assertEquals(-1, Menu.pick(Menu.options("1. الباقات\n2. نت لغيرك\n3. ترقية 5G"), Codes.DATA));
        assertEquals("*121*1#", Ussd_chained("*121#", "1"));
        // ليبيانا *131# من جوال عماد: «استفسار» ينختار، و«اللغة» لا
        String l131 = "1.استفسار\n2.اللغة";
        assertEquals(1, Menu.pick(Menu.options(l131), Codes.MIN));
        assertEquals(1, Menu.pick(Menu.options(l131), Codes.DATA));
        assertEquals(-1, Menu.pick(Menu.options("1.اللغة\n2.رجوع\n3.القائمة الرئيسية"), Codes.BAL));
        // كلمات النت متاع المدار المحتملة
        assertEquals(2, Menu.pick(Menu.options("1.الباقات\n2.حصتك\n3.بجوك"), Codes.DATA));
        assertEquals(3, Menu.pick(Menu.options("1.الباقات\n2.بجوك\n3.رصيد الإنترنت"), Codes.DATA));
        assertEquals(2, Menu.pick(Menu.options("1.الباقات\n2.استفسار\n3.اللغة"), Codes.DATA));
        // فيه فلوس ما ينختارش حتى لو فيه كلمة استفسار
        assertEquals(-1, Menu.pick(Menu.options("1.اشتراك واستفسار\n2.اللغة"), Codes.DATA));
    }

    private static String Ussd_chained(String root, String n) { return Menu.chain(root, Integer.parseInt(n)); }

    @Test public void priceAsTheCompanySaidIt() {
        assertEquals("10 د.ل", Services.priceIn(OFFER));
        assertNull(Services.priceIn("اختر الباقة"));
    }
}
