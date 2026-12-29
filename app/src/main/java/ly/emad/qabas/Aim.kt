package ly.emad.qabas

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** A box without Android, so that choosing can be tested anywhere. */
class Box(val l: Float, val t: Float, val r: Float, val b: Float) {
    val w get() = r - l; val h get() = b - t; val cx get() = (l + r) / 2; val cy get() = (t + b) / 2
    fun grow(x: Float, y: Float = x) = Box(l - x, t - y, r + x, b + y)
    fun join(o: Box) = Box(min(l, o.l), min(t, o.t), max(r, o.r), max(b, o.b))
}

/** What the finger meant: a touch on one word, a stroke over one line, or a loop round a piece of the screen. */
object Aim {
    enum class How { TOUCH, LINE, AREA }
    /** [rows]: indexes of the lines of writing that are meant; [l], [r]: how far along them (for a line). [reach]: how far the loop itself goes on its first and last line, where he left half of that line out. */
    class Goal(val how: How, val rows: List<Int>, val box: Box, val reach: Map<Int, ClosedFloatingPointRange<Float>> = emptyMap())

    fun goal(xs: FloatArray, ys: FloatArray, rows: List<Box>, dp: Float): Goal {
        val b = Box(xs.min(), ys.min(), xs.max(), ys.max())
        if (b.w < 14 * dp && b.h < 14 * dp) { val k = rows.indices.filter { rows[it].grow(16 * dp, 10 * dp).let { z -> b.cx in z.l..z.r && b.cy in z.t..z.b } }.minByOrNull { gap(rows[it], b.cx, b.cy) }; return Goal(How.TOUCH, listOfNotNull(k), b) }
        val near = rows.indices.filter { rows[it].r > b.l && rows[it].l < b.r }.minByOrNull { mean(rows[it], xs, ys) }
        val h = near?.let { rows[it].h } ?: (22 * dp); val flat = b.h < max(1.7f * h, 30 * dp) || b.w > 4.5f * b.h
        // a loop comes back over itself: much of its way is above and much below its middle, on the same stretch
        val loop = b.h > 1.15f * h && turns(xs, ys, b)
        if (flat && !loop) { if (near != null && mean(rows[near], xs, ys) < max(h * .9f, 18 * dp)) return Goal(How.LINE, listOf(near), b); if (near == null || b.h < 24 * dp) return Goal(How.LINE, emptyList(), b.grow(4 * dp, max(4 * dp, 14 * dp - b.h / 2))) }
        val inside = rows.indices.filter { val z = rows[it]; z.cy > b.t - z.h * .1f && z.cy < b.b + z.h * .1f && min(z.r, b.r) - max(z.l, b.l) > 0 }
        return Goal(How.AREA, inside, b, steps(xs, ys, inside, rows, b))
    }
    /** A loop round a line and the half of the next one has a step in it. Only a clear step on one side counts: round corners and a hasty oval still mean all that they enclose. */
    private fun steps(xs: FloatArray, ys: FloatArray, inside: List<Int>, rows: List<Box>, b: Box): Map<Int, ClosedFloatingPointRange<Float>> { if (inside.size < 2 || b.w < 1) return emptyMap(); val o = HashMap<Int, ClosedFloatingPointRange<Float>>(); val s = inside.sortedBy { rows[it].cy }; val low = rows[s.last()]; val high = rows[s.first()]
        for ((z, next) in listOf(high to rows[s.first { rows[it].cy > high.cy + high.h * .5f || it == s.last() }], low to rows[s.last { rows[it].cy < low.cy - low.h * .5f || it == s.first() }])) { val a = span(xs, ys, z) ?: continue; val c = span(xs, ys, next) ?: continue; val l = (a.start - b.l) / b.w; val r = (b.r - a.endInclusive) / b.w; val nl = (c.start - b.l) / b.w; val nr = (b.r - c.endInclusive) / b.w
            if (l >= .22f && r <= .14f && nl <= .12f || r >= .22f && l <= .14f && nr <= .12f) for (k in s) if (abs(rows[k].cy - z.cy) < z.h * .5f) o[k] = a }
        return o }
    /** How far the drawn way goes at the height of a line, closed from its end to its beginning. */
    private fun span(xs: FloatArray, ys: FloatArray, z: Box): ClosedFloatingPointRange<Float>? { var l = 1e9f; var r = -1e9f; val n = xs.size; for (q in floatArrayOf(-.2f, 0f, .2f)) { val y = z.cy + q * z.h; for (i in 0 until n) { val j = (i + 1) % n; val a = ys[i]; val c = ys[j]; if (min(a, c) <= y && max(a, c) >= y && a != c) { val x = xs[i] + (xs[j] - xs[i]) * (y - a) / (c - a); l = min(l, x); r = max(r, x) } } }; return if (r < l) null else l..r }
    private fun gap(z: Box, x: Float, y: Float) = max(0f, max(z.l - x, x - z.r)) + max(0f, max(z.t - y, y - z.b)) * 2 + abs(z.cy - y) * .1f
    /** How far the stroke runs from the line, underlining counts as being on it. */
    private fun mean(z: Box, xs: FloatArray, ys: FloatArray): Float { var s = 0f; var n = 0; for (i in xs.indices) if (xs[i] >= z.l - z.h && xs[i] <= z.r + z.h) { s += max(0f, max(z.t + z.h * .1f - ys[i], ys[i] - (z.b + z.h * .22f))) + abs(ys[i] - z.cy) * .12f; n++ }; return if (n == 0) 1e9f else s / n + (1 - n / xs.size.toFloat()) * z.h }
    /** A way that goes round and comes back to where it began, higher than a line [h]. A stretch drawn from word to word never does. */
    fun loop(xs: FloatArray, ys: FloatArray, h: Float): Boolean { if (xs.size < 6) return false; val b = Box(xs.min(), ys.min(), xs.max(), ys.max()); return b.h > 1.15f * h && b.w > h && kotlin.math.hypot(xs.last() - xs.first(), ys.last() - ys.first()) < .3f * max(b.w, b.h) && turns(xs, ys, b) }
    private fun turns(xs: FloatArray, ys: FloatArray, b: Box): Boolean { if (b.w < 1) return false; val hi = FloatArray(10) { 1e9f }; val lo = FloatArray(10) { -1e9f }; for (i in xs.indices) { val k = ((xs[i] - b.l) / b.w * 9.99f).toInt(); hi[k] = min(hi[k], ys[i]); lo[k] = max(lo[k], ys[i]) }; return (0..9).count { lo[it] - hi[it] > b.h * .5f } >= 4 }

