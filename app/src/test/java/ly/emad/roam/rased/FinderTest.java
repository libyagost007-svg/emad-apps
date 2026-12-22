package ly.emad.roam.rased;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** كاشف الأكواد: يلقط ويصنّف من غير ما يطلب أي كود. */
public class FinderTest {

    static Finder.Found get(List<Finder.Found> fs, String code) {
        for (Finder.Found f : fs) if (f.code.equals(code)) return f;
        return null;
    }

    @Test public void foreignBalanceReplies() {
        assertEquals(12.5, Parser.parse("Votre solde est 12.500 DT").balance, 1e-9);
        assertEquals(45.2, Parser.parse("رصيدك الحالي 45.20 جنيه").balance, 1e-9);
        assertEquals(3.75, Parser.parse("Your balance is JOD 3.750").balance, 1e-9);
        assertEquals(7.0, Parser.parse("رصيدك 7 د.ت").balance, 1e-9);
    }

    @Test public void countryFromMcc() {
        assertEquals("تونس", Finder.countryAr("605"));
        assertEquals("مصر", Finder.countryAr("602"));
        assertEquals("الأردن", Finder.countryAr("416"));
        assertEquals("رمز الدولة 999", Finder.countryAr("999"));
    }

    @Test public void normalizeReversedAndPin() {
        assertEquals("*121*1*6#", Finder.normalize("#6*1*121*"));
        assertEquals("*100#", Finder.normalize("#100*"));
        assertEquals("*100#", Finder.normalize("*100#"));
        assertEquals("*121#", Finder.normalize("*١٢١#"));
        assertEquals("*101*PIN#", Finder.normalize("*101*رقم الكرت#"));
        assertNull(Finder.normalize("12345"));
        assertEquals("*858*V#", Finder.pinToV("*858*رقم الكرت#"));
        assertEquals("*101*V#", Finder.pinToV("*101*PIN#"));
        assertTrue(Finder.hasPinSlot("*858*PIN#"));
        assertFalse(Finder.hasPinSlot("*100#"));
    }

    @Test public void moneyWordsWinOverInquiry() {
        assertEquals(Finder.INQ, Finder.classify("معرفة الرصيد"));
        assertEquals(Finder.INQ, Finder.classify("Consulter votre solde"));
        assertEquals(Finder.INQ, Finder.classify("Check your balance"));
        assertEquals(Finder.MONEY, Finder.classify("شحن الرصيد"));
        assertEquals(Finder.MONEY, Finder.classify("Recharger votre solde"));
        assertEquals(Finder.MONEY, Finder.classify("اشتراك باقة الإنترنت"));
        assertEquals(Finder.MONEY, Finder.classify("Transfert de crédit"));
        assertEquals(Finder.MONEY, Finder.classify("سلفني رصيد"));
        assertEquals(Finder.UNKNOWN, Finder.classify("خدمة كلمني"));
    }

    static final String PAGE = "<html><head><script>var x='*999#';</script><style>.a{}</style></head><body>"
            + "<h2>أكواد مفيدة</h2><ul>"
            + "<li>معرفة الرصيد: <b>*100#</b></li>"
            + "<li>الاستعلام عن الإنترنت المتبقي &#42;100&#42;1&#35;</li>"
            + "<li>شحن الرصيد *101*رقم الكرت#</li>"
            + "<li>اشتراك باقة الشهر *155*3#</li>"
            + "<li>Consulter votre solde : #123*</li>"
            + "<li>خدمة كلمني *170#</li>"
            + "</ul><p>اتصل 1234</p>"
            + "<a href=\"/ar/services/ussd\">الأكواد</a> <a href=\"https://other.com/codes\">x</a>"
            + "<a href=\"/ar/about\">من نحن</a> <a href=\"/promo.pdf\">الرصيد</a>"
            + "</body></html>";

    @Test public void extractsCodesWithTheirWords() {
        List<Finder.Found> fs = Finder.extract(Finder.text(PAGE), "https://op.tn/");
        assertNull("كود داخل سكربت ما ينحسبش", get(fs, "*999#"));
        Finder.Found bal = get(fs, "*100#");
        assertNotNull(bal);
        assertEquals(Finder.INQ, bal.kind);
        assertTrue(bal.label.contains("الرصيد"));
        assertEquals(Codes.DATA, Finder.buttonKind(get(fs, "*100*1#")));
        Finder.Found rech = get(fs, "*101*PIN#");
        assertNotNull(rech);
        assertEquals(Finder.MONEY, rech.kind);
        assertEquals(Codes.RECH, Finder.buttonKind(rech));
        assertEquals(Finder.MONEY, get(fs, "*155*3#").kind);
        assertEquals(-1, Finder.buttonKind(get(fs, "*155*3#")));
        assertEquals(Finder.INQ, get(fs, "*123#").kind);
        assertEquals(Finder.UNKNOWN, get(fs, "*170#").kind);
        // ولا كود فلوس ولا مش واضح يتعلّم من نفسه
        for (Finder.Found f : fs) assertEquals(f.code, Finder.INQ.equals(f.kind), f.picked);
    }

