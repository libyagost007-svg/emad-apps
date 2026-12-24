package ly.emad.laqta

import android.graphics.Color
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import ly.emad.laqta.Kit.c
import org.junit.Assert.*
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import kotlin.math.abs

/** Part 1: cutting, joining, transitions, words, sound and the finished file, through the app's own export. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING) @RunWith(AndroidJUnit4::class)
class EditTest {
    private val red = 0xFFE02020.toInt(); private val blue = 0xFF2040E0.toInt(); private val green = 0xFF20C040.toInt()
    @Before fun up() { FxBook.load(c); Kit.open() }

    @Test fun a_joinThreeKinds() { // 1080p with sound, tall 60 frames a second, turned and silent
        val p = Kit.project(Kit.clip("a.mp4").copy(inMs = 1000, outMs = 3000), Kit.clip("b.mp4").copy(outMs = 2000), Kit.clip("c.mp4").copy(outMs = 2000)); val f = Kit.done(p, 1080)
        assertEquals(1080 to 1920, if (f.turn % 180 != 0) f.h to f.w else f.w to f.h); assertTrue("${f.ms}", abs(f.ms - 6000) < 150); assertTrue(f.audio); f.strip("e_join", 500, 1500, 2500, 3500, 4500, 5500)
        val x = f.sound(); assertTrue(Kit.loud(x, 300, 1700) > .02); assertTrue(Kit.loud(x, 2300, 3700) > .02); assertTrue(Kit.loud(x, 4400, 5800) < .005) }
    @Test fun b_everyTransitionBothWays() { // colours change places on the two rows, so each transition runs both ways up
        val cols = listOf("red.mp4", "blue.mp4"); val ids = FxBook.of("transition").map { it.id }; val k = (0..ids.size).map { i -> Kit.clip(cols[i % 2], "k$i").copy(outMs = 2000, trans = if (i == 0) null else ids[i - 1]) } + (0 until ids.size).map { i -> Kit.clip(cols[(i + ids.size + 1) % 2], "z$i").copy(outMs = 2000, trans = ids[(i + 1) % ids.size]) }
        val p = Kit.project(*k.toTypedArray()); val tl = Timeline(p); val f = Kit.done(p); assertTrue("${f.ms} for ${tl.total}", abs(f.ms - tl.total) < 200)
        for (s in tl.slots) { val col = if (s.clip.uri.contains("red")) red else blue; val next = tl.slots.getOrNull(s.i + 1); val a = s.start + s.transMs + 60; val b = (next?.start ?: s.end) - 60
            try { Kit.near(col, f.at(a)); Kit.near(col, f.at(b)) } catch (e: AssertionError) { throw AssertionError("clip ${s.i} (${s.clip.trans}): ${e.message}") } }
        for (r in 0..1) for (j in 0 until 3) { val t = tl.slots.filter { it.transMs > 0 }.drop(r * ids.size).take(ids.size).drop(j * 4).take(4); f.strip("e_trans_${r}_$j", *t.flatMap { listOf(it.start + 200, it.start + 400, it.start + 600) }.toLongArray()) } }
    @Test fun c_crossfadeSound() { val f = Kit.done(Kit.project(Kit.clip("red.mp4", "r").copy(outMs = 2000), Kit.clip("blue.mp4", "b").copy(outMs = 2000, trans = "fade"))); val x = f.sound(); val solo = Kit.loud(x, 300, 900); val mid = Kit.loud(x, 1500, 1700); assertTrue("$solo $mid", mid < solo * 1.25 && mid > solo * .4) }
    @Test fun d_shapesAndFit() {
        val wide = Kit.clip("red_wide.mp4"); val tall = Kit.done(Kit.project(wide.copy(outMs = 1000, crop = false))); val b = tall.at(500, "e_fit"); Kit.near(red, b); val g = Kit.patch(b, .5f, .06f); assertTrue("bars ${g.toList()}", g[0] in 40..200)
        val full = Kit.done(Kit.project(wide.copy(outMs = 1000))).at(500); Kit.near(red, full, .5f, .06f)
        val sq = Kit.done(Kit.project(wide.copy(outMs = 1000)).copy(shape = Shape.SQUARE)); assertEquals(sq.w, sq.h); val wd = Kit.done(Kit.project(wide.copy(outMs = 1000)).copy(shape = Shape.WIDE), 720); assertEquals(1280 to 720, wd.w to wd.h) }
    @Test fun e_turn() { // left half red, right half green: a quarter turn puts red on top
        val k = Kit.clip("halves.mp4").copy(outMs = 800); val p = Kit.project(k).copy(shape = Shape.SQUARE); val a = Kit.done(p).at(400); Kit.near(red, a, .2f, .5f); Kit.near(green, a, .8f, .5f)
        val b = Kit.done(p.copy(clips = listOf(k.copy(turn = 90)))).at(400, "e_turn"); Kit.near(red, b, .5f, .2f); Kit.near(green, b, .5f, .8f); val d = Kit.done(p.copy(clips = listOf(k.copy(turn = 270)))).at(400); Kit.near(green, d, .5f, .2f) }
    @Test fun f_speedAndVolume() { val a = Kit.clip("a.mp4"); val f = Kit.done(Kit.project(a.copy(id = "1", outMs = 4000, speed = 2f), a.copy(id = "2", outMs = 1000, speed = .5f), a.copy(id = "3", outMs = 1500, volume = 0f))); assertTrue("${f.ms}", abs(f.ms - 5500) < 200); val x = f.sound(); assertTrue(Kit.loud(x, 300, 1700) > .02); assertTrue(Kit.loud(x, 2300, 3700) > .02); assertTrue("${Kit.loud(x, 4300, 5300)}", Kit.loud(x, 4300, 5300) < .003)
        var z = 0; for (i in 8001 until 24000) if (x[i - 1] < 0 && x[i] >= 0) z++; val hz = z / 1.0; assertTrue("pitch $hz", hz in 425.0..455.0) }
    @Test fun g_musicLoopsAndFades() { val m = Media.music(c, Kit.uri("music.mp3"), Store.dir(c, "src")); val f = Kit.done(Kit.project(Kit.clip("c.mp4").copy(outMs = 5000), Kit.clip("photo.jpg", "p").copy(outMs = 5000)).copy(music = m.copy(volume = .6f))); assertTrue("${f.ms}", abs(f.ms - 10_000) < 200); val x = f.sound(); val v = Kit.loud(x, 1000, 2000); assertTrue(v > .02); assertTrue(Kit.loud(x, 5000, 6000) > v * .8); assertTrue(Kit.loud(x, 9750, 9990) < v * .6) }
    @Test fun h_wordsAndLooks() { val w = listOf(Word("وصلت", 300, 900), Word("البضاعة", 900, 1600), Word("الجديدة", 1600, 2400)); val q = Cue("1", "k", 300, 2400, w); val was = WordsLook.uploads
        val p = Kit.project(Kit.clip("b30.mp4", "k").copy(outMs = 3000, filter = "cinema", effect = "beatzoom")).copy(cues = listOf(q)); val f = Kit.done(p, 720); f.strip("e_words_lit", 600, 1200, 2000, 2700)
        val u = WordsLook.uploads - was; Kit.log("uploads", "lit", u); assertTrue("$u uploads for 3 words", u in 3..6); val lit = Kit.patch(f.at(1900), .24f, .74f); Kit.log("lit", "rgb", lit.toList())
        for (s in listOf("word", "bounce", "rise", "pop", "fill")) Kit.done(p.copy(look = Look(s, 1, 1)), 540).strip("e_words_$s", 400, 950, 1100, 1700, 2100) }
    @Test fun i_cancel() { val a = Kit.clip("a.mp4"); val before = count(); val p = Kit.project(*(0..5).map { a.copy(id = "k$it") }.toTypedArray()); Kit.main { Exporter.state.value = ExportState.Idle; Exporter.start(c, p, 1080) }; Kit.until(60, "progress") { (Exporter.state.value as? ExportState.Running)?.let { it.pct >= 2 } ?: false }
        Kit.main { Exporter.cancel(c) }; Kit.until(20, "cancelled") { Exporter.state.value == ExportState.Idle }; assertEquals(0, Exporter.temp(c).listFiles()!!.size); assertEquals(before, count()); assertNull(Exporter.interrupted(c)); assertTrue(Kit.done(Kit.project(a.copy(outMs = 1000))).ms > 800) }
    @Test fun j_oneFrameClipsAndLongList() { val r = Kit.clip("red.mp4", "r"); val b = Kit.clip("blue.mp4", "b"); val p = Kit.project(*(0 until 24).map { (if (it % 2 == 0) r else b).copy(id = "s$it", inMs = it * 40L, outMs = it * 40L + 300) }.toTypedArray()); val f = Kit.done(p); assertTrue("${f.ms}", abs(f.ms - 7200) < 250); Kit.near(red, f.at(150)); Kit.near(blue, f.at(450)); Kit.near(blue, f.at(7050)) }
    private fun count() = c.contentResolver.query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, arrayOf("_id"), null, null, null)!!.use { it.count }
}
