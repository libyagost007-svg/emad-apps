package ly.emad.laqta

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import ly.emad.laqta.Kit.c
import org.junit.After
import org.junit.Assert.*
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import kotlin.math.abs

/** Part 2: the moving preview and its looks, on the real screen. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING) @RunWith(AndroidJUnit4::class)
class PreviewTest {
    private val red = 0xFFE02020.toInt(); private val blue = 0xFF2040E0.toInt(); private lateinit var a: MainActivity; private val vm get() = a.vm
    private fun start(p: Project) { Store.save(c, p); a = Kit.open(); Kit.main { vm.open(p.id) }; try { Kit.until(40, "preview ready") { vm.ready } } catch (e: AssertionError) { throw AssertionError("${e.message}: ${vm.viewError} ${Kit.why(Preview.lastCause)}") } }
    @After fun down() { runCatching { Kit.main { if (vm.p != null) vm.leave() } } }
    private fun see(want: Int, n: String) { val t = SystemClock.elapsedRealtime(); while (true) try { Kit.near(want, view(n), .5f, .25f, 60); return } catch (e: AssertionError) { if (SystemClock.elapsedRealtime() - t > 12_000) throw e; SystemClock.sleep(700) } }
    private fun view(n: String): Bitmap { Kit.clear(); val b = Kit.shot(n); val r = Kit.dev.findObject(By.desc("المعاينة")).visibleBounds; return Bitmap.createBitmap(b, r.left, r.top, r.width(), r.height()) }
    private fun two() = Kit.project(Kit.clip("red.mp4", "r").copy(outMs = 3000), Kit.clip("blue.mp4", "b").copy(outMs = 3000, trans = "fade", transMs = 800))

    @Test fun a_showsTheFrameAsked() { start(two()); see(red, "p_red"); Kit.main { vm.pos = 4500; vm.preview!!.seek(4500) }; SystemClock.sleep(3000); see(blue, "p_blue")
        Kit.main { vm.preview!!.seek(2600) }; val t = SystemClock.elapsedRealtime(); var m: IntArray; do { SystemClock.sleep(1500); m = Kit.patch(view("p_mid"), .5f, .25f) } while (!(m[0] in 50..205 && m[2] in 50..205) && SystemClock.elapsedRealtime() - t < 15_000); Kit.log("mid", "rgb", m.toList(), "ms", SystemClock.elapsedRealtime() - t); assertTrue("mixed ${m.toList()}", m[0] in 50..205 && m[2] in 50..205) }
    @Test fun b_playsToTheEnd() { start(two()); val f0 = ClipLook.frames; val t = SystemClock.elapsedRealtime(); Kit.main { vm.preview!!.play() }; Kit.until(60, "end") { vm.pos > 4900 || (!vm.playing && SystemClock.elapsedRealtime() - t > 9000) }; val s = (SystemClock.elapsedRealtime() - t) / 1000.0; Kit.log("play_two_rows", "sec", s, "frames", ClipLook.frames - f0, "err", Preview.lastCause); assertNull(vm.viewError); assertTrue("$s s", s < 20); Kit.until(20, "stopped") { !vm.playing }; SystemClock.sleep(500); Kit.main { vm.preview!!.play() }; Kit.until(15, "again from the start") { vm.pos in 200..2000 && vm.playing } }
    @Test fun c_lookChangesWithoutRebuild() { start(Kit.project(Kit.clip("red.mp4", "r"))); val pl = Kit.main { vm.preview!!.player }; see(red, "p_plain"); Kit.main { vm.editClip { it.copy(filter = "mono", filterK = 1f) } }; SystemClock.sleep(3000); val g = Kit.patch(view("p_mono"), .5f, .25f); assertTrue("grey ${g.toList()}", abs(g[0] - g[1]) < 12 && abs(g[1] - g[2]) < 12); assertSame(pl, Kit.main { vm.preview!!.player })
        Kit.main { vm.undo() }; SystemClock.sleep(3000); see(red, "p_undo"); Kit.main { vm.redo() }; SystemClock.sleep(3000); val q = Kit.patch(view("p_redo"), .5f, .25f); assertTrue(abs(q[0] - q[2]) < 12) }
    @Test fun d_everyEffectPlays() { start(Kit.project(Kit.clip("b30.mp4", "k"))); for (f in FxBook.of("effect")) { val f0 = ClipLook.frames; Kit.main { vm.editClip { it.copy(effect = f.id, effectK = .8f) }; vm.preview!!.play() }; SystemClock.sleep(3000); assertNull(f.id, vm.viewError); val n = ClipLook.frames - f0; Kit.log("fx_live", "id", f.id, "fps", n / 3.0); assertTrue("${f.id} drew $n", n > 0) }; Kit.shot("p_effects") }
    @Test fun e_editsKeepThePlace() { start(two()); Kit.main { vm.pos = 1500; vm.preview!!.seek(1500); vm.split() }; assertEquals(3, vm.p!!.clips.size); Kit.until(20, "ready") { vm.ready }; assertTrue(abs(Kit.main { vm.preview!!.posMs } - 1500) < 100); Kit.main { vm.remove() }; assertEquals(2, vm.p!!.clips.size); Kit.main { vm.undo(); vm.undo() }; assertEquals(2, vm.p!!.clips.size); assertEquals(3000L, vm.p!!.clips[0].outMs); Kit.until(20, "ready") { vm.ready }; assertNull(vm.viewError) }
    @Test fun e2_manyEditsAtOnce() { start(two()); for (r in 0..2) { Kit.main { vm.preview!!.play() }; SystemClock.sleep(400L * r); Kit.main { vm.pos = 1500; vm.split(); vm.remove(); vm.undo(); vm.redo(); vm.undo(); vm.undo() }; Kit.until(40, "ready after a storm $r") { vm.ready }; assertNull(vm.viewError); Kit.main { vm.preview!!.pause(); vm.preview!!.seek(400) } }; see(red, "p_storm") }
    @Test fun f_scrubbing() { start(two()); val r = Kit.dev.findObject(By.desc("الشريط الزمني")).visibleBounds; Kit.dev.swipe(r.left + 40, r.centerY(), r.right - 60, r.centerY(), 60); SystemClock.sleep(3000); assertTrue("${vm.pos}", vm.pos > 4000); see(blue, "p_scrub"); assertEquals("b", vm.sel) }
    @Test fun g_releasedOutOfSight() { start(two()); Kit.main { vm.preview!!.play() }; SystemClock.sleep(600); Kit.main { vm.preview!!.pause(); vm.preview!!.seek(300) }; Kit.dev.pressHome(); Kit.until(10, "player released") { vm.preview == null }; val f0 = ClipLook.frames; SystemClock.sleep(3000); assertEquals(f0, ClipLook.frames); c.startActivity(android.content.Intent(c, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); Kit.until(30, "back") { vm.ready }; see(red, "p_back") }
    @Test fun h_wordsOnThePreview() { start(Kit.project(Kit.clip("red.mp4", "r")).copy(cues = listOf(Cue("1", null, 0, 3000, listOf(Word("سلام", 0, 1500), Word("عليكم", 1500, 3000)))))); Kit.main { vm.preview!!.seek(500) }; SystemClock.sleep(3000); val b = view("p_words"); var light = 0; for (x in 0 until b.width step 3) for (y in (b.height * .66).toInt() until (b.height * .82).toInt() step 3) { val p = b.getPixel(x, y); if (android.graphics.Color.green(p) > 170) light++ }; assertTrue("$light light dots", light > 60) }
}
