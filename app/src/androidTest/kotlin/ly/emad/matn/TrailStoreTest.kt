package ly.emad.matn

import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import ly.emad.matn.Kit.app
import ly.emad.matn.Kit.io
import ly.emad.matn.Kit.log
import ly.emad.matn.Kit.ui
import ly.emad.matn.data.DocumentRepository
import ly.emad.matn.editor.EditorEngine
import ly.emad.matn.model.*
import ly.emad.matn.trail.PhoneSeal
import ly.emad.matn.trail.TrailList
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Random

/** سجل التغييرات على قاعدة حقيقية: يبقى بعد الإغلاق، ويطابق النص، وتظهر فيه كل يد تعبث به. */
@RunWith(AndroidJUnit4::class)
class TrailStoreTest {
    @get:org.junit.Rule val watch = Watch()
    private var now = 1_800_000_000_000L; private lateinit var r: DocumentRepository; private val name = "trail.db"; private var key = Seal.Key(ByteArray(32) { 5 })
    private fun wipe() = app.getDatabasePath(name).parentFile!!.listFiles()!!.filter { it.name.startsWith(name) }.forEach { it.delete() }
    private fun repo() = DocumentRepository(app, name, clock = { now }, makeSeal = { key })
    private fun reopen() { r.close(); r = repo() }
    @Before fun open() { app.getDatabasePath(name).parentFile!!.mkdirs(); wipe(); r = repo(); io { r.load(-1) } }
    @After fun close() { r.close(); wipe() }

    /** المستند مفتوحًا كما تفتحه الشاشة. */
    private inner class Open(val id: Long, new: Boolean = false) { val c = io { r.load(id) }; val e = ui { EditorEngine(c?.blocks ?: emptyList(), r::newBlockId).also { it.style(null, 48f, Color.BLACK, 16, 40, 200); it.resize(900, 1500); it.trailFrom(c?.trail ?: 1); it.clock = { now } } }; private var rev = if (new) 0L else ui { e.revision }; private var create = new
        init { if (c != null && c.trail > 1) { val l = io { r.steps(id, c.trail) }; ui { e.remember(l) } } }
        fun save() { val c = ui { e.changes(id, rev, create) }; io { r.save(c) }; ui { e.saved(c) }; rev = c.revision; create = false; now += 700 }
        fun state() = ui { "${e.text}|${e.runsOf(0, e.text.length)}|${e.stylesOf(0, e.text.length)}" }
        fun put(at: Int, s: String) = ui { e.select(at); e.insert(s) } }
    private fun fresh() = Open(io { r.newDocumentId() }, true)
    private fun state(p: Replay) = "${p.text}|${p.runs}|${p.styles}"
    private fun seqs(id: Long) = io { r.trail(id)!!.lines.map { it.seq } }
    private fun written(vararg s: String): Long { val d = fresh(); for (x in s) { d.put(d.e.text.length, x); d.save() }; return d.id }
    private fun proof(id: Long) = io { r.proof(id) }

