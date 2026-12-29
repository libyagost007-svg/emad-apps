package ly.emad.qabas

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** The writing on the screen as it can be chosen: which line follows which, and where each word stands along its line. A choice goes by the place on the screen and not by the order of the letters, so it never jumps in a line that mixes Arabic, numbers and Latin. */
class Page(val rows: List<Box>, private val skip: (Int) -> Boolean = { false }) {
    /** One word. [at]: its place in the text of its line; [vis]: its place along the line as he sees it, from the side where the line begins. */
    class W(val row: Int, val at: Int, val w: Match.Word) { var vis = 0; internal set; val l get() = w.x0; val r get() = w.x1; val cx get() = (w.x0 + w.x1) / 2 }
    private class Line(val from: List<Match.Word>, val seen: List<W>, val rtl: Boolean)
    /** Every line of the screen from top to bottom, and on one height from the right. */
    private val seq = order(rows.indices.toList(), rows); private val rank = IntArray(rows.size).also { a -> seq.forEachIndexed { i, k -> a[k] = i } }
    private val lines = HashMap<Int, Line>()

    fun has(k: Int) = k in lines
    fun put(k: Int, ws: List<Match.Word>): List<W> { lines[k]?.let { if (it.from === ws) return it.seen }; val r = side(ws.map { it.text }) ?: beside(k)
        val l = ws.mapIndexed { i, w -> W(k, i, w) }.sortedBy { if (r) -it.cx else it.cx }; l.forEachIndexed { i, w -> w.vis = i }; lines[k] = Line(ws, l, r); return l }
    /** The words of a line, from where it begins. */
    fun line(k: Int): List<W> = lines[k]?.seen ?: emptyList()
    fun rtl(k: Int) = lines[k]?.rtl ?: true
    /** A line of numbers alone runs the way its neighbours do. */
    private fun beside(k: Int): Boolean = (lines.keys.filter { side(lines[it]!!.from.map { w -> w.text }) != null }.minByOrNull { abs(rank[it] - rank[k]) }?.let { lines[it]!!.rtl }) ?: false
    private fun side(t: List<String>): Boolean? = if (t.any { it.any(Order::rtl) }) true else if (t.any { it.any(Char::isLetter) }) false else null

    fun pos(w: W) = rank[w.row] * 4096L + w.vis
    /** As it is read and copied. */
    fun read(l: Collection<W>): List<W> = l.distinct().sortedWith(compareBy({ rank[it.row] }, { it.at }))

    /** The line a finger at this place means. Lines beside the one it began on stand back a little, so that a short line is not left for its neighbour. */
    fun row(x: Float, y: Float, near: Int = -1): Int? { val n = rows.getOrNull(near); return rows.indices.filter { !skip(it) && !(has(it) && line(it).isEmpty()) }.minByOrNull { k -> val z = rows[k]; max(0f, max(z.t - y, y - z.b)) * 3 + abs(z.cy - y) * .2f + max(0f, max(z.l - x, x - z.r)) * .7f + (if (n != null && k != near && min(z.r, n.r) - max(z.l, n.l) <= 0) 2 * z.h else 0f) } }
    /** The line right under a touch, or null where nothing is written. */
    fun under(x: Float, y: Float, gx: Float, gy: Float): Int? = rows.indices.filter { k -> !skip(k) && rows[k].grow(gx, gy).let { x in it.l..it.r && y in it.t..it.b } }.minByOrNull { k -> val z = rows[k]; max(0f, max(z.t - y, y - z.b)) * 2 + max(0f, max(z.l - x, x - z.r)) + abs(z.cy - y) * .1f }
    /** The word at this place of a line, or the nearest one. */
    fun word(k: Int, x: Float): W? = line(k).minByOrNull { max(0f, max(it.l - x, x - it.r)) + abs(it.cx - x) * .001f }
    /** The word where a handle comes to rest: one more is in as soon as the handle has gone a good third into it. */
    fun edge(k: Int, x: Float, start: Boolean): W? { val l = line(k); val r = rtl(k); fun into(w: W) = (if (start == r) x - w.l else w.r - x) > (w.r - w.l) * .35f
        return if (start) l.firstOrNull(::into) ?: l.lastOrNull() else l.lastOrNull(::into) ?: l.firstOrNull() }

    /** The lines from one to another in the same column. */
    fun between(a: Int, b: Int): List<Int> { val i = min(rank[a], rank[b]); val j = max(rank[a], rank[b]); val u = rows[a].join(rows[b]); return seq.subList(i, j + 1).filter { k -> k == a || k == b || !skip(k) && min(rows[k].r, u.r) - max(rows[k].l, u.l) > min(rows[k].w, u.w) * .35f } }
    /** Everything from one word to the other, both with it. */
    fun range(a: W, b: W): List<W> { val (p, q) = if (pos(a) <= pos(b)) a to b else b to a; return between(a.row, b.row).flatMap { k -> line(k).filter { pos(it) in pos(p)..pos(q) } } }
    /** One of the two ends is pulled to [q]. What was taken out before stays out, and one word at least remains. */
    fun pull(was: List<W>, q: W, start: Boolean): List<W> { val s = was.minBy { pos(it) }; val e = was.maxBy { pos(it) }
        return if (start) { val z = if (pos(q) > pos(e)) e else q; was.filter { pos(it) >= pos(z) } + (if (pos(z) < pos(s)) range(z, s) else listOf(z)) } else { val z = if (pos(q) < pos(s)) s else q; was.filter { pos(it) <= pos(z) } + (if (pos(z) > pos(e)) range(e, z) else listOf(z)) } }
    /** The chosen words of each line, in stretches that stand together. */
    fun runs(l: Collection<W>): List<List<W>> { val o = ArrayList<MutableList<W>>(); for (w in l.sortedBy { pos(it) }) { val z = o.lastOrNull(); if (z != null && z.last().row == w.row && z.last().vis == w.vis - 1) z += w else o += mutableListOf(w) }; return o }
    /** The same places after the lines were read again. */
    fun again(old: List<List<W>>): List<W> = old.flatMap { z -> val l = z.minOf { it.l }; val r = z.maxOf { it.r }; line(z[0].row).filter { it.cx in l..r } }

    companion object {
        fun order(k: List<Int>, r: List<Box>): List<Int> { val left = k.sortedBy { r[it].cy }.toMutableList(); val o = ArrayList<Int>(); while (left.isNotEmpty()) { val a = r[left[0]]; val row = left.filter { abs(r[it].cy - a.cy) < a.h * .5f }; left.removeAll(row); o += row.sortedByDescending { r[it].cx } }; return o }
    }
}
