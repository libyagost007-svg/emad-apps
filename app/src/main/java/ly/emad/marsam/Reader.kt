package ly.emad.marsam

import ai.onnxruntime.OnnxTensor
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import ly.emad.marsam.Models.array
import org.json.JSONArray
import java.nio.LongBuffer
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** A written line: four corners in the picture's pixels, what it says, how sure the reader is, and how strongly it stands out from its ground. */
class Line(val q: FloatArray, val text: String, val sure: Float, val contrast: Float) {
    val box get() = RectF(min(q[0], q[6]), min(q[1], q[3]), max(q[2], q[4]), max(q[5], q[7]))
    val height get() = (hypot(q[6] - q[0], q[7] - q[1]) + hypot(q[4] - q[2], q[5] - q[3])) / 2
}

/** Arabic and Latin text, read inside the phone: PP-OCRv5 finds the lines, Waraqa reads them. What it returns is only text; nothing in the app acts on it. */
object Reader {
    class Zone(val q: FloatArray, val score: Float) { val w get() = hypot(q[2] - q[0], q[3] - q[1]); val h get() = hypot(q[6] - q[0], q[7] - q[1]); val area get() = w * h
        val box get() = RectF(min(min(q[0], q[2]), min(q[4], q[6])), min(min(q[1], q[3]), min(q[5], q[7])), max(max(q[0], q[2]), max(q[4], q[6])), max(max(q[1], q[3]), max(q[5], q[7]))) }

    fun zones(c: Context, im: Bitmap, longest: Int = 1280, sure: Float = .55f): List<Zone> {
        val r = min(1f, longest.toFloat() / max(im.width, im.height)); val w = max(32, (im.width * r / 32).roundToInt() * 32); val h = max(32, (im.height * r / 32).roundToInt() * 32)
        val p = IntArray(w * h); Pic.shrink(im, w, h).getPixels(p, 0, w, 0, 0, w, h); val n = w * h; val f = FloatArray(3 * n)
        // the network was trained on blue-green-red order
        for (i in 0 until n) { f[i] = ((p[i] and 255) / 255f - .485f) / .229f; f[n + i] = ((p[i] shr 8 and 255) / 255f - .456f) / .224f; f[2 * n + i] = ((p[i] shr 16 and 255) / 255f - .406f) / .225f }
        val o = Models.use(c, Models.Net.LINES) { s -> Models.floats(f, 1, 3, h.toLong(), w.toLong()).use { t -> s.run(mapOf(s.inputNames.first() to t)).use { (it[0] as OnnxTensor).array() } } }
        return blobs(o, w, h, im.width / w.toFloat(), im.height / h.toFloat(), sure)
    }
    /** Connected bright patches of the map, each turned into a tilted box. */
    fun blobs(o: FloatArray, w: Int, h: Int, kx: Float, ky: Float, sure: Float): List<Zone> {
        val seen = BooleanArray(o.size); val q = IntArray(o.size); val out = ArrayList<Zone>()
        for (s0 in o.indices) { if (seen[s0] || o[s0] <= .3f) continue; var a = 0; var e = 0; q[e++] = s0; seen[s0] = true; var sum = 0f; var sx = 0.0; var sy = 0.0; var xx = 0.0; var yy = 0.0; var xy = 0.0
            while (a < e) { val i = q[a++]; val x = i % w; val y = i / w; sum += o[i]; sx += x; sy += y; xx += x.toDouble() * x; yy += y.toDouble() * y; xy += x.toDouble() * y
                for (dy in -1..1) for (dx in -1..1) { val X = x + dx; val Y = y + dy; if (X < 0 || Y < 0 || X >= w || Y >= h) continue; val j = Y * w + X; if (!seen[j] && o[j] > .3f) { seen[j] = true; q[e++] = j } } }
            if (e < 12 || sum / e < sure) continue
            val mx = sx / e; val my = sy / e; val cxx = xx / e - mx * mx; val cyy = yy / e - my * my; val cxy = xy / e - mx * my; var an = .5 * atan2(2 * cxy, cxx - cyy)
            val spread = sqrt((cxx - cyy) * (cxx - cyy) + 4 * cxy * cxy); if (spread < .55 * (cxx + cyy)) an = 0.0
            val ca = cos(an); val sa = sin(an); var u0 = 1e9; var u1 = -1e9; var v0 = 1e9; var v1 = -1e9
            for (k in 0 until e) { val x = q[k] % w - mx; val y = q[k] / w - my; val u = x * ca + y * sa; val v = -x * sa + y * ca; if (u < u0) u0 = u; if (u > u1) u1 = u; if (v < v0) v0 = v; if (v > v1) v1 = v }
            val L = u1 - u0 + 1; val T = v1 - v0 + 1; val d = L * T * 1.6 / (2 * (L + T)); u0 -= d; u1 += d + 1; v0 -= d; v1 += d + 1
            fun X(u: Double, v: Double) = ((mx + u * ca - v * sa) * kx).toFloat()
            fun Y(u: Double, v: Double) = ((my + u * sa + v * ca) * ky).toFloat()
            val z = Zone(floatArrayOf(X(u0, v0), Y(u0, v0), X(u1, v0), Y(u1, v0), X(u1, v1), Y(u1, v1), X(u0, v1), Y(u0, v1)), sum / e); if (min(z.w, z.h) >= 5) out += z }
        return out
    }