    @Test fun a_everyVersionComesBackAndUndoGoesOnAfterClosing() {
        val rnd = Random(33); val bits = listOf("\n", "كلمة ", "سطر\nثانٍ\n", "abc 12", "مُراجعةُ", "😀", " "); var rows = 0; var opened = 0
        repeat(6) { round ->
            var d = fresh(); val shots = HashMap<Long, String>(); val id = d.id; if (round == 0) { d.put(0, "كلام طويل بلا سطر جديد ".repeat(500)) }; d.save(); shots[seqs(id)[0]] = d.state()
            repeat(150) { n ->
                now += rnd.nextInt(3000)
                ui { val e = d.e; val a = rnd.nextInt(e.text.length + 1); e.select(a, minOf(e.text.length, a + if (rnd.nextInt(4) == 0) rnd.nextInt(200) else rnd.nextInt(10)), show = false)
                    when (rnd.nextInt(13)) { 0, 1, 2, 3 -> e.insert(bits[rnd.nextInt(bits.size)]); 4 -> e.bold(!e.current().bold); 5 -> e.format { it.copy(ink = Ink.entries[rnd.nextInt(7)], size = Sizes.all[rnd.nextInt(16)]) }; 6 -> e.paragraph { it.copy(look = Look.entries[rnd.nextInt(3)], line = ParaStyle.LINES[rnd.nextInt(5)]) }; 7 -> e.list(ListKind.NUMBER); 8 -> e.backspace()
                        9 -> { val f = Finder.find(e.text.toString(), "كلمة", max = Int.MAX_VALUE); e.replace(f, if (rnd.nextBoolean()) "" else "لفظة", "كلمة") }; 10 -> e.paint(Fmt(bold = true, size = 18)); 11 -> e.undo(); else -> e.redo() } }
                if (rnd.nextInt(3) == 0 || n == 149) { d.save(); val last = seqs(id)[0]; shots[last] = d.state()
                    if (rnd.nextInt(8) == 0) { val was = d.state(); if (rnd.nextBoolean()) reopen(); d = Open(id); opened++; assertEquals("opened again", was, d.state()) } }
            }
            val all = seqs(id); assertEquals("no hole and no repeat", (all.size downTo 1).map { it.toLong() }, all); rows += all.size; assertEquals(Proof.WHOLE, proof(id))
            for ((s, w) in shots) assertEquals("round $round after row $s", w, state(io { r.back(id, s) }!!))
            // الرجوع خطوة في السجل، والتراجع عنه يعيد الحاضر
            val end = d.state(); val target = shots.keys.sorted().let { it[it.size / 2] }; val p = io { r.back(id, target) }!!; val changed = ui { d.e.restore(p, target) }; assertEquals(shots[target], d.state()); d.save(); assertEquals(Proof.WHOLE, proof(id)); if (changed) { assertEquals(target, Trail.note(io { r.trail(id)!!.lines[0].note })!!.target); d = Open(id); assertTrue(ui { d.e.undo() }); assertEquals("undoing a return", end, d.state()); d.save() }
            // كل ما يمكن التراجع عنه بعد الفتح يُرجع إلى حالة كان عليها المستند فعلًا
            d = Open(id); while (ui { d.e.redo() }) Unit; var u = 0; while (ui { d.e.undo() }) u++; d.save(); assertTrue("undo after closing", u > 20); assertEquals(Proof.WHOLE, proof(id)); var y = 0; while (ui { d.e.redo() }) y++; assertEquals(u, y); d.save()
        }
        log("TRAIL $rows rows in 6 documents, opened again $opened times, every kept version came back exactly")
    }
    @Test fun b_undoAfterClosingReachesTheEmptyPage() { val d = fresh(); for (s in listOf("أول ", "ثانٍ ", "ثالث")) { d.put(d.e.text.length, s); now += 5000; d.save() }; reopen(); val o = Open(d.id); assertEquals("أول ثانٍ ثالث", ui { o.e.text.toString() }); repeat(3) { assertTrue(ui { o.e.undo() }) }; assertEquals("", ui { o.e.text.toString() }); assertFalse(ui { o.e.undo() }); o.save(); reopen(); val p = Open(d.id); assertTrue("redo after closing", ui { p.e.canRedo }); repeat(3) { assertTrue(ui { p.e.redo() }) }; assertEquals("أول ثانٍ ثالث", ui { p.e.text.toString() }) }

