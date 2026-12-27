package ly.emad.qabas

import org.junit.Assert.*
import org.junit.Test

/** Every name and number here is invented. */
class LogicTest {
    private fun kinds(s: String) = Kind.all(s).map { it.k.name + ":" + it.clean }
    @Test fun phones() {
        for ((t, w) in listOf("0910000123" to "0910000123", "091-000 0123" to "0910000123", "091 000 01 23" to "0910000123", "+218 91-000-0123" to "+218910000123", "00218910000123" to "+218910000123", "218910000123" to "+218910000123", "910000123" to "0910000123",
            "٠٩١٠٠٠٠١٢٣" to "0910000123", "0610000123" to "0610000123", "021 000 0123" to "0210000123", "+20 100 000 0123" to "+201000000123", "+216 20 000 123" to "+21620000123", "(091) 000 0123" to "0910000123", "\u200e+218 92 000 0123\u200e" to "+218920000123")) assertEquals(t, listOf("PHONE:$w"), kinds(t))
        assertEquals(listOf("PHONE:0910000123"), kinds("يرجى الاتصال على الرقم 0910000123 قبل الساعة 5"))
        assertEquals(listOf("PHONE:0910000123", "PHONE:0920000456"), kinds("0910000123 - 0920000456"))
        assertEquals(listOf("PHONE:0910000123", "PHONE:0920000456"), kinds("هاتف: 0910000123/0920000456"))
        assertEquals(listOf("PHONE:0910000123", "PHONE:0940000456"), kinds("المبيعات 0910000123\nالدعم 094-0000456"))
    }
    /** A stop, a colon or an emoji beside the number, the way adverts write it. */
    @Test fun phonesBesideMarks() {
        for (t in listOf(".0910000123", "0910000123.", "هاتف:0910000123", "هاتف.0910000123", "تواصلوا معنا على الرقم\n.0910000123\nنفس الرقم واتساب", ":0910000123", "0910000123،", "☎0910000123.", "Tel:0910000123", "#0910000123", "*0910000123*")) assertEquals(t, listOf("PHONE:0910000123"), kinds(t))
        assertEquals(listOf("PHONE:0910000123"), kinds("0910000123 10:42")); assertEquals(listOf("PHONE:0910000123"), kinds("10:42 0910000123")); assertEquals(listOf("ACCOUNT:099123456780012"), kinds("099123456780012 10:42 ص")); assertEquals(listOf("PHONE:0910000123"), kinds("0910000123: 10"))
        for (t in listOf("12.0910000123", "1,0910000123", "5:0910000123", "A0910000123")) assertTrue(t + kinds(t), kinds(t).none { it.startsWith("PHONE") })
        assertEquals("0910000123.", Match.tail(".0910000123", false)); assertEquals("0910-000-123.", Match.tail(".0910-000-123", false)); assertNull(Match.tail(".500", false)); assertEquals("1500.", Match.tail(".1500", true)); assertNull(Match.tail("0910000123.", true)); assertNull(Match.tail(".com", true)); assertNull(Match.tail(".1.5", true))
    }
    @Test fun whereThePhonesStand() {
        fun q(vararg l: Match.Word) = Kind.spots(l.toList())
        val a = q(w("الرقم", 500f, 600f), w("0910000123.", 280f, 500f), w("واتساب", 100f, 270f)).single(); assertEquals(1, a.from); assertEquals(1, a.to); assertEquals(280f, a.x0, .1f); assertEquals(480f, a.x1, .1f); assertEquals("0910000123", a.clean)
        val b = q(w("هاتف:0910000123", 0f, 300f)).single(); assertEquals("the number is on the left of an Arabic word", 0f, b.x0, .1f); assertEquals(200f, b.x1, .1f)
        val c = q(w("091", 10f, 40f), w("000", 50f, 80f), w("0123", 90f, 130f)).single(); assertEquals(0, c.from); assertEquals(2, c.to); assertEquals(10f, c.x0, .1f); assertEquals(130f, c.x1, .1f)
        assertEquals(2, q(w("0910000123", 0f, 100f), w("-", 105f, 110f), w("0920000456", 120f, 220f)).size); assertEquals("099123456780012", q(w("099123456780012", 0f, 100f)).single().clean); assertTrue(q(w("48213", 0f, 100f), w("1,275.500", 110f, 200f), w("2027/03/14", 210f, 300f)).isEmpty()); assertTrue(q().isEmpty())
        val i = q(w("الآيبان", 500f, 600f), w("LY38", 0f, 40f), w("0210", 50f, 90f), w("0100", 100f, 140f), w("0000", 150f, 190f), w("1234", 200f, 240f), w("5678", 250f, 290f), w("9", 300f, 310f)).single(); assertEquals(1, i.from); assertEquals(7, i.to); assertEquals(0f, i.x0, .1f); assertEquals(310f, i.x1, .1f)
    }
    /** Several numbers: which of them get their own copy, and the words that are left. */
    @Test fun numbersAndWords() {
        fun n(t: String) = Kind.numbers(Kind.all(t)).map { it.clean }
        fun w(t: String) = Kind.words(t, Kind.numbers(Kind.all(t)).map { it.at })
        val a = "شقة للبيع 3 غرف\nصور على واتساب\n0910000123\n0920000456واتس اب"; assertEquals(listOf("0910000123", "0920000456"), n(a)); assertEquals("شقة للبيع 3 غرف\nصور على واتساب\nواتس اب", w(a))
        assertEquals("المبيعات\nالدعم", w("المبيعات 0910000123\nالدعم 094-0000456")); assertEquals("هاتف:", w("هاتف: 0910000123/0920000456")); assertEquals("", w("0910000123\n.0920000456")); assertEquals("اتصل على أو على", w("اتصل على 0910000123 أو على 0920000456"))
        assertEquals(listOf("099123456780012", "48213"), n("الحساب 099123456780012 الزبون 48213 سنة 2027")); assertEquals("الحساب الزبون سنة 2027", w("الحساب 099123456780012 الزبون 48213 سنة 2027"))
        assertEquals(listOf("48213", "48214"), n("الطلب 48213\nالطلب 48214")); assertEquals(listOf("1275.500", "80.250"), n("1,275.500 ثم 80.250")); assertEquals(listOf("0910000123"), n("0910000123 السعر 1,275.500")); assertEquals(listOf("LY38021001000000123456789", "0910000123"), n("LY38 0210 0100 0000 1234 5678 9\n0910000123"))
        assertEquals("ابعتلي رقم الحساب 10:40\n10:44 متصل", w("ابعتلي رقم الحساب 10:40\n099123456780012 10:41\n.0910000123 10:43\n10:44 متصل")); assertTrue(n("hello@example.com كلام").isEmpty()); assertEquals("راسلنا hello@example.com", w("راسلنا hello@example.com 0910000123"))
    }
    /** The sheet the phone lays over a half that is leaving, and pages that only look a little like it. */
    @Test fun splitStillClosing() { val w = 270; val h = 600
        fun pic(f: (Int, Int) -> Int) = IntArray(w * h) { f(it % w, it / w) }
        fun page(x: Int, y: Int) = if (y % 40 < 8 && x > 120) 60 else 245
        fun icon(x: Int, y: Int) = if (x in 112..158 && y in 428..474) 150 else 48
        fun split(x: Int, y: Int, top: Boolean, bar: Int = 19) = when { y in 297..302 -> if (x in 112..158 && y in 299..300) 240 else bar; (y < 297) == top -> page(x, y); else -> icon(x, if (top) y else y + 300) }
        assertTrue(Veil.on(pic { x, y -> split(x, y, true) }, w, h)); assertTrue(Veil.on(pic { x, y -> split(x, y, false) }, w, h))
        assertFalse("a page", Veil.on(pic(::page), w, h)); assertFalse("a page with a dark line", Veil.on(pic { x, y -> if (y in 297..302) 19 else page(x, y) }, w, h)); assertFalse("a dark page", Veil.on(pic { x, y -> if (y % 40 < 8 && x > 120) 220 else 18 }, w, h))
        assertFalse("nothing but one colour", Veil.on(pic { _, _ -> 48 }, w, h)); assertFalse("a film between two dark bars", Veil.on(pic { x, y -> if (y in 200..400) 40 + (x * 7 + y * 3) % 160 else 0 }, w, h)) }
    @Test fun notPhones() {
        for (t in listOf("099123456780012", "0960000123", "091000012", "09100001234", "2027/03/14", "14-03-2027", "12:45", "10.0.0.138")) assertTrue(t + kinds(t), kinds(t).none { it.startsWith("PHONE") })
        assertEquals(listOf("ACCOUNT:099123456780012"), kinds("099123456780012")); assertEquals(listOf("ACCOUNT:099123456780012"), kinds("رقم الحساب 0991 2345 6780 012"))
        assertEquals(listOf("NUMBER:48213"), kinds("رقم الطلب 48213")); assertTrue(kinds("الساعة 5").isEmpty())
    }
    @Test fun others() {
        assertEquals(listOf("IBAN:LY38021001000000123456789"), kinds("LY38 0210 0100 0000 1234 5678 9")); assertEquals(listOf("IBAN:LY38021001000000123456789"), kinds("الآيبان LY38021001000000123456789"))
        assertEquals(listOf("AMOUNT:1275.500"), kinds("المبلغ 1,275.500 دينار")); assertEquals(listOf("AMOUNT:0.250"), kinds("0.250"))
        assertEquals(listOf("EMAIL:hello@example.com"), kinds("البريد hello@example.com للاستفسار")); assertEquals(listOf("LINK:https://example.com/a?b=1"), kinds("افتح https://example.com/a?b=1، ثم")); assertEquals(listOf("LINK:www.example.ly"), kinds("موقعنا www.example.ly."))
        assertEquals("0991 2345 6780 012", Kind.group("099123456780012")); assertTrue(Kind.bare("٠٩٩ ١٢٣")); assertFalse(Kind.bare("رقم 1"))
        assertEquals(Kind.K.PHONE, Kind.main("الهاتف 0910000123 الطلب 48213")!!.k); assertNull(Kind.main("كلام بلا أرقام"))
    }
    private fun g(s: String) = s.mapIndexed { i, c -> Glyph(c, i / 100f, 1f) }
    private fun s(l: List<Glyph>) = l.joinToString("") { it.c.toString() }
    @Test fun order() {
        assertEquals("اتصل على 0910000123 الآن", s(Order.logical(g("نآلا 0910000123 ىلع لصتا")))); assertEquals("خصم 10%", s(Order.logical(g("%10 مصخ")))); assertEquals("0910000123", s(Order.logical(g("0910000123"))))
        val l = Order.logical(g("نآلا 0910000123 ىلع لصتا")); assertEquals(.05f, l[9].x, .001f); assertTrue(l[0].x > .2f)
        assertEquals("(سالم)", s(Order.logical(g("(ملاس)"))))
    }
    private fun w(t: String, a: Float, b: Float, bad: Set<Int> = emptySet()) = Match.Word(t, a, b, .9f, bad)
    @Test fun ownWords() {
        val text = "يرجى الاتصال على الرقم 0910000123 أو مراجعة الفرع الرئيسي في أوقات الدوام"; val n = listOf(Node(text, 0f, 0f, 900f, 200f))
        // the reader slipped on two words; the app's own spelling wins and boxes stay
        val o = Match.own(listOf(w("يرجي", 800f, 890f), w("الاتصل", 650f, 790f), w("على", 580f, 640f), w("الرقم", 450f, 570f), w("0910000123", 200f, 440f), w("أو", 150f, 190f)), n, 400f, 50f)!!
        assertEquals("يرجى الاتصال على الرقم 0910000123 أو", o.joinToString(" ") { it.text }); assertEquals(200f, o[4].x0, 1f); assertEquals(440f, o[4].x1, 1f); assertTrue(o.all { it.own && it.bad.isEmpty() })
        assertNull("something else is drawn there", Match.own(listOf(w("نافذة", 1f, 2f), w("فوق", 3f, 4f), w("الصفحة", 5f, 6f)), n, 400f, 50f))
    }
    @Test fun coveredNumber() {
        val n = listOf(Node("099123456780012", 0f, 0f, 900f, 90f))
        assertNull("another number is on the picture", Match.own(listOf(w("088555551110099", 1f, 9f)), n, 5f, 5f))
        val o = Match.own(listOf(w("099123456780013", 100f, 400f)), n, 5f, 5f)!!; assertEquals("099123456780012", o[0].text); assertEquals("099123456780013", o[0].alt); assertEquals(setOf(14), o[0].bad)
        val q = Match.own(listOf(w("099123456780013", 100f, 400f, setOf(14))), n, 5f, 5f)!!; assertTrue("the picture itself was in doubt", q[0].bad.isEmpty())
    }
    @Test fun browserBoxes() {
        val n = listOf(Node("اتصل على 0910000123 قبل الساعة 5", 5000f, 5000f, 6000f, 5100f), Node("اتصل على 0910000124 قبل الساعة 5", 5000f, 6000f, 6000f, 6100f))
        val o = Match.own(listOf(w("اتصل", 80f, 90f), w("علي", 70f, 79f), w("0910000124", 40f, 69f), w("قبل", 30f, 39f)), n, 50f, 50f)!!; assertEquals("على", o[1].text); assertEquals("0910000124", o[2].text)
        assertNull(Match.own(listOf(w("0910000125", 40f, 69f)), n, 50f, 50f))
    }
    @Test fun splitWords() {
        val o = Match.own(listOf(w("رقمالحساب", 100f, 300f), w("099123", 10f, 90f)), listOf(Node("رقم الحساب 099123", 0f, 0f, 400f, 50f)), 100f, 20f)!!
        assertEquals(listOf("رقم", "الحساب", "099123"), o.map { it.text }); assertTrue(o[0].x0 > o[1].x0); assertEquals(300f, o[0].x1, 1f); assertEquals(100f, o[1].x0, 1f)
    }
    @Test fun bankNumbersProveThemselves() {
        assertTrue(Kind.proven("LY38021001000000123456789")); assertFalse(Kind.proven("LY38021001000000123456788")); assertFalse(Kind.proven("LY38021001000000123465789")); assertFalse(Kind.proven("LY38"))
        assertEquals(listOf("IBAN:LY38021001000000123456789"), Kind.all("آيبان LY38 0210 0100 0000 1234 56789").map { "${it.k}:${it.clean}" }) }
    private fun paint(o: IntArray, w: Int, s: String, x0: Int, y0: Int, k: Int, dark: Boolean = false) { val m = com.google.zxing.qrcode.QRCodeWriter().encode(s, com.google.zxing.BarcodeFormat.QR_CODE, 0, 0, mapOf(com.google.zxing.EncodeHintType.CHARACTER_SET to "UTF-8", com.google.zxing.EncodeHintType.MARGIN to 4))
        for (y in 0 until m.height * k) for (x in 0 until m.width * k) o[(y0 + y) * w + x0 + x] = if (m.get(x / k, y / k) != dark) 0xFF000000.toInt() else -1 }
    @Test fun codesInAPicture() {
        val a = "https://pay.example.com/i/7F3K9Q?amount=12.50"; val b = "تذكرة دخول رقم 4471 باسم متجر الزيتونة"; val w = 1000; val h = 1600
        val p = IntArray(w * h) { 0xFFE9ECF4.toInt() }; paint(p, w, a, 300, 200, 8); val l = Qr.find(p, w, h); assertEquals(listOf(a), l.map { it.text }); val z = l[0].box; assertTrue("${z.l} ${z.t} ${z.r} ${z.b}", z.l in 300f..340f && z.t in 200f..240f && z.w in 240f..330f && kotlin.math.abs(z.w - z.h) < 12)
        paint(p, w, b, 260, 900, 7); assertEquals(setOf(a, b), Qr.find(p, w, h).map { it.text }.toSet())
        val q = IntArray(w * h) { 0xFF101010.toInt() }; paint(q, w, b, 200, 300, 9, true); assertEquals(listOf(b), Qr.find(q, w, h).map { it.text })
        assertTrue(Qr.find(IntArray(400 * 400) { -1 }, 400, 400).isEmpty())
    }
    @Test fun whatACodeSays() {
        fun k(s: String) = Qr.say(s).let { "${it.k}|${it.copy}|${it.button}" }
        assertEquals("LINK|https://shop.example.com/a|نسخ الرابط", k("https://shop.example.com/a")); assertTrue(Qr.say("https://bank.example.com@evil.example.net/x").head.contains("evil.example.net")); assertFalse(Qr.say("https://bank.example.com@evil.example.net/x").head.contains("bank"))
        assertEquals("evil.example.net", Qr.host("https://evil.example.net\\@bank.example.com/")); assertEquals("a.example.com", Qr.host("https://a.example.com:8443?x@b"))
        assertEquals("PHONE|+218910000123|نسخ الرقم", k("tel:+218-91-000-0123")); assertEquals("PHONE|0910000123|نسخ الرقم", k("SMSTO:0910000123:مرحبا")); assertTrue(Qr.say("SMSTO:0910000123:مرحبا").show.contains("مرحبا")); assertEquals("EMAIL|hello@example.com|نسخ البريد", k("mailto:hello@example.com?subject=x"))
        val f = Qr.say("WIFI:T:WPA;S:Zaytuna Cafe;P:olive\\;tree\\: 88;H:false;;"); assertEquals("olive;tree: 88", f.copy); assertTrue(f.show.contains("Zaytuna Cafe")); assertEquals("نسخ اسم الشبكة", Qr.say("WIFI:T:nopass;S:Open;;").button)
        assertEquals("null|javascript:alert(1)|نسخ النص", k("javascript:alert(1)")); assertEquals("null|intent://x#Intent;end|نسخ النص", k("intent://x#Intent;end")); assertEquals("null|https://|نسخ النص", k("https://"))
        assertEquals("PHONE|0910000123|نسخ الرقم", k("0910000123"))
    }
}