    /** Which words of a line are meant. [num]: is the word a number? A number is always taken whole. */
    fun words(g: Goal, ws: List<Box>, num: (Int) -> Boolean, dp: Float, row: Int = -1): List<Int> {
        if (ws.isEmpty()) return emptyList(); val b = g.box
        if (g.how == How.TOUCH) return listOf(ws.indices.minByOrNull { max(0f, max(ws[it].l - b.cx, b.cx - ws[it].r)) + abs(ws[it].cx - b.cx) * .001f }!!)
        val slack = if (g.how == How.LINE) 5 * dp else 0f; val z = g.reach[row]; val gl = z?.start ?: b.l; val gr = z?.endInclusive ?: b.r
        fun part(k: Int) = (min(ws[k].r, gr + slack) - max(ws[k].l, gl - slack)) / max(1f, ws[k].w)
        // a loop that encloses nearly all of a line means the line, and the last word on a side counts already when a third of it is inside
        val l = ws.minOf { it.l }; val r = ws.maxOf { it.r }; if (g.how == How.AREA && z == null && min(r, gr) - max(l, gl) >= (r - l) * .85f) return ws.indices.toList()
        val o = ws.indices.filter { val p = part(it); p >= (if (num(it) || g.how == How.AREA && (ws[it].l == l || ws[it].r == r)) .3f else .45f) || g.how == How.LINE && b.cx in ws[it].l..ws[it].r }
        // what stands between two chosen words on the screen goes with them; what stands elsewhere in the text doesn't
        if (o.isNotEmpty()) { val a = o.minOf { ws[it].l }; val c = o.maxOf { ws[it].r }; return ws.indices.filter { it in o || ws[it].cx in a..c } }
        if (g.how == How.AREA) return emptyList()
        val k = ws.indices.minByOrNull { max(0f, max(ws[it].l - b.r, b.l - ws[it].r)) }!!; return if (max(ws[k].l - b.r, b.l - ws[k].r) < 22 * dp) listOf(k) else emptyList()
    }
}
