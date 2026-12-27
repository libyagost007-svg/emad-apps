package ly.emad.qabas

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/** Days, broken numbers and links, and what surrounds a translation. Every name and number is invented. */
class MoreLogicTest {
    private val now = LocalDate.of(2026, 12, 27)
    private fun d(s: String) = When.all(s, now).map { (it.day?.toString() ?: "none") + (it.time?.let { t -> " $t" } ?: "") }
    @Test fun days() { for ((t, w) in listOf(
        "14/3/2027" to "2027-03-14", "الموعد يوم 14/03/2027 الساعة 10:30 صباحًا" to "2027-03-14 10:30", "2027-03-14" to "2027-03-14", "2027/3/14 18:05" to "2027-03-14 18:05", "٢٠٢٧/٠٣/١٤" to "2027-03-14", "14.3.2027" to "2027-03-14", "14-3-2027 5 م" to "2027-03-14 17:00",
        "03/25/2027" to "2027-03-25", "الأحد 14 مارس 2027" to "2027-03-14", "15 يناير" to "2027-01-15", "يوم 30 ديسمبر الساعة 5" to "2026-12-30 17:00", "1 كانون الثاني 2027" to "2027-01-01", "12 تشرين الأول/أكتوبر 2027" to "2027-10-12", "3 من شهر فبراير 2027" to "2027-02-03",
        "March 15, 2027 at 10:30 AM" to "2027-03-15 10:30", "Mar 5th, 2027" to "2027-03-05", "5 April 2027, 7pm" to "2027-04-05 19:00", "Dec 28" to "2026-12-28", "موعدك 5/1 الساعة 11:00" to "2027-01-05 11:00", "12 الربيع 2027" to "2027-03-12", "9 الكانون 2027" to "2027-12-09", "14/3/27" to "2027-03-14", "في الساعة 12:15 مساءً يوم 14/3/2027" to "2027-03-14 12:15", "14/3/2027 12:10 ص" to "2027-03-14 00:10")) assertEquals(t, listOf(w), d(t)) }
    @Test fun noSuchDay() { for (t in listOf("31/2/2027", "30 فبراير 2027", "2027-13-45", "45/45/2027")) assertEquals(t, listOf("none"), d(t)); assertTrue(Kind.all("31/2/2027", now).isEmpty()) }
    @Test fun notADay() { for (t in listOf("5/1", "النسخة 3.2.10", "192.168.1.10", "الربيع", "12 الربيع", "you may 5", "0910000123", "ناصر 5", "1,275.500", "خصم 30%", "LY38021001000000123456789", "10:30")) assertEquals(t, emptyList<String>(), d(t)) }
    @Test fun aWeekdayChoosesTheYear() { assertEquals(listOf("2028-03-14"), d("الثلاثاء 14 مارس")); assertEquals(listOf("2027-03-14"), d("الأحد 14 مارس")) }
    @Test fun daysAmongOtherThings() { val f = Kind.all("هاتف 0910000123 يوم 14/3/2027 المبلغ 1,275.500", now); assertEquals(listOf(Kind.K.PHONE, Kind.K.DATE, Kind.K.AMOUNT), f.map { it.k }); assertEquals("الأحد 14 مارس 2027", When.say(f[1].date!!.day!!)); assertEquals("10:30 صباحًا", When.say(LocalTime.of(10, 30))); assertEquals("12:05 مساءً", When.say(LocalTime.of(12, 5))); assertEquals("12:00 صباحًا", When.say(LocalTime.MIDNIGHT)); assertTrue(Kind.numbers(f).none { it.k == Kind.K.DATE }) }

    private fun flaw(s: String) = Kind.all(s, now).single().flaw
    @Test fun halfAPhone() { assertEquals("يبدو رقم هاتف غير مكتمل: 9 أرقام من 10", flaw("091000012")); assertTrue(flaw("09100001234")!!.contains("زائد")); assertNotNull(flaw("+21891000012")); for (t in listOf("0910000123", "+218910000123", "099123456780012", "48213", "+201000000123")) assertNull(t, flaw(t)); assertTrue(Kind.all("091000012", now).none { it.k == Kind.K.PHONE }) }
    @Test fun halfABankNumber() { assertNull(flaw("LY38021001000000123456789")); assertNull(flaw("LY38 0210 0100 0000 1234 5678 9")); assertTrue(flaw("LY38 0210 0100 0000 1234 567")!!, flaw("LY38 0210 0100 0000 1234 567")!!.contains("23 خانة من 25")); assertTrue(flaw("LY38021001000000123456798")!!.contains("خطأ")); assertNull(flaw("GB82WEST12345698765432")); assertNotNull(flaw("GB82WEST12345698765423")) }
    @Test fun brokenLinks() { for (t in listOf("https://example.com/a?b=1", "www.example.com", "example.ly", "http://192.168.1.10/x", "https://موقع.com/ا")) assertNull(t, Kind.all(t, now).single { it.k == Kind.K.LINK }.flaw)
        for (t in listOf("https://example", "https://example..com", "https://-a.com/x", "https://example.com/very/lo…", "example.com/very/lo...", "https://exa_mple", "www.example", "https://example.c")) assertNotNull(t, Kind.all(t, now).single { it.k == Kind.K.LINK }.flaw); assertEquals("example.com/very/lo", Kind.all("example.com/very/lo...", now).single().clean) }

