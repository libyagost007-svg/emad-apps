package ly.emad.qabas

import org.junit.Assert.*
import org.junit.Test

/** A part of a text: which words a range, a handle, a loop and single touches mean. Every name and number here is invented. */
class PickLogicTest {
    private fun ws(vararg p: Triple<String, Float, Float>) = p.map { Match.Word(it.first, it.second, it.third, 1f) }
    /** Words of 40 to a line, laid from the right (or the left), in the order they are read. */
    private fun rtl(s: String, right: Float = 1000f) = s.split(" ").mapIndexed { i, w -> Match.Word(w, right - 100 * i - 90, right - 100 * i, 1f) }
    private fun ltr(s: String, left: Float = 0f) = s.split(" ").mapIndexed { i, w -> Match.Word(w, left + 100 * i, left + 100 * i + 90, 1f) }
    private fun page(vararg l: List<Match.Word>): Page { val p = Page(l.mapIndexed { i, w -> Box(w.minOf { it.x0 }, 100f * i, w.maxOf { it.x1 }, 100f * i + 60) }); l.forEachIndexed { i, w -> p.put(i, w) }; return p }
    private fun Page.say(l: Collection<Page.W>) = read(l).joinToString(" ") { it.w.text }
    private fun Page.at(k: Int, t: String) = line(k).first { it.w.text == t }

    @Test fun aLineAndTheHalfOfTheNext() { val p = page(rtl("واحد اثنان ثلاثة أربعة"), rtl("خمسة ستة سبعة ثمانية"), rtl("تسعة عشرة"))
        assertEquals("واحد اثنان ثلاثة أربعة خمسة ستة", p.say(p.range(p.at(0, "واحد"), p.at(1, "ستة")))); assertEquals("the other way round", "ثلاثة أربعة خمسة ستة سبعة ثمانية تسعة", p.say(p.range(p.at(2, "تسعة"), p.at(0, "ثلاثة"))))
        assertEquals("ستة", p.say(p.range(p.at(1, "ستة"), p.at(1, "ستة"))))
        // the finger half way along the second line, also beyond its end and under it
        assertEquals("ستة", p.word(p.row(850f, 130f)!!, 850f)!!.w.text); assertEquals("ثمانية", p.word(p.row(10f, 130f)!!, 10f)!!.w.text); assertEquals(2, p.row(500f, 900f)) }
    /** His video: an Arabic line with two numbers and a Latin name in it. The handle goes along the line and what is marked grows by one word at a time, never by a leap. */
    @Test fun nothingJumpsInMixedLines() {
        // as the app gives it: the Latin name is written from the left, so its words stand the other way round on the screen
        val mixed = listOf(Triple("للحجز", 910f, 1000f), Triple("0910000123", 700f, 900f), Triple("·", 680f, 690f), Triple("0920000456", 470f, 670f), Triple("Sahel", 250f, 330f), Triple("Food", 340f, 400f), Triple("K-17", 410f, 460f), Triple("مشاهدات", 100f, 240f))
        val p = page(rtl("منيو ورقم المطعم في المدينة"), ws(*mixed.toTypedArray()), rtl("تحديث اليوم"))
        for (start in listOf(false, true)) { val first = if (start) p.line(2).last() else p.line(0).first(); var had = -1; var last = emptyList<Page.W>()
            val xs = (0..100).map { if (start) 60f + it * 9.6f else 1010f - it * 9.6f }
            for (x in xs) { val s = p.read(p.pull(p.range(first, if (start) p.line(1).last() else p.line(1).first()), p.edge(p.row(x, 135f)!!, x, start)!!, start)); val n = s.size
                if (had >= 0) { assertTrue("$start at $x: from $had to $n words", n - had in 0..1 || !start && s.last().row == 1 && last.last().row == 0 && n == had); val row = s.filter { it.row == 1 }.sortedBy { it.vis }; for (i in 1 until row.size) assertEquals("one piece at $x", row[i - 1].vis + 1, row[i].vis) }
                had = n; last = s }
            if (!start) assertEquals("copied as it is written", "منيو ورقم المطعم في المدينة للحجز 0910000123 · 0920000456 Sahel Food K-17 مشاهدات", p.say(last)) }
        val half = p.range(p.line(0).first(), p.at(1, "0910000123")); assertEquals("منيو ورقم المطعم في المدينة للحجز 0910000123", p.say(half)); assertEquals("the second number stays out", listOf("K-17"), p.line(1).filter { it.w.text == "K-17" && it !in half }.map { it.w.text }) }
    @Test fun englishAndLinesOfNumbers() { val p = page(ltr("Pay before the end"), ltr("of this month please")); assertEquals("before the end of this", p.say(p.range(p.at(0, "before"), p.at(1, "this")))); assertFalse(p.rtl(0))
        val q = page(rtl("أرقام الهاتف هنا"), ltr("0910000123 0920000456", 700f), rtl("ثم العنوان")); assertTrue("numbers under an Arabic line begin on the right too", q.rtl(1)); assertEquals("0920000456", q.line(1).first().w.text); assertEquals("copied in their own order", "0910000123 0920000456", q.say(q.line(1))) }
    @Test fun columnsStayApart() { val right = Box(600f, 0f, 1000f, 60f); val rows = listOf(right, Box(0f, 0f, 400f, 60f), Box(600f, 100f, 1000f, 160f), Box(0f, 100f, 400f, 160f), Box(600f, 200f, 1000f, 260f), Box(0f, 200f, 400f, 260f)); val p = Page(rows); for (k in rows.indices) p.put(k, rtl(listOf("ا ب ت ث", "ج ح خ د", "ذ ر ز س", "ش ص ض ط", "ظ ع غ ف", "ق ك ل م")[k], rows[k].r))
        assertEquals("ا ب ت ث ذ ر ز س ظ ع", p.say(p.range(p.at(0, "ا"), p.at(4, "ع")))); assertEquals("ح خ د ش ص ض ط ق", p.say(p.range(p.at(1, "ح"), p.at(5, "ق")))); assertEquals("both columns when he goes from one into the other", "ا ب ت ث ج ح", p.say(p.range(p.at(0, "ا"), p.at(1, "ح"))))
        assertEquals("beside a short line the finger stays in its column", 4, p.row(560f, 230f, 4)) }
    @Test fun handles() { val p = page(rtl("واحد اثنان ثلاثة"), rtl("أربعة خمسة ستة")); val a = p.line(0)
        assertEquals("out into the next line", "واحد اثنان ثلاثة أربعة خمسة", p.say(p.pull(a, p.at(1, "خمسة"), false))); assertEquals("واحد", p.say(p.pull(a, p.at(0, "واحد"), false))); assertEquals("never across the other end", "ثلاثة", p.say(p.pull(listOf(p.at(0, "ثلاثة")), p.at(0, "واحد"), false))); assertEquals("ثلاثة", p.say(p.pull(a, p.at(1, "ستة"), true)))
        val gap = listOf(p.at(0, "واحد"), p.at(0, "ثلاثة")); assertEquals("a word he took out stays out", "واحد ثلاثة أربعة", p.say(p.pull(gap, p.at(1, "أربعة"), false))); assertEquals(2, p.runs(gap).size); assertEquals(2, p.runs(a + p.line(1)).size); assertEquals(1, p.runs(a).size)
        // the nearest end of a word, not the word the finger lies on
        assertEquals("واحد", p.edge(0, 880f, false)!!.w.text); assertEquals("اثنان", p.edge(0, 840f, false)!!.w.text); assertEquals("اثنان", p.edge(0, 880f, true)!!.w.text) }
    @Test fun theAppsOwnWordsComeLater() { val p = page(rtl("واحد اتنان ثلاثه")); val old = p.runs(p.range(p.at(0, "اتنان"), p.at(0, "ثلاثه"))); p.put(0, rtl("واحد اثنان ثلاثة")); assertEquals("اثنان ثلاثة", p.say(p.again(old))) }

