package ly.emad.khana

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.BeforeClass
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import kotlin.math.abs

/** Word → PDF وصور على هاتف حقيقي (افتراضي): ملفات مصطنعة من .github/tools/word-fixtures.py. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class WordRenderTest {
    companion object {
        lateinit var c: Context
        lateinit var out: File
        val log = StringBuilder()
        @BeforeClass @JvmStatic fun setup() {
            c = InstrumentationRegistry.getInstrumentation().targetContext
            out = File(c.getExternalFilesDir(null), "word").apply { deleteRecursively(); mkdirs() }
            note("android ${android.os.Build.VERSION.SDK_INT}, webview ${android.webkit.WebView.getCurrentWebViewPackage()?.versionName}")
        }
        fun note(s: String) { log.append(s).append('\n'); File(out, "log.txt").writeText(log.toString()); android.util.Log.i("khana", s) }
    }

    private fun asset(name: String) = File(c.cacheDir, "w_$name").also { f -> InstrumentationRegistry.getInstrumentation().context.assets.open("word/$name").use { i -> f.outputStream().use { i.copyTo(it) } } }

    private fun convert(name: String, pages: Int): WordRender.Result = runBlocking {
        val pdf = File(out, "${name.substringBeforeLast('.')}.pdf"); val t = System.currentTimeMillis(); val seen = ArrayList<Int>()
        val r = try { WordRender.toPdf(c, asset(name), pdf) { a, _ -> synchronized(seen) { seen += a } } } catch (e: WordRender.Bad.Failed) { note("$name FAILED ${e.why}"); throw AssertionError("$name: ${e.why}") }
        note("$name: ${r.pages} pages, ${System.currentTimeMillis() - t} ms, ${pdf.length() / 1024} KB, replaced ${r.replaced}")
        assertEquals("$name pages", pages, r.pages)
        PdfRenderer(ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY)).use { assertEquals(pages, it.pageCount) }
        assertTrue(seen.last() == 100 && seen.zipWithNext().all { (a, b) -> b >= a })
        r
    }

    @Test fun a_letter() { convert("letter.docx", 7) }
    @Test fun b_table() { convert("table.docx", 1) }
    @Test fun c_mixed() { convert("mixed.docx", 1) }
    @Test fun d_pictures() { convert("pictures.docx", 2) }
    @Test fun e_landscape() {
        convert("landscape.docx", 3)
        PdfRenderer(ParcelFileDescriptor.open(File(out, "landscape.pdf"), ParcelFileDescriptor.MODE_READ_ONLY)).use { r ->
            val s = List(3) { i -> r.openPage(i).use { it.width to it.height } }; note("sizes $s")
            assertTrue(s[0].first < s[0].second && s[1].first > s[1].second && s[2] == s[0] && abs(s[0].first - 595) <= 1 && abs(s[0].second - 842) <= 1)
        }
    }
    @Test fun f_lists() { convert("lists.docx", 2) }
    @Test fun g_shapes() { convert("shapes.docx", 1) }
    @Test fun h_longtable() { convert("longtable.docx", 4) }
    @Test fun i_fonts() {
        val m = convert("fonts.docx", 1).replaced.toMap()
        assertEquals("Noto Naskh Arabic", m["Simplified Arabic"]); assertEquals("Amiri", m["Traditional Arabic"]); assertEquals("Lateef", m["Sakkal Majalla"])
    }
    @Test fun i2_more() {
        convert("footnotes.docx", 3); convert("columns.docx", 1); convert("misc.docx", 2); convert("english.docx", 2)
        convert("hints.docx", 4) // خط بديل، والصفحات تبقى حيث قسمها Word
        convert("long.docx", 41)
    }
    @Test fun i3_edges() {
        convert("khana.docx", 2) // كما يكتبه Docx.fromSheets
        convert("edge.docx", 5); convert("tall.docx", 9)
        assertEquals(1, convert("lost.docx", 1).lost)
    }
    @Test fun j_inject() { convert("inject.docx", 1) }

    @Test fun k_images() = runBlocking {
        for (jpg in listOf(false, true)) {
            val dir = File(out, if (jpg) "jpg" else "png"); val t = System.currentTimeMillis()
            val (r, fs) = WordRender.toImages(c, asset("landscape.docx"), dir, jpg)
            assertEquals(3, r.pages); assertEquals(3, fs.size)
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(fs[0].path, o)
            note("images jpg=$jpg ${System.currentTimeMillis() - t} ms ${o.outWidth}x${o.outHeight} ${fs.map { it.length() / 1024 }} KB")
            assertTrue(o.outWidth in 1640..1660 && o.outHeight in 2330..2345)
        }
    }

    @Test fun l_errors() = runBlocking {
        suspend fun bad(name: String, f: File = asset(name)): WordRender.Bad = try { WordRender.toPdf(c, f, File(out, "bad.pdf")); fail("$name passed"); error("") } catch (e: WordRender.Bad) { note("$name → ${e.javaClass.simpleName}: ${e.message}"); e }
        assertTrue(bad("old.doc") is WordRender.Bad.OldDoc)
        assertTrue(bad("locked.docx") is WordRender.Bad.Locked)
        assertTrue(bad("damaged.docx") is WordRender.Bad.Broken)
        assertTrue(bad("notword.docx") is WordRender.Bad.Broken)
        assertTrue(bad("empty.docx") is WordRender.Bad.Empty)
        val big = File(c.cacheDir, "big.docx"); java.io.RandomAccessFile(big, "rw").use { it.setLength(51L * 1024 * 1024) }
        assertTrue(bad("big", big) is WordRender.Bad.TooBig); big.delete()
        assertTrue(!File(out, "bad.pdf").exists())
    }

    /** الإلغاء في أي لحظة: لا ملفات مؤقتة باقية، والتحويل التالي يعمل. */
    @Test fun m_cancel() = runBlocking {
        val doc = asset("longtable.docx")
        for (ms in listOf(5L, 150L, 400L, 800L, 1300L)) {
            val pdf = File(out, "cancel.pdf"); var end = "done"
            val j = launch(Dispatchers.Default) { try { WordRender.toPdf(c, doc, pdf) } catch (e: kotlinx.coroutines.CancellationException) { end = "cancelled"; throw e } }
            delay(ms); j.cancelAndJoin(); note("cancel at $ms ms: $end"); if (end == "cancelled") assertTrue(!pdf.exists()); pdf.delete()
        }
        val left = c.cacheDir.listFiles()!!.filter { it.name.startsWith("word") }; assertTrue("left $left", left.isEmpty())
        convert("table.docx", 1); Unit
    }
}
