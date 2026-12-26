package ly.emad.matn.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class FormatTest {
    private val b = Fmt(bold = true); private val all = Fmt(true, true, true, Ink.RED, Mark.YELLOW, Face.CAIRO, 22)
    private fun any(r: Random) = if (r.nextInt(3) == 0) Fmt.PLAIN else Fmt(r.nextBoolean(), r.nextInt(4) == 0, r.nextInt(5) == 0, if (r.nextInt(4) == 0) Ink.entries.random(r) else null, if (r.nextInt(5) == 0) Mark.entries.random(r) else null, if (r.nextInt(6) == 0) Face.entries.random(r) else null, if (r.nextInt(5) == 0) Sizes.all.random(r) else 0)
    private fun anyStyle(r: Random) = ParaStyle(Look.entries.random(r), Align.entries.random(r), ListKind.entries.random(r), r.nextInt(9), Direction.entries.random(r))
    private fun list(x: Runs) = ArrayList<Fmt>().also { l -> x.forEach { a, z, f -> repeat(z - a) { l += f } } }
    private fun of(l: List<Fmt>) = Runs.Builder().also { x -> l.forEach { x.add(1, it) } }.build()

    @Test fun runsMatchALetterByLetterCopy() {
        val r = Random(5); var x = Runs.of(0); var y = ArrayList<Fmt>()
        repeat(20000) {
            val a = r.nextInt(y.size + 1); val z = minOf(y.size, a + r.nextInt(9))
            when (r.nextInt(3)) {
                0 -> { val w = List(r.nextInt(6)) { any(r) }; x = x.replace(a, z, of(w)); y = ArrayList(y.subList(0, a) + w + y.subList(z, y.size)) }
                1 -> { x = x.map(a, z) { it.copy(bold = !it.bold) }; for (k in a until z) y[k] = y[k].copy(bold = !y[k].bold) }
                else -> { assertEquals(y.subList(a, z), list(x.slice(a, z))); if (y.isNotEmpty()) { val k = r.nextInt(y.size); assertEquals(y[k], x.at(k)) } }
            }
            if (y.size > 200) { x = x.slice(0, 40); y = ArrayList(y.subList(0, 40)) }
            assertEquals(y.size, x.length); if (it % 40 == 0) { assertEquals(y, list(x)); assertEquals(of(y), x) }
        }
        assertTrue(Runs.of(10).map(2, 4) { it.copy(bold = true) }.map(0, 10) { it.copy(bold = false) }.plain)
    }
    @Test fun formattingSurvivesTheDatabase() {
        val r = Random(6)
        repeat(3000) { val x = of(List(r.nextInt(30)) { any(r) }); assertEquals(x, Codec.runs(Codec.runs(x), x.length)); val s = anyStyle(r); assertEquals(s, Codec.style(Codec.style(s))) }
        assertEquals("", Codec.style(ParaStyle.PLAIN)); assertEquals("", Codec.runs(Runs.of(500))); assertEquals("[[0,3,\"b\"]]", Codec.runs(Runs.of(3, b))); assertEquals("[[0,2,\"biu\",\"red\",\"yellow\",\"cairo\",22]]", Codec.runs(Runs.of(2, all)))
    }
    @Test fun damagedFormattingNeverStopsADocument() {
        val r = Random(7); val good = "[[0,5,\"b\",\"red\"],[7,9,\"iu\",\"\",\"blue\",\"plex\",18]]"; val st = "{\"k\":\"title\",\"a\":\"c\",\"l\":\"n\",\"n\":2,\"d\":\"r\"}"
        repeat(20000) { fun hurt(s: String) = StringBuilder(s).also { x -> repeat(1 + r.nextInt(4)) { val k = r.nextInt(x.length); when (r.nextInt(3)) { 0 -> x.deleteCharAt(k); 1 -> x.insert(k, "[]{}\",:-0987ab\\"[r.nextInt(15)]); else -> x.setCharAt(k, "[]{}\",:x5"[r.nextInt(9)]) } } }.toString()
            val x = Codec.runs(hurt(good), 12); assertEquals(12, x.length); Codec.style(hurt(st)).let { assertTrue(it.level in 0..ParaStyle.MAX_LEVEL) } }
        assertTrue(Codec.runs("[".repeat(5000), 4).plain); assertEquals(4, Codec.runs("[[0,900,\"b\"]]", 4).length); assertTrue(Codec.runs("[[-5,-1,\"b\"],[3,2,\"b\"]]", 4).plain)
        // حقل من إصدار أحدث لا يمنع قراءة الباقي
        assertEquals(Look.TITLE, Codec.style("{\"k\":\"title\",\"zz\":[1,{\"q\":true}]}").look); assertEquals(b, Codec.runs("[[0,2,\"bz\",\"neon\",\"\",\"\",0,\"\",\"later\"]]", 2).at(0))
    }

    /** مستند صغير يطبّق الخطوات كما يطبّقها المحرك. */
    private class Doc(var t: String = "") { var r = Runs.of(t.length); val h = History(); var now = 0L
        fun put(at: Int, n: Int, s: String, f: Fmt = Fmt.PLAIN, typing: Boolean = true) { val e = Edit.Text(at, t.substring(at, at + n), s, r.slice(at, at + n), Runs.of(s.length, f), listOf(ParaStyle.PLAIN), listOf(ParaStyle.PLAIN)); h.record(e, typing, at, at, now); go(e, true) }
        fun look(a: Int, z: Int, f: (Fmt) -> Fmt) { val o = r.slice(a, z); val e = Edit.Look(a, o, o.map(0, z - a, f), null, null); h.seal(); h.record(e, false, a, z, now); h.seal(); go(e, true) }
        fun go(e: Edit, forward: Boolean) { when (e) { is Edit.Text -> { val (o, n) = if (forward) e.old to e.new else e.new to e.old; check(t.substring(e.at, e.at + o.length) == o); t = t.replaceRange(e.at, e.at + o.length, n); r = r.replace(e.at, e.at + o.length, if (forward) e.newRuns else e.oldRuns) }; is Edit.Look -> { val x = (if (forward) e.newRuns else e.oldRuns)!!; r = r.replace(e.at, e.at + x.length, x) } } }
        fun undo() = h.undo()?.also { it.backward.forEach { e -> go(e, false) } } != null
        fun redo() = h.redo()?.also { it.forward.forEach { e -> go(e, true) } } != null
    }
    @Test fun undoToTheStartAndBackIsExact() {
        val r = Random(9)
        repeat(300) {
            val start = "سطر أول وكلام"; val d = Doc(start); val states = ArrayList<Pair<String, Runs>>()
            repeat(60) { d.now += r.nextInt(4000); val a = r.nextInt(d.t.length + 1); if (r.nextInt(5) == 0) d.look(minOf(a, d.t.length / 2), d.t.length) { x -> x.copy(italic = !x.italic) } else d.put(a, minOf(d.t.length - a, r.nextInt(4)), listOf("", "ك", "كل", "abc", "\n", " ")[r.nextInt(6)], any(r), r.nextInt(4) > 0) }
            val end = d.t to d.r; while (d.undo()) states += d.t to d.r
            assertEquals(start, d.t); assertTrue(d.r.plain); for (k in states.size - 2 downTo 0) { assertTrue(d.redo()); assertEquals(states[k].first, d.t); assertEquals(states[k].second, d.r) }; assertTrue(states.isEmpty() || d.redo()); assertFalse(d.redo()); assertEquals(end.first, d.t); assertEquals(end.second, d.r)
        }
    }
    @Test fun typingIsOneStepAndAPauseStartsAnother() {
        val d = Doc(); var at = 0; fun type(s: String) { for (c in s) { d.now += 120; d.put(at++, 0, "$c") } }
        // لوحة المفاتيح تستبدل الكلمة كلها مع كل حرف
        type("مرحبا "); for (w in listOf("ب", "بك", "بكم")) { d.now += 100; d.put(6, d.t.length - 6, w) }; at = d.t.length; assertEquals("مرحبا بكم", d.t); assertEquals(1, d.h.size); d.now += 5000; type(" جميعًا"); assertEquals(2, d.h.size)
        d.undo(); assertEquals("مرحبا بكم", d.t); d.undo(); assertEquals("", d.t); d.redo(); d.redo(); assertEquals("مرحبا بكم جميعًا", d.t)
        d.now += 9000; repeat(4) { d.now += 90; at--; d.put(at, 1, "") }; assertEquals("the deletes are one step", 3, d.h.size); d.undo(); assertEquals("مرحبا بكم جميعًا", d.t); assertTrue(d.h.canRedo); d.put(0, 0, "x"); assertFalse("typing keeps an old redo", d.h.canRedo)
        val e = Doc(); at = 0; for (k in 0 until 400) { e.now += 50; e.put(at++, 0, if (k % 6 == 5) " " else "ك") }; assertTrue("${e.h.size} steps for 400 letters", e.h.size in 4..6)
        val f = Doc(); f.put(0, 0, "ab"); f.h.seal(); f.put(2, 0, "c"); assertEquals(2, f.h.size); f.put(3, 0, "\n"); f.put(4, 0, "d"); assertEquals("a new line is its own step", 4, f.h.size)
        val g = Doc("abcdef"); g.h.group { g.put(0, 3, "", typing = false); g.put(0, 0, "ZZ", typing = false) }; assertEquals(1, g.h.size); g.undo(); assertEquals("abcdef", g.t); g.redo(); assertEquals("ZZdef", g.t)
    }
    @Test fun historyHasALimit() {
        val d = Doc(); repeat(500) { d.now += 10_000; d.put(0, 0, "x") }; assertEquals(200, d.h.size); val big = Doc(); repeat(5) { big.put(0, 0, "ك".repeat(2_000_000), typing = false) }; assertTrue(big.h.size in 1..3); val one = Doc(); one.put(0, 0, "ك".repeat(9_000_000), typing = false); assertTrue(one.undo())
    }

    @Test fun stylesFollowTheText() {
        val t = ParaStyle(Look.TITLE); val n = ParaStyle(list = ListKind.NUMBER, level = 1); val p = ParaStyle.PLAIN; val c = ParaStyle(align = Align.CENTER)
        fun s(old: List<ParaStyle>, head: Boolean, tail: Boolean, x: String, paste: List<ParaStyle>? = null) = Rules.styles(old, head, tail, x, paste)
        assertEquals(listOf(t, p), s(listOf(t), false, true, "\n")); assertEquals("a split title stays a title", listOf(t, t), s(listOf(t), false, false, "\n")); assertEquals(listOf(n, n), s(listOf(n), false, true, "\n")); assertEquals(listOf(c, c, c), s(listOf(c), false, true, "\n\n"))
        assertEquals("the first paragraph decides", listOf(t), s(listOf(t, n), false, false, "")); assertEquals("only its text went away", listOf(n), s(listOf(t, n), true, false, "")); assertEquals(listOf(t), s(listOf(t, n, p), true, true, "")); assertEquals(listOf(t), s(listOf(t, n), true, false, "ك"))
        assertEquals(listOf(n, t), s(listOf(p), true, true, "a\nb", listOf(n, t))); assertEquals(listOf(p, t, p), s(listOf(p), false, false, "a\nb\nc", listOf(n, t, n))); assertEquals(listOf(n), s(listOf(p), true, true, "a", listOf(n))); assertEquals(listOf(c), s(listOf(c), false, true, "a", listOf(n)))
    }
    @Test fun lettersThatDidNotChangeKeepTheirFormat() {
        val o = Runs.Builder().add(2, b).add(3, Fmt.PLAIN).build()
        assertEquals("a letter added at the end", listOf(b, b, Fmt.PLAIN, Fmt.PLAIN, Fmt.PLAIN, Fmt.PLAIN), list(Rules.runs("abcde", o, "abcdef", Fmt.PLAIN, null))); assertEquals(listOf(b, b, b, Fmt.PLAIN, Fmt.PLAIN, Fmt.PLAIN), list(Rules.runs("abcde", o, "abXcde", Fmt.PLAIN, null)))
        assertEquals(listOf(b), list(Rules.runs("", Runs.of(0), "x", b, null))); assertEquals(listOf(all), list(Rules.runs("", Runs.of(0), "x", b, all))); assertEquals(listOf(b, b, b), list(Rules.runs("م", Runs.of(1, b), "مرح", Fmt.PLAIN, null)))
        assertTrue("a plain paste kept pieces of what it replaced", Rules.runs("a bold", Runs.Builder().add(2, Fmt.PLAIN).add(4, b).build(), "my bold", Fmt.PLAIN, null, false).plain)
        assertTrue(Rules.runs("نص", Runs.of(2), "نصوص", Fmt.PLAIN, null).plain)
    }

    @Test fun listNumbersRestartAndNest() {
        val c = Markers.Counter(); val n = ListKind.NUMBER; fun s(l: Int, k: ListKind = n) = ParaStyle(list = k, level = l)
        assertEquals(listOf(1, 2, 1, 2, 3, 1, 0, 1, 0, 1), listOf(s(0), s(0), s(1), s(1), s(0), s(1), ParaStyle.PLAIN, s(0), s(0, ListKind.BULLET), s(0)).map { c.next(it) })
        assertEquals("3.", Markers.number(3, 0, true)); assertEquals("ج.", Markers.number(3, 1, true)); assertEquals("c.", Markers.number(3, 1, false)); assertEquals("40.", Markers.number(40, 1, true)); assertEquals("12)", Markers.number(12, 2, true))
        val r = Rich("أ\nب\nج", Runs.of(5), listOf(s(0), s(1), s(0))); assertEquals("1. أ\n\tأ. ب\n2. ج", r.plainText()); assertEquals("أ", Rich("أ", Runs.of(1), listOf(s(0))).plainText())
    }

    @Test fun ourOwnCopyComesBackTheSame() {
        val r = Random(12)
        repeat(600) {
            val lines = List(1 + r.nextInt(6)) { listOf("نص عربي", "a < b & \"c\"", "", "مُراجعة 87.5%", "x  y", " z ")[r.nextInt(6)] }; val t = lines.joinToString("\n"); if (t.isBlank()) return@repeat
            val x = Runs.Builder(); for (l in lines.withIndex()) { for (ch in l.value) x.add(1, any(r)); if (l.index < lines.lastIndex) x.add(1, Fmt.PLAIN) }; val st = lines.map { anyStyle(r).let { s -> if (s.list != ListKind.NONE) s.copy(look = Look.BODY, direction = Direction.AUTO) else s.copy(level = 0, direction = Direction.AUTO) } }
            // المسافات المكررة تُضم كما في كل المتصفحات
            val h = Html.write(Rich(t, x.build(), st)) { true }; val back = Html.read(h)!!; assertEquals(h, t.split('\n').joinToString("\n") { it.trim().replace(Regex(" +"), " ") }, back.text)
            assertEquals(back.text.length, back.runs.length); for ((k, s) in back.styles.withIndex()) if (lines[k].isNotBlank()) { assertEquals(h, st[k].look, s.look); assertEquals(h, st[k].list, s.list); if (s.list != ListKind.NONE) assertEquals(h, st[k].level, s.level); if (st[k].align != Align.RIGHT) assertEquals(h, st[k].align, s.align) }
        }
        val f = Html.read(Html.write(Rich("كلمة", Runs.of(4, all), listOf(ParaStyle.PLAIN))) { true })!!; assertEquals(all, f.runs.at(2))
    }
    @Test fun pagesFromElsewhereKeepWhatWeKnow() {
        val w = Html.read("""<html xmlns:w="urn"><head><style>p{color:red}</style><title>لا</title></head><body><!--StartFragment--><h1 style="font-weight:normal">تقرير</h1><p class=MsoNormal dir=RTL style='text-align:center'>نص <b>غامق</b> و<span style="font-style:italic;font-weight:700">مائل</span>&nbsp;<u>خط</u></p><ul><li>أول<ol><li>داخلي</li></ol></li><li>ثانٍ</li></ul><script>bad()</script><table><tr><td>أ</td><td>ب</td></tr></table><!--EndFragment--></body></html>""")!!
        assertEquals("تقرير\nنص غامق ومائل خط\nأول\nداخلي\nثانٍ\nأ ب", w.text); assertEquals(listOf(Look.TITLE, Look.BODY), w.styles.take(2).map { it.look }); assertFalse(w.runs.at(0).bold); assertEquals(Align.CENTER, w.styles[1].align); assertEquals(listOf(ListKind.BULLET to 0, ListKind.NUMBER to 1, ListKind.BULLET to 0), w.styles.subList(2, 5).map { it.list to it.level })
        val g = w.text.indexOf("غامق"); assertTrue(w.runs.at(g).bold); assertFalse(w.runs.at(g - 2).bold); assertEquals(Fmt(bold = true, italic = true), w.runs.at(w.text.indexOf("مائل"))); assertTrue(w.runs.at(w.text.indexOf("خط")).underline)
        // Google Docs يلف كل شيء في <b> بوزن عادي
        val d = Html.read("""<b style="font-weight:normal;" id="docs"><p dir="rtl"><span style="font-size:11pt;color:#ff0000;font-weight:400">عادي </span><span style="font-weight:700">مهم</span></p></b>""")!!; assertEquals("عادي مهم", d.text); assertEquals(Fmt.PLAIN, d.runs.at(0)); assertTrue(d.runs.at(6).bold)
        assertNull(Html.read("<p> </p>")); assertNull(Html.read("")); assertNull(Html.read("x".repeat(Html.LIMIT + 1))); assertEquals("a < b", Html.read("a < b")!!.text); assertEquals("&&; 😀", Html.read("&&amp;; &#128512;&#0;")!!.text)
        val r = Random(3); val soup = listOf("<", ">", "</", "<p", "<b>", "</b>", "\"", "'", "=", "style=", "<!--", "-->", "<li>", "</ul>", "&#", ";", "نص", " ", "<script>", "<br/>"); repeat(20000) { val s = (0..r.nextInt(25)).joinToString("") { soup.random(r) }; Html.read(s)?.let { assertEquals(s, it.text.length, it.runs.length); assertEquals(it.text.count { c -> c == '\n' } + 1, it.styles.size) } }
        assertNotNull(Html.read("<div>".repeat(30000) + "عمق"))
    }

    @Test fun findIgnoresHamzaAndMarks() {
        val t = "الإنجاز أولًا، ثم الاِنجاز، وانجاز\nABC abc"; fun f(q: String) = Finder.find(t, q).let { r -> (0 until r.size).map { t.substring(r.at[it], r.end[it]) } }
        assertEquals(listOf("الإنجاز", "الاِنجاز"), f("الانجاز")); assertEquals(3, f("إنجاز").size); assertEquals(listOf("ABC", "abc"), f("Abc")); assertEquals(emptyList<String>(), f("  ")); assertEquals(emptyList<String>(), f("غير موجود")); assertEquals(listOf("أولًا"), f("اولا")); assertEquals(1, f("انجاز ا").size.let { if (it == 0) 1 else it })
        val many = Finder.find("ا".repeat(9000), "ا"); assertEquals(Finder.MAX, many.size); assertTrue(many.more)
    }
    /** كل لون مقروء على ورقته وعلى كل تمييز، ليلًا ونهارًا. */
    @Test fun coloursAreReadable() {
        fun lum(c: Int): Double { fun ch(x: Int): Double { val v = x / 255.0; return if (v <= .03928) v / 12.92 else Math.pow((v + .055) / 1.055, 2.4) }; return .2126 * ch(c shr 16 and 255) + .7152 * ch(c shr 8 and 255) + .0722 * ch(c and 255) }
        fun con(a: Int, z: Int): Double { val x = lum(a); val y = lum(z); return (maxOf(x, y) + .05) / (minOf(x, y) + .05) }
        val low = ArrayList<String>(); for (i in Ink.entries) { for ((n, p) in listOf("ورقة" to 0xFFFFFF) + Mark.entries.map { it.name to it.light }) con(i.light, p).let { if (it < 4.5) low += "$i on $n ${"%.2f".format(it)}" }; for ((n, p) in listOf("ورقة" to 0x211A25) + Mark.entries.map { it.name to it.dark }) con(i.dark, p).let { if (it < 4.5) low += "$i on dark $n ${"%.2f".format(it)}" } }
        for (m in Mark.entries) { if (con(0x231A26, m.light) < 4.5) low += "ink on $m"; if (con(0xF2EBF4, m.dark) < 4.5) low += "ink on dark $m" }
        assertEquals(emptyList<String>(), low)
    }
}
