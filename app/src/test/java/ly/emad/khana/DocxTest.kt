package ly.emad.khana

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DocxTest {
    private fun form() = javaClass.classLoader!!.getResourceAsStream("form.docx").readBytes()

    @Test fun replaceKeepsRuns() {
        // "الكمية: " عريض + "7" عادي → نغيّروا الرقم بس، والعنوان يقعد في قطعته العريضة
        assertEquals(listOf("الكمية: ", "8"), Docx.replaceIn(listOf("الكمية: ", "7"), "الكمية: 7", "الكمية: 8"))
        assertEquals(listOf("الاسم: ", "محمد علي"), Docx.replaceIn(listOf("الاسم: ", "عماد بكار"), "الاسم: عماد بكار", "الاسم: محمد علي"))
        // نص يمتد على قطعتين: الحذف يشمل الثنتين
        assertEquals(listOf("أ", "د"), Docx.replaceIn(listOf("أب", "جد"), "أبجد", "أد"))
        // إضافة في الآخر
        assertEquals(listOf("ملاحظات: لا شي"), Docx.replaceIn(listOf("ملاحظات:"), "ملاحظات:", "ملاحظات: لا شي"))
        // مسح كامل
        assertEquals(listOf("", ""), Docx.replaceIn(listOf("ab", "cd"), "abcd", ""))
        // نفس النص
        assertEquals(listOf("x", "y"), Docx.replaceIn(listOf("x", "y"), "xy", "xy"))
        // إضافة في الأول
        assertEquals(listOf("ال", "قسم"), Docx.replaceIn(listOf("", "قسم"), "قسم", "القسم").let { listOf(it[0], it[1]) })
    }

    @Test fun editWordFile() {
        val src = form()
        val ps = Docx.paragraphs(src)
        assertEquals("الكمية: 7", ps[2]); assertEquals("أقلام", ps[5]); assertEquals("12", ps[6])
        val out = Docx.edit(src, mapOf(2 to "الكمية: 8", 6 to "15", 8 to "مستعجل", 7 to "ملاحظات: بسرعة"))
        val ps2 = Docx.paragraphs(out)
        assertEquals("الكمية: 8", ps2[2]); assertEquals("15", ps2[6]); assertEquals("مستعجل", ps2[8]); assertEquals("ملاحظات: بسرعة", ps2[7])
        assertEquals(ps.size, ps2.size)
        val xml = String(Docx.unzip(out)["word/document.xml"]!!)
        // العنوان «الكمية: » باقي عريض في قطعته، والرقم الجديد في قطعة اللون الأزرق
        assertTrue(xml, Regex("<w:b/>.{0,200}?الكمية: </w:t>").containsMatchIn(xml))
        assertTrue(xml, Regex("1B2A4A.{0,200}?>8</w:t>").containsMatchIn(xml))
        File("build/test-out").mkdirs(); File("build/test-out/edited.docx").writeBytes(out)
    }

    @Test fun pagesToWord() {
        val png = ByteArray(10) { it.toByte() }
        val d = Docx.fromSheets(listOf(Docx.Sheet(595f, 842f, png, listOf(Docx.Text(300f, 100f, 120f, 20f, "الكمية: 8 & <x>", "Simplified Arabic", 14f, 0x1B2A4A, true)))))
        val f = Docx.unzip(d)
        val xml = String(f["word/document.xml"]!!)
        assertTrue(xml.contains("الكمية: 8 &amp; &lt;x&gt;"))
        assertTrue(f.containsKey("word/media/page1.png"))
        // XML سليم
        javax.xml.parsers.DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(xml.byteInputStream())
        File("build/test-out").mkdirs(); File("build/test-out/sheet.docx").writeBytes(d)
    }
}
