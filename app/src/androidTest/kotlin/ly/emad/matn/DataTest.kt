package ly.emad.matn

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import ly.emad.matn.Kit.app
import ly.emad.matn.Kit.io
import ly.emad.matn.Kit.log
import ly.emad.matn.data.DocumentRepository
import ly.emad.matn.model.Block
import ly.emad.matn.model.DocumentChange
import ly.emad.matn.model.DocumentList
import ly.emad.matn.model.SaveError
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** الحفظ والبحث على قاعدة بيانات حقيقية منفصلة عن قاعدة التطبيق. */
@RunWith(AndroidJUnit4::class)
class DataTest {
    @get:org.junit.Rule val watch = Watch()
    private var now = 1_800_000_000_000L; private lateinit var r: DocumentRepository; private val name = "test.db"
    private fun wipe() = app.getDatabasePath(name).parentFile!!.listFiles()!!.filter { it.name.startsWith(name) }.forEach { it.delete() }
    private fun reopen() { r.close(); r = DocumentRepository(app, name) { now } }
    @Before fun open() { app.getDatabasePath(name).parentFile!!.mkdirs(); wipe(); r = DocumentRepository(app, name) { now } }
    @After fun close() { r.close(); wipe() }
    private fun make(vararg body: String, title: String? = null) = io { now += 1000; Kit.make(title, body.toList(), r) }
    private fun find(q: String) = io { r.search(q).map { it.docId }.toSet() }
    private fun text(id: Long) = Kit.text(id, r)