    @Test public void followsOnlySameSiteCodeLinks() {
        List<String> ls = Finder.links(PAGE, "https://www.op.tn/ar/", 5);
        assertEquals(1, ls.size());
        assertEquals("https://www.op.tn/ar/services/ussd", ls.get(0));
    }

    static final String SEARCH = "{\"search\":[{\"id\":\"Q1\"},{\"id\":\"Q2\"}]}";
    static final String ENTS = "{\"entities\":{"
            + "\"Q1\":{\"labels\":{\"en\":{\"value\":\"Ooredoo\"}},\"claims\":{\"P856\":[{\"mainsnak\":{\"datavalue\":{\"value\":\"https://www.ooredoo.com/\"}}}]}},"
            + "\"Q2\":{\"labels\":{\"en\":{\"value\":\"Ooredoo Tunisia\"}},\"claims\":{\"P856\":[{\"mainsnak\":{\"datavalue\":{\"value\":\"https://www.ooredoo.tn/\"}}}]}}"
            + "}}";

    @Test public void wikidataPicksTheCountrySite() {
        assertEquals(2, Finder.wikidataIds(SEARCH).size());
        assertEquals("https://www.ooredoo.tn/", Finder.pickSite(ENTS, "Ooredoo", "605"));
        assertNull(Finder.pickSite("{\"entities\":{\"Q1\":{\"claims\":{}}}}", "x", "605"));
    }

    static final String FILE = "{\"version\":1,\"operators\":{\"602-02\":{\"name\":\"Vodafone\",\"site\":\"https://web.vodafone.com.eg/\","
            + "\"codes\":[{\"code\":\"*868*1#\",\"label\":\"الرصيد\",\"kind\":\"inq\"},{\"code\":\"*858*V#\",\"label\":\"شحن\",\"kind\":\"money\"}]}}}";

    @Test public void codesFileByCompany() {
        List<Finder.Found> fs = Finder.fromCodesFile(FILE, "602-02");
        assertEquals(2, fs.size());
        assertEquals(Finder.INQ, fs.get(0).kind);
        assertEquals(Finder.MONEY, fs.get(1).kind);
        assertEquals("https://web.vodafone.com.eg/", Finder.siteFromCodesFile(FILE, "602-02"));
        assertTrue(Finder.fromCodesFile(FILE, "605-03").isEmpty());
        assertTrue(Finder.fromCodesFile("not json", "602-02").isEmpty());
    }

    @Test public void runFindsSiteByItselfAndReadsPages() {
        Map<String, String> f = new HashMap<>();
        f.put(Net.CODES_URL, "{\"version\":1,\"operators\":{}}");
        f.put("https://www.wikidata.org/w/api.php?action=wbsearchentities", SEARCH);
        f.put("https://www.wikidata.org/w/api.php?action=wbgetentities", ENTS);
        f.put("https://www.ooredoo.tn/ar/services/ussd", "<p>رصيد الإنترنت *100*2#</p>");
        f.put("https://www.ooredoo.tn/", PAGE.replace("https://other.com", "https://x.com"));
        Net.fake = f;
        Net.fetched.clear();
        try {
            FinderRun.Result r = FinderRun.run("605-03", "Ooredoo", "605", "", w -> { });
            assertEquals("https://www.ooredoo.tn/", r.site);
            assertEquals("wikidata", r.siteFrom);
            assertEquals(2, r.pages);
            assertNotNull(get(r.found, "*100#"));
            assertNotNull(get(r.found, "*100*2#"));
            assertEquals(Finder.INQ, r.found.get(0).kind);
            assertEquals(Finder.MONEY, r.found.get(r.found.size() - 1).kind);
            assertNull(r.error);
            for (String u : Net.fetched) assertFalse(u, u.contains("other.com") || u.contains("x.com"));
        } finally { Net.fake = null; }
    }

    @Test public void runWithNoInternetSaysSo() {
        Net.fake = new HashMap<>();
        try {
            FinderRun.Result r = FinderRun.run("605-03", "Ooredoo", "605", "", w -> { });
            assertNull(r.site);
            assertTrue(r.found.isEmpty());
            assertTrue(r.error, r.error.contains("Ooredoo"));
            // من الملف المحفوظ قبل: يخدم بلا نت
            FinderRun.Result r2 = FinderRun.run("602-02", "Vodafone", "602", FILE, w -> { });
            assertEquals(2, r2.found.size());
            assertTrue(r2.fromFile);
        } finally { Net.fake = null; }
    }
}
