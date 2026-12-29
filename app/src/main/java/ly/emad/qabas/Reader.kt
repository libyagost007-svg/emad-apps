package ly.emad.qabas

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import org.json.JSONArray
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Reads a line of the frozen picture inside the phone. PP-OCRv5 finds the lines, Waraqa reads Arabic, and every number is read again by a second reader, several times. What comes back is only text. */
object Reader {
    private enum class Net(val file: String) { LINES("lines"), ARABIC("reader"), LATIN("latin"), PEN("pen") }
    private val env by lazy { OrtEnvironment.getEnvironment() }
    private val open = HashMap<Net, OrtSession>()
    private var arabic: List<String>? = null
    private var latin: List<String>? = null

    @Synchronized private fun <T> use(c: Context, n: Net, f: (OrtSession) -> T): T = f(open.getOrPut(n) { val b = c.assets.open("m/${n.file}.onnx").use { it.readBytes() }
        OrtSession.SessionOptions().use { o -> o.setIntraOpNumThreads(min(4, max(2, Runtime.getRuntime().availableProcessors() / 2))); o.setCPUArenaAllocator(false); o.setMemoryPatternOptimization(false); env.createSession(b, o) } })
    @Synchronized fun close() { open.values.forEach { it.close() }; open.clear() }
    /** Opens the readers ahead of the first selection. */
    fun warm(c: Context) { for (n in Net.entries) if (n != Net.PEN) use(c, n) { } }

    /** The networks take a plain picture in memory. */
    fun soft(b: Bitmap): Bitmap = if (b.config == Bitmap.Config.ARGB_8888) b else b.copy(Bitmap.Config.ARGB_8888, false)
    private fun shrink(b: Bitmap, w: Int, h: Int): Bitmap { var s = b; while (s.width >= w * 2 && s.height >= h * 2) s = Bitmap.createScaledBitmap(s, s.width / 2, s.height / 2, true); return if (s.width == w && s.height == h) s else Bitmap.createScaledBitmap(s, w, h, true) }

