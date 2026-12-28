package ly.emad.midad.kb;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** 3.1.20: where the copied text shows in the bar. Every number here is invented. */
public class ChipFieldTest {
    static final int NOSUG = 0x80000;

    @Test public void aFieldThatWantsNoSuggestionsIsNotAPassword() {
        for (int t : new int[]{0x1, 0x1 | NOSUG, 0xb1 | NOSUG, 0x20001 | NOSUG, 0x10001 | NOSUG, 0xa1 | NOSUG, 0x11 | NOSUG, 0x21, 0x2, 0x3002, 0x3, 0x4, 0})
            assertFalse(Integer.toHexString(t), ChipField.secret(t, "بحث", null, null));
    }

    @Test public void everyPasswordFieldStaysWithout() {
        for (int t : new int[]{0x81, 0x91, 0xe1, 0x12, 0x81 | NOSUG, 0x91 | NOSUG, 0xe1 | NOSUG})
            assertTrue(Integer.toHexString(t), ChipField.secret(t, null, null, null));
        for (String h : new String[]{"كلمة المرور", "أدخل كلمة السر", "الرقم السري", "Password", "PIN", "Enter your PIN"})
            for (int t : new int[]{0x1, 0x1 | NOSUG, 0x2, 0x3}) assertTrue(h, ChipField.secret(t, h, null, null));
        assertTrue(ChipField.secret(0x1, null, "كلمة المرور", null));
        assertTrue(ChipField.secret(0x1, null, null, "com.example:id/et_password"));
    }

    @Test public void accountCardAndPhoneFieldsTakeAPaste() {
        for (String h : new String[]{"رقم الحساب", "رقم البطاقة", "الآيبان", "رقم الهاتف", "المبلغ", "رمز التحقق", "Account number", "Shipping"})
            assertFalse(h, ChipField.secret(0x2, h, null, null));
    }

    @Test public void aNumberFieldGetsOnlyWhatHasDigits() {
        assertTrue(ChipField.takes(0x2, "5550 1234"));
        assertTrue(ChipField.takes(0x3, "٥٥٥٠"));
        assertFalse(ChipField.takes(0x2, "مرحبا"));
        assertFalse(ChipField.takes(0x3, null));
        assertTrue(ChipField.takes(0x1 | NOSUG, "مرحبا"));
    }

    @Test public void groupsAreJoinedInANumberFieldOnly() {
        assertEquals("555012345678", ChipField.forField(0x2, "5550 1234\u00a05678"));
        assertEquals("555012345678", ChipField.forField(0x2, "\u200e555012345678\u200f"));
        assertEquals("5550 1234", ChipField.forField(0x1 | NOSUG, "5550 1234"));
        assertEquals("5550 1234", ChipField.forField(0x3, "5550 1234"));
        assertEquals("12.5 د.ل", ChipField.forField(0x2, "12.5 د.ل"));
    }

    @Test public void onlyAShortCodeGoesOnToTheNextBoxes() {
        assertTrue(ChipField.maybeBoxes(0x2, "481516"));
        assertFalse("an account number never spills into the next field", ChipField.maybeBoxes(0x2, "555012345678"));
        assertFalse(ChipField.maybeBoxes(0x1, "481516"));
        assertFalse(ChipField.maybeBoxes(0x2, "12.5"));
    }
}
