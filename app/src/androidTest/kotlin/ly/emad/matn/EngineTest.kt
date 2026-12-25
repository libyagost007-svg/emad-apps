package ly.emad.matn

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.text.Selection
import android.text.StaticLayout
import android.text.TextPaint
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.ExtractedTextRequest
import androidx.core.content.res.ResourcesCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import ly.emad.matn.Kit.app
import ly.emad.matn.Kit.log
import ly.emad.matn.Kit.ui
import ly.emad.matn.editor.ClipResult
import ly.emad.matn.editor.Clips
import ly.emad.matn.editor.EditorConnection
import ly.emad.matn.editor.EditorEngine
import ly.emad.matn.editor.HardwareKeys
import ly.emad.matn.model.Block
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Random
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class EngineTest {
    @get:org.junit.Rule val watch = Watch()
    private var ids = 0L
    private val amiri by lazy { ResourcesCompat.getFont(app, R.font.amiri)!! }
    private fun engine(text: String = "", w: Int = 900, h: Int = 1500, limit: Int = 3_000_000): EditorEngine {
        val e = EditorEngine(if (text.isEmpty()) emptyList() else text.split("\n").mapIndexed { i, t -> Block(++ids, (i + 1) * 1000L, t) }, { ++ids }, true, limit); e.style(amiri, 48f, Color.BLACK, 16, 40, 200); e.resize(w, h); return e
    }
    private fun link(e: EditorEngine, said: (Int, ClipResult) -> Unit = { _, _ -> }) = EditorConnection(View(app), e, Clips(app, e), said)
    /** يحفظ التغييرات كما تفعل قاعدة البيانات، ثم يعيد بناء النص منها. */
    private class Store { val rows = HashMap<Long, Block>(); var rev = 0L
        fun take(e: EditorEngine, fail: Boolean) { val c = e.changes(1, rev, false); if (fail) return; c.removed.forEach { rows.remove(it) }; c.upserts.forEach { rows[it.id] = it }; rev = c.revision; e.saved(rev) }
        fun text() = buildString { rows.values.sortedBy { it.position }.forEachIndexed { i, b -> if (i > 0 && !b.joined) append('\n'); append(b.text) } } }
    private fun check(e: EditorEngine) {
        var s = 0; val t = e.text
        for ((i, p) in e.paragraphs.withIndex()) { val last = i == e.paragraphs.lastIndex; assertTrue("empty paragraph $i of ${e.paragraphs.size}", p.len > 0 || last); assertTrue("long", p.len <= EditorEngine.LONG + 1); for (k in s until s + p.len - 1) if (t[k] == '\n') fail("newline inside paragraph $i"); s += p.len }
        assertEquals(t.length, s); if (t.isNotEmpty() && t.last() == '\n') assertEquals(0, e.paragraphs.last().len)
        assertEquals("two paragraphs share an id", e.paragraphs.size, e.paragraphs.map { it.id }.toSet().size)
    }

    @Test fun a01_tenThousandRandomEditsStayTrue() = ui {
        val r = Random(11); val bits = listOf("\n", "", "كلمة", "سطر\nثانٍ\n", "abc 12", "مُراجعةُ", "😀", "\n\n", "👨‍👩‍👧", "،")
        repeat(20) { round ->
            val start = Kit.paragraphs(30).joinToString("\n"); val e = engine(start); val model = StringBuilder(start); val store = Store()
            repeat(500) { n ->
                val a = r.nextInt(model.length + 1); val b = minOf(model.length, a + if (r.nextInt(6) == 0) r.nextInt(900) else r.nextInt(12)); var s = bits[r.nextInt(bits.size)]; if (r.nextInt(40) == 0) s = "كلام طويل بلا سطر جديد ".repeat(500)
                e.text.replace(a, b, s); model.replace(a, b, ly.emad.matn.model.Clean.text(s))
                if (e.text.length != model.length) fail("length ${e.text.length} ${model.length}")
                if (n % 5 == 0) check(e); if (n % 9 == 0) e.scrollBy(r.nextInt(4000) - 2000f); if (n % 7 == 0) store.take(e, r.nextInt(4) == 0); if (n % 50 == 0) { val again = e.isRtl(e.top); val f = engine(e.text.toString()); assertEquals(f.isRtl(f.indexAt(e.startOf(e.top))), again) }
            }
            // أنصاف الرموز التي يقطعها التعديل العشوائي تُقارن كما هي
            assertEquals(model.toString(), e.text.toString()); store.take(e, false); assertEquals(model.toString(), store.text()); check(e)
            val f = EditorEngine(store.rows.values.sortedBy { it.position }, { ++ids }); assertEquals("reload", model.toString(), f.text.toString()); assertEquals(e.counts().words, f.counts().words); assertEquals(e.counts().chars, f.counts().chars)
        }
        log("ENGINE 10000 random edits, 0 wrong")
    }
    @Test fun a02_layoutsMatchAFreshDocument() = ui {
        val r = Random(3); val e = engine(Kit.paragraphs(60).joinToString("\n"))
        repeat(300) { val a = r.nextInt(e.text.length + 1); e.text.replace(a, minOf(e.text.length, a + r.nextInt(30)), listOf("\n", "كلمة ", "", "x")[r.nextInt(4)]); e.scrollBy(r.nextInt(600) - 300f); for (i in e.top until minOf(e.top + 8, e.paragraphs.size)) e.lay(i) }
        val f = engine(e.text.toString()); assertEquals(f.paragraphs.size, e.paragraphs.size); for (i in e.paragraphs.indices) { assertEquals("height of $i", f.lay(i).height, e.lay(i).height); assertEquals(f.lay(i).layout!!.text.toString(), e.lay(i).layout!!.text.toString()) }
    }
    @Test fun a03_keyboardComposesDeletesAndBreaksLines() = ui {
        val e = engine(); val c = link(e)
        c.setComposingText("مر", 1); c.setComposingText("مرح", 1); c.setComposingText("مرحبا", 1); assertEquals("مرحبا", e.text.toString()); assertEquals(0, BaseInputConnection.getComposingSpanStart(e.text)); c.commitText("مرحبًا ", 1); assertEquals("مرحبًا ", e.text.toString()); assertTrue(BaseInputConnection.getComposingSpanStart(e.text) < 0)
        c.commitText("\n", 1); c.commitText("ثانٍ", 1); assertEquals(2, e.paragraphs.size); c.deleteSurroundingText(2, 0); assertEquals("مرحبًا \nثا", e.text.toString()); repeat(3) { c.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL)) }; assertEquals("مرحبًا ", e.text.toString()); assertEquals(1, e.paragraphs.size)
        c.beginBatchEdit(); c.setComposingRegion(0, 6); c.setComposingText("أهلًا", 1); c.finishComposingText(); c.endBatchEdit(); assertEquals("أهلًا ", e.text.toString()); assertEquals(5, e.caret)
        c.setSelection(0, 5); assertEquals("أهلًا", c.getSelectedText(0).toString()); c.commitText("x", 1); assertEquals("x ", e.text.toString()); c.performEditorAction(0); assertEquals("x\n ", e.text.toString()); check(e)
    }
    @Test fun a04_backspaceTakesTheRightPiece() = ui {
        fun after(s: String, n: Int = 1): String { val e = engine(s); e.select(e.text.length); repeat(n) { e.backspace() }; return e.text.toString() }
        assertEquals("كتاب", after("كتابٌ")); assertEquals("مَد", after("مَدّ")); assertEquals("a", after("a👨‍👩‍👧‍👦")); assertEquals("a", after("a🇱🇾")); assertEquals("a", after("a❤️")); assertEquals("", after("😀")); assertEquals("a", after("a\n")); assertEquals("", after("", 3))
        val e = engine("a😀b"); val c = link(e); e.select(3); c.deleteSurroundingText(1, 0); assertEquals("half an emoji stayed", "ab", e.text.toString())
        val f = engine("أبجد هوز"); f.select(0); f.forwardDelete(); assertEquals("بجد هوز", f.text.toString()); f.select(0, 4); f.backspace(); assertEquals("هوز", f.text.toString())
    }
    @Test fun a05_keyboardButtonsCopyPasteSelectAll() = ui {
        val e = engine("السطر الأول\nالثاني"); val seen = ArrayList<ClipResult>(); val c = link(e) { _, r -> seen += r }
        assertTrue(c.performContextMenuAction(android.R.id.selectAll)); assertEquals(0, e.selectionStart); assertEquals(e.text.length, e.selectionEnd)
        assertFalse(c.performContextMenuAction(android.R.id.shareText)); assertEquals(0, seen.size)
    }
    @Test fun a06_extractedTextIsAWindowWithRightOffsets() = ui {
        val e = engine(Kit.paragraphs(4000).joinToString("\n")); assertTrue(e.text.length > 300_000); val c = link(e); e.select(200_000, 200_010); val x = c.getExtractedText(ExtractedTextRequest(), 0)
        assertTrue(x.text.length < 20_000); assertEquals(200_000, x.startOffset + x.selectionStart); assertEquals(200_010, x.startOffset + x.selectionEnd); assertEquals(e.text.substring(200_000, 200_010), x.text.substring(x.selectionStart, x.selectionEnd)); assertTrue(c.getTextBeforeCursor(1_000_000, 0)!!.length <= 4000)
    }
    @Test fun a07_aMillionLettersAndOneEndlessParagraph() = ui {
        val e = engine("قبل\nبعد"); e.select(3); val big = Kit.paragraphs(9000).joinToString("\n").take(1_000_000); var t = System.nanoTime(); e.insert(big); val ms = (System.nanoTime() - t) / 1e6; check(e); assertEquals("قبل${big}\nبعد".length, e.text.length); assertEquals(3 + big.length, e.caret)
        t = System.nanoTime(); e.changes(1, 0, false); val ch = (System.nanoTime() - t) / 1e6
        val one = "كلمة بعد كلمة من غير سطر جديد ".repeat(17000); val f = engine(); t = System.nanoTime(); f.insert(one); val m2 = (System.nanoTime() - t) / 1e6; check(f); assertEquals("the text itself changed", one, f.text.toString()); f.select(one.length / 2); val times = (0 until 30).map { val a = System.nanoTime(); f.insert("ك"); f.lay(f.indexAt(f.caret)); (System.nanoTime() - a) / 1e6 }.sorted()
        log(Kit.fmt("ENGINE paste of 1M letters %.0f ms, collecting it for saving %.0f ms; one paragraph of %d letters %.0f ms, a letter in its middle %.1f ms (max %.1f)", ms, ch, one.length, m2, times[15], times.last())); assertTrue(ms < 4000); assertTrue(times[15] < 60)
        val s = Store(); s.take(f, false); assertEquals(f.text.toString(), s.text()); f.delete(0, f.text.length - 40); check(f); s.take(f, false); assertEquals(f.text.toString(), s.text()); assertEquals("pieces of the long paragraph never joined again", 1, f.paragraphs.size)
    }
    @Test fun a08_hamzaAndMarksAreNotCut() = ui {
        for ((n, face) in listOf("amiri" to amiri, "plex" to ResourcesCompat.getFont(app, R.font.plex)!!)) for (t in listOf("أإآ لأُلُّ ـًّ", "اللَّهُ إِنَّ ٱلْحَمْدَ", "يَحْيَى ؤئء", "Ägjp Éq")) {
            val tp = TextPaint(1).apply { textSize = 100f; typeface = face }; val l = StaticLayout.Builder.obtain(t, 0, t.length, tp, 1400).setIncludePad(true).setUseLineSpacingFromFallbacks(true).build(); val b = Bitmap.createBitmap(1400, l.height + 400, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.translate(0f, 200f); l.draw(c); var over = 0; for (y in 0 until b.height) for (x in 0 until 1400 step 2) if (Color.alpha(b.getPixel(x, y)) > 60) { if (y < 200) over = maxOf(over, 200 - y); if (y >= 200 + l.height) over = maxOf(over, y - 199 - l.height); break }
            log("HAMZA $n «$t» outside its line: $over px of 100"); assertTrue("$n cuts «$t» by $over", over <= 12)   // ما يخرج يُرسم في الفراغ بين الفقرات ولا يُقص
        }
    }
    @Test fun a09_scrollingNeverLeavesTheDocument() = ui {
        val e = engine(Kit.paragraphs(900).joinToString("\n")); val r = Random(4); var last = -1f
        repeat(2000) { val d = (r.nextInt(6000) - 3000).toFloat(); val m = e.scrollBy(d); assertTrue(abs(m) <= abs(d) + 1); assertTrue(e.topOffset >= 0); assertTrue(e.top in e.paragraphs.indices); assertTrue(e.topOffset <= e.lay(e.top).height + 40) }
        while (e.scrollBy(-50_000f) != 0f) Unit; assertEquals(0, e.top); assertEquals(0f, e.topOffset); var guard = 0; while (e.scrollBy(3000f) > 0f && guard++ < 2000) { assertTrue("progress went back", e.progress >= last - .001f); last = e.progress }
        val end = e.caretAt(e.text.length)!!; assertTrue("the last line is out of reach", end.bottom <= e.height && end.top >= 0); assertEquals(0f, e.scrollBy(500f)); assertTrue("layouts kept: ${e.paragraphs.count { it.layout != null }}", e.paragraphs.count { it.layout != null } <= 420)
        val s = engine("قصير"); assertEquals(0f, s.scrollBy(300f)); assertTrue(s.fits)
    }
    @Test fun a10_tapAndCursorAgree() = ui {
        val e = engine(Kit.paragraphs(40).joinToString("\n")); val r = Random(8); var wrong = 0; var n = 0
        repeat(400) { e.scrollBy(r.nextInt(800) - 400f); val x = r.nextInt(900).toFloat(); val y = r.nextInt(1500).toFloat(); val o = e.offsetAt(x, y); val c = e.caretAt(o)!!; n++; if (y >= 0 && (y < c.top - 60 || y > c.bottom + 60) && e.caretAt(o + 1)?.let { y in it.top - 60..it.bottom + 60 } != true && y < e.caretAt(e.text.length)?.bottom ?: 1e9f) wrong++ }
        log("ENGINE taps $n, cursor on another line $wrong"); assertTrue("$wrong of $n", wrong <= 4)
    }
    @Test fun a11_directionComesFromTheFirstLetter() = ui {
        val e = engine("عربي English\nEnglish عربي\n123\n\nنص\n- 2026/12/24"); assertEquals(listOf(true, false, false, false, true, true), e.paragraphs.indices.map { e.isRtl(it) })
        e.text.replace(0, e.endOf(1), "كله عربي"); assertTrue("the empty line kept the old direction", e.lay(1).rtl && e.lay(2).rtl)
        val f = engine(); assertTrue(f.isRtl(0)); f.insert("a"); assertFalse(f.lay(0).rtl); f.insert("\n"); assertFalse("a new line forgot the direction", f.lay(1).rtl); f.insert("ب"); assertTrue(f.lay(1).rtl)
    }
    @Test fun a12_hardwareKeysMoveByEye() = ui {
        val e = engine("أبجد هوز\nabc def\nآخر"); val c = Clips(app, e); fun k(code: Int, meta: Int = 0) = HardwareKeys.handle(e, c, KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, meta)) { _, _ -> }
        e.select(0); k(KeyEvent.KEYCODE_DPAD_LEFT); assertEquals(1, e.caret); k(KeyEvent.KEYCODE_DPAD_RIGHT); assertEquals(0, e.caret); k(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.META_SHIFT_ON); assertTrue(e.hasSelection); k(KeyEvent.KEYCODE_DPAD_DOWN); assertEquals(1, e.indexAt(e.caret)); k(KeyEvent.KEYCODE_MOVE_HOME); assertEquals(9, e.caret); k(KeyEvent.KEYCODE_DPAD_RIGHT); assertEquals(10, e.caret); k(KeyEvent.KEYCODE_MOVE_END); assertEquals(16, e.caret); k(KeyEvent.KEYCODE_DPAD_RIGHT); assertEquals(17, e.caret)
        k(KeyEvent.KEYCODE_MOVE_END, KeyEvent.META_CTRL_ON); assertEquals(e.text.length, e.caret); k(KeyEvent.KEYCODE_DEL, KeyEvent.META_CTRL_ON); assertEquals("أبجد هوز\nabc def\n", e.text.toString()); k(KeyEvent.KEYCODE_A, KeyEvent.META_CTRL_ON); assertEquals(e.text.length, e.selectionEnd - e.selectionStart); k(KeyEvent.KEYCODE_ENTER); assertEquals("\n", e.text.toString()); k(KeyEvent.KEYCODE_X); assertEquals("\nx", e.text.toString()); assertFalse(k(KeyEvent.KEYCODE_BACK))
    }
    @Test fun a13_theLimitHoldsAndSaysSo() = ui {
        val e = engine(limit = 1000); var said = 0; e.onLimit = { said++ }; e.insert("ا".repeat(990)); assertEquals(0, said); e.insert("ب".repeat(50)); assertEquals(1000, e.text.length); assertEquals(1, said); e.backspace(); e.backspace(); e.insert("ج"); assertEquals(999, e.text.length); assertEquals(1, said); e.insert("😀"); assertEquals("half an emoji entered", 999, e.text.length); check(e)
    }
    @Test fun a14_rotationKeepsThePlaceAndTheSelection() = ui {
        val e = engine(Kit.paragraphs(300).joinToString("\n")); e.select(5000, 5040); e.scrollBy(9000f); val at = e.offsetAt(450f, 5f); e.resize(2000, 700); val now = e.offsetAt(1000f, 5f); assertTrue("moved from $at to $now", abs(now - at) < 400); assertEquals(5000, e.selectionStart); assertEquals(5040, e.selectionEnd)
        e.style(amiri, 90f, Color.WHITE, 30, 40, 200); assertTrue(abs(e.offsetAt(1000f, 5f) - at) < 500)
    }
    @Test fun a15_pastedRubbishIsCleaned() = ui {
        val e = engine(); val c = link(e); c.commitText("a\r\nb\u0000c\u2028d\uD83D", 1); assertEquals("a\nbc\nd", e.text.toString()); assertEquals(3, e.paragraphs.size); check(e); assertEquals(e.text.length, Selection.getSelectionEnd(e.text))
    }
    @Test fun a16_wordSelection() = ui {
        val e = engine("بلغت النسبة 87.5% في report.txt"); fun w(o: Int) = e.wordAt(o)?.let { e.text.substring(it.first, it.last + 1) }
        assertEquals("بلغت", w(2)); assertEquals("النسبة", w(5)); assertEquals("النسبة", w(8)); assertNull(engine().wordAt(0)); assertNotNull(w(e.text.length)); assertNotNull(w(0))
    }
    @Test fun a17_theCaretStaysInSightWhenTheScreenTurns() = ui {
        val e = engine(Kit.paragraphs(300).joinToString("\n")); fun shown() = e.caretAt(e.caret)?.let { it.top >= -1f && it.bottom <= e.height + 1f } ?: false
        for (at in listOf(0, 3016, 9000, 20000, e.text.length)) for (y in listOf(0f, 500f, -500f)) {
            e.select(at); e.scrollBy(y); if (!shown()) e.reveal(); assertTrue("before, at $at", shown())
            for ((w, h) in listOf(2100 to 1700, 2100 to 260, 2100 to 0, 900 to 2100, 900 to 1200, 900 to 2100, 2100 to 180, 900 to 1200)) { e.resize(w, h); if (h > 0) assertTrue("caret at $at lost at $w x $h", shown()) }
            e.resize(900, 1500)
        }
        // من ابتعد عن المؤشر بالتمرير يبقى حيث يقرأ
        e.select(100); e.scrollBy(30000f); val at = e.offsetAt(450f, 5f); e.resize(2100, 700); e.resize(900, 1500); assertTrue(abs(e.offsetAt(450f, 5f) - at) < 400)
    }
}