    /** One stretch of a line. A line on a photographed paper may slope: then [slope] says how much, and [cx], [cy], [long], [high] are its box laid along that slope. */
    class Zone(b: RectF) : RectF(b) { var slope = 0f; var cx = b.centerX(); var cy = b.centerY(); var long = b.width(); var high = b.height(); val leans get() = abs(slope) > .018f && long > high * 2.2f }
    /** Where there is writing: one box for each stretch of a line. */
    fun zones(c: Context, im: Bitmap): List<Zone> {
        val r = min(1f, 1472f / max(im.width, im.height)); val w = max(32, (im.width * r / 32).roundToInt() * 32); val h = max(32, (im.height * r / 32).roundToInt() * 32); val n = w * h
        val p = IntArray(n); shrink(im, w, h).getPixels(p, 0, w, 0, 0, w, h); val f = FloatArray(3 * n)
        for (i in 0 until n) { f[i] = ((p[i] and 255) / 255f - .485f) / .229f; f[n + i] = ((p[i] shr 8 and 255) / 255f - .456f) / .224f; f[2 * n + i] = ((p[i] shr 16 and 255) / 255f - .406f) / .225f }
        val o = use(c, Net.LINES) { s -> OnnxTensor.createTensor(env, FloatBuffer.wrap(f), longArrayOf(1, 3, h.toLong(), w.toLong())).use { t -> s.run(mapOf(s.inputNames.first() to t)).use { r -> (r[0] as OnnxTensor).floatBuffer.let { b -> FloatArray(b.remaining()).also { b.get(it) } } } } }
        return whole(blobs(o, w, h, im.width / w.toFloat(), im.height / h.toFloat())).filter { it.width() >= 6 && it.height() >= 8 }.onEach { it.intersect(0f, 0f, im.width.toFloat(), im.height.toFloat()) }.sortedBy { it.centerY() }
    }
    /** The finder may break one line between two words: pieces that all but touch on the same height are one line again. */
    internal fun whole(z: List<Zone>): List<Zone> { val o = z.sortedBy { it.left }.toMutableList(); var i = 0
        fun joins(a: Zone, b: Zone): Boolean { if (a.leans || b.leans) { val w = if (a.long >= b.long) a else b; val n = if (w === a) b else a; val dx = n.cx - w.cx; val off = abs(n.cy - (w.cy + dx * w.slope)); val gap = abs(dx) - (w.long + n.long) / 2; if (off < min(w.high, n.high) * .4f && max(w.high, n.high) < min(w.high, n.high) * 1.8f && gap < min(w.high, n.high) * .9f) return true }
            val h = min(a.height(), b.height()); val g = max(a.left, b.left) - min(a.right, b.right); return !a.leans && !b.leans && min(a.bottom, b.bottom) - max(a.top, b.top) > h * .62f && max(a.height(), b.height()) < h * 1.7f && g < h * .3f }
        fun join(a: Zone, b: Zone) { val w = if (a.long >= b.long) a else b; val s = w.slope; val l = min(a.cx - a.long / 2, b.cx - b.long / 2); val r = max(a.cx + a.long / 2, b.cx + b.long / 2); val x = (l + r) / 2; val y = w.cy + (x - w.cx) * s; val h = max(a.high, b.high); a.union(b); if (w.leans) { a.slope = s; a.cx = x; a.cy = y; a.long = r - l; a.high = h } else { a.slope = 0f; a.cx = a.centerX(); a.cy = a.centerY(); a.long = a.width(); a.high = a.height() } }
        while (i < o.size) { val a = o[i]; val j = o.indices.firstOrNull { it != i && joins(a, o[it]) }
            if (j == null) i++ else { join(a, o[j]); o.removeAt(j); i = 0 } }
        return o }
    private fun blobs(o: FloatArray, w: Int, h: Int, kx: Float, ky: Float): List<Zone> {
        val seen = BooleanArray(o.size); val q = IntArray(o.size); val out = ArrayList<Zone>()
        for (s in o.indices) { if (seen[s] || o[s] <= .3f) continue; var a = 0; var e = 0; q[e++] = s; seen[s] = true; var sum = 0f; var x0 = w; var x1 = 0; var y0 = h; var y1 = 0
            while (a < e) { val i = q[a++]; val x = i % w; val y = i / w; sum += o[i]; x0 = min(x0, x); x1 = max(x1, x); y0 = min(y0, y); y1 = max(y1, y)
                for (dy in -1..1) for (dx in -1..1) { val X = x + dx; val Y = y + dy; if (X < 0 || Y < 0 || X >= w || Y >= h) continue; val j = Y * w + X; if (!seen[j] && o[j] > .3f) { seen[j] = true; q[e++] = j } } }
            if (e < 10 || sum / e < .5f) continue; val L = x1 - x0 + 1f; val T = y1 - y0 + 1f; val d = L * T * 1.6f / (2 * (L + T)); out += Zone(RectF((x0 - d) * kx, (y0 - d) * ky, (x1 + 1 + d) * kx, (y1 + 1 + d) * ky)).also { z -> if (L > T * 1.6f && L > 24) lean(z, q, e, w, kx, ky) } }
        return out
    }

