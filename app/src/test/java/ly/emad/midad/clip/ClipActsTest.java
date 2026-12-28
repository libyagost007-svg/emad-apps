package ly.emad.midad.clip;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/** 3.1.21: which copied texts get call, WhatsApp, code and open buttons. Every number and address here is invented. */
public class ClipActsTest {
    static List<String> dials(String t) { List<String> l = new ArrayList<>(); for (ClipActs.Phone p : ClipActs.find(t).phones) l.add((p.weak ? "?" : "") + p.dial); return l; }
    static List<String> urls(String t) { List<String> l = new ArrayList<>(); for (ClipActs.Link p : ClipActs.find(t).links) l.add(p.url); return l; }
    static ClipActs.Phone one(String t) { List<ClipActs.Phone> l = ClipActs.find(t).phones; assertEquals(t + " " + dials(t), 1, l.size()); return l.get(0); }

    @Test public void libyanNumbersHoweverWritten() {
        for (String t : new String[]{"0915550123", "091 555 0123", "091-5550123", "(091) 555-0123", "٠٩١٥٥٥٠١٢٣", "رقمي 0915550123 كلمني", "رقميا0915550123كلمني",
                "الهاتف: 0915550123.", "\u200e0915550123"}) {
            ClipActs.Phone p = one(t);
            assertEquals(t, "0915550123", p.dial);
            assertEquals(t, "218915550123", p.full);
            assertTrue(t, p.chat && !p.hadCode && !p.weak && p.sure());
        }
        for (String t : new String[]{"+218915550123", "00218915550123", "+218 91 555 0123", "+218-91-5550123", "218915550123", "+218 0915550123", "‪+218 91-5550123‬", "٠٠٢١٨٩١٥٥٥٠١٢٣"}) {
            ClipActs.Phone p = one(t);
            assertEquals(t, "+218915550123", p.dial);
            assertEquals(t, "0915550123", p.local);
            assertTrue(t, p.hadCode && p.chat);
        }
    }

    @Test public void twoNumbersInOneText() {
        assertEquals("[0915550123, 0925550199]", dials("0915550123 / 0925550199").toString());
        assertEquals("[0915550123, 0925550199]", dials("0915550123 0925550199").toString());
        assertEquals("[0915550123, 0925550199]", dials("أحمد 0915550123\nسالم 0925550199").toString());
        assertEquals("[+218915550123, 0925550199]", dials("+218915550123، 0925550199").toString());
        assertEquals("the same number once", "[0915550123]", dials("0915550123 أو +218915550123").toString());
    }

    @Test public void bankAccountsCardsAmountsAndCodesNeverGetAPhone() {
        for (String t : new String[]{
                "رقم الحساب 0915550123", "حساب: 0915550123", "الحساب\n0915550123", "0011234567890123", "001-123456-015", "001 0915550123 22", "0915550123 0001",
                "LY38021001000000123456789", "LY38 0210 0100 0000 1234 5678 9", "آيبان LY380210 0915550123", "LY38021001000000915550123",
                "4111 1111 1111 1111", "5555 0912 3456 7890", "بطاقة 0915550123", "رمز التحقق 09155501", "رمزك 481516", "481516", "1500000", "1,500,000", "15000.50",
                "الرصيد 0915550123", "المبلغ 0915550123", "0915550123 دينار", "20261228", "28122026", "2026-12-28", "28/12/2026", "12345678901234567890",
                "*100*0915550123#", "*121#", "AB0915550123", "0915550123XY", "INV-0915550123A", "00120045678901", "55501234567890", "account 0915550123",
                "Acc. no 0915550123", "0915550123.50", "15:30", "192.168.100.200", "1234567", "0123456789012"})
            assertEquals(t, "[]", dials(t).toString());
        // the nearer word decides
        assertEquals("[0915550123]", dials("الحساب 001123456015 الهاتف 0915550123").toString());
        assertEquals("[]", dials("الهاتف 12 الحساب 0915550123").toString());
        assertEquals("«prefer» isn't «ref»", "[0915550123]", dials("I prefer 0915550123").toString());
    }

