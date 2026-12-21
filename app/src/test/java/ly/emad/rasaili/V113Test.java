package ly.emad.rasaili;

import static org.junit.Assert.*;

import org.junit.Test;

/** اختبارات 1.13: أسماء المصارف من غير كلمة bank في «المصارف»، ورموز فيها شرطة أو مسافة (G-123456، 123-456). */
public class V113Test {

    @Test public void bankNamesWithoutTheWordBank() {
        for (String a : new String[]{"WAHDA", "Wahda", "Wahda-SMS", "WahdaOTP", "AlWahda", "JUMHOURIA", "Jumhuria", "SAHARA", "NCB",
                "NCB-Alert", "BCD", "AMAN", "YAQEEN", "AlWaha", "ALWAFA", "Wafa", "UBCI", "NURAN", "TADAMON", "CBL", "Assaray", "Andalus"})
            assertTrue(a, Parse.bankName(a));
        // كلمة زيادة أو اسم يشبه: مش مصرف
        for (String a : new String[]{"WahaOil", "Alnaba", "Snab", "Amana", "SaharaNet", "Google", "WhatsApp", "Edfali", "Sadad",
                "MobiCash", "Libyana", "19564", "0912345678", ""})
            assertFalse(a, Parse.bankName(a));
    }

    @Test public void bankNameWithCodeStaysInBanks() {
        assertEquals(Parse.BANK, Parse.category("WAHDA", "رمز التحقق الخاص بك هو 918273", false));
        assertEquals(Parse.BANK, Parse.category("NCB", "Your OTP is 4455", true));
        assertEquals(Parse.BANK, Parse.category("AlWaha", "يسعدنا دعوتكم لزيارة المعرض", false));
        assertFalse(Parse.bankTx("WAHDA", "رمز التحقق الخاص بك هو 918273", false));
        assertTrue(Parse.bankTx("WAHDA", "تم إيداع 250.000 د.ل في حسابكم", false));
        // المحافظ ما هيش مصارف: رموزها في «الأكواد» زي قبل
        assertEquals(Parse.CODE, Parse.category("Edfali", "رمز التحقق 7788", false));
        assertEquals(Parse.CODE, Parse.category("WahaOil", "Your verification code is 5521", false));
    }

    @Test public void googleAndFacebookDashCodes() {
        assertEquals("552299", Parse.otp("G-552299 is your Google verification code."));
        assertEquals(Parse.CODE, Parse.category("Google", "G-552299 is your Google verification code.", false));
        assertEquals("12345", Parse.otp("FB-12345 is your Facebook confirmation code"));
    }

    @Test public void splitCodes() {
        assertEquals("123456", Parse.otp("Your WhatsApp code: 123-456 Do not share this code with others"));
        assertEquals("123456", Parse.otp("<#> Your WhatsApp code: 123-456\nYou can also tap on this link to verify your phone: v.whatsapp.com/123456\n4sgLq1p5sV6"));
        assertEquals("482913", Parse.otp("482 913 is your Instagram code. Don't share it."));
        assertEquals("123456", Parse.otp("Your code is 123-456."));
    }

    @Test public void normalCodesAndOtherNumbersUnchanged() {
        // رمز عادي موجود: الشرطة ما تغيرش شي
        assertEquals("4455", Parse.otp("رمز التحقق 4455 للاستفسار اتصل 091-234-5678"));
        assertEquals("4455", Parse.otp("رمز التحقق 4455 للاستفسار 123-456"));
        // رقم تلفون أو مبلغ ما يتحسبش رمز
        assertNull(Parse.otp("رمز الفرع للاستفسار 091-234-5678"));
        assertNull(Parse.otp("code 123 456 789"));
        assertNull(Parse.otp("code 123 456.500"));
        assertNull(Parse.otp("SG-123456 code"));
        // حركة خصم فيها رقم عملية بشرطة: مش رمز
        assertNull(Parse.otp("تم خصم 50.000 د.ل لصالح مطعم البركة. رمز العملية TX-845123"));
        // القديمة كلها زي ما هي
        assertEquals("482913", Parse.otp("رمز التحقق الخاص بك هو 482913"));
        assertEquals("7731", Parse.otp("Your verification code is 7731. Do not share it."));
        assertNull(Parse.otp("عزيزي المشترك، تم تعبئة 10.000 دينار بتاريخ 19-12-2026 رصيدك الأساسي هو 75.967 دينار"));
    }
}
