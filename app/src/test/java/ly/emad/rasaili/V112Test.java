package ly.emad.rasaili;

import static org.junit.Assert.*;

import org.junit.Test;

/** اختبارات 1.12: أي مرسل اسمه فيه bank يقعد في «المصارف»، ورموز التحقق منه تبقى رموز ما تنحسبش حركات. */
public class V112Test {

    @Test public void bankSenderWithCodeStaysInBanks() {
        // آخر رسالة رمز تحقق: قبل كانت المحادثة كلها تروح «الأكواد»
        assertEquals(Parse.BANK, Parse.category("AlwahaBank", "رمز التحقق الخاص بك هو 731845", false));
        assertEquals(Parse.BANK, Parse.category("AlwahaBank", "رمز التحقق لعملية شراء بقيمة 600.000 د.ل لصالح متجر النور هو 731845", false));
        assertEquals(Parse.BANK, Parse.category("AlwahaBank", "Your OTP is 4455", false));
        // الرمز نفسه يبقى يتعرف عليه (زر النسخ والنسخ التلقائي)
        assertEquals("731845", Parse.otp("رمز التحقق الخاص بك هو 731845"));
    }

    @Test public void bankSenderSavedInContactsStaysInBanks() {
        assertEquals(Parse.BANK, Parse.category("ALWAHA BANK", "مرحبا بكم في خدماتنا", true));
        assertEquals(Parse.BANK, Parse.category("AlwahaBank", "تم إيداع 200.000 د.ل في حسابكم", true));
    }

    @Test public void anyCaseAnywhereInTheSenderName() {
        assertTrue(Parse.bankName("AlwahaBank"));
        assertTrue(Parse.bankName("ALWAHABANK"));
        assertTrue(Parse.bankName("Alwaha-Bank"));
        assertTrue(Parse.bankName("bankABC"));
        assertTrue(Parse.bankName("Wahda")); // 1.13: اسم مصرف من غير bank
        assertFalse(Parse.bankName("19564"));
        assertFalse(Parse.bankName(null));
        // عروض ودعوات المصرف كمان في «المصارف» مش «العروض»
        assertEquals(Parse.BANK, Parse.category("AlwahaBank", "يسعدنا دعوتكم لزيارة جناحنا في المعرض", false));
        assertEquals(Parse.BANK, Parse.category("NCBBank", "استمتع بخصم 20% على مشترياتك", false));
    }

    @Test public void otherSendersKeepTheOldRules() {
        assertEquals(Parse.CODE, Parse.category("19564", "Your verification code is 482913", false));
        assertEquals(Parse.CODE, Parse.category("Google", "Your Google verification code is 123456", false));
        // كلمة bank في نص الرسالة بس (مش في اسم المرسل) ما تغيرش شي
        assertEquals(Parse.CODE, Parse.category("19564", "Your bank verification code is 482913", false));
        assertEquals(Parse.CODE, Parse.category("0912345678", "رمز الدخول 4455", true));
        assertEquals(Parse.PERSON, Parse.category("0912345678", "See you after Asr", true));
        assertEquals(Parse.TELECOM, Parse.category("Libyana", "رصيدك الحالي هو 12.350 د.ل", false));
        assertEquals(Parse.BANK, Parse.category("16666", "تم خصم 120.500 د.ل من حسابكم لصالح شركة ليبيانا. رصيدكم 1120.000 د.ل", false));
        // 1.13: اسم مصرف بدون كلمة bank كمان في «المصارف»
        assertEquals(Parse.BANK, Parse.category("Wahda", "رمز التحقق 5521", false));
        assertEquals(Parse.BANK, Parse.category("Wahda", "تم إيداع 100.000 د.ل", false));
    }

    @Test public void bankCodesAreNotCountedAsMovements() {
        assertFalse(Parse.bankTx("AlwahaBank", "رمز التحقق لعملية شراء بقيمة 600.000 د.ل لصالح متجر النور هو 731845", false));
        assertFalse(Parse.bankTx("AlwahaBank", "رمز التحقق الخاص بك هو 731845", true));
        assertTrue(Parse.bankTx("AlwahaBank", "تم خصم 120.500 د.ل من حسابكم لصالح شركة ليبيانا. رصيدكم 1120.000 د.ل", false));
        assertTrue(Parse.bankTx("AlwahaBank", "تم خصم 50.000 د.ل لصالح مطعم البركة. رمز العملية 845123", false));
        // محفوظ في الأسماء: قبل ما كانش ينحسب، توا ينحسب
        assertTrue(Parse.bankTx("AlwahaBank", "تم إيداع راتبك بقيمة 3250.000 LYD", true));
        assertFalse(Parse.bankTx("0912345678", "تم خصم 50.000 د.ل لصالح مطعم البركة", true));
    }
}
