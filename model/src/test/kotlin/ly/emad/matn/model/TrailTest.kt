package ly.emad.matn.model

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class TrailTest {
    private fun any(r: Random) = if (r.nextInt(3) == 0) Fmt.PLAIN else Fmt(r.nextBoolean(), r.nextInt(4) == 0, false, if (r.nextInt(3) == 0) Ink.entries.random(r) else null, null, if (r.nextInt(4) == 0) Face.entries.random(r) else null, if (r.nextInt(5) == 0) 22 else 0)
    private fun style(r: Random) = ParaStyle(Look.entries.random(r), Align.entries.random(r), ListKind.entries.random(r), r.nextInt(9), Direction.entries.random(r), ParaStyle.LINES.random(r))
    /** مستند يكتب في التاريخ كما يفعل المحرك. */
    private class Doc { val p = Replay("", Runs.of(0), listOf(ParaStyle.PLAIN)); val h = History(); var now = 0L; val shots = HashMap<Long, String>()
        fun state() = "${p.text}|${p.runs}|${p.styles}"
        fun put(at: Int, n: Int, s: String, r: Runs, y: (Int) -> List<ParaStyle>, typing: Boolean) { val a = p.text.substring(0, at).count { it == '\n' }; val old = p.text.substring(at, at + n); val os = p.styles.subList(a, a + old.count { it == '\n' } + 1).toList(); val e = Edit.Text(at, old, s, p.runs.slice(at, at + n), r, os, y(s.count { it == '\n' } + 1)); assertTrue(p.apply(e, true)); h.record(e, typing, at, at + n, now, wall = 1000 + now) }
        fun undo() { val s = h.undo() ?: return; for (e in s.backward) assertTrue(p.apply(e, false)); h.mark(s, true, 1000 + now) }
        fun redo() { val s = h.redo() ?: return; for (e in s.forward) assertTrue(p.apply(e, true)); h.mark(s, false, 1000 + now) } }

    @Test fun packedTextComesBackExactly() {
        val r = Random(3); val bits = listOf("كلمة", "\\", "\n", "12:", "😀", "\uD83D", "\uDE00", "\u0000", ":", "", "\\u12", "«»")
        repeat(5000) { val l = List(r.nextInt(6)) { List(r.nextInt(5)) { bits.random(r) }.joinToString("") }; val t = Pack.join(l); assertEquals(l, Pack.split(t)); assertEquals("no half letters reach the database", t, String(t.toByteArray(Charsets.UTF_8), Charsets.UTF_8)) }
        repeat(20000) { val t = StringBuilder(Pack.join(listOf("كلمة", "a\\b", "12:3"))); t.setCharAt(r.nextInt(t.length), "0:9\\x"[r.nextInt(5)]); Pack.split(t.toString()) }
    }
    @Test fun aDamagedRowIsRefusedNotGuessed() {
        val r = Random(8); val e = TrailEntry(1, TrailKind.CHANGE, 0, 0, listOf(Edit.Text(3, "أول\nثان", "x", Runs.of(7), Runs.of(1, Fmt(bold = true)), listOf(ParaStyle.PLAIN, ParaStyle(line = 150)), listOf(ParaStyle.PLAIN)), Edit.Look(0, Runs.of(4), Runs.of(4, Fmt(size = 18)), null, null)), 2, 9)
        val b = Trail.body(e); assertEquals(b, Trail.body(TrailEntry(1, TrailKind.CHANGE, 0, 0, Trail.edits(b)!!, 2, 9))); assertEquals(2 to 9, Trail.span(b)); repeat(30000) { val t = StringBuilder(b); repeat(1 + r.nextInt(3)) { val k = r.nextInt(t.length); if (r.nextBoolean()) t.deleteCharAt(k) else t.setCharAt(k, "0:9-TL{x"[r.nextInt(8)]) }; Trail.edits(t.toString()); Trail.note(t.toString()) }
    }
    /** تعديلات عشوائية تُحفظ في منتصفها، ثم يُفتح المستند من سجله: التراجع والإعادة كما كانا، وكل نسخة قديمة تُسترجع كما كانت تمامًا. */
    @Test fun historyRebuiltFromTheTrailIsTheSame() {
        val r = Random(17); val words = listOf("كلمة ", "a", "\n", "سطر\nآخر", "", "😀", "مُراجعةٌ"); var steps = 0
        repeat(120) { round ->
            val d = Doc(); val rows = LinkedHashMap<Long, TrailEntry>(); val shots = LinkedHashMap<Long, String>(); shots[1] = d.state(); d.h.after(1)
            fun save(lost: Boolean = false) { val at = d.h.at; val l = d.h.entries(); if (lost) return; for (x in l) { assertTrue("only the last row may be written again", x.seq !in rows || x.seq == rows.keys.last()); val b = Trail.body(x); rows[x.seq] = TrailEntry(x.seq, x.kind, x.began, x.ended, Trail.edits(b)!!, Trail.span(b).first, Trail.span(b).second, x.target, x.about) }; d.h.saved(at) }
            repeat(90) { d.now += r.nextInt(2500); steps++; val n = d.p.text.length; val at = r.nextInt(n + 1)
                when (r.nextInt(9)) {
                    0, 1, 2 -> { val s = words.random(r); val z = minOf(n - at, r.nextInt(4)); if (s.isNotEmpty() || z > 0) d.put(at, z, s, Runs.of(s.length, any(r)), { k -> val a = d.p.styles[d.p.text.substring(0, at).count { it == '\n' }]; List(k) { a } }, r.nextBoolean()) }
                    3 -> { val s = "حرف"[r.nextInt(3)].toString(); d.h.seal(); d.put(n, 0, s, Runs.of(1), { listOf(d.p.styles.last()) }, true); d.now += 100; if (r.nextBoolean()) d.put(n, 1, "", Runs.of(0), { listOf(d.p.styles.last()) }, true) }
                    4 -> { val z = minOf(n, at + r.nextInt(6)); val o = d.p.runs.slice(at, z); val f = any(r); val e = Edit.Look(at, o, o.map(0, z - at) { f }, null, null); d.p.apply(e, true); d.h.seal(); d.h.record(e, false, at, z, d.now); d.h.seal() }
                    5 -> { val p = d.p.text.substring(0, at).count { it == '\n' }; val e = Edit.Look(at, null, null, listOf(d.p.styles[p]), listOf(style(r))); d.p.apply(e, true); d.h.seal(); d.h.record(e, false, at, at, d.now); d.h.seal() }
                    6, 7 -> d.undo(); else -> d.redo()
                }
                if (r.nextInt(4) == 0) save(r.nextInt(5) == 0); val last = d.h.entries().lastOrNull()?.seq ?: rows.keys.lastOrNull() ?: 1; shots[last] = d.state()
            }
            save(); val list = rows.values.sortedBy { it.seq }; assertEquals("numbers without a hole", (2L..(list.last().seq)).toList(), list.map { it.seq })
            // كل نسخة: من الحاضر إلى الوراء صفًا صفًا
            val back = Replay(d.p.text, d.p.runs, d.p.styles); val by = list.associateBy { it.seq }
            for (e in list.asReversed()) { assertEquals("after row ${e.seq}", shots[e.seq], "${back.text}|${back.runs}|${back.styles}"); val t = by[e.target]; when { e.step -> e.edits.asReversed().forEach { assertTrue(back.apply(it, false)) }; e.kind == TrailKind.UNDO -> t!!.edits.forEach { assertTrue(back.apply(it, true)) }; else -> t!!.edits.asReversed().forEach { assertTrue(back.apply(it, false)) } } }
            assertEquals("|[]|${listOf(ParaStyle.PLAIN)}", "${back.text}|[]|${back.styles}")
            val (done, undone) = History.rebuild(list); val h = History(); h.older(done, undone); var a = d.h.undo(); var b = h.undo(); var k = 0; while (a != null) { assertEquals("step ${k++}", a.seq, b!!.seq); assertEquals(a.edits.size, b.edits.size); a = d.h.undo(); b = h.undo() }
        }
        assertTrue(steps > 10000)
    }
    @Test fun rebuildingFromTheMiddleNeverInventsAStep() {
        fun e(n: Long, k: TrailKind, t: Long = 0) = TrailEntry(n, k, 0, 0, if (k == TrailKind.WRITE) listOf(Edit.Text(0, "", "x", Runs.of(0), Runs.of(1), listOf(ParaStyle.PLAIN), listOf(ParaStyle.PLAIN))) else emptyList(), target = t)
        val (d, u) = History.rebuild(listOf(e(10, TrailKind.UNDO, 5), e(11, TrailKind.WRITE), e(12, TrailKind.WRITE), e(13, TrailKind.UNDO, 12))); assertEquals(listOf(11L), d.map { it.seq }); assertEquals(listOf(12L), u.map { it.seq })
        val (f, g) = History.rebuild(listOf(e(11, TrailKind.WRITE), e(12, TrailKind.REDO, 5), e(13, TrailKind.WRITE))); assertEquals("a redo of an unknown step hides what is under it", listOf(13L), f.map { it.seq }); assertTrue(g.isEmpty())
    }
    @Test fun aMissedChangeStopsTheReplay() { val p = Replay("abc", Runs.of(3), listOf(ParaStyle.PLAIN)); val e = Edit.Text(1, "q", "zz", Runs.of(1), Runs.of(2), listOf(ParaStyle.PLAIN), listOf(ParaStyle.PLAIN)); assertFalse(p.apply(e, true)); assertFalse(p.apply(e, false)); assertEquals("abc", p.text.toString()); assertFalse(p.apply(Edit.Look(2, Runs.of(5), Runs.of(5), null, null), true)) }
    @Test fun notesSayWhatChanged() {
        val e = Edit.Look(0, Runs.of(9), Runs.Builder().add(4, Fmt.PLAIN).add(5, Fmt(bold = true, ink = Ink.RED)).build(), listOf(ParaStyle.PLAIN), listOf(ParaStyle(line = 150))); assertEquals(listOf("bold", "ink", "line"), Trail.tags(e))
        val n = Trail.note(Trail.note(TrailEntry(4, TrailKind.FORMAT, 1, 2, listOf(e), about = "ك".repeat(500))))!!; assertEquals(Trail.SHOWN, n.about.length); assertEquals(listOf("bold", "ink", "line"), n.tags)
        val long = Trail.note(Trail.note(TrailEntry(4, TrailKind.WRITE, 1, 2, listOf(Edit.Text(0, "", "😀".repeat(100), Runs.of(0), Runs.of(200), listOf(ParaStyle.PLAIN), listOf(ParaStyle.PLAIN))))))!!; assertEquals(120, long.new.length); assertEquals(80, long.newMore); assertNull(Trail.note("تالف"))
    }
    @Test fun findingExactlyAndWholeWords() {
        fun f(t: String, q: String, e: Boolean = false, w: Boolean = false) = Finder.find(t, q, e, w).let { x -> x.at.indices.map { t.substring(x.at[it], x.end[it]) } }
        val t = "أحمد واحمد وأَحْمَدُ والأحمدي Ahmed ahmed"; assertEquals(4, f(t, "احمد").size); assertEquals(listOf("أحمد", "أَحْمَدُ").size - 1, f(t, "أحمد", w = true).size); assertEquals(listOf("أحمد", "أحمد"), f(t, "أحمد", e = true)); assertEquals(listOf("أحمد"), f(t, "أحمد", e = true, w = true)); assertEquals(listOf("ahmed"), f(t, "ahmed", e = true)); assertEquals(2, f(t, "ahmed", w = true).size)
        assertEquals("a word with vowel signs is another word when exact", 0, f("كتابٌ", "كتاب", e = true).size); assertEquals(listOf("كتابٌ"), f("كتابٌ", "كتاب")); assertEquals(1, f("«كتاب»، كتابي", "كتاب", w = true).size); assertEquals(0, f("x", " ", e = true).size); assertEquals(3, f("aaaaaa", "aa", e = true).size); assertEquals(1, f("😀a😀", "a", e = true, w = true).size)
        val many = Finder.find("ab ".repeat(6000), "ab"); assertEquals(5000, many.size); assertTrue(many.more); assertEquals(6000, Finder.find("ab ".repeat(6000), "ab", max = Int.MAX_VALUE).size)
    }
    @Test fun lineSpacingIsKeptAndCopied() {
        for (n in ParaStyle.LINES) assertEquals(ParaStyle(line = n), Codec.style(Codec.style(ParaStyle(line = n)))); assertEquals(0, Codec.style("{\"s\":9000}").line); assertEquals(ParaStyle(line = 150, align = Align.CENTER), Codec.style("{\"a\":\"c\",\"s\":150,\"zz\":4}"))
        val r = Rich("أ\nب", Runs.of(3), listOf(ParaStyle(line = 115), ParaStyle(line = 200, align = Align.JUSTIFY))); val b = Html.read(Html.write(r) { true })!!; assertEquals(r.styles, b.styles); assertEquals("spacing from other apps is left out", 0, Html.read("<p style=\"line-height:1.5\">x</p>")!!.styles[0].line)
    }
    @Test fun halvesOfAnEmojiAreReplacedInPlace() { assertEquals("a\uFFFDb😀\uFFFD", Clean.halves("a\uD83Db😀\uD83D")); assertEquals("\uFFFDx", Clean.halves("\uDE00x")); val t = "كلام 😀 عادي"; assertSame(t, Clean.halves(t)) }
    @Test fun sealsDependOnEveryPart() { val s = Seal.Key(ByteArray(32) { 7 }); assertEquals(Seal.of(s, 1, "a", ""), Seal.of(s, 1, "a", "")); assertNotEquals(Seal.of(s, "1a", ""), Seal.of(s, "1", "a")); assertNotEquals(Seal.of(s, 1), Seal.of(Seal.Key(ByteArray(32) { 8 }), 1)); assertNotEquals(s.id, Seal.Key(ByteArray(32) { 8 }).id) }
}