    private fun tampered(what: String, sql: (Long) -> String, laterToo: Boolean = true) { val id = written("سطر أول\n", "سطر ثانٍ\n", "سطر ثالث", "ورابع"); assertEquals(Proof.WHOLE, proof(id)); io { r.raw(sql(id)) }; assertEquals(what, Proof.CHANGED, proof(id)); if (laterToo) { val d = Open(id); d.put(0, "بعدها "); d.save(); assertEquals("$what, and then a normal edit", Proof.CHANGED, proof(id)); reopen(); assertEquals(Proof.CHANGED, proof(id)) } }
    @Test fun c_everyKindOfTamperingShows() {
        tampered("a note", { "UPDATE trail SET note = replace(note, 'ثالث', 'خامس') WHERE docId = $it AND seq = 4" }); tampered("the edit itself", { "UPDATE trail SET body = replace(body, 'ثانٍ', 'ثاني') WHERE docId = $it AND seq = 3" }); tampered("a time", { "UPDATE trail SET ended = ended - 86400000 WHERE docId = $it AND seq = 3" }); tampered("a kind", { "UPDATE trail SET kind = 'f' WHERE docId = $it AND seq = 3" })
        tampered("a row from the middle", { "DELETE FROM trail WHERE docId = $it AND seq = 3" }); tampered("the last row", { "DELETE FROM trail WHERE docId = $it AND seq = 5" }); tampered("the first row", { "DELETE FROM trail WHERE docId = $it AND seq = 1" }); tampered("two rows swapped", { "UPDATE trail SET seq = CASE seq WHEN 3 THEN 40 ELSE seq END WHERE docId = $it" }); tampered("the head", { "DELETE FROM trail_head WHERE docId = $it" }); tampered("the start time", { "UPDATE trail_head SET born = born - 1 WHERE docId = $it" }); tampered("the start kind", { "UPDATE trail_head SET origin = 'old' WHERE docId = $it" })
        tampered("the text behind the log", { "UPDATE block SET text = replace(text, 'سطر', 'شطر') WHERE docId = $it" }, laterToo = false); tampered("a damaged row", { "UPDATE trail SET body = substr(body, 1, 9) WHERE docId = $it AND seq = 4" })
        // صف من مستند آخر لا يُقبل مكان صف هنا
        val a = written("واحد", "اثنان"); val b = written("ثلاثة", "أربعة"); io { r.raw("UPDATE trail SET (note, body, mac, began, ended) = (SELECT note, body, mac, began, ended FROM trail WHERE docId = $b AND seq = 2) WHERE docId = $a AND seq = 2") }; assertEquals(Proof.CHANGED, proof(a)); assertEquals(Proof.WHOLE, proof(b))
    }
    @Test fun d_aLostKeyIsSaidAndNotCalledTampering() { val id = written("قبل ", "المفتاح"); key = Seal.Key(ByteArray(32) { 9 }); reopen(); assertEquals(Proof.UNKNOWN, proof(id)); val d = Open(id); d.put(0, "بعد "); d.save(); assertEquals(Proof.UNKNOWN, proof(id)); assertTrue(ui { d.e.undo() }); io { r.raw("UPDATE trail SET note = 'x' WHERE docId = $id AND seq = 4") }; assertEquals("a change under the new key still shows", Proof.CHANGED, proof(id)); val n = written("جديد"); assertEquals(Proof.WHOLE, proof(n)) }
    @Test fun e_documentsFromBeforeTheLog() {
        val id = written("مستند قديم", " وتكملته"); for (q in listOf("DROP TABLE trail", "DROP TABLE trail_head", "PRAGMA user_version = 2")) io { r.raw(q) }; reopen(); assertEquals("مستند قديم وتكملته", Kit.text(id, r)); assertNull("nothing recorded yet", io { r.trail(id) }); assertEquals(Proof.WHOLE, proof(id)); val d = Open(id); assertFalse(ui { d.e.canUndo }); d.save(); assertNull("opening is not a change", io { r.trail(id) })
        d.put(0, "الآن "); d.save(); val b = io { r.trail(id)!! }; assertEquals(TrailKind.OLDER, b.origin); assertEquals(2, b.lines.size); assertEquals(Proof.WHOLE, proof(id)); assertEquals("مستند قديم وتكملته", io { r.back(id, 1) }!!.text.toString())
    }
    @Test fun f_copiesKeepTheLogOfTheirOriginal() {
        val id = written("أصل ", "ثم زيادة"); io { r.rename(id, "العقد") }; val n = io { r.duplicate(id, "نسخة")!! }; assertEquals(Proof.WHOLE, proof(n)); val b = io { r.trail(n)!! }; assertEquals(4, b.lines.size); assertEquals(TrailKind.COPIED.code, b.lines[0].kind); assertEquals("العقد", Trail.note(b.lines[0].note)!!.about); val d = Open(n); assertTrue("undo goes on in the copy", ui { d.e.undo() }); d.save(); assertEquals(Proof.WHOLE, proof(n)); assertEquals("the original is untouched", 3, io { r.trail(id)!! }.lines.size)
        io { r.raw("UPDATE trail SET note = 'x' WHERE docId = $id AND seq = 2") }; val m = io { r.duplicate(id, "نسخة 2")!! }; assertEquals("a copy does not wash a changed log", Proof.CHANGED, proof(m))
        val p = io { r.create(listOf(Block(r.newBlockId(), 1000, "نظيف")), "نظيف", "كشف أسعار") }; assertEquals(TrailKind.FROM_PAPER, io { r.trail(p)!! }.origin); assertEquals("كشف أسعار", Trail.note(io { r.trail(p)!! }.lines[0].note)!!.about)
    }
    @Test fun g_aVeryLongLogDropsItsOldestAndSaysSo() {
        val d = fresh(); d.put(0, "نص"); d.save(); val id = d.id; val rows = (3L..5600L).map { TrailEntry(it, TrailKind.FORMAT, now + it, now + it, listOf(Edit.Look(0, Runs.of(2), Runs.of(2, Fmt(bold = it % 2 == 0L)), null, null))) }; val n = io { r.load(id)!! }; val t = System.nanoTime(); io { r.save(DocumentChange(id, 50, n.blocks, emptyList(), "نص", "", 1, 2, 0, false, trail = rows)) }; val ms = (System.nanoTime() - t) / 1e6
        val b = io { r.trail(id)!! }; assertTrue("${b.lines.size} rows", b.lines.size in 4000..5000); assertTrue(b.first > 1); assertEquals(5600L, b.last); assertEquals(Proof.WHOLE, proof(id)); assertNull(io { r.back(id, 5) }); assertNotNull(io { r.back(id, b.first) }); val o = Open(id); ui { while (o.e.undo()) Unit }; o.save(); assertEquals(Proof.WHOLE, proof(id)); val t2 = System.nanoTime(); assertEquals(Proof.WHOLE, proof(id)); val check = (System.nanoTime() - t2) / 1e6
        // حفظ حرف واحد لا يبطؤ مع طول السجل
        val typed = (0 until 40).map { o.put(0, "ك"); now += 4000; val a = System.nanoTime(); o.save(); (System.nanoTime() - a) / 1e6 }.sorted(); val x = fresh(); val small = (0 until 40).map { x.put(0, "ك"); now += 4000; val a = System.nanoTime(); x.save(); (System.nanoTime() - a) / 1e6 }.sorted()
        log(Kit.fmt("SPEED trail: 5598 rows in one save %.0f ms, checking the whole log %.0f ms, one letter saved %.1f ms with a full log and %.1f ms with a new one", ms, check, typed[20], small[20])); assertTrue(typed[20] < 60)
    }
    @Test fun h_aFullPhoneKeepsTextAndLogTogether() {
        val id = written("محفوظ "); val rows = seqs(id); io { r.raw("PRAGMA max_page_count = 70") }; val d = Open(id); d.put(0, "كلام كثير يملأ المساحة ".repeat(20000)); try { d.save(); fail("the storage was not full") } catch (e: Exception) { assertEquals(SaveError.NO_SPACE, DocumentRepository.reason(e)) }
        assertEquals("محفوظ ", Kit.text(id, r)); assertEquals(rows, seqs(id)); assertEquals(Proof.WHOLE, proof(id)); io { r.raw("PRAGMA max_page_count = 1000000") }; d.save(); assertTrue(Kit.text(id, r)!!.length > 100_000); assertEquals(rows.size + 1, seqs(id).size); assertEquals(Proof.WHOLE, proof(id)); assertEquals("محفوظ ", io { r.back(id, 2) }!!.text.toString())
    }
    @Test fun i_erasedWithItsDocument() { val mark = "ERASEDMARKQX"; val id = written("before ", "$mark ", "after"); val keep = written("يبقى"); val d = Open(id); ui { d.e.delete(7, 7 + mark.length) }; d.save(); io { r.settle() }; fun has(): Boolean { return app.getDatabasePath(name).parentFile!!.listFiles()!!.filter { it.name.startsWith(name) }.any { mark in it.readBytes().toString(Charsets.ISO_8859_1) } }; assertTrue("the check is blind", has()); io { r.trash(id); r.erase(listOf(id)) }; assertFalse("the log of an erased document is still in the file", has()); assertNull(io { r.trail(id) }); assertEquals(Proof.WHOLE, proof(keep)); io { r.eraseAll() }; assertNull(io { r.trail(keep) }); assertTrue(io { r.documents.first() }.isEmpty()) }
    @Test fun j_theKeyOfThisPhone() {
        val f = File(app.noBackupFilesDir, "test-trail.key"); fun clean() { app.noBackupFilesDir.listFiles()!!.filter { it.name.startsWith("test-trail") }.forEach { it.delete() } }; clean(); val a = PhoneSeal.open(app, "test-trail.key"); val t = System.nanoTime(); val b = PhoneSeal.open(app, "test-trail.key"); val ms = (System.nanoTime() - t) / 1e6; assertEquals(a.id, b.id); assertTrue(a.mac("x".toByteArray()).contentEquals(b.mac("x".toByteArray()))); assertEquals("the key file is not locked by the phone", 1, f.readBytes()[0].toInt())
        f.writeBytes(f.readBytes().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }); val c = PhoneSeal.open(app, "test-trail.key"); assertNotEquals(a.id, c.id); assertEquals(c.id, PhoneSeal.open(app, "test-trail.key").id); assertTrue("the old key file is kept", app.noBackupFilesDir.listFiles()!!.any { it.name.startsWith("test-trail.key.lost") }); f.writeBytes(ByteArray(0)); PhoneSeal.open(app, "test-trail.key"); clean(); log(Kit.fmt("SPEED opening the seal key %.0f ms, once while the app runs", ms))
    }
    @Test fun k_theListAsShown() {
        val d = fresh(); d.put(0, "كلمة أولى"); now += 5000; d.save(); ui { d.e.select(0, 4); d.e.bold(true) }; d.save(); ui { d.e.undo() }; d.save(); val c = fresh().also { it.put(0, "س"); it.e.let { e -> ui { val i = e.text.length; e.delete(i - 1, i, true) } }; it.save() }
        val l = TrailList.of(io { r.trail(d.id)!! }).flatMap { it.items }; val res = Prefs.localized(app).resources; assertEquals(listOf(TrailKind.UNDO, TrailKind.FORMAT, TrailKind.WRITE, TrailKind.BORN), l.map { it.kind }); assertTrue(l[1].undone); assertFalse(l[2].undone); assertEquals("كلمة أولى", TrailList.pair(l[2])!!.second); assertEquals(res.getString(R.string.trail_undo) + ": " + res.getString(R.string.trail_format), TrailList.title(res, l[0])); assertEquals(res.getString(R.string.bold), TrailList.tags(res, l[1])); assertTrue(TrailList.of(io { r.trail(c.id)!! }).flatMap { it.items }.isNotEmpty())
        val now0 = now; now += 3 * 86_400_000L; d.put(0, "بعد أيام "); d.save(); assertEquals(2, TrailList.of(io { r.trail(d.id)!! }).size); now = now0
    }
    @Test fun m_halfAnEmojiIsNotTampering() { val id = written("أ😀ب"); val d = Open(id); ui { d.e.select(2); assertEquals("the cursor never stands inside an emoji", 1, d.e.caret); d.e.text.delete(2, 3) }; d.save(); d.put(0, "ثم "); d.save(); assertEquals(Proof.WHOLE, proof(id)); val o = Open(id); assertTrue(ui { o.e.undo() }); assertTrue(ui { o.e.undo() }); val s = ui { o.e.text.toString() }; assertTrue(s, s.length == 4 && s.first() == 'أ' && s.last() == 'ب'); o.save(); assertEquals(Proof.WHOLE, proof(id)) }
    @Test fun l_paperChangesAreRecordedToo() { io { r.putPaper(77, listOf("سطر"), "ورقة") }; assertEquals(TrailKind.BORN, io { r.trail(77)!! }.origin); io { r.record(77, TrailKind.WORD, listOf("1", "40", "40", "65")); r.record(77, TrailKind.UNDO, listOf("1", "40", "65", "40")); r.putPaper(77, listOf("سطر آخر")) }; assertEquals(3, io { r.trail(77)!! }.lines.size); assertEquals(Proof.WHOLE, proof(77)); io { r.raw("DELETE FROM trail WHERE docId = 77"); r.raw("DELETE FROM trail_head WHERE docId = 77"); r.record(77, TrailKind.WORD_OFF, listOf("1", "أ", "أ", ""), earlier = 3) }; val b = io { r.trail(77)!! }; assertEquals("3", Trail.note(b.lines.last().note)!!.about); io { r.record(999, TrailKind.WORD) }; assertNull(io { r.trail(999) }) }
}
