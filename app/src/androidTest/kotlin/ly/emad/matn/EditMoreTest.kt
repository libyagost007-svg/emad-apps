package ly.emad.matn

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import ly.emad.matn.Kit.app
import ly.emad.matn.Kit.log
import ly.emad.matn.Kit.ui
import ly.emad.matn.editor.EditorEngine
import ly.emad.matn.fonts.Catalog
import ly.emad.matn.model.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Random
import kotlin.math.abs

/** الاستبدال ونسخ التنسيق وتباعد السطور داخل المحرك. */
@RunWith(AndroidJUnit4::class)
class EditMoreTest {
    @get:org.junit.Rule val watch = Watch()
    private var ids = 0L
    private fun engine(t: String, w: Int = 900, limit: Int = Limits.DOCUMENT_CHARS): EditorEngine { val e = EditorEngine(t.split("\n").mapIndexed { i, x -> Block(++ids, (i + 1) * 1000L, x) }, { ++ids }, limit = limit); e.style(FontFiles.forDocument(app, 0), 48f, Color.BLACK, 16, 40, 200); e.resize(w, 1500); return e }
    private fun all(e: EditorEngine, q: String, exact: Boolean = false, whole: Boolean = false) = Finder.find(e.text.toString(), q, exact, whole, across = false, max = Int.MAX_VALUE)
    private fun state(e: EditorEngine) = "${e.text}|${e.runsOf(0, e.text.length)}|${e.stylesOf(0, e.text.length)}"

    // ــ الاستبدال ــ
    @Test fun r1_replacesAllInOneStepAndKeepsTheFormat() = ui {
        val e = engine("كتاب جديد وكتابُ أحمد\nالكتاب هنا\nabc"); e.select(0, 4); e.bold(true); e.select(11, 15); e.format { it.copy(ink = Ink.RED, size = 22) }; val was = state(e); val n = e.replace(all(e, "كتاب"), "دفتر", "كتاب"); assertEquals(3, n); assertEquals("دفتر جديد ودفتر أحمد\nالدفتر هنا\nabc", e.text.toString()); assertTrue(e.runsOf(0, 4).at(3).bold); assertEquals(Fmt(ink = Ink.RED, size = 22), e.runsOf(11, 15).at(0)); assertTrue(e.runsOf(15, 16).plain)
        val end = state(e); assertTrue(e.undo()); assertEquals("one undo", was, state(e)); e.redo(); assertEquals(end, state(e)); assertEquals("the same word", 0, e.replace(all(e, "دفتر", exact = true), "دفتر", "")); val c = e.changes(1, 0, false).trail; assertTrue(c.any { it.kind == TrailKind.REPLACE && it.edits.size == 3 && it.about == "3\nكتاب\nدفتر" })
        assertEquals("an empty word deletes", 3, e.replace(all(e, "دفتر"), "", "دفتر")); assertEquals(" جديد و أحمد\nال هنا\nabc", e.text.toString()); assertEquals(1, e.replace(all(e, "abc"), "a\nb", "")); assertEquals("a line break never comes in", 3, e.text.toString().split("\n").size)
    }
    @Test fun r2_oneAtATimeAndTheOptions() = ui {
        val e = engine("a aa A aba"); assertEquals(1, e.replace(all(e, "a", exact = true, whole = true), "b", "", 0)); assertEquals("b aa A aba", e.text.toString()); assertEquals(1, e.replace(all(e, "a", whole = true), "x", "")); assertEquals("b aa x aba", e.text.toString())
        val f = engine("سطر\nسطر اخر سطر\nاخر"); assertEquals("words of two paragraphs are not joined", 1, f.replace(all(f, "سطر اخر"), "-", "")); assertEquals("سطر\n- سطر\nاخر", f.text.toString())
        val g = engine("قيمة 1"); g.bold(true); g.select(0, 6); g.paragraph { it.copy(look = Look.HEADING, list = ListKind.NUMBER) }; g.replace(all(g, "قيمة"), "\$1 \\n المبلغ", ""); assertEquals("special signs are plain text", "\$1 \\n المبلغ 1", g.text.toString()); assertEquals(Look.HEADING, g.stylesOf(0, 1)[0].look)
    }
    @Test fun r3_manyMatchesAndTheLimit() = ui {
        for (n in listOf(EditorEngine.SEPARATE, EditorEngine.SEPARATE + 1, 2000, 30_000)) { val t = List(n) { if (it % 50 == 49) "كلمة هنا\n" else "كلمة هنا " }.joinToString(""); val e = engine(t); e.select(0, 40); e.italic(true); e.select(0); val was = state(e); val f = all(e, "كلمة"); assertEquals(n, f.size); val a = System.nanoTime(); assertEquals(n, e.replace(f, "عبارة", "")); val ms = (System.nanoTime() - a) / 1e6; assertEquals(t.replace("كلمة", "عبارة"), e.text.toString()); assertTrue(e.runsOf(0, 41).at(5).italic); assertEquals(e.text.length, e.paragraphs.sumOf { it.len }); val b = System.nanoTime(); e.undo(); val back = (System.nanoTime() - b) / 1e6; assertEquals(was, state(e)); log(Kit.fmt("SPEED replace %d words in %d letters %.0f ms, undo %.0f ms", n, t.length, ms, back)); assertTrue("$ms ms", ms < 4000) }
        val e = engine("a".repeat(90), limit = 100); assertEquals(-1, e.replace(all(e, "a"), "bb", "")); assertEquals("nothing changed over the limit", "a".repeat(90), e.text.toString()); assertFalse(e.canUndo)
    }
    @Test fun r4_randomReplacementsMatchAPlainReplace() = ui { val r = Random(6); val w = listOf("أحمد", "احمد ", "ab", "\n", "a", "😀", "كلمة "); repeat(300) { val t = List(r.nextInt(40)) { w[r.nextInt(w.size)] }.joinToString(""); val e = engine(t); val q = listOf("a", "ab", "😀", "أحمد", "كلمة ")[r.nextInt(5)]; val x = listOf("", "Z", "aa", "عمر\u064Fو")[r.nextInt(4)]; val was = state(e); val n = e.replace(all(e, q, exact = true), x, ""); assertEquals(t.replace(q, x), e.text.toString()); if (n > 0) { assertTrue(e.undo()); assertEquals(was, state(e)) } } }

