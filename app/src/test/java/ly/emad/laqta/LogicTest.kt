package ly.emad.laqta

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

class LogicTest {
    private fun clip(id: String, ms: Long, speed: Float = 1f, trans: String? = null, tMs: Long = 800) = Clip(id, "file:///$id", srcMs = ms, speed = speed, trans = trans, transMs = tMs)
    private fun proj(vararg c: Clip) = Project("p", "تجربة", clips = c.toList())
    private var n = 0; private fun id() = "n${n++}"

    @Test fun clipsFollowEachOther() { val t = Timeline(proj(clip("a", 4000), clip("b", 6000, 2f), clip("c", 1000, .5f))); assertEquals(listOf(0L, 4000L, 7000L), t.slots.map { it.start }); assertEquals(9000L, t.total) }
    @Test fun transitionOverlaps() { val t = Timeline(proj(clip("a", 4000), clip("b", 4000, trans = "zoom"))); assertEquals(3200L, t.slots[1].start); assertEquals(7200L, t.total); assertEquals(800L, t.slots[1].transMs) }
    @Test fun shortClipShrinksItsTransition() { val t = Timeline(proj(clip("a", 4000), clip("b", 1000, trans = "zoom", tMs = 1200))); assertEquals(400L, t.slots[1].transMs) }
    @Test fun twoTransitionsNeverMeetInsideOneClip() { val t = Timeline(proj(clip("a", 4000), clip("b", 600, trans = "zoom"), clip("c", 4000, trans = "spin"))); val b = t.slots[1]; assertTrue(b.start + b.transMs <= t.slots[2].start) }
    @Test fun tooShortForATransitionIsACut() { val t = Timeline(proj(clip("a", 200), clip("b", 200, trans = "zoom"))); assertEquals(0L, t.slots[1].transMs) }
    @Test fun firstClipHasNoTransition() { assertEquals(0L, Timeline(proj(clip("a", 4000, trans = "zoom"), clip("b", 4000))).slots[0].transMs) }
    @Test fun emptyProject() { val t = Timeline(proj()); assertEquals(0L, t.total); assertNull(t.at(0)) }
    @Test fun split() { val p = Edit.split(proj(clip("a", 6000, 2f)), 1000, "b")!!; assertEquals(2, p.clips.size); assertEquals(2000L, p.clips[0].outMs); assertEquals(2000L, p.clips[1].inMs); assertEquals(3000L, Timeline(p).total) }
    @Test fun splitAtTheEdgeIsRefused() { assertNull(Edit.split(proj(clip("a", 6000)), 100, "b")); assertNull(Edit.split(proj(clip("a", 6000)), 5950, "b")) }
    @Test fun wordsFollowTheirClip() {
        val q = Cue("q", "a", 2000, 3000, listOf(Word("سلام", 2000, 2500), Word("عليكم", 2500, 3000))); var p = proj(clip("a", 6000), clip("b", 6000)).copy(cues = listOf(q))
        assertEquals(2000L, Timeline(p).lines[0].a); p = Edit.move(p, "a", 1); assertEquals(8000L, Timeline(p).lines[0].a); p = Edit.put(p, p.clip("a")!!.copy(speed = 2f)); assertEquals(7000L, Timeline(p).lines[0].a)
        p = Edit.put(p, p.clip("a")!!.copy(inMs = 2400)); assertEquals(6000L, Timeline(p).lines[0].a); assertEquals(0, Timeline(Edit.delete(p, "a")).lines.size) }
    @Test fun splitCarriesWords() { val q = listOf(Cue("1", "a", 500, 900, listOf(Word("أ", 500, 900))), Cue("2", "a", 4000, 4500, listOf(Word("ب", 4000, 4500)))); val p = Edit.split(proj(clip("a", 6000)).copy(cues = q), 2000, "b")!!; assertEquals(listOf("a", "b"), p.cues.map { it.clip }); assertEquals(listOf(500L, 4000L), Timeline(p).lines.map { it.a }) }
    @Test fun trimmedOutWordsHide() { val p = proj(clip("a", 6000).copy(inMs = 3000)).copy(cues = listOf(Cue("1", "a", 500, 900, listOf(Word("أ", 500, 900))))); assertEquals(0, Timeline(p).lines.size) }
    @Test fun editedLineKeepsTimes() { val q = Cue("1", "a", 0, 1000, listOf(Word("توا", 0, 400, false), Word("وصل", 400, 1000))); val r = q.withText("توّا وصل"); assertEquals(400L, r.words[1].a); assertTrue(r.words[0].sure); assertEquals(3, q.withText("توا وصل الجديد").words.size) }
    @Test fun saveAndLoad() { val p = proj(clip("a", 4000).copy(filter = "gold", turn = 90, crop = false, hdr = true), clip("b", 4000, .5f, "burn")).copy(cues = listOf(Cue("1", null, 0, 900, listOf(Word("«سعر» \"120\"", 0, 900, false)))), music = Music("content://x", "أغنية", 9000, .3f, listOf(1, 500, 999)), look = Look("fill", 1, 2), shape = Shape.WIDE); assertEquals(p, Json.read(Json.write(p))) }
    @Test fun undamagedByUnknownFields() { val s = Json.write(proj(clip("a", 4000))).replaceFirst("{", "{\"later\":[1,2],"); assertEquals(1, Json.read(s).clips.size) }
    @Test fun frameSizesAreEven() { for (s in Shape.entries) for (q in listOf(540, 720, 1080, 2160)) { val (w, h) = s.size(q); assertEquals(0, w % 2); assertEquals(0, h % 2) }; assertEquals(1080 to 1920, Shape.TALL.size(1080)); assertEquals(1920 to 1080, Shape.WIDE.size(1080)) }
    @Test fun spaceNeeded() { assertTrue(Sums.need(60_000, 1080) > 2 * Sums.bytes(60_000, 1080)); assertTrue(Sums.bytes(60_000, 2160) > Sums.bytes(60_000, 1080)) }
    @Test fun clock() { assertEquals("0:07", Sums.clock(7900)); assertEquals("1:02:03", Sums.clock(3723_000)) }
    @Test fun strobeStaysUnderThreeFlashesASecond() { var f = 0; var was = 0f; for (ms in 0L until 10_000 step 10) { val b = Sums.beat(emptyList(), 0, ms); if (b > .5f && was <= .5f) f++; was = b }; assertTrue("$f in 10 s", f <= 21) }
    @Test fun beatFollowsTheMusic() { val b = listOf(100, 600, 1100, 1600); assertEquals(0f, Sums.beat(b, 2000, 50), 0f); assertTrue(Sums.beat(b, 2000, 600) > .99f); assertTrue(Sums.beat(b, 2000, 2600) > .99f); assertTrue(Sums.beat(b, 2000, 1000) < .15f) }

