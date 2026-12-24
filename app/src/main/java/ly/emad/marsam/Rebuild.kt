package ly.emad.marsam

import ai.onnxruntime.OnnxTensor
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import ly.emad.marsam.Models.array
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A changed part of a picture at full size: see-through everywhere except the changed pixels. Everything else in the picture is untouched. */
class Patch(val at: Rect, val cut: Bitmap, val by: String, val what: String = "إزالة") {
    companion object { fun of(at: Rect, pic: Bitmap, mask: Bitmap, by: String, what: String = "إزالة"): Patch { val w = pic.width; val h = pic.height; val a = IntArray(w); val m = IntArray(w); val o = Pic.blank(w, h); o.setColorSpace(pic.colorSpace ?: android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB))
        for (y in 0 until h) { pic.getPixels(a, 0, w, 0, y, w, 1); mask.getPixels(m, 0, w, 0, y, w, 1); for (x in 0 until w) a[x] = if (m[x] ushr 24 > 0) a[x] or (255 shl 24) else 0; o.setPixels(a, 0, w, 0, y, w, 1) }; return Patch(Rect(at), o, by, what) } }
}

/**
 * Rebuilds what was behind a removed thing. MI-GAN guesses the shape of the place at 512 pixels;
 * then the C++ engine lays the photo's own full-size texture over that guess, so the filled part is as sharp as its surroundings.
 */
object Rebuild {
    private const val N = 512; private const val LOOKS = 3; private const val WORK = 6_000_000f
    /** The square of surroundings the engine looks at. */
    fun around(b: Rect, w: Int, h: Int, k: Float = 1.9f): Rect { val s = max(N, (max(b.width(), b.height()) * k).toInt()); val W = min(w, s); val H = min(h, s); val l = (b.centerX() - W / 2).coerceIn(0, w - W); val t = (b.centerY() - H / 2).coerceIn(0, h - H); return Rect(l, t, l + W, t + H) }
    /** A mask drawn on the small view, cut and enlarged for a full-size part. */
    fun part(mask: Bitmap, r: Rect, k: Float, w: Int, h: Int): Bitmap { val o = Pic.blank(w, h); Canvas(o).drawBitmap(mask, Rect((r.left * k).toInt(), (r.top * k).toInt(), max((r.left * k).toInt() + 1, (r.right * k).roundToInt()), max((r.top * k).toInt() + 1, (r.bottom * k).roundToInt())), RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG)); val p = IntArray(w * h); o.getPixels(p, 0, w, 0, 0, w, h); for (i in p.indices) p[i] = if (p[i] ushr 24 > 127) -1 else 0; o.setPixels(p, 0, w, 0, 0, w, h); return o }

    /** [full] gives full-size pixels of a part (earlier edits included); [mask] is at the view's size, [k] = view / full. */
    fun fill(c: Context, W: Int, H: Int, mask: Bitmap, k: Float, full: (Rect) -> Bitmap): Patch {
        val b = Mask.bounds(mask) ?: throw Say("حدّد العنصر أولًا"); val B = Rect((b.left / k).toInt(), (b.top / k).toInt(), min(W, (b.right / k).roundToInt()), min(H, (b.bottom / k).roundToInt())); val r = around(B, W, H)
        val f = min(1f, sqrt(WORK / (r.width().toFloat() * r.height()))); val w = max(1, (r.width() * f).roundToInt()); val h = max(1, (r.height() * f).roundToInt())
        val whole = full(r); val im = if (f < 1f) Pic.like(Pic.shrink(whole, w, h)) else whole; val m = part(mask, r, k, w, h)
        val guess = guess(c, im, m); Core.refine(im, guess, m, max(1f, max(w, h) / N.toFloat()), Models.threads, max(1, w / 400))
        if (f >= 1f) return Patch.of(r, im, m, "الهاتف")
        val big = Bitmap.createScaledBitmap(im, r.width(), r.height(), true); return Patch.of(r, big, part(mask, r, k, r.width(), r.height()), "الهاتف")
    }
    fun guess(c: Context, im: Bitmap, m: Bitmap): Bitmap {
        val n = N * N; val p = IntArray(n); Pic.shrink(im, N, N).getPixels(p, 0, N, 0, 0, N, N); val q = IntArray(n); Pic.shrink(m, N, N).getPixels(q, 0, N, 0, 0, N, N); val f = FloatArray(4 * n)
        for (i in 0 until n) { val hole = if (q[i] ushr 24 > 8) 1f else 0f; f[i] = .5f - hole; f[n + i] = ((p[i] shr 16 and 255) / 127.5f - 1) * (1 - hole); f[2 * n + i] = ((p[i] shr 8 and 255) / 127.5f - 1) * (1 - hole); f[3 * n + i] = ((p[i] and 255) / 127.5f - 1) * (1 - hole) }
        // the net now and then paints a small thing that was never there. It looks three times, once mirrored and once upside down, and the middle value is kept
        val g = FloatArray(4 * n); fun at(i: Int, look: Int) = when (look) { 0 -> i; 1 -> i - i % N + (N - 1 - i % N); else -> (N - 1 - i / N) * N + i % N }
        val o = Models.use(c, Models.Net.FILL) { s -> val seen = Array(LOOKS) { look -> for (ch in 0 until 4) for (i in 0 until n) g[ch * n + at(i, look)] = f[ch * n + i]
            Models.floats(g, 1, 4, N.toLong(), N.toLong()).use { t -> s.run(mapOf(s.inputNames.first() to t)).use { (it[0] as OnnxTensor).array() } } }
            FloatArray(3 * n) { val ch = it / n * n; val i = it % n; val a = seen[0][it]; val b = seen[1][ch + at(i, 1)]; val d = seen[2][ch + at(i, 2)]; max(min(a, b), min(max(a, b), d)) } }
        fun v(i: Int) = ((o[i] + 1) * 127.5f).roundToInt().coerceIn(0, 255)
        return Bitmap.createScaledBitmap(Bitmap.createBitmap(IntArray(n) { 255 shl 24 or (v(it) shl 16) or (v(n + it) shl 8) or v(2 * n + it) }, N, N, Bitmap.Config.ARGB_8888), im.width, im.height, true).let { if (it.config == Bitmap.Config.ARGB_8888 && it.isMutable) it else Pic.like(it) }
    }
}