    @Test fun a_savesOnlyChangesAndReloadsExactly() {
        val id = make("أول", "ثانٍ", "", "رابع"); assertEquals("أول\nثانٍ\n\nرابع", text(id)); val b = io { r.load(id)!!.blocks }
        io { r.save(DocumentChange(id, 2, listOf(b[1].copy(text = "ثانٍ معدّل 😀"), Block(r.newBlockId(), b[1].position + 5, "جديد"), Block(r.newBlockId(), b[3].position + 5, "تكملة", true)), listOf(b[0].id), "ثانٍ معدّل", "", 5, 20, 7, false)) }
        reopen(); assertEquals("ثانٍ معدّل 😀\nجديد\n\nرابعتكملة", text(id)); val d = io { r.get(id)!! }; assertEquals(7, d.cursor); assertEquals("ثانٍ معدّل", d.title); assertTrue(d.autoTitle)
        val more = io { r.newBlockId() }.let { it }; assertTrue(more > 0)
    }
    @Test fun b_searchForgivesSpelling() {
        val a = make("تقرير", "تمت مُراجعةُ البيانات في الإدارة"); val b = make("Meeting notes", "Sara sends the TABLE"); val c = make("سعر 100%", "رقم_1 ومسؤول الأمن", title = "أحمد")
        assertEquals(setOf(a), find("مراجعه")); assertEquals(setOf(a), find("الاداره بيانات")); assertEquals(setOf(b), find("table")); assertEquals(setOf(c), find("احمد")); assertEquals(setOf(c), find("مسوول")); assertEquals(setOf(b), find("no sa"))
        assertEquals(setOf(c), find("0%")); assertEquals(setOf(c), find("م_1")); assertEquals(setOf(a), find("في")); assertEquals(emptySet<Long>(), find("غائب")); assertEquals(emptySet<Long>(), find("   ")); assertEquals(emptySet<Long>(), find("\"' OR * NEAR(")); assertEquals(emptySet<Long>(), find("مراجعة table"))
        assertEquals(setOf(c), find("احمد مسؤول")); val s = io { r.search("مراجعة") }.first().snippet!!; assertTrue(s.text.contains("مُراجعةُ")); assertEquals(1, s.marks.size)
    }
    @Test fun c_theIndexFollowsEditsAndDeletes() {
        val id = make("كلمة قديمة", "سطر"); val b = io { r.load(id)!!.blocks }; io { r.save(DocumentChange(id, 2, listOf(b[0].copy(text = "كلمة حديثة")), listOf(b[1].id), "كلمة حديثة", "", 2, 9, 0, false)) }
        assertTrue(find("قديمة").isEmpty()); assertTrue(find("سطر").isEmpty()); assertEquals(setOf(id), find("حديثة")); val copy = io { r.duplicate(id, "نسخة")!! }; assertEquals(setOf(id, copy), find("حديثة")); io { r.erase(listOf(id)) }; assertEquals(setOf(copy), find("حديثة")); assertEquals("كلمة حديثة", text(copy))
    }
    @Test fun d_titles() {
        val id = make("السطر الأول"); assertEquals("السطر الأول", io { r.get(id)!!.title }); io { r.rename(id, "  اسمي\nالجديد ") }; val b = io { r.load(id)!!.blocks }; io { r.save(DocumentChange(id, 2, listOf(b[0].copy(text = "تغيّر النص")), emptyList(), "تغيّر النص", "", 2, 9, 0, false)) }
        assertEquals("اسمي الجديد", io { r.get(id)!!.title }); io { r.rename(id, "   ") }; io { r.get(id)!! }.let { assertEquals("تغيّر النص", it.title); assertTrue(it.autoTitle) }; val same = make("x", title = "اسمي"); val other = make("y", title = "اسمي"); assertNotEquals(same, other); assertEquals(setOf(same, other), find("اسمي"))
    }
    @Test fun e_trashRestoreAndPurge() {
        val id = make("محذوف"); val keep = make("باقٍ"); io { r.trash(id) }; assertEquals(now, io { r.get(id)!!.trashedAt }); io { r.restore(id) }; assertNull(io { r.get(id)!!.trashedAt }); io { r.trash(id) }
        val start = now; now = start + 29 * DocumentList.DAY; assertEquals(0, io { r.purge(DocumentList.purgeBefore(now, now)) }); assertEquals("a wrong phone date erased documents", 0, io { r.purge(DocumentList.purgeBefore(now + 900 * DocumentList.DAY, now)) }); now = start + 31 * DocumentList.DAY; assertEquals(1, io { r.purge(DocumentList.purgeBefore(now, now)) }); assertNull(text(id)); assertEquals("باقٍ", text(keep))
    }
    @Test fun f_erasedTextIsGoneFromTheFile() {
        val mark = "SECRETMARKERZX"; val other = make("keep this one"); val id = make("before $mark after", *Array(200) { "filler $mark $it" }); io { r.settle() }; fun has() = app.getDatabasePath(name).parentFile!!.listFiles()!!.filter { it.name.startsWith(name) }.any { it.readBytes().toString(Charsets.ISO_8859_1).lowercase().contains(mark.lowercase()) }
        assertTrue("the check itself is blind", has()); io { r.trash(id); r.erase(listOf(id)) }; assertFalse("erased text is still inside the file", has()); assertEquals("keep this one", text(other)); io { r.eraseAll() }; assertTrue(io { r.documents.first() }.isEmpty()); assertTrue(find("keep").isEmpty())
    }
    @Test fun g_fullStorageKeepsTheOldTextAndRecovers() {
        val id = make("نص محفوظ"); val b = io { r.load(id)!!.blocks[0] }; val pages = 60; io { r.raw("PRAGMA max_page_count = $pages") }; val big = DocumentChange(id, 2, List(300) { Block(r.newBlockId(), 5000L + it, "كلام كثير يملأ المساحة ".repeat(40)) }, emptyList(), "x", "", 1, 1, 0, false)
        try { io { r.save(big) }; fail("the storage was not full") } catch (e: Exception) { log("DATA full storage: ${e.javaClass.simpleName} ${e.message?.take(90)}"); assertEquals(SaveError.NO_SPACE, DocumentRepository.reason(e)) }
        assertEquals("half a save stayed", "نص محفوظ", text(id)); io { r.raw("PRAGMA max_page_count = 1000000") }; io { r.save(big) }; assertTrue(text(id)!!.length > 100_000); assertEquals(b.text, io { r.load(id)!!.blocks[0].text })
    }
    @Test fun h_aDamagedFileIsKeptNotDeleted() {
        make("مهم جدًا"); io { r.settle() }; r.close(); val f = app.getDatabasePath(name); File(f.path + "-wal").delete(); val bytes = f.readBytes(); bytes.fill(0x5A, 0, 8000); f.writeBytes(bytes); r = DocumentRepository(app, name) { now }
        try { io { r.documents.first() }; fail("a damaged file opened") } catch (e: Exception) { log("DATA damaged: ${e.message?.take(90)}") }
        val kept = io { r.startFresh() }; val k = File(f.parentFile, kept); assertTrue(k.exists()); assertTrue("the old file changed", k.readBytes().contentEquals(bytes)); val id = Kit.io { Kit.make(null, listOf("بداية"), r) }; assertEquals("بداية", text(id))
    }
    @Test fun i_anErasedDocumentDoesNotComeBack() {
        val id = make("سيُحذف"); val b = io { r.load(id)!!.blocks }; io { r.erase(listOf(id)) }; io { r.save(DocumentChange(id, 5, b, emptyList(), "شبح", "", 1, 1, 0, false)) }; assertNull(text(id)); assertTrue(find("سيحذف").isEmpty())
    }
    @Test fun j_sharedCopyIsTheText() {
        val id = make("أول", "", "ثالث 😀", title = "تقرير: 2026/12"); val f = io { r.exportText(id, "مستند")!! }; assertEquals("أول\n\nثالث 😀", f.readText()); assertEquals("تقرير 2026 12.txt", f.name); val g = io { r.exportText("", "نص", "مستند") }; assertEquals("مستند.txt", g.name); assertFalse("old copies pile up", f.exists()); assertTrue(f.path.startsWith(app.cacheDir.path))
    }
    @Test fun k_twoSavesTogether() { val ids = io { coroutineScope { (0 until 12).map { n -> async(kotlinx.coroutines.Dispatchers.IO) { Kit.make("م$n", listOf("نص $n"), r) } }.awaitAll() } }; assertEquals(12, ids.toSet().size); ids.forEachIndexed { n, id -> assertEquals("نص $n", text(id)) } }
    @Test fun l_aThousandDocuments() {
        val t = System.nanoTime(); repeat(1000) { n -> io { Kit.make("مستند $n", listOf("محتوى رقم $n", "سطر مشترك"), r) } }; val ms = (System.nanoTime() - t) / 1e6; val s = System.nanoTime(); assertEquals(1000, find("مشترك").size); val f = (System.nanoTime() - s) / 1e6
        val l = System.nanoTime(); val all = io { r.documents.first() }; val sorted = DocumentList.sorted(all, ly.emad.matn.model.Sort(ly.emad.matn.model.SortBy.NAME, false)); log(Kit.fmt("DATA 1000 documents made in %.0f ms, search in all %.0f ms, list by name %.0f ms", ms, f, (System.nanoTime() - l) / 1e6)); assertEquals(1000, sorted.size); assertTrue(f < 1500)
    }
    @Test fun m_theListHearsEveryChange() {
        val seen = kotlinx.coroutines.flow.MutableStateFlow<List<String>>(emptyList()); val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default); val job = scope.launch { r.documents.collect { l -> seen.value = l.map { it.title } } }; var slowest = 0.0
        try { repeat(80) { n -> io { r.eraseAll() }; make("سطر $n"); val t = System.nanoTime(); io { kotlinx.coroutines.withTimeout(5000) { seen.first { it == listOf("سطر $n") } } }; slowest = maxOf(slowest, (System.nanoTime() - t) / 1e6) } } finally { job.cancel() }; log(Kit.fmt("DATA the list followed 80 changes, slowest %.0f ms", slowest))
    }
}