    @Test fun whichLanguage() { fun a(s: String) = Tongue.aim(s).let { "${it.first} ${it.second}" }
        for (t in listOf("مرحبا كيف حالك", "الشحن عبر DHL Express خلال يومين", "رقم 5 شارع عمر المختار")) assertEquals(t, "OK ENGLISH", a(t)); for (t in listOf("Hello there", "Settings", "Free delivery in Benghazi بنغازي", "Your order has been shipped", "La Marsa Hotel, please call")) assertEquals(t, "OK ARABIC", a(t))
        for (t in listOf("", "0910000123", "14/3/2027", "https://example.com/abc", "a", "…!", "hello@example.com")) assertEquals(t, Tongue.Why.NOTHING, Tongue.aim(t).first); for (t in listOf("Bonjour, votre commande est prête pour vous", "Votre colis est arrivé à la poste", "Привет, как дела", "这是一个测试", "Gracias por su compra en la tienda")) assertEquals(t, Tongue.Why.OTHER, Tongue.aim(t).first) }
    @Test fun linesThatRanOn() { fun l(t: String, w: Float, gap: Float = 5f) = Tongue.Line(t, w, 20f, gap)
        assertEquals(listOf("Your order has been shipped and will arrive on Thursday morning.", "Thank you"), Tongue.flow(listOf(l("Your order has been shipped", 300f), l("and will arrive on Thursday", 290f), l("morning.", 80f), l("Thank you", 90f))))
        // a bill: short lines of about one length are lines, not one sentence
        assertEquals(4, Tongue.flow(listOf(l("ورشة الساحل للصيانة", 290f), l("الإجمالي 1,275.500 د.ل", 300f), l("هاتف 0920000456", 260f), l("الموعد 14/3/2027", 250f))).size)
        assertEquals(1, Tongue.flow(listOf(l("Your order has been shipped and", 300f), l("will arrive on Thursday", 230f, 24f))).size)
        assertEquals("LY38 0210 0100 0000 1234 5678 9", Kind.group("LY38021001000000123456789")); assertEquals("المبلغ 40 دينار ليبي", Tongue.plain("المبلغ 40 د.ل"))
        assertEquals(3, Tongue.flow(listOf(l("- First thing to be done", 300f), l("- Second thing to be done", 300f), l("- Third", 90f))).size); assertEquals(2, Tongue.flow(listOf(l("Name of the shop here", 300f), l("Address of the shop here", 300f, 60f))).size); assertEquals(2, Tongue.flow(listOf(l("Please call us today now", 300f), l("اتصل بنا اليوم من فضلك", 300f))).size); assertTrue(Tongue.flow(listOf(l(" ", 0f))).isEmpty()) }
    @Test fun sentences() { assertEquals(listOf("Hello.", "How are you?", "Fine"), Tongue.split("Hello. How are you? Fine")); assertEquals(1, Tongue.split("See Dr. Salem at 5.30 today").size); assertEquals(1, Tongue.split("version 3.2.1 is out").size); assertTrue(Tongue.split("كلمة طويلة جدا، ".repeat(60)).all { it.length <= 320 }); assertEquals(2, Tongue.split("وصل الطلب. يرجى الاستلام").size)
        val p = Tongue.pieces(listOf("• Free delivery", "0910000123", "مرحبا بكم", "Open now. Call us!"), Tongue.To.ARABIC); assertEquals(listOf("•", "Free delivery", "0910000123", "مرحبا بكم", "Open now.", "Call us!"), p.map { it.text }); assertEquals(listOf(false, true, false, false, true, true), p.map { it.go }); assertEquals("• A\n0910000123\nمرحبا بكم\nB C", Tongue.join(p, listOf("•", "A", "0910000123", "مرحبا بكم", "B", "C"))); assertEquals("• A", Tongue.join(p, listOf("•", "A"))) }
    @Test fun nothingIsLost() { assertTrue(Tongue.lost("المبلغ 1,250 دينار", "1250 dinars").isEmpty()); assertTrue(Tongue.lost("يوم 14/3/2027", "on 3/14/2027").isEmpty()); assertTrue(Tongue.lost("رقم ٥٠", "no. 50").isEmpty()); assertEquals(listOf("5"), Tongue.lost("5 أيام", "five days")); assertEquals(listOf("0910000123", "0910000124"), Tongue.lost("0910000123", "call 0910000124")); assertFalse(Tongue.lost("1,275.500", "1,275,500").isEmpty()); assertEquals(listOf("https://example.com/a"), Tongue.lost("https://example.com/a", "https://example.com/ b")) }
    @Test fun amountsAsTheyWere() { assertEquals("1,275.500 LYD was transferred", Tongue.mend("تم تحويل 1,275.500 د.ل", "1,275,500 JD was transferred", Tongue.To.ENGLISH)); assertEquals("Amount of 1,250 dinars", Tongue.mend("مبلغ 1,250 دينار", "Amount of JD 1,250", Tongue.To.ENGLISH)); assertEquals("JD 20", Tongue.mend("20 دينار أردني", "JD 20", Tongue.To.ENGLISH)); assertEquals("أريد الآن", Tongue.plain("نبي توا")); assertEquals("نبي الله محمد", Tongue.plain("نبي الله محمد")) }
}
