package ly.emad.laqta

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Debug
import androidx.test.ext.junit.runners.AndroidJUnit4
import ly.emad.laqta.Kit.c
import org.junit.Assert.*
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Part 4: photos: looks, wiping, cutting out, the shop card, and what is saved. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING) @RunWith(AndroidJUnit4::class)
class PhotoTest {
    @Before fun up() { FxBook.load(c) }
    private fun img(f: String) = Media.photo(c, Kit.uri(f), 3000)
    private fun boxOf(m: Bitmap): RectF { var a = m.width; var b = m.height; var x1 = 0; var y1 = 0; for (y in 0 until m.height step 4) for (x in 0 until m.width step 4) if (Color.red(m.getPixel(x, y)) > 127) { a = min(a, x); x1 = max(x1, x); b = min(b, y); y1 = max(y1, y) }; val w = x1 - a; val h = y1 - b; return RectF(a - w * .03f, b - h * .03f, x1 + w * .03f, y1 + h * .03f) }

    @Test fun a_cutsProductsOut() { var worst = 1f; for (n in listOf("handbag", "watch", "running_shoe", "headphone")) { val im = img("$n.jpg"); val gt = img("$n.mask.png"); val t = System.nanoTime(); val m = Vision.cut(c, im, boxOf(gt)); val ms = (System.nanoTime() - t) / 1_000_000; val g = Bitmap.createScaledBitmap(gt, m.width, m.height, true); var i = 0; var u = 0
            for (y in 0 until m.height step 2) for (x in 0 until m.width step 2) { val p = Color.alpha(m.getPixel(x, y)) > 127; val q = Color.red(g.getPixel(x, y)) > 127; if (p && q) i++; if (p || q) u++ }; val v = i / u.toFloat(); worst = min(worst, v); Kit.log("cut", "img", n, "iou", v, "ms", ms); val l = Vision.lift(im, m)!!; val o = Bitmap.createBitmap(l.width, l.height, Bitmap.Config.ARGB_8888); Canvas(o).apply { drawColor(0xFF7FB0E8.toInt()); drawBitmap(l, 0f, 0f, null) }; Kit.save(Bitmap.createScaledBitmap(o, 300, 300 * o.height / o.width, true), "f_cut_$n") }
        assertTrue("worst $worst", worst > .85f) }
    @Test fun b_wipesOnlyWhatIsCovered() { val im = img("erase.png"); val mk = img("erase_mask.png"); val m = Bitmap.createBitmap(im.width, im.height, Bitmap.Config.ARGB_8888); for (y in 0 until im.height) for (x in 0 until im.width) if (Color.red(mk.getPixel(x * mk.width / im.width, y * mk.height / im.height)) > 127) m.setPixel(x, y, -1)
        val h0 = Debug.getNativeHeapAllocatedSize(); val t = System.nanoTime(); val o = Vision.erase(c, im, m); Kit.log("erase", "ms", (System.nanoTime() - t) / 1_000_000, "heapMB", (Debug.getNativeHeapAllocatedSize() - h0) shr 20); Kit.save(im, "f_erase_before"); Kit.save(o, "f_erase_after"); assertEquals(im.width, o.width); assertNotSame(im, o)
        var far = 0; var touched = 0; for (y in 0 until im.height step 3) for (x in 0 until im.width step 3) { val same = im.getPixel(x, y) == o.getPixel(x, y); if (Color.alpha(m.getPixel(x, y)) > 127) { if (!same) touched++ } else if (!same) { var close = false; for (d in intArrayOf(-12, 0, 12)) for (e in intArrayOf(-12, 0, 12)) if (Color.alpha(m.getPixel((x + d).coerceIn(0, im.width - 1), (y + e).coerceIn(0, im.height - 1))) > 127) close = true; if (!close) far++ } }
        assertTrue("$touched", touched > 100); assertEquals("pixels away from the mask changed", 0, far) }
    @Test fun c_wipesOnABigPhoto() { val im = img("photo12k.jpg"); assertTrue(max(im.width, im.height) <= 3000); val m = Bitmap.createBitmap(im.width, im.height, Bitmap.Config.ARGB_8888); Canvas(m).drawCircle(1500f, 900f, 260f, Paint().apply { color = -1 }); val o = Vision.erase(c, im, m); assertNotEquals(im.getPixel(1500, 900) and 0xFFFFFF, 0); Kit.save(Bitmap.createScaledBitmap(o, 600, 600 * o.height / o.width, true), "f_erase_big") }
    @Test fun d_looksOnPhotos() { val im = Bitmap.createScaledBitmap(img("handbag.jpg"), 300, 300, true); val tiles = ArrayList<Bitmap>(); GlPic().use { g -> val plain = g.draw(im, 300, 300, Shot(0f)); var d = 0L; for (y in 0 until 300 step 7) for (x in 0 until 300 step 7) d += abs(Color.green(plain.getPixel(x, y)) - Color.green(im.getPixel(x, y))); assertTrue("the plain copy differs by ${d / 1849.0}", d / 1849.0 < 3); tiles += plain
            for (f in FxBook.of("filter")) tiles += g.draw(im, 300, 300, Shot(1f, filter = f.id, filterK = 1f)); tiles += g.draw(im, 300, 300, Shot(0f, adjust = Adjust(.6f))); val dark = g.draw(im, 300, 300, Shot(0f, adjust = Adjust(-.6f))); tiles += dark; tiles += g.draw(im, 300, 300, Shot(0f, adjust = Adjust(contrast = .7f))); tiles += g.draw(im, 300, 300, Shot(0f, adjust = Adjust(color = -1f))); tiles += g.draw(im, 300, 300, Shot(0f, adjust = Adjust(warm = 1f)))
            tiles += g.draw(Bitmap.createScaledBitmap(im, 300, 170, true), 300, 300, Shot(0f, crop = false))
            fun mean(b: Bitmap): Double { var s = 0L; for (y in 0 until 300 step 9) for (x in 0 until 300 step 9) s += Color.green(b.getPixel(x, y)); return s / 1156.0 }; assertTrue(mean(tiles[11]) > mean(plain) + 8); assertTrue(mean(dark) < mean(plain) - 8); val q = g.draw(im, 300, 300, Shot(0f, turn = 90)); var e = 0L; for (i in 5 until 295 step 7) for (j in 5 until 295 step 7) e += abs(Color.green(q.getPixel(299 - j, i)) - Color.green(plain.getPixel(i, j))); assertTrue("turn ${e / 1764.0}", e / 1764.0 < 6); Kit.log("gl", "max", g.maxSize()) }
        val o = Bitmap.createBitmap(6 * 150, 3 * 150, Bitmap.Config.ARGB_8888); val cv = Canvas(o); tiles.forEachIndexed { i, b -> cv.drawBitmap(Bitmap.createScaledBitmap(b, 150, 150, true), i % 6 * 150f, i / 6 * 150f, null) }; Kit.save(o, "f_looks") }
    @Test fun e_cardsAllShapes() { val im = img("handbag.jpg"); val l = Vision.lift(im, Vision.cut(c, im, boxOf(img("handbag.mask.png"))))!!; for (s in 0..2) for (k in 0..3) { val b = ShopCard.draw(c, l, k, s, "حقيبة يد جلدية جديدة", "120", "متجر الواحة"); assertEquals(ShopCard.SIZES[s].second, b.width to b.height); if (s == 1 || k == 0) Kit.save(Bitmap.createScaledBitmap(b, b.width / 3, b.height / 3, true), "f_card_${s}_$k") }
        val b = ShopCard.draw(c, l, 1, 1, "اسم طويل جدًا لبضاعة وصلت اليوم من المعرض", "1,250.500 دينار ليبي", "متجر الأناقة للحقائب والأحذية"); Kit.save(Bitmap.createScaledBitmap(b, 360, 640, true), "f_card_long"); ShopCard.draw(c, l, 0, 0, "", "", "") }
    @Test fun f_savesANewFile() { val src = File(Kit.IN + "photo.jpg"); val was = src.length() to src.lastModified(); val u = Media.savePhoto(c, img("photo.jpg"), false); val b = c.contentResolver.openInputStream(u)!!.use { BitmapFactory.decodeStream(it) }; assertTrue(b.width > 100); assertEquals(was, src.length() to src.lastModified())
        c.contentResolver.query(u, arrayOf("relative_path", "is_pending"), null, null, null)!!.use { it.moveToFirst(); assertTrue(it.getString(0).contains("لقطة")); assertEquals(0, it.getInt(1)) }; val png = Media.savePhoto(c, Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888), true); assertEquals(0, c.contentResolver.openInputStream(png)!!.use { BitmapFactory.decodeStream(it) }.getPixel(5, 5) ushr 24) }
    @Test fun g_photosTheRightWayUp() { val b = img("turned.jpg"); assertTrue("${b.width}x${b.height}", b.height > b.width); Kit.near(0xFFE02020.toInt(), b, .5f, .1f); Kit.near(0xFF20C040.toInt(), b, .5f, .9f) }
    @Test fun h_nothingToCut() { val b = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(-1) }; val m = Vision.cut(c, b, RectF(100f, 100f, 500f, 500f)); Kit.log("empty", "covered", Vision.covered(m)); assertNull(Vision.lift(b, Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888))) }
    @Test fun i_badPictures() { for (f in listOf("broken.jpg", "music.mp3", "empty.jpg")) try { img(f); fail(f) } catch (e: Media.Bad) { assertTrue(e.say.isNotEmpty()) } }
    @Test fun j_memoryIsGivenBack() { val im = img("handbag.jpg"); val b = boxOf(img("handbag.mask.png")); Vision.cut(c, im, b); Runtime.getRuntime().gc(); val h = Debug.getNativeHeapAllocatedSize(); repeat(4) { Vision.cut(c, im, b) }; val m = Bitmap.createBitmap(im.width, im.height, Bitmap.Config.ARGB_8888); Canvas(m).drawCircle(200f, 200f, 60f, Paint().apply { color = -1 }); repeat(2) { Vision.erase(c, im, m) }; Runtime.getRuntime().gc(); Thread.sleep(800); val g = (Debug.getNativeHeapAllocatedSize() - h) shr 20; Kit.log("held", "MB", g); assertTrue("$g MB still held", g < 160) }
}
