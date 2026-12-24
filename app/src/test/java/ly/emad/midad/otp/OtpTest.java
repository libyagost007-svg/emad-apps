package ly.emad.midad.otp;

import static org.junit.Assert.*;

import android.text.InputType;

import org.junit.Test;

/** 3.1.6: verification codes from رسائلي. */
public class OtpTest {
    static final long NOW = 1_800_000_000_000L;
    static final int T = InputType.TYPE_CLASS_TEXT, N = InputType.TYPE_CLASS_NUMBER;

    static Otp code(String c, boolean money, long at) { return new Otp(c, "Libyana", at, at + Otp.FIVE_MIN, money, "id1"); }

    @Test public void freshForFiveMinutes() {
        assertTrue(code("4821", false, NOW).fresh(NOW));
        assertTrue(code("4821", false, NOW).fresh(NOW + Otp.FIVE_MIN - 1));
        assertFalse(code("4821", false, NOW).fresh(NOW + Otp.FIVE_MIN));
        assertFalse(new Otp("4821", "x", NOW, NOW + 60 * 60_000L, false, "i").fresh(NOW + 6 * 60_000L));   // never past 5 minutes
        assertFalse(new Otp("4821", "x", NOW, NOW + 60_000L, false, "i").fresh(NOW + 61_000L));            // its own expiry first
        assertFalse(code("", false, NOW).fresh(NOW));
        assertFalse(code(null, false, NOW).fresh(NOW));
        assertFalse(code("48 21", false, NOW).fresh(NOW));
        assertFalse(code("1234567890123", false, NOW).fresh(NOW));
        assertTrue(code("AB12CD", false, NOW).fresh(NOW));
    }

    @Test public void label() {
        assertEquals("الرمز 4821 · Libyana", code("4821", false, NOW).label());
        assertEquals("رمز الدفع 4821 · Libyana", code("4821", true, NOW).label());
        assertEquals("Otp(4 chars)", code("4821", false, NOW).toString());   // a log line never shows the code
    }

    @Test public void fields() {
        assertEquals(Otp.CODE, Otp.fieldKind(N, "رمز التحقق"));
        assertEquals(Otp.CODE, Otp.fieldKind(T, "Enter the verification code"));
        assertEquals(Otp.CODE, Otp.fieldKind(T | InputType.TYPE_TEXT_VARIATION_PASSWORD, "OTP"));
        assertEquals(Otp.NONE, Otp.fieldKind(T | InputType.TYPE_TEXT_VARIATION_PASSWORD, "كلمة المرور"));
        assertEquals(Otp.NUMBER, Otp.fieldKind(N, null));
        assertEquals(Otp.NUMBER, Otp.fieldKind(N | InputType.TYPE_NUMBER_VARIATION_PASSWORD, ""));
        assertEquals(Otp.TEXT, Otp.fieldKind(T, "اكتب رسالة"));
        assertEquals(Otp.NONE, Otp.fieldKind(T | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, null));
        assertEquals(Otp.NONE, Otp.fieldKind(T | InputType.TYPE_TEXT_VARIATION_URI, "code"));
        assertEquals(Otp.NONE, Otp.fieldKind(InputType.TYPE_CLASS_PHONE, null));
    }

    @Test public void byItselfOnlyInAnEmptyCodeFieldAndNeverMoney() {
        Otp o = code("4821", false, NOW), m = code("4821", true, NOW);
        assertTrue(o.autoFill(Otp.CODE, true, "", "", NOW));
        assertFalse(o.autoFill(Otp.CODE, false, "", "", NOW));          // the setting is off by default
        assertFalse(m.autoFill(Otp.CODE, true, "", "", NOW));           // a bank or payment code waits for his tap
        assertFalse(o.autoFill(Otp.NUMBER, true, "", "", NOW));         // a number field that doesn't say «code»
        assertFalse(o.autoFill(Otp.TEXT, true, "", "", NOW));
        assertFalse(o.autoFill(Otp.CODE, true, "12", "", NOW));         // the field isn't empty
        assertFalse(o.autoFill(Otp.CODE, true, "", "", NOW + Otp.FIVE_MIN));
    }

    @Test public void splitBoxes() {
        assertEquals("", Otp.leftAfter("4821", "4821"));                 // one field took it all
        assertEquals("", Otp.leftAfter("4821", "رمزك 4821"));
        assertEquals("821", Otp.leftAfter("4821", "4"));                 // a one-digit box kept the first
        assertEquals("21", Otp.leftAfter("4821", "48"));
        assertEquals("", Otp.leftAfter("4821", ""));                     // the field took nothing: nothing more is typed
        assertEquals("", Otp.leftAfter(null, "4"));
    }
}