    /** The straight line through the middle of a stretch, and how far its writing reaches to both sides of it. */
    private fun lean(z: Zone, q: IntArray, n: Int, w: Int, kx: Float, ky: Float) { var mx = 0.0; var my = 0.0; for (i in 0 until n) { mx += q[i] % w; my += q[i] / w }; mx /= n; my /= n; var xx = 0.0; var xy = 0.0; for (i in 0 until n) { val x = q[i] % w - mx; xx += x * x; xy += x * (q[i] / w - my) }; val s = (if (xx > 0) xy / xx else 0.0).toFloat() * ky / kx; if (abs(s) !in .018f..0.36f) return
        val u = FloatArray(n); val v = FloatArray(n); val a = kotlin.math.atan(s); val co = kotlin.math.cos(a); val si = kotlin.math.sin(a); for (i in 0 until n) { val x = ((q[i] % w - mx) * kx).toFloat(); val y = ((q[i] / w - my) * ky).toFloat(); u[i] = x * co + y * si; v[i] = y * co - x * si }; val u0 = u.min(); val u1 = u.max() + kx; v.sort(); val v0 = v[n / 100]; val v1 = v[n - 1 - n / 100] + ky; val L = u1 - u0; val T = v1 - v0; if (abs(s) * L < T * .22f) return; val d = L * T * 1.6f / (2 * (L + T)); val uc = (u0 + u1) / 2; val vc = (v0 + v1) / 2
        z.slope = s; z.cx = (mx * kx).toFloat() + uc * co - vc * si; z.cy = (my * ky).toFloat() + uc * si + vc * co; z.long = L + 2 * d; z.high = T + 2 * d }
    /** A sloping line laid straight, with some paper round it; [turn] a little more or less, [px] and [py] the room beside and above it in parts of its height. */
    fun straight(im: Bitmap, z: Zone, turn: Float = 0f, px: Float = .25f, py: Float = .12f): Bitmap { val W = z.long + 2 * px * z.high; val H = z.high * (1 + 2 * py); val k = if (H > 128) 128f / H else 1f; val o = Bitmap.createBitmap(max(8, (W * k).roundToInt()), max(8, (H * k).roundToInt()), Bitmap.Config.ARGB_8888); o.eraseColor(im.getPixel(z.cx.toInt().coerceIn(0, im.width - 1), (z.cy - z.high * .45f).toInt().coerceIn(0, im.height - 1)) or (255 shl 24))
        val m = Matrix(); m.setTranslate(-z.cx, -z.cy); m.postRotate(-Math.toDegrees(kotlin.math.atan(z.slope).toDouble()).toFloat() + turn); m.postScale(k, k); m.postTranslate(o.width / 2f, o.height / 2f); Canvas(o).drawBitmap(im, m, Paint(Paint.FILTER_BITMAP_FLAG)); return o }

    /** A piece of the picture with some room around it; beyond the picture its edge colour goes on. */
    private fun cut(im: Bitmap, b: RectF, ax: Float, ay: Float): Bitmap {
        val W = b.width() + 2 * ax; val H = b.height() + 2 * ay; val k = if (H > 128) 128f / H else 1f; val o = Bitmap.createBitmap(max(8, (W * k).roundToInt()), max(8, (H * k).roundToInt()), Bitmap.Config.ARGB_8888)
        o.eraseColor(im.getPixel(b.left.toInt().coerceIn(0, im.width - 1), b.top.toInt().coerceIn(0, im.height - 1)) or (255 shl 24)); val m = Matrix(); m.setTranslate(-(b.left - ax), -(b.top - ay)); m.postScale(o.width / W, o.height / H); Canvas(o).drawBitmap(im, m, Paint(Paint.FILTER_BITMAP_FLAG)); return o
    }
    private fun ends(g: IntArray): Pair<Int, Int> { val h = IntArray(256); for (v in g) h[v]++; fun p(q: Float): Int { var k = (g.size * q).toInt(); for (i in 0..255) { k -= h[i]; if (k < 0) return i }; return 255 }; return p(.01f) to p(.99f) }
    private fun pick(l: FloatBuffer, n: Int, k: Int, abc: List<String>, logs: Boolean): List<Glyph> { val o = ArrayList<Glyph>(); var prev = 0
        for (i in 0 until n) { var b = 0; var v = l.get(i * k); for (j in 1 until k) { val x = l.get(i * k + j); if (x > v) { v = x; b = j } }; if (b != 0 && b != prev && b <= abc.size) for (c in abc[b - 1]) o += Glyph(c, (i + .5f) / n, if (logs) exp(v) else v); prev = b }
        return o }

