package ly.emad.matn

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.text.StaticLayout
import android.text.TextPaint
import android.view.KeyEvent
import android.view.View
import androidx.core.content.res.ResourcesCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import ly.emad.matn.Kit.app
import ly.emad.matn.Kit.log
import ly.emad.matn.Kit.ui
import ly.emad.matn.editor.Clips
import ly.emad.matn.editor.EditorConnection
import ly.emad.matn.editor.EditorEngine
import ly.emad.matn.editor.EditorFonts
import ly.emad.matn.editor.HardwareKeys
import ly.emad.matn.model.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Random
import kotlin.math.abs

/** التنسيق والتراجع داخل المحرك نفسه، من غير شاشة. */
@RunWith(AndroidJUnit4::class)
class StyleTest {
    @get:org.junit.Rule val watch = Watch()
    private var ids = 0L
    private val fonts by lazy { val m = HashMap<Pair<Face?, Boolean>, android.graphics.Typeface>(); EditorFonts("t") { f, b -> m.getOrPut(f to b) { ResourcesCompat.getFont(app, FontFiles.of(f ?: Face.AMIRI, b))!! } } }
    private fun open(b: List<Block>, w: Int = 900): EditorEngine { val e = EditorEngine(b, { ++ids }); e.style(fonts, 48f, Color.BLACK, 16, 40, 200); e.resize(w, 1500); return e }
    private fun blocks(text: String) = if (text.isEmpty()) emptyList() else text.split("\n").mapIndexed { i, t -> Block(++ids, (i + 1) * 1000L, t) }
    private fun engine(text: String = "", w: Int = 900) = open(blocks(text), w)
    private fun link(e: EditorEngine) = EditorConnection(View(app), e, Clips(app, e)) { _, _ -> }
    private fun key(e: EditorEngine, code: Int, meta: Int = 0) = HardwareKeys.handle(e, Clips(app, e), KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, meta)) { _, _ -> }
    private class Snap(val text: String, val runs: Runs, val styles: List<ParaStyle>) { override fun equals(other: Any?) = other is Snap && other.text == text && other.runs == runs && other.styles == styles; override fun hashCode() = 0; override fun toString() = "«${text.take(300)}» $runs $styles".take(900) }
    private fun snap(e: EditorEngine) = Snap(e.text.toString(), e.runsOf(0, e.text.length), e.stylesOf(0, e.text.length))
    private fun check(e: EditorEngine) { var s = 0; for ((i, p) in e.paragraphs.withIndex()) { assertEquals("format of paragraph $i", p.len, p.runs.length); if (s > 0 && e.text[s - 1] != '\n') assertEquals("pieces of one paragraph differ", e.paragraphs[i - 1].style, p.style); s += p.len }; assertEquals(s, e.text.length) }
    private class Store(start: List<Block>) { val rows = HashMap<Long, Block>().also { m -> start.forEach { m[it.id] = it } }; var rev = 1L
        fun take(e: EditorEngine) { val c = e.changes(1, rev, false); c.removed.forEach { rows.remove(it) }; c.upserts.forEach { b -> val t = Codec.runs(b.runs); val y = Codec.style(b.style); rows[b.id] = b.copy(runs = Codec.runs(t, b.text.length + 1), style = Codec.style(y)) }; rev = c.revision; e.saved(rev) }
        fun blocks() = rows.values.sortedBy { it.position } }

    @Test fun f01_randomFormattingSurvivesUndoRedoAndSaving() = ui {
        val r = Random(21); val bits = listOf("\n", "", "كلمة", "سطر\nثانٍ\n", "abc 12", "مُراجعةُ", "😀", "\n\n", " "); var steps = 0
        repeat(14) { round ->
            val b = blocks(Kit.paragraphs(12).joinToString("\n")); val e = open(b); val store = Store(b); if (round % 4 == 0) { e.select(e.text.length); e.insert("\n" + "كلام طويل بلا سطر جديد ".repeat(700)) }; val start = snap(e); val first = Snap(b.joinToString("\n") { it.text }, Runs.of(b.sumOf { it.text.length + 1 } - 1), List(b.size) { ParaStyle.PLAIN })
            repeat(180) { n ->
                val a = r.nextInt(e.text.length + 1); val b = minOf(e.text.length, a + if (r.nextInt(5) == 0) r.nextInt(900) else r.nextInt(12)); e.select(a, b, show = false)
                when (r.nextInt(12)) {
                    0, 1, 2 -> e.insert(bits[r.nextInt(bits.size)]); 3 -> e.bold(!e.current().bold); 4 -> e.format { it.copy(ink = Ink.entries[r.nextInt(7)], mark = Mark.entries[r.nextInt(5)]) }; 5 -> e.format { it.copy(size = Sizes.all[r.nextInt(16)], face = Face.entries[r.nextInt(6)]) }
                    6 -> e.paragraph { it.copy(look = Look.entries[r.nextInt(3)]) }; 7 -> e.list(ListKind.entries[1 + r.nextInt(2)]); 8 -> e.indent(if (r.nextBoolean()) 1 else -1); 9 -> e.align(Align.entries[1 + r.nextInt(4)]); 10 -> { e.select(a); if (r.nextBoolean()) e.enter() else e.backspace() }; else -> if (r.nextInt(4) == 0) e.clearFormat() else if (r.nextBoolean()) e.undo() else e.redo()
                }
                steps++; if (n % 4 == 0) check(e); if (n % 9 == 0) e.scrollBy(r.nextInt(4000) - 2000f); if (n % 6 == 0) store.take(e)
            }
            check(e); store.take(e); val end = snap(e); assertEquals("saved and opened again", end, snap(open(store.blocks())))
            var u = 0; while (e.undo()) { u++; if (u % 10 == 0) { check(e); store.take(e) } }; if (u < 200) assertEquals("undo to the start", first, snap(e)) else assertNotNull(start); store.take(e); assertEquals(snap(e), snap(open(store.blocks())))
            var d = 0; while (e.redo()) d++; assertEquals(u, d); assertEquals("redo to the end", end, snap(e)); check(e)
        }
        log("STYLE $steps random edits with formatting, undo and redo exact, saved copies the same")
    }
    @Test fun f02_layoutsMatchAFreshDocument() = ui {
        val r = Random(5); val b = blocks(Kit.paragraphs(40).joinToString("\n")); val e = open(b)
        repeat(160) { val a = r.nextInt(e.text.length); e.select(a, minOf(e.text.length, a + r.nextInt(80)), show = false); when (r.nextInt(7)) { 0 -> e.bold(true); 1 -> e.format { it.copy(size = 22, face = Face.CAIRO) }; 2 -> e.align(Align.JUSTIFY); 3 -> e.list(ListKind.NUMBER); 4 -> e.insert("كلمة\n"); 5 -> e.paragraph { it.copy(look = Look.HEADING) }; else -> e.paragraph { it.copy(direction = Direction.entries[r.nextInt(3)]) } }; e.scrollBy(r.nextInt(900) - 450f); for (i in e.top until minOf(e.top + 8, e.paragraphs.size)) e.lay(i) }
        val s = Store(b); s.take(e); val f = open(s.blocks()); assertEquals(snap(e), snap(f)); for (i in e.paragraphs.indices) { assertEquals("height of $i", f.lay(i).height, e.lay(i).height); assertEquals(f.lay(i).dx, e.lay(i).dx) }
    }
    @Test fun f03_typingTakesTheChosenFormat() = ui {
        val e = engine(); val c = link(e); c.setComposingText("مر", 1); c.finishComposingText(); c.commitText(" ", 1); e.bold(true); assertTrue(e.current().bold); assertTrue("choosing a format is not an edit", snap(e).runs.plain)
        c.setComposingText("غ", 1); c.setComposingText("غا", 1); c.setComposingText("غامق", 1); c.commitText("غامق ", 1); e.bold(false); c.setComposingText("ع", 1); c.commitText("عادي", 1); assertEquals("مر غامق عادي", e.text.toString())
        val bold = StringBuilder(); e.runsOf(0, e.text.length).forEach { a, b, f -> if (f.bold) bold.append(e.text.substring(a, b)) }; assertEquals("غامق ", bold.toString())
        // اختيار ثم نقل المؤشر من غير كتابة: لا يبقى الاختيار
        e.italic(true); e.select(0); assertFalse(e.current().italic); e.select(e.text.length); assertFalse(e.current().italic)
        // تصحيح الكلمة من لوحة المفاتيح يبقي تنسيقها
        val f = engine("كلمه هنا"); f.select(0, 4); f.format { it.copy(ink = Ink.RED) }; val k = link(f); k.setComposingRegion(0, 4); k.commitText("كلمة", 1); assertEquals("كلمة هنا", f.text.toString()); assertEquals(Runs.Builder().add(4, Fmt(ink = Ink.RED)).add(4, Fmt.PLAIN).build(), f.runsOf(0, 8))
        // بعد سطر جديد يستمر التنسيق
        val g = engine("نص"); g.select(0, 2); g.underline(true); g.select(2); g.enter(); assertTrue(g.current().underline); link(g).commitText("ثم", 1); assertTrue(g.runsOf(3, 5).at(1).underline)
    }
    @Test fun f04_listsBehaveLikeAWordProcessor() = ui {
        val e = engine(); val c = link(e); e.list(ListKind.NUMBER); c.commitText("أول", 1); c.commitText("\n", 1); c.commitText("ثانٍ", 1); c.commitText("\n", 1); key(e, KeyEvent.KEYCODE_TAB); c.commitText("داخلي", 1); c.performEditorAction(0); assertEquals(listOf(0, 0, 1, 1), e.stylesOf(0, e.text.length).map { it.level })
        fun marks(x: EditorEngine) = x.paragraphs.indices.map { x.lay(it); x.marker(it) }
        assertEquals(listOf("1.", "2.", "أ.", "ب."), marks(e)); c.commitText("\n", 1); assertEquals("an empty item goes one level out", listOf("1.", "2.", "أ.", "3."), marks(e)); c.commitText("\n", 1); assertEquals("then the list ends", listOf("1.", "2.", "أ.", null), marks(e)); assertEquals(4, e.paragraphs.size)
        e.undo(); assertEquals("3.", marks(e)[3]); e.redo(); assertNull(marks(e)[3])
        e.select(0); c.deleteSurroundingText(1, 0); assertEquals("backspace at the start takes the number away first", listOf(null, "1.", "أ.", null), marks(e)); assertEquals("أول", e.text.lines()[0]); e.undo(); e.select(4); key(e, KeyEvent.KEYCODE_DEL); key(e, KeyEvent.KEYCODE_DEL); assertEquals("أولثانٍ", e.text.lines()[0])
        e.select(0); e.list(ListKind.BULLET); assertEquals("•", marks(e)[0]); e.list(ListKind.BULLET); assertNull(marks(e)[0]); val f = engine("one\ntwo"); f.selectAll(); f.list(ListKind.NUMBER); f.indent(1); assertEquals(listOf("a.", "b."), marks(f)); assertTrue(f.lay(0).dx > 0); repeat(20) { f.indent(1) }; assertEquals(8, f.current().style.level); assertFalse(f.current().canIndent); assertTrue(f.lay(0).layout!!.width >= 400)
        val big = engine(List(3000) { "بند" }.joinToString("\n")); big.selectAll(); big.list(ListKind.NUMBER); assertEquals("3000.", marks(big).last()); big.select(0); big.enter(); val t = System.nanoTime(); assertEquals("3001.", big.marker(3000)); assertTrue((System.nanoTime() - t) / 1e6 < 200)
    }
    @Test fun f16_deletingAnItemRenumbersTheRest() = ui {
        fun marks(x: EditorEngine) = x.paragraphs.indices.map { x.lay(it); x.marker(it) }
        val e = engine("أول\nثانٍ\nثالث\nرابع\nفقرة\nأول الثانية\nثانيها"); e.select(0, 19); e.list(ListKind.NUMBER); e.select(25, e.text.length); e.list(ListKind.NUMBER); assertEquals(listOf("1.", "2.", "3.", "4.", null, "1.", "2."), marks(e))
        e.select(4, 9); e.backspace(); assertEquals("أول\nثالث\nرابع\nفقرة\nأول الثانية\nثانيها", e.text.toString()); assertEquals(listOf("1.", "2.", "3.", null, "1.", "2."), marks(e)); e.undo(); assertEquals(listOf("1.", "2.", "3.", "4.", null, "1.", "2."), marks(e))
        // حذف الفقرة الفاصلة يجعل القائمتين قائمة واحدة
        val at = e.text.indexOf("فقرة"); e.select(at, at + 5); e.backspace(); assertEquals(listOf("1.", "2.", "3.", "4.", "5.", "6."), marks(e))
        // بند إنجليزي داخل قائمة عربية: رقمه على يساره
        val f = engine("عربي\nEnglish item\nعربي"); f.selectAll(); f.list(ListKind.NUMBER); assertEquals(listOf("1.", "2.", "3."), marks(f)); assertEquals(0, f.lay(0).dx); assertTrue(f.lay(1).dx > 0); assertTrue(f.caretAt(5)!!.x > 40)
    }
    @Test fun f05_headings() = ui {
        val e = engine("عنوان\nنص"); e.select(2); e.paragraph { it.copy(look = Look.TITLE) }; assertTrue(e.current().bold && e.current().headings); assertEquals(22, e.current().size); e.select(5); e.enter(); assertEquals(listOf(Look.TITLE, Look.BODY, Look.BODY), e.stylesOf(0, e.text.length).map { it.look }); assertFalse(e.current().bold)
        val h = e.lay(0).layout!!.height; assertTrue("the title is not larger", h > e.lay(2).layout!!.height * 1.3f)
        e.select(0, 2); e.format { it.copy(bold = true, size = 36) }; e.paragraph { it.copy(look = Look.HEADING) }; assertEquals("a heading keeps its own size", 17, e.current().size); e.undo(); assertEquals(36, e.current().size); assertEquals(Look.TITLE, e.current().style.look)
        // الحذف في أول النص يضمه إلى العنوان، والتراجع يعيده
        val f = engine("عنوان\nنص"); f.select(0); f.paragraph { it.copy(look = Look.TITLE) }; f.select(6); f.backspace(); assertEquals(listOf(Look.TITLE), f.stylesOf(0, 7).map { it.look }); f.undo(); assertEquals(listOf(Look.TITLE, Look.BODY), f.stylesOf(0, f.text.length).map { it.look }); assertEquals(6, f.caret)
    }
    @Test fun f06_justifiedLinesFillAndTheCaretStaysOnTheWord() = ui {
        var lines = 0; var worst = 0f; var bad = 0; var plainBad = 0; var words = 0
        fun touching(l: android.text.Layout, t: String, k: Int, latin: Boolean): Int { val h = l.height; val b = Bitmap.createBitmap(900, h, Bitmap.Config.ARGB_8888); l.draw(Canvas(b)); val px = IntArray(900 * h); b.getPixels(px, 0, 900, 0, 0, 900, h); var n = 0; for (o in l.getLineStart(k) + 1 until l.getLineVisibleEnd(k)) if (t[o - 1] == ' ' && t[o] != ' ') { val x = l.getPrimaryHorizontal(o); val side = if (latin) -1 else 1; var ink = 0; for (dx in 3..6) for (y in l.getLineTop(k) until l.getLineBottom(k)) { val cx = (x + side * dx).toInt(); if (cx in 0..899 && Color.alpha(px[y * 900 + cx]) > 120) ink++ }; if (ink > 24) n++ }; return n }
        for (face in Face.entries) for ((n, t) in listOf(Kit.paragraphs(3).joinToString(" "), "The quick brown fox jumps over the lazy dog and then rests for a while under the tall tree. ".repeat(4), "بلغت نسبة الإنجاز 87.5% في report v2.1 حتى تاريخ 2026/12/24، وسُلّم الملف إلى مدير المشروع. ".repeat(4)).withIndex()) {
            val e = engine(t); e.selectAll(); e.format { it.copy(face = face) }; e.align(Align.JUSTIFY); fun words(a: Int, b: Int) { e.select(t.indexOf(' ', a) + 1, t.indexOf(' ', b)) }; words(20, 60); e.bold(true); words(90, 120); e.format { it.copy(size = 18, italic = true) }; e.select(0)
            val l = e.lay(0).layout!!; if (n < 2) { for (k in 0 until l.lineCount - 1) { bad += touching(l, t, k, n == 1); words += t.substring(l.getLineStart(k), l.getLineVisibleEnd(k)).count { it == ' ' } }; e.align(Align.CENTER); val q = e.lay(0).layout!!; for (k in 0 until q.lineCount - 1) plainBad += touching(q, t, k, n == 1); e.undo() }
            for (k in 0 until l.lineCount - 1) { lines++; val a = l.getLineStart(k); val z = l.getLineVisibleEnd(k); val gap = 900 - l.getLineMax(k); worst = maxOf(worst, abs(gap)); assertTrue("$face text $n line $k leaves $gap px", abs(gap) <= 2f)
                val edge = l.getPrimaryHorizontal(z).let { if (l.getParagraphDirection(k) < 0) it else 900 - it }; if (n != 2) assertTrue("$face caret at the end of line $k is $edge from the edge", edge <= 2.5f)
            }
        }
        log(Kit.fmt("STYLE justified lines %d, farthest edge %.2f px; %d words, letters under the caret %d, in the same text unjustified %d", lines, worst, words, bad, plainBad)); assertTrue("$bad of $words, unjustified $plainBad", bad <= plainBad + 3)
    }
    @Test fun f07_tapAndCaretAgreeWithIndentsAndAlignment() = ui {
        val e = engine(Kit.paragraphs(24).joinToString("\n") + "\nabc def\nالأخير"); var s = 0
        for (i in e.paragraphs.indices) { e.select(e.startOf(i)); e.align(Align.entries[1 + i % 4]); if (i % 3 == 0) e.list(ListKind.NUMBER); if (i % 5 == 0) e.indent(1) }
        val r = Random(8); var wrong = 0; var n = 0
        repeat(300) { e.scrollBy(r.nextInt(800) - 400f); val i = minOf(e.paragraphs.lastIndex, e.top + r.nextInt(3)); val len = e.endOf(i) - e.startOf(i); val o = e.startOf(i) + r.nextInt(len + 1); val c = e.caretAt(o)!!; if (c.top >= 0 && c.bottom <= e.height) { n++; val back = e.offsetAt(c.x, (c.top + c.bottom) / 2); val q = e.caretAt(back)!!; if (abs(q.x - c.x) > 3 || abs(q.top - c.top) > 3) wrong++ }; s++ }
        log("STYLE taps on indented and aligned text $n, wrong $wrong"); assertTrue("$wrong of $n", wrong <= n / 30)
        val f = engine("نص"); f.select(1); f.align(Align.RIGHT); assertEquals("right is where Arabic already is", Align.START, f.current().style.align); f.align(Align.LEFT); assertTrue(f.caretAt(2)!!.x < 5); f.align(Align.CENTER); assertTrue(f.caretAt(0)!!.x in 440f..520f); val g = engine("abc"); g.align(Align.RIGHT); assertTrue(g.caretAt(3)!!.x > 890)
        f.paragraph { it.copy(align = Align.START, direction = Direction.LTR) }; assertFalse(f.lay(0).rtl); assertFalse(f.current().rtl)
    }
    @Test fun f08_copyPasteKeepsTheFormat() { Kit.clean(); Kit.start(); ui { copyPaste() } }   // الحافظة لا تُقرأ إلا والتطبيق ظاهر
    private fun copyPaste() {
        val m = app.getSystemService(ClipboardManager::class.java); val e = engine("عنوان\nأول\nثانٍ\nنص  بمسافتين"); val c = Clips(app, e); e.select(0); e.paragraph { it.copy(look = Look.TITLE) }; e.select(6, 13); e.list(ListKind.NUMBER); e.select(15, 17); e.format { Fmt(bold = true, ink = Ink.BLUE, mark = Mark.GREEN, face = Face.PLEX, size = 28) }; val was = snap(e)
        e.selectAll(); c.copy(); assertEquals("a plain app gets the numbers", "عنوان\n1. أول\n2. ثانٍ\nنص  بمسافتين", m.primaryClip!!.getItemAt(0).text.toString()); assertTrue(m.primaryClip!!.getItemAt(0).htmlText.contains("<h1"))
        val f = engine(); val d = Clips(app, f); d.paste(); assertEquals(was, snap(f)); f.undo(); assertEquals("", f.text.toString()); f.redo(); assertEquals(was, snap(f))
        val g = engine(); Clips(app, g).paste(false); assertTrue(g.runsOf(0, g.text.length).plain); assertEquals("عنوان\n1. أول\n2. ثانٍ\nنص  بمسافتين", g.text.toString())
        // كلمة من عنوان لا تجعل الفقرة عنوانًا، والقص لا يترك أثرًا
        e.select(0, 3); c.copy(); val h = engine("قبل  بعد"); h.select(4); Clips(app, h).paste(); assertEquals("قبل عنو بعد", h.text.toString()); assertEquals(Look.BODY, h.current().style.look); e.selectAll(); c.cut(); assertEquals("", e.text.toString()); e.undo(); assertEquals(was, snap(e))
        // من تطبيق آخر
        m.setPrimaryClip(ClipData.newHtmlText(null, "مهم\nبند", "<p>هذا <b>مهم</b></p><ul><li>بند</li></ul>")); val k = engine("بداية"); k.select(5); Clips(app, k).paste(); assertEquals("بدايةهذا مهم\nبند", k.text.toString()); assertTrue(k.runsOf(9, 12).at(1).bold); assertEquals(ListKind.BULLET, k.stylesOf(0, k.text.length)[1].list)
        m.setPrimaryClip(ClipData.newHtmlText(null, "نص عادي", "<<<>&")); val q = engine(); Clips(app, q).paste(); assertEquals("نص عادي", q.text.toString()); m.setPrimaryClip(ClipData.newPlainText(null, "x"))
    }
    @Test fun f09_theBarShowsWhatIsSelected() = ui {
        val e = engine("غامق عادي\nثانٍ"); e.select(0, 4); e.bold(true); assertTrue(e.current().bold); e.select(0, 9); assertFalse("part of it is not bold", e.current().bold); e.bold(true); assertTrue(e.current().bold); e.bold(false); assertTrue(snap(e).runs.plain)
        e.select(0, 4); e.format { it.copy(size = 28, ink = Ink.RED) }; e.select(0, 9); assertFalse(e.current().sameSize); assertFalse(e.current().sameInk); e.select(9, 10); assertEquals("only a line end is selected", 14, e.current().size); e.selectAll(); e.align(Align.CENTER); assertTrue(e.current().sameAlign); e.select(0); e.align(Align.LEFT); e.selectAll(); assertFalse(e.current().sameAlign)
        e.clearFormat(); assertTrue(snap(e).runs.plain); assertTrue(e.stylesOf(0, e.text.length).all { it.plain }); e.undo(); assertEquals("one step back brings all of it", 28, e.runsOf(0, 1).at(0).size); assertEquals(Align.LEFT, e.stylesOf(0, 0)[0].align)
        assertFalse(engine().current().bold); engine().let { it.selectAll(); it.bold(true); it.undo(); it.redo(); it.clearFormat(); assertEquals("", it.text.toString()) }
    }
    @Test fun f10_undoFromTheKeyboard() = ui {
        val e = engine(); val c = link(e); for (w in listOf("مرحبا ", "بكم ")) { for (k in 1..w.length) c.setComposingText(w.take(k), 1); c.commitText(w, 1) }; assertEquals("مرحبا بكم ", e.text.toString()); assertTrue(c.performContextMenuAction(android.R.id.undo)); assertEquals("", e.text.toString()); assertTrue(c.performContextMenuAction(android.R.id.redo)); assertEquals("مرحبا بكم ", e.text.toString()); assertEquals(10, e.caret)
        assertTrue(android.view.inputmethod.BaseInputConnection.getComposingSpanStart(e.text) < 0); key(e, KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON); assertEquals("", e.text.toString()); assertFalse(e.canUndo); assertTrue(e.canRedo); key(e, KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON); key(e, KeyEvent.KEYCODE_Y, KeyEvent.META_CTRL_ON); assertEquals("مرحبا بكم ", e.text.toString())
        e.select(0, 5); key(e, KeyEvent.KEYCODE_B, KeyEvent.META_CTRL_ON); key(e, KeyEvent.KEYCODE_I, KeyEvent.META_CTRL_ON); key(e, KeyEvent.KEYCODE_U, KeyEvent.META_CTRL_ON); assertEquals(Fmt(bold = true, italic = true, underline = true), e.runsOf(0, 5).at(0)); e.undo(); assertEquals(Fmt(bold = true, italic = true), e.runsOf(0, 5).at(0)); assertEquals(0 to 5, e.selectionStart to e.selectionEnd); c.commitText("جديد", 1); assertFalse(e.canRedo); assertEquals("جديد بكم ", e.text.toString()); assertTrue("typed over bold", e.runsOf(0, 4).at(0).bold)
        // نص مطابق لا يضيف خطوة ولا يطلب حفظًا
        var edits = 0; e.onEdit = { edits++ }; c.setComposingRegion(0, 4); c.setComposingText("جديد", 1); c.finishComposingText(); assertEquals(0, edits)
    }
    @Test fun f11_findInside() = ui {
        val e = engine(Kit.paragraphs(200).joinToString("\n") + "\nالإنجاز هنا والاِنجاز"); val t = e.text.toString(); val f = Finder.find(t, "الانجاز"); assertTrue(f.size >= 2); e.showFound(f, f.size - 1); assertNotNull(e.caretAt(f.at[f.size - 1])?.takeIf { it.top >= 0 && it.bottom <= e.height }); e.select(0); e.insert("x"); assertNull("old places after an edit", e.found)
        val big = engine(Kit.paragraphs(1100).joinToString("\n")); val text = big.text.toString(); val a = System.nanoTime(); val n = Finder.find(text, "في").size; log(Kit.fmt("STYLE find in 100 pages %.0f ms, %d places", (System.nanoTime() - a) / 1e6, n)); assertTrue(n > 100)
    }
    @Test fun f12_aVeryLongParagraphIsOneParagraph() = ui {
        val e = engine(); e.insert("قبل\n" + "كلمة بعد كلمة من غير سطر جديد ".repeat(1000) + "\nبعد"); assertTrue(e.paragraphs.size > 5); e.select(9000); e.paragraph { it.copy(look = Look.HEADING, align = Align.CENTER) }; check(e); assertEquals(listOf(Look.BODY, Look.HEADING, Look.BODY), e.stylesOf(0, e.text.length).map { it.look }); e.select(50, 29000); e.bold(false); e.italic(true); check(e)
        e.select(15000); e.enter(); check(e); assertEquals(4, e.stylesOf(0, e.text.length).size); e.backspace(); check(e); assertEquals(3, e.stylesOf(0, e.text.length).size); while (e.undo()) check(e); e.redo(); assertTrue(e.stylesOf(0, e.text.length).all { it.plain }); assertTrue(e.runsOf(0, e.text.length).plain)
    }
    @Test fun f13_speed() = ui {
        val e = engine(Kit.paragraphs(1100).joinToString("\n")); fun ms(f: () -> Unit): Double { val t = System.nanoTime(); f(); return (System.nanoTime() - t) / 1e6 }
        e.selectAll(); val b = ms { e.bold(true) }; val c = ms { e.current() }; val y = ms { e.paragraph { it.copy(align = Align.JUSTIFY) } }; val u = ms { e.undo() }; val z = ms { e.undo() }; e.redo(); e.redo(); e.select(60_000)
        val k = link(e); val typed = (0 until 60).map { ms { k.commitText("ك", 1); e.scrollBy(0f); e.current() } }.sorted(); val save = ms { e.changes(1, 0, false) }
        log(Kit.fmt("STYLE 100 pages (%d letters): bold all %.0f ms, state %.1f, justify all %.0f, undo %.0f and %.0f, a letter in a justified bold paragraph %.1f (max %.1f), collecting all for saving %.0f", e.text.length, b, c, y, u, z, typed[30], typed.last(), save)); assertTrue(b < 1500 && y < 1500 && u < 1500); assertTrue("letter ${typed[30]}", typed[30] < 30)
    }
    /** نصف كلمة غامق أو أكبر أو ملوّن: الحروف تبقى متصلة، ولا يخرج السطر عن عرضه. */
    @Test fun f15_halfFormattedWordsStayJoined() = ui {
        fun gaps(e: EditorEngine): Int { val l = e.lay(0).layout!!; val b = Bitmap.createBitmap(900, l.height, Bitmap.Config.ARGB_8888); l.draw(Canvas(b)); val px = IntArray(900 * l.height); b.getPixels(px, 0, 900, 0, 0, 900, l.height); val on = (0 until 900).map { x -> (0 until l.height).any { y -> Color.alpha(px[y * 900 + x]) > 90 } }; val a = on.indexOf(true); val z = on.lastIndexOf(true); return (a..z).count { !on[it] } }
        val sheet = Bitmap.createBitmap(900, 2200, Bitmap.Config.ARGB_8888); val c = Canvas(sheet); c.drawColor(Color.WHITE); var y = 0f; val bad = ArrayList<String>()
        for (face in Face.entries) for (t in listOf("متحتمع", "سمِعَتكُم", "بيتنا", "كلمة")) for (kind in 0..2) {
            val f = { x: Fmt -> when (kind) { 0 -> x.copy(bold = true); 1 -> x.copy(size = 18); else -> x.copy(ink = Ink.RED) } }; val whole = engine(t); whole.selectAll(); whole.format { it.copy(face = face) }; val half = engine(t); half.selectAll(); half.format { it.copy(face = face) }; half.select(2, 4); half.format(f)
            val a = gaps(whole); val b = gaps(half); if (b > a + 1) bad += "$face «$t» $kind: $b empty columns, whole word has $a"; if (kind != 1) { c.save(); c.translate(if (kind == 0) 0f else -450f, y); half.lay(0).layout!!.draw(c); c.restore(); if (kind == 2) y += 88f }
        }
        java.io.FileOutputStream(java.io.File(Kit.out, "s_joined.png")).use { sheet.compress(Bitmap.CompressFormat.PNG, 90, it) }; log("STYLE half formatted words, letters that came apart: ${bad.size} of 72 $bad"); assertTrue("$bad", bad.isEmpty())
        val long = engine(Kit.paragraphs(4).joinToString(" ")); val r = Random(4); repeat(60) { val a = r.nextInt(long.text.length - 8); long.select(a, a + 1 + r.nextInt(7)); if (it % 2 == 0) long.bold(true) else long.format { x -> x.copy(size = 18) } }; val l = long.lay(0).layout!!; val wide = (0 until l.lineCount).maxOf { l.getLineMax(it) } - 900; log("STYLE widest line of a paragraph formatted at random goes over by $wide px"); assertTrue("$wide", wide <= 14)
    }
    @Test fun f14_noFontCutsItsLetters() = ui {
        for (face in Face.entries) for (bold in listOf(false, true)) for (t in listOf("أإآ لأُلُّ ـًّ", "اللَّهُ إِنَّ ٱلْحَمْدَ", "يَحْيَى ؤئء", "Ägjp Éq")) {
            val tp = TextPaint(1).apply { textSize = 100f; typeface = fonts.get(face, bold) }; val l = StaticLayout.Builder.obtain(t, 0, t.length, tp, 1400).setIncludePad(true).setUseLineSpacingFromFallbacks(true).build(); val b = Bitmap.createBitmap(1400, l.height + 400, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.translate(0f, 200f); l.draw(c)
            val row = IntArray(1400); var over = 0; for (y in 0 until b.height) { b.getPixels(row, 0, 1400, 0, y, 1400, 1); if (row.any { Color.alpha(it) > 60 }) over = maxOf(over, 200 - y, y - 200 - l.height + 1) }
            if (over > 0) log("STYLE hamza $face ${if (bold) "bold" else ""} «$t» outside its line: $over px of 100"); assertTrue("$face cuts «$t» by $over", over <= if (face == Face.RUQAA) 60 else 35)   // يُرسم في الفراغ بين السطور ولا يُقص
        }
    }
}