    @Test public void accountsMadeAtRandomGetNoCallAndNoChat() {
        // 13 to 24 digits (accounts, IBAN bodies, cards), alone and in groups of four
        java.util.Random r = new java.util.Random(7);
        for (int n = 0; n < 4000; n++) {
            int len = 13 + r.nextInt(12);
            StringBuilder b = new StringBuilder(), g = new StringBuilder();
            for (int i = 0; i < len; i++) { char c = (char) ('0' + r.nextInt(10)); b.append(c); if (i > 0 && i % 4 == 0) g.append(' '); g.append(c); }
            for (String t : new String[]{b.toString(), g.toString()})
                for (ClipActs.Phone p : ClipActs.find(t).phones) assertTrue(t + " gave " + p.dial, t.startsWith("00") && len <= 15);
        }
        for (int n = 0; n < 2000; n++) {
            StringBuilder b = new StringBuilder("رقم الحساب: ");
            for (int i = 0, len = 6 + r.nextInt(12); i < len; i++) b.append(r.nextInt(10));
            assertEquals(b.toString(), "[]", dials(b.toString()).toString());
        }
    }

    @Test public void otherCountries() {
        ClipActs.Phone p = one("01012345678");
        assertEquals("EG", p.places.get(0).region);
        assertEquals("201012345678", p.full);
        assertTrue(p.sure() && p.chat);
        p = one("0791234567");
        assertEquals("JO", p.places.get(0).region);
        assertEquals("962791234567", p.full);
        p = one("+201012345678");
        assertEquals("01012345678", p.local);
        assertEquals("20123456", one("+216 20 123 456").local);
        assertEquals("0791234567", one("+962 7 9123 4567").local);
        assertEquals("00 is as good as +", "+201012345678", one("00201012345678").dial);
        // eight digits alone: the code is offered softly, never a call
        p = one("20123456");
        assertTrue(p.weak && !p.chat);
        assertEquals("TN", p.places.get(0).region);
        p = one("هاتفي في تونس 20123456");
        assertFalse(p.weak);
        // he chose another country for this shape last time
        List<ClipActs.Phone> l = ClipActs.find("0501234567", shape -> "10:05".equals(shape) ? "AE" : null).phones;
        assertEquals("AE", l.get(0).places.get(0).region);
        assertFalse(l.get(0).sure());
    }

    @Test public void links() {
        assertEquals("[https://example.com/a?b=1]", urls("شوف https://example.com/a?b=1.").toString());
        assertEquals("[https://www.example.com]", urls("www.example.com").toString());
        assertEquals("[https://example.ly/x]", urls("(example.ly/x)").toString());
        assertEquals("[https://en.example.org/wiki/A_(b)]", urls("https://en.example.org/wiki/A_(b)").toString());
        assertEquals("[http://example.com]", urls("الرابطhttp://example.comهنا").toString());
        for (String t : new String[]{"name@example.com", "file.txt", "3.14", "a.b", "javascript:alert(1)", "intent://x#Intent;end", "file:///sdcard/a", "tel:0915550123x", "https://", "http://localhost"})
            assertEquals(t, "[]", urls(t).toString());
        assertEquals("a number inside a link isn't a phone", "[]", dials("https://example.com/0915550123").toString());
    }

    @Test public void theRealSiteShows() {
        ClipActs.Link l = ClipActs.find("https://bank.example.com@evil.example.net/login").links.get(0);
        assertEquals("evil.example.net", l.host);
        assertTrue(l.odd);
        l = ClipActs.find("https://exаmple.com/").links.get(0);      // a Cyrillic а
        assertTrue(l.host.startsWith("xn--") && l.odd);
        l = ClipActs.find("HTTPS://Example.COM:8080\\@evil.example.net").links.get(0);
        assertEquals("example.com", l.host);
        assertFalse(ClipActs.find("https://example.com/@name").links.get(0).odd);
    }

    @Test(timeout = 4000) public void aVeryLongTextIsQuick() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 40000; i++) b.append("كلمة a.b.c 12 34 ( . - ");
        ClipActs.find(b.toString());
        b.setLength(0);
        for (int i = 0; i < 300000; i++) b.append(i % 2 == 0 ? '1' : ' ');
        ClipActs.find(b.toString());
        b.setLength(0);
        for (int i = 0; i < 300000; i++) b.append('a');
        ClipActs.find(b.toString());
        ClipClean.dirty(b.toString());
        ClipClean.clean(b.toString(), 15);
    }
}
