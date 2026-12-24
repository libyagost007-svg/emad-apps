package ly.emad.khana

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipInputStream

/** PDF ← عناصر الصفحة ← Word على هاتف حقيقي (افتراضي). ملفات مصطنعة بمحتوى مخترع: LibreOffice، كروم، Typst، ReportLab. */
@RunWith(AndroidJUnit4::class)
class PdfPagesTest {
    private lateinit var c: Context
    @Before fun setup() { c = InstrumentationRegistry.getInstrumentation().targetContext }

    private fun asset(n: String) = File(c.cacheDir, "p_$n.pdf").also { f -> InstrumentationRegistry.getInstrumentation().context.assets.open("pdf/$n.pdf").use { i -> f.outputStream().use { i.copyTo(it) } } }
    private fun bare(s: String) = s.filter { it !in '\u200B'..'\u200F' }
    private fun pages(n: String, pw: String? = null) = PdfPages.open(c, asset(n), pw).use { d -> (0 until d.count).map { d.page(it) } }
    private fun all(p: DPage) = p.lines + p.tables.flatMap { t -> t.cells.flatMap { it.lines } }
    private fun text(p: DPage) = all(p).sortedBy { it.baseline }.joinToString("\n") { bare(it.text) }
    private fun has(p: DPage, vararg w: String) { val t = text(p); for (x in w) assertTrue("ناقص: $x\n$t", t.contains(x)) }

    /** كل مكان في شبكة الجدول تغطيه خانة وحدة بالضبط، والأسطر داخل الصفحة. */
    private fun sound(p: DPage) {
        for (t in p.tables) { val m = Array(t.ys.size - 1) { IntArray(t.xs.size - 1) }; for (x in t.cells) for (r in x.row until x.row + x.rowSpan) for (k in x.col until x.col + x.colSpan) m[r][k]++; assertTrue(m.all { r -> r.all { it == 1 } }) }
        for (l in all(p)) { assertTrue(l.x1 > l.x0 && l.x0 > -2 && l.x1 < p.w + 2 && l.baseline in 0f..p.h + 2); assertTrue(l.runs.all { it.face != null && it.scale in 10..600 }) }
    }

    @Test fun tables() {
        val p = pages("tables").single()!!; sound(p)
        assertEquals(2, p.tables.size); val (a, b) = p.tables.sortedBy { it.ys[0] }
        assertTrue(a.rtl); assertEquals(5, a.xs.size - 1); assertEquals(6, a.ys.size - 1); assertEquals(30, b.cells.size)
        assertEquals("خانة مدموجة عموديًا", 2, a.cells.first { x -> x.lines.any { it.text == "اليوم" } }.rowSpan)
        assertEquals("خانة مدموجة أفقيًا", 4, a.cells.first { x -> x.lines.any { it.text == "15 حصة" } }.colSpan)
        assertEquals(0xE2EFD9, a.cells.first { x -> x.lines.any { it.text == "الفترة الأولى" } }.fill); assertNotNull(a.cells[0].top)
        has(p, "جدول الحصص الأسبوعي - الفصل الثاني", "دباسة مكتبية كبيرة", "ورق طباعة A4", "المجموع الكلي: 1,327.000 دينارًا")
        assertTrue(p.lines.first { it.text.startsWith("جدول") }.runs.filter { r -> r.text.any(Char::isLetter) }.all { it.bold && it.face!!.startsWith("naskh") && it.size == 16f && it.color == 0x144628 })
    }

    @Test fun chrome() {
        val p = pages("chrome").single()!!; sound(p); assertEquals(1, p.tables.size); assertEquals(1, p.fills.size); assertTrue(p.pics.isNotEmpty())
        has(p, "إشعار سداد رسوم الاشتراك", "PALM CLUB 2027", "القسم المالي - هاتف 555-0177", "يتجاوز 25 مقعدًا، وأن الرسوم 1,250.50 دينارًا (تشمل الأدوات).", "المبلغ المطلوب: 157.50 دينارًا فقط لا غير.")
        assertTrue(all(p).flatMap { it.runs }.any { it.underline && it.text.contains("157") }); assertTrue(all(p).flatMap { it.runs }.any { it.spacing > 1 })
    }

    @Test fun presentationForms() {
        val p = pages("present").single()!!; sound(p)
        has(p, "شهادة حضور ورشة الرسم", "قد أتمت الورشة بتاريخ 2027/03/18 بنجاح (المستوى الأول)", "والله ولي التوفيق", "Certificate No. 2027/0318"); assertTrue("النص العمودي صورة", p.pics.isNotEmpty())
    }

    @Test fun typst() { val p = pages("typst").single()!!; sound(p); assertEquals(1, p.tables.size); has(p, "لا تُقبل الطلبات الناقصة، ولا الأولى قبل اكتمال الأوراق؛ والإلغاء خلال 7 أيام مجاني 100% وبعدها يُخصم 15% من") }

    /** عربي ولاتيني وأرقام وأقواس في سطر واحد. */
    @Test fun mixedDirections() { val p = pages("mix").single()!!; sound(p)
        assertEquals(listOf("برنامج Word (2024) متوفر الآن.", "كتاب Clean Code (Robert Martin) مفيد جدًا (الطبعة 2).", "راسلنا على info@maktaba.example (3) مرات.", "النسبة 100% في Excel 2021 صحيحة.", "من 10:30 إلى 11:45 يوم 2027/03/09 رقم 091-5550133"), p.lines.sortedBy { it.baseline }.map { bare(it.text) }) }