    // ــ نسخ التنسيق ــ
    @Test fun p1_theLookOfOneWordOnAnother() = ui {
        val e = engine("مصدر هنا\nعنوان كبير\nهدف آخر للكلام"); e.select(0, 4); e.format { Fmt(true, true, true, Ink.BLUE, Mark.YELLOW, Face.CAIRO, 22) }; e.select(2); val f = e.formatHere(); assertEquals(Fmt(true, true, true, Ink.BLUE, Mark.YELLOW, Face.CAIRO, 22), f); e.select(21); assertTrue(e.paint(f)); assertEquals("the word at the cursor", f, e.runsOf(20, 23).at(0)); assertTrue(e.runsOf(23, 24).plain); assertEquals(21, e.caret)
        e.select(24, 27); assertTrue(e.paint(f)); assertEquals(f, e.runsOf(24, 27).at(2)); assertTrue(e.undo()); assertTrue(e.runsOf(24, 27).plain); assertEquals("only one step at a time", f, e.runsOf(20, 23).at(0))
        e.select(10); e.paragraph { it.copy(look = Look.HEADING) }; val h = e.formatHere(); assertTrue(h.bold); assertEquals(Look.HEADING.size, h.size); e.select(24, 27); e.paint(h); assertEquals(Fmt(bold = true, size = Look.HEADING.size), e.runsOf(24, 27).at(0)); e.select(9, 14); e.paint(h); assertTrue("a heading keeps its own look", e.runsOf(9, 14).plain); e.select(0, 4); e.paint(Fmt(size = 14)); assertTrue("plain text is copied too", e.runsOf(0, 4).plain)
        val g = engine("  \n"); g.select(1); assertFalse("no word here", g.paint(f)); assertFalse(g.canUndo); val k = engine("كلمة\nعنوان"); k.select(5); k.paragraph { it.copy(look = Look.TITLE) }; k.select(0, k.text.length); k.paint(Fmt(bold = true, size = Look.TITLE.size)); assertEquals(Fmt(bold = true, size = Look.TITLE.size), k.runsOf(0, 4).at(0)); assertTrue(k.runsOf(5, 10).plain)
        assertEquals("the end of the document", "نص", engine("نص").let { it.select(2); assertTrue(it.paint(f)); assertEquals(f, it.runsOf(0, 2).at(1)); it.text.toString() })
    }