    // ---- loops
    private val rows = listOf(Box(100f, 0f, 1000f, 50f), Box(100f, 80f, 1000f, 130f), Box(100f, 160f, 1000f, 210f), Box(100f, 240f, 1000f, 290f))
    private fun way(vararg p: Float): Pair<FloatArray, FloatArray> { val x = ArrayList<Float>(); val y = ArrayList<Float>(); for (i in 0 until p.size / 2 - 1) for (q in 0 until 12) { x += p[2 * i] + (p[2 * i + 2] - p[2 * i]) * q / 12; y += p[2 * i + 1] + (p[2 * i + 3] - p[2 * i + 1]) * q / 12 }; return x.toFloatArray() to y.toFloatArray() }
    private fun meant(w: Pair<FloatArray, FloatArray>): List<List<Int>> { val g = Aim.goal(w.first, w.second, rows, 3f); assertEquals(Aim.How.AREA, g.how); return rows.indices.map { k -> if (k in g.rows) Aim.words(g, (0..8).map { Box(1000f - 100 * it - 90, rows[k].t, 1000f - 100 * it, rows[k].b) }, { false }, 3f, k).toList() else emptyList() } }
    private val all = (0..8).toList()
    @Test fun loopWithAStep() {
        assertEquals("a line and the half of the next", listOf(all, (0..3).toList(), emptyList(), emptyList()), meant(way(1020f, -10f, 90f, -12f, 85f, 62f, 605f, 66f, 600f, 142f, 1015f, 145f, 1022f, 0f)))
        assertEquals("the half of a line and all of the next two", listOf(emptyList(), (5..8).toList(), all, all), meant(way(490f, 66f, 85f, 70f, 80f, 300f, 1020f, 303f, 1018f, 146f, 495f, 143f, 492f, 72f))) }
    @Test fun ovalsStillMeanAllOfIt() { val x = ArrayList<Float>(); val y = ArrayList<Float>(); for (i in 0 until 90) { val a = i / 90.0 * 6.283; x += (550 + 480 * kotlin.math.cos(a)).toFloat(); y += (105 + 125 * kotlin.math.sin(a)).toFloat() }
        assertEquals(listOf(all, all, all, emptyList()), meant(x.toFloatArray() to y.toFloatArray()))
        assertEquals("the diamond of a hasty finger", listOf(all, all, all, all), meant(way(550f, -12f, 200f, 30f, 85f, 145f, 200f, 270f, 550f, 302f, 900f, 270f, 1015f, 145f, 900f, 30f, 555f, -8f))) }
    @Test fun aLoopTakesWhatIsInIt() { assertEquals("only the right half of three lines", listOf((0..3).toList(), (0..3).toList(), (0..3).toList(), emptyList()), meant(way(1020f, -10f, 600f, -12f, 598f, 222f, 1018f, 225f, 1022f, 0f))) }
    /** Beside Arabic, numbers and Latin look the same whichever stands first: the app's own words say which. */
    @Test fun theAppSaysWhichStandsFirst() { fun w(t: String, a: Float, b: Float) = Match.Word(t, a, b, .99f)
        val n = listOf(Node("للحجز 0910000123 · 0920000456 Sahel Food هنا", 0f, 0f, 900f, 60f))
        val seen = listOf(w("للحجز", 800f, 890f), w("Sahel", 100f, 200f), w("Food", 210f, 300f), w("0920000456", 310f, 520f), w("·", 530f, 540f), w("0910000123", 550f, 780f), w("هنا", 10f, 90f))
        val o = Match.own(seen, n, 400f, 30f)!!; assertEquals("للحجز 0910000123 · 0920000456 Sahel Food هنا", o.joinToString(" ") { it.text }); assertEquals(550f, o[1].x0, 1f); assertEquals(310f, o[3].x0, 1f); assertEquals(100f, o[4].x0, 1f); assertEquals(300f, o[5].x1, 1f)
        val m = listOf(Node("للحجز Sahel Food 0920000456 · 0910000123 هنا", 0f, 0f, 900f, 60f)); assertEquals(m[0].text, Match.own(seen, m, 400f, 30f)!!.joinToString(" ") { it.text })
        assertNull(Match.turned(listOf(w("جهاز", 5f, 6f), w("iPhone", 1f, 2f), w("17", 3f, 4f), w("Pro", 4f, 5f)))); assertNull(Match.turned(listOf(w("للحجز", 5f, 6f), w("0910000123", 1f, 2f), w("0920000456", 3f, 4f)))) }
    /** With a text in hand, a stretch goes on from word to word, and only a whole loop begins anew. */
    @Test fun aLoopAmongTheWords() { fun l(vararg p: Float): Boolean { val n = p.size / 2; fun at(i: Int, d: Int): Float { val k = minOf(i / 8, n - 2); val f = (i - k * 8) / 8f; return p[2 * k + d] * (1 - f) + p[2 * k + 2 + d] * f }; val m = (n - 1) * 8 + 1; return Aim.loop(FloatArray(m) { at(it, 0) }, FloatArray(m) { at(it, 1) }, 40f) }
        assertTrue(l(500f, 0f, 200f, 20f, 50f, 60f, 200f, 110f, 500f, 120f, 800f, 110f, 950f, 60f, 800f, 20f, 510f, 4f))
        assertFalse("down into the next line", l(900f, 20f, 800f, 40f, 700f, 60f, 600f, 90f, 500f, 110f, 400f, 120f)); assertFalse("along a line and back a little", l(900f, 20f, 700f, 22f, 500f, 25f, 300f, 26f, 400f, 24f, 500f, 23f))
        assertFalse("down, far along and half the way back", l(900f, 20f, 890f, 60f, 880f, 110f, 500f, 112f, 100f, 115f, 200f, 113f, 400f, 112f)); assertFalse("round a line that stays a line", l(500f, 0f, 200f, 5f, 50f, 20f, 200f, 38f, 500f, 40f, 800f, 38f, 950f, 20f, 800f, 5f, 510f, 0f)) }
}