    @Test fun borders() {
        val p = pages("styled").single()!!; sound(p); val t = p.tables.sortedBy { it.ys[0] }; assertEquals(3, t.size)
        assertEquals(listOf(Dash.DOT, Dash.DASH, Dash.DOUBLE), t.map { it.cells[0].top!!.dash }); has(p, "١٢٥٫٥٠٠", "(أ) البند الأول؛ [ملاحظة] {تجربة} - النسبة: 12.5%"); assertTrue(all(p).last { it.text.contains("المائل") }.runs.all { it.italic })
    }

    /** حدود رقيقة مرسومة مستطيلات زي ملفات Word، وعنوان عريض مزيّف (مرسوم مرتين). */
    @Test fun wordBorders() { val p = pages("wordlike").single()!!; sound(p); assertEquals(1, p.tables.size); assertEquals(15, p.tables[0].cells.size); has(p, "بيان مصروفات النشاط الثقافي لشهر مارس", "إيجار القاعة"); assertTrue(p.lines[0].runs.all { it.bold }) }

    /** ألوان الطباعة والصور بفهرس والشفافة: مكتبة PDF على أندرويد ما تعرفهاش، نفكّوها نحن. */
    @Test fun pictures() {
        val p = pages("images").single()!!; assertTrue(p.pics.size >= 9)
        fun px(x: Float, y: Float): Int { val i = p.pics.last { x > it.x && x < it.x + it.w && y > it.y && y < it.y + it.h && it.w < 200 }; val b = android.graphics.BitmapFactory.decodeByteArray(i.bytes, 0, i.bytes.size); return b.getPixel(((x - i.x) / i.w * b.width).toInt(), ((y - i.y) / i.h * b.height).toInt()) }
        for ((x, y) in listOf(100f to 150f, 350f to 150f, 100f to 300f, 350f to 300f)) { val v = px(x, y); assertTrue("أحمر عند $x,$y: ${Integer.toHexString(v)}", (v shr 16 and 255) > 150 && (v and 255) < 90) }
    }

    @Test fun mixedPagesToWord() {
        val l = pages("mixed").map { it!! }; assertEquals(3, l.size); assertTrue(l[0].h > l[0].w && l[1].w > l[1].h && l[2].h > l[2].w); l.forEach { sound(it) }; assertEquals(11, l[1].tables.single().ys.size - 1)
        val b = DocxOut { k -> c.assets.open("fonts/" + Fonts.bundled.first { it.key == k }.file).use { it.readBytes() } }.write(l); var doc = ""
        ZipInputStream(b.inputStream()).use { z -> while (true) { val e = z.nextEntry ?: break; if (e.name == "word/document.xml") doc = z.readBytes().toString(Charsets.UTF_8) } }
        assertEquals(3, Regex("<w:sectPr>").findAll(doc).count()); assertTrue(doc.contains("w:orient=\"landscape\"") && doc.contains("الموقع"))
    }

    @Test fun password() {
        try { pages("userpw"); fail("لازم كلمة سر") } catch (e: PdfPages.NeedPassword) { assertTrue(!e.wrong) }
        try { pages("userpw", "0000"); fail("كلمة غلط") } catch (e: PdfPages.NeedPassword) { assertTrue(e.wrong) }
        has(pages("userpw", "1234").single()!!, "إعلان عن دورة تدريبية")
        try { pages("owneronly"); fail("ممنوع النسخ") } catch (e: PdfPages.Forbidden) { assertTrue(e.message!!.isNotEmpty()) }
    }

    @Test fun damaged() { try { pages("trunc"); fail("ملف ناقص") } catch (e: PdfPages.Broken) { assertTrue(e.message!!.isNotEmpty()) } }

    @Test fun unreadable() { assertTrue("بلا جدول حروف", pages("nomap").all { it == null }); val m = pages("scanmix"); assertEquals(2, m.size); assertNotNull(m[0]); assertNull("صفحة ممسوحة", m[1]) }

    @Test fun fontNames() {
        fun f(s: String) = PdfLayout.font(s, false, false, false).let { listOf(it.name, it.bold, it.italic) }
        assertEquals(listOf("Times New Roman", true, false), f("ABCDEE+TimesNewRomanPS-BoldMT")); assertEquals(listOf("Times New Roman", false, false), f("TimesNewRomanPSMT")); assertEquals(listOf("Arial", false, false), f("ArialMT"))
        assertEquals(listOf("Arial", true, true), f("BCDFEE+Arial-BoldItalicMT")); assertEquals(listOf("Arial", true, false), f("Arial,Bold")); assertEquals(listOf("Simplified Arabic", true, false), f("SimplifiedArabic-Bold")); assertEquals(listOf("Traditional Arabic", false, false), f("TraditionalArabic"))
        assertEquals(listOf("Cairo", false, false), f("XQWERT+Cairo-Regular")); assertEquals(listOf("Calibri", false, false), f("BCDGEE+Calibri")); assertEquals(listOf("Sakkal Majalla", true, false), f("SakkalMajalla-Bold")); assertEquals(listOf("Noto Naskh Arabic", true, false), f("NotoNaskhArabic-Bold")); assertEquals(listOf("Tahoma", true, false), f("Tahoma-Bold"))
    }
}
