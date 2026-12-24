package ly.emad.marsam

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File

/** The picture engine: nothing outside the changed place moves, whatever the file's direction, colours or size. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING) @RunWith(AndroidJUnit4::class)
class EngineTest {
    private val c = Lab.c
    private fun red(at: Rect): Patch { val b = Pic.blank(at.width(), at.height()); b.eraseColor(Color.rgb(220, 20, 30)); val m = Pic.blank(at.width(), at.height()); Canvas(m).drawRect(8f, 8f, at.width() - 8f, at.height() - 8f, Paint().apply { color = -1 }); return Patch.of(at, b, m, "test") }

    /** All eight ways a camera can store a picture: what is read, what is changed and what is left alone. */
    @Test fun a_everyDirection() { val im = Lab.scene(1211, 907); Lab.ball(im, 300f, 250f, 90f); Lab.ball(im, 900f, 600f, 60f, Color.BLUE)
        for (o in 1..8) { val f = Lab.jpeg(im, "turn$o.jpg", 95); ExifInterface(f).apply { setAttribute(ExifInterface.TAG_ORIENTATION, "$o"); setAttribute(ExifInterface.TAG_MODEL, "Lab"); setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:12:24 10:00:00"); saveAttributes() }
            val s = Source.open(f, "t"); val up = android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(f)) { d, _, _ -> d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE }; assertEquals(up.width, s.w); assertEquals(up.height, s.h)
            val r = Rect(s.w / 5 + 3, s.h / 4 + 5, s.w / 5 + 260, s.h / 4 + 190); val a = s.region(r); assertEquals(r.width(), a.width); val (d, _) = Lab.diff(a, Bitmap.createBitmap(up, r.left, r.top, r.width(), r.height())); assertTrue("read $o: $d", d < 1.2)
            val p = Lab.photo(f); val at = Rect(s.w / 2 - 70, s.h / 3 - 50, s.w / 2 + 71, s.h / 3 + 60); p.push(Step(listOf(red(at)))); val v = p.save(Lab.out, false); val q = Source.open(v.file, "q"); assertEquals(s.w, q.w); assertEquals(s.h, q.h); val mid = q.region(Rect(at.centerX() - 5, at.centerY() - 5, at.centerX() + 5, at.centerY() + 5)).getPixel(5, 5); assertTrue("place $o ${Integer.toHexString(mid)}", Color.red(mid) > 200 && Color.green(mid) < 50)
            val whole = Rect(0, 0, s.w, s.h); val far = Rect(at).apply { inset(-24, -24) }; val (_, most) = Lab.diff(s.region(whole), q.region(whole)) { x, y -> !far.contains(x, y) }; assertEquals("outside $o", 0, most); val e = ExifInterface(v.file); assertEquals("$o", e.getAttribute(ExifInterface.TAG_ORIENTATION)); assertEquals("Lab", e.getAttribute(ExifInterface.TAG_MODEL)); Lab.log("turn", "o", o, "read", Lab.f(d), "outside_max", most, "kept", Lab.f(100.0 * (v.blocks - v.touched) / v.blocks, 2)) } }

    @Test fun b_twelveMegapixels() { val g = Trial.exact(c); Lab.log("exact12", "kept", Lab.f(g[0], 3), "changed_far", g[1], "ms", g[2]); assertTrue(g[0] > 98.0); assertEquals(0.0, g[1], 0.0) }

    /** Wide colours stay wide, in every way of saving. */
    @Test fun c_wideColours() { val p3 = ColorSpace.get(ColorSpace.Named.DISPLAY_P3); val b = Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888, true, p3); val cv = Canvas(b); val p = Paint(); p.setColor(Color.pack(1f, 0f, 0f, 1f, p3)); cv.drawRect(0f, 0f, 800f, 1200f, p); p.setColor(Color.pack(0f, 1f, 0f, 1f, p3)); cv.drawRect(800f, 0f, 1600f, 1200f, p); val f = Lab.jpeg(b, "p3.jpg", 97)
        val x = Lab.photo(f); assertEquals(p3, x.src.cs); x.push(Step(listOf(Rebuild.fill(c, x.src.w, x.src.h, Lab.disc(x.src.view.width, x.src.view.height, 300f, 500f, 80f), x.src.k) { x.full(it) })))
        for (png in listOf(false, true)) { val v = x.save(Lab.out, png); val o = BitmapFactory.Options(); val r = BitmapFactory.decodeFile(v.file.path, o)!!; assertEquals("$png", p3, r.colorSpace); val a = Lab.px(r); fun at(q: Int, w: Int) { val i = a[q]; val s = BitmapFactory.decodeFile(f.path)!!; assertTrue("$png ${Integer.toHexString(i)}", kotlin.math.abs((i and 0xffffff).let { Color.red(it) } - Color.red(s.getPixel(w % 1600, w / 1600))) < 4) }; at(1600 * 900 + 200, 1600 * 900 + 200); at(1600 * 900 + 1200, 1600 * 900 + 1200) } }

    /** The rebuilt place: how close, how long, and not one pixel outside it. */
    @Test fun d_rebuild() { val S = Trial.samples(c); val T = ArrayList<Long>(); val P = ArrayList<Double>(); val names = S.ifEmpty { listOf("") }
        for ((i, n) in names.withIndex()) { val b = if (n == "") Lab.scene(2000, 1500) else Pic.like(c.assets.open("s/$n").use { BitmapFactory.decodeStream(it) }); val w = b.width; val h = b.height; val clean = Pic.like(b); val x = w * .34f; val y = h * .66f; val r = w * .055f; Lab.ball(b, x, y, r); val f = Lab.jpeg(b, "r$i.jpg", 95); val p = Lab.photo(f); val v = p.src.view; val m = Lab.disc(v.width, v.height, x * p.src.k, y * p.src.k, r * p.src.k * 1.06f)
            val t0 = System.nanoTime(); val g = Lab.work(Lab.Server { _, _ -> error("the phone needs no server") }).rebuild(p, m, Mode.PHONE); T += (System.nanoTime() - t0) / 1_000_000; assertEquals(Mode.PHONE, g.by); val before = p.full(Rect(0, 0, w, h)); p.push(Step(listOf(g.value))); val after = p.full(Rect(0, 0, w, h)); val near = r * 1.25f + 8; val (_, most) = Lab.diff(before, after) { a, q -> kotlin.math.hypot(a - x, q - y) > near }; assertEquals("outside", 0, most)
            val hole = Lab.disc(w, h, x, y, r); val q = Trial.psnr(clean, after, hole); P += q; val redLeft = Lab.px(after).withIndex().count { (j, c) -> kotlin.math.hypot(j % w - x, (j / w) - y) < near && Color.red(c) > 170 && Color.green(c) < 70 && Color.blue(c) < 80 }; val cut = Rect((x - 3 * r).toInt().coerceAtLeast(0), (y - 3 * r).toInt().coerceAtLeast(0), (x + 3 * r).toInt().coerceAtMost(w), (y + 3 * r).toInt().coerceAtMost(h)); val o = Pic.blank(cut.width() * 3, cut.height()); Canvas(o).apply { drawBitmap(b, cut, Rect(0, 0, cut.width(), cut.height()), null); drawBitmap(after, cut, Rect(cut.width(), 0, cut.width() * 2, cut.height()), null); drawBitmap(clean, cut, Rect(cut.width() * 2, 0, cut.width() * 3, cut.height()), null) }; Lab.save(o, "rebuild_$i")
            Lab.log("rebuild", "pic", n, "size", "${w}x$h", "psnr", Lab.f(q, 2), "ms", T.last(), "red_left", redLeft, "outside_max", most); assertTrue("the ball is still there: $redLeft", redLeft < 30) }
        Lab.log("rebuild_all", "psnr", Lab.f(P.average(), 2), "ms", T.sorted()[T.size / 2]) }

    /** Light and colour: a few numbers, the same on the screen and in the file, and undone without a trace. */
    @Test fun e_lightAndUndo() { val f = Lab.jpeg(Lab.scene(1600, 1200), "l.jpg"); val p = Lab.photo(f); val o = p.shown(); p.push(Step(look = Look(.3f, .2f, -.2f, .3f))); val a = p.shown(); assertTrue(Lab.diff(o, a).first > 5); val s = p.save(Lab.out, false); val b = Source.open(s.file, "x").view; val d = Lab.diff(a, b).first; Lab.log("light", "screen_to_file", Lab.f(d)); assertTrue("$d", d < 3.0); p.undo(); assertEquals(0, Lab.diff(o, p.shown()).second); p.redo(); assertEquals(0, Lab.diff(a, p.shown()).second); p.undo(); p.push(Step(crop = Rect(100, 50, 900, 650))); assertFalse(p.canRedo); val z = p.save(Lab.out, true); assertEquals(800, z.w); assertEquals(600, z.h); val n = p.save(Lab.out, false); assertEquals(800, Source.open(n.file, "n").w) }

    /** Files of the largest sizes the phone makes: a small part is read and changed without opening the whole picture. */
    @Test fun f_twoHundredMegapixels() { for ((n, W, H) in listOf(Triple("big50.jpg", 8160, 6120), Triple("big200.jpg", 16320, 12240))) { val f = File(Lab.IN + n); val m = Trial.Meter(c); val t0 = System.nanoTime(); val s = Source.open(Lab.file(n), n); assertEquals(W, s.w); assertEquals(H, s.h); val v = s.view; val t1 = System.nanoTime(); val z = W / 16320f; val at = Rect((8000 * z).toInt() + 40, (6000 * z).toInt() + 40, (8000 * z).toInt() + 40 + (180 * z).toInt(), (6000 * z).toInt() + 40 + (180 * z).toInt()); val y = s.region(at).getPixel(at.width() / 2, at.height() / 2); assertTrue(Integer.toHexString(y), Color.red(y) > 235 && Color.blue(y) < 60)
            val p = Photo(s, Kind(false, "", emptyList(), null)); val cx = 8130 * z; val cy = 6130 * z; val g = Rebuild.fill(c, W, H, Lab.disc(v.width, v.height, cx * s.k, cy * s.k, 145 * z * s.k + 3), s.k) { p.full(it) }; p.push(Step(listOf(g))); val t2 = System.nanoTime(); val o = p.save(Lab.out, false); val t3 = System.nanoTime(); m.end(); val q = Source.open(o.file, "q"); val w = q.region(at).getPixel(at.width() / 2, at.height() / 2); assertTrue("still yellow ${Integer.toHexString(w)}", Color.blue(w) > 60)
            val far = Rect(0, 0, 900, 700); assertEquals(0, Lab.diff(s.region(far), q.region(far)).second); assertEquals(W, q.w); assertEquals("Test camera", ExifInterface(o.file).getAttribute(ExifInterface.TAG_MODEL)); Lab.log("big", "file", n, "open_ms", (t1 - t0) / 1_000_000, "change_ms", (t2 - t1) / 1_000_000, "save_ms", (t3 - t2) / 1_000_000, "peak_mb", m.peak, "kept", Lab.f(100.0 * (o.blocks - o.touched) / o.blocks, 4), "mb", f.length() / 1_000_000); o.file.delete() } }

    /** Things in photos: found where a public benchmark says that there is something. */
    @Test fun g_things() { val J = Lab.json("photos/things.json"); var hit = 0; var all = 0; val T = ArrayList<Long>(); val en = listOf("person", "car", "dog", "cat", "chair", "bicycle", "boat", "bird", "horse", "bottle"); val ar = listOf("شخص", "سيارة", "كلب", "قطة", "كرسي", "دراجة", "قارب", "طائر", "حصان", "قارورة")
        for (n in Lab.list("photos").take(60)) { val b = Lab.pic(n); val want = J.getJSONArray(n.substringAfter('/').removeSuffix(".jpg")).let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }.filter { it in en }; val t0 = System.nanoTime(); val got = Things.find(c, b).map { it.name }.toSet(); T += (System.nanoTime() - t0) / 1_000_000; for (w in want) { all++; if (ar[en.indexOf(w)] in got) hit++ } }
        val b = Lab.pic(Lab.list("photos")[0]); val t0 = System.nanoTime(); Things.look(c, b); val t1 = System.nanoTime(); Lab.log("things", "kinds_found", "$hit/$all", "ms", T.sorted()[T.size / 2], "outline_ms", (t1 - t0) / 1_000_000); assertTrue("$hit of $all", hit > all * .55) }
    @Test fun h_outline() { val b = Lab.scene(1200, 900); Lab.ball(b, 640f, 480f, 150f); val s = Things.look(c, b); val m = Things.outline(c, s, listOf(android.graphics.PointF(650f, 470f) to 1)); var i = 0; var u = 0; val p = Lab.px(m); for (k in p.indices) { val a = p[k] ushr 24 > 60; val t = kotlin.math.hypot(k % 1200 - 640f, k / 1200 - 480f) < 150; if (a && t) i++; if (a || t) u++ }; Lab.log("outline", "iou", Lab.f(i / u.toDouble())); assertTrue("${i / u.toDouble()}", i > u * .9) }
    /** Real things in real photos, from one tap to the empty place. For looking at: there is no picture of what stood behind them. */
    @Test fun k_realThings() { for ((n, at) in listOf("1_sand.jpg" to (.60f to .70f), "2_pagoda.jpg" to (.713f to .6f), "3_lantern.jpg" to (.68f to .34f))) { val f = File(Lab.out, n).also { o -> c.assets.open("s/$n").use { i -> o.outputStream().use { i.copyTo(it) } } }; val s = Source.open(f, n); val k = Gate.look(c, s.view); val p = Photo(s, Kind(false, "", emptyList(), null)); val e = Things.look(c, s.view); val u = Things.outlines(c, e, listOf(android.graphics.PointF(at.first * s.view.width, at.second * s.view.height) to 1)); val m = u.mask(if (n.startsWith("1")) u.at else u.low.size - 1); val t0 = System.nanoTime(); val g = Lab.work(Lab.Server { _, _ -> error("") }).rebuild(p, m, Mode.PHONE).value; val t = (System.nanoTime() - t0) / 1_000_000; val a = p.shown(); p.push(Step(listOf(g))); val b = p.shown(); val r = Pic.like(a); Canvas(r).drawBitmap(m, 0f, 0f, Paint().apply { colorFilter = android.graphics.PorterDuffColorFilter(0x90FF4D6D.toInt(), android.graphics.PorterDuff.Mode.SRC_IN) }); for ((x, q) in listOf("before" to a, "mask" to r, "after" to b)) File(Lab.shots, "real_${n.removeSuffix(".jpg")}_$x.jpg").outputStream().use { q.compress(Bitmap.CompressFormat.JPEG, 88, it) }; Lab.log("real", "pic", n, "page", k.page, "choices", u.low.size, "share", Lab.f(Mask.share(m).toDouble()), "ms", t) } }
}