    // ــ تباعد السطور ــ
    private fun sum(e: EditorEngine, i: Int): Long { val p = e.lay(i); val l = p.layout!!; val b = Bitmap.createBitmap(l.width + 200, p.height + 200, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.translate(100f, 100f); e.drawText(c, p); val a = IntArray(b.width * b.height); b.getPixels(a, 0, b.width, 0, 0, b.width, b.height); b.recycle(); return a.sumOf { Color.alpha(it).toLong() } }
    private fun assertEquals(m: String, a: Int, b: Int, off: Int) = assertTrue("$m: $a, $b", abs(a - b) <= off)
    private fun gaps(e: EditorEngine, i: Int) = e.lay(i).layout!!.let { l -> (1 until l.lineCount).map { l.getLineBaseline(it) - l.getLineBaseline(it - 1) } }
    private val long = "اجتمعت لجنة المتابعة صباح اليوم وناقشت خطة العمل للربع القادم وأقرّت توزيع المهام على الأقسام، وسُلّم الملف report v2.1 إلى مدير المشروع يوم الأحد."
    @Test fun s1_equalLinesInEveryFontWithNothingCut() = ui {
        var uneven = 0; var lost = 0.0; var worst = ""; var autoUneven = 0; var pairs = 0
        for (f in Catalog.arabic.map { it.face } + Catalog.latin.map { it.face }) { val e = engine(long); val latin = Catalog.latin.any { it.face === f }; e.selectAll(); e.format { if (latin) it.copy(latin = f) else it.copy(face = f) }; val ink = sum(e, 0); if (gaps(e, 0).distinct().size > 1) autoUneven++; var before = 0
            for (n in ParaStyle.LINES.drop(1)) { val starts = e.lay(0).layout!!.let { l -> List(l.lineCount) { l.getLineStart(it) } }; e.paragraph { it.copy(line = n) }; val l = e.lay(0).layout!!; assertEquals("lines break elsewhere in ${f.code}", starts, List(l.lineCount) { l.getLineStart(it) }); val g = gaps(e, 0); pairs++; if (g.max() - g.min() > 1) { uneven++; if (n > 100) log("SPACING ${f.code} at $n: $g") }; assertTrue("${f.code} at $n is not wider than before", g.min() > before); before = g.min(); val d = abs(sum(e, 0) - ink) * 100.0 / ink; if (d > lost) { lost = d; worst = "${f.code} at $n" }
                val c = e.caretAt(e.text.length / 2)!!; val auto = engine(long).let { x -> x.selectAll(); x.format { if (latin) it.copy(latin = f) else it.copy(face = f) }; x.caretAt(x.text.length / 2)!! }; assertTrue("the cursor grows with the spacing in ${f.code}", c.bottom - c.top <= auto.bottom - auto.top + 2) } }
        log(Kit.fmt("SPACING %d of %d paragraphs have equal lines (automatic spacing: %d fonts of 112 uneven); ink lost or covered at most %.2f%% (%s)", pairs - uneven, pairs, autoUneven, lost, worst)); assertTrue("ink changed by $lost% in $worst", lost < 1.2); assertTrue("$uneven of $pairs uneven", uneven <= pairs / 10)
    }
    @Test fun s2_aBigWordGrowsOnlyWhereItMust() = ui {
        val e = engine(long); e.selectAll(); e.paragraph { it.copy(line = 100) }; val plain = gaps(e, 0).max(); val at = long.indexOf("المهام"); e.select(at, at + 6); e.format { it.copy(size = 36, ink = Ink.RED) }; val a = engine(long); a.select(at, at + 6); a.format { it.copy(size = 36, ink = Ink.RED) }; val g = gaps(e, 0); assertTrue("$g", g.count { it > plain + 1 } in 1..2); assertTrue(abs(sum(e, 0) - sum(a, 0)) * 100.0 / sum(a, 0) < 1.2); e.selectAll(); e.paragraph { it.copy(line = 200) }; val h = gaps(e, 0); log("SPACING a 36 point word: $g at 1, $h at 2, automatic ${gaps(a, 0)}"); assertTrue("two lines of space already hold a big word: $h", h.max() - h.min() <= plain / 3)
        // كلمة بخط أعلى في السطر الأول لا تباعد ما بعده
        val first = long.indexOf("خطة"); val said = ArrayList<String>(); for ((name, f) in listOf<Pair<String, (Fmt) -> Fmt>>("gulzar" to { it.copy(face = Face.of("gulzar")) }, "nastaliq" to { it.copy(face = Face.of("noto-nastaliq-urdu")) }, "size 36" to { it.copy(size = 36) }, "bold" to { it.copy(bold = true) })) { val v = engine(long); v.select(first, first + 3); v.format(f); val auto = v.lay(0).layout!!; val sizes = (0 until auto.lineCount).map { "${auto.getLineAscent(it)}+${auto.getLineDescent(it)}" }; v.selectAll(); v.paragraph { it.copy(line = 100) }; val q = gaps(v, 0); log("SPACING $name in the first line: $q, automatic lines $sizes, plain $plain"); if (abs(q.last() - plain) > 1) said += "$name $q" }
        assertTrue("lines without that word move too, plain is $plain: $said", said.isEmpty())
        // لون جزء من كلمة لا يأخذ من السطر المجاور
        val m = engine(long); m.selectAll(); m.format { it.copy(face = Face.of("gulzar") ?: Face.AMIRI) }; val base = sum(m, 0); m.paragraph { it.copy(line = 100) }; m.select(at + 2, at + 4); m.format { it.copy(ink = Ink.RED) }; assertTrue(abs(sum(m, 0) - base) * 100.0 / base < 1.2)
    }
    @Test fun s3_emptyLinesShortLinesAndOtherStyles() = ui {
        val e = engine("سطر\n\nسطر\n" + long); val h = e.lay(0).height; val x = e.lay(1).height; e.selectAll(); e.paragraph { it.copy(line = 100) }; val one = gaps(e, 3)[0]; assertTrue("${e.lay(0).height} $h", abs(e.lay(0).height - h) <= 2); e.paragraph { it.copy(line = 200) }; assertEquals("a one-line paragraph spreads too", h + one, e.lay(0).height, 3); assertEquals("and an empty one", x + one, e.lay(1).height, 3); assertTrue(e.current().sameLine); assertEquals(200, e.current().style.line)
        e.select(0); val c = e.caretAt(4)!!; assertTrue("the cursor on an empty line", c.bottom - c.top <= x); e.select(4); e.insert("ك"); assertTrue("the line jumps when writing starts", abs(e.caretAt(5)!!.top - c.top) <= 3); e.undo()
        val i = 3; e.select(20); e.align(Align.JUSTIFY); val l = e.lay(i).layout!!; for (k in 0 until l.lineCount - 1) assertTrue("line $k is not filled: ${l.getLineMax(k)}", l.getLineMax(k) > 880); assertTrue(gaps(e, i).let { it.max() - it.min() } <= 1)
        e.enter(); assertEquals("a new paragraph keeps the spacing", 200, e.current().style.line); e.select(20); e.list(ListKind.NUMBER); assertEquals(200, e.current().style.line); e.clearFormat(); assertEquals(0, e.current().style.line); e.selectAll(); assertFalse(e.current().sameLine)
        run { val z = engine(long); z.selectAll(); z.paragraph { it.copy(line = 100) }; val h1 = z.lay(0).height; val g1 = gaps(z, 0)[0]; val m = z.lay(0).layout!!.lineCount; z.paragraph { it.copy(line = 200) }; assertEquals("the whole paragraph grows by its lines alone", h1 + m * g1, z.lay(0).height, 4) }
        for (n in ParaStyle.LINES) { e.selectAll(); e.paragraph { it.copy(line = n) }; for (k in e.paragraphs.indices) { val q = e.lay(k); assertTrue(q.height > 0); for (o in 0..q.len step 7) { val y = e.caretAt(minOf(e.startOf(k) + o, e.text.length)); if (y != null) assertTrue(y.bottom > y.top) } }; var u = 0; repeat(60) { val o = (it * 37) % e.text.length; e.select(o); val z = e.caretAt(o)!!; val back = e.offsetAt(z.x, (z.top + z.bottom) / 2); if (e.caretAt(back)!!.top == z.top) u++ }; assertEquals("touch finds another line at $n", 60, u) }
        val w = engine(long + " " + long.repeat(60)); w.selectAll(); w.paragraph { it.copy(line = 150) }; w.lay(0); assertTrue(w.stylesOf(0, w.text.length).all { it.line == 150 }); val t = System.nanoTime(); repeat(40) { w.paragraphs.forEach { it.layout = null }; w.lay(0) }; val spaced = (System.nanoTime() - t) / 4e7; w.paragraph { it.copy(line = 0) }; val t2 = System.nanoTime(); repeat(40) { w.paragraphs.forEach { it.layout = null }; w.lay(0) }; log(Kit.fmt("SPEED laying out %d letters %.1f ms spaced, %.1f ms automatic", w.paragraphs[0].len, spaced, (System.nanoTime() - t2) / 4e7))
    }
    @Test fun s4_picture() = ui { val b = Bitmap.createBitmap(1000, 2300, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(Color.WHITE); c.translate(50f, 40f); for (n in ParaStyle.LINES) { val e = engine(long); e.selectAll(); e.paragraph { it.copy(line = n) }; val at = long.indexOf("خطة"); e.select(at, at + 3); e.format { it.copy(face = Face.of("gulzar"), ink = Ink.RED) }; val p = e.lay(0); e.drawText(c, p); c.translate(0f, p.height + 60f) }; File(Kit.out, "spacing.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }; Unit }
}