    @Test fun findsBeats() { for (bpm in listOf(76, 84, 92, 100, 110, 120, 128, 140, 150)) { val r = Beats.RATE; val x = FloatArray(r * 14); val step = 60.0 / bpm; val rnd = java.util.Random(3)
        for (i in x.indices) { val t = i / r.toDouble(); val k = (t - .2) % step; if (t >= .2) x[i] += (.8 * exp(-k * 28) * sin(2 * PI * (52 + 60 * exp(-k * 40)) * k)).toFloat(); val h = (t - .2 + step / 2) % step; if (t > .2) x[i] += (.22 * exp(-h * 70) * rnd.nextGaussian()).toFloat(); x[i] += (.05 * sin(2 * PI * 220 * t)).toFloat() }
        val got = Beats.find(x); assertTrue("$bpm: ${got.size}", got.size in (13 * bpm / 60 - 2)..(14 * bpm / 60 + 2) || (bpm > 140 && got.size in (13 * bpm / 120 - 2)..(14 * bpm / 120 + 2))); val off = got.map { g -> val q = (g / 1000.0 - .2) / step; abs(q - Math.round(q)) * step * 1000 }.sorted(); assertTrue("$bpm off ${off[off.size / 2]}", off[off.size / 2] < 45) } }
    @Test fun silenceHasNoBeat() { assertEquals(0, Beats.find(FloatArray(Beats.RATE * 10)).size); assertEquals(0, Beats.find(FloatArray(100)).size) }

    private fun raw(vararg p: Triple<Int, Int, String>) = ("#0\t100\n" + p.joinToString("") { "${it.first}\t${it.second}\t${it.third}\n" }).toByteArray()
    @Test fun wordsFromPieces() { val w = Captions.words(raw(Triple(20, 900, " الس"), Triple(30, 900, "لام"), Triple(60, 300, " عليكم"), Triple(80, 900, "،")), 10_000, 12_000); assertEquals(listOf("السلام", "عليكم،"), w.map { it.t }); assertEquals(10_020L, w[0].a); assertTrue(w[0].sure); assertTrue(w[1].b > w[1].a) }
    @Test fun letterSplitBetweenPieces() { val b = " س".toByteArray(); val r = java.io.ByteArrayOutputStream(); r.write("#0\t9\n10\t900\t".toByteArray()); r.write(b, 0, 2); r.write("\n12\t900\t".toByteArray()); r.write(b, 2, 1); r.write("\n".toByteArray()); assertEquals("س", Captions.words(r.toByteArray(), 0, 1000).single().t) }
    @Test fun madeUpWordsAreDropped() { val w = "وصلت البضاعة اشتركوا في القناة".split(" ").mapIndexed { i, s -> Word(s, i * 300L, i * 300L + 300) }; assertEquals("وصلت البضاعة", Captions.clean(w).joinToString(" ") { it.t }) }
    @Test fun stuckWordIsKeptOnce() { val w = "باهي باهي باهي باهي توا".split(" ").mapIndexed { i, s -> Word(s, i * 300L, i * 300L + 300) }; assertEquals("باهي توا", Captions.clean(w).joinToString(" ") { it.t }) }
    @Test fun linesAreShort() { val w = (0 until 20).map { Word("كلمة$it", it * 400L, it * 400L + 380) }; val l = Lines.group(w, "a", ::id); assertTrue(l.all { it.words.size <= 4 && it.text.length <= 30 }); assertEquals(20, l.sumOf { it.words.size }); assertTrue(l.zipWithNext().all { (a, b) -> a.b <= b.a }) }
    @Test fun aPauseOpensALine() { val l = Lines.group(listOf(Word("سلام", 0, 300), Word("تفضل", 2000, 2300)), "a", ::id); assertEquals(2, l.size); assertEquals(800L, l[0].b) }
    @Test fun nothingHeard() { assertEquals(0, Captions.words(ByteArray(0), 0, 100).size); assertEquals(0, Lines.group(emptyList(), "a", ::id).size) }
}
