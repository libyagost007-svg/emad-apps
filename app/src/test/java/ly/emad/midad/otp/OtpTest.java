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

    /** 3.1.10: what a secret copy may become in the pill (invented values). */
    @Test public void pastableCode() {
        assertEquals("735190", Otp.pastableCode("735190"));
        assertEquals("735190", Otp.pastableCode(" 735 190 "));
        assertEquals("12345678", Otp.pastableCode("1234-5678"));
        assertEquals("735190", Otp.pastableCode("\u0667\u0663\u0665\u0661\u0669\u0660"));   // Arabic-Indic digits
        assertEquals(null, Otp.pastableCode("123"));                // too short
        assertEquals(null, Otp.pastableCode("pass1234"));           // a password: letters
        assertEquals(null, Otp.pastableCode("1234567890123456789012345"));  // too long
        assertEquals(null, Otp.pastableCode(""));
        assertEquals(null, Otp.pastableCode(null));
    }

    /** 3.1.17: the code is in the field already (invented codes). */
    @Test public void endsWithCode() {
        assertTrue(Otp.endsWithCode("482913", "482913"));
        assertTrue(Otp.endsWithCode("رمزي 482913", "482913"));
        assertTrue(Otp.endsWithCode("482913 ", "482913"));
        assertTrue(Otp.endsWithCode("482 913", "482913"));
        assertTrue(Otp.endsWithCode("482-913", "482913"));
        assertTrue(Otp.endsWithCode("\u0664\u0668\u0662\u0669\u0661\u0663", "482913"));   // typed with Arabic-Indic digits
        assertFalse(Otp.endsWithCode("7482913", "482913"));       // the tail of a longer number
        assertFalse(Otp.endsWithCode("82913", "482913"));
        assertFalse(Otp.endsWithCode("4829130", "482913"));
        assertFalse(Otp.endsWithCode("", "482913"));
        assertFalse(Otp.endsWithCode(null, "482913"));
        assertFalse(Otp.endsWithCode("482913", ""));
        assertFalse(Otp.endsWithCode("482913", null));
    }

    private static boolean typed(String code, String keys) {
        int n = 0;
        for (int i = 0; i < keys.length(); i++) {
            n = Otp.typedNext(code, n, keys.substring(i, i + 1));
            if (n == code.length()) return true;
        }
        return false;
    }

    /** 3.1.17: the whole code typed by hand, digit by digit (one-digit boxes show no field the whole of it). */
    @Test public void typedByHand() {
        assertTrue(typed("482913", "482913"));
        assertTrue(typed("482913", "\u0664\u0668\u0662\u0669\u0661\u0663"));
        assertTrue(typed("482913", "15482913"));
        assertTrue(typed("482913", "4482913"));                   // a digit pressed twice, then the code
        assertFalse(typed("482913", "48291"));
        assertFalse(typed("482913", "482931"));
        assertFalse(typed("482913", "48a2913"));
        assertEquals(0, Otp.typedNext("482913", 3, "سلام"));
        assertEquals(0, Otp.typedNext(null, 0, "4"));
        assertEquals(4, Otp.typedNext("482913", 3, "9"));
    }

    /** 3.1.11: a field named for a code is a code field (the self-fill's target); words, not pieces of words. */
    @Test public void fieldNames() {
        int N = InputType.TYPE_CLASS_NUMBER, T = InputType.TYPE_CLASS_TEXT;
        assertTrue(Otp.nameSaysCode("otp_input"));
        assertTrue(Otp.nameSaysCode("verificationCode"));
        assertTrue(Otp.nameSaysCode("com.example:id/etPin"));
        assertTrue(Otp.nameSaysCode("sms-code"));
        assertFalse(Otp.nameSaysCode("shipping"));
        assertFalse(Otp.nameSaysCode("spinner"));
        assertFalse(Otp.nameSaysCode("amount"));
        assertFalse(Otp.nameSaysCode(null));
        assertEquals(Otp.CODE, Otp.fieldKind(N, null, null, "otp_box_1"));
        assertEquals(Otp.NUMBER, Otp.fieldKind(N, null, null, "amount"));
        assertEquals(Otp.CODE, Otp.fieldKind(N, null, "رمز التحقق", null));                  // the label says so
        assertEquals(Otp.CODE, Otp.fieldKind(T | InputType.TYPE_TEXT_VARIATION_PASSWORD, null, null, "pinCode"));
        assertEquals(Otp.NONE, Otp.fieldKind(T | InputType.TYPE_TEXT_VARIATION_PASSWORD, null, null, "password"));
        assertEquals(Otp.NONE, Otp.fieldKind(T | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, null, null, "code"));
        assertEquals(Otp.CODE, Otp.fieldKind(InputType.TYPE_CLASS_PHONE, null, null, "otp"));
        assertEquals(Otp.TEXT, Otp.fieldKind(T, "اكتب رسالة", null, "message"));
    }
}
