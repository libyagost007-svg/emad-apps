package ly.emad.rasaili;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.Calendar;

public class ParseTest {
    @Test public void otpArabic() {
        assertEquals("482913", Parse.otp("رمز التحقق الخاص بك هو 482913"));
        assertEquals("33623", Parse.otp("رمز التحقق 33623 مصرف ليبيا المركزي"));
        assertEquals("000652", Parse.otp("رمز التحقق الخاص بك هو: 000652"));
        assertEquals("482913", Parse.otp("رمز التحقق ٤٨٢٩١٣"));
    }

    @Test public void otpEnglish() {
        assertEquals("7731", Parse.otp("Your verification code is 7731. Do not share it."));
        assertEquals("553201", Parse.otp("553201 is your OTP"));
    }

    @Test public void notOtp() {
        assertNull(Parse.otp("تم خصم 50.000 د.ل من حسابكم رقم 1341"));
        assertNull(Parse.otp("تمام، نتلاقوا بعد العصر"));
        assertNull(Parse.otp("عزيزي المشترك، تم تعبئة 10.000 دينار بتاريخ 19-12-2026 رصيدك الأساسي هو 75.967 دينار"));
    }

    @Test public void bankAmounts() {
        String d = "تم خصم 50.000 د.ل من حسابكم رقم ****217 مقابل شراء كرت شحن. رصيدكم الحالي هو 1,240.500 د.ل";
        assertEquals(50.0, Parse.amount(d), 0.0001);
        assertEquals(1240.5, Parse.balance(d), 0.0001);
        assertEquals(-1, Parse.direction(d));
        String c = "تم إيداع راتبك في حساب 112216200401341 بقيمة 1891.581 LYD رصيدك الحالي: 6397.017LYD";
        assertEquals(1891.581, Parse.amount(c), 0.0001);
        assertEquals(6397.017, Parse.balance(c), 0.0001);
        assertEquals(1, Parse.direction(c));
        assertEquals(764.25, Parse.amount("خصم بقيمة 764.25 بتاريخ 2026-12-20"), 0.0001);
    }

    @Test public void categories() {
        assertEquals(Parse.CODE, Parse.category("19564", "رمز التحقق 33623 مصرف ليبيا المركزي", false));
        assertEquals(Parse.BANK, Parse.category("AlwahaBank", "تم إيداع راتبك بقيمة 100 LYD", false));
        assertEquals(Parse.BANK, Parse.category("WAHDA bank", "خصم بقيمة 764.25 بتاريخ 2026-12-20", false));
        assertEquals(Parse.TELECOM, Parse.category("Libyana", "عزيزي المشترك، تم تعبئة 10.000 دينار رصيدك الأساسي هو 75.967 دينار", false));
        assertEquals(Parse.PROMO, Parse.category("151", "شكراً لتقييمك، في إطار سعينا لتحسين خدماتنا، نرجو منك تقييم تجربتك", false));
        assertEquals(Parse.PROMO, Parse.category("LPTIC", "زيارتك المعرض التقنية تبدأ من هاتفك", false));
        assertEquals(Parse.PERSON, Parse.category("+218925112349", "وين وصلت؟", false));
        assertEquals(Parse.PERSON, Parse.category("Home", "النت", true));
        assertEquals(Parse.TELECOM, Parse.category("Almadar-CVM", "عزيزي المشترك، باقتك تنتهي بعد 3 أيام", false));
    }

    @Test public void telecomBalance() {
        assertEquals(75.967, Parse.balance("تم تعبئة 10.000 دينار بتاريخ 19-12-2026 02:19:37 رصيدك الأساسي هو 75.967 دينار"), 0.0001);
    }

    @Test public void rechargeCard() {
        String m = "تم شراء كرت ليبيانا فئة 10 دينار. رقم الكرت: 1234 5678 9012 3456";
        assertEquals("1234567890123456", Parse.cardCode(m));
        assertEquals(1, Parse.operator(m));
        assertEquals("*120*1234567890123456#", Parse.rechargeUssd(1, "1234567890123456"));
        assertEquals("*112*111122223333#", Parse.rechargeUssd(0, "111122223333"));
        assertNull(Parse.cardCode("رصيدكم الحالي هو 1,240.500 د.ل"));
    }

    @Test public void phoneNumbers() {
        assertTrue(Parse.isPhoneNumber("+218 92-5112349"));
        assertTrue(Parse.isPhoneNumber("0916595174"));
        assertFalse(Parse.isPhoneNumber("19564"));
        assertFalse(Parse.isPhoneNumber("Libyana"));
    }

    @Test public void smartSearch() {
        SearchQuery q = SearchQuery.parse("خصم فوق 100 ديسمبر");
        assertEquals(-1, q.direction);
        assertEquals(100, q.min, 0.0001);
        assertEquals(11, q.month);
        assertEquals("", q.text);
        Calendar c = Calendar.getInstance();
        c.set(2026, Calendar.DECEMBER, 17);
        assertTrue(q.matches("تم خصم 250.000 د.ل من حسابكم", "WAHDA", c.getTimeInMillis()));
        assertFalse(q.matches("تم خصم 50.000 د.ل من حسابكم", "WAHDA", c.getTimeInMillis()));
        assertFalse(q.matches("تم إيداع 500 LYD", "WAHDA", c.getTimeInMillis()));
        c.set(2026, Calendar.NOVEMBER, 3);
        assertFalse(q.matches("تم خصم 250.000 د.ل", "WAHDA", c.getTimeInMillis()));

        SearchQuery t = SearchQuery.parse("ليبيانا");
        assertFalse(t.isSmart());
        assertTrue(t.matches("عرض من ليبيانا", "151", 0));

        SearchQuery u = SearchQuery.parse("أقل من 20");
        assertEquals(20, u.max, 0.0001);
        SearchQuery l = SearchQuery.parse("إيداع الكانون");
        assertEquals(1, l.direction);
        assertEquals(11, l.month);
    }

    @Test public void summaryCountsExpenseOnlyWithLasalih() {
        assertEquals(-1, Parse.summaryDirection("تم خصم 25.000 د.ل من حسابكم لصالح شركة ليبيانا"));
        assertEquals(0, Parse.summaryDirection("تم سحب 200 د.ل من الصراف"));
        assertEquals(0, Parse.summaryDirection("Your account was debited 750.000 LYD"));
        assertEquals(1, Parse.summaryDirection("تم إيداع 1,500 د.ل في حسابكم"));
        assertEquals(-1, Parse.summaryDirection("تم تحويل 100 د.ل لصالح حسابكم"));
        assertEquals(0, Parse.summaryDirection("تم شراء بقيمة 30 د.ل"));
        assertEquals(25.0, Parse.amount("تم خصم 25.000 د.ل من حسابكم لصالح شركة ليبيانا. رصيدكم 900.000 د.ل"), 0.0001);
    }
}
