package ly.emad.marsam

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Words for the person; every other exception is a bug. */
class Say(val s: String) : Exception(s)

object Pic {
    /** Halves until close, then the last step smoothly: no shimmer, no lost thin strokes. */
    fun shrink(b: Bitmap, w: Int, h: Int): Bitmap { var s = b; while (s.width >= w * 2 && s.height >= h * 2) s = Bitmap.createScaledBitmap(s, max(w, s.width / 2), max(h, s.height / 2), true); return if (s.width == w && s.height == h) s else Bitmap.createScaledBitmap(s, w, h, true) }
    fun fit(b: Bitmap, longest: Int): Bitmap { val k = longest.toFloat() / max(b.width, b.height); return if (k >= 1f) b else shrink(b, max(1, (b.width * k).roundToInt()), max(1, (b.height * k).roundToInt())) }
    fun blank(w: Int, h: Int): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    fun like(b: Bitmap): Bitmap = b.copy(Bitmap.Config.ARGB_8888, true)
}

/**
 * An opened picture, always spoken of the right way up. The file itself is never changed.
 * JPEG: only the asked-for part is decoded at full size, straight from the file, with its raw colour values.
 * Others (PNG, WebP, HEIC): decoded whole, once.
 */
class Source private constructor(val file: File, val name: String, val w: Int, val h: Int, private val turn: Int, val jpeg: IntArray?, private var whole: Bitmap?, val cs: ColorSpace) {
    val view: Bitmap by lazy { val b = whole?.let { Pic.fit(it, VIEW) } ?: ready ?: decode(file, VIEW); ready = null; if (b === whole || !b.isMutable || b.config != Bitmap.Config.ARGB_8888) Pic.like(b) else b }
    val k get() = view.width.toFloat() / w
    val mp get() = w.toLong() * h / 1e6f
    /** upright -> as stored in the file */
    fun stored(r: Rect): Rect { val W = jpeg!![0]; val H = jpeg[1]; return when (turn) { 2 -> Rect(W - r.right, r.top, W - r.left, r.bottom); 3 -> Rect(W - r.right, H - r.bottom, W - r.left, H - r.top); 4 -> Rect(r.left, H - r.bottom, r.right, H - r.top); 5 -> Rect(r.top, r.left, r.bottom, r.right); 6 -> Rect(r.top, H - r.right, r.bottom, H - r.left); 7 -> Rect(W - r.bottom, H - r.right, W - r.top, H - r.left); 8 -> Rect(W - r.bottom, r.left, W - r.top, r.right); else -> Rect(r) } }
    private fun upright(): Matrix = Matrix().apply { when (turn) { 2 -> setScale(-1f, 1f); 3 -> setRotate(180f); 4 -> setScale(1f, -1f); 5 -> { setRotate(90f); postScale(-1f, 1f) }; 6 -> setRotate(90f); 7 -> { setRotate(-90f); postScale(-1f, 1f) }; 8 -> setRotate(-90f) } }
    fun lay(b: Bitmap): Bitmap { if (turn <= 1) return b; val i = Matrix(); upright().invert(i); return Bitmap.createBitmap(b, 0, 0, b.width, b.height, i, false) }
    /** Full-size pixels of a part, upright. */
    fun region(r: Rect): Bitmap {
        whole?.let { val o = Bitmap.createBitmap(it, r.left, r.top, r.width(), r.height()); return if (o === it || !o.isMutable) Pic.like(o) else o }
        val s = stored(r); val b = Pic.blank(s.width(), s.height()); Core.jpegRegion(file.path, s.left, s.top, b); val u = if (turn <= 1) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, upright(), false)
        return (if (u.isMutable) u else Pic.like(u)).also { it.setColorSpace(cs) }
    }
    /** The whole picture, upright, no longer than [n]. */
    fun sized(n: Int): Bitmap = whole?.let { val f = Pic.fit(it, n); if (f === it) Pic.like(f) else f } ?: decode(file, n)
    fun close() { whole = null }
    companion object {
        const val VIEW = 2048
        private fun decode(f: File, longest: Int): Bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(f)) { d, i, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; d.isMutableRequired = true; val s = max(i.size.width, i.size.height); if (longest in 1 until s) { val k = longest.toFloat() / s; d.setTargetSize(max(1, (i.size.width * k).roundToInt()), max(1, (i.size.height * k).roundToInt())) } }
            .let { if (it.config != Bitmap.Config.ARGB_8888) it.copy(Bitmap.Config.ARGB_8888, true) else it }
        fun open(f: File, name: String): Source = try {
            val j = Core.jpegInfo(f.path)
            if (j != null && j[3] != 4) { val b = decode(f, VIEW); val flip = j[2] >= 5; Source(f, name, if (flip) j[1] else j[0], if (flip) j[0] else j[1], j[2], j, null, b.colorSpace ?: ColorSpace.get(ColorSpace.Named.SRGB)).also { s -> s.primed(b) } }
            else { var W = 0; var H = 0; runCatching { android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true; android.graphics.BitmapFactory.decodeFile(f.path, this); W = outWidth; H = outHeight } }; if (W.toLong() * H > 60_000_000L) throw Say("الصورة أكبر من أن تُفتح بهذه الصيغة. حوّلها إلى JPEG ثم افتحها")
                val b = decode(f, 0); Source(f, name, b.width, b.height, 1, null, b, b.colorSpace ?: ColorSpace.get(ColorSpace.Named.SRGB)) }
        } catch (e: Say) { throw e } catch (e: OutOfMemoryError) { throw Say("الصورة أكبر من ذاكرة الهاتف المتاحة") } catch (e: Exception) { throw Say("تعذّر فتح الصورة، قد يكون الملف تالفًا أو بصيغة غير مدعومة") }
    }
    private var ready: Bitmap? = null
    private fun primed(b: Bitmap) { ready = b }
}
