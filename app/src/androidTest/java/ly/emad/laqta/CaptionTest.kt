package ly.emad.laqta

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import ly.emad.laqta.Kit.c
import org.junit.Assert.*
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File

/** Part 3: the speech engine on a made Libyan recording, from the video file to timed lines. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING) @RunWith(AndroidJUnit4::class)
class CaptionTest {
    private lateinit var a: MainActivity; private val vm get() = a.vm
    private fun engine() { val f = Model.FAST.at(c); if (!Model.FAST.ready(c)) { f.parentFile!!.mkdirs(); File(Kit.IN + Model.FAST.file).copyTo(f, true) }; assertTrue(Model.FAST.ready(c)) }
    private fun norm(s: String) = s.replace(Regex("[\u064B-\u0652\u0640]"), "").replace(Regex("[إأآٱ]"), "ا").replace('ى', 'ي').replace('ة', 'ه').replace('ؤ', 'و').replace('ئ', 'ي').replace(Regex("[^\u0621-\u064A0-9 ]"), " ").split(" ").filter { it.isNotEmpty() }
    private fun wrong(r: List<String>, h: List<String>): Double { val d = IntArray(h.size + 1) { it }; for (i in 1..r.size) { var p = d[0]; d[0] = i; for (j in 1..h.size) { val q = d[j]; d[j] = minOf(d[j] + 1, d[j - 1] + 1, p + if (r[i - 1] == h[j - 1]) 0 else 1); p = q } }; return d[h.size] / r.size.toDouble() }
    @Before fun up() { a = Kit.open() }

    @Test fun a_downloadsTheEngine() { Model.FAST.at(c).delete(); assertNull(Kit.main { Fetch.start(c, Model.FAST, false) }); assertTrue(Fetch.look(c, Model.FAST) is Fetch.S.Going); Kit.main { Fetch.stop(c, Model.FAST) }; assertEquals(Fetch.S.None, Fetch.look(c, Model.FAST)); assertFalse(Model.FAST.ready(c))
        assertNull(Kit.main { Fetch.start(c, Model.FAST, false) }); val t = SystemClock.elapsedRealtime(); Kit.until(420, "264 MB") { val s = Fetch.look(c, Model.FAST); if (s is Fetch.S.Bad) throw AssertionError(s.say); Model.FAST.ready(c) }; Kit.log("download", "sec", (SystemClock.elapsedRealtime() - t) / 1000); assertEquals(Fetch.S.None, Fetch.look(c, Model.FAST)) }
    @Test fun b_writesTheSpeech() { engine(); val ref = norm(File(Kit.IN + "speech.txt").readText()); val marks = File(Kit.IN + "speech.times").readLines().map { it.split("\t") }.map { norm(it[1]).joinToString("") to (it[0].toDouble() * 1000).toLong() }
        val p = Kit.project(Kit.clip("speech.mp4", "s")); Store.save(c, p); Kit.main { vm.open(p.id) }; Kit.until(30, "open") { vm.ready }; val t = SystemClock.elapsedRealtime(); Kit.main { vm.caption(Model.FAST, "") }; Kit.until(5, "started") { vm.hear.value is Hear.On }; Kit.until(700, "captions") { vm.hear.value is Hear.Idle }
        val q = vm.p!!.cues; val got = norm(q.joinToString(" ") { it.text }); val w = wrong(ref, got); val said = q.flatMap { it.words }; val off = ArrayList<Long>(); var i = 0; for ((s, at) in marks) { val k = (i until minOf(said.size, i + 5)).firstOrNull { norm(said[it].t).joinToString("") == s } ?: continue; off += said[k].a - at; i = k + 1 }
        off.sort(); Kit.log("captions", "sec", (SystemClock.elapsedRealtime() - t) / 1000, "wer", "%.2f".format(w), "words", got.size, "of", ref.size, "matched", off.size, "median_off_ms", off.getOrNull(off.size / 2), "p10", off.getOrNull(off.size / 10), "p90", off.getOrNull(off.size * 9 / 10), "unsure", said.count { !it.sure }); Kit.log("captions_text", "t", q.joinToString(" | ") { it.text })
        assertTrue("wrong $w", w < .40); assertTrue("offset ${off[off.size / 2]}", Math.abs(off[off.size / 2]) < 200); assertTrue(q.zipWithNext().all { (x, y) -> x.a <= y.a && x.b <= y.b }); assertTrue(q.all { it.words.size <= 4 })
        Kit.main { vm.preview!!.seek(1500) }; Kit.shot("c_lines"); Kit.main { vm.undo() }; assertEquals(0, vm.p!!.cues.size); Kit.main { vm.redo() }; val f = Kit.done(vm.p!!); f.strip("c_film", 800, 2500, 5000, 8000) }
    @Test fun c_stopsAtOnce() { engine(); val p = Kit.project(Kit.clip("speech.mp4", "s")); Store.save(c, p); Kit.main { vm.open(p.id) }; Kit.until(30, "open") { vm.ready }; Kit.main { vm.caption(Model.FAST, "") }; SystemClock.sleep(6000); val t = SystemClock.elapsedRealtime(); Kit.main { vm.stopCaption() }; Kit.until(20, "stopped") { vm.hear.value is Hear.Idle }; Kit.log("stop", "ms", SystemClock.elapsedRealtime() - t); assertEquals(0, vm.p!!.cues.size) }
    @Test fun d_silenceWritesNothing() { engine(); val ws = Captions.hear(c, Kit.clip("silent.mp4"), Model.FAST, "", { false }, {}) {}; assertEquals(0, ws.size) }
    @Test fun e_brokenEngineIsNoticed() { val f = Model.FAST.at(c); f.parentFile!!.mkdirs(); f.writeBytes(ByteArray(5000) { 7 }); assertFalse(Model.FAST.ready(c)); try { Captions.hear(c, Kit.clip("speech.mp4"), Model.FAST, "", { false }, {}) {}; fail() } catch (e: Media.Bad) { assertFalse(f.exists()) } }
    @Test fun f_onlyTheKeptPart() { engine(); val ws = Captions.hear(c, Kit.clip("speech.mp4").copy(inMs = 4000, outMs = 9000), Model.FAST, "", { false }, {}) {}; assertTrue(ws.isNotEmpty()); assertTrue(ws.all { it.a >= 4000 && it.a <= 9000 }) }
}