    /** Waraqa: Arabic and mixed lines, letters in reading order. */
    private fun arabic(c: Context, b: Bitmap): List<Glyph> {
        val W = (b.width * 64f / b.height).roundToInt().coerceIn(8, 2048); val p = IntArray(W * 64); shrink(b, W, 64).getPixels(p, 0, W, 0, 0, W, 64)
        val g = IntArray(p.size) { ((p[it] shr 16 and 255) * 77 + (p[it] shr 8 and 255) * 150 + (p[it] and 255) * 29) shr 8 }; var (lo, hi) = ends(g); val mid = (lo + hi) / 2f
        if (hi - lo > 12 && g.count { it > mid } < g.size / 2) { for (i in g.indices) g[i] = 255 - g[i]; val t = lo; lo = 255 - hi; hi = 255 - t }
        if (hi - lo in 3..99) { val k = 255f / (hi - lo); for (i in g.indices) g[i] = ((g[i] - lo) * k).roundToInt().coerceIn(0, 255) }
        val P = (W + 16 + 3) / 4 * 4; val f = FloatArray(P * 64); for (y in 0 until 64) for (x in 0 until W) f[y * P + x] = 1f - g[y * W + x] / 255f
        return use(c, Net.ARABIC) { s -> val abc = arabic ?: JSONArray(s.metadata.customMetadata["alphabet"]!!).let { a -> List(a.length()) { a.getString(it) } }.also { arabic = it }
            OnnxTensor.createTensor(env, FloatBuffer.wrap(f), longArrayOf(1, 1, 64, P.toLong())).use { a -> OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(W.toLong())), longArrayOf(1)).use { w -> s.run(mapOf("image" to a, "widths" to w)).use { r ->
                val t = r[0] as OnnxTensor; pick(t.floatBuffer, min((r[1] as OnnxTensor).longBuffer.get(0).toInt(), t.info.shape[1].toInt()), t.info.shape[2].toInt(), abc, true) } } } }
    }
    /** The second reader: Latin letters and western digits. */
    private fun latin(c: Context, b: Bitmap, stretch: Float = 1f): List<Glyph> {
        val W = max(8, (b.width * 48f / b.height * stretch).roundToInt()); val P = max(160, W); val p = IntArray(W * 48); shrink(b, W, 48).getPixels(p, 0, W, 0, 0, W, 48); val n = P * 48; val f = FloatArray(3 * n)
        for (y in 0 until 48) for (x in 0 until W) { val v = p[y * W + x]; val i = y * P + x; f[i] = (v and 255) / 127.5f - 1; f[n + i] = (v shr 8 and 255) / 127.5f - 1; f[2 * n + i] = (v shr 16 and 255) / 127.5f - 1 }
        val g = use(c, Net.LATIN) { s -> val abc = latin ?: (c.assets.open("m/latin.txt").bufferedReader().readLines().filter { it.isNotEmpty() } + " ").also { latin = it }
            OnnxTensor.createTensor(env, FloatBuffer.wrap(f), longArrayOf(1, 3, 48, P.toLong())).use { t -> s.run(mapOf(s.inputNames.first() to t)).use { r -> val o = r[0] as OnnxTensor; pick(o.floatBuffer, o.info.shape[1].toInt(), o.info.shape[2].toInt(), abc, false) } } }
        return g.map { Glyph(it.c, it.x * P / W, it.p) }.filter { it.x <= 1.02f }
    }
    private fun str(g: List<Glyph>) = String(CharArray(g.size) { g[it].c })
    /** Between digits the letters O, I and l are digits. */
    private fun number(l: List<Glyph>): Boolean { val d = l.count { it.c.isDigit() }; return d >= 4 && d >= l.count { it.c != ' ' } * .7f }
    private fun mend(g: List<Glyph>): List<Glyph> { val all = number(g); val ok = BooleanArray(g.size) { all }
        // a number among words is looked at by itself
        if (!all) { var i = 0; while (i < g.size) { var j = i; while (j < g.size && g[j].c != ' ') j++; if (j > i && number(g.subList(i, j))) for (k in i until j) ok[k] = true; i = j + 1 } }
        return if (ok.none { it }) g else g.mapIndexed { i, x -> val c = if (!ok[i]) x.c else when (x.c) { 'O', 'o', 'Q', 'D' -> '0'; 'I', 'l', '|' -> '1'; else -> x.c }; if (c != x.c && ((i > 0 && g[i - 1].c.isDigit()) || (i + 1 < g.size && g[i + 1].c.isDigit()))) Glyph(c, x.x, min(x.p, .75f)) else x } }

    private class Tok(val g: List<Glyph>) { val s = str(g); val a = g.minOf { it.x }; val b = g.maxOf { it.x }; val p = g.minOf { it.p } }
    private fun toks(g: List<Glyph>): List<Tok> { val o = ArrayList<Tok>(); var c = ArrayList<Glyph>(); for (x in g) if (x.c == ' ') { if (c.isNotEmpty()) o += Tok(c); c = ArrayList() } else c += x; if (c.isNotEmpty()) o += Tok(c); return o }
    private fun ascii(s: String) = s.any { it in '0'..'9' || it in 'A'..'Z' || it in 'a'..'z' }
    private fun old(s: String) = s.any { it in '٠'..'٩' || it in '۰'..'۹' }

    /** How steep the edges of the letters are, 0 to 1. Clear writing has .8, a picture blown up from a third of its size .3. */
    private fun sharp(im: Bitmap, b: RectF): Float { val x = b.left.toInt().coerceIn(0, im.width - 2); val y = b.top.toInt().coerceIn(0, im.height - 1); val w = (b.right.toInt() - x).coerceIn(2, im.width - x); val h = (b.bottom.toInt() - y).coerceIn(1, im.height - y); val p = IntArray(w * h); im.getPixels(p, 0, w, x, y, w, h)
        val g = IntArray(p.size) { ((p[it] shr 16 and 255) * 77 + (p[it] shr 8 and 255) * 150 + (p[it] and 255) * 29) shr 8 }; val (lo, hi) = ends(g); if (hi - lo < 8) return 1f
        val d = IntArray(256); var n = 0; for (r in 0 until h) for (c in 1 until w) { d[abs(g[r * w + c] - g[r * w + c - 1])]++; n++ }; var k = n / 100; for (i in 255 downTo 0) { k -= d[i]; if (k < 0) return i / (hi - lo).toFloat() }; return 0f }

    /** A number is trusted when three looks at it agree and no digit was weak in all of them. Gives the places to be checked. */
    /** For the tests: the looks behind the last doubt. */
    var why = ""; private set
    private fun doubt(c: Context, im: Bitmap, box: RectF, t: Tok, firm: Boolean = false): Pair<Set<Int>, String?> {
        // a blurred picture is never trusted with a number, however much the looks agree
        if (sharp(im, box) < .335f) return t.g.indices.toSet() to null
        val weak = t.g.indices.filter { t.g[it].p < .72f && !Order.rtl(t.g[it].c) }.toMutableSet(); var alt: String? = null
        val looks = listOf(latin(c, cut(im, box, 0f, 0f), 1.12f), latin(c, cut(im, box, box.height() * .1f, box.height() * .14f)))
        // all three the same, and one of them firm throughout: a single soft digit is then no reason to stop him (0 wrong in 1,927 clear and poor numbers)
        if (t.g.minOf { it.p } > .45f && looks.all { Order.digits(str(mend(it))) == Order.digits(t.s) } && looks.any { l -> l.any { it.c.isDigit() } && l.filter { it.c.isDigit() }.minOf { it.p } >= .85f }) return emptySet<Int>() to null
        // the Arabic reader, which learnt from other writing, read the very same digits without hesitation: one firm look beside it is enough, though the line above or the next word disturbed the other
        if (firm) { val same = looks.filter { l -> Order.digits(str(mend(l))) == Order.digits(t.s) }; if (same.size == looks.size || same.any { l -> l.filter { it.c.isDigit() }.minOf { it.p } >= .9f }) return emptySet<Int>() to null }
        for (l in looks) { val s = str(mend(l)).replace(" ", ""); if (s != t.s && Order.digits(s) != Order.digits(t.s)) { alt = alt ?: s; weak += Match.differ(t.s, s) } }
        why = "${t.s} [${t.g.joinToString("") { "${it.c}%.2f ".format(it.p) }}] firm=$firm " + looks.joinToString(" | ") { l -> str(l) + " %.2f".format(l.minOfOrNull { it.p } ?: 0f) }
        return weak to alt
    }

    /** One line, its words in reading order, boxes in the picture's pixels. A sloping one is laid straight first. A number written by hand is looked at in its own way. */
    fun line(c: Context, im: Bitmap, z: RectF): List<Match.Word> { val lean = z as? Zone; if (lean == null || !lean.leans) return plain(c, im, z).let { l -> pen(c, im, lean ?: Zone(z), l) ?: l }
        val f = straight(im, lean); val kx = (lean.long + .5f * lean.high) / f.width; val a = lean.high * .25f / kx; val e = lean.high * .12f / kx; val l = plain(c, f, RectF(a, e, f.width - a, f.height - e)); val x0 = lean.cx - (lean.long / 2 + lean.high * .25f)
        val o = l.map { Match.Word(it.text, x0 + it.x0 * kx, x0 + it.x1 * kx, it.p, it.bad, it.alt, it.own) }; return pen(c, im, lean, o) ?: o }

    // ---- numbers written by hand
    private fun digit(ch: Char): Char? = when (ch) { in '0'..'9' -> ch; 'O', 'o', 'Q', 'D' -> '0'; 'I', 'l', '|', '/', 'i', '!' -> '1'; 'S', 's' -> '5'; 'Z', 'z' -> '2'; 'B' -> '8'; 'b' -> '6'; 'q', 'g' -> '9'; else -> null }
    private class Look(val g: List<Glyph>) { val s = str(g) }
    /** A third reader that has learnt nothing but handwritten and printed digits. Gives its digits, and how sure it is that a hand wrote them. */
    private fun third(c: Context, b: Bitmap): Pair<Look, Float> { val W = max(16, (b.width * 48f / b.height).roundToInt()); val P = (W + 7) / 8 * 8; val p = IntArray(W * 48); shrink(b, W, 48).getPixels(p, 0, W, 0, 0, W, 48); val g = IntArray(p.size) { ((p[it] shr 16 and 255) * 77 + (p[it] shr 8 and 255) * 150 + (p[it] and 255) * 29) shr 8 }
        val h = IntArray(256); for (v in g) h[v]++; fun at(q: Float): Int { var k = (g.size * q).toInt(); for (i in 0..255) { k -= h[i]; if (k < 0) return i }; return 255 }; val lo = at(.02f); val hi = at(.98f); val mid = (lo + hi) / 2f; val span = max(hi - lo, 10).toFloat(); val f = FloatArray(P * 48); for (y in 0 until 48) for (x in 0 until P) f[y * P + x] = ((g[y * W + min(x, W - 1)] - mid) / span).coerceIn(-1.5f, 1.5f)
        return use(c, Net.PEN) { s -> OnnxTensor.createTensor(env, FloatBuffer.wrap(f), longArrayOf(1, 1, 48, P.toLong())).use { t -> s.run(mapOf("image" to t)).use { r -> val o = r[0] as OnnxTensor; Look(pick(o.floatBuffer, o.info.shape[1].toInt(), 11, TEN, true)) to (r[1] as OnnxTensor).floatBuffer.get(0) } } } }
    /** From here on it counts as written by hand: handwriting gave 12 and more, printed numbers, with and without words, 5 at most. */
    private const val HAND = 8f
    private val TEN = listOf("0", "1", "2", "3", "4", "5", "6", "7", "8", "9")
    /** Only where the line may be a handwritten number: the readers hesitated over it, or it holds digits. */
    private fun pen(c: Context, im: Bitmap, z: Zone, read: List<Match.Word>): List<Match.Word>? {
        val shaky = read.isEmpty() || read.sumOf { (it.p * it.text.length).toDouble() } / read.sumOf { it.text.length } < .93; val num = read.sumOf { Order.digits(it.text).length }; if (!shaky && (num < 5 || read.any { w -> w.text.any(Char::isLetter) }) || z.long < z.high * 1.6f) return null
        // clear words beside the number: that is a printed line, and all of it is wanted
        if (read.sumOf { w -> if (w.p < .8f) 0 else w.text.count { Order.rtl(it) && it.isLetter() } } >= 3) return null
        val first = straight(im, z, 0f, .1f, 0f); val a = latin(c, first).filter { it.c != ' ' }; val d = a.count { digit(it.c) != null }; if (d < 4 || d < a.size * .8f || a.count { it.c in '0'..'9' } < d * .6f) return null
        // the digits of one number stand side by side; words between or beside them leave a wide hole
        val at = a.filter { digit(it.c) != null }.map { it.x }.zipWithNext { p, q -> kotlin.math.abs(q - p) }; if (at.max() > at.sorted()[at.size / 2] * 4.2f) return null
        val (own, hand) = third(c, first); if (hand < HAND || own.g.size < 4) return null
        val looks = ArrayList<Look>(); fun add(g: List<Glyph>) { looks += Look(g.mapNotNull { x -> digit(x.c)?.let { Glyph(it, x.x, if (it == x.c) x.p else min(x.p, .7f)) } }) }; add(a); looks += own
        for ((t, x, y, s) in ANGLES) { val b = straight(im, z, t, x, y); add(latin(c, b, s)); looks += third(c, b).first }
        // the number that most looks agree on; whatever any of them saw otherwise is marked
        val best = looks.groupBy { it.s }.maxWith(compareBy({ it.value.size }, { it.value.maxOf { l -> l.g.sumOf { q -> q.p.toDouble() } / max(1, l.g.size) } })).value; val top = best[0].s; if (top.length < 4) return null
        val n = IntArray(top.length); val bad = HashSet<Int>(); for (l in looks) for (i in Match.apart(top, l.s)) n[i]++; for (i in n.indices) if (n[i] >= max(2, looks.size / 7) || best.maxOf { it.g[i].p } < .75f) bad += i
        val x0 = z.cx - z.long / 2; val x1 = z.cx + z.long / 2; return listOf(Match.Word(top, x0, x1, best[0].g.minOf { it.p }, bad, looks.firstOrNull { it.s != top }?.s, false, true)) }
    private class Turn(val t: Float, val x: Float, val y: Float, val s: Float) { operator fun component1() = t; operator fun component2() = x; operator fun component3() = y; operator fun component4() = s }
    private val ANGLES = listOf(Turn(0f, .14f, -.08f, 1f), Turn(0f, .2f, .08f, 1f), Turn(1.5f, .14f, 0f, 1.1f), Turn(-1.5f, .14f, 0f, 1.1f), Turn(0f, .14f, -.03f, 1.18f), Turn(0f, .14f, 0f, .9f))

    private fun plain(c: Context, im: Bitmap, z: RectF): List<Match.Word> {
        val ax = z.height() * .22f; val ay = z.height() * .06f; val strip = cut(im, z, ax, ay); val W = z.width() + 2 * ax; val x0 = z.left - ax; fun X(u: Float) = x0 + u * W
        val seen = arabic(c, strip); val out = ArrayList<Match.Word>(); val letters = seen.count { Order.rtl(it.c) }; val eastern = seen.count { old(it.c.toString()) }; val western = seen.count { ascii(it.c.toString()) }
        // a stray old digit is a Latin letter badly seen: LY looks like ١٧. Only a line made mostly of them is such a line
        val hasArabic = letters >= 1 || eastern > western; val second = if (!hasArabic || letters < seen.size * .34f && eastern <= western) mend(latin(c, strip)) else null
        // a line with no Arabic in it belongs to the second reader
        // but a whole Arabic word among numbers is no slip: such a line runs from the right, and its numbers keep that order
        if (second != null && second.isNotEmpty() && (!hasArabic || !Order.word(seen) && second.map { it.p }.average() > .9 && second.count { it.c != ' ' } >= seen.count { it.c != ' ' } * .85f)) {
            val t = toks(second); for ((i, k) in t.withIndex()) { val l = if (i == 0) z.left else X((t[i - 1].b + k.a) / 2); val r = if (i == t.size - 1) z.right else X((k.b + t[i + 1].a) / 2); val box = room(k, l, r, z, ::X)
                val (bad, alt) = if (k.s.count { it.isDigit() } >= 3) doubt(c, im, box, k) else emptySet<Int>() to null; out += tail(Match.Word(k.s, box.left, box.right, k.p, bad, alt), false) }
            return out }
        val t = toks(Order.logical(seen)); val bySight = t.sortedBy { it.a }
        for (k in t) { val at = bySight.indexOf(k); val l = if (at == 0) z.left else X((bySight[at - 1].b + k.a) / 2); val r = if (at == bySight.size - 1) z.right else X((k.b + bySight[at + 1].a) / 2); val box = room(k, l, r, z, ::X)
            if (ascii(k.s) && k.s.count { Order.rtl(it) } * 3 < k.s.length) { val g = mend(latin(c, cut(im, box, 0f, ay))); val n = Tok(g.filter { it.c != ' ' }.ifEmpty { k.g }); val fits = Order.alike(n.s, k.s) >= .5f || k.p < .6f
                // a line or a stop beside a whole phone number is no digit of it
                val more = fits && n.s.length > k.s.length && Kind.phone(k.s) != null && Kind.phone(n.s) == null && (n.s == k.s + "1" || n.s == "1" + k.s || n.s == "1" + k.s + "1")
                val w = if (fits && !more) n else k; val (bad, alt) = if (w.s.count { it.isDigit() } >= 3) doubt(c, im, box, w, k.p >= .97f && k.s == w.s) else emptySet<Int>() to null; out += tail(Match.Word(w.s, box.left, box.right, w.p, if (fits) bad else w.s.indices.toSet(), alt), letters > 0) }
            // old Arabic digits have no second reader yet: always to be checked. Their zero is a dot
            else out += Match.Word(if (k.s.count { old(it.toString()) } >= 2 && k.s.all { old(it.toString()) || it in ".·•" }) k.s.map { if (it in ".·•") '٠' else it }.joinToString("") else k.s, box.left, box.right, k.p, if (old(k.s)) k.s.indices.filter { old(k.s[it].toString()) || k.s[it] in ".·•" }.toSet() else emptySet()) }
        return Match.dots(ordered(c, im, z, out))
    }
    /** In Arabic writing the stop that ends a number stands on its left. Read from left to right it came first: it goes back to the end, and the place of the word is the number alone. [arabic]: letters on the line say so; without them only a number as long as a phone's is sure. */
    private fun tail(w: Match.Word, arabic: Boolean): Match.Word { val s = Match.tail(w.text, arabic) ?: return w; val n = s.length - 1; val d = (w.x1 - w.x0) * .45f / (n + .45f); return Match.Word(s, w.x0 + d, w.x1, w.p, w.bad.map { if (it == 0) n else it - 1 }.toSet(), w.alt?.let { Match.tail(it, true) ?: it }, w.own, w.hand) }
    /** Inside an Arabic line: Latin words with the numbers after them run from left to right, and one number that was cut in two is one again. */
    private fun ordered(c: Context, im: Bitmap, z: RectF, w: List<Match.Word>): List<Match.Word> {
        val o = ArrayList<Match.Word>(); var i = 0; fun plain(x: Match.Word) = ascii(x.text) && x.text.none { Order.rtl(it) || old(it.toString()) }
        while (i < w.size) { if (!plain(w[i])) { o += w[i++]; continue }; var j = i; while (j + 1 < w.size && plain(w[j + 1])) j++
            val run = w.subList(i, j + 1).sortedBy { it.x0 }; i = j + 1; if (run.size == 1) { o += run; continue }
            if (run[0].text.any { it in 'A'..'Z' || it in 'a'..'z' }) { o += run; continue }
            val nums = run.all { x -> x.text.all { it.isDigit() } }; if (!nums || run.none { it.text.length >= 3 }) { o += run.reversed(); continue }
            // two whole phone numbers among them are never one number, and what stands alone between them is a line, not a one
            if (run.count { it.text.length >= 9 && Kind.phone(it.text) != null } >= 2) { o += run.reversed().map { if (it.text == "1") Match.Word("|", it.x0, it.x1, it.p) else it }; continue }
            // digits only: is it really more than one number? All of them are looked at once
            val box = RectF(run.first().x0, z.top, run.last().x1, z.bottom); val g = mend(latin(c, cut(im, box, z.height() * .1f, z.height() * .06f))); val t = str(g).trim(); val d = Order.digits(t); val all = run.joinToString("") { it.text }; val one = run.firstOrNull { it.text == d }
            if (d == all && ' ' in t) o += run.reversed()
            else if (one != null) o += one
            else if (d.length >= 3) { val k = Tok(g.filter { it.c != ' ' }); val (bad, alt) = doubt(c, im, box, k); o += Match.Word(k.s, box.left, box.right, k.p, if (d == all) bad else k.s.indices.toSet(), alt ?: all) }
            else o += run.reversed().map { Match.Word(it.text, it.x0, it.x1, it.p, it.text.indices.toSet(), it.alt) } }
        return o
    }
    /** From the middle of the gap before a word to the middle of the gap after it, but never far from its letters. */
    private fun room(k: Tok, l: Float, r: Float, z: RectF, X: (Float) -> Float): RectF { val m = z.height() * .62f; return RectF(max(l, X(k.a) - m).coerceAtLeast(z.left - z.height() * .1f), z.top, min(r, X(k.b) + m).coerceAtMost(z.right + z.height() * .1f), z.bottom).also { if (it.width() < 4) it.right = it.left + 4 } }
}
