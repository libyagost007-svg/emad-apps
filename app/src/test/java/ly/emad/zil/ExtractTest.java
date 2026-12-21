package ly.emad.zil;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

public class ExtractTest {

    private static String only(String text) {
        List<Extract.Hit> h = Extract.find(text);
        assertEquals("hits in: " + text + " → " + h, 1, h.size());
        return h.get(0).toString();
    }

    @Test public void phoneStuckToArabicLetters() {
        assertEquals("PHONE_LY:0927654321", only("اتصل بالعميل على الرقم0927654321يستنى"));
    }

    @Test public void accountStuckToWord() {
        assertEquals("ACCOUNT:0123456789012", only("حوّل على الحساب0123456789012 واتصل"));
    }

    @Test public void arabicIndicDigits() {
        assertEquals("PHONE_LY:0912345678", only("رقمي ٠٩١٢٣٤٥٦٧٨ كلمني"));
    }

    @Test public void spacedAndDashedPhone() {
        assertEquals("PHONE_LY:0912345678", only("كلمني 091-234 5678 بعد الدوام"));
        assertEquals("PHONE_LY:0912345678", only("كلمني 091 234 5678"));
    }

    @Test public void twoPhonesSideBySideStaySeparate() {
        List<Extract.Hit> h = Extract.find("0912345678 0927654321");
        assertEquals(2, h.size());
        assertEquals("PHONE_LY:0912345678", h.get(0).toString());
        assertEquals("PHONE_LY:0927654321", h.get(1).toString());
    }

    @Test public void internationalForms() {
        assertEquals("PHONE_LY:+218912345678", only("رقمه +218 91 234 5678"));
        assertEquals("PHONE_TN:+21622345678", only("+216 22 345 678"));
        assertEquals("PHONE_TN:+21622345678", only("كلم 0021622345678"));
        assertEquals("PHONE_INTL:+33612345678", only("France +33 6 12 34 56 78"));
    }

    @Test public void internationalValueForWhatsApp() {
        assertEquals("+218927654321", Extract.find("0927654321").get(0).international());
        assertEquals("+21622345678", Extract.find("0021622345678").get(0).international());
    }

    @Test public void iban() {
        assertEquals("IBAN:LY38002001000123456789012", only("IBAN: LY38 0020 0100 0123 4567 8901 2"));
        assertEquals("IBAN:LY38002001000123456789012", only("الآيبانLY38002001000123456789012شكرا"));
    }

    @Test public void spacedAccount() {
        assertEquals("ACCOUNT:0123456789012", only("الحساب 0123 4567 8901 2"));
    }

    @Test public void ignoresTimesDatesAmountsYears() {
        assertTrue(Extract.find("الساعة 2:41 يوم 2026-12-21 المبلغ 1500.000 دينار سنة 2027").isEmpty());
    }

    @Test public void accountRangeFromSettings() {
        int min = Extract.accountMin;
        try {
            Extract.accountMin = 14;
            assertTrue(Extract.find("0123456789012").isEmpty());
        } finally { Extract.accountMin = min; }
    }

    @Test public void mixed() {
        List<Extract.Hit> h = Extract.find("حوّل على 0123456789012 وكلم 0912345678 أو +216 22 345 678");
        assertEquals(3, h.size());
        assertEquals(Extract.Kind.ACCOUNT, h.get(0).kind);
        assertEquals(Extract.Kind.PHONE_LY, h.get(1).kind);
        assertEquals(Extract.Kind.PHONE_TN, h.get(2).kind);
        assertEquals("0123456789012\n0912345678\n+21622345678", Extract.joinAll(h));
    }

    @Test public void hiddenDirectionMarksInsideNumber() {
        assertEquals("PHONE_LY:+218912345678", only("\u202A+218 91 234 5678\u202C"));
    }

    @Test public void parseMarkers() {
        assertTrue(Parse.isDeleted("تم حذف هذه الرسالة"));
        assertTrue(Parse.isDeleted("🚫 This message was deleted"));
        assertTrue(Parse.isDeleted("تمّ حذف هذه الرسالة"));
        assertFalse(Parse.isDeleted("لا تحذف هذه الرسالة"));
        assertEquals(Parse.VOICE, Parse.kindOf("🎤 رسالة صوتية (0:38)"));
        assertEquals("0:38", Parse.duration("🎤 رسالة صوتية (0:38)"));
        assertEquals(Parse.IMAGE, Parse.kindOf("📷 صورة"));
        assertEquals(Parse.TEXT, Parse.kindOf("صورتك حلوة"));
        assertTrue(Parse.isSummary("5 رسائل من 3 محادثات"));
        assertTrue(Parse.isSummary("Checking for new messages"));
        assertFalse(Parse.isSummary("السلام عليكم"));
        assertEquals("قروب الفرع", Parse.cleanTitle("قروب الفرع (3 رسائل)"));
        assertTrue(Parse.isPhoneTitle("+216 22 345 678"));
        assertTrue(Parse.isPhoneTitle("\u202A+218 91-2345678\u202C"));
        assertFalse(Parse.isPhoneTitle("أحمد 2"));
        assertEquals("+21622345678", Parse.phoneFromTitle("+216 22 345 678"));
    }
}
