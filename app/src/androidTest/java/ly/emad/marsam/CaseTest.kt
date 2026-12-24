package ly.emad.marsam

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import ly.emad.marsam.Lab.c
import ly.emad.marsam.Lab.dev
import org.junit.Assert.*
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.util.concurrent.atomic.AtomicReference

/** «ماذا يحدث لو…» : each case ends in words or in finished work, never in a crash or a lost picture. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING) @RunWith(AndroidJUnit4::class)
class CaseTest {
    private fun say(f: () -> Unit): String = try { f(); "" } catch (e: Say) { e.s } catch (e: Stopped) { e.s }
    @Test fun a_brokenFiles() { for (n in listOf("words.jpg", "empty.jpg", "head.jpg")) { val e = say { Source.open(Lab.file("small/$n"), n) }; Lab.log("broken", "file", n, "said", e.isNotEmpty()); assertTrue(n, e.isNotEmpty()) }
        // a file cut short: it opens or it is explained, and never ends the app
        val e = say { val s = Source.open(Lab.file("small/cut.jpg"), "cut"); Gate.look(c, s.view); s.region(Rect(0, s.h - 40, 40, s.h)); Paper(s, null).look(Paper.Tone.COLOR) }; Lab.log("broken", "file", "cut.jpg", "said", e)
        assertTrue(say { Save.take(c, Uri.parse("content://media/external/images/media/999999999")) }.isNotEmpty()); assertTrue(say { Save.take(c, Uri.fromFile(Lab.file("small/empty.jpg"))) }.isNotEmpty()) }
    @Test fun b_oddPictures() { for (n in listOf("one.png", "clear.png", "cmyk.jpg", "gray.jpg", "long.jpg")) { val s = Source.open(Lab.file("small/$n"), n); val k = Gate.look(c, s.view); val p = Photo(s, Kind(false, "", emptyList(), null)); if (s.w > 100) { val g = Rebuild.fill(c, s.w, s.h, Lab.disc(s.view.width, s.view.height, s.view.width / 2f, s.view.height / 2f, s.view.height / 9f), s.k) { p.full(it) }; p.push(Step(listOf(g))); for (png in listOf(false, true)) { val o = p.save(Lab.out, png); val q = Source.open(o.file, "q"); assertEquals("$n $png", s.w to s.h, q.w to q.h) } }; Things.find(c, s.view); Lab.log("odd", "file", n, "size", "${s.w}x${s.h}", "page", k.page) } }
    /** A picture with see-through parts stays see-through when it is saved without loss. */
    @Test fun c_seeThrough() { val p = Photo(Source.open(Lab.file("small/clear.png"), "clear"), Kind(false, "", emptyList(), null)); p.push(Step(crop = Rect(0, 0, 400, 300))); val b = android.graphics.BitmapFactory.decodeFile(p.save(Lab.out, true).file.path); assertTrue("${Color.alpha(b.getPixel(5, 5))}", Color.alpha(b.getPixel(5, 5)) in 80..100) }
    /** The app is closed in the middle of work: the changes are there when it is opened again. */
    @Test fun d_closedApp() { val b = Lab.scene(1600, 1200); Lab.ball(b, 500f, 700f, 80f); val p = Lab.photo(Lab.jpeg(b, "draft.jpg"), Kind(false, "عادية", listOf(android.graphics.RectF(10f, 10f, 60f, 30f)), null)); val g = Lab.work(Lab.Server { _, _ -> error("") }).rebuild(p, Lab.disc(1600, 1200, 500f, 700f, 88f), Mode.PHONE).value; p.push(Step(listOf(g), Look(.2f), Rect(100, 100, 1500, 1100))); Draft.put(c, p); assertTrue(Draft.has(c)); val q = Draft.get(c)!!; assertEquals(p.now.look, q.now.look); assertEquals(p.now.crop, q.now.crop); assertEquals(0, Lab.diff(p.shown(), q.shown()).second); assertEquals(1, q.text.size); assertTrue(q.canUndo); val x = p.save(Lab.out, true); val y = q.save(Lab.out, true); assertEquals(0, Lab.diff(android.graphics.BitmapFactory.decodeFile(x.file.path), android.graphics.BitmapFactory.decodeFile(y.file.path)).second); File(c.filesDir, "draft/state.json").writeText("{broken"); assertNull(Draft.get(c)); Draft.drop(c); assertFalse(Draft.has(c)) }
    /** Fifteen changes one after another: memory settles, nothing slows down. */
    @Test fun e_longSession() { val p = Lab.photo(Lab.jpeg(Lab.scene(4000, 3000), "long.jpg")); val m = Trial.Meter(c); val T = ArrayList<Long>(); val w = Lab.work(Lab.Server { _, _ -> error("") }); val M = ArrayList<Long>(); val v = p.src.view; for (i in 0 until 15) { val t0 = System.nanoTime(); val g = w.rebuild(p, Lab.disc(v.width, v.height, 300f + 95 * i, 900f + 25 * (i % 5), 60f), Mode.PHONE).value; p.push(Step(p.now.patches + g)); p.shown(); T += (System.nanoTime() - t0) / 1_000_000; Runtime.getRuntime().gc(); M += android.os.Debug.getPss() / 1024 }; val o = p.save(Lab.out, false); m.end(); Lab.log("long", "ms", T, "mb", M, "peak", m.peak, "kept", Lab.f(100.0 * (o.blocks - o.touched) / o.blocks, 2)); assertTrue("$T", T.takeLast(5).average() < T.take(5).average() * 2.2 + 300); assertTrue("$M", M.last() < M[3] + 420) }
    /** Two pieces of work at once share the engines without waiting for ever or mixing. */
    @Test fun f_together() { val a = Trial.pages(c)[0].first; val want = Reader.read(c, a).map { it.text }; val bad = AtomicReference<Throwable>(null); val t = List(3) { i -> Thread { try { repeat(2) { if (i == 2) { Things.find(c, Lab.scene(900, 700)); Models.closeAll() } else assertEquals(want, Reader.read(c, a).map { it.text }) } } catch (e: Throwable) { bad.set(e) } }.apply { start() } }; t.forEach { it.join(120_000) }; bad.get()?.let { throw it } }
    /** A word that is too long, no words, and every letter shape: the design keeps its measures. */
    @Test fun g_designs() { val D = Drawer(c); for (d in Ready.all) { val b = D.final(d, 1f); Lab.save(b, "ready_${d.name}"); assertEquals(d.w.toInt(), b.width) }; val l = Layer(what = What.TEXT, x = 0f, y = 0f, w = 300f, text = "", size = 40f); assertTrue(D.size(l).second > 10); assertTrue(D.size(l.copy(text = "كلمة ".repeat(200))).second > 1000)
        // hamza and marks on the first line are inside the picture
        for (f in Fonts.all) { val x = Layer(what = What.TEXT, x = 20f, y = 0f, w = 600f, text = "أُلْأَ إِلى آخر", size = 90f, font = f.id, color = Color.BLACK); val b = Pic.blank(640, 400); D.draw(Design(w = 640f, h = 400f, layers = listOf(x)), android.graphics.Canvas(b), 1f, 100); val top = (0 until 640).count { Color.red(b.getPixel(it, 0)) < 128 }; val words = Lab.px(b).count { Color.red(it) < 128 }; if (top > 0) Lab.log("cut", "font", f.id, "px", top); assertEquals(f.id, 0, top); assertTrue(f.id, words > 800); assertTrue(f.id, Fonts.of(c, f.id, false) != android.graphics.Typeface.DEFAULT) }
        assertTrue(say { Fonts.add(c, "x.ttf", "no font".byteInputStream()) }.isNotEmpty()); assertTrue(say { Fonts.add(c, "x.exe", "no".byteInputStream()) }.isNotEmpty()) }
    /** The app comes back after the system took it away, and after the phone was turned. */
    @Test fun h_turnedAndRestored() { val b = Lab.scene(1600, 1200); val a = Lab.open(Lab.send(Lab.jpeg(b, "turn.jpg"))); Lab.until(60, "photo") { a.vm.scr is Scr.OnPhoto && a.vm.busy == null }; dev.setOrientationLeft(); SystemClock.sleep(2500); Lab.shot("c_turned"); dev.setOrientationNatural(); SystemClock.sleep(2500); dev.unfreezeRotation(); Lab.find("حفظ"); val p = (a.vm.scr as Scr.OnPhoto).p; val g = Lab.work(Lab.Server { _, _ -> error("") }).rebuild(p, Lab.disc(p.src.view.width, p.src.view.height, 700f, 800f, 70f), Mode.PHONE).value; p.push(Step(listOf(g))); Draft.put(c, p); val z = Lab.open(); Lab.main { z.vm.scr = Scr.Home }; Lab.tap("متابعة"); Lab.until(60, "draft") { z.vm.scr is Scr.OnPhoto && z.vm.busy == null }; assertEquals(1, (z.vm.scr as Scr.OnPhoto).p.now.patches.size) }
    @Test fun i_stopButton() { val a = Lab.open(); Lab.main { a.vm.scr = Scr.Trials }; Lab.tap("ابدأ التجربة"); Lab.find("إيقاف"); Lab.shot("c_busy"); Lab.tap("إيقاف"); Lab.until(30, "stopped") { a.vm.busy == null }; Lab.find("ابدأ التجربة") }
}