    /** The strip under a line, pulled straight. */
    fun strip(im: Bitmap, z: FloatArray, along: Float, across: Float): Bitmap {
        val w = hypot(z[2] - z[0], z[3] - z[1]); val h = hypot(z[6] - z[0], z[7] - z[1]); val ux = (z[2] - z[0]) / w; val uy = (z[3] - z[1]) / w; val vx = (z[6] - z[0]) / h; val vy = (z[7] - z[1]) / h; val a = along * h; val b = across * h
        val W = w + 2 * a; val H = h + 2 * b; val k = if (H > 128) 128f / H else 1f; val ow = max(8, (W * k).roundToInt()); val oh = max(8, (H * k).roundToInt()); val m = Matrix()
        val x0 = z[0] - ux * a - vx * b; val y0 = z[1] - uy * a - vy * b
        m.setPolyToPoly(floatArrayOf(x0, y0, x0 + ux * W, y0 + uy * W, x0 + vx * H, y0 + vy * H), 0, floatArrayOf(0f, 0f, ow.toFloat(), 0f, 0f, oh.toFloat()), 0, 3)
        // the ground beyond the picture's edge takes the line's own edge colour
        val o = Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888); val e = im.getPixel((z[0].toInt()).coerceIn(0, im.width - 1), (z[1].toInt()).coerceIn(0, im.height - 1)); o.eraseColor(e or (255 shl 24)); Canvas(o).drawBitmap(im, m, Paint(Paint.FILTER_BITMAP_FLAG)); return o
    }
    private fun percentile(hist: IntArray, n: Int, p: Float): Int { var k = (n * p).toInt(); for (i in 0..255) { k -= hist[i]; if (k < 0) return i }; return 255 }
    /** Grey, dark on light, evenly lit, 64 high: what the reader expects. Also tells how far ink and ground are apart (0..1). */
    private fun ready(b: Bitmap): Triple<FloatArray, Int, Float> {
        val W = (b.width * 64f / b.height).roundToInt().coerceIn(8, 2048); val s = Pic.shrink(b, W, 64); val p = IntArray(W * 64); s.getPixels(p, 0, W, 0, 0, W, 64); val g = IntArray(p.size) { ((p[it] shr 16 and 255) * 77 + (p[it] shr 8 and 255) * 150 + (p[it] and 255) * 29) shr 8 }
        fun ends(): Pair<Int, Int> { val h = IntArray(256); for (v in g) h[v]++; return percentile(h, g.size, .01f) to percentile(h, g.size, .99f) }
        var (lo, hi) = ends(); val gap = (hi - lo) / 255f; val mid = (lo + hi) / 2f; if (hi - lo > 12 && g.count { it > mid } < g.size / 2) { for (i in g.indices) g[i] = 255 - g[i]; val t = lo; lo = 255 - hi; hi = 255 - t }
        // uneven light: compare every column with its own neighbourhood's paper
        val cols = IntArray(W) { x -> var m = 0; for (y in 0 until 64) m = max(m, g[y * W + x]); m }; val R = 40; val paper = IntArray(W) { x -> var m = 0; for (k in max(0, x - R)..min(W - 1, x + R)) m = max(m, cols[k]); max(1, m) }
        if (paper.max() - paper.min() > 40) { for (y in 0 until 64) for (x in 0 until W) g[y * W + x] = min(255, g[y * W + x] * 255 / paper[x]); val e = ends(); lo = e.first; hi = e.second }
        if (hi - lo in 3..99) { val k = 255f / (hi - lo); for (i in g.indices) g[i] = ((g[i] - lo) * k).roundToInt().coerceIn(0, 255) }
        val P = (W + 16 + 3) / 4 * 4; val f = FloatArray(P * 64); for (y in 0 until 64) for (x in 0 until W) f[y * P + x] = 1f - g[y * W + x] / 255f
        return Triple(f, W, gap)
    }
    private var letters: List<String>? = null
    private fun alphabet(c: Context) = letters ?: Models.use(c, Models.Net.READER) { s -> JSONArray(s.metadata.customMetadata["alphabet"]!!).let { a -> List(a.length()) { a.getString(it) } } }.also { letters = it }
    fun line(c: Context, strip: Bitmap): Triple<String, Float, Float> {
        val (f, w, gap) = ready(strip); val abc = alphabet(c); val P = f.size / 64L
        return Models.use(c, Models.Net.READER) { s -> Models.floats(f, 1, 1, 64, P).use { a -> OnnxTensor.createTensor(Models.env, LongBuffer.wrap(longArrayOf(w.toLong())), longArrayOf(1)).use { b -> s.run(mapOf("image" to a, "widths" to b)).use { r ->
            val t = r[0] as OnnxTensor; val n = min((r[1] as OnnxTensor).longBuffer.get(0).toInt(), t.info.shape[1].toInt()); val K = t.info.shape[2].toInt(); val l = t.floatBuffer; val o = StringBuilder(); var prev = 0; var sum = 0f; var cnt = 0
            for (i in 0 until n) { var best = 0; var v = l.get(i * K); for (k in 1 until K) { val x = l.get(i * K + k); if (x > v) { v = x; best = k } }; if (best != 0 && best != prev) { o.append(abc[best - 1]); sum += exp(v); cnt++ }; prev = best }
            Triple(Order.logical(o.toString().trim()), if (cnt == 0) 0f else sum / cnt, gap) } } } }
    }
    /** Every line of a picture, top to bottom. [stop] is asked between lines. */
    fun read(c: Context, im: Bitmap, longest: Int = 1280, stop: () -> Boolean = { false }, step: (Int, Int) -> Unit = { _, _ -> }): List<Line> {
        val z = zones(c, im, longest).sortedBy { it.q[1] + it.q[5] }; val out = ArrayList<Line>()
        for ((i, a) in z.withIndex()) { if (stop()) break; step(i, z.size); val (t, s, g) = line(c, strip(im, a.q, .25f, .08f)); if (t.isNotBlank() && s > .3f) out += Line(a.q, t, s, g) }
        return rows(out)
    }
    /** Lines side by side are read from the right. */
    private fun rows(l: List<Line>): List<Line> { val out = ArrayList<Line>(); val left = l.sortedBy { it.box.centerY() }.toMutableList(); while (left.isNotEmpty()) { val a = left[0]; val row = left.filter { kotlin.math.abs(it.box.centerY() - a.box.centerY()) < a.height * .5f }; left.removeAll(row); out += row.sortedByDescending { it.box.centerX() } }; return out }
    fun text(l: List<Line>): String { val o = StringBuilder(); var y = -1e9f; for (a in l) { if (o.isNotEmpty()) o.append(if (kotlin.math.abs(a.box.centerY() - y) < a.height * .5f) "    " else "\n"); o.append(a.text); y = a.box.centerY() }; return o.toString() }
}
